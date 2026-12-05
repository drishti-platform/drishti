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

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link PackagedVarGoldenTest}, the golden's cases of 2026-09-30 (two windows x two currencies) on the lane's server of the release default. */
@Tag("kernel")
class PackagedVarGoldenSept30Test {

    @BeforeAll
    static void start() throws Exception {
        PackagedVarGoldenTest.start();
    }

    @Test
    void everyCaseOfSept30AsTheServerOnPackagesAnswersIt() throws Exception {
        PackagedVarGoldenTest.everyCaseOf("2026-09-30");
    }
}
