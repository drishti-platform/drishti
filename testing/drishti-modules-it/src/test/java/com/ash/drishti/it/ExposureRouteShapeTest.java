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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishti.it.RouteShapes.Case;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * T2 of i9a lane T (docs/plans/I9A_ANALYSIS.md, sections 1.3, 3.2 and 6): every exposure route on every shape (scope kinds, {@code q},
 * {@code collateral}, {@code run}, {@code dates=all}, the CSV and JSON Lines files, contributions by five groupings, {@code alone} and
 * {@code profile}, the what-if methods, the pre-deal kinds) as recorded on {@code path=in-tree} and asked on {@code path=engine}
 * ({@link RouteShapes}); the cause X1 to X6 of the cases the engine refuses today. A viewer limited by exposure access levels (X5) needs a signed-in
 * identity this server does not have: its cases are in the browser file of lane C2 (D2).
 */
class ExposureRouteShapeTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("route-shapes-ccr");
    static final String DATE = "2026-09-30";
    static final String BASE = "/api/v1/risk/exposure";
    static PackagedServer server;

    @BeforeAll
    static void start() throws Exception {
        String jars = SideBySide.riskJars();
        assumeTrue(!jars.isBlank() && Files.isDirectory(Path.of(jars)), "no folder of Drishti Risk JARs given (-Ddrishti.risk.jars)");
        Path lake = FOLDER.resolve("lake");
        PackagedServer.buildLake(lake, ExposureSideBySideTest.ONLY);
        Path work = FOLDER.resolve("server");
        RiskSideBySideTest.deleteTree(work);
        SideBySide.dropJars(Path.of(jars), work);
        server = PackagedServer.start(work, lake, DATE, PackagedServer.routes("in-tree", "in-tree", "in-tree", "in-tree"));
    }

    @AfterAll
    static void stop() throws IOException {
        if (server != null) {
            server.close();
        }
    }

    @TestFactory
    List<DynamicTest> everyExposureRouteAndShapeOnTheEnginePathHasTheRecordedKeys() throws Exception {
        return RouteShapes.tests(server, cases(server));
    }

    static List<Case> cases(PackagedServer s) throws Exception {
        List<Case> c = new ArrayList<>();
        JsonNode t = s.get(BASE + "/tree?asOf=" + DATE + "&path=in-tree");
        String le = t.path("legalEntities").path(0).path("scope").asText("");
        String cpty = null;
        String nset = null;
        String nsetId = null;
        String cptyId = null;
        for (JsonNode g : t.path("groups")) {
            for (JsonNode cp : g.path("children")) {
                for (JsonNode ns : cp.path("children")) {
                    if (nset == null && !ns.path("noPaths").asBoolean() && !cp.path("noPaths").asBoolean()) {
                        cpty = cp.path("scope").asText();
                        cptyId = cp.path("id").asText();
                        nset = ns.path("scope").asText();
                        nsetId = ns.path("id").asText();
                    }
                }
            }
        }
        List<String[]> scopes = new ArrayList<>();
        scopes.add(new String[] {"BANK", "BANK"});
        if (!le.isEmpty()) {
            scopes.add(new String[] {"LE", le});
        }
        if (cpty != null) {
            scopes.add(new String[] {"CPTY", cpty});
            scopes.add(new String[] {"NSET", nset});
        }
        // the headline and the profile
        for (String[] sc : scopes) {
            String q = "?asOf=" + DATE + "&scope=" + enc(sc[1]);
            String key = sc[0];
            c.add(Case.get("exposure-scope", key + "-default", BASE + "/scope" + q, "X-shape"));
            c.add(Case.get("exposure-scope", key + "-collateral-none", BASE + "/scope" + q + "&collateral=none", "X-shape"));
            c.add(Case.get("exposure-scope", key + "-collateral-current", BASE + "/scope" + q + "&collateral=current", "X-shape"));
            c.add(Case.get("exposure-scope", key + "-q99", BASE + "/scope" + q + "&q=0.99", "X-shape"));
            c.add(Case.get("exposure-profile", key + "-default", BASE + "/scope/profile" + q, "X-shape"));
            c.add(Case.get("exposure-profile", key + "-dates-all", BASE + "/scope/profile" + q + "&dates=all", "X2"));
            c.add(Case.get("exposure-profile", key + "-csv", BASE + "/scope/profile" + q + "&format=csv", "X2"));
            c.add(Case.get("exposure-profile", key + "-jsonl", BASE + "/scope/profile" + q + "&format=jsonl", "X2"));
            c.add(Case.get("exposure-distribution", key + "-default", BASE + "/scope/distribution" + q, null));
            c.add(Case.get("exposure-distribution", key + "-bands", BASE + "/scope/distribution" + q + "&bands=true&bins=10", null));
        }
        JsonNode head = s.get(BASE + "/scope?asOf=" + DATE + "&scope=BANK&path=in-tree");
        String run = head.path("runId").asText("");
        if (!run.isEmpty()) {
            c.add(Case.get("exposure-scope", "BANK-named-run", BASE + "/scope?asOf=" + DATE + "&scope=BANK&run=" + enc(run), "X1"));
            c.add(Case.get("exposure-scope", "BANK-strict", BASE + "/scope?asOf=" + DATE + "&scope=BANK&strict=true", "X1"));
        }
        c.add(Case.get("exposure-scope", "path-segment-BANK", BASE + "/scopes/BANK?asOf=" + DATE, "X-shape"));
        // the parts
        String cont = BASE + "/scope/contributions?asOf=" + DATE + "&scope=";
        for (String by : List.of("nettingSet", "legalEntity", "asset", "none", "child")) {
            c.add(Case.get("exposure-contributions", "BANK-by-" + by, cont + "BANK&by=" + by.replaceAll("([A-Z])", "-$1").toLowerCase(), "X-shape"));
        }
        c.add(Case.get("exposure-contributions", "BANK-by-counterparty", cont + "BANK&by=counterparty", "X6"));
        if (nset != null) {
            c.add(Case.get("exposure-contributions", "NSET-by-trade", cont + enc(nset) + "&by=trade", "X6"));
            c.add(Case.get("exposure-contributions", "CPTY-by-nettingSet-alone", cont + enc(cpty) + "&by=netting-set&alone=true", "X4"));
            c.add(Case.get("exposure-contributions", "CPTY-by-nettingSet-profile", cont + enc(cpty) + "&by=netting-set&profile=true", "X4"));
        }
        c.add(Case.get("exposure-contributions", "BANK-figure-pfe", cont + "BANK&figure=PFE", "X-shape"));
        // the tree
        c.add(Case.get("exposure-tree", "default", BASE + "/tree?asOf=" + DATE, "X-shape"));
        c.add(Case.get("exposure-tree", "q99", BASE + "/tree?asOf=" + DATE + "&q=0.99", "X-shape"));
        // the what-if: paths, addon (a proxy), two candidates
        String addon = "{\"tradeId\":\"C-RATES\",\"assetClass\":\"Rates\",\"notional\":1.0E8,\"maturityDate\":\"2031-09-30\",\"mtm\":1500000.0}";
        c.add(Case.post("exposure-what-if", "BANK-addon", BASE + "/what-if?asOf=" + DATE, "{\"scope\":\"BANK\",\"method\":\"addon\",\"candidates\":[" + addon + "]}", "X-shape"));
        if (nset != null) {
            JsonNode tr = s.get(cont + enc(nset) + "&by=trade&path=in-tree");
            String trade = tr.path("rows").path(0).path("key").asText("");
            if (!trade.isEmpty()) {
                String into = "{\"tradeId\":\"C-COPY\",\"nettingSet\":\"" + nsetId + "\",\"paths\":{\"copyOf\":\"" + trade + "\",\"factor\":1.0}}";
                String own = "{\"tradeId\":\"C-HALF\",\"paths\":{\"copyOf\":\"" + trade + "\",\"factor\":-0.5},\"mtm\":250000.0}";
                c.add(Case.post("exposure-what-if", "CPTY-paths-into", BASE + "/what-if?asOf=" + DATE, "{\"scope\":\"" + cpty + "\",\"method\":\"paths\",\"candidates\":[" + into + "]}", "X-shape"));
                c.add(Case.post("exposure-what-if", "CPTY-paths-both-q99", BASE + "/what-if?asOf=" + DATE, "{\"scope\":\"" + cpty
                        + "\",\"method\":\"paths\",\"candidates\":[" + into + "," + own + "],\"q\":0.99,\"collateral\":\"none\"}", "X-shape"));
                // pre-deal: LIKE a template (exact), a proxy, a supplied MtM
                c.add(Case.post("exposure-predeal", "like-exact", BASE + "/predeal?asOf=" + DATE, "{\"counterparty\":\"" + cptyId + "\",\"like\":\"" + trade + "\"}", "X-shape"));
                c.add(Case.post("exposure-predeal", "like-reverse-100m", BASE + "/predeal?asOf=" + DATE, "{\"counterparty\":\"" + cptyId + "\",\"like\":\"" + trade
                        + "\",\"notional\":\"100m\",\"side\":\"REVERSE\",\"nettingSet\":\"" + nsetId + "\"}", "X-shape"));
            }
            c.add(Case.post("exposure-predeal", "proxy", BASE + "/predeal?asOf=" + DATE, "{\"counterparty\":\"" + cptyId
                    + "\",\"assetClass\":\"Rates\",\"notional\":\"50m\",\"maturity\":\"2031-09-30\"}", "X3"));
            c.add(Case.post("exposure-predeal", "supplied-mtm", BASE + "/predeal?asOf=" + DATE, "{\"counterparty\":\"" + cptyId
                    + "\",\"assetClass\":\"Rates\",\"notional\":\"50m\",\"maturity\":\"2031-09-30\",\"mtm\":1500000}", "X3"));
        }
        // captures: the figures of the scope as saved
        c.add(Case.post("exposure-captures", "BANK", BASE + "/captures?asOf=" + DATE, "{\"scope\":\"BANK\",\"note\":\"shape\"}", "X-shape").created());
        // the routes with no engine branch: recorded once (the same on either path)
        for (String r : List.of("/status", "/retention", "/captures")) {
            c.add(Case.get("exposure-unswitched", r.replaceAll("[/?=&:~ ]", "_"), BASE + r, null));
        }
        return c;
    }
}
