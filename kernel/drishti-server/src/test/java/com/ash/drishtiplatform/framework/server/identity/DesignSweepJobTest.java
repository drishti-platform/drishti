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
package com.ash.drishtiplatform.framework.server.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.framework.identity.design.DesignService;
import com.ash.drishtiplatform.framework.identity.design.DesignSweeper;
import com.ash.drishtiplatform.framework.server.TestJobs;
import com.ash.drishtiplatform.framework.server.TestRun;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The Design sweep is a job of the node's scheduler on each node, every sweep-interval; a failed sweep fails its run and the next one comes. */
@Tag("kernel")
class DesignSweepJobTest {

    @Test
    void theSweepIsAJobEveryIntervalAndAFailureIsARun() throws Exception {
        Instant now = Instant.parse("2027-02-01T12:00:00Z");
        DesignService designs = mock(DesignService.class);
        when(designs.sweep()).thenThrow(new IllegalStateException("the store was busy")).thenReturn(2);
        try (TestJobs t = new TestJobs(TestRun.temp("design-sweep"), now)) {
            DesignSweeper sweeper = new DesignSweeper(designs, Duration.ofHours(1), t.jobs);
            assertThat(t.jobs.next(DesignSweeper.JOB)).contains(now.plus(Duration.ofHours(1)));
            t.runDueAt(now.plus(Duration.ofHours(1)));
            t.runDueAt(now.plus(Duration.ofHours(2)));
            verify(designs, times(2)).sweep();
            assertThat(t.states(DesignSweeper.JOB)).containsExactly("failed", "done");
            sweeper.close();
            assertThat(t.jobs.list()).isEmpty();
        }
    }
}
