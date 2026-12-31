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

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.api.kernel.preview.JobResult;
import com.ash.drishtiplatform.api.kernel.preview.JobSchedule;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Delayed;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.FutureTask;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import com.ash.drishtiplatform.framework.common.sources.DailyScheduler;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A {@link ScheduledExecutorService} whose clock is the node's scheduler (Drishti Jobs): what a connector schedules through its context
 * keeps the type it always had, and the scheduler times it. A periodic task of {@value #ROW_SECONDS} seconds or more is the job {@code
 * host/source-<owner>-<n>} (on each node, quiet in the journal under five minutes, the group {@value #GROUP} at most {@value #GROUP_MAX} at
 * once, never overlapping itself); a shorter one and a one-shot run on the scheduler's timer with no job row. The work itself runs on the
 * given pool (platform threads: a first run may load classes), as before. As with a scheduled executor, a periodic task that throws runs
 * no more (the run fails and the job goes, said in the log).
 */
public final class JobsScheduler extends AbstractExecutorService implements ScheduledExecutorService, DailyScheduler {

    private static final Logger LOG = LoggerFactory.getLogger(JobsScheduler.class);
    /** Periods from this long have a job row on the Jobs page. */
    public static final long ROW_SECONDS = 30;
    /** The concurrency group of the connectors' jobs. */
    public static final String GROUP = "sources";
    public static final int GROUP_MAX = 16;

    private final JobService jobs;
    private final String owner;
    private final ExecutorService work;
    private final AtomicInteger counter = new AtomicInteger();
    private final Set<Task<?>> live = ConcurrentHashMap.newKeySet();
    private volatile boolean shut;

    /**
     * @param owner whose tasks these are (a connector's name), in the job ids
     * @param work the pool the tasks run on; not shut down here
     */
    public JobsScheduler(JobService jobs, String owner, ExecutorService work) {
        this.jobs = jobs;
        this.owner = JobDefinition.idPart(owner);
        this.work = work;
    }

    /** A scheduled task: a job, a chain of timer waits, or one wait. */
    private final class Task<V> implements ScheduledFuture<V> {
        final Callable<V> body;
        final CompletableFuture<V> done = new CompletableFuture<>();
        final boolean periodic;
        volatile String job;
        volatile AutoCloseable wait;
        volatile Instant due;
        volatile boolean cancelled;

        Task(Callable<V> body, boolean periodic) {
            this.body = body;
            this.periodic = periodic;
        }

        /** Runs the body on the pool and waits for it; false when it threw (logged) or the task was cancelled. */
        boolean runOnce() {
            if (cancelled || shut) {
                return false;
            }
            FutureTask<V> f = new FutureTask<>(body);
            try {
                work.execute(f);
                V v = f.get();
                if (!periodic) {
                    done.complete(v);
                }
                return true;
            } catch (InterruptedException e) {
                f.cancel(true);
                Thread.currentThread().interrupt();
                return false;
            } catch (ExecutionException | RejectedExecutionException e) {
                Throwable cause = e instanceof ExecutionException ? e.getCause() : e;
                if (periodic) {
                    LOG.warn("{}: a scheduled task of {} failed and runs no more: {}", job == null ? "source" : job, owner, String.valueOf(cause));
                }
                done.completeExceptionally(cause);
                stop();
                return false;
            }
        }

        void stop() {
            live.remove(this);
            String j = job;
            if (j != null) {
                jobs.remove(j);
            }
            AutoCloseable w = wait;
            if (w != null) {
                try {
                    w.close();
                } catch (Exception e) {
                    LOG.debug("timer wait: {}", e.toString());
                }
            }
        }

        @Override
        public boolean cancel(boolean mayInterruptIfRunning) {
            if (done.isDone() && !periodic) {
                return false;
            }
            cancelled = true;
            stop();
            done.cancel(mayInterruptIfRunning);
            return true;
        }

        @Override
        public boolean isCancelled() {
            return cancelled;
        }

        @Override
        public boolean isDone() {
            return done.isDone();
        }

        @Override
        public V get() throws InterruptedException, ExecutionException {
            return done.get();
        }

        @Override
        public V get(long timeout, TimeUnit unit) throws InterruptedException, ExecutionException, TimeoutException {
            return done.get(timeout, unit);
        }

        @Override
        public long getDelay(TimeUnit unit) {
            Instant next = job != null ? jobs.next(job).orElse(null) : due;
            return next == null ? 0 : unit.convert(Duration.between(Instant.now(), next));
        }

        @Override
        public int compareTo(Delayed o) {
            return Long.compare(getDelay(TimeUnit.NANOSECONDS), o.getDelay(TimeUnit.NANOSECONDS));
        }
    }

    private void open() {
        if (shut) {
            throw new RejectedExecutionException("the connector's scheduler is shut down");
        }
    }

    @Override
    public ScheduledFuture<?> schedule(Runnable command, long delay, TimeUnit unit) {
        return schedule(() -> {
            command.run();
            return null;
        }, delay, unit);
    }

    @Override
    public <V> ScheduledFuture<V> schedule(Callable<V> callable, long delay, TimeUnit unit) {
        open();
        Task<V> t = new Task<>(callable, false);
        live.add(t);
        Duration d = Duration.ofNanos(Math.max(0, unit.toNanos(delay)));
        t.due = Instant.now().plus(d);
        try {
            t.wait = jobs.later(d, "source-" + owner, () -> {
                t.runOnce();
                live.remove(t);
            });
        } catch (RejectedExecutionException stopping) {
            live.remove(t);
            throw stopping;                                   // as a shut-down executor answers: the caller handles it inline
        }
        return t;
    }

    @Override
    public ScheduledFuture<?> scheduleAtFixedRate(Runnable command, long initialDelay, long period, TimeUnit unit) {
        return periodic(command, initialDelay, period, unit, true);
    }

    @Override
    public ScheduledFuture<?> scheduleWithFixedDelay(Runnable command, long initialDelay, long delay, TimeUnit unit) {
        return periodic(command, initialDelay, delay, unit, false);
    }

    private ScheduledFuture<?> periodic(Runnable command, long initialDelay, long period, TimeUnit unit, boolean fixedRate) {
        open();
        if (period <= 0) {
            throw new IllegalArgumentException("period " + period + " is not more than zero");
        }
        Duration every = Duration.ofNanos(unit.toNanos(period));
        Duration first = Duration.ofNanos(Math.max(0, unit.toNanos(initialDelay)));
        Task<Object> t = new Task<>(() -> {
            command.run();
            return null;
        }, true);
        live.add(t);
        if (every.compareTo(Duration.ofSeconds(ROW_SECONDS)) >= 0) {
            String id = "host/source-" + owner + "-" + counter.incrementAndGet();
            t.job = id;
            jobs.register(JobDefinition.hostChore(id, "Connector " + owner + ": a scheduled task", JobSchedule.every(every, first, fixedRate),
                    JobDefinition.Target.host("source-" + owner), JobDefinition.Where.EVERY_NODE)
                    .concurrency(new JobDefinition.Concurrency(JobDefinition.Overlap.SKIP, GROUP, GROUP_MAX)),
                    ctx -> t.runOnce() ? JobResult.ok("") : JobResult.failed("the task failed or was cancelled: it runs no more"));
            stopIfShut(t);
        } else {
            arm(t, Instant.now().plus(first), every, fixedRate, false);
        }
        return t;
    }

    /** A daily task: the job {@code host/source-<owner>-<n>} at {@code at} in {@code zone} (seconds kept), its work on the pool. */
    @Override
    public AutoCloseable daily(String what, java.time.LocalTime at, java.time.ZoneId zone, Runnable work) {
        open();
        Task<Object> t = new Task<>(() -> {
            work.run();
            return null;
        }, true);
        live.add(t);
        String id = "host/source-" + owner + "-" + counter.incrementAndGet();
        t.job = id;
        jobs.register(JobDefinition.hostChore(id, "Connector " + owner + ": " + what,
                JobSchedule.at(at.getSecond() + " " + at.getMinute() + " " + at.getHour() + " * * *", zone),
                JobDefinition.Target.host("source-" + owner), JobDefinition.Where.EVERY_NODE)
                .concurrency(new JobDefinition.Concurrency(JobDefinition.Overlap.SKIP, GROUP, GROUP_MAX)),
                ctx -> t.runOnce() ? JobResult.ok("") : JobResult.failed("the task failed or was cancelled: it runs no more"));
        stopIfShut(t);
        return () -> t.cancel(false);
    }

    /** A shut-down that came between the task's start and its job's register found no job yet: the job goes now. */
    private void stopIfShut(Task<?> t) {
        if (shut) {
            t.stop();
        }
    }

    /** A short period: one timer wait after another (from the start of the last run at a fixed rate, from its end at a fixed delay). */
    private void arm(Task<Object> t, Instant at, Duration every, boolean fixedRate, boolean again) {
        if (t.cancelled || shut) {
            return;
        }
        t.due = at;
        try {
            t.wait = jobs.later(Duration.between(Instant.now(), at), "source-" + owner, () -> {
                Instant started = Instant.now();
                if (t.runOnce()) {
                    Instant next = fixedRate ? at.plus(every) : Instant.now().plus(every);
                    arm(t, fixedRate && next.isBefore(started) ? Instant.now() : next, every, fixedRate, true);
                }
            });
        } catch (RejectedExecutionException stopping) {
            live.remove(t);
            if (!again) {
                throw stopping;                                       // the first arm answers as a shut-down executor does
            }                                                         // a later one: the node's scheduler is closing, the series ends quietly
        }
    }

    @Override
    public void execute(Runnable command) {
        schedule(command, 0, TimeUnit.NANOSECONDS);
    }

    /** Stops every task of this scheduler (its jobs go); a run in flight finishes. */
    @Override
    public void shutdown() {
        shut = true;
        for (Task<?> t : List.copyOf(live)) {
            t.cancelled = true;
            t.stop();
        }
    }

    @Override
    public List<Runnable> shutdownNow() {
        shutdown();
        return new ArrayList<>();
    }

    @Override
    public boolean isShutdown() {
        return shut;
    }

    @Override
    public boolean isTerminated() {
        return shut;
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) {
        return true;
    }

    /** The ids of this scheduler's jobs (tasks of {@value #ROW_SECONDS} s or more). */
    public List<String> jobIds() {
        return live.stream().map(t -> t.job).filter(java.util.Objects::nonNull).sorted().toList();
    }
}
