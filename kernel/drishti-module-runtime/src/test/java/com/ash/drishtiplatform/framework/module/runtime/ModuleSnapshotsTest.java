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
package com.ash.drishtiplatform.framework.module.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes;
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
import java.util.concurrent.atomic.AtomicLong;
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
        ModuleHomes.Holder.Writer writer = holder.writer();
        writer.publish(homes(1, 2), "v1");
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
            ModuleHomes.Swapped s = writer.swap(v, homes(v + 1, (int) ((v + 1) % 3) + 1), "v" + (v + 1));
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
        ModuleHomes.Holder.Writer w = holder.writer();
        w.publish(homes(1, 2), "v1");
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
                        w.swap(expected, homes(expected + 1, (int) ((expected + 1) % 3) + 1), "v" + (expected + 1));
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
        ModuleHomes.Holder.Writer w = holder.writer();
        w.publish(homes(1, 1), "v1");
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
            s = w.swap(v, homes(v + 1, 1), "v" + (v + 1));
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
    void manyWritersAtOnceListenersHearTheSwapsInVersionOrder() throws Exception {
        ModuleHomes.Holder holder = new ModuleHomes.Holder();
        ModuleHomes.Holder.Writer w = holder.writer();
        w.publish(homes(1, 1), "v1");
        List<String> faults = new CopyOnWriteArrayList<>();
        AtomicLong last = new AtomicLong(1);
        holder.listen("order", (before, after) -> {
            long was = last.getAndSet(after.version());
            if (before.version() != was || after.version() != was + 1) {
                faults.add("heard " + before.version() + " -> " + after.version() + " after " + was);
            }
        });
        int writers = 4;
        int each = 5_000;
        List<ModuleHomes.Swapped> made = Collections.synchronizedList(new ArrayList<>());
        List<Thread> threads = new ArrayList<>();
        for (int n = 0; n < writers; n++) {
            Thread t = new Thread(() -> {
                int won = 0;
                while (won < each) {
                    long v = holder.version();
                    try {
                        made.add(w.swap(v, homes(v + 1, 1), "v" + (v + 1)));
                        won++;
                    } catch (ModuleHomes.SwapRefused e) {
                        Thread.onSpinWait();                          // lost the race: read again and retry
                    }
                }
            }, "writer-" + n);
            threads.add(t);
            t.start();
        }
        for (Thread t : threads) {
            t.join(TimeUnit.SECONDS.toMillis(120));
        }
        long top = writers * (long) each + 1;
        made.stream().filter(s -> s.after().version() == top).findFirst().orElseThrow().notified().get(60, TimeUnit.SECONDS);
        for (ModuleHomes.Swapped s : made) {
            s.notified().get(60, TimeUnit.SECONDS);
        }
        assertThat(faults).as("listeners hear the swaps in version order, whatever the writers' threads do").isEmpty();
        assertThat(last.get()).isEqualTo(top);
    }

    @Test
    void aListenerThatThrowsAnErrorStopsNobodyAndTheSwapSaysWhichFailed() throws Exception {
        ModuleHomes.Holder holder = new ModuleHomes.Holder();
        ModuleHomes.Holder.Writer w = holder.writer();
        w.publish(homes(1, 1), "v1");
        List<Long> heard = new CopyOnWriteArrayList<>();
        holder.listen("linkage", (before, after) -> {
            throw new NoClassDefFoundError("a class of an unloaded module");
        });
        holder.listen("last", (before, after) -> heard.add(after.version()));
        ModuleHomes.Swapped first = w.swap(1, homes(2, 1), "v2");
        ModuleHomes.Swapped second = w.swap(2, homes(3, 1), "v3");
        assertThat((Object) first.notified().get(30, TimeUnit.SECONDS)).as("the swap names the listener that failed").isEqualTo(List.of("linkage"));
        assertThat((Object) second.notified().get(30, TimeUnit.SECONDS)).isEqualTo(List.of("linkage"));
        assertThat(heard).as("the listener after the failing one heard both swaps").containsExactly(2L, 3L);

        AutoCloseable vm = holder.listen("jvm", (before, after) -> {
            throw new StackOverflowError("an error of the JVM");
        });
        ModuleHomes.Swapped third = w.swap(3, homes(4, 1), "v4");
        assertThatThrownBy(() -> third.notified().get(30, TimeUnit.SECONDS)).as("never reported as a success")
                .hasRootCauseInstanceOf(IllegalStateException.class).hasMessageContaining("an error of the JVM");
        vm.close();
        assertThat(w.swap(4, homes(5, 1), "v5").notified().get(30, TimeUnit.SECONDS)).as("the next change is told again").containsExactly("linkage");
        assertThat(heard).containsExactly(2L, 3L, 4L, 5L);
    }

    @Test
    void aSwapFromAListenerIsRefusedNotDeadlockedTheStartTellsNobodyALaterPublishTellsAll() throws Exception {
        ModuleHomes.Holder holder = new ModuleHomes.Holder();
        ModuleHomes.Holder.Writer w = holder.writer();
        AtomicReference<Throwable> fromListener = new AtomicReference<>();
        CountDownLatch done = new CountDownLatch(1);
        List<String> heard = new CopyOnWriteArrayList<>();
        AutoCloseable l = holder.listen("swapper", (before, after) -> {
            heard.add(before.version() + "->" + after.version());
            try {
                w.swap(after.version(), homes(after.version() + 1, 1), "nested");
            } catch (RuntimeException e) {
                fromListener.set(e);
            } finally {
                done.countDown();
            }
        });
        ModuleHomes.Swapped start = w.publish(homes(1, 1), "v1");
        assertThat(start.before()).isNull();
        assertThat(start.notified()).as("the start tells nobody").isCompletedWithValue(List.of());
        ModuleHomes.Swapped again = w.publish(homes(2, 1), "v2");        // a second start in one JVM: told like a swap
        assertThat(again.notified().get(30, TimeUnit.SECONDS)).isEmpty();
        assertThat(done.await(30, TimeUnit.SECONDS)).as("the nested swap returned: no deadlock").isTrue();
        assertThat(fromListener.get()).isInstanceOf(ModuleHomes.SwapRefused.class).hasMessageContaining("never publish or swap");
        assertThat(heard).containsExactly("1->2");
        assertThat(holder.version()).isEqualTo(2);
        l.close();
        w.swap(2, homes(3, 1), "v3").notified().get(30, TimeUnit.SECONDS);
        assertThat(heard).as("a closed listener hears nothing").hasSize(1);
    }

    @Test
    void aRestoreBringsTheValueBackAtANewVersionOrEmptiesTheHolderAndTellsTheListeners() throws Exception {
        ModuleHomes.Holder holder = new ModuleHomes.Holder();
        ModuleHomes.Holder.Writer w = holder.writer();
        List<String> heard = new CopyOnWriteArrayList<>();
        holder.listen("l", (before, after) -> heard.add(before.version() + "->" + (after == null ? "empty" : after.version())));
        ModuleHomes.Snapshot saved = w.publish(homes(1, 2), "v1").after();
        w.swap(1, homes(2, 1), "v2");
        ModuleHomes.Snapshot back = w.restore(saved).after();
        assertThat(back.version()).as("versions never go back").isEqualTo(3);
        assertThat(back.homes().toProperty()).isEqualTo(saved.homes().toProperty());
        assertThat(back.part(String.class)).contains("v1");
        assertThat(w.restore(null).notified().get(30, TimeUnit.SECONDS)).isEmpty();
        assertThat(holder.snapshot()).isEmpty();
        assertThat(w.publish(homes(1, 1), "again").after().version()).as("after an emptying restore the version still grows").isEqualTo(4);
        assertThat(heard).containsExactly("1->2", "2->3", "3->empty");
        assertThatThrownBy(holder::writer).as("one writer per holder").hasMessageContaining("handed out already");
    }

    @Test
    void aSwapOverAnOldVersionOrBeforeTheStartIsRefused() {
        ModuleHomes.Holder holder = new ModuleHomes.Holder();
        ModuleHomes.Holder.Writer w = holder.writer();
        assertThatThrownBy(() -> w.swap(0, homes(1, 1))).isInstanceOf(ModuleHomes.SwapRefused.class);
        w.publish(homes(1, 1));
        w.swap(1, homes(2, 1));
        assertThatThrownBy(() -> w.swap(1, homes(3, 1))).isInstanceOf(ModuleHomes.SwapRefused.class)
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
        ModuleHomes.Snapshot s = writer.publishBoot(r, homes(1, 2), set).after();
        assertThat(ModuleSnapshots.boot(s)).containsSame(r);
        assertThat(ModuleSnapshots.set(s)).containsSame(set);
        ModuleHomes.Swapped w = writer.swap(s.version(), homes(2, 3), r, set);
        assertThat(w.after().homes().homes()).hasSize(3);
        assertThat(ModuleSnapshots.boot(w.after())).containsSame(r);
    }
}
