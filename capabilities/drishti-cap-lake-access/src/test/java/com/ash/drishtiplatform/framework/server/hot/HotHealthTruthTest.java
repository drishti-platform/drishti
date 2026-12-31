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

import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.Tier;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotHealth;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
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

/**
 * Health says what is so now: a date that failed is named until it is built or no longer wanted, whatever the other dates do; a reason goes when its
 * cause is gone; and it says when nothing is being checked. And a change of tier never works on pages that are being given back.
 */
@Tag("kernel")
class HotHealthTruthTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 16);

    @TempDir
    Path tmp;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-17T10:00:00Z"));
    private final AtomicReference<List<LocalDate>> held = new AtomicReference<>(List.of(D, D.minusDays(1), D.minusDays(2)));
    private final Set<LocalDate> broken = ConcurrentHashMap.newKeySet();
    private final Map<LocalDate, AtomicInteger> released = new ConcurrentHashMap<>();
    private HotMemoryService svc;

    @BeforeEach
    void setUp() throws IOException {
        service(Map.of());
    }

    private void service(Map<String, String> settings) throws IOException {
        Map<String, String> cfg = new java.util.HashMap<>(Map.of("drishti.hot.resident-dates", "1", "drishti.hot.window-dates", "3", "drishti.hot.resident.mode", "touch",
                "drishti.hot.warmup.retry-after", "0s"));   // a failed date tried again at the next roll (HotDatesAheadTest: after the retry time)
        cfg.putAll(settings);
        svc = new HotMemoryService(HotConfig.from(cfg::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()), f -> {
            LocalDate d = held.get().stream().filter(x -> f.toString().contains(x.toString())).findFirst().orElse(D);
            return new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> released.computeIfAbsent(d, k -> new AtomicInteger()).incrementAndGet());
        }, (spec, d) -> {
            if (broken.contains(d)) {
                throw new IOException("the day file cannot be read");
            }
            return new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of());
        }, pool, new HotWarmupTest.Moving(now, ZoneOffset.UTC), x -> { });
        svc.arrowProbe(() -> true);
        svc.unscopedProbe(() -> 0);
        svc.register(new HotSpec("tvar", "sample", List.of("t"), new HotMemoryServiceTest.TextBuilder(), OptionalInt.empty(), OptionalInt.empty(), false));
        svc.heldDates(spec -> held.get());
    }

    @AfterEach
    void tearDown() {
        pool.shutdownNow();
    }

    private HotStatus.Target status() {
        return svc.status(HotFilter.ALL).targets().get(0);
    }

    private void roll() throws Exception {
        svc.roll("tvar").get(20, TimeUnit.SECONDS);
    }

    @Test
    void aFailedDateIsNamedUntilItIsBuiltWhateverTheOthersDo() throws Exception {
        broken.add(D.minusDays(1));
        roll();
        svc.warm("tvar", D).get(20, TimeUnit.SECONDS);                       // another date is well: that says nothing about the failed one
        assertThat(status().warmed()).as("only what is hot counts").isEqualTo(2);
        assertThat(status().wanted()).isEqualTo(3);
        assertThat(status().lastError()).contains("2026-12-15: the day file cannot be read");
        assertThat(svc.health().level()).isEqualTo(HotHealth.Level.DEGRADED);
        assertThat(svc.problems()).containsExactly("tvar: 2 of 3 dates warm; 2026-12-15: the day file cannot be read");
        broken.add(D.minusDays(2));
        assertThatThrownBy(() -> svc.warm("tvar", D.minusDays(2)).get(20, TimeUnit.SECONDS)).hasMessageContaining("cannot be read");
        assertThat(status().lastError()).hasValueSatisfying(e -> assertThat(e).endsWith("(and 1 more)"));
        broken.clear();
        roll();
        assertThat(status().warmed()).isEqualTo(3);
        assertThat(status().lastError()).as("the older date is served as it was, its last build failed").hasValueSatisfying(e -> assertThat(e).startsWith("2026-12-14"));
        svc.check("tvar");
        assertThat(svc.problems()).isEmpty();
        assertThat(svc.health().level()).isEqualTo(HotHealth.Level.UP);
    }

    @Test
    void aFailedDateThatLeavesTheWindowIsNoLongerAProblem() throws Exception {
        broken.add(D.minusDays(2));
        roll();
        assertThat(svc.problems()).hasSize(1);
        held.set(List.of(D.plusDays(1), D, D.minusDays(1)));
        roll();
        assertThat(svc.problems()).isEmpty();
    }

    @Test
    void theResidentBudgetsReasonGoesWithTheDateItIsAbout() throws Exception {
        service(Map.of("drishti.hot.resident.max-mb", "0"));
        roll();
        assertThat(svc.problems()).containsExactly("resident mode touch (resident bytes above resident.max-mb (0 MB): tvar 2026-12-16 is MAPPED)");
        held.set(List.of());
        roll();
        assertThat(svc.problems()).as("no date is hot: none is kept from being resident").isEmpty();
    }

    @Test
    void aCheckThatNoLongerRunsIsSaid() throws Exception {
        roll();
        Instant start = now.get();
        now.set(start.plusSeconds(1799));
        assertThat(svc.problems()).isEmpty();
        now.set(start.plusSeconds(1800));
        assertThat(svc.health().level()).isEqualTo(HotHealth.Level.DEGRADED);
        assertThat(svc.problems()).singleElement().satisfies(p -> assertThat(p).startsWith("no freshness check has ended since 2026-12-17T10:00:00Z"));
        svc.tick();
        assertThat(svc.problems()).isEmpty();
    }

    /** Captures what the settle tick schedules instead of waiting for it. */
    static final class Timers extends java.util.concurrent.ScheduledThreadPoolExecutor {
        final java.util.List<Long> delays = new java.util.ArrayList<>();
        final java.util.List<Runnable> jobs = new java.util.ArrayList<>();

        Timers() {
            super(1);
        }

        @Override
        public java.util.concurrent.ScheduledFuture<?> schedule(Runnable r, long delay, java.util.concurrent.TimeUnit unit) {
            delays.add(unit.toSeconds(delay));
            jobs.add(r);
            return null;
        }
    }

    @Test
    void theTimersRunOnAfterAnErrorInARun() {
        Timers timers = new Timers();
        AtomicInteger runs = new AtomicInteger();
        HotMemoryConfiguration.every(timers, 30, "tick", () -> {
            if (runs.incrementAndGet() == 1) {
                throw new StackOverflowError("a test's");
            }
            throw new IllegalStateException("a failure");
        }, org.slf4j.LoggerFactory.getLogger(HotHealthTruthTest.class));
        assertThatThrownBy(() -> timers.jobs.get(0).run()).isInstanceOf(StackOverflowError.class);
        assertThat(timers.jobs).as("armed again after a Java Error").hasSize(2);
        timers.jobs.get(1).run();
        assertThat(timers.jobs).as("and after an exception").hasSize(3);
        assertThat(timers.delays).containsOnly(30L);
        timers.shutdownNow();
    }

    /** A builder whose variants only their request can build, as a book in another currency. */
    private static final class OnRequest extends HotMemoryServiceTest.TextBuilder implements com.ash.drishtiplatform.framework.common.support.HotOnRequest {
        private final Set<String> waiting = ConcurrentHashMap.newKeySet();

        @Override
        public boolean onRequest(LocalDate date, String variant) {
            return !variant.isEmpty() && !waiting.contains(variant);
        }

        @Override
        public List<String> variants(LocalDate date) {
            return List.of("eur");
        }

        @Override
        public String inputsDigest(com.ash.drishtiplatform.api.hot.HotInputs in) {
            if (onRequest(in.date(), in.variant())) {
                throw new IllegalStateException("the book of " + in.date() + " (" + in.variant() + ") is built by the request that asks for it");
            }
            return super.inputsDigest(in);
        }
    }

    @Test
    void aFileOnlyItsRequestCanCheckIsNoProblemWhileNobodyAsks() throws Exception {
        OnRequest builder = new OnRequest();
        svc.register(new HotSpec("books", "sample", List.of("t"), builder, OptionalInt.empty(), OptionalInt.empty(), false));
        builder.waiting.add("eur");
        svc.warm("books", D, "eur").get(20, TimeUnit.SECONDS);
        builder.waiting.clear();                                                // its request has its answer: the book is idle
        roll();
        svc.roll("books").get(20, TimeUnit.SECONDS);
        for (int interval = 0; interval < 3; interval++) {
            svc.checkAll();
            now.set(now.get().plusSeconds(900));
        }
        svc.checkAll();
        assertThat(svc.problems()).isEmpty();
        assertThat(svc.health().level()).isEqualTo(HotHealth.Level.UP);
        assertThat(svc.status(HotFilter.ALL).entries()).as("the idle book is kept").anyMatch(e -> e.target().equals("books") && e.variant().equals("eur"));
    }

    /** The date leaves the window, with no reader, in the middle of its promotion: its pages are given back after the promotion, not under it. */
    @Test
    void aDateThatLeavesDuringItsPromotionIsUnmappedAfterIt() throws Exception {
        svc.warm("tvar", D).get(20, TimeUnit.SECONDS);
        HotMemoryService.Target t = svc.targets().get("tvar");
        AtomicBoolean promoted = new AtomicBoolean();
        PageResidency touch = new PageResidency.Touch(java.util.Optional.empty());
        svc.residency(new PageResidency() {
            @Override
            public String mode() {
                return touch.mode();
            }

            @Override
            public java.util.Optional<String> note() {
                return touch.note();
            }

            @Override
            public long promote(HotMapping m) {
                held.set(List.of());
                svc.roll("tvar");
                assertThat(released).as("the mapping being promoted is still there").isEmpty();
                promoted.set(true);
                return touch.promote(m);
            }

            @Override
            public void demote(HotMapping m) {
                assertThat(released).as("the mapping being demoted is still there").isEmpty();
            }

            @Override
            public long retouch(HotMapping m) {
                return 0;
            }
        });
        svc.applyTier(t, t.get(D, ""), Tier.RESIDENT);
        assertThat(promoted).isTrue();
        assertThat(released.get(D)).as("then it is unmapped, once").hasValue(1);
        assertThat(svc.status(HotFilter.ALL).entries()).singleElement().satisfies(e -> {
            assertThat(e.state()).isEqualTo("ON_DISK");
            assertThat(e.leases()).isZero();
        });
    }
}
