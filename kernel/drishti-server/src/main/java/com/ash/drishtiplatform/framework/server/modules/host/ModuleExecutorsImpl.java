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
package com.ash.drishtiplatform.framework.server.modules.host;

import com.ash.drishtiplatform.api.kernel.api.services.ModuleExecutors;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * One module's executors ({@link ModuleExecutors}), made when its context is, closed when it stops. Every thread is named
 * {@code drishti-m-<module>-<name>-N}; the figures of each (threads, active, queued, completed) are what the module's card shows.
 */
public final class ModuleExecutorsImpl implements ModuleExecutors, AutoCloseable {

    /** The queue of a pool: a full one refuses the task. */
    static final int QUEUE = 1024;

    /** How long a stopping module's tasks have to end after they are interrupted. */
    static final long STOP_MILLIS = 5_000;

    /** One executor's figures. */
    public record Figures(String name, String kind, int threads, int active, int queued, long completed) {
    }

    private record Entry(String kind, ExecutorService executor, java.util.function.Supplier<Figures> figures) {
    }

    private final String module;
    private final Map<String, Entry> executors = new ConcurrentHashMap<>();
    private volatile boolean closed;

    public ModuleExecutorsImpl(String module) {
        this.module = module;
    }

    @Override
    public ExecutorService pool(String name, int threads) {
        if (threads < 1) {
            throw new IllegalArgumentException("module " + module + ": executor " + name + " needs at least one thread");
        }
        return entry(name, "pool", () -> {
            ThreadPoolExecutor p = new ThreadPoolExecutor(threads, threads, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(QUEUE),
                    platform(name), new ThreadPoolExecutor.AbortPolicy());
            return new Entry("pool", p, () -> new Figures(name, "pool", p.getPoolSize(), p.getActiveCount(), p.getQueue().size(), p.getCompletedTaskCount()));
        });
    }

    @Override
    public ExecutorService perTask(String name) {
        return entry(name, "per-task", () -> {
            PerTask p = new PerTask(factory(name, true));
            return new Entry("per-task", p, () -> new Figures(name, "per-task", p.active.get(), p.active.get(), 0, p.completed.get()));
        });
    }

    @Override
    public ScheduledExecutorService scheduler(String name) {
        return (ScheduledExecutorService) entry(name, "scheduler", () -> {
            ScheduledThreadPoolExecutor s = new ScheduledThreadPoolExecutor(1, platform(name));
            s.setRemoveOnCancelPolicy(true);
            return new Entry("scheduler", s, () -> new Figures(name, "scheduler", s.getPoolSize(), s.getActiveCount(), s.getQueue().size(), s.getCompletedTaskCount()));
        });
    }

    @Override
    public ForkJoinPool forkJoin(String name, int parallelism) {
        if (parallelism < 1) {
            throw new IllegalArgumentException("module " + module + ": executor " + name + " needs a parallelism of at least one");
        }
        return (ForkJoinPool) entry(name, "fork-join", () -> {
            AtomicInteger n = new AtomicInteger();
            String prefix = prefix(name);
            ForkJoinPool f = new ForkJoinPool(parallelism, pool -> {
                ForkJoinWorkerThread t = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
                t.setName(prefix + n.getAndIncrement());
                t.setDaemon(true);
                return t;
            }, null, false);
            return new Entry("fork-join", f, () -> new Figures(name, "fork-join", f.getPoolSize(), f.getActiveThreadCount(),
                    f.getQueuedSubmissionCount() + (int) f.getQueuedTaskCount(), f.getStealCount()));
        });
    }

    /** The executor of the name (made once), whose kind is the one asked for. */
    private ExecutorService entry(String name, String kind, java.util.function.Supplier<Entry> make) {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("module " + module + ": an executor needs a name");
        }
        if (closed) {
            throw new IllegalStateException("module " + module + " has stopped: it takes no new executor (" + name + ")");
        }
        Entry e = executors.computeIfAbsent(name, k -> make.get());
        if (!e.kind().equals(kind)) {
            throw new IllegalArgumentException("module " + module + ": the executor " + name + " is a " + e.kind() + ", not a " + kind);
        }
        if (closed) {
            e.executor().shutdownNow();                       // closed while it was made: never left running
            throw new IllegalStateException("module " + module + " has stopped: it takes no new executor (" + name + ")");
        }
        return e.executor();
    }

    private String prefix(String name) {
        return "drishti-m-" + module + "-" + name + "-";
    }

    private ThreadFactory platform(String name) {
        return factory(name, false);
    }

    private ThreadFactory factory(String name, boolean virtual) {
        AtomicInteger n = new AtomicInteger();
        String prefix = prefix(name);
        return r -> {
            String thread = prefix + n.getAndIncrement();
            return virtual ? Thread.ofVirtual().name(thread).unstarted(r) : Thread.ofPlatform().name(thread).daemon(true).unstarted(r);
        };
    }

    /** The figures of every executor of the module, by name: what its card shows. */
    public List<Figures> figures() {
        List<Figures> out = new ArrayList<>();
        executors.values().forEach(e -> out.add(e.figures().get()));
        out.sort(java.util.Comparator.comparing(Figures::name));
        return out;
    }

    /** Whether the module has stopped: no executor is left. */
    public boolean closed() {
        return closed;
    }

    /**
     * The module is being removed (i9f MM06, spec R4): no executor takes a new task, every running one is told to stop at once (interrupted:
     * the cooperative cancel) and given {@code bound} in all to end. Answers the executors whose tasks still run at the bound (in words; the
     * unload then goes on: a thread that ignores its interrupt is named by the leak check).
     */
    public List<String> cancel(java.time.Duration bound) {
        closed = true;
        List<Map.Entry<String, Entry>> all = new ArrayList<>(executors.entrySet());
        all.forEach(e -> e.getValue().executor().shutdownNow());
        long end = System.nanoTime() + bound.toNanos();
        List<String> still = new ArrayList<>();
        for (Map.Entry<String, Entry> e : all) {
            try {
                if (!e.getValue().executor().awaitTermination(Math.max(0, end - System.nanoTime()), TimeUnit.NANOSECONDS)) {
                    still.add(module + "'s executor " + e.getKey() + " (" + e.getValue().figures().get().active() + " running)");
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                still.add(module + "'s executor " + e.getKey() + " (not waited for: interrupted)");
            }
        }
        return still;
    }

    /** The module stopped: every executor is shut down now, its running tasks interrupted; they have 5 s in all to end. */
    @Override
    public void close() {
        closed = true;
        List<Entry> all = new ArrayList<>(executors.values());
        all.forEach(e -> e.executor().shutdownNow());
        long end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(STOP_MILLIS);
        for (Entry e : all) {
            try {
                if (!e.executor().awaitTermination(Math.max(0, end - System.nanoTime()), TimeUnit.NANOSECONDS)) {
                    break;
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    /** One virtual thread a task, counted. */
    private static final class PerTask extends AbstractExecutorService {

        private final ExecutorService delegate;
        final AtomicInteger active = new AtomicInteger();
        final AtomicLong completed = new AtomicLong();

        PerTask(ThreadFactory factory) {
            this.delegate = Executors.newThreadPerTaskExecutor(factory);
        }

        @Override
        public void execute(Runnable task) {
            delegate.execute(() -> {
                active.incrementAndGet();
                try {
                    task.run();
                } finally {
                    active.decrementAndGet();
                    completed.incrementAndGet();
                }
            });
        }

        @Override
        public void shutdown() {
            delegate.shutdown();
        }

        @Override
        public List<Runnable> shutdownNow() {
            return delegate.shutdownNow();
        }

        @Override
        public boolean isShutdown() {
            return delegate.isShutdown();
        }

        @Override
        public boolean isTerminated() {
            return delegate.isTerminated();
        }

        @Override
        public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
            return delegate.awaitTermination(timeout, unit);
        }
    }
}
