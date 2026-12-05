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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * i9a T5 (I9A_ANALYSIS.md section 3.3, owner decision D1): on a demo server ({@code DRISHTI_SYNTHETIC_HISTORY=true}) the seeded synthetic
 * history is published to its own kind {@code var-official-synthetic}, which the market-risk engine reads as the second kind of its
 * {@code var-history} input; the backtest and the period statistics then answer on the engine path as in-tree, the synthetic days counted,
 * and the official table {@code var-official} holds no synthetic row. Red until lane H drops the engine path's refusal of synthetic
 * records (I9A_STEP10_MAP.md section F, item 1) and the engine reads the second kind (E1).
 */
@Tag("module")
@Tag("module-banking")
class SyntheticHistoryOnEngineTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("synthetic-on-engine");

    @Test
    void theSyntheticHistoryIsItsOwnKindAndTheEngineAnswersAsInTree() throws Exception {
        String jars = SideBySide.riskJars();
        SideBySide.requireRiskJars(jars);
        Path lake = PackagedServer.sharedLake();   // the ONE shared lake, read only
        Path work = FOLDER.resolve("server");
        RiskSideBySideTest.deleteTree(work);
        SideBySide.dropJars(Path.of(jars), work);
        PackagedServer server = PackagedServer.start(work, lake, "2026-09-30", Map.of("DRISHTI_SYNTHETIC_HISTORY", "true"));
        try {
            RiskSideBySideTest.captureThreeDates(server);
            JsonNode seeded = server.post("/api/v1/risk/var/official/synthetic-history?days=259", "{}");
            assertThat(seeded.path("written").asInt()).as("synthetic records seeded").isGreaterThan(0);
            assertThat(seeded.path("published").asInt()).as("each seeded date published to var-official-synthetic").isEqualTo(seeded.path("written").asInt());
            // the official table never holds a synthetic date; the synthetic table holds them all
            Set<String> official = dates(work.resolve("var-official/risk-results/jsonl/var-official"));
            Set<String> synthetic = dates(work.resolve("var-official/risk-results/jsonl/var-official-synthetic"));
            assertThat(synthetic).as("dates published to var-official-synthetic").hasSize(seeded.path("written").asInt());
            assertThat(official).as("var-official holds official dates only").doesNotContainAnyElementsOf(synthetic);
            Map<String, JsonNode> inTree = answers(server, "in-tree");
            Map<String, JsonNode> engine = answers(server, "engine");
            // the word that says which route answered: every engine answer must say engine (else in-tree is compared with in-tree and D1 stays unproven)
            int said = 0;
            for (var e : engine.entrySet()) {
                if (e.getValue().has("path")) {
                    assertThat(e.getValue().path("path").asText()).as("the route that answered " + e.getKey()).isEqualTo("engine");
                    said++;
                }
                ((com.fasterxml.jackson.databind.node.ObjectNode) e.getValue()).remove("path");
            }
            assertThat(said).as("engine answers that name their route").isGreaterThan(0);
            List<String> differences = new ArrayList<>();
            for (var e : inTree.entrySet()) {
                JsonNode b = engine.get(e.getKey());
                F2ReadersOnEngineTest.drop(e.getValue());
                F2ReadersOnEngineTest.drop(b);
                if (!e.getValue().equals(b)) {
                    List<String> where = new ArrayList<>();
                    ConsumersSideBySideTest.diff("", e.getValue(), b, where);
                    differences.add(e.getKey() + ": " + where.subList(0, Math.min(20, where.size())));
                }
            }
            System.out.println("synthetic history side by side: " + inTree.keySet() + "; differences " + differences.size() + ": " + differences);
            assertThat(inTree.get("backtesting BANK").path("synthetic").asInt()).as("synthetic days counted in-tree").isGreaterThan(0);
            assertThat(differences).as("answers over the synthetic history that differ between in-tree and the engine").isEmpty();
        } finally {
            server.close();
        }
    }

    private static Map<String, JsonNode> answers(PackagedServer server, String path) throws Exception {
        Map<String, JsonNode> out = new LinkedHashMap<>();
        out.put("backtesting BANK", server.get("/api/v1/risk/var/backtesting?scope=NODE:MGMT~BANK&asOf=2026-09-30&path=" + path));
        for (String measure : List.of("var", "svar", "es", "ses")) {
            out.put("statistics " + measure, server.get("/api/v1/risk/var/statistics?scope=NODE:MGMT~BANK&measure=" + measure + "&path=" + path));
        }
        return out;
    }

    /** The business dates of a JSON Lines folder ({@code <table>/<yyyy-MM-dd>/...}); none when it is not there. */
    private static Set<String> dates(Path folder) throws Exception {
        Set<String> out = new TreeSet<>();
        if (!Files.isDirectory(folder)) {
            return out;
        }
        try (Stream<Path> s = Files.list(folder)) {
            s.filter(Files::isDirectory).forEach(d -> out.add(d.getFileName().toString()));
        }
        return out;
    }
}
