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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.rachana.SutraProblem;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Whose a compiler problem is when the Sutra uses a fragment: the caller's only when it is placed in their own YAML, away from any {@code use:};
 * a problem with no place, or one placed on a {@code use:} (where Rachana may place a fragment's own problem), is the fragment's (RGK-122).
 */
@Tag("kernel")
class GenUiInsideTest {

    static final String TEXT = "rachana: 1.9\nsutra: probe\nversion: 1\ntitle: { id: \"'x'\" }\npanels:\n"
            + "  - { use: core/key-figure@1, with: { value: \"1\" } }\n"
            + "  - use: core/key-figure@1\n    with: { value: \"2\" }\n"
            + "  - { id: m, kind: metric, title: M, value: \"lowr('A')\" }\n";

    static GenUiCheck.Inside inside() {
        return new GenUiCheck.Inside(GenUiYaml.compose(TEXT), TEXT, List.of("core/key-figure@1"));
    }

    /** A problem placed at the {@code n}th occurrence (from 0) of {@code words} in the text. */
    static SutraProblem at(String words, int n) {
        int offset = -1;
        for (int i = 0; i <= n; i++) {
            offset = TEXT.indexOf(words, offset + 1);
        }
        assertThat(offset).as(words).isNotNegative();
        int line = 1, start = 0;
        for (int i = 0; i < offset; i++) {
            if (TEXT.charAt(i) == '\n') {
                line++;
                start = i + 1;
            }
        }
        var r = new SutraProblem.Range(line, offset - start + 1, offset, line, offset - start + 1 + words.length(), offset + words.length());
        return new SutraProblem("RCH-2101", "error", "inner words", null, "", r);
    }

    @Test
    void aProblemWithNoPlaceIsTheFragmentsWhenOneIsUsed() {
        assertThat(inside().theirs(new SutraProblem("RCH-2101", "error", "inner words", null, "", null))).isFalse();
        assertThat(new GenUiCheck.Inside(GenUiYaml.compose(TEXT), TEXT, List.of()).theirs(new SutraProblem("RCH-2101", "error", "w", null, "", null)))
                .as("no fragment in use: the Sutra's own").isTrue();
    }

    @Test
    void aProblemPlacedOnAUseIsTheFragments() {
        assertThat(inside().theirs(at("{ use:", 0))).as("the flow mapping that holds use:").isFalse();
        assertThat(inside().theirs(at("use", 0))).as("the use key").isFalse();
        assertThat(inside().theirs(at("core/key-figure@1", 0))).as("the use value").isFalse();
        assertThat(inside().theirs(at("key-figure@1", 0))).as("within the use value").isFalse();
        assertThat(inside().theirs(at("use", 1))).as("a block mapping's use key (its mapping starts there)").isFalse();
        assertThat(inside().theirs(at("core/key-figure@1", 1))).isFalse();
    }

    @Test
    void theCallersOwnPlacesStayTheirs() {
        assertThat(inside().theirs(at("lowr('A')", 0))).as("a value the caller wrote").isTrue();
        assertThat(inside().theirs(at("\"1\"", 0))).as("an argument the caller wrote to the fragment").isTrue();
        assertThat(inside().theirs(at("{ id: m", 0))).as("a panel of the caller's").isTrue();
    }
}
