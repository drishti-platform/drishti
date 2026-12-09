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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** MK-6: a module's executors are named, bounded, the same by name, shown on its card and ended when it stops. */
@Tag("kernel")
class ModuleExecutorsTest {

    @Test
    void threadsAreNamedAfterTheModuleAndTheExecutor() throws Exception {
        try (ModuleExecutorsImpl x = new ModuleExecutorsImpl("banking")) {
            assertThat(x.pool("var-load", 2).submit(() -> Thread.currentThread()).get(5, TimeUnit.SECONDS))
                    .satisfies(t -> {
                        assertThat(t.getName()).startsWith("drishti-m-banking-var-load-");
                        assertThat(t.isDaemon()).isTrue();
                        assertThat(t.isVirtual()).isFalse();
                    });
            assertThat(x.perTask("landing").submit(() -> Thread.currentThread()).get(5, TimeUnit.SECONDS))
                    .satisfies(t -> {
                        assertThat(t.getName()).startsWith("drishti-m-banking-landing-");
                        assertThat(t.isVirtual()).isTrue();
                    });
            assertThat(x.scheduler("tick").submit(() -> Thread.currentThread().getName()).get(5, TimeUnit.SECONDS)).isEqualTo("drishti-m-banking-tick-0");
            assertThat(x.forkJoin("shards", 2).submit(() -> Thread.currentThread().getName()).get(5, TimeUnit.SECONDS)).startsWith("drishti-m-banking-shards-");
        }
    }

    @Test
    void theSameNameIsTheSameExecutorAndAnotherKindIsRefused() {
        try (ModuleExecutorsImpl x = new ModuleExecutorsImpl("m")) {
            assertThat(x.pool("a", 2)).isSameAs(x.pool("a", 4));
            assertThat(x.perTask("b")).isSameAs(x.perTask("b"));
            assertThat(x.scheduler("c")).isSameAs(x.scheduler("c"));
            assertThat(x.forkJoin("d", 2)).isSameAs(x.forkJoin("d", 3));
            assertThat(x.pool("e", 1)).isNotSameAs(x.pool("f", 1));
            assertThatThrownBy(() -> x.perTask("a")).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("is a pool, not a per-task");
            assertThatThrownBy(() -> x.pool("g", 0)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void aPoolIsBoundedBySizeAndByItsQueue() throws Exception {
        try (ModuleExecutorsImpl x = new ModuleExecutorsImpl("m")) {
            ExecutorService p = x.pool("busy", 2);
            CountDownLatch hold = new CountDownLatch(1);
            CountDownLatch running = new CountDownLatch(2);
            for (int i = 0; i < 2; i++) {
                p.execute(() -> {
                    running.countDown();
                    await(hold);
                });
            }
            assertThat(running.await(5, TimeUnit.SECONDS)).isTrue();
            for (int i = 0; i < ModuleExecutorsImpl.QUEUE; i++) {
                p.execute(() -> { });
            }
            assertThatThrownBy(() -> p.execute(() -> { })).isInstanceOf(RejectedExecutionException.class);
            ModuleExecutorsImpl.Figures f = x.figures().get(0);
            assertThat(f.name()).isEqualTo("busy");
            assertThat(f.kind()).isEqualTo("pool");
            assertThat(f.threads()).isEqualTo(2);
            assertThat(f.active()).isEqualTo(2);
            assertThat(f.queued()).isEqualTo(ModuleExecutorsImpl.QUEUE);
            hold.countDown();
        }
    }

    @Test
    void everyExecutorEndsWhenTheModuleStopsAndATaskAfterwardsIsRefused() throws Exception {
        ModuleExecutorsImpl x = new ModuleExecutorsImpl("m");
        ExecutorService pool = x.pool("p", 1);
        ExecutorService each = x.perTask("t");
        var tick = x.scheduler("s");
        var fj = x.forkJoin("f", 2);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        pool.execute(() -> {
            started.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException e) {
                interrupted.countDown();
            }
        });
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        x.close();
        assertThat(interrupted.await(5, TimeUnit.SECONDS)).as("its running task is interrupted").isTrue();
        for (ExecutorService e : List.of(pool, each, tick, fj)) {
            assertThat(e.isShutdown()).isTrue();
            assertThat(e.isTerminated()).isTrue();
            assertThatThrownBy(() -> e.execute(() -> { })).isInstanceOf(RejectedExecutionException.class);
        }
        assertThat(x.closed()).isTrue();
        assertThatThrownBy(() -> x.pool("new", 1)).isInstanceOf(IllegalStateException.class).hasMessageContaining("has stopped");
    }

    @Test
    void theCardShowsNameKindThreadsActiveQueuedAndCompleted() throws Exception {
        try (ModuleExecutorsImpl x = new ModuleExecutorsImpl("m")) {
            Future<?> a = x.pool("b-pool", 1).submit(() -> { });
            Future<?> b = x.perTask("a-each").submit(() -> { });
            a.get(5, TimeUnit.SECONDS);
            b.get(5, TimeUnit.SECONDS);
            long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (x.figures().stream().anyMatch(f -> f.completed() < 1) && System.nanoTime() < end) {
                Thread.onSpinWait();
            }
            List<ModuleExecutorsImpl.Figures> f = x.figures();
            assertThat(f).extracting(ModuleExecutorsImpl.Figures::name).containsExactly("a-each", "b-pool");
            assertThat(f).extracting(ModuleExecutorsImpl.Figures::kind).containsExactly("per-task", "pool");
            assertThat(f).allSatisfy(g -> {
                assertThat(g.completed()).isEqualTo(1);
                assertThat(g.queued()).isZero();
                assertThat(g.active()).isZero();
            });
        }
    }

    @Test
    void theBridgeGivesOneInstanceAModuleAndStopsItAtDisconnect() {
        ModuleBridge bridge = new ModuleBridge(() -> null, () -> null);
        ModuleExecutorsImpl a = bridge.executors("a");
        assertThat(bridge.executors("a")).isSameAs(a);
        assertThat(bridge.executors("b")).isNotSameAs(a);
        a.pool("p", 1);
        assertThat(bridge.figures("a")).hasSize(1);
        assertThat(bridge.figures("none")).isEmpty();
        bridge.disconnect("a");
        assertThat(a.closed()).isTrue();
        assertThat(bridge.figures("a")).isEmpty();
        assertThat(bridge.executors("a")).isNotSameAs(a);
    }

    private static void await(CountDownLatch l) {
        try {
            l.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    /**
     * i9f MM06, spec R4: a module being removed has its jobs told to stop at once (interrupted) and bounded; a task that ends on its interrupt
     * is gone, one that ignores it is named after the bound; nothing new is taken.
     */
    @Test
    void aRemovedModulesJobsAreCancelledCooperativelyAndBounded() throws Exception {
        ModuleExecutorsImpl e = new ModuleExecutorsImpl("leaving");
        ExecutorService polite = e.pool("polite", 1);
        ExecutorService stubborn = e.pool("stubborn", 1);
        CountDownLatch started = new CountDownLatch(2);
        boolean[] interrupted = {false};
        polite.submit(() -> {
            started.countDown();
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException x) {
                interrupted[0] = true;
            }
        });
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(3);
        stubborn.submit(() -> {
            started.countDown();
            while (System.nanoTime() < until) {
                Thread.onSpinWait();                                        // ignores its interrupt for 3 s
            }
        });
        assertThat(started.await(10, TimeUnit.SECONDS)).isTrue();
        List<String> still = e.cancel(java.time.Duration.ofMillis(500));
        assertThat(interrupted[0]).as("the cooperative cancel reached the polite task").isTrue();
        assertThat(still).singleElement().asString().contains("stubborn");
        assertThatThrownBy(() -> polite.submit(() -> { })).isInstanceOf(RejectedExecutionException.class);
        e.close();
    }
}
