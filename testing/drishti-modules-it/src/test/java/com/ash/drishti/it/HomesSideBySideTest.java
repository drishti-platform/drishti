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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * R2 consumers, the role Homes (VarHomeMeasures, VarHomeBacktest): the Homes' tables read with {@code var.consumers.route} in-tree and
 * again with it on the engine (the lane's {@code in-tree} and {@code engine} servers over the one shared lake, which open these Homes to any
 * caller: PackagedServer.HOMES); the rows must be equal. Skipped when no folder of Risk JARs is given (-Ddrishti.risk.jars).
 */
class HomesSideBySideTest {

    static final List<String> HOMES = List.of("risk-manager", "risk-officer", "quant", "trader");
    static final List<String> TABLES = List.of("home_kpis", "home_desk_limits", "home_backtest");

    @Test
    void theHomesVarTablesAreTheSameOnBothPaths() throws Exception {
        SideBySide.requireRiskJars(SideBySide.riskJars());
        Map<String, JsonNode> inTree = read(PackagedServer.shared(PackagedServer.Profile.IN_TREE.onTier()), "in-tree");
        Map<String, JsonNode> engine = read(PackagedServer.shared(PackagedServer.Profile.ENGINE.onTier()), "engine");
        List<String> differences = new ArrayList<>();
        int rows = 0;
        for (var e : inTree.entrySet()) {
            JsonNode a = e.getValue();
            JsonNode b = engine.get(e.getKey());
            rows += a.path("rows").size();
            if (!a.equals(b)) {
                differences.add(e.getKey() + ": in-tree " + cut(a) + ", engine " + cut(b));
            }
        }
        System.out.println("side by side, role Homes: " + inTree.size() + " tables, " + rows + " rows; differences: " + differences);
        System.out.println("homes sample: " + inTree.entrySet().stream().limit(6).map(e -> e.getKey() + "=" + cut(e.getValue())).toList());
        assertThat(inTree).isNotEmpty();
        assertThat(rows).as("rows compared").isGreaterThan(0);
        assertThat(differences).as("Home tables that differ between in-tree and engine").isEmpty();
    }

    private static String cut(JsonNode n) {
        String s = String.valueOf(n);
        return s.substring(0, Math.min(400, s.length()));
    }

    private static Map<String, JsonNode> read(PackagedServer server, String path) throws IOException, InterruptedException {
        if (path.equals("engine")) {                              // the engine answers when its day is read: wait for it
            long end = System.currentTimeMillis() + 180_000;
            while (true) {
                try {
                    server.get("/api/v1/risk/var/scope?scope=NODE:MGMT~BANK&asOf=2026-09-30&window=250&path=engine");
                    break;
                } catch (IllegalStateException e) {
                    if (System.currentTimeMillis() > end) {
                        throw e;
                    }
                    Thread.sleep(3000);
                }
            }
        }
        Map<String, JsonNode> out = new java.util.LinkedHashMap<>();
        for (String h : HOMES) {
            for (String t : TABLES) {
                try {
                    out.put(h + "/" + t, server.get("/api/v1/homes/" + h + "/tables/" + t));
                } catch (IllegalStateException e) {
                    out.put(h + "/" + t, PackagedServer.JSON.readTree("{\"refused\":\"" + e.getMessage().replace("\"", "'").replace("\\", "/") + "\"}"));
                }
            }
        }
        return out;
    }
}
