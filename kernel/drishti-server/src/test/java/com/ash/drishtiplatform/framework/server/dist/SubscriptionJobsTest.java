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
package com.ash.drishtiplatform.framework.server.dist;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.api.kernel.preview.JobView;
import com.ash.drishtiplatform.framework.identity.FilePreferenceStore;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.jobs.run.JobSettings;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunJournal;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The look for due subscriptions is a job of the node's scheduler: every tick, on each node; a run of the job sends what is due; it goes with the service. */
@Tag("kernel")
class SubscriptionJobsTest {

    @TempDir Path dir;

    @Test
    void theLookIsAJobEveryTickAndItsRunSendsADueSubscription() throws Exception {
        SchedulesOnTwoNodesTest t = new SchedulesOnTwoNodesTest();
        RunExecutor executor = new RunExecutor(new RunJournal(dir.resolve("jobs"), "n1", t.clock, Duration.ofDays(7)), JobSettings.DEFAULTS, t.clock).recover();
        JobService jobs = new JobService(new JobService.Ports(() -> "n1", job -> false, JobService.PauseLedger.inMemory(t.clock), (a, j, b, n, r) -> { }, null,
                d -> Optional.empty()), executor, JobService.Budgets.DEFAULTS, t.clock).startWithoutThread();
        SubscriptionService s = t.node(new FilePreferenceStore(dir.resolve("prefs"), 65_536, 50), new CountDownLatch(0));
        try {
            DistProperties.Subscriptions props = new DistProperties.Subscriptions(true, 3, 10, Duration.ofSeconds(30), 5, 3, 5, Duration.ofSeconds(1));
            assertThat(SubscriptionService.definition(props, false).where()).as("a store of each node's own").isEqualTo(JobDefinition.Where.EVERY_NODE);
            assertThat(SubscriptionService.definition(props, true).where()).as("a shared store: one node looks").isEqualTo(JobDefinition.Where.CLUSTER_ONCE);
            s.scheduleOn(jobs, false);
            assertThat(jobs.list()).extracting(JobView::id).containsExactly(SubscriptionService.JOB);
            assertThat(jobs.next(SubscriptionService.JOB)).contains(t.clock.now.plusSeconds(30));
            s.save("alice", "morning", SchedulesOnTwoNodesTest.JSON.readTree(SchedulesOnTwoNodesTest.BODY));
            t.clock.now = Instant.parse("2026-11-27T12:31:00Z");               // Friday 07:31 New York: due
            jobs.tick();
            assertThat(jobs.awaitIdle(null, Duration.ofSeconds(10))).isTrue();
            for (int i = 0; i < 200 && t.sent.isEmpty(); i++) {
                Thread.sleep(25);
            }
            assertThat(t.sent).hasSize(1);
        } finally {
            s.close();
            assertThat(jobs.list()).as("the look goes with the service").isEmpty();
            jobs.close();
            executor.close();
        }
    }
}
