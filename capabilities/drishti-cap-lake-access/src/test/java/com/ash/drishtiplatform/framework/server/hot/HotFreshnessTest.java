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
import com.ash.drishtiplatform.api.kernel.hot.HotHealth;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Freshness (i12 H6): the check compares day stamps, rebuilds only the changed date, swaps atomically, and says the truth when it cannot check. */
@Tag("kernel")
class HotFreshnessTest {

    static final LocalDate D0 = LocalDate.of(2026, 12, 16);
    static final Instant T0 = Instant.parse("2026-12-17T10:00:00Z");

    @TempDir
    Path tmp;
    HotMemoryServiceTest.TextBuilder builder = new HotMemoryServiceTest.TextBuilder();
    Map<LocalDate, String> stamps = new ConcurrentHashMap<>();
    AtomicBoolean down = new AtomicBoolean();
    AtomicInteger calls = new AtomicInteger();
    AtomicReference<Instant> now = new AtomicReference<>(T0);
    List<String> audit = new java.util.concurrent.CopyOnWriteArrayList<>();
    List<HotRefreshed> events = new java.util.concurrent.CopyOnWriteArrayList<>();
    java.util.concurrent.ExecutorService pool = Executors.newFixedThreadPool(2);
    HotMemoryService svc;

    @BeforeEach
    void setUp() throws IOException {
        for (int i = 0; i < 3; i++) {
            stamps.put(D0.minusDays(i), "1");
        }
        HotMapper mapper = f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { });
        svc = new HotMemoryService(HotConfig.from(Map.of("drishti.hot.freshness.interval", "15m")::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()), mapper,
                (spec, d) -> {
                    if (down.get()) {
                        throw new IOException("the lake is unreachable");
                    }
                    calls.incrementAndGet();
                    return new HotInputs(spec.target(), d, Map.of("t", stamps.get(d)), Map.of());
                }, pool, new HotWarmupTest.Moving(now, ZoneOffset.UTC), audit::add);
        svc.register(new HotSpec("tvar", "sample", List.of("t"), builder, OptionalInt.empty(), OptionalInt.empty(), false));
        svc.onRefreshed(events::add);
        for (int i = 0; i < 3; i++) {
            svc.warm("tvar", D0.minusDays(i)).join();
        }
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private HotLease lease(LocalDate d) throws IOException {
        return svc.lease("tvar", d);
    }

    /** The health reasons that are about freshness (the resident-mode note depends on the JVM and the OS: lock may be refused). */
    private List<String> freshnessReasons() {
        return svc.health().reasons().stream().filter(r -> !r.startsWith("resident mode")).toList();
    }

    private String served(LocalDate d) throws IOException {
        try (HotLease l = lease(d)) {
            return l.view(HotMemoryServiceTest.TextView.class).text;
        }
    }

    /**
     * Waits until the rebuild of {@code d} has ended: its refreshed event, which the service publishes after the swap (the count of builds rises when a
     * build starts, and until the swap the old entry is served, by design). From then on the next lease must answer the new data.
     */
    private void awaitRefreshed(LocalDate d) throws Exception {
        java.util.Set<String> seen = new java.util.LinkedHashSet<>();
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (events.stream().noneMatch(e -> e.date().equals(d)) && System.nanoTime() < end) {
            seen.add(served(d));
            Thread.sleep(10);
        }
        assertThat(events).as("the rebuild of " + d + " ended within 20 s; served meanwhile: " + seen + ", builds " + builder.builds + ", last errors "
                + svc.status(HotFilter.ALL).targets().stream().map(HotStatus.Target::lastError).toList()).anyMatch(e -> e.date().equals(d));
    }

    private void settle() throws InterruptedException {
        Thread.sleep(300);
    }

    @Test
    void unchangedMovesCheckedAtOnlyAndNothingIsRebuilt() throws Exception {
        Instant built;
        try (HotLease l = lease(D0)) {
            built = l.stamp().refreshedAt();
        }
        now.set(T0.plusSeconds(900));
        svc.checkAll();
        settle();
        assertThat(builder.builds).hasValue(3);
        try (HotLease l = lease(D0)) {
            assertThat(l.stamp().checkedAt()).isEqualTo(T0.plusSeconds(900));
            assertThat(l.stamp().refreshedAt()).isEqualTo(built);
        }
        assertThat(events).isEmpty();
    }

    @Test
    void onlyTheChangedDateIsRebuiltAndSwappedWithOneAuditLineAndOneEvent() throws Exception {
        HotLease old = lease(D0.minusDays(1));
        String before = old.view(HotMemoryServiceTest.TextView.class).text;
        stamps.put(D0.minusDays(1), "2");
        now.set(T0.plusSeconds(900));
        svc.checkAll();
        awaitRefreshed(D0.minusDays(1));
        assertThat(builder.builds).as("only the changed date was rebuilt").hasValue(4);
        assertThat(old.view(HotMemoryServiceTest.TextView.class).text).as("a request in flight finishes on the old file").isEqualTo(before);
        try (HotLease fresh = lease(D0.minusDays(1))) {
            assertThat(fresh.view(HotMemoryServiceTest.TextView.class).text).isEqualTo("stamp-2");
            assertThat(fresh.stamp().refreshedAt()).isEqualTo(T0.plusSeconds(900));
        }
        old.close();
        assertThat(events).singleElement().satisfies(e -> {
            assertThat(e.date()).isEqualTo(D0.minusDays(1));
            assertThat(e.changedTables()).containsExactly("t");
        });
        assertThat(audit.stream().filter(a -> a.contains("reloaded")).toList()).singleElement().satisfies(a -> assertThat(a).contains("t day stamp changed"));
    }

    @Test
    void anUnreachableStoreKeepsServingMarksUncheckedSinceAndDegradesAfterTwoMissedTicks() throws Exception {
        down.set(true);
        now.set(T0.plusSeconds(900));
        svc.checkAll();
        try (HotLease l = lease(D0)) {
            assertThat(l.view(HotMemoryServiceTest.TextView.class).text).isEqualTo("stamp-1");
            assertThat(l.stamp().checkedAt()).as("not moved").isEqualTo(T0);
        }
        assertThat(freshnessReasons()).as("one missed tick").isEmpty();
        now.set(T0.plusSeconds(900 + 1800));
        svc.checkAll();
        HotHealth h = svc.health();
        assertThat(h.level()).isEqualTo(HotHealth.Level.DEGRADED);
        assertThat(freshnessReasons()).anyMatch(r -> r.contains("unchecked since " + T0.plusSeconds(900)) && r.contains("unreachable"));
        down.set(false);
        svc.checkAll();
        assertThat(freshnessReasons()).isEmpty();
    }

    @Test
    void theTickChecksOnTheIntervalAndAZeroIntervalLeavesOnlyLoadEvents() throws Exception {
        svc.tick();                                                      // the first tick checks (nothing ran yet)
        int first = calls.get();
        assertThat(first).isEqualTo(3 * 2 + 3 * 1);                        // 3 builds asked the inputs before and after; the check asks once per date
        now.set(T0.plusSeconds(600));
        svc.tick();
        assertThat(calls.get()).as("10 minutes: not yet").isEqualTo(first);
        now.set(T0.plusSeconds(900));
        svc.tick();
        assertThat(calls.get()).isEqualTo(first + 3);
        HotMemoryService zero = new HotMemoryService(HotConfig.from(Map.of("drishti.hot.freshness.interval", "0")::get, tmp.resolve("z")),
                new HotPaths(tmp.resolve("zhot"), List.of()), f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { }),
                (spec, d) -> {
                    calls.incrementAndGet();
                    return new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of());
                }, pool, new HotWarmupTest.Moving(now, ZoneOffset.UTC), x -> { });
        zero.register(new HotSpec("tvar", "sample", List.of("t"), builder, OptionalInt.empty(), OptionalInt.empty(), false));
        int c = calls.get();
        zero.tick();
        assertThat(calls.get()).isEqualTo(c);
    }

    @Test
    void aLoadEventChecksTheTargetsThatNameTheTableAndRebuildsOnlyWhatChanged() throws Exception {
        stamps.put(D0, "5");
        HotWarmup w = new HotWarmup(svc, new HotWarmupTest.Capture(), new HotWarmupTest.Moving(now, ZoneOffset.UTC), () -> java.time.ZoneId.of("UTC"), () -> 0);
        w.onTableReady("other");
        settle();
        assertThat(builder.builds).hasValue(3);
        w.onTableReady("t");
        awaitRefreshed(D0);
        assertThat(served(D0)).as("the first lease after the rebuild ended").isEqualTo("stamp-5");
        settle();                                                        // nothing more is built
        assertThat(builder.builds).hasValue(4);
        assertThat(svc.status(HotFilter.ALL).entries()).hasSize(3);
        assertThat(builder.opened.size()).isGreaterThanOrEqualTo(4);
        assertThat(TimeUnit.MILLISECONDS.toSeconds(1000)).isEqualTo(1);
    }
}
