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
package com.ash.drishtiplatform.framework.server.connectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.web.servlet.MockMvc;

/**
 * QA3B-03 / QA4-01 as QA ran it: a lake written by the Iceberg loader with the native engine (several domains and tables, ten business
 * dates each), its folder moved, served through connector files: one present at start, one added while the server runs. The badge and
 * Health say DEGRADED with the relocate to copy, the connector's Test says the same and why its kinds list nothing, a read answers the
 * "names files that are not there" 502, and the log has one line per read, never a stack trace.
 *
 * <p>The earlier test passed on JDK 21 while QA's server (JDK 25) stayed UP: there {@code CompletableFuture.join()} wraps the plugin's quiet
 * failure in a new {@code CancellationException("join")}, so the failure never reached the table problems. Run this on both JDKs.
 */
// its own connector folder, written before the context starts (connector files are read while the environment is prepared)
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.packs.enabled=workplan",
        "drishti.sources.plugins.demo.enabled=false", "drishti.sources.connectors-dir=" + IcebergMovedConnectorFileTest.CONNECTORS,
        "drishti.sources.plugins.file.enabled=false"})
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class IcebergMovedConnectorFileTest {

    static final String CONNECTORS = "${drishti.test.dir}/iceberg-moved-connectors";
    private static final List<String> DELIVERY = List.of("budget", "task-cost", "work-package", "team");
    private static final List<String> PLANNING = List.of("task", "vendor");
    private static Path base;

    @Autowired MockMvc mvc;

    static {
        try {
            base = com.ash.drishtiplatform.framework.server.TestRun.temp("drishti-iceberg-moved-file");
            Path lines = base.resolve("rows.jsonl");
            StringBuilder rows = new StringBuilder();
            int dates = 0;
            for (LocalDate d = LocalDate.of(2026, 9, 17); dates < 10; d = d.plusDays(1)) {
                if (d.getDayOfWeek() == DayOfWeek.SATURDAY || d.getDayOfWeek() == DayOfWeek.SUNDAY) {
                    continue;
                }
                dates++;
                for (String kind : DELIVERY) {
                    rows(rows, "delivery", kind, d);
                }
                for (String kind : PLANNING) {
                    rows(rows, "planning", kind, d);
                }
            }
            // the rows loaded by Drishti Lake's one loader (source.format: loader-rows, one table a load, each business date replaced)
            Map<String, List<String>> byTable = new java.util.TreeMap<>();
            for (String line : rows.toString().split("\n")) {
                com.fasterxml.jackson.databind.JsonNode n = new com.fasterxml.jackson.databind.ObjectMapper().readTree(line);
                byTable.computeIfAbsent(n.path("domain").asText() + "/" + n.path("kind").asText(), k -> new ArrayList<>()).add(line);
            }
            int loads = 0;
            for (Map.Entry<String, List<String>> e : byTable.entrySet()) {
                String domain = e.getKey().substring(0, e.getKey().indexOf('/'));
                String kind = e.getKey().substring(e.getKey().indexOf('/') + 1);
                Path in = Files.createDirectories(base.resolve("rows-" + (loads++)));
                Map<String, List<String>> byDate = new java.util.TreeMap<>();
                for (String line : e.getValue()) {
                    byDate.computeIfAbsent(new com.fasterxml.jackson.databind.ObjectMapper().readTree(line).path("date").asText(), k -> new ArrayList<>()).add(line);
                }
                for (Map.Entry<String, List<String>> day : byDate.entrySet()) {
                    Files.write(in.resolve(kind + "." + day.getKey() + ".jsonl"), day.getValue());
                }
                Path config = base.resolve("load-" + loads + ".yaml");
                Files.writeString(config, "source:\n  files: '" + in + "/*'\n  format: loader-rows\ntarget:\n  format: iceberg\n  path: '" + base.resolve("ice1").resolve(domain).resolve(kind)
                        + "'\n  domain: " + domain + "\n  kind: " + kind + "\n  mode: replace-date\n");
                ByteArrayOutputStream said = new ByteArrayOutputStream();
                int code = com.ash.drishtiplatform.lake.load.LakeLoad.run(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime(), new String[] {"--config", config.toString()},
                        new java.io.PrintStream(said, true, java.nio.charset.StandardCharsets.UTF_8));
                if (code != 0) {
                    throw new IllegalStateException("the loader failed (" + code + "): " + said.toString(java.nio.charset.StandardCharsets.UTF_8));
                }
            }
            Files.move(base.resolve("ice1"), base.resolve("ice2"));
            Path connectors = com.ash.drishtiplatform.framework.server.TestRun.root().resolve("iceberg-moved-connectors");
            if (Files.isDirectory(connectors)) {
                try (var old = Files.list(connectors)) {
                    for (Path f : old.toList()) {
                        Files.deleteIfExists(f);
                    }
                }
            }
            Files.createDirectories(connectors);
            // as on QA's server: the pack's own budget store is switched off, so reads of the kind reach Iceberg
            Files.writeString(connectors.resolve("budget-store.yaml"), "plugin: delta\nenabled: false\nsettings:\n  root: " + base.resolve("delta")
                    + "\n  domain: delivery\n");
            Files.writeString(connectors.resolve("qa-ice-moved.yaml"), "plugin: iceberg\nsettings: {root: " + base.resolve("ice2")
                    + ", domain: delivery}\n");
            // the kind bound to it (config/bindings.yaml, beside the connectors' folder): a connector file names no kinds
            Files.writeString(connectors.resolveSibling("iceberg-moved-connectors-bindings.yaml"),
                    "format: 1\nbindings:\n  budget: { read: [qa-ice-moved] }\n");
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static void rows(StringBuilder out, String domain, String kind, LocalDate d) {
        String[] names = {"ALDERSHOT", "AURORA", "BRAMLEY", "CALDER", "DUNMORE", "ELGIN", "FARNHAM", "GARSTON", "HARLOW", "ILKLEY", "JARROW", "KESWICK"};
        String prefix = kind.substring(0, 3).toUpperCase(java.util.Locale.ROOT);
        for (int i = 0; i < names.length; i++) {
            String id = (kind.equals("budget") ? "BUD" : prefix) + "-" + names[i];
            out.append("{\"domain\":\"").append(domain).append("\",\"kind\":\"").append(kind).append("\",\"id\":\"").append(id)
                    .append("\",\"date\":\"").append(d).append("\",\"doc\":\"{\\\"ID\\\":\\\"").append(id).append("\\\",\\\"LIMIT\\\":")
                    .append(1000 * (i + 1) + d.getDayOfMonth()).append("}\",\"columns\":{}}\n");
        }
    }

    private String connectors() throws Exception {
        return mvc.perform(get("/api/v1/admin/connectors")).andReturn().getResponse().getContentAsString();
    }

    private void awaitRunning(String name) throws Exception {
        long deadline = System.currentTimeMillis() + 30_000;                     // the folder's watcher starts the file's connector
        while (!connectors().contains("\"name\":\"" + name + "\",\"origin\":\"file\",\"plugin\":\"iceberg\"")
                || !connectors().matches("(?s).*\"name\":\"" + name + "\".{0,300}\"state\":\"RUNNING\".*")) {
            if (System.currentTimeMillis() > deadline) {
                throw new AssertionError(name + " did not start: " + connectors());
            }
            Thread.sleep(200);
        }
    }

    @Test
    void aMovedLakeFromTheLoaderIsDegradedEverywhereAndEachReadSaysWhyInOneLogLine(CapturedOutput out) throws Exception {
        // present at start
        awaitRunning("qa-ice-moved");
        String pair = "relocate: '" + base.resolve("ice1") + " -> " + base.resolve("ice2") + "'";
        // Lake words the problem; the test holds the state (DEGRADED, the tables, the relocate pair) and the error code (DRS-1003), never Lake's sentence
        org.hamcrest.Matcher<String> health = allOf(startsWith("DEGRADED:"), containsString("budget"), containsString("task-cost"), containsString("work-package"),
                containsString("team"));
        mvc.perform(get("/api/v1/admin/connectors")).andExpect(status().isOk())
                .andExpect(jsonPath("$.connectors[?(@.name == 'qa-ice-moved')].level").value("warn"))
                .andExpect(jsonPath("$.connectors[?(@.name == 'qa-ice-moved')].label").value("degraded"))
                .andExpect(jsonPath("$.connectors[?(@.name == 'qa-ice-moved')].health").value(hasItem(health)));
        mvc.perform(get("/api/v1/admin/health")).andExpect(status().isOk())
                .andExpect(jsonPath("$.sources[?(@.name == 'qa-ice-moved')].status").value("DEGRADED"));
        // the connector's Test: not ok, the same health, and the kind says why it lists nothing
        mvc.perform(post("/api/v1/admin/connectors/qa-ice-moved/test")).andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.health").value(health))
                .andExpect(jsonPath("$.kinds[0].note").value(allOf(startsWith("cannot read"), containsString("budget"))));
        for (int i = 0; i < 2; i++) {
            int before = out.getAll().length();
            mvc.perform(get("/api/v1/entities/budget/BUD-ALDERSHOT/raw").param("asOf", "2026-09-30"))
                    .andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("DRS-1003"))
                    .andExpect(jsonPath("$.detail").value(containsString("budget")))
                    .andExpect(jsonPath("$.detail").value(not(containsString(base.toString()))));
            String logged = out.getAll().substring(before);
            assertThat(logged).contains("request failed: DRS-1003 qa-ice-moved failed reading budget/BUD-ALDERSHOT");
            assertThat(logged).as("no stack trace").doesNotContain("\tat ").doesNotContain("CancellationException").doesNotContain("NoSuchFileException");
        }

        // added while the server runs, with a relocate in the Windows form that matches nothing here (QA3B-04)
        Files.writeString(com.ash.drishtiplatform.framework.server.TestRun.root().resolve("iceberg-moved-connectors").resolve("qa-ice-hot.yaml"), "plugin: iceberg\nsettings:\n  root: "
                + base.resolve("ice2") + "\n  domain: planning\n  engine: native\n  relocate: 'C:\\Users\\qa\\ice1 -> D:\\lake\\ice2'\n");
        awaitRunning("qa-ice-hot");
        mvc.perform(get("/api/v1/admin/connectors")).andExpect(status().isOk())
                .andExpect(jsonPath("$.connectors[?(@.name == 'qa-ice-hot')].label").value("degraded"))
                .andExpect(jsonPath("$.connectors[?(@.name == 'qa-ice-hot')].health").value(hasItem(allOf(
                        startsWith("DEGRADED:"), containsString("task"), containsString("vendor")))));
        mvc.perform(post("/api/v1/admin/connectors/qa-ice-hot/test")).andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(false))
                .andExpect(jsonPath("$.health").value(containsString("DEGRADED")));
        int before = out.getAll().length();
        mvc.perform(get("/api/v1/entities/task/TAS-ALDERSHOT/raw").param("asOf", "2026-09-30"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.detail").value(containsString("task")));
        assertThat(out.getAll().substring(before)).as("no stack trace").doesNotContain("\tat ");

        // QA4-05: a relocate it cannot read fails the start naming the pair, in one line; each retry closes the half-started connector quietly
        before = out.getAll().length();
        Files.writeString(com.ash.drishtiplatform.framework.server.TestRun.root().resolve("iceberg-moved-connectors").resolve("qa-ice-bad.yaml"), "plugin: iceberg\nsettings:\n  root: " + base.resolve("ice2")
                + "\n  domain: planning\n  engine: native\n  relocate: '/no/arrow/here'\n");
        long deadline = System.currentTimeMillis() + 30_000;
        while (!out.getAll().substring(before).contains("connector 'qa-ice-bad' failed (attempt 2)") && System.currentTimeMillis() < deadline) {
            Thread.sleep(200);                                                   // the start, then the RetryBoard's first retry
        }
        String bad = out.getAll().substring(before);
        assertThat(bad).contains("connector qa-ice-bad failed to start").contains("/no/arrow/here").contains("(attempt 2)");
        assertThat(bad).as("no NullPointerException on close, no stack trace").doesNotContain("NullPointerException").doesNotContain("closing qa-ice-bad failed")
                .doesNotContain("\tat ");
        mvc.perform(get("/api/v1/admin/connectors")).andExpect(jsonPath("$.connectors[?(@.name == 'qa-ice-bad')].problems[0]")
                .value(hasItem(containsString("/no/arrow/here"))));
    }
}
