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

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The behaviour diff of the SIMM family ({@link BehaviourDiff}): every SIMM route on the release default (the lane server's SIMM parameters: the test data's TOY file). */
@Tag("module")
@Tag("module-banking")
class BehaviourDiffSimmTest {

    @Test
    void everySimmRouteOnTheReleaseDefaultHasTheRecordedKeys() throws Exception {
        PackagedServer simm = BehaviourDiff.server();
        BehaviourDiff b = BehaviourDiff.check(simm, SimmRouteShapeTest.cases(simm));
        b.print("SIMM");
        assertThat(b.checked).as("answers compared").isGreaterThan(13);
        assertThat(b.wrong).as("answers that lost a recorded key or changed a recorded figure").isEmpty();
    }
}
