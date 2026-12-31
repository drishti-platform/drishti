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
        jobs = new JobService(new JobService.Ports(() -> "n1", job -> true, JobService.PauseLedger.inMemory(Clock.systemUTC()), (a, j, b, n, r) -> { }, null), executor, null, Clock.systemUTC()).start();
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

    @Test
    void aDiskCachesDailyClearingIsAJobOfTheNodesSchedulerUntilItCloses() throws Exception {
        java.time.ZoneId ny = java.time.ZoneId.of("America/New_York");
        Instant before = Instant.now();
        var cache = new com.ash.drishtiplatform.framework.diskcache.DiskCache(dir.resolve("cache"), 1 << 20, java.time.LocalTime.of(2, 30, 15), ny, sched,
                Clock.systemUTC());
        try {
            assertThat(jobs.list()).singleElement().satisfies(v -> {
                assertThat(v.id()).startsWith("host/source-demo-feed-");
                assertThat(v.title()).endsWith("daily clearing of its disk cache");
            });
            Instant next = jobs.next(sched.jobIds().getFirst()).orElseThrow();
            assertThat(next).isAfter(before).isBefore(before.plus(Duration.ofHours(26)));
            assertThat(next.atZone(ny).toLocalTime().getSecond()).isEqualTo(15);
        } finally {
            cache.close();
        }
        assertThat(jobs.list()).as("its job goes with the cache").isEmpty();
    }

    @Test
    void aLongPeriodThatThrowsFailsItsRunAndRunsNoMore() throws Exception {
        AtomicInteger runs = new AtomicInteger();
        ScheduledFuture<?> f = sched.scheduleAtFixedRate(() -> {
            runs.incrementAndGet();
            throw new IllegalStateException("broken");
        }, 60, 60, TimeUnit.SECONDS);
        String id = sched.jobIds().getFirst();
        jobs.runNow(id, "test", "now");
        assertThat(jobs.awaitIdle(id, Duration.ofSeconds(10))).isTrue();
        assertThat(runs).hasValue(1);
        assertThat(f.isDone()).as("as a scheduled executor: a task that throws runs no more").isTrue();
        assertThat(jobs.list()).as("its job goes").isEmpty();
        executor.journal().refresh();
        assertThat(executor.journal().byJob(id, 10)).extracting(com.ash.drishtiplatform.framework.jobs.run.RunRecord::state)
                .containsExactly(com.ash.drishtiplatform.framework.jobs.run.RunRecord.FAILED);
    }

    /**
     * The reactive coalescer's pattern under a burst: each event cancels its key's timer and arms a new one. With 60 jobs registered, a burst
     * of N events through the scheduler is measured against a plain scheduled pool: events a second, the clock's looks, and the delay from
     * the burst's last event to its one fire. The numbers are printed, not asserted (a loaded machine moves them); the test asserts one
     * fire for the burst and that the clock is not woken once per event.
     */
    @Test
    void aBurstOfRearmedOneShotsLikeTheCoalescersFiresOnceSoonAfterTheLastEvent() throws Exception {
        for (int i = 0; i < 60; i++) {
            jobs.register(com.ash.drishtiplatform.api.kernel.preview.JobDefinition.hostChore("host/load-" + i, null,
                    com.ash.drishtiplatform.api.kernel.preview.JobSchedule.every(Duration.ofMinutes(5)),
                    com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Target.host("load"),
                    com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Where.EVERY_NODE),
                    ctx -> com.ash.drishtiplatform.api.kernel.preview.JobResult.ok(""));
        }
        int n = 20_000;
        java.util.concurrent.ScheduledExecutorService plain = Executors.newScheduledThreadPool(2);
        try {
            long[] old = burst(plain, n);
            long looksBefore = jobs.looks();
            long[] now = burst(sched, n);
            long looks = jobs.looks() - looksBefore;
            System.out.printf("coalescer burst of %d: scheduled pool %d events/s, fire %d ms after the last; Drishti Jobs %d events/s, fire %d ms after"
                    + " the last, %d looks of the clock%n", n, old[0], old[1], now[0], now[1], looks);
            assertThat(looks).as("the clock is not woken once per event").isLessThan(n / 10);
        } finally {
            plain.shutdownNow();
        }
    }

    /** One key re-armed n times, 50 ms quiet: answers {events a second, ms from the last event to the one fire}. */
    private static long[] burst(java.util.concurrent.ScheduledExecutorService s, int n) throws InterruptedException {
        AtomicInteger fires = new AtomicInteger();
        CountDownLatch fired = new CountDownLatch(1);
        long[] firedAt = new long[1];
        Runnable fire = () -> {
            firedAt[0] = System.nanoTime();
            fires.incrementAndGet();
            fired.countDown();
        };
        ScheduledFuture<?> timer = null;
        long t0 = System.nanoTime();
        for (int i = 0; i < n; i++) {
            if (timer != null) {
                timer.cancel(false);
            }
            timer = s.schedule(fire, 50, TimeUnit.MILLISECONDS);
        }
        long last = System.nanoTime();
        assertThat(fired.await(10, TimeUnit.SECONDS)).isTrue();
        Thread.sleep(100);
        long burstMs = (last - t0) / 1_000_000;
        if (burstMs < 50) {
            assertThat(fires).as("a burst shorter than the quiet time fires once").hasValue(1);
        } else {                                                        // each extra fire needs a pause of the burst past the quiet time
            assertThat(fires.get()).as("fires for a burst of " + burstMs + " ms").isBetween(1, (int) (1 + burstMs / 50));
        }
        return new long[] {n * 1_000_000_000L / Math.max(1, last - t0), (firedAt[0] - last) / 1_000_000};
    }
}
