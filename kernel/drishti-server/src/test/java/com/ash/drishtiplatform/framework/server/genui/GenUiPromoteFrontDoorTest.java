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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.ash.drishtiplatform.framework.server.genui.promote.GenUiPromoted;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Promotion and drive through the real front door (sign-in on, the AI layer off): an approved application is requested by an agent, exported
 * by an approver (never a token), installed as a module's folder and served from it with AI off once the site's own version is retired; a
 * driven session answers its scenarios and dry runs; a changed file is refused with the reason and the application is no longer served.
 * The module here is the core (always on and open): the test installs the folder through the {@link GenUiPromoted.Installed} seam, as the
 * module boot would from {@code apps:}.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.genui.enabled=true",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/genui-promote-${random.uuid}.db"})
@AutoConfigureMockMvc
class GenUiPromoteFrontDoorTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final List<GenUiPromoted.Shipped> SHIPPED = new CopyOnWriteArrayList<>();
    static final AtomicLong VERSION = new AtomicLong();

    @TempDir static Path modules;

    @TestConfiguration
    static class Installed {
        @Bean
        @Primary
        GenUiPromoted.Installed testInstalled() {
            return new GenUiPromoted.Installed() {
                @Override public List<GenUiPromoted.Shipped> modules() { return List.copyOf(SHIPPED); }
                @Override public long version() { return VERSION.get(); }
            };
        }
    }

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier signer;
    @Autowired ApplicationContext ctx;

    private String person(String user, String role) {
        return "Bearer " + signer.mint(user, List.of(role), 300);
    }

    private void user(String name, String role) throws Exception {
        call(post("/api/v1/admin/users"), person("drishti-dev-admin", "admin"), Map.of("username", name, "roles", List.of(role), "password", "promo-pass-1234"), 201);
    }

    private String token(String user, String role, String scope) throws Exception {
        JsonNode t = call(post("/api/v1/me/tokens"), person(user, role), Map.of("name", "agent-" + scope, "days", 30, "scopes", List.of("genui:use", scope)), 201);
        return "Bearer " + t.path("secret").asText();
    }

    private JsonNode call(MockHttpServletRequestBuilder req, String bearer, Object body, int expect) throws Exception {
        req = req.header("Authorization", bearer);
        if (body != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        }
        var res = mvc.perform(req).andReturn().getResponse();
        String out = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as(req + " -> " + out).isEqualTo(expect);
        assertThat(out).as("no row in any answer").doesNotContain("\"rows\":[{");
        return out.isBlank() ? JSON.createObjectNode() : JSON.readTree(out);
    }

    static Map<String, String> folder(String marker) {
        Map<String, String> f = new TreeMap<>();
        f.put("desk-brief.app.yaml", "rachana: 1.10\napp: desk-brief\ntitle: Desk brief\npages:\n  home: { sutra: desk-brief-home@1 }\n");
        f.put("pages/desk-brief-home.sutra.yaml", "rachana: 1.10\nsutra: desk-brief-home\nversion: 1\napp: desk-brief\npanels:\n"
                + "  - { id: intro, kind: markdown, text: \"" + marker + "\" }\n");
        f.put("tests/smoke.scenario.yaml", "scenario: smoke\nsteps:\n  - { open: home }\n  - { expect: { panel: intro, state: ready } }\n");
        return f;
    }

    @Test
    void anApprovedApplicationIsPromotedIntoAModuleAndRunsFromItWithAiOff() throws Exception {
        assertThat(ctx.getBeanNamesForType(GenUiAsk.class)).as("the AI layer is off").isEmpty();
        user("pia", "author");
        user("oto", "approver");
        user("ray", "viewer");
        String pia = person("pia", "author");
        String oto = person("oto", "approver");
        String ray = person("ray", "viewer");
        String agent = token("pia", "author", "genui:drive");

        String v1 = call(post("/api/v1/genui/apps"), pia, Map.of("files", folder("Brief for the desk")), 200).path("version").asText();
        call(post("/api/v1/genui/apps/desk-brief/versions/" + v1 + "/propose"), pia, Map.of("note", "for the desk"), 200);
        call(post("/api/v1/genui/apps/desk-brief/versions/" + v1 + "/approve"), oto, Map.of("comment", "fine"), 200);

        JsonNode driven = call(get("/api/v1/genui/drive/desk-brief/versions/" + v1), agent, null, 200);
        assertThat(driven.path("driven").asBoolean()).isTrue();
        assertThat(driven.path("dry_run").asBoolean()).isTrue();
        assertThat(driven.path("scenarios").get(0).path("ok").asBoolean()).as(driven.path("scenarios").toString()).isTrue();
        call(post("/api/v1/genui/drive/desk-brief/versions/" + v1 + "/actions/limits.propose"), agent, Map.of("entity", "X", "input", Map.of()), 404);

        JsonNode request = call(post("/api/v1/genui/apps/desk-brief/versions/" + v1 + "/promotion"), agent, Map.of("module", "core", "note", "daily use"), 200);
        assertThat(request.path("state").asText()).isEqualTo("requested");
        call(post("/api/v1/genui/apps/desk-brief/versions/" + v1 + "/export"), agent, null, 403);   // never a token's call
        call(post("/api/v1/genui/apps/desk-brief/versions/" + v1 + "/export"), pia, null, 403);     // the author is no approver
        JsonNode export = call(post("/api/v1/genui/apps/desk-brief/versions/" + v1 + "/export"), oto, null, 200);
        assertThat(export.path("folder").asText()).isEqualTo("desk-brief/");      // the core's applications folder holds it itself
        assertThat(export.path("next").asText()).contains("--kernel");
        call(post("/api/v1/genui/apps/desk-brief/versions/" + v1 + "/promotion"), agent, Map.of("module", "acme", "note", "for acme too"), 200);
        JsonNode forModule = call(post("/api/v1/genui/apps/desk-brief/versions/" + v1 + "/export"), oto, null, 200);
        assertThat(forModule.path("folder").asText()).isEqualTo("apps/desk-brief/");   // the newest request says where it goes
        JsonNode requests = call(get("/api/v1/genui/promotions"), oto, null, 200);
        assertThat(requests.path("requests").get(0).path("state").asText()).isEqualTo("exported");

        Path dir = modules.resolve("core");
        // where the promoted rows read an application of this module: the core's row reads its folder itself, a module's row its apps/
        Path app = new GenUiPromoted.Shipped("core", dir, List.of("desk-brief")).appsDir().resolve("desk-brief");
        for (Iterator<Map.Entry<String, JsonNode>> it = export.path("files").fields(); it.hasNext(); ) {
            Map.Entry<String, JsonNode> e = it.next();
            Path f = app.resolve(e.getKey());
            Files.createDirectories(f.getParent());
            Files.writeString(f, e.getValue().asText(), StandardCharsets.UTF_8);
        }
        SHIPPED.add(new GenUiPromoted.Shipped("core", dir, List.of("desk-brief")));
        VERSION.incrementAndGet();
        call(post("/api/v1/genui/apps/desk-brief/retire"), oto, Map.of("comment", "ships in the module now"), 200);

        JsonNode served = call(get("/api/v1/genui/apps/desk-brief"), ray, null, 200);
        assertThat(served.path("source").asText()).isEqualTo("module core");
        assertThat(served.path("version").asText()).isEqualTo(v1);
        assertThat(served.path("files").path("pages/desk-brief-home.sutra.yaml").asText()).contains("Brief for the desk");
        assertThat(call(get("/api/v1/genui/promoted"), ray, null, 200).path("apps").get(0).path("app").asText()).isEqualTo("desk-brief");

        Path page = app.resolve("pages/desk-brief-home.sutra.yaml");
        Files.writeString(page, Files.readString(page).replace("Brief for the desk", "Changed after review"));
        VERSION.incrementAndGet();
        call(get("/api/v1/genui/apps/desk-brief"), ray, null, 404);
        JsonNode refused = call(get("/api/v1/genui/promoted"), oto, null, 200);
        assertThat(refused.path("refused").get(0).path("reasons").toString()).contains("is not the file that was reviewed");
    }
}
