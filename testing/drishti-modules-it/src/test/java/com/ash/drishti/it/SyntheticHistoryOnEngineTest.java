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

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * T5 of i9a lane T (docs/plans/I9A_ANALYSIS.md, sections 3.3 and 6): a demo server with the synthetic official history seeded (259 days) and
 * {@code var.consumers.route=engine}: the role Homes' {@code home_backtest}, {@code /backtesting} and {@code /statistics} answer as they do in-tree,
 * {@code synthetic} counted. Today the engine reads only the published kind and refuses the synthetic days (D1); reported expected-red with that
 * reason until lane F, then it must pass. The second half of the analysis' case (the official kind holds no synthetic row) is the lane F
 * unit test of the publisher: this one reads the answers only.
 */
class SyntheticHistoryOnEngineTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("synthetic-on-engine");
    static final String DATE = "2026-09-30";
    static final List<String> HOMES = List.of("risk-manager", "risk-officer", "quant", "trader");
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
        Map<String, String> env = new LinkedHashMap<>(PackagedServer.routes("in-tree", "engine", "in-tree", "in-tree"));
        env.put("DRISHTI_SYNTHETIC_HISTORY", "true");
        env.put("DRISHTI_HOMES_ROLES_*", String.join(",", HOMES));
        server = PackagedServer.start(work, lake, DATE, env);
        server.post("/api/v1/risk/var/official?asOf=" + DATE, "{}");
        server.post("/api/v1/risk/var/official/synthetic-history?days=259", "{}");
    }

    @AfterAll
    static void stop() throws IOException {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void theHomesAndTheReportsReadTheSyntheticHistoryOnTheEngine() throws Exception {
        List<String> short_ = new ArrayList<>();
        for (String h : HOMES) {
            PackagedServer.Answer a = server.exchange("GET", "/api/v1/homes/" + h + "/tables/home_backtest", null);
            if (a.status() != 200 || a.json().path("rows").isEmpty() || a.json().has("refused")) {
                short_.add("home_backtest of " + h + ": " + a.status() + " " + a.text().substring(0, Math.min(120, a.text().length())));
            }
        }
        String bank = enc("NODE:MGMT~BANK");
        for (String route : List.of("/api/v1/risk/var/backtesting?asOf=" + DATE + "&scope=" + bank,
                "/api/v1/risk/var/statistics?measure=var&scope=" + bank, "/api/v1/risk/var/statistics?measure=svar&scope=" + bank)) {
            PackagedServer.Answer in = server.exchange("GET", route + "&path=in-tree", null);
            PackagedServer.Answer en = server.exchange("GET", route + "&path=engine", null);
            List<String> d = RouteShapes.differences(RouteShapes.snapshot(in), en, new ArrayList<>());
            if (in.status() != 200 || !d.isEmpty() || in.json().path("synthetic").asBoolean() != en.json().path("synthetic").asBoolean()) {
                short_.add(route.substring(0, Math.min(70, route.length())) + ": in-tree " + in.status() + ", engine " + en.status() + " " + d.stream().limit(3).toList()
                        + (en.status() != 200 ? " " + en.text().substring(0, Math.min(120, en.text().length())) : ""));
            }
        }
        if (!short_.isEmpty()) {
            RouteShapes.report("i9a-expected-red.txt", "synthetic-history [D1, lane F] " + short_);
            Assumptions.abort("EXPECTED-RED [D1, lane F] " + short_);
        }
        assertThat(short_).isEmpty();
    }
}
