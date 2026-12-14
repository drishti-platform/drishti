/*
 * Project Drishti · Any data. Any domain. One grammar.
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY AND CONFIDENTIAL.
 *
 * This file is the confidential and proprietary property of Ashutosh Sinha.
 * Unauthorised copying, use, modification, distribution or disclosure of this
 * file, via any medium, is strictly prohibited except with the express prior
 * written permission of the copyright holder.
 *
 * See the LICENSE file in the root of this repository for the full terms.
 */
package com.ash.drishtiplatform.framework.server.modules;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.EmbeddedAccessRegistry;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * A module switched over the API, on a whole server (i9b lane C, decision S1): Admin records it in the switch ledger for the whole cluster
 * and writes no file ({@code config/modules/<id>.yaml} stays as it was); the row says where the switch comes from and that the change
 * waits for a restart; a hand edit of the module's file under the ledger's entry is not applied, and the audit log says so.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.sources.plugins.demo.settings.ticking=false", "drishti.identity.iterations=1000",
        "drishti.modules.dir=${drishti.test.dir}/module-switches-${random.uuid}", "drishti.modules.watch-seconds=0",
        "drishti.items.dir=${drishti.test.dir}/modules-bi-folder-${random.uuid}",
        "drishti.analytics.query.store-dir=${drishti.test.dir}/modules-bi-store/${random.uuid}",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class ModuleSwitchApiTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired SwitchLedger ledger;
    @Autowired AccessRegistry registry;
    @Autowired AuditLog audit;
    @Autowired Environment env;

    private String as(String user, String... roles) {
        return "Bearer " + tokens.mint(user, List.of(roles), 300);
    }

    private org.springframework.test.web.servlet.ResultActions change(String who, String body) throws Exception {
        return mvc.perform(post("/api/v1/admin/modules").header("Authorization", who).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void aModuleSwitchIsALedgerEntryNeverAFile() throws Exception {
        String admin = as("drishti-dev-admin", "admin");
        Path file = Path.of(env.getProperty("drishti.modules.dir")).resolve("sample.yaml");
        String declared = "id: sample\ndomain: sample\ncode: false\n";
        Files.createDirectories(file.getParent());
        Files.writeString(file, declared + "enabled: true\n");             // a content module this site declares, on by its file
        EmbeddedAccessRegistry access = (EmbeddedAccessRegistry) registry;
        access.refresh();
        assertThat(registry.moduleOn("sample")).isTrue();

        change(as("tina", "trader"), "{\"module\":\"sample\",\"enabled\":false,\"reason\":\"no\"}").andExpect(status().isForbidden());
        change(admin, "{\"module\":\"sample\",\"enabled\":false,\"reason\":\"\"}").andExpect(status().isBadRequest());
        change(admin, "{\"module\":\"core\",\"enabled\":false,\"reason\":\"no\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("always on")));
        change(admin, "{\"module\":\"sample\",\"enabled\":false,\"reason\":\"the samples move to their own cluster\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false)).andExpect(jsonPath("$.on").value(false))
                .andExpect(jsonPath("$.switchSource").value("switch ledger"));
        SwitchLedger.Entry e = ledger.find(SwitchLedger.MODULE, "sample").orElseThrow();
        assertThat(e.on()).isFalse();
        assertThat(e.grantee()).as("a module is switched for the whole cluster").isEqualTo(SwitchLedger.EVERYONE);
        assertThat(e.actor()).isEqualTo("drishti-dev-admin");
        assertThat(e.reason()).isEqualTo("the samples move to their own cluster");
        assertThat(Files.readString(file)).as("Admin never writes a module's file").isEqualTo(declared + "enabled: true\n");

        Files.writeString(file, declared + "enabled: false\n");            // a hand edit that agrees with the entry: nothing to say
        access.refresh();
        assertThat(audit.recent(20, "module/sample")).noneMatch(ev -> ev.action().equals("module-file-edited"));
        Files.writeString(file, declared + "enabled: true\n");             // a hand edit that contradicts it: not applied
        access.refresh();
        assertThat(registry.moduleOn("sample")).as("the ledger's entry stays in force").isFalse();
        assertThat(registry.module("sample").orElseThrow().switchSource()).isEqualTo("switch ledger");
        assertThat(audit.recent(20, "module/sample")).anySatisfy(ev -> {
            assertThat(ev.action()).isEqualTo("module-file-edited");
            assertThat(ev.detail()).contains("not applied").contains("stays in force");
        });

        change(admin, "{\"module\":\"sample\",\"enabled\":true,\"reason\":\"back\"}").andExpect(status().isOk())
                .andExpect(jsonPath("$.on").value(true)).andExpect(jsonPath("$.switchSource").value("switch ledger"));
        assertThat(Files.readString(file)).as("the hand-edited file is left as it was").isEqualTo(declared + "enabled: true\n");
    }
    @Test
    void theAccessTabListsWhatGrantAndDenyWrote() throws Exception {
        String admin = as("drishti-dev-admin", "admin");
        Path file = Path.of(env.getProperty("drishti.modules.dir")).resolve("sample.yaml");
        Files.createDirectories(file.getParent());
        Files.writeString(file, "id: sample\ndomain: sample\ncode: false\nenabled: true\n");
        ((EmbeddedAccessRegistry) registry).refresh();
        mvc.perform(get("/api/v1/admin/modules/access").header("Authorization", as("tina", "viewer"))).andExpect(status().isForbidden());
        change(admin, "{\"module\":\"sample\",\"enabled\":true,\"reason\":\"desk\",\"grantee\":\"role:author\"}").andExpect(status().isOk());
        change(admin, "{\"module\":\"sample\",\"enabled\":false,\"reason\":\"no\",\"grantee\":\"role:viewer\"}").andExpect(status().isOk());
        change(admin, "{\"module\":\"sample\",\"enabled\":true,\"reason\":\"x\",\"grantee\":\"role:ghost\"}").andExpect(status().isBadRequest());
        change(admin, "{\"module\":\"sample\",\"enabled\":true,\"reason\":\"\",\"grantee\":\"role:author\"}").andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/admin/modules/access").header("Authorization", admin)).andExpect(status().isOk())
                .andExpect(jsonPath("$.roles").value(org.hamcrest.Matchers.hasItems("author", "viewer", "admin")))
                .andExpect(jsonPath("$.modules[?(@.id=='sample')].entitled[0]").value("author"))
                .andExpect(jsonPath("$.modules[?(@.id=='sample')].denied[0]").value("viewer"))
                .andExpect(jsonPath("$.modules[?(@.id=='sample')].everyone").value(false))
                .andExpect(jsonPath("$.modules[?(@.id=='sample')].policy").exists());
        change(admin, "{\"module\":\"sample\",\"enabled\":true,\"reason\":\"all\",\"grantee\":\"role:*\"}").andExpect(status().isOk());
        mvc.perform(get("/api/v1/admin/modules/access").header("Authorization", admin))
                .andExpect(jsonPath("$.modules[?(@.id=='sample')].everyone").value(true));
        assertThat(audit.recent(20, "module/sample")).anySatisfy(ev -> assertThat(ev.action()).isEqualTo("module-deny"));
    }
}
