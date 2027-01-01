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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.common.support.FileMaps;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.Status;
import com.ash.drishtiplatform.api.engine.host.HostControl;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/**
 * Review D1 (owner Q1) on the Drishti host: a switch-off stops new asks, waits a bounded time for the calls in flight, cancels them, waits
 * again, and never unmaps what a live call holds: the mapping is pinned and released when the last holder ends. The mapping here is the
 * kernel's own ({@link FileMaps}: an unmap at once), read by a "call" on another thread throughout, so a premature unmap is a
 * fault of the process (the JVM would not survive the test).
 */
@Tag("kernel")
class CallsInFlightTest {

    private static final HostedEngine.Ask TOTALS = new HostedEngine.Ask(List.of("totals"), Map.of(), Map.of(), null, false);
    private static final ViewerAccess ANN = Fixtures.viewer("ann", Map.of(), Set.of());
    private static final BooleanSupplier NONE_OPENING = () -> false;

    /** A call reading a mapped region in a loop until told to stop; any error is kept. */
    static final class Reader implements Runnable {
        final ByteBuffer view;
        final AtomicBoolean stop = new AtomicBoolean();
        final AtomicLong reads = new AtomicLong();
        volatile Throwable failed;
        final Thread thread;

        Reader(ByteBuffer view) {
            this.view = view;
            this.thread = Thread.ofPlatform().name("calls-in-flight-reader").start(this);
        }

        @Override
        public void run() {
            try {
                while (!stop.get()) {
                    for (int i = 0; i < view.limit(); i += 4096) {
                        if (view.get(i) != (byte) 7) {
                            throw new AssertionError("read a wrong byte at " + i);
                        }
                    }
                    reads.incrementAndGet();
                }
            } catch (Throwable t) {
                failed = t;
            }
        }

        void end() throws InterruptedException {
            stop.set(true);
            thread.join(5_000);
            assertThat(failed).as("the call read its mapping throughout").isNull();
            assertThat(reads.get()).isPositive();
        }
    }

    private static FileMaps.Mapping mapped(Path root, int bytes) throws Exception {
        Path f = root.resolve("image.kept");
        byte[] b = new byte[bytes];
        java.util.Arrays.fill(b, (byte) 7);
        Files.write(f, b);
        try (FileChannel ch = FileChannel.open(f, StandardOpenOption.READ)) {
            FileMaps.Mapping m = FileMaps.map(ch, 0, bytes);
            m.buffer().order(ByteOrder.LITTLE_ENDIAN);
            return m;
        }
    }

    private static void await(BooleanSupplier done) throws InterruptedException {
        long until = System.nanoTime() + 5_000_000_000L;
        while (!done.getAsBoolean() && System.nanoTime() < until) {
            Thread.sleep(10);
        }
        assertThat(done.getAsBoolean()).isTrue();
    }

    /** The hold-and-switch-off case: a call holds a mapped view while the engine is switched off; bounded wait, then pinned; no unmap until release. */
    @Test
    @Timeout(60)
    void aSwitchOffDuringACallWaitsBoundedThenPinsTheMappingUntilTheCallEnds(@TempDir Path root) throws Exception {
        int bytes = 1 << 20;
        FileMaps.Mapping m = mapped(root, bytes);
        AtomicInteger unmapped = new AtomicInteger();
        AtomicBoolean callLive = new AtomicBoolean(true);
        AtomicBoolean unmappedUnderACall = new AtomicBoolean();
        Runnable release = () -> {
            if (callLive.get()) {
                unmappedUnderACall.set(true);                          // the defect D1 names; the release is refused so the JVM survives to say so
                return;
            }
            unmapped.incrementAndGet();
            m.release();
        };

        CallsInFlight calls = new CallsInFlight();
        HostControl call = HostControl.open();
        assertThat(calls.enter(call)).isTrue();
        Reader reader = new Reader(m.buffer());

        long t0 = System.nanoTime();
        boolean idle = calls.stop(Duration.ofMillis(100), NONE_OPENING);   // bounded: the call ends only below, so a wait for it would never return
        long tookMs = (System.nanoTime() - t0) / 1_000_000;
        assertThat(tookMs).as("bounded: ten times the 2 s it should take at most").isLessThan(20_000);
        assertThat(idle).as("the call ignores its cancel: the bounded wait ends with it in flight").isFalse();
        assertThat(call.cancelled()).as("cancelled between the two waits").isTrue();
        assertThat(calls.enter(HostControl.open())).as("no new ask once switching off").isFalse();

        assertThat(calls.releaseWhenIdle(release, () -> bytes, NONE_OPENING)).as("a call holds it: pinned, not released").isFalse();
        assertThat(calls.pinnedBytes()).isEqualTo(bytes);
        assertThat(calls.held()).isEqualTo(1);
        assertThat(calls.notes()).anySatisfy(n -> assertThat(n).contains("pinned").contains("1 call"));
        Thread.sleep(200);                                             // the call goes on reading after the switch-off
        assertThat(unmapped.get()).isZero();

        reader.end();
        callLive.set(false);
        calls.exit(call);                                              // the last holder ends: released
        await(() -> unmapped.get() == 1);
        assertThat(unmappedUnderACall.get()).as("never unmapped while a call held it").isFalse();
        assertThat(calls.pinnedBytes()).isZero();
        assertThat(calls.notes()).isEmpty();
    }

    /** No call in flight: the switch-off releases at once, with no wait. */
    @Test
    @Timeout(60)
    void aSwitchOffWithNoCallReleasesAtOnce() {
        CallsInFlight calls = new CallsInFlight();
        HostControl call = HostControl.open();
        assertThat(calls.enter(call)).isTrue();
        calls.exit(call);
        long t0 = System.nanoTime();
        assertThat(calls.stop(Duration.ofHours(1), NONE_OPENING)).isTrue();   // no wait: one would outlast the test's time limit
        assertThat((System.nanoTime() - t0) / 1_000_000).as("at once: ten times the second it should take at most").isLessThan(10_000);
        AtomicInteger released = new AtomicInteger();
        assertThat(calls.releaseWhenIdle(released::incrementAndGet, () -> 10, NONE_OPENING)).isTrue();
        assertThat(released.get()).isEqualTo(1);
        assertThat(calls.pinnedBytes()).isZero();
    }

    /** A session still opening at the switch-off (engine code that may map) holds the release like a call until its open ends. */
    @Test
    void aSessionStillOpeningHoldsTheReleaseUntilItsOpenEnds() throws Exception {
        CallsInFlight calls = new CallsInFlight();
        AtomicBoolean opening = new AtomicBoolean(true);
        assertThat(calls.stop(Duration.ofMillis(50), opening::get)).isFalse();
        AtomicInteger released = new AtomicInteger();
        assertThat(calls.releaseWhenIdle(released::incrementAndGet, () -> 5, opening::get)).isFalse();
        Thread.sleep(150);
        assertThat(released.get()).isZero();
        assertThat(calls.notes()).anySatisfy(n -> assertThat(n).contains("opening"));
        opening.set(false);
        await(() -> released.get() == 1);
    }

    /**
     * The engine host: switched off while a call holds its sessions, the engine is off at once (asks refused in words, health says the
     * pinned memory), started again beside the pinned generation, and the old generation is released when the call ends.
     */
    @Test
    void anEngineSwitchedOffMidCallIsOffAtOnceAndReleasesItsSessionsWhenTheCallEnds(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThat(gt.ask(TOTALS, ANN).status()).isEqualTo(Status.COMPLETE);
            HostControl call = HostControl.open();
            CallsInFlight generation = gt.calls();
            assertThat(generation.enter(call)).isTrue();                // a call in flight that holds the session (and what it maps)

            host.transition("group-totals", "shutdown", "ops", null);  // bounded: 2 x the sample's cancel latency (200 ms)
            assertThat(call.cancelled()).isTrue();
            assertThat(gt.state()).isEqualTo("off");
            assertThat(gt.pinnedCalls()).isEqualTo(1);
            assertThat(gt.health().reasons()).anySatisfy(r -> assertThat(r).contains("pinned"));
            assertThatThrownBy(() -> gt.ask(TOTALS, ANN)).isInstanceOf(EngineException.class);

            host.transition("group-totals", "start", "ops", null);     // a new generation serves beside the pinned one
            assertThat(gt.state()).isEqualTo("running");
            assertThat(gt.ask(TOTALS, ANN).status()).isEqualTo(Status.COMPLETE);
            assertThat(gt.pinnedCalls()).isEqualTo(1);

            generation.exit(call);
            // the last call ending is seen at once; the pinned generation's own thread lets go a moment after: wait for the release itself
            await(() -> gt.pinnedCalls() == 0 && gt.pinnedBytes() == 0 && gt.health().reasons().stream().noneMatch(r -> r.contains("pinned")));
            assertThat(gt.pinnedBytes()).isZero();
            assertThat(gt.health().reasons()).noneSatisfy(r -> assertThat(r).contains("pinned"));
        }
    }
}
