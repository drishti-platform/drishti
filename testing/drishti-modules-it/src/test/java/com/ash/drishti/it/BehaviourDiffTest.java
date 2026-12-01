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

import com.ash.drishti.it.RouteShapes.Case;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * T12 of i9a lane T (docs/plans/I9A_ANALYSIS.md, section 6; "How i9 is built", rule 5): every route of the three families on the release default (no
 * {@code path}), against the recorded i7n shapes: the keys of the recorded answers all there (additions only), the goldens equal (250 scenarios, USD), BANK VaR 167,372,692 and ES
 * 210,131,972, DESK:RATES VaR 74,633,680 and ES 79,246,576. Green before the flip; it must stay green after: the day the default is the engine, this
 * is the behaviour diff the drill reads. One server of the release default per family, each on its own family's lake (the goldens on the VaR cases' book: MUREX and ENDUR trades; the
 * exposure and SIMM tables bring other trade rows into VaR's book and move its figures), the cases of T1 to T3 (no case names a cause here: none is expected short).
 */
class BehaviourDiffTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("behaviour-diff");
    static final String DATE = "2026-09-30";
    /** The lake of each family is its own route-shape test's (the recorded figures are those books': a mixed lake is another trade population). */
    private static PackagedServer start(String name, String only, Map<String, String> env) throws Exception {
        String jars = SideBySide.riskJars();
        SideBySide.requireRiskJars(jars);
        Path lake = FOLDER.resolve("lake-" + name);
        PackagedServer.buildLake(lake, only);
        Path work = FOLDER.resolve("server-" + name);
        RiskSideBySideTest.deleteTree(work);
        SideBySide.dropJars(Path.of(jars), work);
        return PackagedServer.start(work, lake, DATE, env);      // the release default routes
    }

    /** One family's cases on the release default against its recorded shapes; the answers that lost a key or changed a figure are added to {@code wrong}. */
    private static int check(PackagedServer server, List<Case> cases, List<String> wrong, List<String> additions) throws Exception {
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
        return checked;
    }

    @Test
    void everyRouteOnTheReleaseDefaultHasTheRecordedKeysAndTheGoldenFigures() throws Exception {
        List<String> wrong = new ArrayList<>();
        List<String> additions = new ArrayList<>();
        int checked;
        PackagedServer var = start("var", PackagedVarGoldenTest.ONLY, Map.of());                 // the goldens' book: MUREX and ENDUR trades
        try {
            for (String d : List.of("2026-09-29", DATE)) {
                var.post("/api/v1/risk/var/official?asOf=" + d, "{}");
            }
            checked = check(var, VarRouteShapeTest.cases(var), wrong, additions);
            // the goldens are the golden matrix's 2026-09-30/250/USD figures (VarGoldenMatrixTest.headlineFigures: 250 scenarios); this server
            // offers the 509-day window, whose answer is the matrix's 509/USD case (112,041,646 / 160,143,809), so the window is asked for
            JsonNode bank = var.get("/api/v1/risk/var/scope?asOf=" + DATE + "&window=250&scope=NODE:MGMT~BANK");
            JsonNode rates = var.get("/api/v1/risk/var/scope?asOf=" + DATE + "&window=250&scope=DESK:RATES");
            assertThat(new long[] {bank.path("var").asLong(), bank.path("es").asLong(), rates.path("var").asLong(), rates.path("es").asLong()})
                    .as("the goldens: BANK VaR, ES; DESK:RATES VaR, ES").containsExactly(167_372_692L, 210_131_972L, 74_633_680L, 79_246_576L);
        } finally {
            var.close();
        }
        PackagedServer exposure = start("exposure", ExposureSideBySideTest.ONLY, Map.of());
        try {
            checked += check(exposure, ExposureRouteShapeTest.cases(exposure), wrong, additions);
        } finally {
            exposure.close();
        }
        Path params = Files.createDirectories(FOLDER.resolve("simm-parameters"));
        Files.copy(PackagedServer.REPO.resolve("modules/banking/java/banking-compute/src/test/resources/simm/simm-toy.yaml"), params.resolve("simm-toy.yaml"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        PackagedServer simm = start("simm", SimmSideBySideTest.ONLY, Map.of("DRISHTI_SIMM_PARAMETERS", params.toString()));
        try {
            checked += check(simm, SimmRouteShapeTest.cases(simm), wrong, additions);
        } finally {
            simm.close();
        }
        System.out.println("behaviour diff: " + checked + " answers against the recorded i7n shapes; keys added: " + additions.size() + " answers");
        assertThat(checked).as("answers compared").isGreaterThan(150);
        assertThat(wrong).as("answers that lost a recorded key or changed a recorded figure").isEmpty();
    }
}
