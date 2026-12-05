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

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@link ExposureHomesSideBySide}: the official exposure record (its scopes and every trade's EE contribution), equal on both paths. */
@Tag("kernel")
class ExposureHomesOfficialSideBySideTest {

    @Test
    void theOfficialExposureRecordIsTheSameOnBothPaths() throws Exception {
        List<Map<String, List<String>>> both = ExposureHomesSideBySide.bothPaths("official", ExposureHomesSideBySide::official);
        Map<String, List<String>> inTree = both.get(0);
        long official = inTree.keySet().stream().filter(k -> k.startsWith("official ")).count();
        System.out.println("side by side, official record: " + official + " scopes and trades compared; record " + inTree.get("official record"));
        assertThat(official).as("official scopes and trades compared").isGreaterThan(50);
        assertThat(ExposureHomesSideBySide.differences(inTree, both.get(1))).as("official records that differ between in-tree and engine").isEmpty();
    }
}
