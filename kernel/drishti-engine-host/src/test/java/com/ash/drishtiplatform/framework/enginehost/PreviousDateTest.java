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

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.RequestClass;
import com.ash.drishtiplatform.api.engine.host.Sessions;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The snapshot {@code date: previous} (i9a): a prepare ask of the business date before the newest, run after the newest's at start (and on
 * a data-version trigger), kept open beside it ({@code hot: 2}) without readiness waiting for it, the newest used last so a third date
 * evicts the date before, never the newest; nothing (and no failure) when the inputs hold one date only.
 */
@Tag("kernel")
class PreviousDateTest {

    private static final LocalDate NEWEST = LocalDate.of(2026, 11, 20);
    private static final LocalDate BEFORE = LocalDate.of(2026, 11, 19);
    private static final String FILE = """
            drishti:
              engines:
                wmean:
                  enabled: true
                  inputs:
                    observations: { kinds: [ obs ] }
                  triggers:
                    - { on: start, ask: [ prepare-newest, prepare-previous ] }
                  asks:
                    prepare-newest: { prepare: true, as: system, snapshot: { date: latest }, outputs: [ mean-by-group ] }
                    prepare-previous: { prepare: true, as: system, snapshot: { date: previous }, outputs: [ mean-by-group ] }
                  snapshot: { hot: 2, grace-seconds: 0 }
                  access:
                    visibility: row-rules
            """;

    /** Observations on every date asked; the dates held are {@code held}; a read of {@code slow} waits for {@code gate}. */
    private static Fixtures.Kinds observations(Set<LocalDate> held, LocalDate slow, CountDownLatch gate) {
        Fixtures.Kinds data = new Fixtures.Kinds() {
            @Override
            public Optional<LocalDate> latest(String kind) {
                return held.stream().max(LocalDate::compareTo);
            }

            @Override
            public Optional<NavigableSet<LocalDate>> dates(String kind) {
                return Optional.of(new TreeSet<>(held));
            }

            @Override
            public Optional<ColumnSet> columns(String kind, Collection<String> paths, LocalDate date) {
                if (date != null && date.equals(slow)) {
                    try {
                        gate.await(20, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                reads.incrementAndGet();
                return Optional.of(new ColumnSet(new String[] {"o1", "o2"}, Map.of("VALUE", new double[] {1, 3}, "WEIGHT", new double[] {1, 1}),
                        Map.of("GROUP", new String[] {"A", "A"}), date));
            }
        };
        data.stamps.put("obs", "v1");
        return data;
    }

    private static List<String> dates(HostedEngine e) {
        return e.sessionStates().stream().map(s -> s.key().snapshot().dimensions().get("date")).distinct().toList();
    }

    private static List<String> ready(HostedEngine e) {
        return e.sessionStates().stream().filter(s -> "ready".equals(s.state())).map(Sessions.State::key)
                .map(k -> k.snapshot().dimensions().get("date")).distinct().toList();
    }

    private static void await(String what, java.util.function.BooleanSupplier done) throws InterruptedException {
        for (long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20); !done.getAsBoolean(); ) {
            if (System.nanoTime() > until) {
                throw new AssertionError("not within 20 s: " + what);
            }
            Thread.sleep(20);
        }
    }

    @Test
    void theDateBeforeIsPreparedAfterTheNewestKeptOpenBesideItAndNeverWaitedForByReadiness(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("wmean", FILE), null);
        CountDownLatch gate = new CountDownLatch(1);
        Fixtures.Kinds data = observations(Set.of(LocalDate.of(2026, 11, 18), BEFORE, NEWEST), BEFORE, gate);
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine e = host.require("wmean");
            assertThat(e.state()).isEqualTo("running");
            // the newest prepared first; the date before is opening (its read held): readiness does not wait for it
            await("the newest ready and the date before preparing", () -> ready(e).contains(NEWEST.toString())
                    && e.preparingNow().stream().anyMatch(p -> p.get("snapshot").contains(BEFORE.toString())));
            assertThat(e.preparingWords()).as("readiness waits for the newest only").isNull();
            gate.countDown();
            await("both dates ready", () -> ready(e).containsAll(List.of(NEWEST.toString(), BEFORE.toString())) && e.preparingNow().isEmpty());
            assertThat(dates(e)).as("the newest used last (most recently used), the date before beside it").containsExactly(BEFORE.toString(),
                    NEWEST.toString());
            // a third date asked: the pool keeps two dates, and the one that leaves is the date before, never the newest
            e.ask(new HostedEngine.Ask(List.of("mean-by-group"), Map.of(), Map.of("date", "2026-11-18"), RequestClass.INTERACTIVE, false),
                    Fixtures.viewer("ann", Map.of(), Set.of()));
            await("two dates open", () -> dates(e).size() == 2);
            assertThat(dates(e)).containsExactlyInAnyOrder(NEWEST.toString(), "2026-11-18");
        }
    }

    @Test
    void withOneDateHeldTheAskOfTheDateBeforePreparesNothingAndFailsNothing(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("wmean", FILE), null);
        Fixtures.Kinds data = observations(Set.of(NEWEST), null, new CountDownLatch(0));
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine e = host.require("wmean");
            await("the newest ready", () -> ready(e).contains(NEWEST.toString()) && e.preparingNow().isEmpty() && e.preparingWords() == null);
            assertThat(e.runAsks(List.of("prepare-newest", "prepare-previous"), RequestClass.EVENT)).as("the newest's answer only").hasSize(1);
            assertThatThrownBy(() -> e.runAsk("prepare-previous", RequestClass.EVENT)).isInstanceOf(EngineException.class)
                    .satisfies(x -> assertThat(((EngineException) x).code()).isEqualTo("ENG-2001")).hasMessageContaining("before the newest");
            assertThat(dates(e)).containsExactly(NEWEST.toString());
        }
    }
}
