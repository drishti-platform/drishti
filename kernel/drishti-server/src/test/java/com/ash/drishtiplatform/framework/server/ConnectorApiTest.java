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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.packs.ConnectorFiles;
import com.ash.drishtiplatform.framework.server.connectors.ConnectorManager;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** Admin -> Connectors over HTTP, on the real file plugin: list, plugins, create, test, edit with versions, disable, history, delete, audit. */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false"})
@AutoConfigureMockMvc
class ConnectorApiTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    @Autowired MockMvc mvc;
    @Autowired ConnectorManager manager;
    @Autowired ConnectorFiles files;
    @Autowired AuditLog audit;
    @Autowired SwitchLedger ledger;

    @org.junit.jupiter.api.BeforeEach
    void freshHistory() throws Exception {
        Path h = files.stateDir().resolve("history");
        if (Files.isDirectory(h)) {
            try (var s = Files.list(h)) {
                for (Path p : s.filter(x -> x.getFileName().toString().startsWith("api-")).toList()) {
                    Files.delete(p);
                }
            }
        }
    }

    @AfterEach
    void clean() throws Exception {
        for (String n : new String[] {"api-docs", "api-other", "api-bad"}) {
            if (files.exists(n) && manager.template(n).isEmpty()) {
                com.ash.drishtiplatform.framework.server.SiteFiles.delete(files, n);
            }
        }
        manager.scan();
    }

    private static String body(String root, String extra) {
        return "{\"plugin\":\"file\",\"kinds\":[\"item\"],\"description\":\"test docs\",\"settings\":{\"root\":" + JSON.valueToTree(root) + extra + "}}";
    }

    private String etagOf(String name) throws Exception {
        return mvc.perform(get("/api/v1/admin/connectors/" + name)).andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
    }

    @Test
    void createTestEditDisableHistoryAndDeleteAreAuditedAndLive() throws Exception {
        Path dir = TestRun.temp("api-docs");
        Files.writeString(Files.createDirectories(dir.resolve("2026-10-05")).resolve("item.jsonl"), "{\"id\":\"A\"}\n{\"id\":\"B\"}\n");

        // create
        mvc.perform(put("/api/v1/admin/connectors/api-docs").contentType(MediaType.APPLICATION_JSON).content(body(dir.toString(), "")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.origin").value("admin")).andExpect(jsonPath("$.state").value("RUNNING"))
                .andExpect(jsonPath("$.plugin").value("file")).andExpect(header().exists("ETag"))
                .andExpect(jsonPath("$.text").value(containsString("plugin: file")));
        assertThat(files.exists("api-docs")).as("an Admin edit is a row of the override store, never a file").isFalse();
        assertThat(manager.overrides().find("connector", "api-docs")).isPresent();
        mvc.perform(get("/api/v1/admin/connectors")).andExpect(status().isOk())
                .andExpect(jsonPath("$.connectors[?(@.name=='api-docs')].origin").value(hasItem("admin")))
                .andExpect(jsonPath("$.directory").value(files.dir().toString()))
                .andExpect(jsonPath("$.connectors[?(@.name=='api-docs')].state").value(hasItem("RUNNING")));

        // test: a throwaway instance on the saved settings and on a draft, asked for the kinds bound to it (config/bindings.yaml: the file
        // names none); nothing bound: its health alone
        mvc.perform(post("/api/v1/admin/connectors/api-docs/test")).andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true))
                .andExpect(jsonPath("$.kinds").isEmpty());
        var before = manager.bindings();
        manager.adopt(before.with("item", com.ash.drishtiplatform.framework.packs.bindings.Bindings.binding("item", java.util.Map.of("read", java.util.List.of("api-docs")))));
        try {
            mvc.perform(post("/api/v1/admin/connectors/api-docs/test")).andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true))
                    .andExpect(jsonPath("$.kinds[0].kind").value("item"));
        } finally {
            manager.adopt(before);
        }
        mvc.perform(post("/api/v1/admin/connectors/api-docs/test").contentType(MediaType.APPLICATION_JSON).content(body(dir.resolve("nope").toString(), "")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").isBoolean());

        // edit needs the version; a stale one is a conflict
        String v1 = etagOf("api-docs");
        mvc.perform(put("/api/v1/admin/connectors/api-docs").contentType(MediaType.APPLICATION_JSON).content(body(dir.toString(), ",\"lookback-days\":\"5\"")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.detail").value(containsString("If-Match")));
        mvc.perform(put("/api/v1/admin/connectors/api-docs").header("If-Match", v1).contentType(MediaType.APPLICATION_JSON)
                .content(body(dir.toString(), ",\"lookback-days\":\"5\""))).andExpect(status().isOk())
                .andExpect(jsonPath("$.changed").value(hasItem("lookback-days"))).andExpect(jsonPath("$.settings['lookback-days']").value("5"));
        mvc.perform(put("/api/v1/admin/connectors/api-docs").header("If-Match", v1).contentType(MediaType.APPLICATION_JSON)
                .content(body(dir.toString(), ",\"lookback-days\":\"6\""))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("changed since you read it")));

        // the YAML tab: typed text is stored as typed, comments and all
        String v2 = etagOf("api-docs");
        String typed = "# kept as typed\nplugin: file\nkinds: [item]\nsettings:\n  root: " + dir + "\n";
        mvc.perform(put("/api/v1/admin/connectors/api-docs").header("If-Match", v2).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(java.util.Map.of("text", typed)))).andExpect(status().isOk());
        assertThat(manager.siteText("api-docs")).isEqualTo(typed);

        // history: every text is kept, newest first
        JsonNode detail = JSON.readTree(mvc.perform(get("/api/v1/admin/connectors/api-docs")).andReturn().getResponse().getContentAsString());
        assertThat(detail.path("history")).hasSize(3);
        String oldest = detail.path("history").get(2).path("id").asText();
        mvc.perform(get("/api/v1/admin/connectors/api-docs/history/" + oldest)).andExpect(status().isOk()).andExpect(jsonPath("$.text").value(containsString("test docs")));
        mvc.perform(post("/api/v1/admin/connectors/api-docs/restore/" + oldest).header("If-Match", etagOf("api-docs"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("test docs"));

        // disable / enable
        mvc.perform(post("/api/v1/admin/connectors/api-docs/enabled").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("DISABLED")).andExpect(jsonPath("$.enabled").value(false));
        mvc.perform(post("/api/v1/admin/connectors/api-docs/enabled").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("RUNNING"));

        // delete
        mvc.perform(delete("/api/v1/admin/connectors/api-docs")).andExpect(status().isOk()).andExpect(jsonPath("$.deleted").value(true));
        assertThat(files.exists("api-docs")).isFalse();
        mvc.perform(get("/api/v1/admin/connectors/api-docs")).andExpect(status().isNotFound());

        assertThat(audit.recent(100, "api-docs")).extracting(AuditLog.Event::action)
                .contains("connector-saved", "connector-tested", "connector-restored", "connector-disabled", "connector-enabled", "connector-deleted");
        // audit rows name settings, never values
        assertThat(audit.recent(100, "api-docs").stream().map(AuditLog.Event::detail).toList().toString()).doesNotContain(dir.toString());
    }

    @Test
    void invalidConnectorsAreRefusedWithTheReason() throws Exception {
        String root = "/tmp";
        String[][] cases = {
                {"Api-Bad", body(root, ""), "not a connector name"},
                {"plugins", body(root, ""), "reserved"},
                {"api-bad", "{\"plugin\":\"nosuch\"}", "no plugin named 'nosuch'"},
                {"api-bad", "{\"plugin\":\"jdbc\",\"settings\":{}}", "settings.url: required"},
                {"api-bad", body(root, ",\"password\":\"hunter2\""), "never written into a connector file"},
                {"api-bad", "{\"text\":\"name: other\\nplugin: file\\nsettings: {root: /tmp}\\n\"}", "file name is the connector's name"},
                {"api-bad", "{\"text\":\"plugin: file\\nbogus: 1\\n\"}", "unknown key 'bogus'"},
                {"api-bad", "{\"text\":\"plugin: [\"}", "not valid YAML"},
                {"api-bad", "{\"description\":\"no plugin\"}", "'plugin' is required"}};
        for (String[] c : cases) {
            mvc.perform(put("/api/v1/admin/connectors/" + c[0]).contentType(MediaType.APPLICATION_JSON).content(c[1]))
                    .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.detail").value(containsString(c[2])));
        }
        assertThat(files.exists("api-bad")).isFalse();
        mvc.perform(post("/api/v1/admin/connectors/api-bad/validate").contentType(MediaType.APPLICATION_JSON).content(body(root, ",\"rooot\":\"x\"")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").value(true)).andExpect(jsonPath("$.problems[*].level").value(hasItem("warning")))
                .andExpect(jsonPath("$.problems[*].message").value(hasItem(containsString("'rooot' is not a setting the file plugin reads"))));
    }

    @Test
    void thePluginsEndpointCarriesTheFormDefinition() throws Exception {
        mvc.perform(get("/api/v1/admin/connectors/plugins")).andExpect(status().isOk())
                .andExpect(jsonPath("$.plugins[*].name").value(hasItems("jdbc", "lake", "file", "kafka", "redis", "mongodb", "rabbitmq", "activemq")))
                // the older lake plugin names stay listed, each an alias of lake with its store and the lake plugin's whole form
                .andExpect(jsonPath("$.plugins[*].name").value(hasItems("delta", "iceberg", "files", "postgres", "aerospike", "memory")))
                .andExpect(jsonPath("$.plugins[?(@.name=='delta')].aliasOf").value(hasItem("lake")))
                .andExpect(jsonPath("$.plugins[?(@.name=='delta')].format").value(hasItem("delta")))
                .andExpect(jsonPath("$.plugins[?(@.name=='iceberg')].format").value(hasItem("iceberg")))
                .andExpect(jsonPath("$.plugins[?(@.name=='lake')].aliasOf").value(empty()))
                .andExpect(jsonPath("$.plugins[?(@.name=='lake')].settings[?(@.name=='root')].type").value(hasItem("path")))
                .andExpect(jsonPath("$.plugins[?(@.name=='delta')].settings[?(@.name=='root')].type").value(hasItem("path")))
                .andExpect(jsonPath("$.plugins[?(@.name=='postgres')].settings[?(@.name=='lake')].group").value(hasItem("connection")))
                .andExpect(jsonPath("$.plugins[?(@.name=='jdbc')].tls").value(hasItem(true)))
                .andExpect(jsonPath("$.plugins[?(@.name=='jdbc')].settings[?(@.name=='password')].secret").value(hasItem(true)))
                .andExpect(jsonPath("$.plugins[?(@.name=='jdbc')].settings[?(@.name=='url')].required").value(hasItem(true)))
                .andExpect(jsonPath("$.plugins[?(@.name=='jdbc')].settings[?(@.name=='tls.ca-file')].group").value(hasItem("tls")))
                .andExpect(jsonPath("$.plugins[?(@.name=='file')].tls").value(hasItem(false)));
    }

    @Test
    void healthShowsTheConnectorFolderAndABadFile() throws Exception {
        Files.createDirectories(files.dir());
        Files.writeString(files.dir().resolve("api-bad.yaml"), "plugin: file\nunknown-key: 1\n");
        manager.scan();
        try {
            mvc.perform(get("/api/v1/admin/health")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.connectors.badFiles").value(hasItem("api-bad")))
                    .andExpect(jsonPath("$.connectors.problems['api-bad']").value(containsString("unknown key")))
                    .andExpect(jsonPath("$.connectors.watch").isNotEmpty())
                    .andExpect(jsonPath("$.status").value("DEGRADED"));
            mvc.perform(get("/api/v1/admin/connectors")).andExpect(jsonPath("$.connectors[?(@.name=='api-bad')].problems[0]").value(hasItem(containsString("unknown key"))));
        } finally {
            Files.delete(files.dir().resolve("api-bad.yaml"));
            manager.scan();
        }
        mvc.perform(get("/api/v1/admin/health")).andExpect(jsonPath("$.connectors.badFiles").isEmpty())
                .andExpect(jsonPath("$.modules.summary").exists());                 // the modules' own part of the answer: ModuleHealthTest (drishti-modules-it)
    }

    @Test
    void theShippedConnectorsAreTemplatesAndNoFileIsWritten() throws Exception {
        // the modules' and packs' connectors are read-only templates merged in memory (KERNEL_AND_MODULES.md section 18.5): listed with
        // their owner, and the server writes no file for them at start
        mvc.perform(get("/api/v1/admin/connectors")).andExpect(status().isOk())
                .andExpect(jsonPath("$.connectors[?(@.origin=='pack' && @.template!=null)]").isNotEmpty());
        assertThat(manager.names().stream().filter(n -> manager.template(n).isPresent())).isNotEmpty().noneMatch(files::exists);
        mvc.perform(get("/api/v1/admin/connectors/plugins")).andExpect(status().isOk());
    }

    @Test
    void aShippedConnectorIsResetToItsTemplateOrDisabledNeverDeleted() throws Exception {
        String name = manager.names().stream().filter(n -> manager.template(n).isPresent() && !files.exists(n)
                && manager.effective(n).map(ConnectorFiles.Definition::isEnabled).orElse(false)).findFirst().orElseThrow();
        // a delete of a connector packs use asks for confirmation (it would hide it and switch it off; no file or template is removed)
        mvc.perform(delete("/api/v1/admin/connectors/" + name)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("confirm=true")));
        assertThat(files.exists(name)).isFalse();
        // disabling is an entry of the switch ledger (i9b lane C, decision S1): no connector file is written, the template stays as it is
        try {
            mvc.perform(post("/api/v1/admin/connectors/" + name + "/enabled?confirm=true").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"enabled\":false,\"reason\":\"audit\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
            assertThat(files.exists(name)).isFalse();
            assertThat(ledger.find(SwitchLedger.CONNECTOR, name)).get().extracting(SwitchLedger.Entry::on, SwitchLedger.Entry::reason).containsExactly(false, "audit");
            assertThat(manager.summary(name)).containsEntry("enabled", false).containsEntry("state", "DISABLED");
            assertThat(manager.effective(name).orElseThrow().isEnabled()).as("the template itself is unchanged").isTrue();
        } finally {
            mvc.perform(post("/api/v1/admin/connectors/" + name + "/enabled").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}"))
                    .andExpect(status().isOk());
        }
        assertThat(files.exists(name)).isFalse();
        assertThat(ledger.find(SwitchLedger.CONNECTOR, name)).get().extracting(SwitchLedger.Entry::on).isEqualTo(true);
        assertThat(manager.summary(name)).containsEntry("enabled", true);
    }

    @Test
    void aDraftPreviewReadsTheFirstRecordsAndAMalformedRequestIsAClientError() throws Exception {
        Path dir = TestRun.temp("api-docs");
        Files.writeString(Files.createDirectories(dir.resolve("2026-10-05")).resolve("item.jsonl"), "{\"id\":\"A\"}\n{\"id\":\"B\"}\n");
        String draft = body(dir.toString(), "").replaceFirst("\\}$", ",\"kind\":\"item\",\"date\":\"2026-10-05\"}");
        mvc.perform(post("/api/v1/admin/connectors/api-docs/preview").contentType(MediaType.APPLICATION_JSON).content(draft))
                .andExpect(status().isOk()).andExpect(jsonPath("$.ok").isBoolean()).andExpect(jsonPath("$.kind").value("item"));
        mvc.perform(post("/api/v1/admin/connectors/api-docs/preview").contentType(MediaType.APPLICATION_JSON).content(draft.replace("\"kind\":\"item\"", "\"kind\":\" \"")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/admin/connectors/api-docs/preview").contentType(MediaType.APPLICATION_JSON).content(draft.replace("2026-10-05\"}", "not-a-date\"}")))
                .andExpect(status().is4xxClientError());
        mvc.perform(post("/api/v1/admin/connectors/api-docs/preview").contentType(MediaType.APPLICATION_JSON).content("{not json")).andExpect(status().is4xxClientError());
    }
}
