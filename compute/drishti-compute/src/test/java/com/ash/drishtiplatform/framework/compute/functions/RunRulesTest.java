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
package com.ash.drishtiplatform.framework.compute.functions;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.compute.ComputeException.Code;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("kernel")
class RunRulesTest {

    private static final Instant T = Instant.parse("2026-12-14T10:00:00Z");
    private static final String REF = "p/f@1";

    @Test
    void crashedLimitAndTimeoutCountTheOthersDoNot() {
        RunRules r = new RunRules();
        for (Code c : Code.values()) {
            boolean counts = c == Code.CRASHED || c == Code.LIMIT || c == Code.TIMEOUT;
            assertThat(r.counts(c)).as(c.name()).isEqualTo(counts);
        }
    }

    @Test
    void theThirdInARowSwitchesTheFunctionOffInWords() {
        RunRules r = new RunRules();
        r.failed(REF, Code.CRASHED, "the worker died", T);
        r.failed(REF, Code.LIMIT, "memory", T);
        assertThat(r.off(REF)).isEmpty();
        r.failed(REF, Code.TIMEOUT, "too slow", T);
        assertThat(r.off(REF)).contains("switched off after 3 failures in a row (last: timeout too slow) at 2026-12-14T10:00:00Z; "
                + "an administrator switches it on again (Admin → Compute → Functions)");
    }

    @Test
    void anAnsweredCallInBetweenResets() {
        RunRules r = new RunRules();
        r.failed(REF, Code.CRASHED, "x", T);
        r.failed(REF, Code.CRASHED, "x", T);
        r.answered(REF);
        r.failed(REF, Code.CRASHED, "x", T);
        r.failed(REF, Code.CRASHED, "x", T);
        assertThat(r.off(REF)).isEmpty();
        r.failed(REF, Code.CRASHED, "x", T);
        assertThat(r.off(REF)).isPresent();
    }

    @Test
    void theFunctionsOwnErrorsReset() {
        RunRules r = new RunRules();
        for (Code c : new Code[] {Code.ENGINE, Code.REFUSED, Code.INVALID}) {
            r.failed(REF, Code.CRASHED, "x", T);
            r.failed(REF, Code.CRASHED, "x", T);
            r.failed(REF, c, "its own words", T);
            r.failed(REF, Code.CRASHED, "x", T);
            r.failed(REF, Code.CRASHED, "x", T);
            assertThat(r.off(REF)).as(c.name()).isEmpty();
            r.answered(REF);
        }
    }

    @Test
    void clearAnswersTrueOnceThenFalse() {
        RunRules r = new RunRules();
        for (int i = 0; i < 3; i++) {
            r.failed(REF, Code.CRASHED, "x", T);
        }
        assertThat(r.clear(REF)).isTrue();
        assertThat(r.clear(REF)).isFalse();
        assertThat(r.off(REF)).isEmpty();
        r.failed(REF, Code.CRASHED, "x", T);
        assertThat(r.off(REF)).as("the count starts again").isEmpty();
    }

    @Test
    void onlyAPureFunctionThatCrashedBeforeAnyBatchIsRetried() {
        RunRules r = new RunRules();
        for (boolean pure : new boolean[] {true, false}) {
            for (Code c : Code.values()) {
                for (boolean handed : new boolean[] {true, false}) {
                    boolean want = pure && c == Code.CRASHED && !handed;
                    assertThat(r.retry(pure, c, handed)).as(pure + " " + c + " " + handed).isEqualTo(want);
                }
            }
        }
    }
}
