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
package com.ash.drishtiplatform.framework.server.caches;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** MK-3: the governor's ladder by the clock; each act once a level; level 4 never without a minute at level 3. */
@Tag("kernel")
class MemoryGovernorTest {

    static final long S = 1000;

    /** Fake engines counting each act. */
    static final class Acts implements MemoryBudget.Engines {
        final List<String> log = new ArrayList<>();

        @Override public long usedBytes() { return 0; }
        @Override public List<java.util.Map<String, Object>> slices() { return List.of(); }
        @Override public long yieldWarm(long bytes) { return 0; }
        @Override public long yieldIdle(long bytes) { log.add("idle"); return 0; }
        @Override public void refuseOpens(java.time.Duration d) { log.add("refuse"); }
        @Override public String cancelHeaviest() { log.add("cancel"); return "a request"; }
    }

    @Test
    void theLadderClimbsOneLevelPerReadingAndFallsOneForEachMinuteWithout() {
        MemoryGovernor g = new MemoryGovernor();
        assertThat(g.next(0, false, 0)).isZero();
        assertThat(g.next(0, true, 10 * S)).isEqualTo(1);
        assertThat(g.next(1, true, 20 * S)).isEqualTo(2);
        assertThat(g.next(2, true, 30 * S)).isEqualTo(3);
        assertThat(g.next(3, true, 40 * S)).as("level 3 held under a minute: no level 4").isEqualTo(3);
        assertThat(g.next(3, true, 91 * S)).as("a minute at level 3 passed").isEqualTo(4);
        assertThat(g.next(4, true, 100 * S)).isEqualTo(4);
        assertThat(g.next(4, false, 150 * S)).as("under a minute since the last reading").isEqualTo(4);
        assertThat(g.next(4, false, 161 * S)).isEqualTo(3);
        assertThat(g.next(3, false, 200 * S)).isEqualTo(3);
        assertThat(g.next(3, false, 222 * S)).isEqualTo(2);
        assertThat(g.next(2, false, 283 * S)).isEqualTo(1);
        assertThat(g.next(1, false, 344 * S)).isZero();
    }

    @Test
    void readingsCloserThanOneStepAreOneReading() {
        MemoryGovernor g = new MemoryGovernor();
        assertThat(g.next(0, true, 1000)).isEqualTo(1);
        assertThat(g.next(1, true, 1300)).isEqualTo(1);
        assertThat(g.next(1, true, 1600)).isEqualTo(1);
        assertThat(g.next(1, true, 6100)).isEqualTo(2);
    }

    @Test
    void eachActRunsOnceOnTheClimbIntoItsLevelAndLevelFourNeverBeforeAMinuteAtLevelThree() {
        MemoryGovernor g = new MemoryGovernor();
        Acts e = new Acts();
        g.reading(e, 10 * S);                                            // level 1: the squeeze, run by the budget
        g.reading(e, 20 * S);                                            // 2
        g.reading(e, 30 * S);                                            // 3
        g.reading(e, 40 * S);                                            // still 3
        assertThat(e.log).containsExactly("idle", "refuse");
        g.reading(e, 91 * S);                                            // 4
        assertThat(e.log).containsExactly("idle", "refuse", "cancel");
        assertThat(g.level()).isEqualTo(4);
        g.reading(e, 92 * S);                                            // closer than a step: not another cancel
        g.reading(e, 100 * S);
        assertThat(e.log).containsExactly("idle", "refuse", "cancel", "cancel");
        assertThat(g.describe().get("level")).isEqualTo(4);
        assertThat(g.describe().get("last")).isEqualTo("cancelled a request");
    }

    @Test
    void theOutOfMemoryCulpritRuleRunsLevelTwoOnce() {
        MemoryGovernor g = new MemoryGovernor();
        Acts e = new Acts();
        g.culprit(e, 5 * S);
        assertThat(e.log).containsExactly("idle");
        assertThat(g.level()).as("the ladder itself is not moved").isZero();
    }
}
