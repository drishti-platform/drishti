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
package com.ash.drishtiplatform.framework.server.analytics.host.runs;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;


import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Scheduled runs (ARCHITECTURE §28 › BI runs, 9.2, 14.1): fired when due as the owner now, an owner who lost access gets a failure, the run object's {@code schedule}. */
@Tag("kernel")
class RunSchedulesTest {

    @TempDir Path data;
    RunService runs;
    RunSchedules schedules;
    final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-10-21T06:00:00Z"));
    final AtomicBoolean mayAsk = new AtomicBoolean(true);
    final AtomicInteger asked = new AtomicInteger();
    final List<String> told = new CopyOnWriteArrayList<>();
    static final Principal ANN = new Principal("ann", List.of("bi-viewer"));

    final Clock clock = new Clock() {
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
    };

    @BeforeEach
    void setUp() {
        RunsProperties p = RunsProperties.defaults(data);
        runs = new RunService(p, new RunRecords.Memory(), new RunStore(p), Clock.systemUTC(), "java-1", RunMetrics.NONE);
        runs.notifier((u, r, s) -> told.add(u + ": " + s));
        schedules = new RunSchedules(runs, new RunSchedules.Memory(), r -> !mayAsk.get() ? Optional.empty()
                : Optional.of(new RunService.Question(new Principal(r.runner(), List.of("bi-viewer")), "mq", "trading", null, r.title(), null, "trading",
                        r.question(), null, "sig-ann", null, false, null, () -> {
                            asked.incrementAndGet();
                            return new RunService.Answer(Map.of("rowCount", 0, "rows", List.of()), null, 0);
                        })), ZoneOffset.UTC, BusinessCalendar.of("WEEKENDS"), clock);
    }

    @AfterEach
    void tearDown() {
        runs.close();
    }

    Run done() {
        Run r = Run.planned("r-java-1-01JA0000000000000000000001", "ann", "ann", "mq", "{\"type\":\"mq\",\"model\":\"trading\"}", "k", "sig-ann",
                Tier.AD_HOC_HEAVY, "local", "{}", "java-1", now.get());
        return r.moveTo(RunState.RUNNING, null, null, now.get()).moveTo(RunState.DONE, null, null, now.get());
    }

    /** The look is a job of the node's scheduler, every 30 s on each node (the store's claim picks the one that fires); it goes with the service. */
    @Test
    void theLookIsAJobOfTheNodesScheduler() throws Exception {
        Clock fixed = Clock.fixed(Instant.parse("2027-02-01T12:00:00Z"), ZoneOffset.UTC);
        var executor = new com.ash.drishtiplatform.framework.jobs.run.RunExecutor(new com.ash.drishtiplatform.framework.jobs.run.RunJournal(data.resolve("jobs"),
                "n1", fixed, Duration.ofDays(7)), com.ash.drishtiplatform.framework.jobs.run.JobSettings.DEFAULTS, fixed).recover();
        var jobs = new com.ash.drishtiplatform.framework.jobs.JobService(new com.ash.drishtiplatform.framework.jobs.JobService.Ports(() -> "n1", job -> false,
                com.ash.drishtiplatform.framework.jobs.JobService.PauseLedger.inMemory(fixed), (a, j, b, n, r) -> { }, null, d -> Optional.empty()), executor,
                null, fixed).startWithoutThread();
        try {
            schedules.start(jobs, Duration.ofSeconds(30));
            assertThat(jobs.next(RunSchedules.JOB)).contains(Instant.parse("2027-02-01T12:00:30Z"));
            assertThat(RunSchedules.definition(Duration.ofSeconds(30)).where()).isEqualTo(com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Where.EVERY_NODE);
            schedules.close();
            assertThat(jobs.list()).isEmpty();
        } finally {
            jobs.close();
            executor.close();
        }
    }

    /** The result store's sweep is a job of the node's scheduler on each node: at once at the start, then every retention.sweep. */
    @Test
    void theResultSweepIsAJobAtTheStartThenEverySweep() throws Exception {
        Instant start = Instant.parse("2027-02-01T12:00:00Z");
        try (com.ash.drishtiplatform.framework.server.TestJobs t = new com.ash.drishtiplatform.framework.server.TestJobs(data.resolve("sweep-jobs"), start)) {
            runs.startSweeper(t.jobs);
            assertThat(t.jobs.next(RunService.SWEEP_JOB)).contains(start);
            t.runDueAt(start);
            assertThat(t.states(RunService.SWEEP_JOB)).containsExactly("done");
            assertThat(t.jobs.next(RunService.SWEEP_JOB)).contains(start.plus(RunsProperties.defaults(data).retention().sweep()));
            runs.close();
            assertThat(t.jobs.list()).isEmpty();
        }
    }

    @Test
    void aDueScheduleRunsAsItsOwnerAndMovesToItsNextTime() throws Exception {
        RunSchedules.Schedule s = schedules.create(done(), ANN, "daily 07:30", "latest");
        assertThat(s.nextAt()).isEqualTo(Instant.parse("2026-10-21T07:30:00Z"));
        assertThat(schedules.fireDue()).isEmpty();                                     // not due yet
        now.set(Instant.parse("2026-10-21T07:31:00Z"));
        List<String> started = schedules.fireDue();
        assertThat(started).hasSize(1);
        for (int i = 0; i < 100 && asked.get() == 0; i++) {
            Thread.sleep(20);
        }
        assertThat(asked.get()).isEqualTo(1);
        for (int i = 0; i < 250 && !runs.get(started.get(0)).map(r -> r.state().finished()).orElse(true); i++) {
            Thread.sleep(20);                                                          // the run stores its result before the temp folder goes
        }
        RunSchedules.Schedule after = schedules.of("ann").get(0);
        assertThat(after.lastRun()).isEqualTo(started.get(0));
        assertThat(after.nextAt()).isEqualTo(Instant.parse("2026-10-22T07:30:00Z"));
        assertThat(schedules.ofRun(done().id(), "ann")).containsEntry("schedule", "daily 07:30");
        assertThat(schedules.ofRun(done().id(), "bob")).isNull();
    }

    @Test
    void anOwnerWhoLostAccessGetsAFailureNeverSomeoneElsesRights() {
        schedules.create(done(), ANN, "daily 07:30", "latest");
        mayAsk.set(false);
        now.set(Instant.parse("2026-10-21T08:00:00Z"));
        assertThat(schedules.fireDue()).isEmpty();
        assertThat(schedules.of("ann").get(0).lastRun()).startsWith("failed: DRS-9021");
        assertThat(told).anySatisfy(t -> assertThat(t).startsWith("ann: Scheduled run failed"));
        assertThat(asked.get()).isZero();
    }

    @Test
    void schedulesAreTheOwnersAndAreChangedTurnedOffAndDeleted() {
        RunSchedules.Schedule s = schedules.create(done(), ANN, "weekly mon 08:00", "latest");
        assertThatThrownBy(() -> schedules.change(s.id(), "bob", null, false)).isInstanceOf(DrishtiException.class);
        assertThat(schedules.change(s.id(), "ann", "business-days 07:00", false).enabled()).isFalse();
        now.set(Instant.parse("2026-11-30T09:00:00Z"));
        assertThat(schedules.fireDue()).isEmpty();                                     // turned off
        assertThatThrownBy(() -> schedules.create(done(), ANN, "after-load trade", "latest")).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> schedules.create(done(), ANN, "sometimes", "latest")).isInstanceOf(DrishtiException.class);
        schedules.delete(s.id(), "ann");
        assertThat(schedules.of("ann")).isEmpty();
    }
}
