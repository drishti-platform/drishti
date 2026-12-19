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
package com.ash.drishtiplatform.framework.server.hot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import com.ash.drishtiplatform.api.hot.Tier;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The window roll and the resident modes (i12 H3): roll edges, pins, demotion by budget, the touch keeper, the lock refusal in words. */
@Tag("kernel")
class HotTiersTest {

    static final LocalDate D0 = LocalDate.of(2026, 12, 16);

    private static List<LocalDate> dates(int n) {
        return IntStream.range(0, n).mapToObj(D0::minusDays).collect(Collectors.toList());
    }

    private static Map<LocalDate, Tier> plan(int held, int k, int n, Map<LocalDate, Tier> pins) {
        return HotWindow.plan(dates(held), k, n, pins);
    }

    @Test
    void theNewestKAreResidentTheNextNMinusKMappedTheRestCold() {
        Map<LocalDate, Tier> p = plan(30, 5, 15, Map.of());
        assertThat(p).hasSize(15);
        assertThat(p.entrySet().stream().filter(e -> e.getValue() == Tier.RESIDENT).map(Map.Entry::getKey)).containsExactlyElementsOf(dates(5));
        assertThat(p.entrySet().stream().filter(e -> e.getValue() == Tier.MAPPED)).hasSize(10);
        assertThat(p).doesNotContainKey(D0.minusDays(15));
    }

    @Test
    void fewerThanNHeldDatesAreAllHotAndHeldDatesNotCalendarDaysCount() {
        assertThat(plan(3, 5, 15, Map.of()).values()).containsOnly(Tier.RESIDENT);
        assertThat(plan(0, 5, 15, Map.of())).isEmpty();
        // a weekend is not held: the three dates are Fri, Thu, Wed and take slots 1 to 3 whatever the calendar says
        List<LocalDate> held = List.of(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 14));
        assertThat(HotWindow.plan(held, 2, 3, Map.of())).containsEntry(LocalDate.of(2026, 12, 14), Tier.RESIDENT)
                .containsEntry(LocalDate.of(2026, 12, 11), Tier.RESIDENT).containsEntry(LocalDate.of(2026, 12, 10), Tier.MAPPED)
                .doesNotContainKey(LocalDate.of(2026, 12, 9));
    }

    @Test
    void kEqualsNAndKZero() {
        assertThat(plan(10, 4, 4, Map.of()).values()).containsOnly(Tier.RESIDENT).hasSize(4);
        assertThat(plan(10, 0, 4, Map.of()).values()).containsOnly(Tier.MAPPED).hasSize(4);
    }

    @Test
    void aPinIsOutsideTheRollAndNeverBelowTheRollsTier() {
        LocalDate old = D0.minusDays(100);
        Map<LocalDate, Tier> p = plan(30, 5, 15, Map.of(old, Tier.MAPPED, D0, Tier.MAPPED));
        assertThat(p).hasSize(16).containsEntry(old, Tier.MAPPED);
        assertThat(p.get(D0)).isEqualTo(Tier.RESIDENT);                 // pinned MAPPED but inside the resident slots: stays RESIDENT
    }

    // ---- the service

    @TempDir
    Path tmp;
    ExecutorService pool;
    HotMemoryServiceTest.TextBuilder builder;
    AtomicReference<List<LocalDate>> held = new AtomicReference<>(List.of());

    HotMemoryService service(String mode, long maxMb) throws IOException {
        pool = Executors.newFixedThreadPool(2);
        builder = new HotMemoryServiceTest.TextBuilder();
        Map<String, String> cfg = Map.of("drishti.hot.resident-dates", "2", "drishti.hot.window-dates", "4", "drishti.hot.resident.mode", mode,
                "drishti.hot.resident.max-mb", Long.toString(maxMb));
        HotMapper mapper = f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { });
        HotMemoryService s = new HotMemoryService(HotConfig.from(cfg::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()), mapper,
                (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of()), pool,
                Clock.fixed(Instant.parse("2026-12-17T10:00:00Z"), ZoneOffset.UTC), x -> { });
        s.register(new HotSpec("tvar", "sample", List.of("t"), builder, OptionalInt.empty(), OptionalInt.empty(), false));
        s.heldDates(spec -> held.get());
        return s;
    }

    @AfterEach
    void tearDown() {
        if (pool != null) {
            pool.shutdownNow();
        }
    }

    private static void settle(HotMemoryService s, int dates) throws Exception {
        long end = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < end && s.status(HotFilter.ALL).entries().size() < dates) {
            Thread.sleep(20);
        }
        Thread.sleep(100);
    }

    private static List<String> tiers(HotMemoryService s) {
        return s.status(HotFilter.ALL).entries().stream().map(e -> e.date().getDayOfMonth() + ":" + e.tier()).toList();
    }

    @Test
    void theRollMovesTierWithoutRebuildingAndLetsTheOldestDateLeave() throws Exception {
        HotMemoryService s = service("touch", 1024);
        held.set(dates(4));
        s.roll("tvar");
        settle(s, 4);
        assertThat(tiers(s)).containsExactly("16:RESIDENT", "15:RESIDENT", "14:MAPPED", "13:MAPPED");
        int built = builder.builds.get();
        held.set(IntStream.range(-1, 4).mapToObj(D0::minusDays).collect(Collectors.toList()));   // a new newest date arrives (the 17th)
        s.roll("tvar");
        settle(s, 5);
        s.roll("tvar");
        assertThat(builder.builds.get()).as("only the new date was built").isEqualTo(built + 1);
        assertThat(tiers(s)).contains("17:RESIDENT", "16:RESIDENT", "15:MAPPED", "14:MAPPED").contains("13:COLD");
        HotStatus.Entry gone = s.status(HotFilter.ALL).entries().stream().filter(e -> e.date().getDayOfMonth() == 13).findFirst().orElseThrow();
        assertThat(gone.state()).isEqualTo("ON_DISK");                  // outside the window: kept for the grace, cleaned by H4
    }

    @Test
    void aPinSurvivesTheRollAndIsNotDemoted() throws Exception {
        HotMemoryService s = service("touch", 1024);
        LocalDate old = D0.minusDays(50);
        held.set(dates(10));
        s.pin("tvar", old, Tier.MAPPED);
        s.warm("tvar", old).get();
        s.roll("tvar");
        settle(s, 5);
        s.roll("tvar");
        assertThat(tiers(s)).contains(old.getDayOfMonth() + ":MAPPED");
        assertThat(s.status(HotFilter.ALL).entries().stream().filter(e -> e.date().equals(old)).findFirst().orElseThrow().pinned()).isTrue();
    }

    @Test
    void budgetDemotesTheOldestUnpinnedResidentDate() throws Exception {
        HotMemoryService s = service("touch", 0);                       // no resident room at all
        held.set(dates(3));
        s.roll("tvar");
        settle(s, 3);
        s.roll("tvar");
        assertThat(tiers(s)).containsOnly("16:MAPPED", "15:MAPPED", "14:MAPPED");
        assertThat(s.health().reasons()).anyMatch(r -> r.contains("resident.max-mb"));
    }

    @Test
    void offModeKeepsEverythingMappedAndTouchKeeperRuns() throws Exception {
        HotMemoryService off = service("off", 1024);
        held.set(dates(2));
        off.roll("tvar");
        settle(off, 2);
        assertThat(tiers(off)).containsOnly("16:MAPPED", "15:MAPPED");
        assertThat(off.residentMode()).isEqualTo("off");
        pool.shutdownNow();
        HotMemoryService touch = service("touch", 1024);
        held.set(dates(2));
        touch.roll("tvar");
        settle(touch, 2);
        touch.retouch();                                                // no error, leases released
        try (HotLease l = touch.lease("tvar", D0)) {
            assertThat(l.tier()).isEqualTo(Tier.RESIDENT);
        }
    }

    @Test
    void lockIsUsedOrRefusedInWordsNeverSilentlyWeakened() throws Exception {
        PageResidency.Lock probe = PageResidency.Lock.probe();
        boolean here = probe.refusal == null && LockLimit.tooLow(LockLimit.ofThisProcess(), 1024).isEmpty();      // this machine's own answer, through the service
        if (!here) {
            assertThatThrownBy(() -> service("lock", 1024)).isInstanceOf(IllegalStateException.class).hasMessageContaining("cannot be used");
            assertThat(service("auto", 1024).residentMode()).isEqualTo("touch");
            assertThat(service("auto", 1024).health().reasons()).anyMatch(r -> r.contains("lock not used"));
        } else {
            assertThat(service("auto", 1024).residentMode()).isEqualTo("lock");
        }
        if (probe.refusal == null) {                                        // and the lock itself, whatever this machine's limit is
            assertThat(PageResidency.choose("auto", 1024, java.util.OptionalLong.of(LockLimit.NO_LIMIT)).mode()).isEqualTo("lock");
            assertThat(PageResidency.choose("lock", 1024, java.util.OptionalLong.of(LockLimit.NO_LIMIT)).mode()).isEqualTo("lock");
        }
    }

    /** A page lock that takes {@code room} mappings and refuses every further one, all refusals arriving together; it counts what it holds. */
    private static final class SmallLock implements PageResidency {
        final java.util.Set<HotMapping> held = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        final java.util.concurrent.CyclicBarrier together;
        final java.util.concurrent.atomic.AtomicInteger refusals = new java.util.concurrent.atomic.AtomicInteger();
        final int room;

        SmallLock(int room, int racers) {
            this.room = room;
            this.together = new java.util.concurrent.CyclicBarrier(racers);
        }

        @Override
        public String mode() {
            return "lock";
        }

        @Override
        public java.util.Optional<String> note() {
            return java.util.Optional.empty();
        }

        @Override
        public long promote(HotMapping m) {
            synchronized (held) {
                if (held.size() < room) {
                    held.add(m);
                    return m.buffer().limit();
                }
            }
            refusals.incrementAndGet();
            try {
                together.await(10, java.util.concurrent.TimeUnit.SECONDS);
            } catch (Exception e) {
                throw new AssertionError("the racing refusals did not meet", e);
            }
            throw new IllegalStateException("mlock refused by the OS (rc -1)");
        }

        @Override
        public void demote(HotMapping m) {
            synchronized (held) {
                held.remove(m);
            }
        }

        @Override
        public long retouch(HotMapping m) {
            return 0;
        }
    }

    private HotMemoryService fourDatesHeldBy(PageResidency lock, String mode) throws Exception {
        HotMemoryService s = service(mode, 1024);
        s.residency(lock);
        for (LocalDate d : dates(4)) {
            s.warm("tvar", d).get();
        }
        return s;
    }

    private static HotEntry entry(HotMemoryService s, LocalDate d) {
        return s.targets().get("tvar").get(d, "");
    }

    @Test
    void twoRefusedLocksAtOnceChangeAutoToTouchOnceReleaseEveryLockAndLeaveNoDateMapped() throws Exception {
        SmallLock lock = new SmallLock(2, 2);
        HotMemoryService s = fourDatesHeldBy(lock, "auto");
        HotMemoryService.Target t = s.targets().get("tvar");
        s.applyTier(t, entry(s, D0), Tier.RESIDENT);
        s.applyTier(t, entry(s, D0.minusDays(1)), Tier.RESIDENT);
        assertThat(lock.held).hasSize(2);
        assertThat(s.residentMode()).isEqualTo("lock");
        var a = java.util.concurrent.CompletableFuture.runAsync(() -> s.applyTier(t, entry(s, D0.minusDays(2)), Tier.RESIDENT), pool);
        var b = java.util.concurrent.CompletableFuture.runAsync(() -> s.applyTier(t, entry(s, D0.minusDays(3)), Tier.RESIDENT), pool);
        java.util.concurrent.CompletableFuture.allOf(a, b).get(20, java.util.concurrent.TimeUnit.SECONDS);
        assertThat(lock.refusals).as("both promotions were refused by the lock").hasValue(2);
        assertThat(s.residentMode()).isEqualTo("touch");
        assertThat(lock.held).as("every lock taken is released").isEmpty();
        assertThat(tiers(s)).containsExactly("16:RESIDENT", "15:RESIDENT", "14:RESIDENT", "13:RESIDENT");
        String note = "lock not used: mlock refused by the OS (rc -1)";
        assertThat(s.health().reasons().stream().filter(r -> r.startsWith("resident mode"))).containsExactly("resident mode touch (" + note + ")");
        assertThat(s.problems()).as("a note, not a problem: touch answers the same").noneMatch(r -> r.startsWith("resident mode"));
        assertThat(s.status(HotFilter.ALL).residentNote()).hasValue(note);
        assertThat(new HotCacheReports(s).reports()).allSatisfy(r -> assertThat(r.stats()).containsEntry("residentMode", "touch").containsEntry("residentNote", note));
        s.applyTier(t, entry(s, D0), Tier.MAPPED);
        s.applyTier(t, entry(s, D0), Tier.RESIDENT);
        assertThat(lock.refusals).as("the lock is never asked again").hasValue(2);
    }

    @Test
    void aPinnedDatePromotedBeforeItIsSwappedInIsReleasedByTheChangeToo() throws Exception {
        SmallLock lock = new SmallLock(1, 1);
        HotMemoryService s = service("auto", 1024);
        s.residency(lock);
        s.pin("tvar", D0, Tier.RESIDENT);
        s.warm("tvar", D0).get();
        assertThat(lock.held).hasSize(1);
        s.pin("tvar", D0.minusDays(1), Tier.RESIDENT);
        s.warm("tvar", D0.minusDays(1)).get();
        assertThat(lock.held).isEmpty();
        assertThat(s.residentMode()).isEqualTo("touch");
        assertThat(tiers(s)).containsExactly("16:RESIDENT", "15:RESIDENT");
    }

    @Test
    void anExplicitLockThatIsRefusedStaysLockAndTheDateStaysMappedWithTheReason() throws Exception {
        SmallLock lock = new SmallLock(0, 1);
        HotMemoryService s = fourDatesHeldBy(lock, "touch");               // any setting but auto: the refusing lock is put in place of the one it chose
        s.applyTier(s.targets().get("tvar"), entry(s, D0), Tier.RESIDENT);
        assertThat(s.residentMode()).as("only auto falls back").isEqualTo("lock");
        assertThat(entry(s, D0).tier()).isEqualTo(Tier.MAPPED);
        assertThat(lock.held).isEmpty();
        assertThat(s.health().level()).isEqualTo(com.ash.drishtiplatform.api.kernel.hot.HotHealth.Level.DEGRADED);
        assertThat(s.problems()).contains("resident mode lock (mlock refused by the OS (rc -1))");
    }

    @Test
    void windowDatesBelowResidentDatesIsRefused() {
        assertThatThrownBy(() -> HotConfig.from(Map.of("drishti.hot.resident-dates", "5", "drishti.hot.window-dates", "3")::get, Path.of("x")))
                .hasMessageContaining("window-dates");
        List<String> none = new ArrayList<>();
        assertThat(none).isEmpty();
    }
}
