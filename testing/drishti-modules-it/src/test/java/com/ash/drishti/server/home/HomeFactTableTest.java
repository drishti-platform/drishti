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
package com.ash.drishti.server.home;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishti.common.Extensions;
import com.ash.drishti.kernel.api.home.FactSource;
import com.ash.drishti.kernel.api.home.HomeTable;
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.packs.Pack;
import com.ash.drishti.packs.PackRegistry;
import com.ash.drishti.server.api.RecordReads;
import com.ash.drishti.server.api.Searches;
import com.ash.drishti.server.security.PackAccess;
import com.fasterxml.jackson.databind.JsonNode;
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
 * F-T2: the {@code home_fact} table, end to end below the engines: a pack's shipped {@code facts.yaml}, the person's active packs, an engine's
 * {@link FactSource} answering (the answer key's recorded answers), the rows of the fact equal to the key, computed once per person, date and
 * set of packs, and nothing for a person who does not have the pack on.
 */
@Tag("kernel")
class HomeFactTableTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final List<Runnable> WITHDRAW = new java.util.ArrayList<>();
    static final LocalDate DAY = LocalDate.of(2026, 9, 30);

    @org.junit.jupiter.api.AfterEach
    void withdraw() {
        WITHDRAW.forEach(Runnable::run);
        WITHDRAW.clear();
    }

    private static JsonNode key(String id) throws Exception {
        return JSON.readTree(Path.of(System.getProperty("lake.module.root")).resolve("src/test/resources/facts/recorded/" + id + ".json").toFile());
    }

    private static HomeFacts table(List<String> active, FactSource source) throws Exception {
        Path pack = Path.of(System.getProperty("lake.repo.root")).resolve("modules/banking/packs/market-risk");
        PackRegistry registry = PackRegistry.of(List.of(new Pack("market-risk", "1", "Market risk", "", pack, Map.of())));
        PackAccess access = mock(PackAccess.class);
        when(access.active(any())).thenReturn(active);
        when(access.isEnabled(any())).thenReturn(true);
        when(access.hidden(any())).thenReturn(false);
        WITHDRAW.add(Extensions.add(FactSource.class, "facts-test", source));
        return new HomeFacts(registry, access, mock(Searches.class), mock(RecordReads.class), JSON);
    }

    private static FactSource recorded(JsonNode answers, AtomicInteger asked) {
        return new FactSource() {
            @Override
            public String engine() {
                return "var";
            }

            @Override
            public Object get(Principal p, LocalDate day, String path, Map<String, String> params) {
                asked.incrementAndGet();
                assertThat(day).isEqualTo(DAY);
                for (JsonNode a : answers) {
                    if (a.get("kind").asText().equals("var") && a.get("target").asText().equals(path)
                            && JSON.convertValue(a.get("params"), Map.class).equals(params)) {
                        return JSON.convertValue(a.get("answer"), Object.class);
                    }
                }
                throw new IllegalStateException("not answered: " + path + params);
            }
        };
    }

    @Test
    void theFactIsARowEqualToTheKeyAndIsComputedOnce() throws Exception {
        JsonNode rec = key("book-over-limit-desk-within");
        AtomicInteger asked = new AtomicInteger();
        HomeFacts t = table(List.of("market-risk"), recorded(rec.get("answers"), asked));
        Principal rita = new Principal("rita", List.of("risk"));
        List<Map<String, Object>> rows = t.rows(new HomeTable.Context(rita, null, DAY, DAY.minusDays(1)));
        assertThat(rows).hasSize(1);       // desk-that-lowers-var has no recorded answer here: refused, so it does not hold
        Map<String, Object> r = rows.get(0);
        assertThat(r.get("ID")).isEqualTo("book-over-limit-desk-within");
        assertThat(r.get("TEXT")).isEqualTo(rec.get("expected").get("text").asText());
        assertThat(r.get("WHY")).isEqualTo(rec.get("expected").get("why").asText());
        assertThat(r.get("OPEN")).isEqualTo(rec.get("expected").get("command").asText());
        assertThat(r.get("PICTURE_KIND")).isEqualTo("bars");
        assertThat((List<?>) r.get("PICTURE")).hasSize(2);
        int calls = asked.get();
        assertThat(t.rows(new HomeTable.Context(rita, null, DAY, DAY.minusDays(1)))).isEqualTo(rows);
        assertThat(asked.get()).as("kept, not asked again").isEqualTo(calls);
    }

    @Test
    void aPersonWithoutThePackOnGetsNothing() throws Exception {
        AtomicInteger asked = new AtomicInteger();
        HomeFacts t = table(List.of(), recorded(key("book-over-limit-desk-within").get("answers"), asked));
        assertThat(t.rows(new HomeTable.Context(new Principal("rita", List.of("risk")), null, DAY, DAY.minusDays(1)))).isEmpty();
        assertThat(asked.get()).isZero();
        assertThat(t.name()).isEqualTo("home_fact");
        assertThat(Files.exists(Path.of(System.getProperty("lake.repo.root")).resolve("modules/banking/packs/market-risk/config/facts.yaml"))).isTrue();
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
