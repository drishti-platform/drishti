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
package com.ash.drishtiplatform.framework.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The microkernel guards' baselines only shrink: each {@code guards/mk-g*.baseline} has exactly the size {@code guards/ceilings.txt} names
 * for it. A new violation cannot be added to a baseline without raising its ceiling here, in the same review; a fixed one is removed from
 * both (the guard itself fails on a stale line). Each guard of docs/architecture/MICROKERNEL.md (section "Guards") has a baseline; G3 has none here (its home is the engine repositories).
 */
@Tag("kernel")
class GuardBaselinesNeverGrowTest {

    /** The guards that have a baseline file (each is listed so a deleted file is caught). */
    static final List<String> GUARDS = List.of("mk-g1", "mk-g2", "mk-g4", "mk-g5", "mk-g6", "mk-g7", "mk-g8", "mk-g9", "mk-g10",
            "mk-g11", "mk-g12", "mk-g13", "mk-g14", "sutra-doc");

    @Test
    void everyBaselineHasItsCeilingAndNeverExceedsIt() throws IOException {
        assumeFalse(GuardBaseline.RECORD, "recording baselines");
        Map<String, Integer> ceilings = new TreeMap<>();
        try (InputStream in = GuardBaselinesNeverGrowTest.class.getResourceAsStream("/guards/ceilings.txt")) {
            assertThat(in).as("guards/ceilings.txt").isNotNull();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (!line.isBlank() && !line.startsWith("#")) {
                    String[] kv = line.strip().split("=");
                    ceilings.put(kv[0].strip(), Integer.parseInt(kv[1].strip()));
                }
            }
        }
        assertThat(ceilings.keySet()).as("a ceiling for every guard").containsExactlyInAnyOrderElementsOf(GUARDS);
        for (String id : GUARDS) {
            assertThat(GuardBaseline.entries(id).size()).as(id + " baseline size (never above its ceiling; lower the ceiling when it shrinks)")
                    .isEqualTo(ceilings.get(id));
        }
    }

    @Test
    void theDiffNamesNewViolationsAndStaleLines() {
        GuardBaseline.Diff d = GuardBaseline.diff(List.of("a", "b"), List.of("b", "c"));
        assertThat(d.added()).containsExactly("a");
        assertThat(d.stale()).containsExactly("c");
        assertThat(GuardBaseline.diff(List.of("b"), List.of("b")).added()).isEmpty();
    }

    @Test
    void theCommentScanKeepsStringsAndBlanksProse() {
        String code = GuardSources.blankComments("// new ProcessBuilder(\n/* new Thread( */ String s = \"// not a comment\"; new Thread(x);");
        assertThat(code).doesNotContain("ProcessBuilder").contains("\"// not a comment\"").contains("new Thread(x)");
        assertThat(code.chars().filter(c -> c == '\n').count()).isEqualTo(1);
    }
}
