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

import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.api.engine.Stamp;
import com.ash.drishtiplatform.api.engine.Status;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.TableSchema;
import com.ash.drishtiplatform.api.engine.host.AnswerCache;
import java.util.List;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** i9b M1b: the answers' total is split among the engines without a dropped remainder, and a refused answer is demand. */
@Tag("kernel")
class EngineAnswerSharesTest {

    private static final long MB = 1L << 20;
    private static final long TOTAL = (long) (26.9 * MB);

    private static long sum(long[] a) {
        long s = 0;
        for (long x : a) {
            s += x;
        }
        return s;
    }

    private static EngineHostSettings settings(java.util.Map<String, String> site, long heapMb, long freeMb) {
        java.nio.file.Path home = java.nio.file.Path.of(System.getProperty("lake.module.root"), "target", "answers-home");   // a name only, nothing is written
        return EngineHostSettings.of(site::get, home, home.resolve("config"), home.resolve("data"), heapMb * MB, freeMb * MB);
    }

    private static List<Long> limits(EngineHostSettings s) {
        return List.of(s.answersBytes() / MB, s.answersMappedBytes() / MB);
    }

    @Test
    void theLimitsFollowTheHeapAndTheFreeDiskWhenTheSiteSetsNone() {
        long room = 1_000_000;
        assertThat(limits(settings(java.util.Map.of(), 512, room))).as("a small heap: the floors").containsExactly(40L, 1024L);
        assertThat(limits(settings(java.util.Map.of(), 4096, room))).as("5 % of 4 GB, 13 x that in files").containsExactly(204L, 13 * 204L);
        EngineHostSettings large = settings(java.util.Map.of(), 32 * 1024, room);
        assertThat(limits(large)).containsExactly(1638L, 13 * 1638L);
        assertThat(large.answersWords()).contains("1638 MB", "5 % of the 32768 MB heap", "21294 MB", "13 x the heap limit");
        // the disk caps the files, never the heap tier, and never under the floor
        EngineHostSettings tight = settings(java.util.Map.of(), 32 * 1024, 40_000);
        assertThat(limits(tight)).containsExactly(1638L, 10_000L);
        assertThat(tight.answersWords()).contains("a quarter of the 40000 MB free");
        assertThat(limits(settings(java.util.Map.of(), 32 * 1024, 2_000))).containsExactly(1638L, 1024L);
        assertThat(limits(settings(java.util.Map.of(), 32 * 1024, 0))).as("a disk that does not tell").containsExactly(1638L, 1024L);
    }

    @Test
    void aNumberTheSiteSetsWinsAndZeroIsOff() {
        assertThat(limits(settings(java.util.Map.of("drishti.engine-lib.answers-mb", "100"), 32 * 1024, 1_000_000))).containsExactly(100L, 1300L);
        EngineHostSettings both = settings(java.util.Map.of("drishti.engine-lib.answers-mb", "7", "drishti.engine-lib.answers-mapped-mb", "9"), 32 * 1024, 10);
        assertThat(limits(both)).containsExactly(7L, 9L);
        assertThat(both.answersWords()).contains("set by drishti.engine-lib.answers-mb", "set by drishti.engine-lib.answers-mapped-mb");
        assertThat(limits(settings(java.util.Map.of("drishti.engine-lib.answers-mb", "0", "drishti.engine-lib.answers-mapped-mb", "0"), 32 * 1024, 1_000_000)))
                .containsExactly(0L, 0L);
        assertThat(limits(settings(java.util.Map.of("drishti.engine-lib.answers-mb", "", "drishti.engine-lib.answers-mapped-mb", " "), 4096, 1_000_000)))
                .as("empty, as shipped, is not set").containsExactly(204L, 2652L);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> settings(java.util.Map.of("drishti.engine-lib.answers-mb", "many"), 4096, 1))
                .hasMessageContaining("drishti.engine-lib.answers-mb is many: a whole number");
    }

    @Test
    void sharesAlwaysSumToTheTotal() {
        long[] w = {122 * MB, 146 * MB};
        long[] cold = EngineHost.answerShares(TOTAL, w, new long[2], new long[2]);
        assertThat(sum(cold)).isBetween(TOTAL - 2, TOTAL);
        assertThat(cold[0]).as("market-risk, both cold").isGreaterThanOrEqualTo(12 * MB);
        long[] oneFull = EngineHost.answerShares(TOTAL, w, new long[] {122 * MB, 0}, new long[2]);
        assertThat(sum(oneFull)).isBetween(TOTAL - 2, TOTAL);
        long[] oneOff = EngineHost.answerShares(TOTAL, new long[] {0, 146 * MB}, new long[2], new long[2]);
        assertThat(oneOff[0]).isEqualTo(1);
        assertThat(oneOff[1]).isEqualTo(TOTAL - 1);
        long[] cold2 = EngineHost.answerShares(TOTAL, w, new long[] {MB, MB / 2}, new long[2]);
        assertThat(sum(cold2)).isBetween(TOTAL - 2, TOTAL);
    }

    @Test
    void unmetIsDemand() {
        long[] w = {122 * MB, 146 * MB};
        long total = (long) (52.8 * MB);
        long[] s = EngineHost.answerShares(total, w, new long[] {MB, (long) (0.6 * MB)}, new long[] {20 * MB, 0});
        assertThat(s[0]).isGreaterThanOrEqualTo(49 * MB);
        assertThat(sum(s)).isBetween(total - 2, total);
        long[] t = EngineHost.answerShares(TOTAL, w, new long[] {MB, (long) (0.6 * MB)}, new long[] {20 * MB, 0});
        long ccr = Math.max(TOTAL / 16, (long) (1.2 * MB));
        assertThat(t[0]).isBetween(TOTAL - ccr - 2, TOTAL - ccr + 2);
    }

    /** A table of one double column of {@code rows} values: about 8 bytes a row. */
    private static Table table(int rows) {
        TableSchema schema = new TableSchema("t", List.of(ColumnSchema.of("v", "number", false)), List.of(), List.of());
        double[] v = new double[rows];
        return (Table) java.lang.reflect.Proxy.newProxyInstance(Table.class.getClassLoader(), new Class<?>[] {Table.class}, (p, m, a) -> switch (m.getName()) {
            case "schema" -> schema;
            case "rows" -> rows;
            case "numbers" -> v;
            case "isNull", "inPlace" -> false;
            default -> throw new UnsupportedOperationException(m.getName());
        });
    }

    private static Answer answer(String request, int rows) {
        return new Answer(Status.COMPLETE, List.of(table(rows)), List.of(), new Stamp("e", "1", "d", "o", new TreeMap<>(), request, 0), List.of());
    }

    @Test
    void aRefusedAnswerIsKeptOnTheSecondAsk() {
        Answer big = answer("big", 1_250_000);                          // about 10 MB
        long weight = AnswerCache.weigh(big);
        assertThat(weight).isGreaterThan(8 * MB);
        AnswerCache cache = new AnswerCache(2 * MB);                    // the cold share is under the answer
        assertThat(cache.put(big, "e", "date=2026-01-02")).as("refused").isNull();
        assertThat(cache.oversized()).isEqualTo(1);
        long[] s = EngineHost.answerShares(60 * MB, new long[] {122 * MB, 146 * MB}, new long[] {0, 0}, new long[] {weight, 0});
        cache.maximum(s[0]);                                            // what the pressure call does
        assertThat(s[0]).isGreaterThan(2 * weight);
        assertThat(cache.put(big, "e", "date=2026-01-02")).as("kept the second time").isNotNull();
        assertThat(cache.oversized()).isEqualTo(1);
    }
}
