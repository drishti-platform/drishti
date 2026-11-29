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
 * T1 of i9a lane T (docs/plans/I9A_ANALYSIS.md, sections 1.1 and 6): every VaR route of the engine family on every shape the pages and the
 * tools ask, as the packaged server of i8 answers it on {@code path=in-tree} (recorded, {@link RouteShapes}) and on {@code path=engine}
 * (the key tree equals the recorded one, additions allowed; status 200; the figures by name). The cases the engine is short for carry the cause
 * of section 3.1 and are reported expected-red until the lane that closes the cause lands; the rest are green now and stay green.
 */
class VarRouteShapeTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("route-shapes-var");
    static final String DATE = "2026-09-30";
    static final String HEAD = "/api/v1/risk/var/scope?asOf=" + DATE + "&scope=";
    /** The headline's keys the engine path does not build (finding 3 of the analysis): the one shaper of lane B closes them. */
    static final String SHAPER = "V14";
    static PackagedServer server;

    @BeforeAll
    static void start() throws Exception {
        String jars = SideBySide.riskJars();
        assumeTrue(!jars.isBlank() && Files.isDirectory(Path.of(jars)), "no folder of Drishti Risk JARs given (-Ddrishti.risk.jars)");
        Path lake = FOLDER.resolve("lake");
        PackagedServer.buildLake(lake, PackagedVarGoldenTest.ONLY);
        Path work = FOLDER.resolve("server");
        RiskSideBySideTest.deleteTree(work);
        SideBySide.dropJars(Path.of(jars), work);
        server = PackagedServer.start(work, lake, DATE, PackagedServer.routes("in-tree", "in-tree", "in-tree", "in-tree"));
        for (String d : List.of("2026-09-29", DATE)) {                      // the official records the history, backtesting and statistics read
            server.post("/api/v1/risk/var/official?asOf=" + d, "{}");
        }
    }

    @AfterAll
    static void stop() throws IOException {
        if (server != null) {
            server.close();
        }
    }

    @TestFactory
    List<DynamicTest> everyRouteAndShapeOnTheEnginePathHasTheRecordedKeys() throws Exception {
        return RouteShapes.tests(server, cases(server));
    }

    /** The cases of every route (about 100): the ids of positions and trades are discovered from the in-tree answers. */
    static List<Case> cases(PackagedServer s) throws Exception {
        List<Case> c = new ArrayList<>();
        String bank = "NODE:MGMT~BANK";
        // the headline: the scopes x the lenses
        String[][] lenses = {{"offered", ""}, {"window250", "&window=250"}, {"conf975", "&confidence=0.975"}, {"esconf", "&es-confidence=0.95"},
            {"10d-sqrt", "&horizon=10d"}, {"10d-sum", "&horizon=10d&method=sum"}, {"stressed", "&set=stressed"}, {"eur", "&ccy=EUR"},
            {"parametric-off", "&parametric=false"}, {"matured", "&matured=true"}};
        for (String[] l : lenses) {
            c.add(Case.get("var-headline", "BANK-" + l[0], HEAD + enc(bank) + l[1], headlineCause(l[0], true)));
        }
        for (String[] l : lenses) {
            if (List.of("offered", "window250", "conf975", "10d-sqrt", "stressed", "eur", "matured").contains(l[0])) {
                c.add(Case.get("var-headline", "DESK-RATES-" + l[0], HEAD + enc("DESK:RATES") + l[1], headlineCause(l[0], false)));
            }
        }
        for (String[] l : List.of(new String[] {"offered", ""}, new String[] {"10d-sqrt", "&horizon=10d"}, new String[] {"eur", "&ccy=EUR"})) {
            c.add(Case.get("var-headline", "NODE-DESK-RATES-" + l[0], HEAD + enc("NODE:MGMT~DESK-RATES") + l[1], headlineCause(l[0], true)));
            c.add(Case.get("var-headline", "PORT-" + l[0], HEAD + enc("PORT:PF-USD-RATES") + l[1], headlineCause(l[0], false)));
            c.add(Case.get("var-headline", "expression-" + l[0], HEAD + enc("BANK - DESK:RATES") + l[1], headlineCause(l[0], false)));
            c.add(Case.get("var-headline", "list-" + l[0], HEAD + enc("DESK:RATES + DESK:FX") + l[1], headlineCause(l[0], false)));
        }
        List<String> pos = keys(s, "/api/v1/risk/var/scope/contributions?asOf=" + DATE + "&parametric=false&by=position&scope=" + enc("DESK:RATES"));
        List<String> trd = pos.isEmpty() ? List.of() : keys(s, "/api/v1/risk/var/scope/contributions?asOf=" + DATE + "&parametric=false&by=trade&scope=" + enc("POS:" + pos.get(0)));
        String posScope = pos.isEmpty() ? null : "POS:" + pos.get(0);
        String trdScope = trd.isEmpty() ? null : "TRD:" + trd.get(0);
        for (String[] sc : new String[][] {{"POS", posScope}, {"TRD", trdScope}}) {
            if (sc[1] != null) {
                c.add(Case.get("var-headline", sc[0] + "-offered", HEAD + enc(sc[1]), SHAPER));
                c.add(Case.get("var-headline", sc[0] + "-10d", HEAD + enc(sc[1]) + "&horizon=10d", "V1"));
            }
        }
        c.add(Case.get("var-headline", "path-segment-BANK", "/api/v1/risk/var/scopes/" + enc(bank) + "?asOf=" + DATE, null));    // no engine branch: the same answer
        // the path of the scenarios
        for (String[] l : List.of(new String[] {"offered", ""}, new String[] {"10d-sum", "&horizon=10d&method=sum"}, new String[] {"stressed", "&set=stressed"},
                new String[] {"matured", "&matured=true"}, new String[] {"eur", "&ccy=EUR"})) {
            c.add(Case.get("var-path", "BANK-" + l[0], "/api/v1/risk/var/scope/path?asOf=" + DATE + "&parametric=false&size=20&scope=" + enc(bank) + l[1],
                    l[0].equals("offered") || l[0].equals("eur") ? SHAPER : l[0].equals("matured") ? "V3" : "V1"));
        }
        c.add(Case.get("var-path", "DESK-RATES-offered", "/api/v1/risk/var/scope/path?asOf=" + DATE + "&parametric=false&size=20&scope=" + enc("DESK:RATES"), SHAPER));
        c.add(Case.get("var-path", "BANK-exact", "/api/v1/risk/var/scope/path?asOf=" + DATE + "&parametric=false&size=20&exact=true&scope=" + enc(bank), SHAPER));
        if (posScope != null) {
            c.add(Case.get("var-path", "POS-offered", "/api/v1/risk/var/scope/path?asOf=" + DATE + "&parametric=false&size=20&scope=" + enc(posScope), SHAPER));
        }
        // the history
        c.add(Case.get("var-history", "BANK-replay", "/api/v1/risk/var/scope/history?asOf=" + DATE + "&scope=" + enc(bank), SHAPER));
        c.add(Case.get("var-history", "DESK-RATES-replay", "/api/v1/risk/var/scope/history?asOf=" + DATE + "&scope=" + enc("DESK:RATES"), SHAPER));
        c.add(Case.get("var-history", "BANK-official-eur", "/api/v1/risk/var/scope/history?asOf=" + DATE + "&ccy=EUR&scope=" + enc(bank), "V11"));
        c.add(Case.get("var-history", "BANK-lens-10d", "/api/v1/risk/var/scope/history?asOf=" + DATE + "&horizon=10d&scope=" + enc(bank), "V1"));
        c.add(Case.get("var-history", "BANK-lens-stressed", "/api/v1/risk/var/scope/history?asOf=" + DATE + "&set=stressed&scope=" + enc(bank), "V1"));
        // the parts: by x lens
        String cont = "/api/v1/risk/var/scope/contributions?asOf=" + DATE + "&parametric=false&scope=";
        c.add(Case.get("var-contributions", "BANK-child", cont + enc(bank) + "&by=child", SHAPER));
        c.add(Case.get("var-contributions", "BANK-default", cont + enc(bank), SHAPER));
        c.add(Case.get("var-contributions", "DESK-RATES-position", cont + enc("DESK:RATES") + "&by=position", "V5"));
        c.add(Case.get("var-contributions", "DESK-RATES-trade", cont + enc("DESK:RATES") + "&by=trade", "V5"));
        c.add(Case.get("var-contributions", "BANK-desk", cont + enc(bank) + "&by=desk", "V5"));
        c.add(Case.get("var-contributions", "BANK-book", cont + enc(bank) + "&by=book", "V5"));
        c.add(Case.get("var-contributions", "BANK-attribute-currency", cont + enc(bank) + "&by=currency", "V5"));
        c.add(Case.get("var-contributions", "BANK-scenario", cont + enc(bank) + "&by=child&scenario=" + enc("2026-09-29"), "V6"));
        c.add(Case.get("var-contributions", "BANK-lens-10d", cont + enc(bank) + "&by=child&horizon=10d", "V1"));
        c.add(Case.get("var-contributions", "BANK-lens-stressed", cont + enc(bank) + "&by=child&set=stressed", "V1"));
        c.add(Case.get("var-contributions", "BANK-matrix", cont + enc(bank) + "&by=child&matrix=true", SHAPER));
        c.add(Case.get("var-contributions", "BANK-parametric", "/api/v1/risk/var/scope/contributions?asOf=" + DATE + "&by=child&scope=" + enc(bank), SHAPER));
        if (posScope != null) {
            c.add(Case.get("var-contributions", "POS-trade", cont + enc(posScope) + "&by=trade", "V5"));
        }
        c.add(Case.get("var-contributions", "PORT-position", cont + enc("PORT:PF-USD-RATES") + "&by=position", "V5"));
        c.add(Case.get("var-contributions", "list-position", cont + enc("DESK:RATES + DESK:FX") + "&by=position", "V5"));
        // the tree
        String tree = "/api/v1/risk/var/tree?asOf=" + DATE + "&parametric=false";
        for (String h : List.of("MGMT", "LEGAL", "LL")) {
            c.add(Case.get("var-tree", h, tree + "&hierarchy=" + h, SHAPER));
        }
        c.add(Case.get("var-tree", "MGMT-within-basket", tree + "&hierarchy=MGMT&within=" + enc("PORT:PF-USD-RATES"), "V4"));
        c.add(Case.get("var-tree", "MGMT-lens-10d", tree + "&hierarchy=MGMT&horizon=10d", "V1"));
        c.add(Case.get("var-tree", "MGMT-lens-stressed", tree + "&hierarchy=MGMT&set=stressed", "V1"));
        c.add(Case.get("var-tree", "MGMT-matured", tree + "&hierarchy=MGMT&matured=true", "V3"));
        c.add(Case.get("var-tree", "MGMT-eur", tree + "&hierarchy=MGMT&ccy=EUR", SHAPER));
        c.add(Case.get("var-tree", "default-hierarchy", "/api/v1/risk/var/tree?asOf=" + DATE, SHAPER));
        // the what-if
        String items = "\"items\":[{\"copyOf\":\"DESK:FX\",\"factor\":-1},{\"copyOf\":\"DESK:RATES\",\"factor\":0.5}]";
        c.add(Case.post("var-what-if", "BANK-usd", "/api/v1/risk/var/what-if?asOf=" + DATE, "{\"scope\":\"" + bank + "\"," + items + "}", SHAPER));
        c.add(Case.post("var-what-if", "BANK-eur", "/api/v1/risk/var/what-if?asOf=" + DATE + "&ccy=EUR", "{\"scope\":\"" + bank + "\"," + items + "}", "V10"));
        c.add(Case.post("var-what-if", "DESK-RATES-usd", "/api/v1/risk/var/what-if?asOf=" + DATE, "{\"scope\":\"DESK:RATES\"," + items + "}", SHAPER));
        JsonNode first = s.get("/api/v1/risk/var/scope/path?asOf=" + DATE + "&parametric=false&size=1&scope=" + enc(bank) + "&path=in-tree");
        int width = first.path("series").size();
        if (width > 0) {
            StringBuilder p = new StringBuilder();
            for (int j = 0; j < width; j++) {
                p.append(j == 0 ? "" : ",").append((j % 7 - 3) * 125_000.5);
            }
            c.add(Case.post("var-what-if", "BANK-priced", "/api/v1/risk/var/what-if?asOf=" + DATE, "{\"scope\":\"" + bank
                    + "\",\"items\":[{\"label\":\"new swap\",\"pnl\":[" + p + "],\"factor\":2}]}", SHAPER));
        }
        // the regulatory routes: published records only
        for (String scope : List.of(bank, "NODE:MGMT~DESK-RATES")) {
            c.add(Case.get("var-backtesting", scope.replace(':', '-'), "/api/v1/risk/var/backtesting?asOf=" + DATE + "&scope=" + enc(scope), null));
        }
        c.add(Case.get("var-backtesting", "BANK-previous-day", "/api/v1/risk/var/backtesting?asOf=2026-09-29&scope=" + enc(bank), null));
        for (String m : List.of("var", "es", "svar", "ses")) {
            c.add(Case.get("var-statistics", "BANK-" + m, "/api/v1/risk/var/statistics?scope=" + enc(bank) + "&measure=" + m, null));
        }
        c.add(Case.get("var-statistics", "BANK-var-quarter", "/api/v1/risk/var/statistics?scope=" + enc(bank) + "&measure=var&period=FY2026Q4", null));
        // captures and the compare: the records of both paths, then a comparison with now (in-tree id: the compare asks the engine path with it)
        String cap = "{\"scope\":\"" + bank + "\",\"ccy\":\"USD\",\"note\":\"shape\"}";
        c.add(Case.post("var-captures", "BANK-offered", "/api/v1/risk/var/captures?asOf=" + DATE, cap, null).created());
        c.add(Case.post("var-captures", "DESK-RATES-offered", "/api/v1/risk/var/captures?asOf=" + DATE, "{\"scope\":\"DESK:RATES\",\"ccy\":\"USD\",\"note\":\"shape\"}", null).created());
        c.add(Case.post("var-captures", "BANK-lens-10d", "/api/v1/risk/var/captures?asOf=" + DATE, "{\"scope\":\"" + bank + "\",\"ccy\":\"USD\",\"horizon\":\"10d\",\"note\":\"shape\"}", "V1").created());
        PackagedServer.Answer made = s.exchange("POST", "/api/v1/risk/var/captures?asOf=" + DATE + "&path=in-tree", cap);
        if (made.status() == 201 && !made.json().path("id").asText().isEmpty()) {
            c.add(Case.get("var-captures", "compare-with-now", "/api/v1/risk/var/compare?a=" + made.json().path("id").asText() + "&b=now", null));
        }
        // the routes with no engine branch: recorded once, the same on either path
        for (String r : List.of("/api/v1/risk/var/status", "/api/v1/risk/var/currencies", "/api/v1/risk/var/hints?q=DESK", "/api/v1/risk/var/scope/currencies?asOf=" + DATE + "&scope=" + enc(bank),
                "/api/v1/risk/var/matrix?asOf=" + DATE + "&scope=" + enc(bank), "/api/v1/risk/var/scope/matured?asOf=" + DATE + "&scope=" + enc(bank))) {
            c.add(Case.get("var-unswitched", r.replaceAll("^/api/v1/risk/var/", "").replaceAll("[?=&:~ ]", "_"), r, null));
        }
        return c;
    }

    /** The cause the engine is short for on a headline of this lens: the node's own lenses work (offered, window, node 10-day), the rest are named. */
    private static String headlineCause(String lens, boolean node) {
        return switch (lens) {
            case "matured" -> "V3";
            case "10d-sqrt", "10d-sum", "stressed" -> node ? SHAPER : "V1";
            case "conf975", "esconf" -> node ? SHAPER : "V2";
            default -> SHAPER;
        };
    }

    private static List<String> keys(PackagedServer s, String url) throws IOException, InterruptedException {
        PackagedServer.Answer a = s.exchange("GET", url + "&path=in-tree", null);
        return a.status() == 200 ? RouteShapes.column(a.json().path("rows"), "key", 3) : List.of();
    }
}
