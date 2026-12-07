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
package com.ash.drishti.module.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishti.api.resolution.ModuleHomes;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The live module snapshot's holder and its one writer (i9f MM05b, KERNEL_AND_MODULES.md 4.2), without Spring: readers that loop while a
 * writer swaps see only whole snapshots and versions that never go back; a value captured for one request never changes; two writers at
 * once, one wins each version and the other is refused with the version it lost to; listeners hear every swap in order, after the lock,
 * on the one thread, and a throwing listener stops nobody; a swap from a listener is refused, not deadlocked.
 */
@Tag("kernel")
class ModuleSnapshotsTest {

    private static final int SWAPS = 10_000;
    private static final int READERS = 8;

    /** A snapshot's homes: {@code n} modules m0..m(n-1), each folder carrying the version it was made for. */
    private static ModuleHomes homes(long version, int n) {
        List<ModuleHomes.Home> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(new ModuleHomes.Home("m" + i, "1.0." + version, Path.of("/modules/v" + version + "/m" + i), null, ModuleHomes.Origin.DEVELOPMENT));
        }
        return ModuleHomes.of(out);
    }

    /** True when every part of a snapshot belongs to its version: the homes, their folders, the properties and the version agree. */
    private static boolean whole(ModuleHomes.Snapshot s) {
        int n = (int) (s.version() % 3) + 1;                     // the writer below gives version v exactly (v % 3) + 1 modules
        if (s.homes().homes().size() != n) {
            return false;
        }
        for (ModuleHomes.Home h : s.homes().homes().values()) {
            if (!h.version().equals("1.0." + s.version()) || !h.dir().toString().contains("/v" + s.version() + "/")) {
                return false;
            }
        }
        return s.properties().get(ModuleHomes.PROPERTY).equals(s.homes().toProperty()) && s.properties().size() == n + 1
                && s.part(String.class).orElse("").equals("v" + s.version());
    }

    @Test
    void readersSeeOnlyWholeSnapshotsAndVersionsNeverGoBack() throws Exception {
        ModuleHomes.Holder holder = new ModuleHomes.Holder();
        ModuleSnapshots writer = new ModuleSnapshots(holder);
        holder.publish(homes(1, 2), "v1");
        AtomicBoolean stop = new AtomicBoolean();
        List<String> faults = new CopyOnWriteArrayList<>();
        AtomicInteger reads = new AtomicInteger();
        List<Thread> readers = new ArrayList<>();
        for (int r = 0; r < READERS; r++) {
            Thread t = new Thread(() -> {
                long last = 0;
                while (!stop.get()) {
                    ModuleHomes.Snapshot request = holder.snapshot().orElseThrow();   // one "request": one captured value
                    if (request.version() < last) {
                        faults.add("version went back: " + last + " -> " + request.version());
                    }
                    last = request.version();
                    if (!whole(request)) {
                        faults.add("a torn snapshot: " + request);
                    }
                    String first = request.homes().toProperty();
                    Thread.onSpinWait();
                    if (!request.homes().toProperty().equals(first) || !whole(request)) {
                        faults.add("a value captured for one request changed: " + request);
                    }
                    reads.incrementAndGet();
                }
            }, "reader-" + r);
            readers.add(t);
            t.start();
        }
        for (long v = 1; v < SWAPS + 1; v++) {
            ModuleHomes.Swapped s = writer.holder().swap(v, homes(v + 1, (int) ((v + 1) % 3) + 1), "v" + (v + 1));
            assertThat(s.after().version()).isEqualTo(v + 1);
            assertThat(s.before().version()).isEqualTo(v);
        }
        stop.set(true);
        for (Thread t : readers) {
            t.join(TimeUnit.SECONDS.toMillis(30));
        }
        assertThat(faults).isEmpty();
        assertThat(reads.get()).isPositive();
        assertThat(holder.version()).isEqualTo(SWAPS + 1L);
    }

    @Test
    void twoWritersAtOnceOneWinsEachVersionTheOtherIsRefusedWithTheVersionItLostTo() throws Exception {
        ModuleHomes.Holder holder = new ModuleHomes.Holder();
        holder.publish(homes(1, 2), "v1");
        int rounds = 2_000;
        AtomicInteger wins = new AtomicInteger();
        List<Long> lostTo = Collections.synchronizedList(new ArrayList<>());
        List<String> faults = new CopyOnWriteArrayList<>();
        CyclicBarrier barrier = new CyclicBarrier(2);
        Runnable writer = () -> {
            try {
                for (int i = 0; i < rounds; i++) {
                    barrier.await(10, TimeUnit.SECONDS);
                    long expected = holder.version();
                    barrier.await(10, TimeUnit.SECONDS);            // both read the same version, then both try
                    try {
                        holder.swap(expected, homes(expected + 1, (int) ((expected + 1) % 3) + 1), "v" + (expected + 1));
                        wins.incrementAndGet();
                    } catch (ModuleHomes.SwapRefused e) {
                        lostTo.add(e.lostTo());
                        if (e.expected() != expected || e.lostTo() != expected + 1) {
                            faults.add("refused over " + e.expected() + " but lost to " + e.lostTo());
                        }
                    }
                }
            } catch (Exception e) {
                faults.add(e.toString());
            }
        };
        Thread a = new Thread(writer, "writer-a");
        Thread b = new Thread(writer, "writer-b");
        a.start();
        b.start();
        a.join(TimeUnit.SECONDS.toMillis(60));
        b.join(TimeUnit.SECONDS.toMillis(60));
        assertThat(faults).isEmpty();
        assertThat(wins.get()).as("exactly one writer wins each version").isEqualTo(rounds);
        assertThat(lostTo).hasSize(rounds);
        assertThat(holder.version()).isEqualTo(rounds + 1L);
    }

    @Test
    void listenersHearEverySwapInOrderAfterTheLockAndAThrowingOneStopsNobody() throws Exception {
        ModuleHomes.Holder holder = new ModuleHomes.Holder();
        holder.publish(homes(1, 1), "v1");
        List<Long> heard = new CopyOnWriteArrayList<>();
        List<String> order = new CopyOnWriteArrayList<>();
        List<String> faults = new CopyOnWriteArrayList<>();
        holder.listen("first", (before, after) -> {
            order.add("first " + after.version());
            if (holder.writing()) {
                faults.add("a listener ran under the writer's lock");
            }
            if (!Thread.currentThread().getName().equals(ModuleHomes.Holder.THREAD)) {
                faults.add("a listener ran on " + Thread.currentThread().getName());
            }
            if (before.version() + 1 != after.version()) {
                faults.add("heard " + before.version() + " -> " + after.version());
            }
        });
        holder.listen("thrower", (before, after) -> {
            order.add("thrower " + after.version());
            throw new IllegalStateException("a listener that fails");
        });
        holder.listen("last", (before, after) -> {
            order.add("last " + after.version());
            heard.add(after.version());
        });
        ModuleHomes.Swapped s = null;
        for (long v = 1; v <= 200; v++) {
            s = holder.swap(v, homes(v + 1, 1), "v" + (v + 1));
        }
        s.notified().get(30, TimeUnit.SECONDS);
        assertThat(faults).isEmpty();
        List<Long> expected = new ArrayList<>();
        for (long v = 2; v <= 201; v++) {
            expected.add(v);
        }
        assertThat(heard).as("the listener after a throwing one hears every swap, in order").isEqualTo(expected);
        assertThat(order.subList(0, 3)).containsExactly("first 2", "thrower 2", "last 2");
        assertThat(holder.listeners()).containsExactly("first", "thrower", "last");
    }

    @Test
    void aSwapFromAListenerIsRefusedNotDeadlockedAndTheStartTellsNobody() throws Exception {
        ModuleHomes.Holder holder = new ModuleHomes.Holder();
        AtomicReference<Throwable> fromListener = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        AutoCloseable l = holder.listen("swapper", (before, after) -> {
            calls.incrementAndGet();
            try {
                holder.swap(after.version(), homes(after.version() + 1, 1), "nested");
            } catch (RuntimeException e) {
                fromListener.set(e);
            } finally {
                done.countDown();
            }
        });
        holder.publish(homes(1, 1), "v1");
        holder.publish(homes(2, 1), "v2");
        assertThat(calls.get()).as("no listener runs during the start").isZero();
        holder.swap(2, homes(3, 1), "v3");
        assertThat(done.await(30, TimeUnit.SECONDS)).as("the nested swap returned: no deadlock").isTrue();
        assertThat(fromListener.get()).isInstanceOf(ModuleHomes.SwapRefused.class).hasMessageContaining("never publish or swap");
        assertThat(holder.version()).isEqualTo(3);
        l.close();
        holder.swap(3, homes(4, 1), "v4").notified().get(30, TimeUnit.SECONDS);
        assertThat(calls.get()).as("a closed listener hears nothing").isEqualTo(1);
    }

    @Test
    void aSwapOverAnOldVersionOrBeforeTheStartIsRefused() {
        ModuleHomes.Holder holder = new ModuleHomes.Holder();
        assertThatThrownBy(() -> holder.swap(0, homes(1, 1))).isInstanceOf(ModuleHomes.SwapRefused.class);
        holder.publish(homes(1, 1));
        holder.swap(1, homes(2, 1));
        assertThatThrownBy(() -> holder.swap(1, homes(3, 1))).isInstanceOf(ModuleHomes.SwapRefused.class)
                .satisfies(e -> assertThat(((ModuleHomes.SwapRefused) e).lostTo()).isEqualTo(2));
        assertThat(holder.snapshot().orElseThrow().version()).isEqualTo(2);
    }

    @Test
    void theWriterKeepsTheBootResultHomesAndSetAsOneValue() {
        ModuleHomes.Holder holder = new ModuleHomes.Holder();
        ModuleSnapshots writer = new ModuleSnapshots(holder);
        ModuleBoot.Result r = new ModuleBoot.Result(java.util.Map.of(), java.util.Map.of(), java.util.Map.of(), List.of(), FirstParty.none(),
                null);
        ModuleSet set = ModuleSnapshots.setOf(r, null, null, null);
        ModuleHomes.Snapshot s = writer.publishBoot(r, homes(1, 2), set);
        assertThat(ModuleSnapshots.boot(s)).containsSame(r);
        assertThat(ModuleSnapshots.set(s)).containsSame(set);
        ModuleHomes.Swapped w = writer.swap(s.version(), homes(2, 3), r, set);
        assertThat(w.after().homes().homes()).hasSize(3);
        assertThat(ModuleSnapshots.boot(w.after())).containsSame(r);
    }
}
