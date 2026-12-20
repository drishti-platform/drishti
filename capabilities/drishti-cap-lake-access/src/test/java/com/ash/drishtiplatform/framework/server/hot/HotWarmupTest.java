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

import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The warm-up triggers (i12 H5): the clock in the business zone with a jitter, after a load, at start, a missed run, progress, joining. */
@Tag("kernel")
class HotWarmupTest {

    static final ZoneId NY = ZoneId.of("America/New_York");
    static final LocalDate D0 = LocalDate.of(2026, 12, 16);

    /** Captures what is scheduled instead of waiting for it. */
    static final class Capture extends ScheduledThreadPoolExecutor {
        final List<Long> delays = new ArrayList<>();
        final List<Runnable> jobs = new ArrayList<>();

        Capture() {
            super(1);
        }

        @Override
        public ScheduledFuture<?> schedule(Runnable r, long delay, TimeUnit unit) {
            delays.add(unit.toSeconds(delay));
            jobs.add(r);
            return null;
        }
    }

    /** A clock the test moves; {@code withZone} keeps following it. */
    static final class Moving extends Clock {
        private final java.util.concurrent.atomic.AtomicReference<Instant> t;
        private final ZoneId zone;

        Moving(java.util.concurrent.atomic.AtomicReference<Instant> t, ZoneId zone) {
            this.t = t;
            this.zone = zone;
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId z) {
            return new Moving(t, z);
        }

        @Override
        public Instant instant() {
            return t.get();
        }
    }

    @TempDir
    Path tmp;
    HotMemoryServiceTest.TextBuilder builder = new HotMemoryServiceTest.TextBuilder();
    java.util.concurrent.ExecutorService pool = Executors.newFixedThreadPool(2);
    Capture capture = new Capture();
    List<String> audit = new java.util.concurrent.CopyOnWriteArrayList<>();

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
        capture.shutdownNow();
    }

    HotMemoryService service(Instant now, Map<String, String> settings, boolean warmAtStart) throws IOException {
        Map<String, String> cfg = new java.util.HashMap<>(Map.of("drishti.hot.resident-dates", "1", "drishti.hot.window-dates", "3", "drishti.hot.warmup.at", "06:00"));
        cfg.putAll(settings);
        HotMapper mapper = f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { });
        HotMemoryService s = new HotMemoryService(HotConfig.from(cfg::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()), mapper,
                (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of()), pool, Clock.fixed(now, ZoneOffset.UTC), audit::add);
        s.register(new HotSpec("tvar", "sample", List.of("trading.pv"), builder, OptionalInt.empty(), OptionalInt.empty(), warmAtStart));
        s.heldDates(spec -> List.of(D0, D0.minusDays(1), D0.minusDays(2), D0.minusDays(3)));
        return s;
    }

    HotWarmup warmup(HotMemoryService s, Instant now, int jitter) {
        return new HotWarmup(s, capture, Clock.fixed(now, ZoneOffset.UTC), () -> NY, () -> jitter);
    }

    private static Instant ny(String local) {
        return java.time.LocalDateTime.parse(local).atZone(NY).toInstant();
    }

    @Test
    void nextRunIsTodayBeforeTheTimeTomorrowAfterItAndSurvivesTheClockChange() {
        LocalTime six = LocalTime.of(6, 0);
        assertThat(HotWarmup.nextRun(ZonedDateTime.of(2026, 12, 17, 5, 0, 0, 0, NY), six)).isEqualTo(ZonedDateTime.of(2026, 12, 17, 6, 0, 0, 0, NY));
        assertThat(HotWarmup.nextRun(ZonedDateTime.of(2026, 12, 17, 6, 0, 0, 0, NY), six)).isEqualTo(ZonedDateTime.of(2026, 12, 18, 6, 0, 0, 0, NY));
        // the night the clocks go forward (2026-03-08, 02:00 does not exist): 02:30 runs at the first valid time that day, never skipped
        ZonedDateTime n = HotWarmup.nextRun(ZonedDateTime.of(2026, 3, 8, 0, 30, 0, 0, NY), LocalTime.of(2, 30));
        assertThat(n.toLocalDate()).isEqualTo(LocalDate.of(2026, 3, 8));
        assertThat(n.isAfter(ZonedDateTime.of(2026, 3, 8, 0, 30, 0, 0, NY))).isTrue();
    }

    @Test
    void theClockTriggerWaitsForTheTimeInTheBusinessZonePlusTheJitterThenRearms() throws Exception {
        Instant now = ny("2026-12-17T05:00:00");
        HotMemoryService s = service(now, Map.of(), false);
        java.util.concurrent.atomic.AtomicReference<Instant> t = new java.util.concurrent.atomic.AtomicReference<>(now);
        Clock moving = new Moving(t, ZoneOffset.UTC);
        new HotWarmup(s, capture, moving, () -> NY, () -> 17).start();
        assertThat(capture.delays).containsExactly(3600L + 17);          // one hour to 06:00 New York, plus the node's 17 s
        t.set(now.plusSeconds(3600 + 17));                                // 06:00:17: the run fires
        capture.jobs.get(0).run();                                        // warms 3 dates, arms the next day
        awaitEntries(s, 3);
        assertThat(capture.delays).hasSize(2);
        assertThat(capture.delays.get(1)).isEqualTo(24 * 3600L - 17 + 17);   // tomorrow 06:00 from 06:00:17, plus the jitter
    }

    @Test
    void afterLoadOnlyTargetsThatNameTheTableRoll() throws Exception {
        Instant now = ny("2026-12-17T10:00:00");
        HotMemoryService s = service(now, Map.of(), false);
        HotWarmup w = warmup(s, now, 0);
        w.onTableReady("trading.other");
        Thread.sleep(150);
        assertThat(s.status(HotFilter.ALL).entries()).isEmpty();
        w.onTableReady("trading.pv");
        awaitEntries(s, 3);
        assertThat(s.status(HotFilter.ALL).targets().get(0).wanted()).isEqualTo(3);
        assertThat(audit).anyMatch(a -> a.contains("hot warm-up tvar: 3 of 3 dates"));
        HotMemoryService off = service(now, Map.of("drishti.hot.warmup.after-load", "false"), false);
        warmup(off, now, 0).onTableReady("trading.pv");
        Thread.sleep(150);
        assertThat(off.status(HotFilter.ALL).entries()).isEmpty();
    }

    @Test
    void startWarmsOnlyWarmAtStartTargetsAndAMissedRunOnce() throws Exception {
        Instant late = ny("2026-12-17T07:30:00");                        // the server was down at 06:00
        HotMemoryService s = service(late, Map.of(), false);
        warmup(s, late, 0).start();
        assertThat(audit).anyMatch(a -> a.contains("missed run at start"));
        awaitEntries(s, 3);
        assertThat(tmp.resolve("hot/state/warmup-last.txt")).hasContent("2026-12-17");
        audit.clear();
        HotMemoryService again = service(late, Map.of(), false);
        warmup(again, late, 0).start();
        assertThat(audit).as("today's warm-up already ran").noneMatch(a -> a.contains("missed run"));
        HotCleanup.Result r = again.start();
        assertThat(r.unknown()).as("the state folder is ours").noneMatch(u -> u.startsWith("state"));
        // before the time and no state: nothing at start for a target without warmAtStart
        Path other = Files.createTempDirectory(tmp, "other");
        HotMemoryService early = new HotMemoryService(HotConfig.from(Map.of("drishti.hot.dir", other.toString())::get, tmp), new HotPaths(other, List.of()),
                f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { }), (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of()),
                pool, Clock.fixed(ny("2026-12-17T05:00:00"), ZoneOffset.UTC), x -> { });
        early.register(new HotSpec("a", "m", List.of("t"), builder, OptionalInt.empty(), OptionalInt.empty(), false));
        early.register(new HotSpec("b", "m", List.of("t"), builder, OptionalInt.empty(), OptionalInt.empty(), true));
        early.heldDates(spec -> List.of(D0));
        warmup(early, ny("2026-12-17T05:00:00"), 0).start();
        awaitEntries(early, 1);
        assertThat(early.status(HotFilter.ALL).entries()).singleElement().satisfies(e -> assertThat(e.target()).isEqualTo("b"));
    }

    @Test
    void aQueryDuringWarmUpJoinsItsBuildAndProgressShowsInStatus() throws Exception {
        Instant now = ny("2026-12-17T10:00:00");
        HotMemoryService s = service(now, Map.of(), false);
        builder.gate = new CountDownLatch(1);
        warmup(s, now, 0).onTableReady("trading.pv");
        long end = System.currentTimeMillis() + 5000;
        while (builder.builds.get() < 2 && System.currentTimeMillis() < end) {
            Thread.sleep(10);                                              // two builders are inside the gate
        }
        var st = s.status(HotFilter.ALL).targets().get(0);
        assertThat(st.wanted()).isEqualTo(3);
        assertThat(st.warmed()).isZero();
        assertThat(st.inWork()).contains(D0);
        assertThat(st.lastStart()).isPresent();
        assertThat(st.lastFinish()).isEmpty();
        var joined = s.warm("tvar", D0);                                   // a query of the newest date: the same flight
        builder.gate.countDown();
        joined.get(10, TimeUnit.SECONDS);
        awaitEntries(s, 3);
        end = System.currentTimeMillis() + 5000;
        while (s.status(HotFilter.ALL).targets().get(0).lastFinish().isEmpty() && System.currentTimeMillis() < end) {
            Thread.sleep(10);
        }
        assertThat(builder.builds.get()).as("one build per date, the query joined").isEqualTo(3);
        assertThat(s.status(HotFilter.ALL).targets().get(0).warmed()).isEqualTo(3);
        assertThat(s.status(HotFilter.ALL).targets().get(0).inWork()).isEmpty();
    }

    @Test
    void theTimerGoesOnWhileTheClockWarmUpBuilds() throws Exception {
        Instant now = ny("2026-12-17T05:00:00");
        HotMemoryService s = service(now, Map.of(), false);
        warmup(s, now, 0).start();
        builder.gate = new CountDownLatch(1);
        var fired = java.util.concurrent.CompletableFuture.runAsync(capture.jobs.get(0));
        try {
            fired.get(5, TimeUnit.SECONDS);                               // the timer's job ends although no date is built
            assertThat(s.status(HotFilter.ALL).entries()).isEmpty();
        } finally {
            builder.gate.countDown();
        }
        awaitEntries(s, 3);
    }

    private static void awaitEntries(HotMemoryService s, int n) throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < end && s.status(HotFilter.ALL).entries().size() < n) {
            Thread.sleep(20);
        }
        Thread.sleep(50);
        assertThat(s.status(HotFilter.ALL).entries()).hasSize(n);
    }
}
