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
public final class MemoryBudget implements AutoCloseable {

    /** The heap in bytes: the one read of the server (kernel sites call this; modules and plugins call {@code KernelMemory}). */
    public static long heapBytes() {
        return com.ash.drishtiplatform.framework.common.support.KernelMemory.heapBytes();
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

        /** The heaviest answer this member refused lately, in bytes: demand it could not keep (0: none). */
        default long unmet() {
            return 0;
        }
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

        /** Level 2 of the governor: closes idle sessions no call leases (least recently used first, pinned ones after their warm state); answers the bytes given. */
        default long yieldIdle(long bytes) {
            return 0;
        }

        /** Level 3: refuses new session opens for {@code how long} ({@code ENG-5002}); open sessions are served. */
        default void refuseOpens(java.time.Duration howLong) {
        }

        /** Level 4: cancels the request that has allocated most, in the engine furthest over its floor; answers it in words, or null when none. */
        default String cancelHeaviest() {
            return null;
        }
    }

    private final MemoryGovernor governor = new MemoryGovernor();

    /** The governor (MK-3): the ladder above the squeeze. */
    public MemoryGovernor governor() {
        return governor;
    }

    private volatile Engines engines;
    private final long heapMax;
    private volatile Map<String, Pool> pools = new LinkedHashMap<>();
    private volatile long squeezedUntil;
    private volatile boolean closed;
    /** A squeeze is running on its one short-lived thread (the listener starts none while it is). */
    private final java.util.concurrent.atomic.AtomicBoolean squeezing = new java.util.concurrent.atomic.AtomicBoolean();
    /** The GC notification listeners {@link #watchHeap} added, removed by {@link #close()}. */
    private final List<Object[]> listeners = new CopyOnWriteArrayList<>();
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

    /** The engines pool's hooks now (none until the engine host joins). */
    public Engines engines() {
        return engines;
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
        if (closed) {
            return;
        }
        Pool p = pools.get(pool);
        if (p == null) {
            throw new IllegalArgumentException("no memory pool " + pool + "; the pools: " + pools.keySet());
        }
        p.members().removeIf(x -> x.name().equals(m.name()));
        p.members().add(m);
        apply(p);
    }

    /**
     * Sets each member's maximum, demand-aware (i9b M1): {@code want(m) = max(pool / (8 x members), 2 x (weightedSize + unmet))} (a member under 7/8 of its last maximum asks for its size and a quarter more), held to the
     * member's own limit; members whose want is at most the even part of what is left take it, the others share the rest evenly, and
     * what is still left is spread evenly over all members up to their own limits (a pool with one member, or with all members idle, is
     * assigned whole). A member that holds nothing lends its part; one that fills is given more within a few {@link #rebalance} rounds.
     */
    void apply(Pool p) {
        apply(p, false);
    }

    private void apply(Pool p, boolean remember) {
        List<Member> ms = p.members();
        if (ms.isEmpty()) {
            return;
        }
        long pool = poolBytes(p.name());
        long minPart = pool / (8L * ms.size());
        Map<Member, Long> want = new java.util.IdentityHashMap<>();
        for (Member m : ms) {
            long size = Math.max(0, m.weightedSize());
            Long last = lastMax.get(m.name());
            long w = last != null && size * 8 < last * 7                // it has room under its last maximum: it lends the rest (i9b M1b)
                    ? size + Math.max(minPart, size / 4) + 2 * Math.max(0, m.unmet())
                    : Math.max(minPart, 2 * (size + Math.max(0, m.unmet())));
            want.put(m, m.ownLimit() > 0 ? Math.min(w, m.ownLimit()) : w);
        }
        long left = pool;
        List<Member> open = new java.util.ArrayList<>(ms);
        Map<Member, Long> set = new java.util.IdentityHashMap<>();
        boolean took = true;
        while (took && !open.isEmpty()) {                               // members whose want is under the even part take their want
            took = false;
            long each = left / open.size();
            for (java.util.Iterator<Member> it = open.iterator(); it.hasNext(); ) {
                Member m = it.next();
                if (want.get(m) <= each) {
                    set.put(m, want.get(m));
                    left -= want.get(m);
                    it.remove();
                    took = true;
                }
            }
        }
        if (!open.isEmpty()) {                                          // the others share the rest evenly
            long each = left / open.size();
            for (Member m : open) {
                set.put(m, each);
            }
            left = 0;
        }
        List<Member> room = new java.util.ArrayList<>(ms);              // what is still left: evenly over all, up to their own limits
        while (left > 0 && !room.isEmpty()) {
            long each = Math.max(1, left / room.size());
            boolean moved = false;
            for (java.util.Iterator<Member> it = room.iterator(); it.hasNext() && left > 0; ) {
                Member m = it.next();
                long cap = m.ownLimit() > 0 ? m.ownLimit() - set.get(m) : Long.MAX_VALUE;
                long give = Math.min(Math.min(each, cap), left);
                if (give > 0) {
                    set.merge(m, give, Long::sum);
                    left -= give;
                    moved = true;
                }
                if (give >= cap) {
                    it.remove();
                }
            }
            if (!moved) {
                break;
            }
        }
        for (Member m : ms) {
            m.maximum(set.get(m));
            if (remember) {
                lastMax.put(m.name(), set.get(m));
            }
        }
    }

    /** Each member's maximum at the last rebalance: one with room under it (under 7/8 full) asks for its size and a quarter more, not twice (the idle part is lent). */
    private final Map<String, Long> lastMax = new java.util.concurrent.ConcurrentHashMap<>();

    /** Shares every pool again by what its members hold now (the server calls it every 15 s; an idle member that fills is given more). */
    public void rebalance() {
        governor.tick(System.currentTimeMillis());
        pools.values().forEach(p -> apply(p, true));
    }

    /**
     * The heap after a collection passed {@code squeeze-at}: the lower-priority pools are halved for a minute. The warning is written at
     * most once a minute with the count since the last one (a full heap collects every few hundred milliseconds: one line each buried the
     * log, 118 in 80 s); {@code true} when this call wrote it.
     */
    public boolean squeeze() {
        return squeeze("the heap stayed full");
    }

    /** As {@link #squeeze()}; {@code saw} says what the detector saw (it is in the log line). */
    public boolean squeeze(String saw) {
        long now = System.currentTimeMillis();
        Engines e = engines;
        if (e != null) {                                                // first the engines' loans (design S2): warm by definition
            try {
                e.yieldWarm(Long.MAX_VALUE);                            // every byte borrowed over a floor; never a floor, a pin or a call's
            } catch (RuntimeException x) {
                LOG.warn("memory: the engines could not give back what they borrowed: {}", x.toString());
            }
        }
        governor.reading(e, now);                                        // levels 2 to 4 above the squeeze (level 1)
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
        LOG.warn("memory: the heap after a collection passed {}% of -Xmx ({}; {} time(s) since the last line, {} since start): the connectors' and "
                + "small caches are halved for a minute", Math.round(squeezeAt * 100), saw, since, total);
        return true;
    }

    /** Which collections are readings of the old generation (i9b M2): young pauses are not; they leave dead large arrays behind. */
    public enum Kind { FULL, CONCURRENT }

    /** Two concurrent cycles over the line must be at least this far apart to be a squeeze (one cycle reports twice within a second). */
    static final long SQUEEZE_HOLD_MS = 5_000;

    /** When the first concurrent reading over the line was made (-1: none, or one under the line came since). */
    private long overSince = -1;

    /**
     * The detector (heap review H8, i9b M2): only collections that reclaim the old generation are readings. Under the line: forget any
     * earlier reading over it. A full collection over the line is a squeeze at once (the figure is the live set). A concurrent cycle over
     * it is one only when an earlier reading over the line is at least {@link #SQUEEZE_HOLD_MS} old and none under the line came between.
     */
    synchronized boolean reading(Kind kind, long oldUsedAfter, long oldMax, long nowMillis) {
        if (oldUsedAfter < squeezeAt * oldMax) {
            overSince = -1;
            restore();                                                  // under the line: the minute may be over (one restore path)
            return false;
        }
        if (kind == Kind.FULL) {
            return true;
        }
        if (overSince >= 0 && nowMillis - overSince >= SQUEEZE_HOLD_MS) {
            return true;
        }
        if (overSince < 0) {
            overSince = nowMillis;
        }
        return false;
    }

    private final java.util.concurrent.atomic.AtomicInteger squeezesUnlogged = new java.util.concurrent.atomic.AtomicInteger();
    private long lastSqueezeLine;

    /** Back to the full shares (the minute passed). */
    public void restore() {
        if (!closed && squeezedUntil != 0 && System.currentTimeMillis() >= squeezedUntil) {
            squeezedUntil = 0;
            pools.values().forEach(this::apply);
        }
    }

    /**
     * One reading of the old generation, on the JMX Notification Thread: decides only. A squeeze starts at most once a minute and never
     * while one runs, on one short-lived virtual thread (the engines' yield runs inside it); nothing waits on the caller.
     * {@code true} when a squeeze was started.
     */
    boolean collected(boolean full, long oldUsedAfter, long oldMax, long nowMillis) {
        if (!reading(full ? Kind.FULL : Kind.CONCURRENT, oldUsedAfter, oldMax, nowMillis) || closed) {
            return false;
        }
        if (System.currentTimeMillis() < squeezedUntil) {
            squeezesUnlogged.incrementAndGet();                         // already squeezed this minute: counted, nothing started
            return false;
        }
        if (!squeezing.compareAndSet(false, true)) {
            return false;
        }
        String saw = "the old generation held " + (oldUsedAfter >> 20) + " MB after "
                + (full ? "a full collection" : "two concurrent cycles " + SQUEEZE_HOLD_MS / 1000 + " s or more apart");
        boolean started = false;
        try {
            Thread.ofVirtual().name("drishti-memory-squeeze").start(() -> {
                try {
                    squeeze(saw);
                } finally {
                    squeezing.set(false);
                }
            });
            started = true;
        } finally {
            if (!started) {
                squeezing.set(false);
            }
        }
        return true;
    }

    /** Stops watching and lets go: the GC listeners are removed, the engines, pools and off-heap pools dropped. Safe to call twice. */
    @Override
    public void close() {
        closed = true;
        for (Object[] l : listeners) {
            try {
                ((javax.management.NotificationEmitter) l[0]).removeNotificationListener((javax.management.NotificationListener) l[1]);
            } catch (javax.management.ListenerNotFoundException ignore) {
                // already removed
            }
        }
        listeners.clear();
        engines = null;
        Map<String, Pool> ps = pools;
        pools = Map.of();
        ps.values().forEach(p -> p.members().clear());
        offHeap.clear();
    }

    /** True once {@link #close()} has run (the periodic rebalance stops). */
    public boolean closed() {
        return closed;
    }

    public double squeezeAt() {
        return squeezeAt;
    }

    /**
     * Listens to the collectors of the old generation: a full collection, or two concurrent cycles 5 s apart, that leave the old
     * generation over {@code squeeze-at} are a {@link #squeeze}; the periodic rebalance (or the next reading under the line) restores after the minute. Young pauses are ignored. A JVM
     * without collector notifications is not watched.
     */
    public void watchHeap() {
        String pool = null;
        long max = heapMax;
        for (java.lang.management.MemoryPoolMXBean p : java.lang.management.ManagementFactory.getMemoryPoolMXBeans()) {
            if (p.getType() == java.lang.management.MemoryType.HEAP && (p.getName().contains("Old") || p.getName().contains("Tenured")
                    || p.getName().equals("ZGC Old Generation") || p.getName().equals("ZHeap"))) {
                pool = p.getName();
                max = p.getUsage().getMax() > 0 ? p.getUsage().getMax() : heapMax;
                break;
            }
        }
        if (pool == null) {
            LOG.info("memory: no old-generation pool found; the heap is not watched for squeezes");
            return;
        }
        String old = pool;
        long oldMax = max;
        java.lang.ref.WeakReference<MemoryBudget> me = new java.lang.ref.WeakReference<>(this);
        boolean any = false;
        for (java.lang.management.GarbageCollectorMXBean g : java.lang.management.ManagementFactory.getGarbageCollectorMXBeans()) {
            if (!(g instanceof javax.management.NotificationEmitter em) || !java.util.Arrays.asList(g.getMemoryPoolNames()).contains(old)) {
                continue;
            }
            any = true;
            javax.management.NotificationListener l = (n, h) -> {
                MemoryBudget x = me.get();
                if (x == null || x.closed || !com.sun.management.GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION.equals(n.getType())) {
                    return;
                }
                com.sun.management.GarbageCollectionNotificationInfo info = com.sun.management.GarbageCollectionNotificationInfo
                        .from((javax.management.openmbean.CompositeData) n.getUserData());
                String action = info.getGcAction();
                java.lang.management.MemoryUsage after = info.getGcInfo().getMemoryUsageAfterGc().get(old);
                if (action == null || action.contains("minor") || after == null) {
                    return;                                             // a young pause is not a reading of the old generation
                }
                x.collected(action.contains("major"), after.getUsed(), oldMax, System.currentTimeMillis());
            };
            em.addNotificationListener(l, null, null);
            listeners.add(new Object[] {em, l});
        }
        if (!any) {
            LOG.info("memory: no collector reports to listeners; the heap is not watched for squeezes");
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
        m.put("governor", governor.describe());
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
