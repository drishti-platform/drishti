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
package com.ash.drishtiplatform.framework.server.quality;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import com.ash.drishtiplatform.framework.server.TestJobs;
import com.ash.drishtiplatform.framework.server.issues.IssueService;
import com.ash.drishtiplatform.framework.server.TestRun;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

/** The data-quality housekeeping is a job of the node's scheduler on each node: ten minutes after the start, then an hour after each run. */
@Tag("kernel")
class QualityHousekeepingJobTest {

    @Test
    void theHousekeepingIsAJobTenMinutesAfterTheStartThenHourly() throws Exception {
        Instant now = Instant.parse("2027-02-01T12:00:00Z");
        QualityService quality = mock(QualityService.class);
        IssueService issues = mock(IssueService.class);
        try (TestJobs t = new TestJobs(TestRun.temp("quality-housekeeping"), now)) {
            QualityConfiguration.Housekeeping h = new QualityConfiguration.Housekeeping(quality, issues, t.jobs);
            assertThat(t.jobs.next(QualityConfiguration.Housekeeping.JOB)).contains(now.plus(Duration.ofMinutes(10)));
            t.runDueAt(now.plus(Duration.ofMinutes(10)));
            InOrder order = inOrder(issues, quality);
            order.verify(issues).remindOverdue();
            order.verify(quality).purge();
            assertThat(t.jobs.next(QualityConfiguration.Housekeeping.JOB)).contains(now.plus(Duration.ofMinutes(70)));
            h.close();
            assertThat(t.jobs.list()).isEmpty();
        }
    }
}
