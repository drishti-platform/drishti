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
package com.ash.drishti.server.caches;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * One cache budget (2.9.7, CLUSTER_GUIDE.md section 5.2, D3, PO-2): every pool filled to its limit at once stays within the share of
 * a 2 GB heap; a pool's members split its share (each held to its own limit when smaller, what it leaves shared among the others); a squeeze halves the connectors' and small pools
 * for a minute and the answers' pool keeps its share.
 */
class MemoryBudgetTest {

    static final long HEAP = 2L << 30;

    private static Cache<Integer, byte[]> cache() {
        return Caffeine.newBuilder().executor(Runnable::run).maximumWeight(Long.MAX_VALUE / 4).weigher((Integer k, byte[] v) -> 1 << 20).build();
    }

    @Test
    void everyPoolFullStaysWithinTheShare() {
        MemoryBudget b = new MemoryBudget(0.5, Map.of(), 0.85, HEAP);
        assertThat(b.budgetBytes()).isEqualTo(HEAP / 2);
        List<Cache<Integer, byte[]>> all = new ArrayList<>();
        for (String pool : MemoryBudget.DEFAULT_WEIGHTS.keySet()) {
            for (int m = 0; m < 2; m++) {
                Cache<Integer, byte[]> c = cache();
                b.join(pool, MemoryBudget.of(pool + "." + m, c, 0));
                all.add(c);
            }
        }
        for (Cache<Integer, byte[]> c : all) {
            for (int i = 0; i < 2_000; i++) {
                c.put(i, new byte[0]);                                  // weighed 1 MB each: 2 GB a cache if nothing bounded it
            }
            c.cleanUp();
        }
        long total = all.stream().mapToLong(c -> c.policy().eviction().orElseThrow().weightedSize().orElseThrow()).sum();
        assertThat(total).isLessThanOrEqualTo(b.budgetBytes());
        assertThat(b.describe()).containsKeys("budgetBytes", "usedBytes", "pools", "heapMaxBytes");
        // the weights of section 5.2: the answers' pool 20 of 100
        assertThat(b.poolBytes("engine.answers")).isEqualTo(b.budgetBytes() * 20 / 100);
    }

    @Test
    void theHostsAnswerCacheGetsWhatTheSmallCachesOfItsPoolLeave() {
        MemoryBudget b = new MemoryBudget(0.5, Map.of(), 0.85, 6L << 30);    // the speed check's -Xmx6g: the pool is 614 MB
        long pool = b.poolBytes("engine.answers");
        List<Cache<Integer, byte[]>> small = new ArrayList<>();
        for (String n : List.of("var.answers", "exposure.answers", "bi.results")) {
            Cache<Integer, byte[]> c = cache();
            b.join("engine.answers", MemoryBudget.of(n, c, 64L << 20));
            small.add(c);
        }
        List<Cache<Integer, byte[]>> large = new ArrayList<>();
        for (String n : List.of("exposure.trade-paths", "pivot.states", "engines.answers")) {
            Cache<Integer, byte[]> c = cache();
            b.join("engine.answers", MemoryBudget.of(n, c, 256L << 20));
            large.add(c);
        }
        small.forEach(c -> assertThat(c.policy().eviction().orElseThrow().getMaximum()).isEqualTo(64L << 20));
        long each = (pool - 3 * (64L << 20)) / 3;
        large.forEach(c -> assertThat(c.policy().eviction().orElseThrow().getMaximum()).isEqualTo(Math.min(256L << 20, each)));
        assertThat(each).as("more than an even sixth of the pool").isGreaterThan(pool / 6);
    }

    @Test
    void aMemberKeepsItsOwnLimitAndASqueezeHalvesTheLowerPools() {
        MemoryBudget b = new MemoryBudget(0.5, Map.of("engine.answers", 40), 0.85, HEAP);
        Cache<Integer, byte[]> small = cache();
        Cache<Integer, byte[]> big = cache();
        Cache<Integer, byte[]> cols = cache();
        b.join("engine.answers", MemoryBudget.of("small", small, 8L << 20));
        b.join("engine.answers", MemoryBudget.of("big", big, 0));
        b.join("connector.columns", MemoryBudget.of("cols", cols, 0));
        assertThat(small.policy().eviction().orElseThrow().getMaximum()).isEqualTo(8L << 20);
        long answers = b.poolBytes("engine.answers");
        assertThat(big.policy().eviction().orElseThrow().getMaximum()).as("what the small cache's own limit leaves goes to the big one")
                .isEqualTo(answers - (8L << 20));
        long columns = cols.policy().eviction().orElseThrow().getMaximum();
        b.squeeze();
        assertThat(cols.policy().eviction().orElseThrow().getMaximum()).isEqualTo(columns / 2);
        assertThat(big.policy().eviction().orElseThrow().getMaximum()).as("the answers are kept longest").isEqualTo(answers - (8L << 20));
        assertThat((Integer) b.describe().get("squeezes")).isEqualTo(1);
        assertThat(new MemoryProperties(null, null, null).cacheShare()).isEqualTo(0.5);
        assertThat(new MemoryProperties(null, null, null).squeezeAt()).isEqualTo(0.85);
    }

    /** A8: a full heap passes the line every few hundred milliseconds; the warning is written once a minute with the count, not each time. */
    @Test
    void theSqueezeLineIsWrittenOnceAMinuteWithItsCount() {
        MemoryBudget b = new MemoryBudget(0.5, Map.of(), 0.85, HEAP);
        int lines = 0;
        for (int i = 0; i < 118; i++) {
            lines += b.squeeze() ? 1 : 0;
        }
        assertThat(lines).isEqualTo(1);
        assertThat(b.describe().get("squeezes")).isEqualTo(118);   // every squeeze still counted and applied
        assertThat(b.describe().get("squeezed")).isEqualTo(true);
    }
}
