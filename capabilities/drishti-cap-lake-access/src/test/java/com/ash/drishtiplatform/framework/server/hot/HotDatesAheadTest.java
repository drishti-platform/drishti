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

import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import com.ash.drishtiplatform.framework.common.support.HotBuildsAhead;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The dates of a window made ready before people ask: the window rolls one date in and one out; a failed build is said once, not retried in a loop, and
 * built again after {@code drishti.hot.warmup.retry-after}; a date the builder leaves to another member is built only when asked here; the warm-up
 * yields to the builds people wait for; the administrator's window lists each date's state.
 */
@Tag("kernel")
class HotDatesAheadTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 16);

    @TempDir
    Path tmp;
    private final ExecutorService builders = Executors.newFixedThreadPool(1);
    private final ExecutorService urgent = Executors.newFixedThreadPool(2);
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-17T06:00:00Z"));
    private final AtomicReference<List<LocalDate>> held = new AtomicReference<>(List.of(D, D.minusDays(1)));
    private final Ahead builder = new Ahead();

    /** A builder that fails the dates it is told to and leaves others to another member. */
    static final class Ahead extends HotMemoryServiceTest.TextBuilder implements HotBuildsAhead {
        final Set<LocalDate> failing = new CopyOnWriteArraySet<>();
        final Set<LocalDate> elsewhere = new CopyOnWriteArraySet<>();
        final List<LocalDate> built = new java.util.concurrent.CopyOnWriteArrayList<>();

        @Override
        public void build(HotInputs in, Path out) throws IOException {
            if (failing.contains(in.date())) {
                builds.incrementAndGet();
                throw new IOException("no scenario set for " + in.date());
            }
            super.build(in, out);
            built.add(in.date());
        }

        final java.util.concurrent.atomic.AtomicInteger settled = new java.util.concurrent.atomic.AtomicInteger();

        @Override
        public boolean buildsAhead(LocalDate date) {
            return !elsewhere.contains(date);
        }

        @Override
        public void settled() {
            settled.incrementAndGet();
        }
    }

    private HotMemoryService service() throws IOException {
        Map<String, String> cfg = Map.of("drishti.hot.resident-dates", "1", "drishti.hot.window-dates", "2", "drishti.hot.resident.mode", "touch",
                "drishti.hot.warmup.retry-after", "30m");
        HotMemoryService svc = new HotMemoryService(HotConfig.from(cfg::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()),
                f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { }), (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of()),
                builders, urgent, urgent, new HotWarmupTest.Moving(now, ZoneOffset.UTC), x -> { });
        svc.heldDates(new HotHeldDates() {
            @Override
            public List<LocalDate> held(HotSpec spec) {
                return held.get();
            }

            @Override
            public boolean warms(HotSpec spec) {
                return true;
            }
        });
        svc.register(new HotSpec("tvar", "sample", List.of("t"), builder, OptionalInt.empty(), OptionalInt.empty(), true));
        return svc;
    }

    @AfterEach
    void tearDown() {
        builders.shutdownNow();
        urgent.shutdownNow();
    }

    private static List<LocalDate> hot(HotMemoryService svc) {
        return svc.status(HotFilter.ALL).entries().stream().filter(e -> !"ON_DISK".equals(e.state())).map(HotStatus.Entry::date).sorted().toList();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> states(HotMemoryService svc) {
        Map<String, String> out = new java.util.TreeMap<>();
        for (Map<String, Object> r : (List<Map<String, Object>>) svc.window("tvar").get("dates")) {
            out.put((String) r.get("date"), (String) r.get("state"));
        }
        return out;
    }

    @Test
    void theBuildersHearTheMembersSettledAtTheWarmUpStartAndOneDeclaredLaterWhenItIsDeclared() throws Exception {
        HotMemoryService svc = service();
        java.util.concurrent.ScheduledExecutorService timers = Executors.newSingleThreadScheduledExecutor();
        try {
            HotWarmup warmup = new HotWarmup(svc, timers, java.time.Clock.fixed(now.get(), ZoneOffset.UTC), () -> ZoneOffset.UTC, () -> 0);
            assertThat(builder.settled).as("nothing heard before the start").hasValue(0);
            warmup.start();
            assertThat(builder.settled).as("told once at the start").hasValue(1);
            Ahead later = new Ahead();
            svc.register(new HotSpec("tvar2", "sample", List.of("t"), later, OptionalInt.empty(), OptionalInt.empty(), true));
            warmup.roll("tvar2");                                       // the declaration's roll
            assertThat(later.settled).as("a builder declared after the start hears it when declared").hasValue(1);
        } finally {
            timers.shutdownNow();
        }
    }

    @Test
    void theWindowRollsOneDateInAndTheOldestOut() throws Exception {
        HotMemoryService svc = service();
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(hot(svc)).containsExactly(D.minusDays(1), D);
        held.set(List.of(D.plusDays(1), D, D.minusDays(1)));            // the next date's data has loaded
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(hot(svc)).as("the newest in, the oldest out of the window").containsExactly(D, D.plusDays(1));
        assertThat(builder.built).as("each date built once").containsExactlyInAnyOrder(D, D.minusDays(1), D.plusDays(1));
        assertThat(states(svc)).containsOnlyKeys(D.toString(), D.plusDays(1).toString()).allSatisfy((d, s) -> assertThat(s).isEqualTo("built"));
    }

    @Test
    void aFailedBuildIsSaidOnceAndTriedAgainLaterNotInALoop() throws Exception {
        HotMemoryService svc = service();
        builder.failing.add(D);
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(builder.builds).hasValue(2);
        assertThat(states(svc)).containsEntry(D.toString(), "failed").containsEntry(D.minusDays(1).toString(), "built");
        assertThat(svc.health().reasons()).anySatisfy(r -> assertThat(r).contains("tvar").contains("no scenario set for " + D));
        for (int i = 0; i < 5; i++) {                                   // load events, the morning run: no build until the retry time
            svc.roll("tvar").get(10, TimeUnit.SECONDS);
        }
        assertThat(builder.builds).as("not retried in a loop").hasValue(2);
        builder.failing.clear();
        now.set(now.get().plus(Duration.ofMinutes(31)));
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(builder.builds).as("retried once after drishti.hot.warmup.retry-after").hasValue(3);
        assertThat(states(svc)).containsEntry(D.toString(), "built");
        assertThat(svc.health().reasons()).noneSatisfy(r -> assertThat(r).contains("no scenario set"));
    }

    @Test
    void aDateLeftToAnotherMemberIsBuiltHereOnlyWhenAsked() throws Exception {
        HotMemoryService svc = service();
        builder.elsewhere.add(D.minusDays(1));
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(builder.built).containsExactly(D);
        assertThat(states(svc)).containsEntry(D.minusDays(1).toString(), "on-request").containsEntry(D.toString(), "built");
        svc.lease("tvar", D.minusDays(1)).close();
        assertThat(builder.built).containsExactlyInAnyOrder(D, D.minusDays(1));
    }

    @Test
    void theWarmUpYieldsToTheBuildsPeopleWaitFor() throws Exception {
        held.set(List.of(D));
        HotMemoryService svc = service();
        CountDownLatch gate = new CountDownLatch(1);
        builder.gate = gate;
        Thread person = Thread.ofVirtual().start(() -> {
            try {
                svc.lease("tvar", D.minusDays(5)).close();              // a person's build of an older date, held open
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (builder.builds.get() < 1 && System.nanoTime() < until) {
            Thread.sleep(10);
        }
        builder.gate = null;
        var roll = svc.roll("tvar");                                     // the warm-up of the newest date
        Thread.sleep(300);
        assertThat(builder.builds).as("the warm-up waits while a person's build runs").hasValue(1);
        assertThat(states(svc)).containsEntry(D.toString(), "building");
        gate.countDown();
        person.join(5_000);
        roll.get(10, TimeUnit.SECONDS);
        assertThat(builder.built).containsExactlyInAnyOrder(D.minusDays(5), D);
    }
}
