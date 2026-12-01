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

import com.ash.drishti.it.RouteShapes.Case;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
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
        SideBySide.requireRiskJars(jars);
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

    /**
     * The scopes the recorded cases leave out, asked on both paths of this server and compared live: a netting set and a counterparty the
     * reference knows that the run does not cover ({@code noPaths} in the tree: the same status, code and words, the explorer's "never an old
     * figure" box reads them), a name the date does not hold, and a trade (its {@code trade} block, by which the explorer opens it in its
     * netting set: every in-tree key on the engine path).
     */
    @TestFactory
    List<DynamicTest> scopesWithoutPathsAndATradeAnswerAsInTree() throws Exception {
        JsonNode t = server.get(BASE + "/tree?asOf=" + DATE + "&path=in-tree");
        List<String> scopes = new ArrayList<>();
        String nset = null;
        String cpty = null;
        String covered = null;
        for (JsonNode g : t.path("groups")) {
            for (JsonNode cp : g.path("children")) {
                if (cpty == null && cp.path("noPaths").asBoolean()) {
                    cpty = cp.path("scope").asText();
                }
                for (JsonNode ns : cp.path("children")) {
                    if (nset == null && ns.path("noPaths").asBoolean()) {
                        nset = ns.path("scope").asText();
                    }
                    if (covered == null && !ns.path("noPaths").asBoolean() && !cp.path("noPaths").asBoolean()) {
                        covered = ns.path("scope").asText();
                    }
                }
            }
        }
        org.assertj.core.api.Assertions.assertThat(nset).as("the shapes' lake leaves a netting set without paths").isNotNull();
        org.assertj.core.api.Assertions.assertThat(cpty).as("the shapes' lake leaves a counterparty without paths").isNotNull();
        scopes.add(nset);
        scopes.add(cpty);
        scopes.add("NSET:NS-NOT-ON-THE-DATE");
        List<DynamicTest> out = new ArrayList<>();
        for (String sc : scopes) {
            out.add(DynamicTest.dynamicTest("no paths: " + sc, () -> {
                String q = BASE + "/scope?asOf=" + DATE + "&scope=" + enc(sc) + "&path=";
                PackagedServer.Answer in = server.exchange("GET", q + "in-tree", null);
                PackagedServer.Answer en = server.exchange("GET", q + "engine", null);
                org.assertj.core.api.Assertions.assertThat(in.status()).as("in-tree " + sc + ": " + in.text()).isEqualTo(404);
                org.assertj.core.api.Assertions.assertThat(en.status()).as("engine " + sc + ": " + en.text()).isEqualTo(in.status());
                org.assertj.core.api.Assertions.assertThat(en.json().path("code").asText()).as(sc).isEqualTo(in.json().path("code").asText());
                org.assertj.core.api.Assertions.assertThat(en.json().path("detail").asText()).as(sc).isEqualTo(in.json().path("detail").asText());
            }));
        }
        JsonNode tr = server.get(BASE + "/scope/contributions?asOf=" + DATE + "&scope=" + enc(covered) + "&by=trade&path=in-tree");
        String trade = "TRD:" + tr.path("rows").path(0).path("key").asText("");
        out.add(DynamicTest.dynamicTest("a trade: " + trade, () -> {
            String q = BASE + "/scope?asOf=" + DATE + "&scope=" + enc(trade) + "&path=";
            PackagedServer.Answer in = server.exchange("GET", q + "in-tree", null);
            PackagedServer.Answer en = server.exchange("GET", q + "engine", null);
            org.assertj.core.api.Assertions.assertThat(in.status()).as("in-tree " + trade + ": " + in.text()).isEqualTo(200);
            org.assertj.core.api.Assertions.assertThat(in.json().path("trade").isObject()).as("in-tree's trade block of " + trade).isTrue();
            List<String> added = new ArrayList<>();
            org.assertj.core.api.Assertions.assertThat(RouteShapes.differences(RouteShapes.snapshot(in), en, added)).as(trade + " on path=engine").isEmpty();
            org.assertj.core.api.Assertions.assertThat(en.json().path("trade")).as("the engine's trade block of " + trade).isEqualTo(in.json().path("trade"));
        }));
        return out;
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
            c.add(Case.get("exposure-scope", key + "-default", BASE + "/scope" + q, null));
            c.add(Case.get("exposure-scope", key + "-collateral-none", BASE + "/scope" + q + "&collateral=none", null));
            c.add(Case.get("exposure-scope", key + "-collateral-current", BASE + "/scope" + q + "&collateral=current", null));
            c.add(Case.get("exposure-scope", key + "-q99", BASE + "/scope" + q + "&q=0.99", null));
            c.add(Case.get("exposure-profile", key + "-default", BASE + "/scope/profile" + q, null));
            c.add(Case.get("exposure-profile", key + "-dates-all", BASE + "/scope/profile" + q + "&dates=all", null));
            c.add(Case.get("exposure-profile", key + "-csv", BASE + "/scope/profile" + q + "&format=csv", null));
            c.add(Case.get("exposure-profile", key + "-jsonl", BASE + "/scope/profile" + q + "&format=jsonl", null));
            c.add(Case.get("exposure-distribution", key + "-default", BASE + "/scope/distribution" + q, null));
            c.add(Case.get("exposure-distribution", key + "-bands", BASE + "/scope/distribution" + q + "&bands=true&bins=10", null));
        }
        JsonNode head = s.get(BASE + "/scope?asOf=" + DATE + "&scope=BANK&path=in-tree");
        String run = head.path("runId").asText("");
        if (!run.isEmpty()) {
            c.add(Case.get("exposure-scope", "BANK-named-run", BASE + "/scope?asOf=" + DATE + "&scope=BANK&run=" + enc(run), null));
            c.add(Case.get("exposure-scope", "BANK-strict", BASE + "/scope?asOf=" + DATE + "&scope=BANK&strict=true", null));
        }
        c.add(Case.get("exposure-scope", "path-segment-BANK", BASE + "/scopes/BANK?asOf=" + DATE, null));
        // the parts
        String cont = BASE + "/scope/contributions?asOf=" + DATE + "&scope=";
        for (String by : List.of("nettingSet", "legalEntity", "asset", "none", "child")) {
            c.add(Case.get("exposure-contributions", "BANK-by-" + by, cont + "BANK&by=" + by.replaceAll("([A-Z])", "-$1").toLowerCase(), null));
        }
        c.add(Case.get("exposure-contributions", "BANK-by-counterparty", cont + "BANK&by=counterparty", null));
        if (nset != null) {
            c.add(Case.get("exposure-contributions", "NSET-by-trade", cont + enc(nset) + "&by=trade", null));
            c.add(Case.get("exposure-contributions", "CPTY-by-nettingSet-alone", cont + enc(cpty) + "&by=netting-set&alone=true", null));
            c.add(Case.get("exposure-contributions", "CPTY-by-nettingSet-profile", cont + enc(cpty) + "&by=netting-set&profile=true", null));
        }
        c.add(Case.get("exposure-contributions", "BANK-figure-pfe", cont + "BANK&figure=PFE", null));
        // the tree
        c.add(Case.get("exposure-tree", "default", BASE + "/tree?asOf=" + DATE, null));
        c.add(Case.get("exposure-tree", "q99", BASE + "/tree?asOf=" + DATE + "&q=0.99", null));
        // the what-if: paths, addon (a proxy), two candidates
        String addon = "{\"tradeId\":\"C-RATES\",\"assetClass\":\"Rates\",\"notional\":1.0E8,\"maturityDate\":\"2031-09-30\",\"mtm\":1500000.0}";
        c.add(Case.post("exposure-what-if", "BANK-addon", BASE + "/what-if?asOf=" + DATE, "{\"scope\":\"BANK\",\"method\":\"addon\",\"candidates\":[" + addon + "]}", null));
        if (nset != null) {
            JsonNode tr = s.get(cont + enc(nset) + "&by=trade&path=in-tree");
            String trade = tr.path("rows").path(0).path("key").asText("");
            if (!trade.isEmpty()) {
                String into = "{\"tradeId\":\"C-COPY\",\"nettingSet\":\"" + nsetId + "\",\"paths\":{\"copyOf\":\"" + trade + "\",\"factor\":1.0}}";
                String own = "{\"tradeId\":\"C-HALF\",\"paths\":{\"copyOf\":\"" + trade + "\",\"factor\":-0.5},\"mtm\":250000.0}";
                c.add(Case.post("exposure-what-if", "CPTY-paths-into", BASE + "/what-if?asOf=" + DATE, "{\"scope\":\"" + cpty + "\",\"method\":\"paths\",\"candidates\":[" + into + "]}", null));
                c.add(Case.post("exposure-what-if", "CPTY-paths-both-q99", BASE + "/what-if?asOf=" + DATE, "{\"scope\":\"" + cpty
                        + "\",\"method\":\"paths\",\"candidates\":[" + into + "," + own + "],\"q\":0.99,\"collateral\":\"none\"}", null));
                // pre-deal: LIKE a template (exact), a proxy, a supplied MtM
                c.add(Case.post("exposure-predeal", "like-exact", BASE + "/predeal?asOf=" + DATE, "{\"counterparty\":\"" + cptyId + "\",\"like\":\"" + trade + "\"}", null));
                c.add(Case.post("exposure-predeal", "like-reverse-100m", BASE + "/predeal?asOf=" + DATE, "{\"counterparty\":\"" + cptyId + "\",\"like\":\"" + trade
                        + "\",\"notional\":\"100m\",\"side\":\"REVERSE\",\"nettingSet\":\"" + nsetId + "\"}", null));
            }
            c.add(Case.post("exposure-predeal", "proxy", BASE + "/predeal?asOf=" + DATE, "{\"counterparty\":\"" + cptyId
                    + "\",\"assetClass\":\"Rates\",\"notional\":\"50m\",\"maturity\":\"2031-09-30\"}", null));
            c.add(Case.post("exposure-predeal", "supplied-mtm", BASE + "/predeal?asOf=" + DATE, "{\"counterparty\":\"" + cptyId
                    + "\",\"assetClass\":\"Rates\",\"notional\":\"50m\",\"maturity\":\"2031-09-30\",\"mtm\":1500000}", null));
        }
        // captures: the figures of the scope as saved
        c.add(Case.post("exposure-captures", "BANK", BASE + "/captures?asOf=" + DATE, "{\"scope\":\"BANK\",\"note\":\"shape\"}", null).created());
        // the routes with no engine branch: recorded once (the same on either path)
        for (String r : List.of("/status", "/retention", "/captures")) {
            c.add(Case.get("exposure-unswitched", r.replaceAll("[/?=&:~ ]", "_"), BASE + r, null));
        }
        return c;
    }
}
