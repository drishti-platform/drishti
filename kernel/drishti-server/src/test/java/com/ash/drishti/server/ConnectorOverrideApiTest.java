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
package com.ash.drishti.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.fail;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishti.identity.SwitchLedger;
import com.ash.drishti.packs.ConnectorFiles;
import com.ash.drishti.server.connectors.ConnectorManager;
import com.ash.drishti.testkit.ExpectedRed;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Item 17, the connector edit without a connector file (the i9b Fable review section 5, owner O3 and O7; the rule of 2026-11-14: the server
 * never writes connector files). Written first; every test is RED until lane CONN-OVERRIDE (B5) stores an Admin edit as a row of
 * {@code drishti_override} (scope {@code connector}) with its texts in {@code drishti_override_log}:
 * <ul>
 *   <li>save, edit, restore, disable and delete of a connector leave the site connectors folder byte for byte as it was and make no
 *       {@code history} entry in the data folder;</li>
 *   <li>the edit is a row of {@code drishti_override}, every earlier text a row of {@code drishti_override_log};</li>
 *   <li>O7: the delete of a connector a site file defines is "switched off and hidden", the file stays, and the answer says so in words;</li>
 *   <li>a site file edited by hand wins nothing over the override, and Admin shows both layers
 *       ({@code layers.site} and {@code layers.override}, each with its settings: the contract of this test).</li>
 * </ul>
 * The two-node case (a second node serves the edit after a gossip round, a restart keeps it) is {@code NetConnectorOverrideTest}.
 */
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false"})
@AutoConfigureMockMvc
class ConnectorOverrideApiTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    @Autowired MockMvc mvc;
    @Autowired ConnectorManager manager;
    @Autowired ConnectorFiles files;
    @Autowired SwitchLedger ledger;
    @Autowired DataSource identity;

    @AfterEach
    void clean() throws Exception {
        for (String n : new String[] {"ovr-docs", "ovr-site", "ovr-layers"}) {
            Files.deleteIfExists(files.dir().resolve(n + ".yaml"));
        }
        manager.scan();
    }

    private static String body(String root, String extra) {
        return "{\"plugin\":\"file\",\"kinds\":[\"item\"],\"description\":\"override test\",\"settings\":{\"root\":" + JSON.valueToTree(root) + extra + "}}";
    }

    private String etagOf(String name) throws Exception {
        return mvc.perform(get("/api/v1/admin/connectors/" + name)).andExpect(status().isOk()).andReturn().getResponse().getHeader("ETag");
    }

    /** Every file under {@code dir} by its path below it, with its bytes' text: the folder as an operator left it. */
    private static Map<String, String> snapshot(Path dir) throws Exception {
        Map<String, String> m = new TreeMap<>();
        if (Files.isDirectory(dir)) {
            try (Stream<Path> s = Files.walk(dir)) {
                for (Path p : s.filter(Files::isRegularFile).toList()) {
                    m.put(dir.relativize(p).toString(), Files.readString(p, StandardCharsets.UTF_8));
                }
            }
        }
        return m;
    }

    private long rows(String sql) {
        try (Connection c = identity.getConnection(); var st = c.createStatement(); ResultSet r = st.executeQuery(sql)) {
            r.next();
            return r.getLong(1);
        } catch (SQLException e) {
            fail("the override store is not there (" + sql + "): " + e.getMessage());
            return -1;
        }
    }

    @ExpectedRed(blocker = "B5", because = "ConnectorManager.save/delete/restore write config/connectors/<name>.yaml and <data>/connectors/history through ConnectorFiles")
    @Test
    void anAdminEditWritesNoConnectorFileAndNoHistoryFolder() throws Exception {
        Path dir = TestRun.temp("ovr-docs");
        Files.writeString(Files.createDirectories(dir.resolve("2026-10-05")).resolve("item.jsonl"), "{\"id\":\"A\"}\n");
        Files.createDirectories(files.dir());
        Map<String, String> siteBefore = snapshot(files.dir());
        Map<String, String> stateBefore = snapshot(files.stateDir().resolve("history"));

        mvc.perform(put("/api/v1/admin/connectors/ovr-docs").contentType(MediaType.APPLICATION_JSON).content(body(dir.toString(), ""))).andExpect(status().isOk());
        untouched("after the first save", siteBefore, stateBefore);
        String v1 = etagOf("ovr-docs");
        mvc.perform(put("/api/v1/admin/connectors/ovr-docs").header("If-Match", v1).contentType(MediaType.APPLICATION_JSON)
                .content(body(dir.toString(), ",\"lookback-days\":\"5\""))).andExpect(status().isOk());
        untouched("after an edit", siteBefore, stateBefore);
        String typed = "# typed\nplugin: file\nkinds: [item]\nsettings:\n  root: " + dir + "\n";
        mvc.perform(put("/api/v1/admin/connectors/ovr-docs").header("If-Match", etagOf("ovr-docs")).contentType(MediaType.APPLICATION_JSON)
                .content(JSON.writeValueAsString(Map.of("text", typed)))).andExpect(status().isOk());
        untouched("after the YAML tab's save", siteBefore, stateBefore);
        JsonNode detail = JSON.readTree(mvc.perform(get("/api/v1/admin/connectors/ovr-docs")).andReturn().getResponse().getContentAsString());
        assertThat(detail.path("history")).as("history is served, from the database").hasSizeGreaterThanOrEqualTo(2);
        String oldest = detail.path("history").get(detail.path("history").size() - 1).path("id").asText();
        mvc.perform(post("/api/v1/admin/connectors/ovr-docs/restore/" + oldest).header("If-Match", etagOf("ovr-docs"))).andExpect(status().isOk());
        untouched("after a restore", siteBefore, stateBefore);
        mvc.perform(post("/api/v1/admin/connectors/ovr-docs/enabled").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":false}")).andExpect(status().isOk());
        mvc.perform(post("/api/v1/admin/connectors/ovr-docs/enabled").contentType(MediaType.APPLICATION_JSON).content("{\"enabled\":true}")).andExpect(status().isOk());
        untouched("after the switch off and on", siteBefore, stateBefore);
        mvc.perform(delete("/api/v1/admin/connectors/ovr-docs")).andExpect(status().isOk());
        untouched("after the delete", siteBefore, stateBefore);
    }

    /** The site connectors folder is byte for byte as the operator left it, and <data>/connectors/history holds what it held. */
    private void untouched(String when, Map<String, String> siteBefore, Map<String, String> historyBefore) throws Exception {
        assertThat(files.exists("ovr-docs")).as("no connector file was written for an Admin edit, " + when).isFalse();
        assertThat(snapshot(files.dir())).as("the site connectors folder is as the operator left it, " + when).isEqualTo(siteBefore);
        assertThat(snapshot(files.stateDir().resolve("history"))).as("no history folder entry (<data>/connectors/history is as it was), " + when).isEqualTo(historyBefore);
    }

    @ExpectedRed(blocker = "B5", because = "drishti_override and drishti_override_log do not exist; the edit is a file and a history folder")
    @Test
    void theEditIsARowOfDrishtiOverrideAndEveryEarlierTextARowOfItsLog() throws Exception {
        Path dir = TestRun.temp("ovr-docs");
        Files.writeString(Files.createDirectories(dir.resolve("2026-10-05")).resolve("item.jsonl"), "{\"id\":\"A\"}\n");
        mvc.perform(put("/api/v1/admin/connectors/ovr-docs").contentType(MediaType.APPLICATION_JSON).content(body(dir.toString(), ""))).andExpect(status().isOk());
        assertThat(rows("select count(*) from drishti_override where scope = 'connector' and name = 'ovr-docs' and removed = 0")).as("the edit is one row").isEqualTo(1);
        long logged = rows("select count(*) from drishti_override_log where scope = 'connector' and name = 'ovr-docs'");
        mvc.perform(put("/api/v1/admin/connectors/ovr-docs").header("If-Match", etagOf("ovr-docs")).contentType(MediaType.APPLICATION_JSON)
                .content(body(dir.toString(), ",\"lookback-days\":\"5\""))).andExpect(status().isOk());
        assertThat(rows("select count(*) from drishti_override where scope = 'connector' and name = 'ovr-docs'")).as("still one row for the name").isEqualTo(1);
        assertThat(rows("select version from drishti_override where scope = 'connector' and name = 'ovr-docs'")).as("its version went up with the save").isGreaterThanOrEqualTo(2);
        assertThat(rows("select count(*) from drishti_override_log where scope = 'connector' and name = 'ovr-docs'")).as("every text is kept in the log").isGreaterThan(logged);
        mvc.perform(delete("/api/v1/admin/connectors/ovr-docs")).andExpect(status().isOk());
        assertThat(rows("select count(*) from drishti_override where scope = 'connector' and name = 'ovr-docs' and removed = 1")).as("a delete is a tombstone").isEqualTo(1);
    }

    @ExpectedRed(blocker = "B5", because = "DELETE removes the operator's connector file (into .history); the owner's O7 answer is: switched off and hidden, the file stays")
    @Test
    void deleteOfAConnectorASiteFileDefinesSwitchesItOffHidesItAndSaysSo() throws Exception {
        Path dir = TestRun.temp("ovr-site");
        Files.writeString(Files.createDirectories(dir.resolve("2026-10-05")).resolve("item.jsonl"), "{\"id\":\"A\"}\n");
        Path site = files.dir().resolve("ovr-site.yaml");
        String text = "plugin: file\nkinds: [item]\nsettings:\n  root: " + dir + "\n";
        Files.createDirectories(files.dir());
        Files.writeString(site, text);                                  // the operator's own file
        manager.scan();
        mvc.perform(get("/api/v1/admin/connectors/ovr-site")).andExpect(status().isOk());

        String answer = mvc.perform(delete("/api/v1/admin/connectors/ovr-site")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(answer).as("the answer says what happened and what the operator does").contains("switched off and hidden").contains("ovr-site.yaml")
                .contains("remove that file");
        assertThat(Files.readString(site)).as("the operator's file is untouched").isEqualTo(text);
        assertThat(ledger.find(SwitchLedger.CONNECTOR, "ovr-site")).as("switched off in the ledger").get().extracting(SwitchLedger.Entry::on).isEqualTo(false);
        mvc.perform(get("/api/v1/admin/connectors")).andExpect(status().isOk()).andExpect(jsonPath("$.connectors[?(@.name=='ovr-site')]").isEmpty());
        mvc.perform(get("/api/v1/admin/connectors/ovr-site")).andExpect(status().isNotFound());
        assertThat(files.stateDir().resolve("history")).as("no history folder entry").satisfiesAnyOf(
                p -> assertThat(Files.exists(p)).isFalse(), p -> assertThat(snapshot(p).keySet()).noneMatch(k -> k.startsWith("ovr-site")));
    }

    @ExpectedRed(blocker = "B5", because = "an Admin edit rewrites the site file, so there are no layers: the site file is the edit")
    @Test
    void aSiteFileEditedByHandWinsNothingOverTheOverrideAndAdminShowsBothLayers() throws Exception {
        Path dir = TestRun.temp("ovr-layers");
        Files.writeString(Files.createDirectories(dir.resolve("2026-10-05")).resolve("item.jsonl"), "{\"id\":\"A\"}\n");
        Path site = files.dir().resolve("ovr-layers.yaml");
        Files.createDirectories(files.dir());
        String first = "plugin: file\nkinds: [item]\nsettings:\n  root: " + dir + "\n  lookback-days: \"3\"\n";
        Files.writeString(site, first);
        manager.scan();

        mvc.perform(put("/api/v1/admin/connectors/ovr-layers").header("If-Match", etagOf("ovr-layers")).contentType(MediaType.APPLICATION_JSON)
                .content(body(dir.toString(), ",\"lookback-days\":\"5\""))).andExpect(status().isOk());
        assertThat(Files.readString(site)).as("the operator's file is not rewritten by the edit").isEqualTo(first);

        String edited = first.replace("\"3\"", "\"9\"");
        Files.writeString(site, edited);                                // the operator edits the file by hand afterwards
        manager.scan();
        mvc.perform(get("/api/v1/admin/connectors/ovr-layers")).andExpect(status().isOk())
                .andExpect(jsonPath("$.settings['lookback-days']").value("5"))                       // the override wins
                .andExpect(jsonPath("$.layers.site.settings['lookback-days']").value("9"))           // both layers are shown
                .andExpect(jsonPath("$.layers.override.settings['lookback-days']").value("5"));
        assertThat(Files.readString(site)).isEqualTo(edited);
    }
}
