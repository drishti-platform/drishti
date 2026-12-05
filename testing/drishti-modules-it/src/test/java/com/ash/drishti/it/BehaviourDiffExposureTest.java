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

/** The behaviour diff of the exposure family ({@link BehaviourDiff}): every exposure route on the release default. */
@Tag("kernel")
class BehaviourDiffExposureTest {

    @Test
    void everyExposureRouteOnTheReleaseDefaultHasTheRecordedKeys() throws Exception {
        PackagedServer exposure = BehaviourDiff.server();
        BehaviourDiff b = BehaviourDiff.check(exposure, ExposureRouteShapeTest.cases(exposure));
        b.print("exposure");
        assertThat(b.checked).as("answers compared").isGreaterThan(55);
        assertThat(b.wrong).as("answers that lost a recorded key or changed a recorded figure").isEmpty();
    }
}
