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
package com.ash.drishtiplatform.framework.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.jobs.run.JobSettings;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunJournal;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A connector's scheduler timed by Drishti Jobs: a one-shot and a short period on the scheduler's timer, a period of 30 s or more as a job
 * on each node; the work on the given pool's threads; a task that throws runs no more; shut down, the jobs go.
 */
@Tag("kernel")
class JobsSchedulerTest {

    @TempDir
    Path dir;
    RunExecutor executor;
    JobService jobs;
    ExecutorService pool;
    JobsScheduler sched;

    @BeforeEach
    void up() {
        executor = new RunExecutor(new RunJournal(dir.resolve("journal"), "n1", Clock.systemUTC(), Duration.ofDays(7)), JobSettings.DEFAULTS, Clock.systemUTC())
                .recover();
        jobs = new JobService(new JobService.Ports(() -> "n1", job -> true, JobService.PauseLedger.inMemory(Clock.systemUTC()), (a, j, b, n, r) -> { }, null,
                d -> Optional.empty()), executor, null, Clock.systemUTC()).start();
        pool = Executors.newFixedThreadPool(2, Thread.ofPlatform().name("test-source-pool-", 0).daemon(true).factory());
        sched = new JobsScheduler(jobs, "Demo Feed", pool);
    }

    @AfterEach
    void down() throws Exception {
        sched.shutdown();
        jobs.awaitIdle(null, Duration.ofSeconds(10));
        jobs.close();
        executor.close();
        pool.shutdownNow();
    }

    @Test
    void aOneShotRunsOnThePoolAfterItsDelayAndGivesItsValue() throws Exception {
        AtomicReference<String> thread = new AtomicReference<>();
        long t0 = System.nanoTime();
        ScheduledFuture<String> f = sched.schedule(() -> {
            thread.set(Thread.currentThread().getName());
            return "done";
        }, 100, TimeUnit.MILLISECONDS);
        assertThat(f.get(10, TimeUnit.SECONDS)).isEqualTo("done");
        assertThat(Duration.ofNanos(System.nanoTime() - t0)).isGreaterThanOrEqualTo(Duration.ofMillis(100));
        assertThat(thread.get()).as("a platform thread of the pool, never a virtual one").startsWith("test-source-pool-");
        assertThat(jobs.list()).as("no job row").isEmpty();
        ScheduledFuture<?> never = sched.schedule(() -> { }, 1, TimeUnit.HOURS);
        assertThat(never.cancel(false)).isTrue();
        assertThat(never.isCancelled()).isTrue();
    }

    @Test
    void aShortPeriodRepeatsWithNoRowAndAThrowStopsIt() throws Exception {
        CountDownLatch three = new CountDownLatch(3);
        ScheduledFuture<?> f = sched.scheduleWithFixedDelay(three::countDown, 0, 50, TimeUnit.MILLISECONDS);
        assertThat(three.await(10, TimeUnit.SECONDS)).isTrue();
        f.cancel(false);
        assertThat(jobs.list()).isEmpty();
        AtomicInteger runs = new AtomicInteger();
        ScheduledFuture<?> bad = sched.scheduleAtFixedRate(() -> {
            runs.incrementAndGet();
            throw new IllegalStateException("broken");
        }, 0, 30, TimeUnit.MILLISECONDS);
        long until = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (!bad.isDone() && System.nanoTime() < until) {
            Thread.sleep(20);
        }
        Thread.sleep(200);
        assertThat(bad.isDone()).isTrue();
        assertThat(runs.get()).as("as a scheduled executor: a task that throws runs no more").isEqualTo(1);
    }

    @Test
    void aLongPeriodIsAJobOnEachNodeAndShutDownItGoes() throws Exception {
        CountDownLatch ran = new CountDownLatch(1);
        AtomicReference<String> thread = new AtomicReference<>();
        Instant before = Instant.now();
        ScheduledFuture<?> f = sched.scheduleWithFixedDelay(() -> {
            thread.set(Thread.currentThread().getName());
            ran.countDown();
        }, 60, 60, TimeUnit.SECONDS);
        assertThat(sched.jobIds()).hasSize(1).allMatch(i -> i.endsWith("-1"), "numbered per connector");
        String id = sched.jobIds().getFirst();
        assertThat(id).startsWith("host/source-demo-feed-");
        assertThat(jobs.next(id).orElseThrow()).isAfterOrEqualTo(before.plusSeconds(60));
        assertThat(f.getDelay(TimeUnit.SECONDS)).isBetween(50L, 60L);
        jobs.runNow(id, "test", "now");
        assertThat(ran.await(10, TimeUnit.SECONDS)).isTrue();
        assertThat(thread.get()).startsWith("test-source-pool-");
        sched.shutdown();
        assertThat(jobs.list()).isEmpty();
        assertThat(sched.isShutdown()).isTrue();
    }
}
