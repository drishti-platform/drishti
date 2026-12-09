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
package com.ash.drishtiplatform.framework.server.caches;

import static org.assertj.core.api.Assertions.assertThat;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * One cache budget (2.9.7, CLUSTER_GUIDE.md section 5.2, D3, PO-2): every pool filled to its limit at once stays within the share of
 * a 2 GB heap; a pool's members split its share (each held to its own limit when smaller, what it leaves shared among the others); a squeeze halves the connectors' and small pools
 * for a minute and the answers' pool keeps its share.
 */
@Tag("kernel")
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
        large.forEach(c -> assertThat(c.policy().eviction().orElseThrow().getMaximum()).isBetween(Math.min(256L << 20, each) - 16, Math.min(256L << 20, each) + 16));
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
        assertThat(new MemoryProperties(null, null, null, null).cacheShare()).isEqualTo(0.35);
        assertThat(new MemoryProperties(null, null, null, null).inFlightShare()).isEqualTo(0.25);
        assertThat(new MemoryProperties(null, null, null, null).squeezeAt()).isEqualTo(0.85);
    }

    private static final long MB = 1L << 20;

    /** The D4 sequence as readings (young pauses are not readings at all): never a squeeze. */
    @Test
    void youngPausesNeverSqueeze() {
        MemoryBudget b = new MemoryBudget(0.35, Map.of(), 0.85, 1536 * MB);
        long max = 1536 * MB;
        long t = 0;
        assertThat(b.reading(MemoryBudget.Kind.CONCURRENT, 734 * MB, max, t += 1_000)).isFalse();
        assertThat(b.reading(MemoryBudget.Kind.CONCURRENT, 891 * MB, max, t += 1_000)).isFalse();
        for (long mb : new long[] {591, 583, 627, 604, 880}) {
            assertThat(b.reading(MemoryBudget.Kind.FULL, mb * MB, max, t += 1_000)).isFalse();
        }
        assertThat(b.reading(MemoryBudget.Kind.CONCURRENT, 1_000 * MB, max, t += 1_000)).isFalse();
    }

    @Test
    void fullOverTheLineSqueezes() {
        MemoryBudget b = new MemoryBudget(0.35, Map.of(), 0.85, 1536 * MB);
        assertThat(b.reading(MemoryBudget.Kind.FULL, 1_400 * MB, 1536 * MB, 1_000)).isTrue();
    }

    @Test
    void concurrentTwiceApart() {
        MemoryBudget b = new MemoryBudget(0.35, Map.of(), 0.85, 1536 * MB);
        long max = 1536 * MB;
        assertThat(b.reading(MemoryBudget.Kind.CONCURRENT, 1_400 * MB, max, 10_000)).isFalse();
        assertThat(b.reading(MemoryBudget.Kind.CONCURRENT, 1_400 * MB, max, 11_000)).as("remark then cleanup of one cycle").isFalse();
        assertThat(b.reading(MemoryBudget.Kind.CONCURRENT, 1_400 * MB, max, 16_000)).isTrue();
        assertThat(b.reading(MemoryBudget.Kind.CONCURRENT, 900 * MB, max, 17_000)).isFalse();
        assertThat(b.reading(MemoryBudget.Kind.CONCURRENT, 1_400 * MB, max, 18_000)).as("forgotten after a reading under the line").isFalse();
    }

    /** A member with a settable size and a recorded maximum. */
    private static final class Fake implements MemoryBudget.Member {
        final String name;
        final long own;
        volatile long size;
        volatile long max;
        volatile long unmet;

        public long unmet() {
            return unmet;
        }

        Fake(String name, long own, long size) {
            this.name = name;
            this.own = own;
            this.size = size;
        }

        public String name() {
            return name;
        }

        public long weightedSize() {
            return size;
        }

        public long ownLimit() {
            return own;
        }

        public void maximum(long bytes) {
            max = bytes;
        }
    }

    /** A budget whose engine.answers pool is exactly 100 MB. */
    private static MemoryBudget pool100() {
        Map<String, Integer> w = new java.util.HashMap<>();
        MemoryBudget.DEFAULT_WEIGHTS.keySet().forEach(n -> w.put(n, 0));
        w.put("engine.answers", 1);
        MemoryBudget b = new MemoryBudget(0.5, w, 0.85, 200 * MB);
        assertThat(b.poolBytes("engine.answers")).isEqualTo(100 * MB);
        return b;
    }

    @Test
    void idleMembersLendTheirPart() {
        MemoryBudget b = pool100();
        Fake a = new Fake("a", 0, 0);
        Fake c = new Fake("b", 0, 0);
        Fake d = new Fake("c", 64 * MB, 6 * MB);
        Fake e = new Fake("d", 256 * MB, 59 * MB);
        for (Fake f : List.of(a, c, d, e)) {
            b.join("engine.answers", f);
        }
        b.rebalance();
        assertThat(a.max).isEqualTo(25 * MB / 8);
        assertThat(c.max).isEqualTo(25 * MB / 8);
        assertThat(d.max).isEqualTo(12 * MB);
        assertThat(e.max).isEqualTo(100 * MB - 25 * MB / 4 - 12 * MB);
        d.size = 33_600_000L;
        e.size = 122 * MB;
        b.rebalance();
        long each = (100 * MB - 25 * MB / 4) / 2;
        assertThat(a.max).isEqualTo(25 * MB / 8);
        assertThat(c.max).isEqualTo(25 * MB / 8);
        assertThat(d.max).isEqualTo(each);
        assertThat(e.max).isEqualTo(each);
        Fake only = new Fake("only", 0, 0);
        MemoryBudget one = pool100();
        one.join("engine.answers", only);
        assertThat(only.max).as("one member gets the whole pool").isEqualTo(100 * MB);
    }

    @Test
    void unmetCountsAsDemand() {
        MemoryBudget b = pool100();
        Fake a = new Fake("a", 0, 0);
        Fake c = new Fake("b", 0, 0);
        Fake d = new Fake("c", 0, 6 * MB);
        Fake e = new Fake("d", 0, 1 * MB);
        e.unmet = 20 * MB;
        for (Fake f : List.of(a, c, d, e)) {
            b.join("engine.answers", f);
        }
        b.rebalance();
        assertThat(e.max).isGreaterThanOrEqualTo(42 * MB);
        assertThat(a.max + c.max + d.max + e.max).isEqualTo(100 * MB);
    }

    @Test
    void aMemberWithRoomLendsIt() {
        Map<String, Integer> w = new java.util.HashMap<>();
        MemoryBudget.DEFAULT_WEIGHTS.keySet().forEach(n -> w.put(n, 0));
        w.put("engine.answers", 1);
        MemoryBudget b = new MemoryBudget(0.5, w, 0.85, 215 * MB);
        long pool = b.poolBytes("engine.answers");
        Fake a = new Fake("a", 0, 0);
        Fake c = new Fake("b", 0, 0);
        Fake d = new Fake("c", 0, 0);
        Fake e = new Fake("d", 0, 0);
        for (Fake f : List.of(a, c, d, e)) {
            b.join("engine.answers", f);
        }
        d.size = 29_500_000L;
        e.size = 50_100_000L;
        b.rebalance();                                                  // as before: even parts for the two that use theirs
        long minPart = pool / 32;
        assertThat(a.max).isEqualTo(minPart);
        long even = (pool - 2 * minPart) / 2;
        assertThat(d.max).isEqualTo(even);
        assertThat(e.max).isEqualTo(even);
        b.rebalance();                                                  // the third has room under its maximum: it lends the rest
        long lent = 29_500_000L + Math.max(minPart, 29_500_000L / 4);
        assertThat(d.max).isEqualTo(lent);
        assertThat(e.max).isEqualTo(pool - 2 * minPart - lent);
        d.size = 36_000_000L;                                           // it fills its lent part: back to an even split
        b.rebalance();
        assertThat(d.max).isEqualTo(even);
        assertThat(e.max).isEqualTo(even);
    }

    @Test
    void rebalanceFollowsUse() {
        MemoryBudget b = pool100();
        Fake idle = new Fake("idle", 0, 0);
        Fake busy = new Fake("busy", 0, 90 * MB);
        b.join("engine.answers", idle);
        b.join("engine.answers", busy);
        assertThat(idle.max).isLessThan(10 * MB);
        for (int i = 0; i < 3; i++) {
            idle.size = idle.max;                                       // it fills what it was given
            b.rebalance();
        }
        assertThat(idle.max).as("its even part within three rounds").isEqualTo(50 * MB);
    }

    /** Design S2: the engines pool is heap x (squeeze-at - cache share - in-flight share); a squeeze asks the engines first. */
    @Test
    void theEnginesPoolIsWhatTheCachesAndTheCallsInFlightLeaveAndASqueezeAsksTheEnginesFirst() {
        MemoryBudget b = new MemoryBudget(0.35, Map.of(), 0.85, 1000L << 20, 0.25);
        assertThat(b.enginesPoolBytes()).isEqualTo((long) ((1000L << 20) * 0.25));
        java.util.concurrent.atomic.AtomicLong asked = new java.util.concurrent.atomic.AtomicLong();
        b.engines(new MemoryBudget.Engines() {
            @Override public long usedBytes() { return 7; }
            @Override public java.util.List<Map<String, Object>> slices() { return java.util.List.of(Map.of("id", "market-risk")); }
            @Override public long yieldWarm(long bytes) { asked.set(bytes); return 0; }
        });
        b.squeeze();
        assertThat(asked.get()).as("every byte borrowed over a floor").isEqualTo(Long.MAX_VALUE);
        @SuppressWarnings("unchecked")
        java.util.List<Map<String, Object>> pools = (java.util.List<Map<String, Object>>) b.describe().get("pools");
        assertThat(pools).anySatisfy(p -> {
            assertThat(p.get("pool")).isEqualTo("engines");
            assertThat(p.get("usedBytes")).isEqualTo(7L);
        });
    }

    /** C7: the caches JSON carries each engine's slice (floor, ceiling, used, borrowed) inside the engines pool, computed by the server. */
    @Test
    void theEnginesPoolCarriesEachEnginesSliceInTheCachesJson() {
        MemoryBudget b = new MemoryBudget(0.35, Map.of(), 0.85, 1000L << 20, 0.25);
        Map<String, Object> slice = Map.of("id", "market-risk", "floorBytes", 100L, "ceilingBytes", 300L, "usedBytes", 150L, "borrowedBytes", 50L);
        b.engines(new MemoryBudget.Engines() {
            @Override public long usedBytes() { return 150; }
            @Override public java.util.List<Map<String, Object>> slices() { return java.util.List.of(slice); }
            @Override public long yieldWarm(long bytes) { return 0; }
        });
        @SuppressWarnings("unchecked")
        java.util.List<Map<String, Object>> pools = (java.util.List<Map<String, Object>>) b.describe().get("pools");
        @SuppressWarnings("unchecked")
        java.util.List<Map<String, Object>> slices = (java.util.List<Map<String, Object>>) pools.stream().filter(p -> "engines".equals(p.get("pool")))
                .findFirst().orElseThrow().get("slices");
        assertThat(slices).singleElement().satisfies(x -> assertThat(x).containsKeys("id", "floorBytes", "ceilingBytes", "usedBytes", "borrowedBytes")
                .containsEntry("floorBytes", 100L).containsEntry("borrowedBytes", 50L));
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
