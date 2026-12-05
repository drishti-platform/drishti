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
package com.ash.drishti.banking.exposure;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * i9a heap A5: the engine path's kept reference weighs its run record by depth (a calibration nests maps and lists), not 128 B a top-level
 * entry, and its own limit in the small pool is 16 MB.
 */
@Tag("module")
@Tag("module-banking")
class ExposureReferenceWeightTest {

    @Test
    void theRunRecordIsWeighedByDepth() {
        Map<String, Object> calibration = new LinkedHashMap<>();
        for (int f = 0; f < 50; f++) {                                  // 50 factors, each with 200 points of a curve
            List<Object> curve = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                curve.add(Map.of("tenor", "T" + i, "vol", 0.01 * i));
            }
            calibration.put("FACTOR_" + f, Map.of("curve", curve, "model", "hull-white"));
        }
        Map<String, Object> run = new LinkedHashMap<>();
        run.put("RUN_ID", "RUN-1");
        run.put("PATHS", 200);
        run.put("CALIBRATION", calibration);
        long deep = ExposureLoader.deepWeight(run, 0);
        assertThat(128L * run.size()).as("the old weight: 128 B a top-level entry").isLessThan(1_000);
        assertThat(deep).as("10,000 curve points nested three deep").isGreaterThan(10_000L * 100);
        assertThat(ExposureLoader.deepWeight("abcd", 0)).isEqualTo(48);
        assertThat(ExposureLoader.deepWeight(null, 0)).isZero();
        assertThat(ExposureLoader.deepWeight(Map.of(), 0)).isEqualTo(64);
    }

    @Test
    void aSelfNestingValueEndsAtItsDepthLimit() {
        List<Object> loop = new ArrayList<>();
        loop.add(loop);                                                 // never in a document; the weigher still ends
        assertThat(ExposureLoader.deepWeight(loop, 0)).isPositive();
    }

    @Test
    void theReferencesOwnLimitIsSixteenMegabytes() {
        assertThat(ExposureLoader.REFERENCE_BYTES).isEqualTo(16L << 20);
    }
}
