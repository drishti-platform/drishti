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
package com.ash.drishti.server.modules;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.mock.env.MockEnvironment;

/**
 * L2 of i9f MM07: the follower's loop over a fake pass (no server): a change during a pass gives exactly one more pass, a burst at most two,
 * a refused pass is run again with growing waits until it succeeds, the telling thread never waits on a pass, and no thread lives once the
 * node is level.
 */
@Tag("kernel")
@Timeout(value = 2, unit = TimeUnit.MINUTES)
class ModuleRolloutFollowTest {

    private ModuleRollout rollout;

    /** A fake pass: counts, may block on a latch, may fail the first {@code failures} times. */
    private static final class FakePass implements ModuleRollout.Pass {
        final AtomicInteger calls = new AtomicInteger();
        volatile CountDownLatch hold;
        volatile CountDownLatch entered = new CountDownLatch(1);
        final AtomicInteger failures = new AtomicInteger();

        @Override
        public void pass(String why) {
            calls.incrementAndGet();
            entered.countDown();
            CountDownLatch h = hold;
            if (h != null) {
                try {
                    h.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            if (failures.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
                throw new IllegalStateException("another change of the module set is running on this node");
            }
        }
    }

    private ModuleRollout rollout(FakePass pass) {
        rollout = new ModuleRollout(new MockEnvironment(), new ModuleRollout.Wiring(() -> pass, () -> null, () -> null, () -> null, () -> null,
                () -> null, List::of), Duration.ofMillis(300));
        rollout.started("", true);
        return rollout;
    }

    @AfterEach
    void close() {
        if (rollout != null) {
            rollout.close();
        }
    }

    @Test
    void aChangeDuringAPassGivesExactlyOneMorePass() throws Exception {
        FakePass pass = new FakePass();
        pass.hold = new CountDownLatch(1);
        ModuleRollout r = rollout(pass);
        r.changed();
        assertThat(pass.entered.await(10, TimeUnit.SECONDS)).isTrue();
        long t0 = System.nanoTime();
        r.changed();                                                     // the gossip thread: returns at once while the pass is blocked
        assertThat(Duration.ofNanos(System.nanoTime() - t0)).as("changed() never waits on a pass").isLessThan(Duration.ofMillis(200));
        pass.hold.countDown();
        pass.hold = null;
        await(() -> r.passes() == 2 && !r.busy());
        Thread.sleep(300);
        assertThat(pass.calls.get()).isEqualTo(2);
    }

    @Test
    void aBurstOfTenChangesGivesAtMostTwoPasses() throws Exception {
        FakePass pass = new FakePass();
        pass.hold = new CountDownLatch(1);
        ModuleRollout r = rollout(pass);
        for (int i = 0; i < 10; i++) {
            r.changed();
        }
        assertThat(pass.entered.await(10, TimeUnit.SECONDS)).isTrue();
        for (int i = 0; i < 10; i++) {
            r.changed();
        }
        pass.hold.countDown();
        pass.hold = null;
        await(() -> !r.busy());
        Thread.sleep(300);
        assertThat(pass.calls.get()).isBetween(1, 2);
    }

    @Test
    void aRefusedPassIsRunAgainWithGrowingWaitsUntilItIsDone() throws Exception {
        FakePass pass = new FakePass();
        pass.failures.set(2);
        ModuleRollout r = rollout(pass);
        long t0 = System.nanoTime();
        r.changed();
        await(() -> pass.calls.get() == 3 && !r.busy());
        long took = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
        assertThat(took).as("after 1 s, then 2 s").isGreaterThanOrEqualTo(2_900);
        assertThat(r.state().behind()).as("done: nothing behind").isEmpty();
        assertThat(r.retrying()).as("no timer when level").isFalse();
        Thread.sleep(1_500);
        assertThat(pass.calls.get()).as("never spins").isEqualTo(3);
    }

    @Test
    void noThreadLivesOnceTheNodeIsLevelAndNoLookWithoutAFileToWaitFor() throws Exception {
        FakePass pass = new FakePass();
        ModuleRollout r = rollout(pass);
        r.changed();
        await(() -> pass.calls.get() == 1 && !r.busy());
        assertThat(r.looking()).as("nothing waits for a file: the folders are not looked at").isFalse();
        await(() -> !r.threadAlive());                                   // the executor's thread is gone when idle
    }

    private static void await(BooleanSupplier until) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (!until.getAsBoolean()) {
            if (System.nanoTime() > end) {
                throw new AssertionError("the condition did not hold within 30 s");
            }
            Thread.sleep(20);
        }
    }
}
