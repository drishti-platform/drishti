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
import org.junit.jupiter.api.io.TempDir;

/**
 * A fact computed from a search that ran out of time (the answer says {@code partial: true}: some records were not read) must never be
 * shown as if the search were whole: a smaller total, or another record as the winner, presented as complete. The step has no answer, the
 * fact is asked again once (the data is warm then), and when it stays partial the fact is left out and nothing is kept for the day.
 * (The home_fact diffs of the i9d drill, run under load: "Total assets 69.7bn" for "503.6bn".)
 */
@Tag("kernel")
class HomeFactPartialSearchTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final LocalDate DAY = LocalDate.of(2026, 9, 30);
    static final Principal RITA = new Principal("rita", List.of("risk"));

    private static Map<String, Object> answer(double total, boolean partial) {
        return Map.of("rows", List.of(Map.of("values", Map.of("$.TOTAL", total))), "partial", partial);
    }

    private static HomeFacts table(Path dir, Searches searches) throws Exception {
        Files.createDirectories(dir.resolve("config"));
        Files.writeString(dir.resolve("config/facts.yaml"), """
                facts: 2
                items:
                  - id: biggest
                    domain: Test
                    title: The biggest total
                    steps:
                      - { as: found, search: "FUND where TOTAL > 0 order by TOTAL desc limit 1" }
                      - { as: top, let: "first(found.rows).values" }
                    when: "top['$.TOTAL'] > 0"
                    text: "The biggest total is {top['$.TOTAL']|int}."
                    open: "FUND X"
                    what: Total
                """);
        PackRegistry registry = PackRegistry.of(List.of(new Pack("t", "1", "T", "", dir, Map.of())));
        PackAccess access = mock(PackAccess.class);
        when(access.active(any())).thenReturn(List.of("t"));
        when(access.isEnabled(any())).thenReturn(true);
        when(access.hidden(any())).thenReturn(false);
        return new HomeFacts(registry, access, searches, mock(RecordReads.class), JSON);
    }

    private static List<Map<String, Object>> ask(HomeFacts t) {
        return t.rows(new HomeTable.Context(RITA, null, DAY, DAY.minusDays(1)));
    }

    @Test
    void aPartialSearchLeavesTheFactOutAndKeepsNothing(@TempDir Path dir) throws Exception {
        AtomicInteger asked = new AtomicInteger();
        Searches searches = mock(Searches.class);
        when(searches.search(any(), any(), any())).thenAnswer(i -> {
            asked.incrementAndGet();
            return answer(69.0, true);              // the big records were not read in time
        });
        HomeFacts t = table(dir, searches);
        assertThat(ask(t)).as("a total of some of the records is not shown as the total").isEmpty();
        int first = asked.get();
        assertThat(first).as("asked again before giving up").isGreaterThan(1);
        assertThat(ask(t)).isEmpty();
        assertThat(asked.get()).as("nothing was kept: the next ask computes again").isGreaterThan(first);
    }

    @Test
    void aSearchThatCompletesOnTheSecondTryGivesTheWholeAnswerAndIsKept(@TempDir Path dir) throws Exception {
        AtomicInteger asked = new AtomicInteger();
        Searches searches = mock(Searches.class);
        when(searches.search(any(), any(), any())).thenAnswer(i -> asked.incrementAndGet() == 1 ? answer(69.0, true) : answer(503.0, false));
        HomeFacts t = table(dir, searches);
        List<Map<String, Object>> rows = ask(t);
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).get("TEXT")).isEqualTo("The biggest total is 503.");
        int calls = asked.get();
        assertThat(ask(t)).isEqualTo(rows);
        assertThat(asked.get()).as("the complete answer is kept").isEqualTo(calls);
    }

    @Test
    void aColdComputationAnswersPendingNotNoneAndIsThereOnTheNextAsk(@TempDir Path dir) throws Exception {
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        Searches searches = mock(Searches.class);
        when(searches.search(any(), any(), any())).thenAnswer(i -> {
            release.await();                         // the lake is still being read
            return answer(503.0, false);
        });
        HomeFacts t = table(dir, searches);
        var ctx = new HomeTable.Context(RITA, null, DAY, DAY.minusDays(1));
        assertThat(t.rowsWithin(ctx, 50)).as("still working: pending, not an empty list of facts").isEmpty();
        release.countDown();
        assertThat(t.rowsWithin(ctx, 30_000)).hasValueSatisfying(rows -> assertThat(rows).hasSize(1));
    }
}
