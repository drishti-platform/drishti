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
package com.ash.drishtiplatform.framework.server.home;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.extension.Extensions;
import com.ash.drishtiplatform.api.kernel.api.home.FactSource;
import com.ash.drishtiplatform.api.kernel.api.home.HomeTable;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.api.RecordReads;
import com.ash.drishtiplatform.framework.server.api.Searches;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * F-T2: the {@code home_fact} table, end to end below the engines: a pack's {@code facts.yaml}, the person's active packs, an engine's
 * {@link FactSource} answering, the rows of the fact as the file says, computed once per person, date and set of packs, and nothing for a
 * person who does not have the pack on. The pack and its engine are fixtures (a temporary pack whose fact asks an engine {@code fixture}): the
 * framework's stock packs ship no fact that asks an engine (the banking packs' VaR facts, with their recorded answer key, went to the banking
 * application), and an engine-asked fact is what this table adds over the funds pack's search facts ({@code FactServiceTest}).
 */
@Tag("kernel")
class HomeFactTableTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final List<Runnable> WITHDRAW = new java.util.ArrayList<>();
    static final LocalDate DAY = LocalDate.of(2026, 9, 30);
    static final String ENGINE = "fixture";

    /** Two facts: one the engine answers, one whose path it refuses (so it does not hold and is left out). */
    static final String FACTS = """
            facts: 2
            items:
              - id: node-over-limit
                domain: Fixture
                title: A node over its limit
                steps:
                  - { as: base, fixture: /tree }
                  - { as: top, let: "first(base.nodes)" }
                  - { as: other, let: "base.nodes[1]" }
                when: "top.load > 1"
                text: "{top.name} is at **{top.load|pct}** of its limit."
                why: "Its neighbour {other.name} is at {other.load|pct}."
                picture:
                  type: bars
                  caption: "Share of the limit used, {asOf}"
                  bars:
                    - { label: "{top.name}", value: top.load, format: pct, tone: alert }
                    - { label: "{other.name}", value: other.load, format: pct }
                open: "NODE {top.id}"
                what: Limit
              - id: never-answered
                domain: Fixture
                steps:
                  - { as: x, fixture: /unanswered }
                text: "{x.name}"
                open: "NODE X"
            """;

    static final Map<String, Object> TREE = Map.of("nodes", List.of(Map.of("id", "N-1", "name", "Alpha", "load", 2.5),
            Map.of("id", "N-2", "name", "Beta", "load", 0.5)));

    @org.junit.jupiter.api.io.TempDir
    Path dir;

    @org.junit.jupiter.api.AfterEach
    void withdraw() {
        WITHDRAW.forEach(Runnable::run);
        WITHDRAW.clear();
    }

    private HomeFacts table(List<String> active, FactSource source) throws Exception {
        Path pack = Files.createDirectories(dir.resolve("fixture-pack/config")).getParent();
        Files.writeString(pack.resolve("config/facts.yaml"), FACTS);
        PackRegistry registry = PackRegistry.of(List.of(new Pack("fixture-pack", "1", "Fixture pack", "", pack, Map.of())));
        PackAccess access = mock(PackAccess.class);
        when(access.active(any())).thenReturn(active);
        when(access.isEnabled(any())).thenReturn(true);
        when(access.hidden(any())).thenReturn(false);
        WITHDRAW.add(Extensions.add(FactSource.class, "facts-test", source));
        return new HomeFacts(registry, access, mock(Searches.class), mock(RecordReads.class), JSON);
    }

    private static FactSource answering(AtomicInteger asked) {
        return new FactSource() {
            @Override
            public String engine() {
                return ENGINE;
            }

            @Override
            public Object get(Principal p, LocalDate day, String path, Map<String, String> params) {
                asked.incrementAndGet();
                assertThat(day).isEqualTo(DAY);
                if (path.equals("/tree") && params.isEmpty()) {
                    return TREE;
                }
                throw new IllegalStateException("not answered: " + path + params);
            }
        };
    }

    @Test
    void theFactIsARowEqualToTheKeyAndIsComputedOnce() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        HomeFacts t = table(List.of("fixture-pack"), answering(asked));
        Principal rita = new Principal("rita", List.of("risk"));
        List<Map<String, Object>> rows = t.rows(new HomeTable.Context(rita, null, DAY, DAY.minusDays(1)));
        assertThat(rows).hasSize(1);       // never-answered is refused by the engine, so it does not hold
        Map<String, Object> r = rows.get(0);
        assertThat(r.get("ID")).isEqualTo("node-over-limit");
        assertThat(r.get("PACK")).isEqualTo("fixture-pack");
        assertThat(r.get("TEXT")).isEqualTo("Alpha is at **250%** of its limit.");
        assertThat(r.get("WHY")).isEqualTo("Its neighbour Beta is at 50%.");
        assertThat(r.get("OPEN")).isEqualTo("NODE N-1");
        assertThat(r.get("PICTURE_KIND")).isEqualTo("bars");
        assertThat((List<?>) r.get("PICTURE")).hasSize(2);
        int calls = asked.get();
        assertThat(t.rows(new HomeTable.Context(rita, null, DAY, DAY.minusDays(1)))).isEqualTo(rows);
        assertThat(asked.get()).as("kept, not asked again").isEqualTo(calls);
    }

    @Test
    void aPersonWithoutThePackOnGetsNothing() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        HomeFacts t = table(List.of(), answering(asked));
        assertThat(t.rows(new HomeTable.Context(new Principal("rita", List.of("risk")), null, DAY, DAY.minusDays(1)))).isEmpty();
        assertThat(asked.get()).isZero();
        assertThat(t.name()).isEqualTo("home_fact");
        assertThat(Files.exists(dir.resolve("fixture-pack/config/facts.yaml"))).isTrue();
    }

    @Test
    void theFactsAreForTheDateAskedElseTheHomeClocksToday() {
        LocalDate today = LocalDate.of(2026, 10, 2);
        assertThat(HomeController.factDay(null, today)).isEqualTo(today);
        assertThat(HomeController.factDay(" ", today)).isEqualTo(today);
        assertThat(HomeController.factDay("2026-09-30", today)).isEqualTo(DAY);              // the person's selected business date
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> HomeController.factDay("yesterday", today)).hasMessageContaining("asOf is a date");
    }
}
