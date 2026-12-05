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
package com.ash.drishti.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Lane P5 (i9c): the platform engines of drishti-engines are hosted, not only shipped. On the lane server (the one shared server of the lane,
 * no server of this class's own): each engine that is on reads running and UP on {@code /api/v1/engines}; capacity answers the table its kit
 * recorded from the browser evaluator it will replace (the first case, {@code production}, as the kit file holds it); the two engines that
 * read lake tables answer a table, or say in words which table they did not find; {@code query} is shipped off (decision W-2) and is not
 * serving; an engine switched off in the ledger stops serving, answers a refusal in words and has no slice, and the test switches it back on.
 */
@Tag("module")
@Tag("module-genomics")
class PlatformEnginesHostedTest {

    static PackagedServer server;

    @BeforeAll
    static void lane() throws Exception {
        server = PackagedServer.shared(PackagedServer.Profile.ENGINE);
    }

    static JsonNode engine(String id) throws Exception {
        for (JsonNode e : server.send("GET", "/api/v1/engines").json().path("engines")) {
            if (id.equals(e.path("id").asText())) {
                return e;
            }
        }
        return null;
    }

    static JsonNode recorded() throws IOException {
        try (InputStream in = PlatformEnginesHostedTest.class.getResourceAsStream("/platform-engines/capacity-production.json")) {
            return PackagedServer.JSON.readTree(in);
        }
    }

    @Test
    void everyEngineThatIsOnReadsRunningAndUp() throws Exception {
        for (String id : new String[] {"capacity", "indicators", "genomics-workbench"}) {
            JsonNode e = engine(id);
            assertThat(e).as(id + " is listed by /api/v1/engines").isNotNull();
            assertThat(e.path("state").asText()).as(id + ": " + e).isEqualTo("running");
            assertThat(e.path("health").asText()).as(id + ": " + e).isEqualTo("UP");
        }
    }

    @Test
    void capacityAnswersTheTableItsKitRecorded() throws Exception {
        JsonNode rec = recorded();
        String jar = URLEncoder.encode(rec.path("params").path("server-jar").asText(), StandardCharsets.UTF_8);
        PackagedServer.Answer a = server.send("GET", "/api/v1/engines/capacity/outputs/figures?server-jar=" + jar);
        assertThat(a.status()).as(a.text()).isEqualTo(200);
        assertThat(a.json().path("status").asText()).as(a.text()).isEqualTo("COMPLETE");
        JsonNode table = null;
        for (JsonNode t : a.json().path("tables")) {
            if (t.path("name").asText().endsWith("figures")) {
                table = t;
            }
        }
        assertThat(table).as("a table of figures in " + a.text()).isNotNull();
        JsonNode want = rec.path("tables").path("figures");
        assertThat(table.path("rows").size()).as("rows of figures").isEqualTo(want.path("rows").size());
        for (int i = 0; i < want.path("rows").size(); i++) {
            JsonNode w = want.path("rows").get(i);
            JsonNode g = table.path("rows").get(i);
            assertThat(g.get(2).asText()).as("figure " + i + " name").isEqualTo(w.get(2).asText());
            assertThat(g.get(3).asDouble()).as("figure " + w.get(2).asText()).isEqualTo(w.get(3).asDouble(), org.assertj.core.data.Offset.offset(1e-9));
        }
    }

    /** The index of a column in an answer table, by the name its {@code columns} give (strings or objects with a name). */
    static int column(JsonNode table, String name) {
        int i = 0;
        for (JsonNode c : table.path("columns")) {
            if (name.equals(c.isTextual() ? c.asText() : c.path("name").asText())) {
                return i;
            }
            i++;
        }
        throw new AssertionError("no column " + name + " in " + table.path("columns"));
    }

    static JsonNode tableNamed(PackagedServer.Answer a, String suffix) {
        for (JsonNode t : a.json().path("tables")) {
            if (t.path("name").asText().endsWith(suffix)) {
                return t;
            }
        }
        throw new AssertionError("no table " + suffix + " in " + a.text());
    }

    /**
     * P5's open point (G-D3): {@code indicators} binds the world-economy pack's {@code macro-indicator} HISTORY with real data. The contract types
     * {@code HISTORY[].YEAR} as text and the engine reads an integer: the answer must be COMPLETE, hold rows, and one economy's compound growth
     * must equal the figure worked by hand from its HISTORY in the committed test data (the lake holds the same records).
     */
    @Test
    void indicatorsBindsTheMacroIndicatorHistoryAndItsCompoundGrowthIsTheHandFigure() throws Exception {
        java.nio.file.Path file;
        try (java.util.stream.Stream<java.nio.file.Path> s = java.nio.file.Files.list(PackagedServer.REPO.resolve("data/testdata/world-economy/macro-indicator"))) {
            file = s.filter(f -> f.toString().endsWith(".jsonl.gz")).sorted().findFirst().orElseThrow();
        }
        JsonNode rec;
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.util.zip.GZIPInputStream(java.nio.file.Files.newInputStream(file)),
                StandardCharsets.UTF_8))) {
            rec = PackagedServer.JSON.readTree(r.readLine());
        }
        String economy = rec.path("ECONOMY").asText();
        String indicator = rec.path("INDICATOR").asText();
        JsonNode hist = rec.path("HISTORY");
        int n = hist.size();
        double latest = hist.get(n - 1).path("VALUE").asDouble();
        double start = hist.get(n - 1 - 5).path("VALUE").asDouble();
        double byHand = (Math.pow(latest / start, 1.0 / 5) - 1) * 100;

        PackagedServer.Answer a = server.send("GET", "/api/v1/engines/indicators/outputs/series?years=5&indicator=" + URLEncoder.encode(indicator, StandardCharsets.UTF_8));
        assertThat(a.status()).as(a.text()).isEqualTo(200);
        assertThat(a.json().path("status").asText()).as(a.text()).isEqualTo("COMPLETE");
        assertThat(a.json().path("missing").size()).as("nothing missing: " + a.text()).isZero();
        JsonNode t = tableNamed(a, "series");
        assertThat(t.path("rows").size()).as("economies of " + indicator).isGreaterThan(50);
        int e = column(t, "ECONOMY");
        int cagr = column(t, "CAGR");
        int ly = column(t, "LATEST_YEAR");
        JsonNode row = null;
        for (JsonNode r : t.path("rows")) {
            if (economy.equals(r.get(e).asText())) {
                row = r;
            }
        }
        assertThat(row).as(economy + " in the series").isNotNull();
        assertThat(row.get(ly).asInt()).as("YEAR read as an integer: the latest year").isEqualTo(hist.get(n - 1).path("YEAR").asInt());
        assertThat(row.get(cagr).asDouble()).as("compound annual growth of " + economy + " " + indicator + " over 5 years, by hand").isEqualTo(byHand,
                org.assertj.core.data.Offset.offset(1e-9));
        System.out.println("P5 indicators " + economy + " " + indicator + ": rows " + t.path("rows").size() + ", CAGR " + row.get(cagr).asDouble() + " (by hand " + byHand + ")");
    }

    /** The python engine is hosted: switched on in the ledger it runs and reads UP; its code input is the host's (no approved code yet) so an ask says so in words. */
    @Test
    void thePythonEngineIsHostedAndSaysInWordsWhatItLacks() throws Exception {
        try {
            PackagedServer.Answer on = server.exchange("POST", "/api/v1/admin/engines",
                    "{\"reason\":\"P5\",\"changes\":[{\"engine\":\"python\",\"on\":true}],\"withDependents\":true}");
            assertThat(on.status()).as(on.text()).isEqualTo(200);
            long until = System.currentTimeMillis() + 60_000;
            while (System.currentTimeMillis() < until && !"running".equals(engine("python") == null ? "" : engine("python").path("state").asText())) {
                Thread.sleep(250);
            }
            JsonNode e = engine("python");
            assertThat(e).as("python is listed").isNotNull();
            assertThat(e.path("state").asText()).as("python: " + e).isEqualTo("running");
            assertThat(e.path("health").asText()).as("python: " + e).isEqualTo("UP");
            PackagedServer.Answer a = server.send("GET", "/api/v1/engines/python/outputs/check?item=none");
            assertThat(a.status()).as(a.text()).isLessThan(500);
            assertThat(a.text()).as("an answer in words about the code it does not have").isNotBlank();
        } finally {
            PackagedServer.Answer off = server.exchange("POST", "/api/v1/admin/engines",
                    "{\"reason\":\"P5\",\"changes\":[{\"engine\":\"python\",\"on\":false}],\"withDependents\":true}");
            assertThat(off.status()).as(off.text()).isEqualTo(200);
        }
    }

    @Test
    void genomicsWorkbenchAnswersATableOrSaysWhichTableIsMissing() throws Exception {
        PackagedServer.Answer a = server.send("GET", "/api/v1/engines/genomics-workbench/outputs/summary");
        assertThat(a.status()).as(a.text()).isLessThan(500);
        String status = a.json().path("status").asText();
        assertThat(status.equals("COMPLETE") || a.json().path("missing").size() > 0 || a.status() >= 400)
                .as("genomics-workbench answers a table or says in words what it did not find: " + a.text()).isTrue();
        System.out.println("P5 genomics-workbench/summary: http " + a.status() + ", status " + status + ", missing " + a.json().path("missing"));
    }

    /** G-D1 on the server: the engines' table files are a direct-memory pool of the memory budget, named, capped and empty at rest. */
    @Test
    void theTableFilesBudgetIsAnOffHeapPoolOfTheMemoryBudget() throws Exception {
        PackagedServer.Answer a = server.send("GET", "/api/v1/admin/caches");
        assertThat(a.status()).as(a.text()).isEqualTo(200);
        JsonNode pool = null;
        for (JsonNode p : a.json().path("memory").path("offHeap")) {
            if ("engines.tablefiles".equals(p.path("pool").asText())) {
                pool = p;
            }
        }
        assertThat(pool).as("engines.tablefiles in the off-heap list of " + a.text()).isNotNull();
        assertThat(pool.path("limitBytes").asLong()).as("drishti.engine-lib.table-files-mb 256: " + pool).isEqualTo(256L << 20);
        assertThat(pool.path("usedBytes").asLong()).as("empty at rest: " + pool).isZero();
    }

    @Test
    void queryIsShippedOffAndNotServing() throws Exception {
        JsonNode q = engine("query");
        assertThat(q == null ? "off" : q.path("state").asText()).as("query: " + q).isEqualTo("off");
        PackagedServer.Answer a = server.send("GET", "/api/v1/engines/query/outputs/cells");
        assertThat(a.status()).as(a.text()).isIn(404, 409, 503);
    }

    @Test
    void anEngineSwitchedOffInTheLedgerIsGoneAndSwitchedBackOn() throws Exception {
        String id = "capacity";
        try {
            PackagedServer.Answer off = server.exchange("POST", "/api/v1/admin/engines",
                    "{\"reason\":\"P5\",\"changes\":[{\"engine\":\"" + id + "\",\"on\":false}],\"withDependents\":true}");
            assertThat(off.status()).as(off.text()).isEqualTo(200);
            JsonNode e = engine(id);
            assertThat(e == null ? "off" : e.path("state").asText()).as("capacity after the switch").isEqualTo("off");
            PackagedServer.Answer ask = server.send("GET", "/api/v1/engines/capacity/outputs/figures");
            assertThat(ask.status()).as(ask.text()).isIn(404, 409, 503);
            JsonNode card = server.send("GET", "/api/v1/admin/engines/" + id + "/lifecycle").json();
            assertThat(card.path("pinnedBytes").asLong()).as("its slice is 0: " + card).isZero();
        } finally {
            PackagedServer.Answer on = server.exchange("POST", "/api/v1/admin/engines",
                    "{\"reason\":\"P5\",\"changes\":[{\"engine\":\"" + id + "\",\"on\":true}],\"withDependents\":true}");
            assertThat(on.status()).as(on.text()).isEqualTo(200);
        }
        long until = System.currentTimeMillis() + 30_000;
        while (System.currentTimeMillis() < until && !"running".equals(engine(id) == null ? "" : engine(id).path("state").asText())) {
            Thread.sleep(250);
        }
        assertThat(engine(id).path("state").asText()).as("capacity switched back on").isEqualTo("running");
    }

    @Test
    void theHostListsEveryShippedJarAndSaysWhatItFoundInThem() throws Exception {
        JsonNode host = server.send("GET", "/api/v1/admin/engines/host").json();
        java.util.List<String> files = new java.util.ArrayList<>();
        for (JsonNode j : host.path("jars")) {
            files.add(j.path("file").asText());
            System.out.println("P5 jar " + j.path("file").asText() + " engines " + j.path("engines") + " notes " + j.path("notes"));
        }
        assertThat(files).as("the seven JARs of lib/engines (python is ONE jar)").noneMatch(f -> f.startsWith("engines-python-pool-"));
        assertThat(files).as("the seven engines' JARs of lib/engines").anyMatch(f -> f.startsWith("engine-capacity-")).anyMatch(f -> f.startsWith("engine-indicators-"))
                .anyMatch(f -> f.startsWith("engine-genomics-workbench-")).anyMatch(f -> f.startsWith("engine-query-")).anyMatch(f -> f.startsWith("engines-python-")).anyMatch(f -> f.startsWith("drishti-risk-market-"))
                .anyMatch(f -> f.startsWith("drishti-risk-ccr-"));
        for (JsonNode e : host.path("engines")) {
            System.out.println("P5 engine " + e.path("id").asText() + " state " + e.path("state").asText() + " words " + e.path("words").asText());
        }
    }
}
