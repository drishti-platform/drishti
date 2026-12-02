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

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * R2 exposure consumers, the netting-set and counterparty pages' exposure figures ({@code ExposureFigures}, {@code EXPOSURE_ENGINE}) and the role Homes ({@code ExposureHomeMeasures}: the PFE KPI and the exposure-by-counterparty table with each
 * counterparty's credit limit): the credit officer's Home tables read with {@code exposure.route} in-tree and again on the engine (the
 * lane's {@code in-tree} and {@code engine} servers over the one shared lake, which open the Home to any caller: PackagedServer.HOMES); every
 * row must be equal (rows of a table compared in counterparty order: the Home sorts by limit use, and counterparties of equal use keep their
 * source's order). The tier is the default (mapped) unless {@code -Dsbs.tier=heap} (Profile.onTier). Skipped when no folder of Risk JARs is
 * given (-Ddrishti.risk.jars).
 *
 * <p>Two classes (each under 300 s, TEST_HARNESS 3.32): {@link ExposureHomesTablesSideBySideTest} (the Home tables and the pages) and
 * {@link ExposureHomesOfficialSideBySideTest} (the official record); this class holds what both do.
 */
final class ExposureHomesSideBySide {

    static final List<String> HOMES = List.of("credit-officer");
    static final List<String> TABLES = List.of("home_kpis", "home_exposure", "home_exceptions");
    /** The key under which {@link #tables} keeps what the lake's tree names: counterparties, with paths, netting sets, with paths. */
    static final String COVERAGE = "coverage lake";
    static final java.util.Set<String> PANELS = java.util.Set.of("exposure", "exposureEngine");

    private ExposureHomesSideBySide() {}

    /** What {@code part} reads from one server. */
    interface Part {
        void read(PackagedServer server, String path, Map<String, List<String>> out) throws IOException, InterruptedException;
    }

    /** {@code part} read on both paths, each on the lane's server of the route ({@code exposure.route} has no per-request path): {in-tree, engine}. */
    static List<Map<String, List<String>>> bothPaths(String name, Part part) throws IOException, InterruptedException {
        SideBySide.requireRiskJars(SideBySide.riskJars());
        return List.of(read(PackagedServer.shared(PackagedServer.Profile.IN_TREE.onTier()), "in-tree", part),
                read(PackagedServer.shared(PackagedServer.Profile.ENGINE.onTier()), "engine", part));
    }

    /** The keys of {@code inTree} whose rows differ on the engine. */
    static List<String> differences(Map<String, List<String>> inTree, Map<String, List<String>> engine) {
        List<String> differences = new ArrayList<>();
        for (var e : inTree.entrySet()) {
            List<String> a = e.getValue();
            List<String> b = engine.get(e.getKey());
            if (!a.equals(b)) {
                differences.add(e.getKey() + ": in-tree " + cut(a) + ", engine " + cut(b));
            }
        }
        return differences;
    }

    /** A page's {@code EXPOSURE_ENGINE} field (the exposure figures computed as it opens), as one row. */
    private static List<String> page(PackagedServer server, String kind, String id) throws IOException, InterruptedException {
        try {
            JsonNode v = server.get("/api/v1/views/" + kind + "/" + java.net.URLEncoder.encode(id, java.nio.charset.StandardCharsets.UTF_8) + "?asOf="
                    + ExposureSideBySideTest.DATE);
            // the page's EXPOSURE_ENGINE field as the netting set's Sutra renders it: the profile and "how it was computed" panels, the engine KPIs
            List<String> out = new ArrayList<>();
            collect(v, out);
            return out.isEmpty() ? List.of("absent") : List.of(String.join(" | ", out));
        } catch (IllegalStateException e) {
            return List.of("refused: " + e.getMessage());
        }
    }

    private static void collect(JsonNode n, List<String> out) {
        if (n.isObject()) {
            String id = n.path("id").asText("");
            String label = n.path("label").asText("");
            if (PANELS.contains(id) || label.endsWith("(engine)")) {
                out.add(n.toString());
                return;
            }
            n.forEach(c -> collect(c, out));
        } else if (n.isArray()) {
            n.forEach(c -> collect(c, out));
        }
    }

    private static Map<String, List<String>> read(PackagedServer server, String path, Part part) throws IOException, InterruptedException {
        // both paths answer the bank's exposure before the Home is read (the engine answers once its day is read)
        server.get("/api/v1/risk/exposure/scope?scope=BANK&asOf=" + ExposureSideBySideTest.DATE + "&path=" + path);
        Map<String, List<String>> out = new java.util.LinkedHashMap<>();
        part.read(server, path, out);
        return out;
    }

    /** The Home tables of every Home and the netting-set and counterparty pages' exposure figures (ExposureFigures, EXPOSURE_ENGINE). */
    static void tables(PackagedServer server, String path, Map<String, List<String>> out) throws IOException, InterruptedException {
        for (String h : HOMES) {
            for (String t : TABLES) {
                List<String> rows = new ArrayList<>();
                try {
                    JsonNode n = server.get("/api/v1/homes/" + h + "/tables/" + t);
                    n.path("rows").forEach(r -> {
                        if (!HomesSideBySideTest.isHealthRow(r)) {
                            rows.add(r.toString());
                        }
                    });
                    rows.sort(null);
                } catch (IllegalStateException e) {
                    rows.add("refused: " + e.getMessage());
                }
                out.put(h + "/" + t, rows);
            }
        }
        // the netting-set and counterparty pages' exposure figures (ExposureFigures, EXPOSURE_ENGINE): every one the tree names
        JsonNode tree = server.get("/api/v1/risk/exposure/tree?asOf=" + ExposureSideBySideTest.DATE + "&path=in-tree");
        int cps = 0;
        int cpsPaths = 0;
        int nss = 0;
        int nssPaths = 0;
        for (JsonNode g : tree.path("groups")) {
            for (JsonNode cp : g.path("children")) {
                cps++;
                cpsPaths += cp.path("noPaths").asBoolean() ? 0 : 1;
                out.put("page counterparty/" + cp.path("id").asText(), page(server, "counterparty", cp.path("id").asText()));
                for (JsonNode ns : cp.path("children")) {
                    nss++;
                    nssPaths += ns.path("noPaths").asBoolean() ? 0 : 1;
                    out.put("page netting-set/" + ns.path("id").asText(), page(server, "netting-set", ns.path("id").asText()));
                }
            }
        }
        // what the lake names (the coverage the counts are held to): counterparties, those with paths, netting sets, those with paths
        out.put(COVERAGE, List.of(String.valueOf(cps), String.valueOf(cpsPaths), String.valueOf(nss), String.valueOf(nssPaths)));
    }

    /**
     * The official record (EXPOSURE_GUIDE.md section 20): captured as an administrator, read back with every trade's EE contribution; its
     * figures come from the path exposure.route chose (the engine's record says figuresFrom: engine), its structure the host's.
     */
    static void official(PackagedServer server, String path, Map<String, List<String>> out) throws IOException, InterruptedException {
        // the capture at start may hold the record's lock (a whole date's scopes): wait for its record (polled), then capture (unchanged or new)
        long until = System.nanoTime() + java.time.Duration.ofMinutes(20).toNanos();
        while (System.nanoTime() < until) {
            try {
                server.get("/api/v1/risk/exposure/official?asOf=" + ExposureSideBySideTest.DATE);
                break;
            } catch (IllegalStateException notYet) {
                Thread.onSpinWait();
                java.util.concurrent.locks.LockSupport.parkNanos(2_000_000_000L);
            }
        }
        server.post("/api/v1/risk/exposure/official?asOf=" + ExposureSideBySideTest.DATE, "{}");
        JsonNode off = server.get("/api/v1/risk/exposure/official?asOf=" + ExposureSideBySideTest.DATE + "&trades=true");
        out.put("official from", List.of(off.path("figuresFrom").asText("in-tree").equals(path) ? "the path asked" : "another path: "
                + off.path("figuresFrom").asText("in-tree")));
        off.path("scopes").fields().forEachRemaining(e -> out.put("official " + e.getKey(), List.of(e.getValue().toString())));
        off.path("tradeContributions").path("trades").fields().forEachRemaining(e -> out.put("official trade " + e.getKey(),
                List.of(e.getValue().path("nettingSet").asText() + " " + e.getValue().path("ee"))));
        out.put("official record", List.of(off.path("runId").asText(), off.path("confidence").asText(), off.path("collateralModel").asText(),
                String.valueOf(off.path("scopes").size()), String.valueOf(off.path("tradeContributions").path("trades").size())));
    }

    static String cut(List<String> rows) {
        String s = String.valueOf(rows);
        return s.substring(0, Math.min(600, s.length()));
    }
}
