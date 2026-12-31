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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Concurrency;
import com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Overlap;
import com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Resources;
import com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Where;
import com.ash.drishtiplatform.api.kernel.preview.JobResult;
import com.ash.drishtiplatform.api.kernel.preview.JobSchedule;
import com.ash.drishtiplatform.api.kernel.preview.JobView;
import com.ash.drishtiplatform.api.kernel.preview.JobTarget;
import com.ash.drishtiplatform.api.kernel.preview.Jobs;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The scheduler on a hand-moved clock: fires, every rules, overlap, groups and budgets, misfire, quiet journal, switches, operators. */
@Tag("kernel")
class JobServiceTest {

    static final class HandClock extends Clock {
        private final AtomicReference<Instant> now;

        HandClock(Instant start) {
            now = new AtomicReference<>(start);
        }

        void advance(Duration d) {
            now.updateAndGet(i -> i.plus(d));
        }

        void set(Instant i) {
            now.set(i);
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

    @TempDir Path dir;
    final HandClock clock = new HandClock(Instant.parse("2027-02-01T12:00:00Z"));
    final AtomicBoolean owner = new AtomicBoolean(true);
    final List<String> audit = new CopyOnWriteArrayList<>();
    final List<JobService> made = new ArrayList<>();
    /** Counted down at teardown: targets that ignore interrupts stop here, so no test leaves a run behind it. */
    final CountDownLatch teardown = new CountDownLatch(1);
    RunExecutor executor;
    JobService.PauseLedger pauses;

    JobService service(JobService.Budgets budgets) {
        executor = new RunExecutor(new RunJournal(dir.resolve("jobs/journal"), "n1", clock, Duration.ofDays(7)), JobSettings.DEFAULTS, clock).recover();
        return serviceOn(executor, budgets);
    }

    JobService serviceOn(RunExecutor ex, JobService.Budgets budgets) {
        pauses = JobService.PauseLedger.inMemory(clock);
        JobService s = new JobService(new JobService.Ports(() -> "n1", job -> owner.get(), pauses,
                (action, job, by, node, reason) -> audit.add(action + " " + job + " " + by + " " + node + " " + reason), null), ex, budgets, clock);
        made.add(s);
        return s;
    }

    /** Every run ends, every service and the executor stop, before the temporary folder goes: nothing writes into it after the test. */
    @AfterEach
    void close() throws InterruptedException {
        teardown.countDown();
        for (JobService s : made) {
            assertThat(s.awaitIdle(null, WAIT)).as("runs still in flight at the end of the test").isTrue();
            s.close();
        }
        if (executor != null) {
            executor.close();
        }
    }

    static final Duration WAIT = Duration.ofSeconds(10);

    static void await(CountDownLatch l) throws InterruptedException {
        assertThat(l.await(WAIT.toSeconds(), TimeUnit.SECONDS)).as("waited " + WAIT).isTrue();
    }

    List<RunRecord> runs(String job) {
        executor.journal().refresh();
        List<RunRecord> l = new ArrayList<>(executor.journal().byJob(job, 1000));
        l.sort(java.util.Comparator.comparing(RunRecord::queued).thenComparing(RunRecord::runId));
        return l;
    }

    /** Waits on the service's monitor (no polling) until no run of the job, or of any job (null), is in flight. */
    static void idle(JobService s, String job) throws InterruptedException {
        assertThat(s.awaitIdle(job, WAIT)).as("%s still running after %s", job, WAIT).isTrue();
    }

    static JobTarget ok(AtomicInteger count) {
        return ctx -> {
            count.incrementAndGet();
            return JobResult.ok("done");
        };
    }

    static JobDefinition host(String id, JobSchedule when) {
        return JobDefinition.hostChore(id, null, when, JobDefinition.Target.host("chore"), Where.EVERY_NODE);
    }

    // ------------------------------------------------------------------------------------------------------------ the timer

    @Test
    void aOneShotRunsOnceWhenItsDelayHasPassedWithNoJobRowAndCanBeCancelled() throws Exception {
        JobService s = service(null).startWithoutThread();
        CountDownLatch ran = new CountDownLatch(1);
        AtomicInteger n = new AtomicInteger();
        s.later(Duration.ofSeconds(2), "refresh", () -> {
            n.incrementAndGet();
            ran.countDown();
        });
        AutoCloseable cancelled = s.later(Duration.ofSeconds(2), "never", n::incrementAndGet);
        cancelled.close();
        s.later(Duration.ofSeconds(1), "fails", () -> {
            throw new IllegalStateException("a failure is logged");
        });
        clock.advance(Duration.ofMillis(1999));
        s.tick();
        assertThat(n).hasValue(0);
        clock.advance(Duration.ofMillis(1));
        s.tick();
        await(ran);
        s.tick();
        Thread.sleep(100);
        assertThat(n).as("once, and not the cancelled one").hasValue(1);
        assertThat(s.list()).isEmpty();
    }

    @Test
    void aChoreOnEachNodeRunsAfterItsFirstWaitThenEveryPeriodFromItsEndAndAFailureIsARun() throws Exception {
        JobService s = service(null).startWithoutThread();
        owner.set(false);                                                    // each node: owning nothing changes nothing
        AtomicInteger n = new AtomicInteger();
        AutoCloseable handle = s.everyOnEachNode("host/purge", "Purge", Duration.ofHours(24), Duration.ofMinutes(1), () -> {
            if (n.incrementAndGet() == 1) {
                throw new IllegalStateException("the store was busy");
            }
        });
        assertThat(s.next("host/purge")).contains(Instant.parse("2027-02-01T12:01:00Z"));
        clock.set(Instant.parse("2027-02-01T12:01:00Z"));
        s.tick();
        idle(s, "host/purge");
        s.tick();
        assertThat(s.next("host/purge")).as("a day after the end of the failed run").contains(Instant.parse("2027-02-02T12:01:00Z"));
        clock.set(Instant.parse("2027-02-02T12:01:00Z"));
        s.tick();
        idle(s, "host/purge");
        assertThat(runs("host/purge")).extracting(RunRecord::state).containsExactly(RunRecord.FAILED, RunRecord.DONE);
        handle.close();
        assertThat(s.list()).isEmpty();
    }

    @Test
    void theClockThreadWakesForAOneShot() throws Exception {
        executor = new RunExecutor(new RunJournal(dir.resolve("real"), "n1", Clock.systemUTC(), Duration.ofDays(7)), JobSettings.DEFAULTS, Clock.systemUTC())
                .recover();
        JobService real = new JobService(new JobService.Ports(() -> "n1", job -> true, JobService.PauseLedger.inMemory(Clock.systemUTC()),
                (a, j, b, nd, r) -> { }, null), executor, null, Clock.systemUTC()).start();
        made.add(real);
        CountDownLatch ran = new CountDownLatch(1);
        long t0 = System.nanoTime();
        real.later(Duration.ofMillis(50), "soon", ran::countDown);
        await(ran);
        assertThat(Duration.ofNanos(System.nanoTime() - t0)).as("not the clock's 30 s look").isLessThan(Duration.ofSeconds(5));
    }

    // ------------------------------------------------------------------------------------------------------------ fires

    @Test
    void aCronJobFiresAtItsInstantAndTheRunIsJournalled() throws Exception {
        JobService s = service(null).startWithoutThread();
        AtomicInteger n = new AtomicInteger();
        s.register(host("host/eod", JobSchedule.at("0 30 18 * * *", ZoneId.of("America/New_York"))), ok(n));
        assertThat(s.next("host/eod")).contains(Instant.parse("2027-02-01T23:30:00Z"));
        clock.set(Instant.parse("2027-02-01T23:29:59Z"));
        s.tick();
        assertThat(n).hasValue(0);
        clock.set(Instant.parse("2027-02-01T23:30:00Z"));
        s.tick();
        idle(s, "host/eod");
        assertThat(n).hasValue(1);
        RunRecord r = runs("host/eod").getFirst();
        assertThat(r.state()).isEqualTo(RunRecord.DONE);
        assertThat(r.trigger()).isEqualTo("schedule");
        assertThat(r.runAs()).isEqualTo("system");
        assertThat(r.scheduledFor()).isEqualTo(Instant.parse("2027-02-01T23:30:00Z"));
        assertThat(s.next("host/eod")).contains(Instant.parse("2027-02-02T23:30:00Z"));
        assertThat(s.show("host/eod").lastState()).isEqualTo(RunRecord.DONE);
    }

    @Test
    void aClockThatJumpedFiresOnceNotOncePerMissedFire() throws Exception {
        JobService s = service(null).startWithoutThread();
        AtomicInteger n = new AtomicInteger();
        s.register(host("host/hourly", JobSchedule.at("hourly", ZoneOffset.UTC)), ok(n));
        clock.advance(Duration.ofHours(5));
        s.tick();
        idle(s, "host/hourly");
        s.tick();
        assertThat(n).hasValue(1);
        assertThat(s.next("host/hourly")).contains(Instant.parse("2027-02-01T18:00:00Z"));
    }

    @Test
    void everyIsMeasuredFromTheEndOfTheRunUnlessFixedRate() throws Exception {
        JobService s = service(null).startWithoutThread();
        CountDownLatch release = new CountDownLatch(1);
        s.register(host("host/delay", JobSchedule.every(Duration.ofMinutes(10), Duration.ofMinutes(1), false)), ctx -> {
            release.await();
            return JobResult.ok("");
        });
        s.register(host("host/rate", JobSchedule.every(Duration.ofMinutes(10), Duration.ofMinutes(1), true)), ctx -> JobResult.ok(""));
        assertThat(s.next("host/delay")).contains(Instant.parse("2027-02-01T12:01:00Z"));
        clock.advance(Duration.ofMinutes(1));
        s.tick();
        assertThat(s.next("host/rate")).contains(Instant.parse("2027-02-01T12:11:00Z"));
        assertThat(s.next("host/delay")).isEmpty();                     // running: the next comes from its end
        clock.advance(Duration.ofMinutes(3));
        release.countDown();
        idle(s, "host/delay");
        assertThat(s.next("host/delay")).contains(Instant.parse("2027-02-01T12:14:00Z"));
    }

    // ------------------------------------------------------------------------------------------------------------ overlap and limits

    @Test
    void overlapSkipQueueAndAllow() throws Exception {
        JobService s = service(null).startWithoutThread();
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger started = new AtomicInteger();
        CountDownLatch fiveIn = new CountDownLatch(5);
        JobTarget slow = ctx -> {
            started.incrementAndGet();
            fiveIn.countDown();
            release.await();
            return JobResult.ok("");
        };
        JobSchedule minute = JobSchedule.at("0 * * * * *", ZoneOffset.UTC);
        s.register(host("host/skip", minute), slow);
        s.register(host("host/queue", minute).concurrency(new Concurrency(Overlap.QUEUE, null, 1)), slow);
        s.register(host("host/allow", minute).concurrency(new Concurrency(Overlap.ALLOW, null, 1)), slow);
        for (int i = 0; i < 3; i++) {
            clock.advance(Duration.ofMinutes(1));
            s.tick();
        }
        await(fiveIn);                                                  // skip 1, queue 1 (one waiting), allow 3
        assertThat(runs("host/skip")).extracting(RunRecord::state).containsExactly(RunRecord.RUNNING, RunRecord.SKIPPED, RunRecord.SKIPPED);
        assertThat(runs("host/skip").get(1).words()).isEqualTo("the run before is still running");
        assertThat(runs("host/queue")).extracting(RunRecord::state).containsExactly(RunRecord.RUNNING, RunRecord.SKIPPED);   // one waits, the third skipped
        assertThat(s.running("host/allow")).hasSize(3);
        release.countDown();
        idle(s, null);                                                  // the waiting one starts inside the end of the first, never idle between
        assertThat(started).hasValue(6);
        assertThat(runs("host/queue")).extracting(RunRecord::state).containsExactly(RunRecord.DONE, RunRecord.SKIPPED, RunRecord.DONE);
    }

    @Test
    void aJobReplacedWhileItRunsRunsAgainAtItsNextFire() throws Exception {
        JobService s = service(null).startWithoutThread();
        CountDownLatch in = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger n = new AtomicInteger();
        JobTarget slow = ctx -> {
            n.incrementAndGet();
            in.countDown();
            release.await();
            return JobResult.ok("");
        };
        JobSchedule minute = JobSchedule.at("0 * * * * *", ZoneOffset.UTC);
        s.register(host("host/swap", minute), slow);
        clock.advance(Duration.ofMinutes(1));
        s.tick();
        await(in);
        s.register(host("host/swap", minute).concurrency(new Concurrency(Overlap.SKIP, null, 1)), slow);   // replaced while its run is in flight
        release.countDown();
        idle(s, null);
        clock.advance(Duration.ofMinutes(1));
        s.tick();
        idle(s, null);
        assertThat(n).as("the replaced job runs at its next fire").hasValue(2);
        assertThat(runs("host/swap")).extracting(RunRecord::state).containsExactly(RunRecord.DONE, RunRecord.DONE);
        AtomicInteger quiet = new AtomicInteger();
        CountDownLatch qIn = new CountDownLatch(1);
        CountDownLatch qRelease = new CountDownLatch(1);
        JobTarget qSlow = ctx -> {
            if (quiet.incrementAndGet() == 1) {
                qIn.countDown();
                qRelease.await();
            }
            return JobResult.ok("");
        };
        s.register(host("host/quiet-swap", JobSchedule.every(Duration.ofSeconds(30), Duration.ZERO, true)), qSlow);
        s.tick();
        await(qIn);
        s.register(host("host/quiet-swap", JobSchedule.every(Duration.ofSeconds(30), Duration.ZERO, true)), qSlow);
        qRelease.countDown();
        idle(s, null);
        clock.advance(Duration.ofSeconds(30));
        s.tick();
        idle(s, null);
        assertThat(quiet).as("a quiet job replaced while it ran runs again too").hasValue(2);
    }

    @Test
    void aRunLeftFromARemovedJobDoesNotLetTheJobRegisteredAgainOverlapItself() throws Exception {
        JobService s = service(null).startWithoutThread();
        List<CountDownLatch> releases = List.of(new CountDownLatch(1), new CountDownLatch(1), new CountDownLatch(1));
        List<CountDownLatch> ins = List.of(new CountDownLatch(1), new CountDownLatch(1), new CountDownLatch(1));
        AtomicInteger n = new AtomicInteger();
        JobTarget slow = ctx -> {
            int k = n.getAndIncrement();
            ins.get(k).countDown();
            releases.get(k).await();
            return JobResult.ok("");
        };
        JobSchedule minute = JobSchedule.at("0 * * * * *", ZoneOffset.UTC);
        s.register(host("host/again", minute), slow);
        clock.advance(Duration.ofMinutes(1));
        s.tick();
        await(ins.get(0));                                              // run 1 of the first definition
        s.remove("host/again");
        s.register(host("host/again", minute), slow);
        clock.advance(Duration.ofMinutes(1));
        s.tick();
        await(ins.get(1));                                              // run 1 of the job registered again
        releases.get(0).countDown();                                    // the left-over run ends
        assertThat(s.awaitIdle("host/again", Duration.ofMillis(300))).isFalse();
        clock.advance(Duration.ofMinutes(1));
        s.tick();
        assertThat(n).as("the job registered again still runs, so its next fire is skipped").hasValue(2);
        assertThat(runs("host/again").get(runs("host/again").size() - 1).state()).isEqualTo(RunRecord.SKIPPED);
        releases.get(1).countDown();
        releases.get(2).countDown();
        idle(s, null);
    }

    @Test
    void aRunThatCannotStartGivesItsSlotBackAndTheJobRunsAtItsNextFire() throws Exception {
        JobService s = service(new JobService.Budgets(1, 1, 1, 1000, Duration.ZERO)).startWithoutThread();
        AtomicInteger n = new AtomicInteger();
        AtomicInteger other = new AtomicInteger();
        JobSchedule minute = JobSchedule.at("0 * * * * *", ZoneOffset.UTC);
        s.register(host("host/a", minute).resources(JobDefinition.Resources.IO), ok(n));
        s.register(host("host/b", minute).resources(JobDefinition.Resources.IO), ok(other));
        Path root = executor.journal().root();
        java.nio.file.Files.createDirectories(root);
        List<Path> all;
        try (var walk = java.nio.file.Files.walk(root)) {
            all = walk.toList();
        }
        all.forEach(f -> f.toFile().setWritable(false));               // no row of the journal can be written now
        org.junit.jupiter.api.Assumptions.assumeFalse(java.nio.file.Files.isWritable(root), "a user who writes anywhere (root) cannot test this");
        try {
            clock.advance(Duration.ofMinutes(1));
            s.tick();                                                   // the journal cannot be written: neither run starts, the look goes on
            idle(s, null);
            assertThat(n.get() + other.get()).isZero();
            assertThat(s.running("host/a")).isEmpty();
        } finally {
            all.forEach(f -> f.toFile().setWritable(true));
        }
        clock.advance(Duration.ofMinutes(1));
        s.tick();
        idle(s, null);
        s.tick();
        idle(s, null);
        assertThat(n).as("the job and its one IO slot were given back").hasValue(1);
        assertThat(other).as("the other job of the class got the slot too").hasValue(1);
    }

    @Test
    void aOneShotAskedBeforeTheStartRunsOnceStarted() throws Exception {
        JobService s = service(null);
        CountDownLatch ran = new CountDownLatch(1);
        s.later(Duration.ofSeconds(5), "early", ran::countDown);
        s.startWithoutThread();
        assertThat(ran.getCount()).as("not before its delay").isOne();
        clock.advance(Duration.ofSeconds(5));
        s.tick();
        await(ran);
    }

    @Test
    void aJobDeclaredOffIsListedNeverFiresAndWritesNoRow() throws Exception {
        JobService s = service(null).startWithoutThread();
        AtomicInteger n = new AtomicInteger();
        s.register(host("host/off", JobSchedule.at("daily 06:00", ZoneOffset.UTC)).enabled(false), ok(n));
        assertThat(s.list()).extracting(JobView::id).contains("host/off");
        assertThat(s.next("host/off")).isEmpty();
        for (int d = 0; d < 3; d++) {
            clock.advance(Duration.ofDays(1));
            s.tick();
        }
        assertThat(runs("host/off")).as("no refused row a day").isEmpty();
        s.runNow("host/off", "admin-user", "check");
        idle(s, null);
        assertThat(n).hasValue(0);
        assertThat(runs("host/off")).extracting(RunRecord::words).containsExactly("not active: the job is declared off");
    }

    @Test
    void aJobDeclaredOffWithAnEveryStaysOffAfterARunNow() throws Exception {
        JobService s = service(null).startWithoutThread();
        AtomicInteger n = new AtomicInteger();
        s.register(host("host/off-every", JobSchedule.every(Duration.ofMinutes(10))).enabled(false), ok(n));
        s.runNow("host/off-every", "admin-user", "check");
        idle(s, null);
        for (int i = 0; i < 3; i++) {
            clock.advance(Duration.ofMinutes(10));
            s.tick();
            idle(s, null);
        }
        assertThat(n).hasValue(0);
        assertThat(s.next("host/off-every")).isEmpty();
        assertThat(runs("host/off-every")).as("only the Run now's refused row").hasSize(1);
    }

    @Test
    void aOneShotAfterCloseIsRefusedNotSilent() throws Exception {
        JobService s = service(null).startWithoutThread();
        s.close();
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> s.later(Duration.ofSeconds(1), "late", () -> { }))
                .isInstanceOf(java.util.concurrent.RejectedExecutionException.class).hasMessageContaining("late");
    }

    @Test
    void aGroupAndABudgetClassAdmitTheirMaxAndTheRestWait() throws Exception {
        JobService s = service(new JobService.Budgets(4, 1, 2, 1, Duration.ZERO)).startWithoutThread();
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger inside = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        CountDownLatch firstIn = new CountDownLatch(1);
        JobTarget t = ctx -> {
            most.accumulateAndGet(inside.incrementAndGet(), Math::max);
            firstIn.countDown();
            release.await();
            inside.decrementAndGet();
            return JobResult.ok("");
        };
        JobSchedule soon = JobSchedule.every(Duration.ofHours(1), Duration.ofMinutes(1), false);
        s.register(host("host/h1", soon).resources(Resources.HEAVY), t);
        s.register(host("host/h2", soon).resources(Resources.HEAVY), t);
        s.register(host("host/h3", soon).resources(Resources.HEAVY), t);
        clock.advance(Duration.ofMinutes(1));
        s.tick();
        await(firstIn);
        assertThat(runs("host/h3")).extracting(RunRecord::state, RunRecord::words)                   // the waiting line holds one: the third is refused
                .containsExactly(org.assertj.core.groups.Tuple.tuple(RunRecord.REFUSED, "the waiting line of this node's jobs is full (1 waiting): it runs at its next fire"));
        release.countDown();
        idle(s, null);                                                  // h2 starts inside the end of h1, never idle between
        assertThat(runs("host/h2")).extracting(RunRecord::state).containsExactly(RunRecord.DONE);
        assertThat(most).hasValue(1);
    }

    @Test
    void aTargetThatDoesNotStopIsFailedAtItsTimeout() throws Exception {
        JobService s = service(null).startWithoutThread();
        CountDownLatch entered = new CountDownLatch(1);
        s.register(host("host/stuck", JobSchedule.every(Duration.ofHours(1), Duration.ZERO, false)).timeout(Duration.ofMinutes(5)), ctx -> {
            entered.countDown();
            while (true) {
                try {
                    teardown.await();                                   // a target that does not stop when asked (until the test ends)
                    return JobResult.ok("");
                } catch (InterruptedException ignored) {
                    // ignores the stop
                }
            }
        });
        s.tick();
        await(entered);
        assertThat(runs("host/stuck").getFirst().state()).isEqualTo(RunRecord.RUNNING);
        clock.advance(Duration.ofMinutes(6));
        executor.tick();
        s.tick();
        assertThat(runs("host/stuck").getFirst().state()).isEqualTo(RunRecord.FAILED);
        assertThat(runs("host/stuck").getFirst().words()).isEqualTo("did not finish within its timeout of 5 min");
        assertThat(s.running("host/stuck")).isEmpty();                   // its slot is back
    }

    // ------------------------------------------------------------------------------------------------------------ misfire

    @Test
    void oneCatchUpAfterDowntimeWithinTheGraceStaggered() throws Exception {
        JobService s = service(new JobService.Budgets(4, 1, 2, 1000, Duration.ofSeconds(5)));
        AtomicInteger a = new AtomicInteger();
        AtomicInteger b = new AtomicInteger();
        AtomicInteger late = new AtomicInteger();
        AtomicInteger never = new AtomicInteger();
        JobSchedule daily = JobSchedule.at("daily 06:00", ZoneOffset.UTC);
        s.seedLastFired("host/a", Instant.parse("2027-01-30T06:00:00Z"));             // missed 01-31 and 02-01: one catch-up
        s.seedLastFired("host/b", Instant.parse("2027-01-31T06:00:00Z"));
        s.seedLastFired("host/late", Instant.parse("2027-01-31T06:00:00Z"));
        s.register(host("host/a", daily).misfire(JobDefinition.Misfire.RUN_ONCE, null), ok(a));
        s.register(host("host/b", daily).misfire(JobDefinition.Misfire.RUN_ONCE, null), ok(b));
        s.register(host("host/late", daily).misfire(JobDefinition.Misfire.RUN_ONCE, Duration.ofHours(2)), ok(late));   // 6 h late: past its grace
        s.register(host("host/never", daily).misfire(JobDefinition.Misfire.RUN_ONCE, null), ok(never));                // never ran: nothing known
        s.startWithoutThread();
        idle(s, "host/a");
        assertThat(a.get() + b.get()).isEqualTo(1);                      // staggered: one now, the other 5 s later
        clock.advance(Duration.ofSeconds(5));
        s.tick();
        idle(s, "host/b");
        assertThat(a).hasValue(1);
        assertThat(b).hasValue(1);
        assertThat(late).hasValue(0);
        assertThat(never).hasValue(0);
        RunRecord r = runs("host/a").getFirst();
        assertThat(r.trigger()).isEqualTo("catch-up");
        assertThat(r.scheduledFor()).isEqualTo(Instant.parse("2027-01-31T06:00:00Z"));
    }

    @Test
    void lastFiredComesFromTheJournalAfterARestart() throws Exception {
        JobService first = service(null).startWithoutThread();
        AtomicInteger n = new AtomicInteger();
        JobDefinition d = host("host/eod", JobSchedule.at("daily 18:00", ZoneOffset.UTC)).misfire(JobDefinition.Misfire.RUN_ONCE, null);
        first.register(d, ok(n));
        clock.set(Instant.parse("2027-02-01T18:00:00Z"));
        first.tick();
        idle(first, "host/eod");
        first.close();
        clock.set(Instant.parse("2027-02-03T09:00:00Z"));               // down over 02-02 18:00
        JobService second = serviceOn(executor, null);
        second.register(d, ok(n));
        second.startWithoutThread();
        idle(second, "host/eod");
        assertThat(n).hasValue(2);
        assertThat(runs("host/eod")).extracting(RunRecord::trigger).containsExactly("schedule", "catch-up");
    }

    @Test
    void fiveHundredJobsAtStartCatchUpOneAtATime() throws Exception {
        JobService s = service(new JobService.Budgets(4, 1, 2, 1000, Duration.ofSeconds(2)));
        AtomicInteger n = new AtomicInteger();
        for (int i = 0; i < 500; i++) {
            String id = "host/j" + i;
            s.seedLastFired(id, Instant.parse("2027-01-30T06:00:00Z"));
            s.register(host(id, JobSchedule.at("daily 06:00", ZoneOffset.UTC)).misfire(JobDefinition.Misfire.RUN_ONCE, null), ok(n));
        }
        s.startWithoutThread();
        idle(s, null);
        assertThat(n).hasValue(1);
        clock.advance(Duration.ofSeconds(2));
        s.tick();
        idle(s, null);
        assertThat(n).hasValue(2);                                       // never a burst
    }

    // ------------------------------------------------------------------------------------------------------------ quiet jobs

    @FunctionalInterface
    interface Steps {
        void accept(int k) throws InterruptedException;
    }

    @Test
    void aQuietJobJournalsStateChangesFailuresAndAnHourlySummary() throws Exception {
        JobService s = service(null).startWithoutThread();
        AtomicReference<String> next = new AtomicReference<>("ok");
        AtomicInteger calls = new AtomicInteger();
        s.register(host("host/look", JobSchedule.every(Duration.ofSeconds(30))), ctx -> {
            calls.incrementAndGet();
            return switch (next.get()) {
                case "fail" -> JobResult.failed("the source did not answer");
                case "skip" -> JobResult.skipped("nothing was due");
                default -> JobResult.ok("checked");
            };
        });
        Steps step = k -> {
            for (int i = 0; i < k; i++) {
                int before = calls.get();
                clock.advance(Duration.ofSeconds(30));
                s.tick();
                idle(s, "host/look");
                assertThat(calls).hasValue(before + 1);
                assertThat(s.next("host/look")).isPresent();
            }
        };
        step.accept(5);
        assertThat(runs("host/look")).hasSize(1);                        // ok once
        next.set("skip");
        step.accept(3);
        assertThat(runs("host/look")).hasSize(1);                        // nothing was due: nothing written
        next.set("fail");
        step.accept(2);
        assertThat(runs("host/look")).extracting(RunRecord::state).containsExactly(RunRecord.DONE, RunRecord.FAILED, RunRecord.FAILED);
        next.set("ok");
        step.accept(3);
        assertThat(runs("host/look")).hasSize(4);
        step.accept(110);                                                // past the hour: one summary
        List<RunRecord> all = runs("host/look");
        assertThat(all).hasSize(5);
        assertThat(all.getLast().words()).startsWith("in the last hour: ").contains("2 failed");
    }

    // ------------------------------------------------------------------------------------------------------------ switches and operators

    @Test
    void pausedDoesNotFireRunNowStillRuns() throws Exception {
        JobService s = service(null).startWithoutThread();
        AtomicInteger n = new AtomicInteger();
        s.register(host("host/p", JobSchedule.at("hourly", ZoneOffset.UTC)), ok(n));
        s.pause("host/p", "ana", "month end");
        assertThat(s.show("host/p").state()).isEqualTo("paused");
        assertThat(s.show("host/p").why()).startsWith("paused by ana at").endsWith(": month end");
        clock.set(Instant.parse("2027-02-01T14:00:00Z"));
        s.tick();
        assertThat(n).hasValue(0);
        String id = s.runNow("host/p", "ana", "check");
        idle(s, "host/p");
        assertThat(n).hasValue(1);
        RunRecord r = executor.journal().get(id).orElseThrow();
        assertThat(r.trigger()).isEqualTo("admin");
        assertThat(r.by()).isEqualTo("ana");
        assertThat(r.runAs()).isEqualTo("system");
        s.resume("host/p", "ana", "done");
        assertThat(s.next("host/p")).contains(Instant.parse("2027-02-01T15:00:00Z"));
        s.skipNext("host/p", "ana", "holiday");
        clock.set(Instant.parse("2027-02-01T15:00:00Z"));
        s.tick();
        assertThat(n).hasValue(1);
        assertThat(runs("host/p").getLast().state()).isEqualTo(RunRecord.SKIPPED);
        assertThat(audit).containsExactly("pause host/p ana n1 month end", "run host/p ana n1 check", "resume host/p ana n1 done",
                "skip-next host/p ana n1 holiday");
    }

    @Test
    void aClusterOnceJobFiresOnlyOnItsOwnersNode() {
        JobService s = service(null).startWithoutThread();
        AtomicInteger n = new AtomicInteger();
        s.register(JobDefinition.of("market_data/feed-refresh", null, JobSchedule.at("hourly", ZoneOffset.UTC), JobDefinition.Target.feed("market_data")), ok(n));
        owner.set(false);
        clock.set(Instant.parse("2027-02-01T13:00:00Z"));
        s.tick();
        assertThat(n).hasValue(0);
        assertThat(runs("market_data/feed-refresh")).isEmpty();          // the owner's node writes it
        String id = s.runNow("market_data/feed-refresh", "ana", "");
        assertThat(executor.journal().get(id).orElseThrow().words()).isEqualTo("another node runs this job (the owner of market_data): run it there");
    }

    @Test
    void aFailedScheduledRunRetriesWithBackoffARunNowNever() throws Exception {
        JobService s = service(null).startWithoutThread();
        AtomicInteger n = new AtomicInteger();
        s.register(host("host/r", JobSchedule.at("daily 13:00", ZoneOffset.UTC)).retries(new JobDefinition.Retries(2, Duration.ofMinutes(1), 3)), ctx -> {
            n.incrementAndGet();
            return JobResult.failed("down");
        });
        clock.set(Instant.parse("2027-02-01T13:00:00Z"));
        s.tick();
        idle(s, "host/r");
        clock.advance(Duration.ofMinutes(1));
        s.tick();
        idle(s, "host/r");
        clock.advance(Duration.ofMinutes(2));
        s.tick();
        assertThat(n).hasValue(2);                                       // the second retry waits 3 min
        clock.advance(Duration.ofMinutes(1));
        s.tick();
        idle(s, "host/r");
        clock.advance(Duration.ofHours(1));
        s.tick();
        assertThat(n).hasValue(3);
        assertThat(runs("host/r")).extracting(RunRecord::trigger).containsExactly("schedule", "retry", "retry");
        s.runNow("host/r", "ana", "");
        idle(s, "host/r");
        clock.advance(Duration.ofHours(1));
        s.tick();
        assertThat(n).hasValue(4);
        assertThat(s.show("host/r").health()).isEqualTo("ok");
    }

    @Test
    void anEventInAlsoOnFiresTheJob() throws Exception {
        JobService s = service(null).startWithoutThread();
        AtomicInteger n = new AtomicInteger();
        s.register(host("host/warm", JobSchedule.none()).alsoOn(List.of("load-ready:trades")), ok(n));
        s.event("load-ready", "positions");
        s.event("load-ready", "trades");
        idle(s, "host/warm");
        assertThat(n).hasValue(1);
        assertThat(runs("host/warm").getFirst().trigger()).isEqualTo("event");
    }

    @Test
    void aModulesDoorTakesOnlyItsOwnIds() {
        JobService s = service(null).startWithoutThread();
        Jobs door = s.forModule("banking");
        door.register(JobDefinition.of("banking/var-prewarm", null, JobSchedule.at("0 30 2 * * *", ZoneId.of("America/New_York")),
                JobDefinition.Target.engine("market-risk", "prewarm-index")), ctx -> JobResult.ok(""));
        s.register(host("host/purge", JobSchedule.at("daily 01:00", ZoneOffset.UTC)), ctx -> JobResult.ok(""));
        assertThat(door.list()).extracting(v -> v.id()).containsExactly("banking/var-prewarm");
        assertThatThrownBy(() -> door.remove("host/purge")).hasMessageContaining("only its own jobs (banking/…)");
        assertThatThrownBy(() -> door.register(host("host/x", JobSchedule.none()), ctx -> JobResult.ok(""))).hasMessageContaining("only its own jobs");
        assertThatThrownBy(() -> door.show("market_data/feed-refresh")).hasMessageContaining("only its own jobs");
        assertThatThrownBy(() -> s.register(host("host/bad", JobSchedule.at("after-load", null)), ctx -> JobResult.ok("")))
                .hasMessageContaining("also-on");
        assertThat(door.next("banking/var-prewarm")).contains(Instant.parse("2027-02-02T07:30:00Z"));
    }

    @Test
    void healthAndDoctorSayWhatIsWrongInWords() throws Exception {
        JobService s = service(null).startWithoutThread();
        s.register(host("host/f", JobSchedule.at("daily 13:00", ZoneOffset.UTC)).health(new JobDefinition.Health(Duration.ofMinutes(30), 2)),
                ctx -> JobResult.failed("down"));
        s.register(host("host/feb30", JobSchedule.at("0 0 0 30 2 *", ZoneOffset.UTC)), ctx -> JobResult.ok(""));
        for (int d = 1; d <= 2; d++) {
            clock.set(Instant.parse("2027-02-0" + d + "T13:00:00Z"));
            s.tick();
            idle(s, "host/f");
        }
        assertThat(s.show("host/f").health()).isEqualTo("degraded: 2 failed runs in a row");
        assertThat(s.doctor()).contains("host/feb30: its schedule '0 0 0 30 2 *' never fires again");
        assertThat(s.health()).isEmpty();
        assertThat(s.list()).extracting(v -> v.schedule()).contains("daily 13:00 (Z)");
    }

    @Test
    void personStartedActionsAreUntouchedByTheScheduler() throws Exception {
        JobService s = service(null).startWithoutThread();
        AtomicInteger n = new AtomicInteger();
        s.register(host("host/x", JobSchedule.at("hourly", ZoneOffset.UTC)), ok(n));
        CountDownLatch ended = new CountDownLatch(1);
        executor.onEnd(r -> ended.countDown());
        String id = executor.submit(new RunExecutor.Start("loads.run", "ana", List.of(), Duration.ofMinutes(5), Map.of(), () -> null,
                run -> RunExecutor.Result.done("ok", Map.of())));
        await(ended);
        assertThat(executor.journal().get(id).orElseThrow().trigger()).isEqualTo("action");
        assertThat(s.list()).hasSize(1);
    }
}
