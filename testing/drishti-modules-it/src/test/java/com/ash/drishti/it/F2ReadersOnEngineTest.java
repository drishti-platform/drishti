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
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * i9a T9 (I9A_ANALYSIS.md section 6; lane F): the F2 readers answer the same on {@code drishti.module.banking.var.route=engine} as
 * in-tree, on the packaged server with Drishti Risk's JARs: the official capture of three dates (every node's record: the figures are
 * the engine's on the engine path), the BI pivot of the VaR source (MR cube: desks by risk class, VaR, ES, component and incremental VaR,
 * parametric VaR, limit use), the MR lens's headline, and the one Explain of kind var (the figure, and why it moved between two dates).
 * Only the words that say which engine answered are left out ({@link #ROUTE_WORDS}). Arrow Flight's VaR form (VarFlightForm) is the same
 * code path ({@code EngineVectors}) and is proven by the Flight client test of lane T, not here.
 */
class F2ReadersOnEngineTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("f2-readers");

    /** Keys that name the route, a time or an id of the run, never a figure. */
    static final Set<String> ROUTE_WORDS = Set.of("engine", "stats", "computeMs", "computedAt", "capturedAt", "captureId", "id", "membership",
            "published", "loadedAt", "cached", "ms", "tookMs", "statements", "version", "dataVersion",
            // timing and per-run ids: a pivot's provider time, its provenance id (a hash with the nano time in it) and the shared block's clock;
            // an explanation's origin names the engine that computed it
            "providerMs", "provenance", "provenanceShared", "origin");

    /** An explanation's {@code inputs} block is the lineage of what the host read (its intake, caches and clocks): the in-tree route's own words. */
    static final Set<String> EXPLAIN_LINEAGE = Set.of("inputs");

    @Test
    void theReadersAnswerTheSameOnTheEnginePath() throws Exception {
        String jars = SideBySide.riskJars();
        SideBySide.requireRiskJars(jars);
        Path lake = FOLDER.resolve("lake");
        PackagedServer.buildLake(lake, PackagedVarGoldenTest.ONLY + ",market-risk/desk-pnl");
        Map<String, JsonNode> inTree = read(jars, lake, "in-tree");
        Map<String, JsonNode> engine = read(jars, lake, "engine");
        List<String> differences = new ArrayList<>();
        for (var e : inTree.entrySet()) {
            JsonNode b = engine.get(e.getKey());
            drop(e.getValue());                                         // the one comparison helper: route words and clocks left out
            drop(b);
            if (e.getKey().startsWith("explain") && e.getValue() instanceof ObjectNode o && b instanceof ObjectNode ob) {
                o.remove(EXPLAIN_LINEAGE);
                ob.remove(EXPLAIN_LINEAGE);
            }
            if (!e.getValue().equals(b)) {
                List<String> where = new ArrayList<>();
                ConsumersSideBySideTest.diff("", e.getValue(), b, where);
                differences.add(e.getKey() + ": " + where.subList(0, Math.min(20, where.size())));
            }
        }
        System.out.println("F2 readers side by side: " + inTree.size() + " answers " + inTree.keySet() + "; differences " + differences.size()
                + ": " + differences);
        assertThat(inTree.keySet()).as("every reader asked").contains("official 2026-09-30", "pivot desks x risk class", "mr headline",
                "explain var", "explain pvar", "explain pgap", "explain why");
        assertThat(inTree.values().stream().filter(v -> v.has("refused")).toList()).as("in-tree answers refused").isEmpty();
        assertThat(differences).as("F2 reader answers that differ between in-tree and the engine").isEmpty();
    }

    private static Map<String, JsonNode> read(String jars, Path lake, String route) throws Exception {
        Path work = FOLDER.resolve("server-" + route);
        RiskSideBySideTest.deleteTree(work);
        SideBySide.dropJars(Path.of(jars), work);
        Map<String, String> env = new LinkedHashMap<>();
        env.put("DRISHTI_VAR_ROUTE", route);
        env.put("DRISHTI_MR_CUBE_ENABLED", "true");
        PackagedServer server = PackagedServer.start(work, lake, "2026-09-30", env);
        try {
            if (route.equals("engine")) {                              // the engine answers once its day is read: wait for it, once
                long end = System.currentTimeMillis() + 180_000;
                while (true) {
                    try {
                        server.get("/api/v1/risk/var/scope?scope=NODE:MGMT~BANK&asOf=2026-09-30&path=engine");
                        break;
                    } catch (IllegalStateException e) {
                        assertThat(System.currentTimeMillis()).as("the engine answers within 180 s: " + e.getMessage()).isLessThan(end);
                        Thread.sleep(3000);                           // a poll interval
                    }
                }
            }
            RiskSideBySideTest.captureThreeDates(server);              // the official captures, on this route
            Map<String, JsonNode> out = new LinkedHashMap<>();
            for (String d : List.of("2026-09-28", "2026-09-29", "2026-09-30")) {
                out.put("official " + d, ask(() -> server.get("/api/v1/risk/var/official?asOf=" + d)));
            }
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("source", "var");
            view.put("date", "2026-09-30");
            view.put("rows", List.of("MGMT.DESK"));
            view.put("columns", List.of("RISK_CLASS"));
            List<Map<String, String>> values = new ArrayList<>();
            for (String m : List.of("var()", "es()", "comp_var()", "comp_es()", "incr_var()", "pvar()", "limit()", "limit_use()", "trades()")) {
                values.add(Map.of("measure", m, "as", m));
            }
            view.put("values", values);
            view.put("options", Map.of("scope", "BANK"));
            String body = PackagedServer.JSON.writeValueAsString(Map.of("view", view));
            out.put("pivot desks x risk class", ask(() -> server.post("/api/v1/pivot/query", body)));
            Map<String, Object> lens10 = new LinkedHashMap<>(view);
            lens10.put("options", Map.of("scope", "BANK", "horizon", "10d", "method", "sqrt10", "confidence", "0.975"));
            out.put("pivot 10d sqrt 97.5", ask(() -> server.post("/api/v1/pivot/query", PackagedServer.JSON.writeValueAsString(Map.of("view", lens10)))));
            out.put("mr headline", ask(() -> server.post("/api/v1/risk/mr/headline", body)));
            out.put("explain var", ask(() -> server.get("/api/v1/explain?kind=var&scope=NODE:MGMT~BANK&date=2026-09-30")));
            // i9a mini-drill gap 2: the parametric figures explained on the engine path (the block the VaR routes add, from the same builder)
            out.put("explain pvar", ask(() -> server.get("/api/v1/explain?kind=var&measure=pvar&scope=NODE:MGMT~BANK&date=2026-09-30")));
            out.put("explain pgap", ask(() -> server.get("/api/v1/explain?kind=var&measure=pgap&scope=DESK:RATES&date=2026-09-30")));
            out.put("explain why", ask(() -> server.get("/api/v1/explain?kind=var&part=why&scope=NODE:MGMT~BANK&from=2026-09-29&to=2026-09-30")));
            out.values().forEach(F2ReadersOnEngineTest::drop);
            return out;
        } finally {
            server.close();
        }
    }

    @FunctionalInterface
    interface Ask {
        JsonNode get() throws Exception;
    }

    private static JsonNode ask(Ask a) throws Exception {
        try {
            return a.get();
        } catch (IllegalStateException e) {
            return PackagedServer.JSON.readTree("{\"refused\":" + PackagedServer.JSON.writeValueAsString(e.getMessage()) + "}");
        }
    }

    /** Leaves out {@link #ROUTE_WORDS} at every depth. */
    static void drop(JsonNode n) {
        if (n instanceof ObjectNode o) {
            o.remove(ROUTE_WORDS);
            o.elements().forEachRemaining(F2ReadersOnEngineTest::drop);
        } else if (n != null && n.isArray()) {
            n.elements().forEachRemaining(F2ReadersOnEngineTest::drop);
        }
    }
}
