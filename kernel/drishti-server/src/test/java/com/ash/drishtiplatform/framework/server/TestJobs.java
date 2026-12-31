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
package com.ash.drishtiplatform.framework.server;

import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.jobs.run.JobSettings;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunJournal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A node's scheduler (Drishti Jobs) for a test: a journal in the test's folder, a clock the test moves, ticks the test drives; owns nothing
 * unless made the owner of every cluster-once job.
 */
public final class TestJobs implements AutoCloseable {

    /** A clock that stands still until the test moves it. */
    public static final class HandClock extends Clock {
        private final AtomicReference<Instant> now;

        public HandClock(Instant start) {
            now = new AtomicReference<>(start);
        }

        public void set(Instant at) {
            now.set(at);
        }

        public void advance(Duration d) {
            now.updateAndGet(i -> i.plus(d));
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

    public final HandClock clock;
    public final JobService jobs;
    private final RunExecutor executor;

    public TestJobs(Path dir, Instant start) {
        this(dir, start, false);
    }

    /** As {@link #TestJobs(Path, Instant)}; {@code owner}: this node owns every cluster-once job. */
    public TestJobs(Path dir, Instant start, boolean owner) {
        clock = new HandClock(start);
        executor = new RunExecutor(new RunJournal(dir.resolve("jobs-journal"), "n1", clock, Duration.ofDays(7)), JobSettings.DEFAULTS, clock).recover();
        jobs = new JobService(new JobService.Ports(() -> "n1", job -> owner, JobService.PauseLedger.inMemory(clock), (a, j, b, n, r) -> { }, null,
                d -> Optional.empty()), executor, JobService.Budgets.DEFAULTS, clock).startWithoutThread();
    }

    /** Moves the clock to {@code at}, looks once, and waits until every run has ended (then looks again so each next run is set). */
    public void runDueAt(Instant at) throws InterruptedException {
        clock.set(at);
        jobs.tick();
        if (!jobs.awaitIdle(null, Duration.ofSeconds(10))) {
            throw new AssertionError("runs still going after 10 s");
        }
        jobs.tick();
    }

    /** The state of each run of a job, oldest first. */
    public java.util.List<String> states(String job) {
        executor.journal().refresh();
        java.util.List<com.ash.drishtiplatform.framework.jobs.run.RunRecord> l = new java.util.ArrayList<>(executor.journal().byJob(job, 1000));
        l.sort(java.util.Comparator.comparing(com.ash.drishtiplatform.framework.jobs.run.RunRecord::queued));
        return l.stream().map(com.ash.drishtiplatform.framework.jobs.run.RunRecord::state).toList();
    }

    @Override
    public void close() throws InterruptedException {
        jobs.awaitIdle(null, Duration.ofSeconds(10));
        jobs.close();
        executor.close();
    }
}
