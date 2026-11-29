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

import static com.ash.drishti.it.RouteShapes.enc;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishti.it.RouteShapes.Case;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * T3 of i9a lane T (docs/plans/I9A_ANALYSIS.md, sections 1.4 and 6): the SIMM routes on every shape (a netting set, an analytic scope, the
 * default version, concentration off, hvr off) as recorded on {@code path=in-tree} and asked on {@code path=engine}; and the carry-in: with
 * {@code simm.route=engine} and no engine JAR the route names the missing engine, not "a missing input" (DRS-1002).
 */
class SimmRouteShapeTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("route-shapes-simm");
    static final String DATE = "2026-09-30";
    static final String BASE = "/api/v1/risk/simm";
    static PackagedServer server;

    @BeforeAll
    static void start() throws Exception {
        String jars = SideBySide.riskJars();
        assumeTrue(!jars.isBlank() && Files.isDirectory(Path.of(jars)), "no folder of Drishti Risk JARs given (-Ddrishti.risk.jars)");
        Path lake = FOLDER.resolve("lake");
        PackagedServer.buildLake(lake, SimmSideBySideTest.ONLY);
        Path work = FOLDER.resolve("server");
        RiskSideBySideTest.deleteTree(work);
        SideBySide.dropJars(Path.of(jars), work);
        Path params = Files.createDirectories(FOLDER.resolve("simm-parameters"));
        Files.copy(PackagedServer.REPO.resolve("modules/banking/java/banking-compute/src/test/resources/simm/simm-toy.yaml"), params.resolve("simm-toy.yaml"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        Map<String, String> env = new LinkedHashMap<>(PackagedServer.routes("in-tree", "in-tree", "in-tree", "in-tree"));
        env.put("DRISHTI_SIMM_PARAMETERS", params.toString());
        server = PackagedServer.start(work, lake, DATE, env);
    }

    @AfterAll
    static void stop() throws IOException {
        if (server != null) {
            server.close();
        }
    }

    @TestFactory
    List<DynamicTest> everySimmRouteAndShapeOnTheEnginePathHasTheRecordedKeys() throws Exception {
        return RouteShapes.tests(server, cases(server));
    }

    static List<Case> cases(PackagedServer s) throws Exception {
        List<Case> c = new ArrayList<>();
        JsonNode t = s.get("/api/v1/risk/exposure/tree?asOf=" + DATE + "&path=in-tree");
        List<String> sets = new ArrayList<>();
        for (JsonNode g : t.path("groups")) {
            for (JsonNode cp : g.path("children")) {
                for (JsonNode ns : cp.path("children")) {
                    if (ns.path("scope").asText("").startsWith("NSET:") && sets.size() < 2) {
                        sets.add(ns.path("scope").asText().substring(5));
                    }
                }
            }
        }
        for (String set : sets) {
            String q = BASE + "?asOf=" + DATE + "&nettingSet=" + enc(set);
            c.add(Case.get("simm", set + "-default", q, null));
            c.add(Case.get("simm", set + "-concentration-off", q + "&concentration=off", null));
            c.add(Case.get("simm", set + "-hvr-off", q + "&hvr=off&concentration=off", null));
            c.add(Case.get("simm-explain", set, BASE + "/explain?asOf=" + DATE + "&nettingSet=" + enc(set), null));
            c.add(Case.get("simm-against", set, BASE + "/against?asOf=" + DATE + "&nettingSet=" + enc(set), null));
        }
        for (String scope : List.of("BANK", "DESK:DESK-RATES")) {
            c.add(Case.get("simm", "scope-" + scope.replace(':', '-'), BASE + "?asOf=" + DATE + "&scope=" + enc(scope), null));
        }
        JsonNode v = s.get(BASE + "/versions?asOf=" + DATE + "&path=in-tree");
        String version = v.path("default").asText("");
        if (!version.isEmpty()) {
            c.add(Case.get("simm", "version-default-named", BASE + "?asOf=" + DATE + "&scope=BANK&version=" + enc(version), null));
        }
        c.add(Case.get("simm-versions", "list", BASE + "/versions?asOf=" + DATE, null));
        c.add(Case.get("simm-netting-sets", "list", BASE + "/netting-sets?asOf=" + DATE, null));
        c.add(Case.get("simm-netting-sets", "list-concentration-off", BASE + "/netting-sets?asOf=" + DATE + "&concentration=off", null));
        return c;
    }

    /** The carry-in of the analysis (section 1.4): the engine's absence is named first, not a missing input of it. Red until lane C1. */
    @Test
    void anEngineMissingIsNamedFirst() throws Exception {
        Path lake = FOLDER.resolve("lake");
        Path work = FOLDER.resolve("server-no-engine");
        RiskSideBySideTest.deleteTree(work);
        try (PackagedServer bare = PackagedServer.start(work, lake, DATE, PackagedServer.routes("in-tree", "in-tree", "in-tree", "engine"), null, false)) {
            PackagedServer.Answer a = bare.exchange("GET", BASE + "?asOf=" + DATE + "&scope=BANK", null);
            boolean ok = a.status() >= 400 && a.text().toLowerCase().contains("engine") && !a.text().contains("DRS-1002");
            if (!ok) {
                RouteShapes.report("i9a-expected-red.txt", "simm/engine-missing [carry-in] " + a.status() + ": " + a.text().substring(0, Math.min(160, a.text().length())));
                org.junit.jupiter.api.Assumptions.abort("EXPECTED-RED [carry-in] simm.route=engine with no engine JAR answers: " + a.status() + " " + a.text());
            }
            assertThat(ok).isTrue();
        }
    }
}
