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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * T4 of i9a lane T (docs/plans/I9A_ANALYSIS.md, sections 3.1, 3.2 and 6): one case for each of the 39 sites that end a refusal in
 * "path=in-tree" (29 VaR, 10 exposure), named by file, line (at ef4a02f82a) and cause: the request that reaches the site, asked on
 * {@code path=engine}, must answer 200 and name no "path=in-tree" in its body. Reported expected-red with the cause until the lane that closes it
 * lands (the site list only shrinks). A site that no request of the tables can reach (a setting, an internal disagreement of the engine's records
 * and the host's) asks the representative request of its cause and is kept by {@link NoInTreeRefusalLiteralTest}, the source guard.
 */
class RefusalsClosedTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("refusals-closed");
    static final String DATE = "2026-09-30";
    static final String V = "/api/v1/risk/var";
    static final String X = "/api/v1/risk/exposure";
    static PackagedServer server;
    static final Map<String, PackagedServer.Answer> ANSWERED = new HashMap<>();

    /** {file, line, cause}: the sites of the analysis, section 3.1 (VaR) and 3.2 (exposure). */
    static final String[][] SITES = {
        {"VarController", "175", "V3"}, {"VarController", "205", "V9"}, {"VarController", "315", "V8"}, {"VarController", "329", "V1"},
        {"VarController", "381", "V1"}, {"VarController", "406", "V6"}, {"VarController", "475", "V13"}, {"VarController", "576", "V4"},
        {"VarController", "583", "V9"},
        {"VarEnginePath", "236", "V2"}, {"VarEnginePath", "307", "V1"}, {"VarEnginePath", "372", "V5"}, {"VarEnginePath", "735", "V11"},
        {"VarEnginePath", "765", "V13"}, {"VarEnginePath", "840", "V13"}, {"VarEnginePath", "848", "V12"}, {"VarEnginePath", "871", "V13"},
        {"VarEnginePath", "878", "V13"}, {"VarEnginePath", "961", "V12"}, {"VarEnginePath", "1008", "V13"}, {"VarEnginePath", "1018", "V13"},
        {"VarEnginePath", "1140", "V5"}, {"VarEnginePath", "1153", "V7"}, {"VarEnginePath", "1162", "V13"}, {"VarEnginePath", "1309", "V10"},
        {"VarEnginePath", "1637", "V8"},
        {"VarRegulatoryController", "112", "V13"}, {"VarCaptures", "85", "V1"}, {"VarCaptures", "244", "V1"},
        {"ExposureController", "127", "X2"}, {"ExposureEnginePath", "101", "X1"}, {"ExposureEnginePath", "218", "X3"},
        {"ExposureEnginePath", "307", "X4"}, {"ExposureEnginePath", "312", "X5"}, {"ExposureEnginePath", "332", "X6"},
        {"ExposureEnginePath", "415", "X5"}, {"ExposureEnginePath", "901", "X5"}, {"ExposureEnginePath", "1268", "X5"},
        {"ExposureEnginePath", "1285", "X6"}};

    /** The representative request of a cause (method, url, body). */
    static String[] request(String cause) {
        String bank = enc("NODE:MGMT~BANK");
        return switch (cause) {
            case "V1" -> new String[] {"GET", V + "/scope/path?asOf=" + DATE + "&parametric=false&size=5&horizon=10d&scope=" + enc("DESK:RATES")};
            case "V2" -> new String[] {"GET", V + "/scope?asOf=" + DATE + "&confidence=0.975&scope=" + enc("DESK:RATES")};
            case "V3" -> new String[] {"GET", V + "/scope?asOf=" + DATE + "&matured=true&scope=" + bank};
            case "V4" -> new String[] {"GET", V + "/tree?asOf=" + DATE + "&parametric=false&within=" + enc("PORT:PF-USD-RATES")};
            case "V5" -> new String[] {"GET", V + "/scope/contributions?asOf=" + DATE + "&parametric=false&by=trade&scope=" + enc("DESK:RATES")};
            case "V6" -> new String[] {"GET", V + "/scope/contributions?asOf=" + DATE + "&parametric=false&by=child&scenario=2026-09-29&scope=" + bank};
            case "V7" -> new String[] {"GET", V + "/scope/contributions?asOf=" + DATE + "&parametric=false&by=position&scope=" + bank};
            case "V8" -> new String[] {"GET", V + "/scope?asOf=" + DATE + "&scope=" + enc("PORT:PF-USD-RATES")};
            case "V9" -> new String[] {"GET", V + "/scope?asOf=" + DATE + "&scope=" + bank};
            case "V10" -> new String[] {"POST", V + "/what-if?asOf=" + DATE + "&ccy=EUR", "{\"scope\":\"NODE:MGMT~BANK\",\"items\":[{\"copyOf\":\"DESK:FX\",\"factor\":-1}]}"};
            case "V11" -> new String[] {"GET", V + "/scope/history?asOf=" + DATE + "&ccy=EUR&scope=" + bank};
            case "V12", "V13" -> new String[] {"GET", V + "/backtesting?asOf=" + DATE + "&scope=" + bank};
            case "X1" -> new String[] {"GET", X + "/scope?asOf=" + DATE + "&scope=BANK&strict=true"};
            case "X2" -> new String[] {"GET", X + "/scope/profile?asOf=" + DATE + "&scope=BANK&format=csv"};
            case "X3" -> new String[] {"POST", X + "/predeal?asOf=" + DATE, "{\"counterparty\":\"CPTY-1\",\"assetClass\":\"Rates\",\"notional\":\"50m\",\"maturity\":\"2031-09-30\"}"};
            case "X4" -> new String[] {"GET", X + "/scope/contributions?asOf=" + DATE + "&scope=BANK&by=nettingSet&alone=true"};
            case "X5" -> new String[] {"GET", X + "/scope/contributions?asOf=" + DATE + "&scope=BANK&by=nettingSet"};
            case "X6" -> new String[] {"GET", X + "/scope/contributions?asOf=" + DATE + "&scope=BANK&by=counterparty"};
            default -> throw new IllegalArgumentException(cause);
        };
    }

    @BeforeAll
    static void start() throws Exception {
        String jars = SideBySide.riskJars();
        assumeTrue(!jars.isBlank() && Files.isDirectory(Path.of(jars)), "no folder of Drishti Risk JARs given (-Ddrishti.risk.jars)");
        Path lake = FOLDER.resolve("lake");
        PackagedServer.buildLake(lake, ExposureSideBySideTest.ONLY + "," + PackagedVarGoldenTest.ONLY);
        Path work = FOLDER.resolve("server");
        RiskSideBySideTest.deleteTree(work);
        SideBySide.dropJars(Path.of(jars), work);
        server = PackagedServer.start(work, lake, DATE, PackagedServer.routes("in-tree", "in-tree", "in-tree", "in-tree"));
        for (String d : List.of("2026-09-29", DATE)) {
            server.post(V + "/official?asOf=" + d, "{}");
        }
    }

    @AfterAll
    static void stop() throws IOException {
        if (server != null) {
            server.close();
        }
    }

    @TestFactory
    List<DynamicTest> everySiteAnswersOnTheEnginePath() {
        assertThat(SITES.length).as("29 VaR sites and 10 exposure sites").isEqualTo(39);
        List<DynamicTest> out = new ArrayList<>();
        for (String[] s : SITES) {
            out.add(DynamicTest.dynamicTest(s[0] + ":" + s[1] + " " + s[2] + " [expected-red]", () -> site(s)));
        }
        return out;
    }

    private static void site(String[] s) throws Exception {
        String[] r = request(s[2]);
        String key = r[0] + " " + r[1];
        PackagedServer.Answer a;
        synchronized (ANSWERED) {
            a = ANSWERED.get(key);
        }
        if (a == null) {
            a = server.exchange(r[0], r[1] + "&path=engine", r.length > 2 ? r[2] : null);
            synchronized (ANSWERED) {
                ANSWERED.put(key, a);
            }
        }
        boolean closed = a.status() == 200 && !a.text().contains("path=in-tree");
        String what = s[0] + ":" + s[1] + " [" + s[2] + "]";
        if (!closed) {
            RouteShapes.report("i9a-expected-red.txt", "refusal " + what + " " + a.status() + " " + a.text().substring(0, Math.min(140, a.text().length())));
            Assumptions.abort("EXPECTED-RED " + what + ": " + a.status() + " " + a.text().substring(0, Math.min(200, a.text().length())));
        }
        RouteShapes.report("i9a-now-green.txt", "refusal " + what + " answers 200 with no in-tree sentence");
    }
}
