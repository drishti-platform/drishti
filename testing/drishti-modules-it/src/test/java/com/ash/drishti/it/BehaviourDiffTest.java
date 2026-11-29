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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishti.it.RouteShapes.Case;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * T12 of i9a lane T (docs/plans/I9A_ANALYSIS.md, section 6; "How i9 is built", rule 5): every route of the three families on the release default (no
 * {@code path}), against the recorded i7n shapes: the keys of the recorded answers all there (additions only), the goldens equal, BANK VaR 167,372,692 and ES
 * 210,131,972, DESK:RATES VaR 74,633,680 and ES 79,246,576. Green before the flip; it must stay green after: the day the default is the engine, this
 * is the behaviour diff the drill reads. One server of the release default, the cases of T1 to T3 (no case names a cause here: none is expected short).
 */
class BehaviourDiffTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("behaviour-diff");
    static final String DATE = "2026-09-30";
    static PackagedServer server;

    @BeforeAll
    static void start() throws Exception {
        String jars = SideBySide.riskJars();
        assumeTrue(!jars.isBlank() && Files.isDirectory(Path.of(jars)), "no folder of Drishti Risk JARs given (-Ddrishti.risk.jars)");
        Path lake = FOLDER.resolve("lake");
        // the lake of the goldens' books (PackagedVarGoldenTest.ONLY: MUREX and ENDUR): SimmSideBySideTest.ONLY names every trade system (CALYPSO
        // too), which moves the bank's VaR and the desks' ES off the recorded 167,372,692 / 210,131,972 (a different book, not a different route)
        PackagedServer.buildLake(lake, ExposureSideBySideTest.ONLY + "," + SimmSideBySideTest.ONLY.replace("trades/", "trades/murex,trades/endur"));
        Path work = FOLDER.resolve("server");
        RiskSideBySideTest.deleteTree(work);
        SideBySide.dropJars(Path.of(jars), work);
        Path params = Files.createDirectories(FOLDER.resolve("simm-parameters"));
        Files.copy(PackagedServer.REPO.resolve("modules/banking/java/banking-compute/src/test/resources/simm/simm-toy.yaml"), params.resolve("simm-toy.yaml"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        server = PackagedServer.start(work, lake, DATE, Map.of("DRISHTI_SIMM_PARAMETERS", params.toString()));      // the release default routes
        for (String d : List.of("2026-09-29", DATE)) {
            server.post("/api/v1/risk/var/official?asOf=" + d, "{}");
        }
    }

    @AfterAll
    static void stop() throws IOException {
        if (server != null) {
            server.close();
        }
    }

    @Test
    void everyRouteOnTheReleaseDefaultHasTheRecordedKeysAndTheGoldenFigures() throws Exception {
        List<Case> cases = new ArrayList<>();
        cases.addAll(VarRouteShapeTest.cases(server));
        cases.addAll(ExposureRouteShapeTest.cases(server));
        cases.addAll(SimmRouteShapeTest.cases(server));
        List<String> wrong = new ArrayList<>();
        List<String> additions = new ArrayList<>();
        int checked = 0;
        for (Case c0 : cases) {
            Case c = c0.plain();
            PackagedServer.Answer a = server.exchange(c.method(), c.url(), c.body());
            // a refusal that the recorded answer also was (an in-tree status) is kept as recorded
            JsonNode rec = RouteShapes.recorded(c, a);
            List<String> added = new ArrayList<>();
            List<String> d = RouteShapes.differences(rec, a, added);
            checked++;
            if (!d.isEmpty()) {
                wrong.add(c.file() + " " + d.stream().limit(3).toList());
            }
            if (!added.isEmpty()) {
                additions.add(c.file() + " +" + added.size());
            }
        }
        JsonNode bank = server.get("/api/v1/risk/var/scope?asOf=" + DATE + "&scope=NODE:MGMT~BANK");
        JsonNode rates = server.get("/api/v1/risk/var/scope?asOf=" + DATE + "&scope=DESK:RATES");
        assertThat(new long[] {bank.path("var").asLong(), bank.path("es").asLong(), rates.path("var").asLong(), rates.path("es").asLong()})
                .as("the goldens: BANK VaR, ES; DESK:RATES VaR, ES").containsExactly(167_372_692L, 210_131_972L, 74_633_680L, 79_246_576L);
        System.out.println("behaviour diff: " + checked + " answers against the recorded i7n shapes; keys added: " + additions.size() + " answers");
        assertThat(checked).as("answers compared").isGreaterThan(150);
        assertThat(wrong).as("answers that lost a recorded key or changed a recorded figure").isEmpty();
    }
}
