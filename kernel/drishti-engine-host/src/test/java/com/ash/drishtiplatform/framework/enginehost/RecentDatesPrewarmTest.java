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
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The snapshot word {@code recent-<n>} (i11 V1): an ask prepares the n newest dates the inputs hold, oldest first, and a malformed word is refused in words. */
@Tag("kernel")
class RecentDatesPrewarmTest {

    private static final String FILE = """
            drishti:
              engines:
                wmean:
                  enabled: true
                  inputs:
                    observations: { kinds: [ obs ] }
                  asks:
                    prewarm: { prepare: true, as: system, snapshot: { date: recent-3 }, outputs: [ mean-by-group ] }
                    bad: { prepare: true, as: system, snapshot: { date: recent-x }, outputs: [ mean-by-group ] }
                  snapshot: { hot: 4, grace-seconds: 0 }
                  access:
                    visibility: row-rules
            """;

    private static Fixtures.Kinds days(int count) {
        TreeSet<LocalDate> held = new TreeSet<>();
        for (int i = 0; i < count; i++) {
            held.add(LocalDate.of(2026, 11, 20).minusDays(i));
        }
        Fixtures.Kinds data = new Fixtures.Kinds() {
            @Override public Optional<LocalDate> latest(String kind) { return Optional.of(held.last()); }
            @Override public Optional<NavigableSet<LocalDate>> dates(String kind) { return Optional.of(new TreeSet<>(held)); }

            @Override
            public Optional<ColumnSet> columns(String kind, Collection<String> paths, LocalDate date) {
                reads.incrementAndGet();
                return Optional.of(new ColumnSet(new String[] {"o1", "o2"}, Map.of("VALUE", new double[] {1, 3}, "WEIGHT", new double[] {1, 1}),
                        Map.of("GROUP", new String[] {"A", "A"}), date));
            }
        };
        data.stamps.put("obs", "v1");
        return data;
    }

    private static List<String> ready(HostedEngine e) {
        return e.sessionStates().stream().filter(s -> "ready".equals(s.state())).map(Sessions.State::key)
                .map(k -> k.snapshot().dimensions().get("date")).sorted().toList();
    }

    @Test
    void theThreeNewestOfFiveDatesArePreparedAndNoOtherDateIsRead(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("wmean", FILE), null);
        try (EngineHost host = Fixtures.host(s, days(5))) {
            host.start();
            HostedEngine e = host.require("wmean");
            assertThat(e.runAsks(List.of("prewarm"), RequestClass.EVENT)).as("one answer per date").hasSize(3);
            for (long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20); ready(e).size() < 3 && System.nanoTime() < until; ) {
                Thread.sleep(20);
            }
            assertThat(ready(e)).containsExactly("2026-11-18", "2026-11-19", "2026-11-20");
        }
    }

    @Test
    void aMalformedWordIsRefusedInWords(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("wmean", FILE), null);
        try (EngineHost host = Fixtures.host(s, days(2))) {
            host.start();
            HostedEngine e = host.require("wmean");
            assertThatThrownBy(() -> e.runAsks(List.of("bad"), RequestClass.EVENT)).isInstanceOf(EngineException.class)
                    .satisfies(x -> assertThat(((EngineException) x).code()).isEqualTo("ENG-3003")).hasMessageContaining("recent-<n>");
        }
    }

    @Test
    void recentCountReadsOnlyTheWord() throws Exception {
        assertThat(EngineBuilds.recentCount("e", "latest")).isNull();
        assertThat(EngineBuilds.recentCount("e", "recent-5")).isEqualTo(5);
        assertThatThrownBy(() -> EngineBuilds.recentCount("e", "recent-400")).isInstanceOf(EngineException.class);
    }
}
