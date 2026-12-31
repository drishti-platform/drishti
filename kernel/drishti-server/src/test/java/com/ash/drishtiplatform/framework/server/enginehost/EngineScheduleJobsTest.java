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
package com.ash.drishtiplatform.framework.server.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.jobs.run.JobSettings;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunJournal;
import com.ash.drishtiplatform.framework.jobs.run.RunRecord;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** An engine's schedule trigger as a job of the node's scheduler: it fires its asks, a skip and a failure are journalled, it goes with its engine. */
@Tag("kernel")
class EngineScheduleJobsTest {

    @TempDir Path dir;

    static final class HandClock extends Clock {
        final AtomicReference<Instant> now;

        HandClock(Instant start) {
            now = new AtomicReference<>(start);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }

    @Test
    void aTriggerFiresItsAsksOnEveryNodeAndASkipOrAFailureIsJournalled() throws Exception {
        HandClock clock = new HandClock(Instant.parse("2027-02-01T12:00:00Z"));
        RunExecutor executor = new RunExecutor(new RunJournal(dir.resolve("jobs/journal"), "n1", clock, Duration.ofDays(7)), JobSettings.DEFAULTS, clock).recover();
        JobService jobs = new JobService(new JobService.Ports(() -> "n1", job -> false, JobService.PauseLedger.inMemory(clock), (a, j, b, n, r) -> { }, null,
                d -> Optional.empty()), executor, JobService.Budgets.DEFAULTS, clock).startWithoutThread();
        try {
            EngineScheduleJobs triggers = new EngineScheduleJobs(() -> jobs);
            AtomicInteger asked = new AtomicInteger();
            AtomicReference<String> mode = new AtomicReference<>("ok");
            triggers.add(new EngineHost.ScheduledTrigger("var", 1, List.of("prewarm"), null, "0 30 2 * * *", ZoneId.of("America/New_York")), () -> {
                asked.incrementAndGet();
                return switch (mode.get()) {
                    case "ok" -> null;
                    case "skip" -> "var is not running (suspended): its scheduled asks did not run";
                    default -> throw new EngineException("E_TEST", EngineException.Kind.FAILED, "the prewarm did not answer");
                };
            });
            assertThat(triggers.count("var")).isEqualTo(1);
            assertThat(jobs.show("engines/var-schedule-1").next()).isEqualTo(Instant.parse("2027-02-02T07:30:00Z"));

            // placement says another node owns everything: an every-node job fires here all the same
            clock.now.set(Instant.parse("2027-02-02T07:30:00Z"));
            jobs.tick();
            assertThat(jobs.awaitIdle(null, Duration.ofSeconds(10))).isTrue();
            mode.set("skip");
            clock.now.set(Instant.parse("2027-02-03T07:30:00Z"));
            jobs.tick();
            assertThat(jobs.awaitIdle(null, Duration.ofSeconds(10))).isTrue();
            mode.set("fail");
            clock.now.set(Instant.parse("2027-02-04T07:30:00Z"));
            jobs.tick();
            assertThat(jobs.awaitIdle(null, Duration.ofSeconds(10))).isTrue();

            assertThat(asked).hasValue(3);
            executor.journal().refresh();
            List<RunRecord> runs = new java.util.ArrayList<>(executor.journal().byJob("engines/var-schedule-1", 10));
            runs.sort(java.util.Comparator.comparing(RunRecord::queued));
            assertThat(runs).extracting(RunRecord::state).containsExactly(RunRecord.DONE, RunRecord.SKIPPED, RunRecord.FAILED);
            assertThat(runs.get(2).words()).as("the failure in words, its message in the server log only").contains("EngineException").doesNotContain("the prewarm did not answer");

            triggers.remove("var");
            assertThat(triggers.count("var")).isZero();
            assertThat(jobs.list()).isEmpty();
        } finally {
            jobs.close();
            executor.close();
        }
    }

    @Test
    void withoutASchedulerNothingIsRegistered() {
        EngineScheduleJobs triggers = new EngineScheduleJobs(() -> null);
        triggers.add(new EngineHost.ScheduledTrigger("var", 1, List.of("prewarm"), Duration.ofMinutes(5), null, ZoneId.of("UTC")), () -> null);
        assertThat(triggers.count("var")).isZero();
    }
}
