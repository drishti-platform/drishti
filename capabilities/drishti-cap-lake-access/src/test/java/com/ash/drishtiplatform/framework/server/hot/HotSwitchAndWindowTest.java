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
import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.Tier;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The switch and the window's edges: off means nothing is kept; a request never waits for the warm-up's queue; not knowing the dates is never "none". */
@Tag("kernel")
class HotSwitchAndWindowTest {

    private static final LocalDate D = LocalDate.of(2026, 12, 16);

    @TempDir
    Path tmp;
    private final ExecutorService builders = Executors.newFixedThreadPool(1);
    private final ExecutorService urgent = Executors.newFixedThreadPool(2);
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-17T10:00:00Z"));
    private final AtomicReference<List<LocalDate>> held = new AtomicReference<>(List.of(D, D.minusDays(1), D.minusDays(2)));
    private final HotMemoryServiceTest.TextBuilder builder = new HotMemoryServiceTest.TextBuilder();
    private final List<String> toRoll = new java.util.concurrent.CopyOnWriteArrayList<>();

    private final Map<String, String> own = new java.util.HashMap<>();
    private OptionalInt moduleWindow = OptionalInt.empty();

    private HotMemoryService service(boolean enabled, boolean warms) throws IOException {
        Map<String, String> cfg = Map.of("drishti.hot.enabled", String.valueOf(enabled), "drishti.hot.resident-dates", "1", "drishti.hot.window-dates", "2",
                "drishti.hot.resident.mode", "touch");
        HotMemoryService svc = new HotMemoryService(HotConfig.from(cfg::get, tmp), new HotPaths(tmp.resolve("hot"), List.of()),
                f -> new HotMapping(ByteBuffer.wrap(Files.readAllBytes(f)), () -> { }), (spec, d) -> new HotInputs(spec.target(), d, Map.of("t", "1"), Map.of()),
                builders, urgent, urgent, new HotWarmupTest.Moving(now, ZoneOffset.UTC), x -> { });
        svc.onWindowToRoll(toRoll::add);
        svc.heldDates(new HotHeldDates() {
            @Override
            public List<LocalDate> held(HotSpec spec) {
                if (held.get() == null) {
                    throw new IllegalStateException("the store does not answer");
                }
                return held.get();
            }

            @Override
            public boolean warms(HotSpec spec) {
                return warms;
            }
        });
        svc.settings(own::get);
        svc.register(new HotSpec("tvar", "sample", List.of("t"), builder, OptionalInt.empty(), moduleWindow, false));
        return svc;
    }

    @AfterEach
    void tearDown() {
        builders.shutdownNow();
        urgent.shutdownNow();
    }

    private List<Path> files() throws IOException {
        try (Stream<Path> s = Files.walk(tmp.resolve("hot"))) {
            return s.filter(f -> f.toString().endsWith(".hot")).toList();
        }
    }

    private static List<LocalDate> dates(HotMemoryService svc) {
        return svc.status(HotFilter.ALL).entries().stream().filter(e -> !"ON_DISK".equals(e.state())).map(HotStatus.Entry::date).sorted().toList();
    }

    @Test
    void switchedOffABookLivesWhileItIsOpenAndLeavesNothing() throws Exception {
        HotMemoryService svc = service(false, false);
        svc.pin("tvar", D, Tier.RESIDENT);
        HotLease one = svc.lease("tvar", D);
        HotLease two = svc.lease("tvar", D);
        assertThat(one.tier()).as("nothing is resident").isEqualTo(Tier.MAPPED);
        assertThat(builder.builds).as("both read the one open book").hasValue(1);
        one.close();
        assertThat(files()).hasSize(1);
        two.close();
        assertThat(files()).isEmpty();
        assertThat(svc.status(HotFilter.ALL).entries()).isEmpty();
        svc.lease("tvar", D).close();
        assertThat(builder.builds).as("read again from its tables").hasValue(2);
        svc.warm("tvar", D).get(5, TimeUnit.SECONDS);                     // as a module asks for its book before it leases it
        svc.lease("tvar", D).close();
        assertThat(builder.builds).hasValue(3);
        svc.warm("tvar", D).get(5, TimeUnit.SECONDS);
        svc.tick();
        assertThat(files()).as("asked for a moment ago").hasSize(1);
        now.set(now.get().plusSeconds(90));
        svc.tick();
        assertThat(files()).as("asked for and never opened").isEmpty();
    }

    @Test
    void aRequestIsNotQueuedBehindTheWarmUp() throws Exception {
        HotMemoryService svc = service(true, true);
        CountDownLatch busy = new CountDownLatch(1);
        builders.execute(() -> {
            try {
                busy.await(30, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        var roll = svc.roll("tvar");                                       // its builds wait behind the busy builder
        try (HotLease l = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                return svc.lease("tvar", D.minusDays(1));
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }).get(10, TimeUnit.SECONDS)) {
            assertThat(l.stamp()).isNotNull();
            assertThat(builder.builds).hasValue(1);
        } finally {
            busy.countDown();
        }
        roll.get(10, TimeUnit.SECONDS);
        assertThat(builder.builds).as("each date is built once").hasValue(2);
    }

    @Test
    void datesThatCannotBeToldLeaveTheWindowAsItIs() throws Exception {
        HotMemoryService svc = service(true, true);
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(dates(svc)).containsExactly(D.minusDays(1), D);
        held.set(null);
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(dates(svc)).containsExactly(D.minusDays(1), D);
        assertThat(svc.cold("tvar", D.minusDays(9))).as("read hot, as before the window is known").isFalse();
    }

    @Test
    void aModulesBooksAreBuiltWhenItOpensThemAndLeaveWithTheWindow() throws Exception {
        HotMemoryService svc = service(true, false);
        svc.lease("tvar", D).close();
        svc.lease("tvar", D.minusDays(1)).close();
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(builder.builds).as("no date is built ahead").hasValue(2);
        assertThat(dates(svc)).containsExactly(D.minusDays(1), D);
        held.set(List.of(D.plusDays(1), D, D.minusDays(1)));
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(dates(svc)).containsExactly(D);
        assertThat(builder.builds).hasValue(2);
    }

    @Test
    void aNewDateThatNobodyAnnouncedIsFoundByTheNextCheck() throws Exception {
        HotMemoryService svc = service(true, true);
        assertThat(toRoll).as("a target is rolled when it is declared").containsExactly("tvar");
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        svc.checkAll();
        assertThat(toRoll).as("the same dates").hasSize(1);
        List<LocalDate> more = new ArrayList<>(held.get());
        more.add(D.plusDays(1));
        held.set(more);
        svc.checkAll();
        assertThat(toRoll).containsExactly("tvar", "tvar");
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(dates(svc)).containsExactly(D, D.plusDays(1));
        assertThat(svc.cold("tvar", D.minusDays(1))).isTrue();
        svc.pin("tvar", D.minusDays(1), Tier.MAPPED);
        assertThat(svc.cold("tvar", D.minusDays(1))).as("a pinned date").isFalse();
    }

    @Test
    void aTargetsOwnSettingWinsOverItsModulesAndTheNodes() throws Exception {
        held.set(List.of(D, D.minusDays(1), D.minusDays(2), D.minusDays(3)));
        HotMemoryService node = service(true, true);
        node.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(dates(node)).as("the node's 2").hasSize(2);
        moduleWindow = OptionalInt.of(3);
        HotMemoryService module = service(true, true);
        module.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(dates(module)).as("the module's 3").hasSize(3);
        own.put("drishti.hot.target.tvar.window-dates", "4");
        own.put("drishti.hot.target.tvar.resident-dates", "2");
        HotMemoryService site = service(true, true);
        site.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(dates(site)).as("the target's own 4").hasSize(4);
        assertThat(site.status(HotFilter.ALL).entries().stream().filter(e -> e.tier() == Tier.RESIDENT)).hasSize(2);
        own.put("drishti.hot.target.tvar.window-dates", "many");
        assertThatThrownBy(() -> service(true, true)).hasMessageContaining("drishti.hot.target.tvar.window-dates").hasMessageContaining("many");
    }

    @Test
    void aTargetSwitchedOffIsNotKeptWhileTheOthersAre() throws Exception {
        own.put("drishti.hot.target.tvar.enabled", "false");
        HotMemoryService svc = service(true, true);
        svc.register(new HotSpec("other", "sample", List.of("t"), new HotMemoryServiceTest.TextBuilder(), OptionalInt.empty(), OptionalInt.empty(), false));
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        svc.roll("other").get(10, TimeUnit.SECONDS);
        assertThat(svc.status(HotFilter.ALL).entries()).hasSize(2).allMatch(e -> e.target().equals("other"));
        assertThat(svc.cold("tvar", D)).isTrue();
        assertThat(svc.cold("other", D)).isFalse();
        svc.lease("tvar", D).close();
        assertThat(svc.status(HotFilter.ALL).entries()).as("a book goes with its reader").allMatch(e -> e.target().equals("other"));
    }

    @Test
    void aDateAnAdministratorLoadsIsReadHotOutsideTheWindow() throws Exception {
        HotMemoryService svc = service(true, true);
        svc.roll("tvar").get(10, TimeUnit.SECONDS);
        assertThat(svc.cold("tvar", D.minusDays(2))).isTrue();
        svc.warm("tvar", D.minusDays(2)).get(10, TimeUnit.SECONDS);
        assertThat(svc.cold("tvar", D.minusDays(2))).isFalse();
    }
}
