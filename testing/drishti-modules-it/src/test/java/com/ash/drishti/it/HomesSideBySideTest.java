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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * R2 consumers, the role Homes (VarHomeMeasures, VarHomeBacktest): the Homes' tables read with {@code var.consumers.route} in-tree and
 * again with it on the engine (the lane's {@code in-tree} and {@code engine} servers over the one shared lake, which open these Homes to any
 * caller: PackagedServer.HOMES); the rows must be equal. Skipped when no folder of Risk JARs is given (-Ddrishti.risk.jars).
 */
@Tag("kernel")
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
                differences.add(e.getKey() + ": " + firstDifference(a, b) + "; in-tree " + cut(a) + ", engine " + cut(b));
            }
        }
        System.out.println("side by side, role Homes: " + inTree.size() + " tables, " + rows + " rows; differences: " + differences);
        System.out.println("homes sample: " + inTree.entrySet().stream().limit(6).map(e -> e.getKey() + "=" + cut(e.getValue())).toList());
        assertThat(inTree).isNotEmpty();
        assertThat(rows).as("rows compared").isGreaterThan(0);
        assertThat(differences).as("Home tables that differ between in-tree and engine").isEmpty();
    }

    /** The commands that open the platform's own state (the engine "platform" of a Home's measures): connectors, alerts, loads. */
    static final java.util.Set<String> PLATFORM = java.util.Set.of("HEALTH", "ALERTS", "LOADS");

    /**
     * A row about the lane server's own state, not about what a route answered: "Sources up 35/44" and "centralbank-store is down" (each store reports
     * its retry state at that second), "Open alerts" (a server squeezed on memory raises its own alert), "Late loads". The two paths are compared on
     * every row of the VaR and exposure measures, not on these.
     */
    static boolean isHealthRow(JsonNode row) {
        return PLATFORM.contains(row.path("OPEN").asText()) || PLATFORM.contains(row.path("COMMAND").asText());
    }

    /** Where two answers part: the first path whose values differ, with both values, so a difference names its cell and not the first 400 characters. */
    static String firstDifference(JsonNode a, JsonNode b) {
        return firstDifference("", a, b);
    }

    private static String firstDifference(String at, JsonNode a, JsonNode b) {
        if (a == null || b == null || a.getNodeType() != b.getNodeType()) {
            return at + " in-tree " + a + " engine " + b;
        }
        if (a.isContainerNode()) {
            java.util.Set<String> keys = new java.util.LinkedHashSet<>();
            if (a.isObject()) {
                a.fieldNames().forEachRemaining(keys::add);
                b.fieldNames().forEachRemaining(keys::add);
            } else {
                for (int i = 0; i < Math.max(a.size(), b.size()); i++) {
                    keys.add(String.valueOf(i));
                }
            }
            for (String k : keys) {
                JsonNode x = a.isObject() ? a.get(k) : a.get(Integer.parseInt(k));
                JsonNode y = b.isObject() ? b.get(k) : b.get(Integer.parseInt(k));
                if (x == null || y == null || !x.equals(y)) {
                    return firstDifference(at + "/" + k, x, y);
                }
            }
            return at + " (equal)";
        }
        return at + " in-tree " + a + " engine " + b;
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
                    JsonNode table = server.get("/api/v1/homes/" + h + "/tables/" + t);
                    if (table.path("rows") instanceof com.fasterxml.jackson.databind.node.ArrayNode rows) {
                        for (int i = rows.size() - 1; i >= 0; i--) {
                            if (isHealthRow(rows.get(i))) {
                                rows.remove(i);
                            }
                        }
                    }
                    out.put(h + "/" + t, table);
                } catch (IllegalStateException e) {
                    out.put(h + "/" + t, PackagedServer.JSON.readTree("{\"refused\":\"" + e.getMessage().replace("\"", "'").replace("\\", "/") + "\"}"));
                }
            }
        }
        return out;
    }
}
