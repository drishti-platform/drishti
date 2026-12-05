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
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The behaviour diff of the VaR family ({@link BehaviourDiff}): every VaR route on the release default, and the goldens. */
@Tag("kernel")
class BehaviourDiffVarTest {

    static final String DATE = "2026-09-30";

    @Test
    void everyVarRouteOnTheReleaseDefaultHasTheRecordedKeysAndTheGoldenFigures() throws Exception {
        PackagedServer var = BehaviourDiff.server();
        for (String d : List.of("2026-09-29", DATE)) {
            var.post("/api/v1/risk/var/official?asOf=" + d, "{}");
        }
        BehaviourDiff b = BehaviourDiff.check(var, VarRouteShapeTest.cases(var));
        // the goldens are the golden matrix's 2026-09-30/250/USD figures (VarGoldenMatrixTest.headlineFigures: 250 scenarios); this server
        // offers the 509-day window, whose answer is the matrix's 509/USD case (112,041,646 / 160,143,809), so the window is asked for
        JsonNode bank = var.get("/api/v1/risk/var/scope?asOf=" + DATE + "&window=250&scope=NODE:MGMT~BANK");
        JsonNode rates = var.get("/api/v1/risk/var/scope?asOf=" + DATE + "&window=250&scope=DESK:RATES");
        assertThat(new long[] {bank.path("var").asLong(), bank.path("es").asLong(), rates.path("var").asLong(), rates.path("es").asLong()})
                .as("the goldens: BANK VaR, ES; DESK:RATES VaR, ES").containsExactly(167_372_692L, 210_131_972L, 74_633_680L, 79_246_576L);
        b.print("VaR");
        assertThat(b.checked).as("answers compared").isGreaterThan(80);
        assertThat(b.wrong).as("answers that lost a recorded key or changed a recorded figure").isEmpty();
    }
}
