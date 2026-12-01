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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One cache budget for the heap (CLUSTER_GUIDE.md section 5.2, D3, 2.9.7; decision PO-2): a share of {@code -Xmx}
 * ({@code drishti.memory.cache-share}, 0.35) divided into weighted pools. Every Caffeine cache weighed in bytes that joins a pool gets its
 * pool's share as its maximum (split evenly between the pool's members, each held to its own limit when that is smaller, and
 * what a held member leaves shared among the others), set at start and
 * again on a change; when the heap after a collection passes {@code squeeze-at} (0.85 of {@code -Xmx}) the pools with the highest
 * squeeze order are halved for a minute. The open dates' skeletons are not in it (bounded by {@code hot-dates}); hot files and the page
 * cache are outside the heap (the disk budget covers them).
 */
public final class MemoryBudget {

    /** The heap in bytes: the one read of the server (kernel sites call this; modules and plugins call {@code KernelMemory}). */
    public static long heapBytes() {
        return com.ash.drishti.api.KernelMemory.heapBytes();
    }

    private static final Logger LOG = LoggerFactory.getLogger(MemoryBudget.class);

    /** A pool: its weight, the order it shrinks in under pressure (higher first) and its members. */
    public record Pool(String name, int weight, int squeezeOrder, List<Member> members) {}

    /** A cache in a pool: its name, its current weighed size, its own limit (0: none) and how to set its maximum. */
    public interface Member {
        String name();

        long weightedSize();

        long ownLimit();

        void maximum(long bytes);
    }

    /** The proposed pools and weights (section 5.2): name, weight, squeeze order. */
    public static final Map<String, int[]> DEFAULT_WEIGHTS = defaults();

    private static Map<String, int[]> defaults() {
        Map<String, int[]> m = new LinkedHashMap<>();
        m.put("connector.idmaps", new int[] {20, 2});
        m.put("connector.columns", new int[] {20, 2});
        m.put("connector.documents", new int[] {6, 3});
        m.put("connector.parts", new int[] {4, 3});
        m.put("engine.answers", new int[] {20, 1});
        m.put("engine.layouts", new int[] {10, 1});
        m.put("small", new int[] {20, 4});
        return m;
    }

    private final double share;
    private final double squeezeAt;
    private final double inFlight;
    /**
     * The engines pool's hooks (design S2): what the hosted engines hold in their slices (a ledger row beside the cache pools) and how
     * they give back what they borrowed over their floors when the heap is squeezed; none until the engine host joins.
     */
    public interface Engines {
        /** Bytes the engines' slices hold now, floors and loans together. */
        long usedBytes();

        /** Each engine's slice: id, floor, ceiling, used, borrowed (Admin, Caches). */
        List<Map<String, Object>> slices();

        /** Gives back up to {@code bytes} borrowed over the floors (warm sessions, then warm state); answers what was given. */
        long yieldWarm(long bytes);
    }

    private volatile Engines engines;
    private final long heapMax;
    private final Map<String, Pool> pools = new LinkedHashMap<>();
    private volatile long squeezedUntil;
    private final java.util.concurrent.atomic.AtomicInteger squeezes = new java.util.concurrent.atomic.AtomicInteger();

    public MemoryBudget(double share, Map<String, Integer> weights, double squeezeAt, long heapMax) {
        this(share, weights, squeezeAt, heapMax, 0.25);
    }

    /** @param inFlight the share of the heap left to requests in flight ({@code drishti.memory.in-flight-share}): not given to any pool */
    public MemoryBudget(double share, Map<String, Integer> weights, double squeezeAt, long heapMax, double inFlight) {
        this.inFlight = inFlight < 0 || inFlight > 0.9 ? 0.25 : inFlight;
        this.share = share <= 0 || share > 0.9 ? 0.35 : share;
        this.squeezeAt = squeezeAt <= 0 || squeezeAt >= 1 ? 0.85 : squeezeAt;
        this.heapMax = heapMax;
        DEFAULT_WEIGHTS.forEach((n, w) -> {
            int weight = weights == null || weights.get(n) == null || weights.get(n) < 0 ? w[0] : weights.get(n);
            pools.put(n, new Pool(n, weight, w[1], new CopyOnWriteArrayList<>()));
        });
    }

    /** The whole budget in bytes. */
    public long budgetBytes() {
        return (long) (heapMax * share);
    }

    /**
     * The engines pool in bytes (design S2, section 4): heap x (squeeze-at - cache share - in-flight share), never below 0. The hosted
     * engines' slices are floors in it, and what they borrow beyond their floors comes from its room.
     */
    public long enginesPoolBytes() {
        return Math.max(0, (long) (heapMax * (squeezeAt - share - inFlight)));
    }

    /** The heap the budget is a share of. */
    public long heapMaxBytes() {
        return heapMax;
    }

    /** The engine host joins: its slices show in the ledger, and a squeeze asks it for what the engines borrowed. */
    public void engines(Engines e) {
        engines = e;
    }

    /** A pool's share of the budget, halved while squeezed when it is among the first to shrink. */
    public long poolBytes(String pool) {
        Pool p = pools.get(pool);
        if (p == null) {
            return 0;
        }
        int total = pools.values().stream().mapToInt(Pool::weight).sum();
        long bytes = total == 0 ? 0 : budgetBytes() * p.weight() / total;
        return System.currentTimeMillis() < squeezedUntil && p.squeezeOrder() >= 2 ? bytes / 2 : bytes;
    }

    /** The names of every member of every pool (a module's caches are told apart by what joining added). */
    public java.util.Set<String> memberNames() {
        java.util.Set<String> out = new java.util.HashSet<>();
        pools.values().forEach(p -> p.members().forEach(m -> out.add(m.name())));
        return out;
    }

    /** Takes a member out of its pool (a module unloads: its caches go with it) and shares the pool again. */
    public void leave(String name) {
        for (Pool p : pools.values()) {
            if (p.members().removeIf(x -> x.name().equals(name))) {
                apply(p);
            }
        }
    }

    /** Joins a cache to a pool and gives every member of it its share now. */
    public void join(String pool, Member m) {
        Pool p = pools.get(pool);
        if (p == null) {
            throw new IllegalArgumentException("no memory pool " + pool + "; the pools: " + pools.keySet());
        }
        p.members().removeIf(x -> x.name().equals(m.name()));
        p.members().add(m);
        apply(p);
    }

    /**
     * Sets each member's maximum: the pool's bytes split evenly, never above a member's own limit, and what a member's own limit leaves
     * of its even part shared among the others (a fair split: a small cache never holds room a large one needs; the host's one answer
     * cache beside the in-tree caches of 64 MB gets the rest of the pool, not a sixth of it).
     */
    void apply(Pool p) {
        List<Member> ms = p.members();
        if (ms.isEmpty()) {
            return;
        }
        long left = poolBytes(p.name());
        List<Member> open = new java.util.ArrayList<>(ms);
        Map<Member, Long> set = new java.util.IdentityHashMap<>();
        boolean capped = true;
        while (capped && !open.isEmpty()) {                             // members whose own limit is under the even part take their limit
            capped = false;
            long each = left / open.size();
            for (java.util.Iterator<Member> it = open.iterator(); it.hasNext(); ) {
                Member m = it.next();
                if (m.ownLimit() > 0 && m.ownLimit() <= each) {
                    set.put(m, m.ownLimit());
                    left -= m.ownLimit();
                    it.remove();
                    capped = true;
                }
            }
        }
        long each = open.isEmpty() ? 0 : left / open.size();
        open.forEach(m -> set.put(m, each));
        for (Member m : ms) {
            m.maximum(set.get(m));
        }
    }

    /**
     * The heap after a collection passed {@code squeeze-at}: the lower-priority pools are halved for a minute. The warning is written at
     * most once a minute with the count since the last one (a full heap collects every few hundred milliseconds: one line each buried the
     * log, 118 in 80 s); {@code true} when this call wrote it.
     */
    public boolean squeeze() {
        long now = System.currentTimeMillis();
        Engines e = engines;
        if (e != null) {                                                // first the engines' loans (design S2): warm by definition
            Thread t = Thread.ofVirtual().name("drishti-memory-squeeze-engines").start(() -> {
                try {
                    e.yieldWarm(Long.MAX_VALUE);                        // every byte borrowed over a floor; never a floor, a pin or a call's
                } catch (RuntimeException x) {
                    LOG.warn("memory: the engines could not give back what they borrowed: {}", x.toString());
                }
            });
            try {
                t.join(ENGINES_YIELD_WAIT_MS);                          // bounded: the caches are halved after it either way
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
            }
        }
        squeezedUntil = now + 60_000;
        int total = squeezes.incrementAndGet();
        pools.values().forEach(this::apply);
        squeezesUnlogged.incrementAndGet();
        int since;
        synchronized (squeezesUnlogged) {
            if (lastSqueezeLine != 0 && now - lastSqueezeLine < 60_000) {
                return false;
            }
            lastSqueezeLine = now;
            since = squeezesUnlogged.getAndSet(0);
        }
        LOG.warn("memory: the heap after a collection passed {}% of -Xmx ({} time(s) since the last line, {} since start): the connectors' and "
                + "small caches are halved for a minute", Math.round(squeezeAt * 100), since, total);
        return true;
    }

    /** How long a squeeze waits for the engines' yield before it halves the caches. */
    static final long ENGINES_YIELD_WAIT_MS = 2_000;

    /** The collection count of the last collection found over the line (-1: none yet). */
    private long lastOver = -1;

    /**
     * The detector (heap review H8): a collection over the line is a squeeze only when the collection before it was over the line too.
     * Under G1 one collection's old-generation figure still holds garbage not yet reclaimed (half the heap live fired 17 squeezes in
     * 4 minutes); two in a row is a heap that stays full. {@code collections}: the count of the collections of the pool's collectors, now
     * (G1 counts its concurrent cycle as a collector of the old pool too: one such count between two collections is still "in a row").
     */
    synchronized boolean overLine(long collections) {
        boolean twice = lastOver >= 0 && collections > lastOver && collections - lastOver <= 2;
        lastOver = collections;
        return twice;
    }

    private final java.util.concurrent.atomic.AtomicInteger squeezesUnlogged = new java.util.concurrent.atomic.AtomicInteger();
    private long lastSqueezeLine;

    /** The collections so far of the collectors that manage {@code pool}. */
    private static long collections(String pool) {
        long n = 0;
        for (java.lang.management.GarbageCollectorMXBean g : java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) {
            if (java.util.Arrays.asList(g.getMemoryPoolNames()).contains(pool)) {
                n += Math.max(0, g.getCollectionCount());
            }
        }
        return n;
    }

    /** Back to the full shares (the minute passed). */
    public void restore() {
        if (squeezedUntil != 0 && System.currentTimeMillis() >= squeezedUntil) {
            squeezedUntil = 0;
            pools.values().forEach(this::apply);
        }
    }

    public double squeezeAt() {
        return squeezeAt;
    }

    /**
     * Listens to the old generation: when the heap after a collection passes {@code squeeze-at}, {@link #squeeze}, and a minute later
     * {@link #restore}. A JVM whose collector has no such pool (none known) is not watched.
     */
    public void watchHeap() {
        for (java.lang.management.MemoryPoolMXBean p : java.lang.management.ManagementFactory.getMemoryPoolMXBeans()) {
            if (p.getType() == java.lang.management.MemoryType.HEAP && p.isCollectionUsageThresholdSupported()
                    && (p.getName().contains("Old") || p.getName().contains("Tenured") || p.getName().equals("ZGC Old Generation")
                            || p.getName().equals("ZHeap"))) {
                String pool = p.getName();
                long max = p.getUsage().getMax() > 0 ? p.getUsage().getMax() : heapMax;
                p.setCollectionUsageThreshold((long) (max * squeezeAt));
                javax.management.NotificationEmitter em = (javax.management.NotificationEmitter) java.lang.management.ManagementFactory.getMemoryMXBean();
                java.lang.ref.WeakReference<MemoryBudget> me = new java.lang.ref.WeakReference<>(this);
                em.addNotificationListener((n, h) -> {
                    MemoryBudget x = me.get();
                    if (x != null && java.lang.management.MemoryNotificationInfo.MEMORY_COLLECTION_THRESHOLD_EXCEEDED.equals(n.getType())
                            && x.overLine(collections(pool))) {
                        x.squeeze();
                        Thread.ofVirtual().start(() -> {
                            try {
                                Thread.sleep(61_000);
                            } catch (InterruptedException ie) {
                                Thread.currentThread().interrupt();
                            }
                            x.restore();
                        });
                    }
                }, null, null);
                return;
            }
        }
    }

    /**
     * An off-heap pool (docs/architecture/DATA_ARCHITECTURE.md section 6): memory outside the heap with its own hard cap (the in-memory lake's stores). It is not
     * a share of -Xmx and never squeezed; it is shown beside the heap pools so Capacity, the sizing planner and Health see its cap and use.
     */
    public record OffHeap(String name, java.util.function.LongSupplier used, java.util.function.LongSupplier cap) {}

    private final List<OffHeap> offHeap = new CopyOnWriteArrayList<>();

    /** Joins (or replaces, by name) an off-heap pool. */
    public void offHeap(OffHeap pool) {
        offHeap.removeIf(p -> p.name().equals(pool.name()));
        offHeap.add(pool);
    }

    /** The off-heap pools' caps added up. */
    public long offHeapCapBytes() {
        return offHeap.stream().mapToLong(p -> p.cap().getAsLong()).sum();
    }

    /** At start: a warning when the pools' members' own limits add up to more than the budget (they are then held to their pool's share). */
    public void startupCheck() {
        long own = pools.values().stream().flatMap(p -> p.members().stream()).mapToLong(Member::ownLimit).sum();
        if (own > budgetBytes()) {
            LOG.warn("memory: the caches' own limits add up to {} MB, more than the cache budget of {} MB (drishti.memory.cache-share {} of -Xmx): "
                    + "each is held to its pool's share", own >> 20, budgetBytes() >> 20, share);
        } else {
            LOG.info("memory: one cache budget of {} MB ({} of -Xmx) over {} pools", budgetBytes() >> 20, share, pools.size());
        }
    }

    /** What Admin, Caches shows above the table: the budget, its use, the heap, each pool. */
    public Map<String, Object> describe() {
        Runtime r = Runtime.getRuntime();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("budgetBytes", budgetBytes());
        long used = pools.values().stream().flatMap(p -> p.members().stream()).mapToLong(Member::weightedSize).sum();
        m.put("usedBytes", used);
        m.put("cacheShare", share);
        m.put("heapMaxBytes", heapMax);
        m.put("heapUsedBytes", r.totalMemory() - r.freeMemory());
        m.put("squeezeAt", squeezeAt);
        m.put("squeezes", squeezes.get());
        m.put("squeezed", System.currentTimeMillis() < squeezedUntil);
        List<Map<String, Object>> ps = new java.util.ArrayList<>();
        for (Pool p : pools.values()) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("pool", p.name());
            x.put("weight", p.weight());
            x.put("limitBytes", poolBytes(p.name()));
            x.put("usedBytes", p.members().stream().mapToLong(Member::weightedSize).sum());
            x.put("members", p.members().stream().map(Member::name).toList());
            ps.add(x);
        }
        Engines e = engines;
        if (e != null) {                                                // the engines pool beside the caches' (design S2): floors and loans
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("pool", "engines");
            x.put("weight", 0);
            x.put("limitBytes", enginesPoolBytes());
            x.put("usedBytes", e.usedBytes());
            x.put("members", e.slices().stream().map(sl -> String.valueOf(sl.get("id"))).toList());
            x.put("slices", e.slices());
            ps.add(x);
        }
        m.put("pools", ps);
        m.put("inFlightShare", inFlight);
        m.put("enginesPoolBytes", enginesPoolBytes());
        List<Map<String, Object>> off = new java.util.ArrayList<>();
        for (OffHeap p : offHeap) {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("pool", p.name());
            x.put("limitBytes", p.cap().getAsLong());
            x.put("usedBytes", p.used().getAsLong());
            off.add(x);
        }
        m.put("offHeap", off);
        return m;
    }

    /** A Caffeine cache weighed in bytes as a pool member. */
    public static Member of(String name, com.github.benmanes.caffeine.cache.Cache<?, ?> c, long ownLimit) {
        return new Member() {
            public String name() {
                return name;
            }

            public long weightedSize() {
                return c.policy().eviction().flatMap(e -> e.weightedSize().isPresent() ? java.util.Optional.of(e.weightedSize().getAsLong())
                        : java.util.Optional.empty()).orElse(0L);
            }

            public long ownLimit() {
                return ownLimit;
            }

            public void maximum(long bytes) {
                c.policy().eviction().ifPresent(e -> e.setMaximum(Math.max(1, bytes)));
            }
        };
    }
}
