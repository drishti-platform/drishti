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

import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Risk off (R2_CUT_PLAN 5a, R2 gate pre-read): the banking module is installed, {@code lib/engines} holds no Drishti Risk JAR and the VaR routes
 * default to the engine ({@code DRISHTI_VAR_ROUTE=engine}, {@code DRISHTI_VAR_CONSUMERS_ROUTE=engine}, {@code DRISHTI_EXPOSURE_ROUTE=engine}).
 * The server must start and serve the rest of the product; every risk route answers one sentence that names the missing engine (DRS-1020 or
 * DRS-1022), never a 500 and never a stored copy of a figure.
 */
@Tag("module")
@Tag("module-banking")
class RiskOffTest {

    static final Path FOLDER = Path.of(System.getProperty("drishti.g14.dir")).toAbsolutePath().resolve("risk-off");

    @Test
    void withNoRiskEngineTheServerStartsAndEveryRiskRouteSaysSo() throws Exception {
        Path lake = PackagedServer.sharedLake();   // the ONE shared lake, read only
        Map<String, String> env = Map.of("DRISHTI_VAR_ROUTE", "engine", "DRISHTI_VAR_CONSUMERS_ROUTE", "engine", "DRISHTI_EXPOSURE_ROUTE", "engine",
                "DRISHTI_SIMM_ROUTE", "engine");
        RiskSideBySideTest.deleteTree(FOLDER.resolve("server"));      // a server folder of an earlier run: started afresh
        try (PackagedServer server = PackagedServer.start(FOLDER.resolve("server"), lake, "2026-09-30", env, null, false)) {   // no dropJars: lib/engines is empty
            assertThat(server.send("GET", "/actuator/health/readiness").status()).as("the server is up").isEqualTo(200);
            // admin, the other modules and the VaR status page (its settings and in-tree state, no figure) answer
            for (String other : new String[] {"/api/v1/engines", "/api/v1/modules", "/api/v1/status", "/api/v1/risk/var/status"}) {
                assertThat(server.send("GET", other).status()).as(other).isLessThan(500);
            }
            for (String route : new String[] {
                    "/api/v1/risk/var/scope?scope=NODE:MGMT~BANK&asOf=2026-09-30",
                    "/api/v1/risk/var/scope?scope=NODE:MGMT~BANK&asOf=2026-09-30&path=engine",
                    "/api/v1/risk/exposure/scope?scope=ALL&asOf=2026-09-30"}) {
                PackagedServer.Answer a = server.send("GET", route);
                assertThat(a.status()).as(route + " must be a refusal, not a figure and not a failure").isIn(404, 503);
                assertThat(a.text()).as(route).containsPattern("DRS-10(20|22)");
                assertThat(a.text()).as(route + " names the engine").containsPattern("(?i)engine");
            }
            // SIMM on the engine route checks its inputs first: this VaR lake holds no position sensitivities, so it refuses on them
            // (DRS-1002, naming the kind) before it would name the missing engine; a refusal in words either way, never a figure or a 500
            PackagedServer.Answer simm = server.send("GET", "/api/v1/risk/simm?asOf=2026-09-30&scope=BANK");
            assertThat(simm.status()).as("simm must be a refusal").isIn(404, 503);
            assertThat(simm.text()).as("simm").containsPattern("DRS-10(02|20|22)");
        }
    }
}
