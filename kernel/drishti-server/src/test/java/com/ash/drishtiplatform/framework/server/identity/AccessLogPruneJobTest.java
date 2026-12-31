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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.framework.identity.db.IdentityRepositories;
import com.ash.drishtiplatform.framework.server.TestJobs;
import com.ash.drishtiplatform.framework.server.TestRun;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/** The access log's prune is a job of the node's scheduler on each node: a minute after the start, then a day after each run; it goes with the log. */
@Tag("kernel")
class AccessLogPruneJobTest {

    @Test
    void thePruneIsAJobAMinuteAfterTheStartThenDaily() throws Exception {
        Instant now = Instant.parse("2027-02-01T12:00:00Z");
        TransactionTemplate tx = mock(TransactionTemplate.class);
        try (TestJobs t = new TestJobs(TestRun.temp("access-log-prune"), now)) {
            AccessLog log = new AccessLog(mock(IdentityRepositories.Access.class), tx, 90, 100);
            try {
                log.schedulePrune(t.jobs);
                assertThat(t.jobs.next(AccessLog.PRUNE_JOB)).contains(now.plusSeconds(60));
                t.runDueAt(now.plusSeconds(60));
                verify(tx, times(1)).execute(any(TransactionCallback.class));
                assertThat(t.states(AccessLog.PRUNE_JOB)).containsExactly("done");
                assertThat(t.jobs.next(AccessLog.PRUNE_JOB)).contains(now.plusSeconds(60).plus(Duration.ofDays(1)));
            } finally {
                log.close();
            }
            assertThat(t.jobs.list()).isEmpty();
        }
    }
}
