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

import com.ash.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * The shipped route defaults (R2, i9a): every risk family asks Drishti Risk's engines ({@code engine}): the VaR routes and what reads VaR
 * inside Drishti (the role Homes, the report runs) the market-risk engine, exposure and SIMM the ccr engine; {@code in-tree} is the
 * rollback ({@code DRISHTI_*_ROUTE=in-tree}). The two engine files (the repository's {@code config/engines}
 * and the banking module's copy) say the same.
 */
class ShippedRoutesTest {

    private static final Path REPO = Path.of(TestRoots.repo());
    private static final Path CONFIG = REPO.resolve("config/engines");
    private static final Path MODULE = REPO.resolve("modules/banking/java/banking-service/src/main/resources/engines");

    /** {@code route: ${NAME:default}} lines of an engine file, as name to default. */
    private static String defaultOf(Path file, String variable) throws IOException {
        Matcher m = Pattern.compile("route:\\s*\\$\\{" + variable + ":([^}]*)}").matcher(Files.readString(file));
        assertThat(m.find()).as(variable + " in " + file).isTrue();
        return m.group(1);
    }

    @Test
    void everyRiskRouteShipsOnTheEngine() throws IOException {
        for (Path dir : new Path[] {CONFIG, MODULE}) {
            assertThat(defaultOf(dir.resolve("var.yaml"), "DRISHTI_VAR_ROUTE")).as("var.route in " + dir).isEqualTo("engine");
            assertThat(defaultOf(dir.resolve("var.yaml"), "DRISHTI_VAR_CONSUMERS_ROUTE")).as("var.consumers.route in " + dir).isEqualTo("engine");
            assertThat(defaultOf(dir.resolve("exposure.yaml"), "DRISHTI_EXPOSURE_ROUTE")).as("exposure.route in " + dir).isEqualTo("engine");
            assertThat(defaultOf(dir.resolve("simm.yaml"), "DRISHTI_SIMM_ROUTE")).as("simm.route in " + dir).isEqualTo("engine");
        }
    }
}
