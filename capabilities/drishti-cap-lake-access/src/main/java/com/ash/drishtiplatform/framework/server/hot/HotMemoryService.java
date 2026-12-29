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
package com.ash.drishtiplatform.framework.server.hot;

import com.ash.drishtiplatform.api.kernel.hot.DeleteResult;
import com.ash.drishtiplatform.api.hot.HotBuilder;
import com.ash.drishtiplatform.api.hot.HotUnavailable;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotHealth;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.kernel.hot.HotMemory;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotStamp;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import com.ash.drishtiplatform.api.hot.HotTarget;
import com.ash.drishtiplatform.api.hot.HotView;
import com.ash.drishtiplatform.api.kernel.hot.ScheduleId;
import com.ash.drishtiplatform.api.hot.Tier;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The hot-memory service of one node (i12 hybrid memory design): targets, reference-counted leases, single-flight warm-up, atomic swap and
 * the guarded delete. One instance per server; any module sees only {@link HotMemory}. Tiers (H3), clean-up (H4), warm-up triggers (H5)
 * and freshness (H6) are layered on this class by their own steps: they call {@link #warm}, {@link #retire} and {@link #refreshStamp}.
 */
public class HotMemoryService implements HotMemory, com.ash.drishtiplatform.framework.common.support.HotColdDates {

    private static final Duration UNREAD_WHEN_OFF = Duration.ofMinutes(1);

    /** The key of an entry: a date and its variant ({@code ""} the base book). */
    record Key(LocalDate date, String variant) {
    }

    /**
     * One build in flight and who waits for it. A warm-up's build waits its turn among the warm-up's; a request that needs the same date does not wait for
     * the others: the build is handed to the requests' builders too, and whoever comes first runs it, once.
     */
    private static final class Flight {
        final CompletableFuture<HotStamp> done = new CompletableFuture<>();
        private final java.util.concurrent.atomic.AtomicBoolean begun = new java.util.concurrent.atomic.AtomicBoolean();
        private final java.util.concurrent.atomic.AtomicBoolean hurried = new java.util.concurrent.atomic.AtomicBoolean();

        /**
         * @param asking the builds people wait for that run now: a warm-up's build does not start while there is one (it yields to people's questions);
         *               a request that needs this very date meanwhile runs it on its own builders at once
         */
        void on(Executor builders, boolean urgent, boolean changed, Runnable build, java.util.concurrent.atomic.AtomicInteger asking) {
            if (urgent && !hurried.compareAndSet(false, true)) {
                return;
            }
            Runnable once = new Queued(changed ? 0 : 1, QUEUED.incrementAndGet(), () -> {
                if (!urgent) {
                    yieldTo(asking);
                }
                if (begun.compareAndSet(false, true)) {
                    if (urgent) {
                        asking.incrementAndGet();
                    }
                    try {
                        build.run();
                    } finally {
                        if (urgent) {
                            asking.decrementAndGet();
                        }
                    }
                }
            });
            try {
                builders.execute(once);
            } catch (RuntimeException e) {
                once.run();
            }
        }
    }

    private static final AtomicLong QUEUED = new AtomicLong();

    /** How often a warm-up build that yields looks again whether people's builds have ended. */
    static final long YIELD_POLL_MS = 50;

    /** Waits while people's builds run, unless this build was begun meanwhile by a request that needed it (then it is not run here). */
    private static void yieldTo(java.util.concurrent.atomic.AtomicInteger asking) {
        while (asking.get() > 0) {
            try {
                Thread.sleep(YIELD_POLL_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /**
     * A build's place among those that wait: a date that is served and has changed before any date that is only being warmed, else as they came. So what is
     * served is as fresh as the checks promise however long the warm-up's queue is. The warm-up's builders take them in this order ({@link #queue}).
     */
    private record Queued(int rank, long number, Runnable build) implements Runnable, Comparable<Queued> {
        @Override
        public void run() {
            build.run();
        }

        @Override
        public int compareTo(Queued o) {
            return rank != o.rank ? Integer.compare(rank, o.rank) : Long.compare(number, o.number);
        }
    }

    /** The queue of the warm-up's builders; only this service's builds go in it. */
    static java.util.concurrent.BlockingQueue<Runnable> queue() {
        return new java.util.concurrent.PriorityBlockingQueue<>();
    }

    /**
     * One declared target: its spec, its current entries (one per date and variant), its builds in flight and its kept-on-disk files.
     * <p><b>Who owns a {@code .hot} file.</b> A path belongs to the target while {@link #claims}, {@link #entries}, {@link #closing} or {@link #onDisk}
     * names it. Those four change, and a {@code .hot} file is deleted ({@link HotMemoryService#deleteFile}), only under the target's monitor; an entry
     * moves between them in one step, so it is in exactly one at any time. The last lease, the sweep, the budget and the administrator's delete all go
     * that way.
     * <p><b>Lock order.</b> A lease, then the target's monitor, then an entry's monitor; the tiers' lock, then an entry's monitor. The target's monitor
     * and the tiers' lock are never held together, and no builder, mapper, view, inputs provider or residency is called under the target's monitor.
     */
    static final class Target {
        final HotConfig.TargetSettings own;
        volatile HotSpec spec;                                                          // changed under this, when its owner starts again
        final Map<Key, HotEntry> entries = new ConcurrentHashMap<>();                  // changed under this; read anywhere
        final Map<Key, Flight> flights = new java.util.HashMap<>();   // guarded by this
        final Map<LocalDate, Tier> pins = new ConcurrentHashMap<>();                    // changed under this, with the entries' pinned flag
        final List<HotEntry> onDisk = new ArrayList<>();                               // guarded by this
        final java.util.Set<Path> claims = new java.util.HashSet<>();                  // files a refresh is about to reuse or build; guarded by this
        final java.util.Set<HotEntry> closing = ConcurrentHashMap.newKeySet();         // out of the entries, still leased or unmapping: their files are live; changed under this
        final Map<Path, String> leftBehind = new ConcurrentHashMap<>();                // files whose delete failed, with the reason; gone from here when they are gone
        final Map<Key, String> errors = new ConcurrentHashMap<>();                      // a date whose last build failed, with why; gone when it is built or no longer wanted
        final Map<Key, Instant> failedAt = new ConcurrentHashMap<>();                   // when it failed: the warm-up builds it again only after drishti.hot.warmup.retry-after
        volatile Instant uncheckedSince;
        volatile String checkError;
        volatile boolean rolled;                                                       // a roll was asked for: from then the checks follow the window
        volatile Set<LocalDate> window = Set.of();                                     // the dates in the window at the last roll
        volatile Set<LocalDate> wanted = Set.of();                                     // the dates the last roll asked for
        volatile LocalDate inWork;
        volatile Instant lastStart;
        volatile Instant lastFinish;
        boolean closed;                                                                // the memory has ended: no file of its is deleted any more; guarded by this

        /** The wanted dates that are hot now. */
        int warmed() {
            return (int) wanted.stream().filter(d -> get(d, "") != null).count();
        }

        /** The newest date whose last build failed, with why and how many more there are; null when none did. */
        String lastError() {
            Map<Key, String> now = new java.util.TreeMap<>(Comparator.comparing(Key::date).reversed().thenComparing(Key::variant));
            now.putAll(errors);
            if (now.isEmpty()) {
                return null;
            }
            Map.Entry<Key, String> first = now.entrySet().iterator().next();
            Key k = first.getKey();
            return k.date() + (k.variant().isEmpty() ? "" : " " + k.variant()) + ": " + first.getValue() + (now.size() == 1 ? "" : " (and " + (now.size() - 1) + " more)");
        }

        HotEntry get(LocalDate d, String v) {
            return entries.get(new Key(d, v));
        }

        /** True when an entry names the file: current, closing or kept on disk. The caller holds the target's monitor. */
        boolean names(Path file) {
            return inUse(file) || onDisk.stream().anyMatch(e -> e.file.equals(file));
        }

        /** True when a current or a closing entry names the file (it is, or may be, mapped). The caller holds the target's monitor. */
        boolean inUse(Path file) {
            return entries.values().stream().anyMatch(e -> e.file.equals(file)) || closing.stream().anyMatch(e -> e.file.equals(file));
        }

        /** Takes an entry out of the current ones, in one step: from here it is closing and its file is still its own. False when it was not current. */
        boolean leave(HotEntry e, boolean deleteFile) {
            synchronized (this) {
                if (!entries.remove(e.key(), e)) {
                    return false;
                }
                e.deletePending |= deleteFile;
                closing.add(e);
                return true;
            }
        }

        /** Every entry: current, closing and kept on disk, as they are at one moment. */
        synchronized List<HotEntry> all() {
            List<HotEntry> out = new ArrayList<>(entries.values());
            out.addAll(closing);
            out.addAll(onDisk);
            return out;
        }

        /** Every variant entry of a date (window, roll, pins and tier are per date). */
        List<HotEntry> ofDate(LocalDate d) {
            return entries.values().stream().filter(e -> e.date.equals(d)).toList();
        }

        Set<LocalDate> dates() {
            return entries.values().stream().map(e -> e.date).collect(java.util.stream.Collectors.toCollection(java.util.TreeSet::new));
        }

        Target(HotSpec spec, HotConfig.TargetSettings own) {
            this.spec = spec;
            this.own = own;
        }
    }

    private record Schedule(ScheduleId id, String target, LocalDate date, Tier tier, Instant at) {
    }

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("drishti.hot");

    private final HotConfig config;
    private final HotPaths paths;
    private final HotMapper mapper;
    private final HotInputsProvider inputs;
    private final Executor builders;
    /** The builders of what a request waits for: never queued behind the warm-up or the rebuild of a date that changed. */
    private final Executor urgent;
    /**
     * The builders of the modules' files (a book) a request waits for. Such a build reads tables, and may wait for a table's file: that one is built by
     * {@link #urgent}, whose builds read the lake and wait for no other, so a book never waits for a thread another book holds.
     */
    private final Executor books;
    private volatile java.util.function.Consumer<String> toRoll = target -> { };
    private volatile java.util.function.Function<String, String> settings = key -> null;
    /** Runs at the two moments of a swap that the tests of its races stop at: its pin is read (under the target's monitor), it is done and the old entry not yet retired. */
    volatile java.util.function.Consumer<String> inSwap = moment -> { };
    private final Clock clock;
    private final Map<String, Target> targets = new ConcurrentHashMap<>();
    private final Map<String, Schedule> schedules = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    /** The builds people wait for that run now (a request's, an administrator's): the warm-up's builds yield to them. */
    private final java.util.concurrent.atomic.AtomicInteger asking = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.function.Consumer<String> audit;
    /** What RESIDENT means now; {@code auto} may change it once, from lock to touch ({@link #fallBackToTouch}), under {@link #tiers}' write lock. */
    private volatile PageResidency residency;
    /** Tier changes run side by side under the read lock; the one change of {@link #residency} runs alone under the write lock. */
    private final java.util.concurrent.locks.ReentrantReadWriteLock tiers = new java.util.concurrent.locks.ReentrantReadWriteLock();
    /** The entries whose pages {@link #residency} holds, in a target's map or not yet (a pinned date is promoted before it is swapped in). */
    private final java.util.Set<HotEntry> promoted = ConcurrentHashMap.newKeySet();
    private final AtomicLong cleanupFailures = new AtomicLong();
    private final Set<Path> activeParts = ConcurrentHashMap.newKeySet();
    private volatile HotCleanup cleanup;
    private volatile Instant lastSweep = Instant.MIN;
    private volatile Instant lastCheck = Instant.MIN;
    private final List<java.util.function.Consumer<HotRefreshed>> refreshListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile HotHeldDates held;
    private volatile Instant lastRetouch;

    public HotMemoryService(HotConfig config, HotPaths paths, HotMapper mapper, HotInputsProvider inputs, Executor builders, Clock clock,
            java.util.function.Consumer<String> audit) {
        this(config, paths, mapper, inputs, builders, builders, builders, clock, audit);
    }

    public HotMemoryService(HotConfig config, HotPaths paths, HotMapper mapper, HotInputsProvider inputs, Executor builders, Executor urgent, Executor books, Clock clock,
            java.util.function.Consumer<String> audit) {
        this.urgent = urgent;
        this.books = books;
        this.config = config;
        this.paths = paths;
        this.mapper = mapper;
        this.inputs = inputs;
        this.builders = builders;
        this.clock = clock;
        this.lastChecked = clock.instant();
        this.audit = audit;
        this.residency = PageResidency.choose(config.residentMode(), config.residentMaxMb());   // lock refused here, in words, when the JVM or the limit forbids it
        this.cleanup = new HotCleanup(this, HotCleanup.freeOf(paths.root()));
        warnOfTheMode();
    }

    /** Replaces the free-space probe of the disk floor (tests; the default asks the hot folder's file store). */
    void freeSpaceProbe(java.util.function.DoubleSupplier freePct) {
        this.cleanup = new HotCleanup(this, freePct);
    }

    /** Start-up sweep (stale {@code .part} files, orphans); the server calls it once the targets are registered. */
    public HotCleanup.Result start() {
        lastSweep = clock.instant();
        return cleanup.sweep(true, false);
    }

    /** One clean-up now (admin or the interval tick). */
    public HotCleanup.Result sweep() {
        lastSweep = clock.instant();
        return cleanup.sweep(false, false);
    }

    Set<Path> activeParts() {
        return activeParts;
    }

    void audit(String line) {
        audit.accept(line);
    }

    /** True when the held dates (when known) leave this date out of the window and it is not pinned. */
    boolean outsideWindow(Target t, LocalDate date) {
        if (t.pins.containsKey(date)) {
            return false;
        }
        Optional<Map<LocalDate, Tier>> window = window(t, Map.of());
        return window.isPresent() && !window.get().containsKey(date);
    }

    /** The window over the dates the target holds now; empty when they cannot be told now. */
    private Optional<Map<LocalDate, Tier>> window(Target t, Map<LocalDate, Tier> pins) {
        HotHeldDates h = held;
        if (h == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(HotWindow.plan(h.held(t.spec), residentDates(t), windowDates(t), pins));
        } catch (RuntimeException e) {
            LOG.debug("hot memory: the dates of {} cannot be told now, its window stays as it is: {}", t.spec.target(), e.toString());
            return Optional.empty();
        }
    }

    @Override
    public boolean cold(String target, LocalDate date) {
        Target t = target(target);
        if (!on(t)) {
            return true;
        }
        if (t.window.contains(date) || !t.ofDate(date).isEmpty()) {
            return false;
        }
        return outsideWindow(t, date);
    }

    @Override
    public boolean built(String target, LocalDate date) {
        Target t = target(target);
        return on(t) && t.get(date, "") != null;
    }

    /** Where a target's own settings are read when it is declared ({@link HotConfig.TargetSettings}); set before the first target. */
    void settings(java.util.function.Function<String, String> get) {
        this.settings = get;
    }

    /** Who rolls a target's window when it is first declared, declared again, or holds other newest dates than at its last roll. */
    void onWindowToRoll(java.util.function.Consumer<String> roller) {
        this.toRoll = roller;
    }

    /** The dates a target's tables hold (from the ONE version watcher); until set, no roll runs. */
    public void heldDates(HotHeldDates held) {
        this.held = held;
    }

    /** The resident mode in force (lock, touch or off). */
    public String residentMode() {
        return residency.mode();
    }

    HotConfig config() {
        return config;
    }

    HotPaths paths() {
        return paths;
    }

    /** The byte cap of the hot folder (drishti.hot.disk.max-gb, in bytes; 0 when it is 0: the free-space floor only). {@link HotCleanup} is what enforces it. */
    public long diskCapBytes() {
        return config.diskMaxGb() <= 0 ? 0 : Math.round(config.diskMaxGb() * (1L << 30));
    }

    /** The node's hot folder, as the one {@link HotPaths} holds it (a module that needs a scratch beside the hot files asks here, never the settings). */
    @Override
    public Path root() {
        return paths.root();
    }

    Clock clock() {
        return clock;
    }

    Map<String, Target> targets() {
        return targets;
    }

    /** The tables the modules' warmed targets are built from. */
    Set<String> tablesOfModules() {
        return targets.values().stream().filter(t -> on(t) && t.spec.warmAtStart()).flatMap(t -> t.spec.tables().stream())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    @Override
    public HotTarget register(HotSpec spec) {
        boolean[] toBeRolled = {false};                         // a new target, or one declared again
        Target t = targets.computeIfAbsent(spec.target(), k -> {
            toBeRolled[0] = true;
            return new Target(spec, HotConfig.TargetSettings.of(settings, spec.target()));
        });
        if (!t.spec.module().equals(spec.module()) || !t.spec.builder().formatId().equals(spec.builder().formatId())
                || !t.spec.tables().equals(spec.tables())) {
            throw new IllegalStateException("hot target " + spec.target() + " is already registered by module " + t.spec.module()
                    + " with another format or tables");
        }
        if (t.spec.builder() != spec.builder()) {
            List<HotEntry> before;
            synchronized (t) {
                t.spec = spec;                                  // its connector or module started again: the builder before belongs to one that is closed
                before = new ArrayList<>(t.entries.values());
            }
            before.forEach(e -> retire(t, e, false));           // asked of the new builder at the next read; a file of the same inputs is mapped again, not built
            toBeRolled[0] = true;
        }
        if (toBeRolled[0]) {
            toRoll.accept(spec.target());
        }
        return new HotTarget(spec.target(), spec.module());
    }

    private Target target(String name) {
        Target t = targets.get(name);
        if (t == null) {
            throw new IllegalArgumentException("no hot target " + name + " is registered");
        }
        return t;
    }

    // ---- reads

    @Override
    public HotLease lease(String target, LocalDate date, String variant) throws IOException {
        Target t = target(target);
        for (int attempt = 0; attempt < 3; attempt++) {
            HotEntry e = t.get(date, variant);
            if (e != null && e.acquire()) {
                e.lastUsedMillis = clock.millis();
                return new Lease(this, t, e);
            }
            try {
                flight(t, new Key(date, variant), true).join();   // joins a build in flight; builds once when none is
            } catch (RuntimeException ex) {
                if (ex.getCause() instanceof HotUnavailable hu) {
                    throw hu;
                }
                throw new IOException("hot " + target + " " + date + ": " + (ex.getCause() == null ? ex : ex.getCause()).getMessage(), ex);
            }
        }
        throw new IOException("hot " + target + " " + date + " changed under the request three times; asked again it will answer");
    }

    @Override
    public CompletableFuture<HotStamp> warm(String target, LocalDate date, String variant) {
        Target t = target(target);
        if (!HotPaths.validVariant(variant)) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("a hot variant is 1 to 32 of a-z, 0-9 and dash, not " + variant));
        }
        return flight(t, new Key(date, variant), true);       // a module that asks for a book, or an administrator: somebody waits for it
    }

    /** The build of a date in flight, or a new one: single flight, a second caller joins the first. {@code now}: a request waits for it. */
    private CompletableFuture<HotStamp> flight(Target t, Key key, boolean now) {
        if (!HotPaths.validVariant(key.variant())) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("a hot variant is 1 to 32 of a-z, 0-9 and dash, not " + key.variant()));
        }
        String target = t.spec.target();
        LocalDate date = key.date();
        Flight flight;
        boolean joined;
        synchronized (t) {
            joined = t.flights.containsKey(key);
            flight = t.flights.computeIfAbsent(key, k -> new Flight());
        }
        CompletableFuture<HotStamp> mine = flight.done;
        if (joined && !now) {
            return mine;
        }
        if (closed) {
            synchronized (t) {
                t.flights.remove(key);
            }
            mine.completeExceptionally(new HotUnavailable("hot " + target + " " + date + ": the hot memory is closed, read through the lake", null));
            return mine;
        }
        Runnable job = () -> {
            HotStamp built = null;
            Exception failed = new IllegalStateException("the build ended with a Java Error (the server log has it)");   // stands only when an Error leaves the try
            try {
                built = refresh(t, date, key.variant());
                failed = null;
            } catch (IOException | RuntimeException e) {
                failed = e;
            } finally {                                   // an Error goes on to the executor, and nobody is left waiting for this build
                synchronized (t) {
                    t.flights.remove(key);
                }
                if (failed == null) {
                    t.errors.remove(key);
                    t.failedAt.remove(key);
                    mine.complete(built);
                } else {
                    String why = failed.getMessage() == null ? failed.toString() : failed.getMessage();
                    if (!why.equals(t.errors.put(key, why))) {           // said once: the same failure again (a retry) is in the health, not the log again
                        LOG.warn("hot {} {}{}: the build failed, built again by the warm-up after {} or when asked: {}", target, date,
                                key.variant().isEmpty() ? "" : " " + key.variant(), config.retryAfter(), why);
                    }
                    t.failedAt.put(key, clock.instant());
                    mine.completeExceptionally(failed);
                }
            }
        };
        flight.on(!now ? builders : t.spec.builder() instanceof com.ash.drishtiplatform.framework.common.support.HotHeld ? urgent : books, now,
                t.entries.containsKey(key), job, asking);
        return mine;
    }

    /** A build whose inputs move while it runs is thrown away and made again, this many builds in all. */
    private static final int BUILDS = 3;

    /**
     * Builds (or reuses) the entry of one date and swaps it in. A digest that matches only moves {@code checkedAt}. The inputs are asked again after a
     * build: a file whose inputs moved meanwhile may hold part of the change under the older digest, so it is never served and never kept.
     */
    private HotStamp refresh(Target t, LocalDate date, String variant) throws IOException {
        for (int build = 1;; build++) {
            HotSpec spec = t.spec;
            HotBuilder b = spec.builder();
            HotInputs in = inputs.inputs(spec, date, variant);
            String digest = b.inputsDigest(in);
            HotEntry current = t.get(date, variant);
            if (current != null && current.digest.equals(digest) && (current.state == HotEntry.State.MAPPED || current.state == HotEntry.State.RESIDENT)) {
                return refreshStamp(current, clock.instant());
            }
            Path dest = paths.folder(spec.module(), spec.target(), date, variant).resolve(safe(b.formatId()) + "-" + fullDigestName(digest) + ".hot");
            synchronized (t) {
                t.claims.add(dest);                          // from now a replaced entry's last reader keeps this file (see finish)
            }
            try {
                HotStamp built = refreshTo(t, spec, date, variant, in, digest, dest, build >= BUILDS);
                if (built != null) {
                    return built;
                }
                audit.accept("hot " + spec.target() + " " + date + ": its data or its builder changed while it was built, built again");
            } finally {
                synchronized (t) {
                    t.claims.remove(dest);
                }
            }
        }
    }

    /** True when the inputs are no longer those of {@code digest}; false too when they cannot be asked now (the freshness check asks again). */
    private boolean moved(Target t, LocalDate date, String variant, String digest) {
        try {
            return !t.spec.builder().inputsDigest(inputs.inputs(t.spec, date, variant)).equals(digest);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    /** Deletes the file this build has claimed (torn, or of inputs that moved), unless an entry names it too. */
    private void discard(Target t, Path dest) {
        synchronized (t) {
            t.claims.remove(dest);
            deleteFile(t, dest);
            t.claims.add(dest);
        }
    }

    /** One build to {@code dest}; a full disk gets one clean-up and one retry, then the date is served cold. */
    private void buildOrFree(Target t, LocalDate date, HotBuilder b, HotInputs in, String digest, Path dest) throws IOException {
        try {
            buildTo(b, in, digest, dest);
        } catch (IOException e) {
            if (!noSpace(e)) {
                throw e;
            }
            audit.accept("hot " + t.spec.target() + " " + date + ": disk full, one clean-up and one retry");
            cleanup.sweep(false, true);                       // the .part is gone; every unpinned ON_DISK file goes
            try {
                buildTo(b, in, digest, dest);
            } catch (IOException again) {
                throw new HotUnavailable("hot " + t.spec.target() + " " + date + " cannot be built (" + again.getMessage()
                        + "): served COLD, read through the lake", again);
            }
        }
    }

    /** What one write of a file gave: a file of the inputs as they are, one of a single older version, or none (they moved: write it again). */
    private enum Written { CURRENT, OLDER, AGAIN }

    /**
     * Writes the file of one date and asks the inputs again. When they moved, the file may hold part of the change: it is deleted, to be written
     * again. After the {@code last} build it stays only when its builder promises one version ({@link com.ash.drishtiplatform.framework.common.support.HotOneSnapshot});
     * otherwise the build fails and the date is read cold.
     */
    private Written write(Target t, LocalDate date, String variant, HotBuilder b, HotInputs in, String digest, Path dest, boolean last) throws IOException {
        try {
            buildOrFree(t, date, b, in, digest, dest);
        } catch (IOException | RuntimeException e) {
            if (!last && moved(t, date, variant, digest)) {
                return Written.AGAIN;                        // it read data that was being replaced
            }
            throw e;
        }
        if (!moved(t, date, variant, digest)) {
            return Written.CURRENT;
        }
        if (last && b instanceof com.ash.drishtiplatform.framework.common.support.HotOneSnapshot) {
            return Written.OLDER;
        }
        discard(t, dest);
        if (last) {
            throw new IOException("its data changed during each of " + BUILDS + " builds: no file of one version, the next check builds it again");
        }
        return Written.AGAIN;
    }

    /** One build (or reuse) and the swap; null when the inputs (or the builder) changed during the build and it is to be made again ({@code last}: no more builds follow). */
    private HotStamp refreshTo(Target t, HotSpec spec, LocalDate date, String variant, HotInputs in, String digest, Path dest, boolean last) throws IOException {
        HotBuilder b = spec.builder();
        Instant now = clock.instant();
        Written written = Written.CURRENT;
        if (!on(t)) {
            discard(t, dest);                                // switched off: nothing an earlier run left is used
        }
        boolean reused = Files.exists(dest);                 // a file of this digest from an earlier run (or an earlier build): not trusted until it opens
        if (!reused) {
            written = write(t, date, variant, b, in, digest, dest, last);
            if (written == Written.AGAIN) {
                return null;
            }
        }
        List<HotMapping> maps = new java.util.concurrent.CopyOnWriteArrayList<>();
        HotMapper tracking = new HotMapper() {
            @Override
            public HotMapping map(Path f) throws IOException {
                HotMapping m = mapper.map(f);
                maps.add(m);
                return m;
            }

            @Override
            public HotMapping map(Path f, long offset, long length) throws IOException {
                HotMapping m = mapper.map(f, offset, length);
                maps.add(m);
                return m;
            }
        };
        HotView view;
        long bytes;
        try {
            bytes = Files.size(dest);                                   // before the view: what fails here leaves nothing open
            view = b.open(dest, tracking);
        } catch (IOException | RuntimeException e) {
            maps.forEach(m -> m.release().run());                   // a builder that fails to open leaves no mapping behind
            maps.clear();
            if (!reused) {
                throw e;
            }
            // a reused file that does not open is torn (a crash or a bad disk left it under its final name): never served, deleted and built again once
            audit.accept("hot " + spec.target() + " " + date + ": " + dest.getFileName() + " does not open (" + e.getMessage() + "): deleted and built again");
            discard(t, dest);
            written = write(t, date, variant, b, in, digest, dest, last);
            if (written == Written.AGAIN) {
                return null;
            }
            try {
                bytes = Files.size(dest);
                view = b.open(dest, tracking);
            } catch (IOException | RuntimeException again) {
                maps.forEach(m -> m.release().run());
                throw again;
            }
        }
        HotStamp stamp = new HotStamp(String.join(",", new TreeMap<>(in.dayStamps()).values()), now, now, now, digest);
        HotEntry fresh = new HotEntry(spec.module(), spec.target(), date, variant, dest, digest, bytes, view, maps, stamp, in.dayStamps());
        fresh.lastUsedMillis = clock.millis();
        fresh.keepFile = on(t);
        if (written == Written.OLDER) {                             // loads came faster than it builds: the newest build is served and the next check builds again
            fresh.keepFile = false;
            audit.accept("hot " + spec.target() + " " + date + ": its data changed during each of " + BUILDS + " builds; the last one, of one version, is served until the next check");
        }
        HotEntry old = null;
        boolean resident = false;
        boolean replaced;
        synchronized (t) {
            replaced = t.spec != spec;
            if (!replaced) {
                Tier pin = t.pins.get(date);                           // read with the swap: a pin or unpin comes before it or finds the new entry
                fresh.pinned = pin != null;
                inSwap.accept("pin read");
                t.leftBehind.remove(dest);                             // a name that is served again is not left behind
                t.onDisk.removeIf(o -> o.file.equals(dest));           // the kept file is this entry's now
                old = t.entries.put(fresh.key(), fresh);               // the one reference swap: new requests see the new entry
                resident = pin == Tier.RESIDENT || old != null && old.tier() == Tier.RESIDENT;   // a rebuilt date keeps its tier
                if (old != null) {
                    old.deletePending = true;
                    fresh.notResident = old.notResident;
                    t.closing.add(old);
                }
            }
        }
        if (replaced) {                                             // declared again while it built: the new builder answers
            unmap(fresh);
            return null;
        }
        inSwap.accept("swapped");
        if (old != null && old.retire()) {
            finish(t, old);
        }
        if (resident) {
            applyTier(t, fresh, Tier.RESIDENT);
        }
        if (old == null) {
            audit.accept("hot " + spec.target() + " " + date + (reused ? " opened " : " built ") + dest.getFileName() + " " + fresh.bytes + " bytes in "
                    + Duration.between(now, clock.instant()).toMillis() + " ms");
        } else {
            HotEntry before = old;
            List<String> changed = new ArrayList<>();
            in.dayStamps().forEach((table, v) -> {
                if (!v.equals(before.dayStamps.get(table))) {
                    changed.add(table);
                }
            });
            audit.accept("hot " + spec.target() + " " + date + " reloaded: " + (changed.isEmpty() ? "inputs changed" : String.join(", ", changed) + " day stamp changed")
                    + " (" + dest.getFileName() + ", " + fresh.bytes + " bytes)");
            HotRefreshed ev = new HotRefreshed(spec.module(), spec.target(), date, stamp, changed);
            for (java.util.function.Consumer<HotRefreshed> l : refreshListeners) {
                try {
                    l.accept(ev);
                } catch (RuntimeException ignored) {
                    // a listener never fails the refresh
                }
            }
        }
        return stamp;
    }

    // ---- tiers

    /** Whether the target is kept hot: the node's switch and its own ({@code drishti.hot.target.<name>.enabled}). */
    boolean on(Target t) {
        return config.enabled() && t.own.enabled().orElse(true);
    }

    private int residentDates(Target t) {
        return t.own.residentDates().orElse(t.spec.residentDates().orElse(config.residentDates()));
    }

    private int windowDates(Target t) {
        return Math.max(t.own.windowDates().orElse(t.spec.windowDates().orElse(config.windowDates())), residentDates(t));
    }

    /**
     * Rolls one target's window over the dates its tables hold: warms what should be hot and is not, moves tiers (the same file, no I/O),
     * and lets dates that left the window go to ON_DISK (clean-up deletes them after the grace). Pins stay.
     */
    public CompletableFuture<Void> roll(String target) {
        Target t = target(target);
        if (!on(t)) {
            return CompletableFuture.completedFuture(null);
        }
        t.rolled = true;
        Optional<Map<LocalDate, Tier>> window = window(t, t.pins);
        if (window.isEmpty()) {
            return CompletableFuture.completedFuture(null);
        }
        Map<LocalDate, Tier> want = window.get();
        t.window = Set.copyOf(want.keySet());
        if (!held.warms(t.spec)) {
            want.keySet().retainAll(t.dates());                           // kept while they are in the window, built by their module alone
        }
        t.wanted = Set.copyOf(want.keySet());
        t.errors.keySet().removeIf(k -> !want.containsKey(k.date()));     // a date that left the window is asked for no more
        t.failedAt.keySet().removeIf(k -> !want.containsKey(k.date()));
        t.lastStart = clock.instant();
        t.lastFinish = null;
        t.inWork = want.keySet().stream().filter(d -> t.get(d, "") == null).findFirst().orElse(null);   // the newest date still to build
        List<CompletableFuture<Void>> work = new ArrayList<>();
        want.forEach((d, tier) -> {                                 // newest first: the plan is ordered so
            List<String> variants = new ArrayList<>(List.of(""));
            t.spec.builder().variants(d).stream().filter(v -> !v.isEmpty()).forEach(variants::add);
            for (String v : variants) {
                HotEntry e = t.get(d, v);
                if (e != null) {
                    applyTier(t, e, tier);
                } else if (!onRequest(t, new Key(d, v)) && aheadHere(t, d) && !failedRecently(t, new Key(d, v))) {
                    work.add(flight(t, new Key(d, v), false).handle((st, ex) -> {
                        HotEntry n = t.get(d, v);
                        if (ex == null && n != null) {
                            applyTier(t, n, tier);
                        }
                        return null;
                    }));
                }
            }
            // a variant built on a first lease follows its date's tier
            t.ofDate(d).forEach(e -> applyTier(t, e, tier));
        });
        for (HotEntry e : new ArrayList<>(t.entries.values())) {
            if (!want.containsKey(e.date) && !e.pinned) {
                retire(t, e, false);
            }
        }
        enforceResidentBudget();
        return CompletableFuture.allOf(work.toArray(new CompletableFuture<?>[0])).whenComplete((v, ex) -> {
            enforceResidentBudget();
            t.inWork = null;
            t.lastFinish = clock.instant();
            audit.accept("hot warm-up " + target + ": " + t.warmed() + " of " + t.wanted.size() + " dates" + (t.lastError() == null ? "" : ", last error: " + t.lastError()));
        });
    }

    /** True unless the target's builder leaves the date to a request here or to another member ({@link com.ash.drishtiplatform.framework.common.support.HotBuildsAhead}). */
    private static boolean aheadHere(Target t, LocalDate d) {
        try {
            return !(t.spec.builder() instanceof com.ash.drishtiplatform.framework.common.support.HotBuildsAhead a) || a.buildsAhead(d);
        } catch (RuntimeException e) {
            return true;                                            // the builder cannot say now: built here, as before it could say
        }
    }

    /** True while a failed build of the key is younger than {@code drishti.hot.warmup.retry-after}: retried later, never in a loop. */
    private boolean failedRecently(Target t, Key k) {
        Instant at = t.failedAt.get(k);
        return at != null && clock.instant().isBefore(at.plus(config.retryAfter()));
    }

    /**
     * The window of a target, newest first, one row per date (Admin, Caches, Hot memory, "the window"; {@code drishti.py hot window}): its wanted tier and
     * its state: {@code built}, {@code building}, {@code failed} (with why, when, and when the warm-up tries again), {@code waiting} (to be built ahead
     * here), {@code on-request} (built when somebody asks here: another member builds it ahead, or the target builds nothing ahead) or {@code cold}
     * (the hot memory is off for it). A pinned date outside the roll is listed too. Empty when the target's dates cannot be told now.
     */
    public Map<String, Object> window(String target) {
        Target t = target(target);
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("target", target);
        out.put("module", t.spec.module());
        out.put("windowDates", windowDates(t));
        out.put("residentDates", residentDates(t));
        out.put("buildsAhead", on(t) && held != null && held.warms(t.spec));
        out.put("retryAfter", config.retryAfter().toString());
        Set<Key> building;
        synchronized (t) {
            building = Set.copyOf(t.flights.keySet());
        }
        Map<LocalDate, Tier> plan = window(t, t.pins).orElse(Map.of());
        List<Map<String, Object>> rows = new ArrayList<>();
        new java.util.TreeMap<>(plan).descendingMap().forEach((d, tier) -> {
            Key k = new Key(d, "");
            Map<String, Object> r = new java.util.LinkedHashMap<>();
            r.put("date", d.toString());
            r.put("tier", tier.name());
            r.put("pinned", t.pins.containsKey(d));
            HotEntry e = t.get(d, "");
            String err = t.errors.get(k);
            if (!on(t)) {
                r.put("state", "cold");
            } else if (building.contains(k)) {
                r.put("state", "building");
            } else if (e != null && (e.state == HotEntry.State.MAPPED || e.state == HotEntry.State.RESIDENT)) {
                r.put("state", "built");
                r.put("bytes", e.bytes);
            } else if (err != null) {
                r.put("state", "failed");
                r.put("reason", err);
                Instant at = t.failedAt.get(k);
                if (at != null) {
                    r.put("failedAt", at.toString());
                    r.put("retryAt", at.plus(config.retryAfter()).toString());
                }
            } else if (held == null || !held.warms(t.spec) || !aheadHere(t, d) || onRequest(t, k)) {
                r.put("state", "on-request");
            } else {
                r.put("state", "waiting");
            }
            rows.add(r);
        });
        out.put("dates", rows);
        return out;
    }

    /** One line when the resident mode is not the first choice: at the start, or at the first refused lock. */
    private void warnOfTheMode() {
        residency.note().ifPresent(n -> LOG.warn("hot memory: resident mode {} until the next start ({})", residency.mode(), n));
    }

    /** A residency the tests put in place of the one the node chose. */
    void residency(PageResidency r) {
        this.residency = r;
    }

    /**
     * MAPPED <-> RESIDENT for one entry. A lock the OS refuses: with {@code resident.mode=auto} the node changes to touch (once, for every entry) and this
     * entry is promoted by touch; with {@code lock} it stays MAPPED and health says why. The change holds a lease, so the pages are there
     * until it is done; an entry that is closing is left as it is.
     */
    void applyTier(Target t, HotEntry e, Tier tier) {
        if (!on(t) || !e.acquire()) {
            return;
        }
        try {
            applyTierHeld(e, tier);
        } finally {
            if (e.release()) {
                finish(t, e);
            }
        }
    }

    private void applyTierHeld(HotEntry e, Tier tier) {
        Refused refused = changeTier(e, tier);
        if (refused != null && config.residentMode().equals("auto") && refused.by().mode().equals("lock")) {
            fallBackToTouch(refused);                                // by this thread, or by another whose lock was refused first
            refused = changeTier(e, tier);
        }
        e.notResident = refused == null ? null : refused.why();
    }

    /** A promotion that did not happen: the residency that refused it, and why. */
    private record Refused(PageResidency by, String why) {
    }

    /** One try with the residency in force: null when done (or nothing to do), else the refusal; the entry is then MAPPED and holds nothing. */
    private Refused changeTier(HotEntry e, Tier tier) {
        tiers.readLock().lock();
        try {
            PageResidency r = residency;
            if (tier == e.tier() || tier == Tier.RESIDENT && r.mode().equals("off")) {
                return null;
            }
            if (tier != Tier.RESIDENT) {
                e.setTier(Tier.MAPPED);
                promoted.remove(e);
                e.mappings.forEach(r::demote);
                return null;
            }
            try {
                for (HotMapping m : e.mappings) {
                    r.promote(m);
                }
            } catch (RuntimeException ex) {
                e.mappings.forEach(r::demote);
                return new Refused(r, ex.getMessage());
            }
            promoted.add(e);                                          // before the state, so the end of the entry always finds it
            if (!e.setTier(Tier.RESIDENT)) {                          // it closed meanwhile: nothing stays held
                promoted.remove(e);
                e.mappings.forEach(r::demote);
            }
            return null;
        } finally {
            tiers.readLock().unlock();
        }
    }

    /**
     * {@code auto}: the OS refused a page lock, so the whole node uses touch until the next start (one mode for every date, not a mix). Every lock taken
     * so far is released; those dates stay RESIDENT, kept by the touch keeper. A second refusal that arrives while this runs finds it done.
     */
    private void fallBackToTouch(Refused refused) {
        tiers.writeLock().lock();
        try {
            if (residency != refused.by()) {
                return;
            }
            PageResidency.Touch touch = new PageResidency.Touch(java.util.Optional.of("lock not used: " + refused.why()));
            for (HotEntry e : promoted) {
                e.mappings.forEach(refused.by()::demote);             // the old lock lets go (touch holds nothing)
                e.mappings.forEach(touch::promote);
            }
            residency = touch;
            warnOfTheMode();
        } finally {
            tiers.writeLock().unlock();
        }
    }

    /** RESIDENT bytes above {@code resident.max-mb} demote the oldest unpinned resident dates to MAPPED. */
    void enforceResidentBudget() {
        long cap = config.residentMaxMb() << 20;
        List<HotEntry> resident = new ArrayList<>();
        targets.values().forEach(t -> t.entries.values().forEach(e -> {
            if (e.state == HotEntry.State.RESIDENT) {
                resident.add(e);
            }
        }));
        long used = resident.stream().mapToLong(e -> e.bytes).sum();
        resident.sort(Comparator.comparing((HotEntry e) -> e.date));          // oldest first
        for (HotEntry e : resident) {
            if (used <= cap) {
                break;
            }
            if (!e.pinned) {
                applyTier(target(e.target), e, Tier.MAPPED);
                used -= e.bytes;
                e.notResident = "resident bytes above resident.max-mb (" + config.residentMaxMb() + " MB): " + e.target + " " + e.date + " is MAPPED";
            }
        }
    }

    /** The keeper tick (touch mode): re-reads the pages of every RESIDENT entry; the server's one scheduler calls it every {@code resident.retouch}. */
    public void retouch() {
        for (Target t : targets.values()) {
            for (HotEntry e : t.entries.values()) {
                if (e.state == HotEntry.State.RESIDENT && e.acquire()) {
                    try {
                        e.mappings.forEach(residency::retouch);
                    } finally {
                        if (e.release()) {
                            finish(t, e);
                        }
                    }
                }
            }
        }
        lastRetouch = clock.instant();
    }

    private void buildTo(HotBuilder b, HotInputs in, String digest, Path dest) throws IOException {
        Path part = paths.newPart();
        activeParts.add(part.toAbsolutePath().normalize());
        try {
            if (b instanceof com.ash.drishtiplatform.framework.common.support.HotOneSnapshot one) {
                one.build(in, digest, part);                  // the file named by the digest is built from those inputs, or not at all
            } else {
                b.build(in, part);
            }
            try (FileChannel ch = FileChannel.open(part, StandardOpenOption.WRITE)) {
                ch.force(true);
            }
            paths.publish(part, dest);
        } catch (IOException | RuntimeException e) {
            deleteQuietly(part);
            throw e;
        } finally {
            activeParts.remove(part.toAbsolutePath().normalize());
        }
    }

    private static boolean noSpace(IOException e) {
        String m = String.valueOf(e.getMessage()).toLowerCase(java.util.Locale.ROOT);
        return m.contains("no space left") || m.contains("not enough space") || m.contains("disk full");
    }

    /** Calls {@code l} after every rebuild caused by changed inputs (the {@code hot.refreshed} event). */
    public void onRefreshed(java.util.function.Consumer<HotRefreshed> l) {
        refreshListeners.add(l);
    }

    // ---- freshness

    /** True for a file only the request that opens it can check or build. */
    private static boolean onRequest(Target t, Key k) {
        return t.spec.builder() instanceof com.ash.drishtiplatform.framework.common.support.HotOnRequest r && r.onRequest(k.date(), k.variant());
    }

    /**
     * One freshness pass over one target (every {@code freshness.interval} and on load events): ask the ONE version watcher for the day stamps
     * of each hot entry's inputs. Unchanged: {@code checkedAt} moves. Changed: only that (target, date) is rebuilt and swapped. The store cannot
     * be reached: the entry keeps serving and the target is marked "unchecked since"; health says DEGRADED after two missed intervals.
     */
    public void check(String target) {
        Target t = target(target);
        Instant now = clock.instant();
        String failure = null;
        java.util.Set<Key> asked = new java.util.LinkedHashSet<>();
        synchronized (t) {
            t.entries.values().stream().filter(e -> e.state == HotEntry.State.MAPPED || e.state == HotEntry.State.RESIDENT).forEach(e -> asked.add(e.key()));
            asked.addAll(t.flights.keySet());                       // a date on its first build has no entry yet: the change may be newer than what it read
        }
        for (Key k : asked.stream().sorted(Comparator.comparing(Key::date).reversed().thenComparing(Key::variant)).toList()) {     // newest first
            if (onRequest(t, k)) {
                continue;                                           // nobody but its request knows its inputs: that request checks it
            }
            try {
                String digest = t.spec.builder().inputsDigest(inputs.inputs(t.spec, k.date(), k.variant()));
                HotEntry e = t.entries.get(k);
                if (e != null && digest.equals(e.digest)) {
                    refreshStamp(e, now);
                    t.errors.remove(k);                              // what is served is what the inputs are: an earlier failed build no longer matters
                } else {
                    // single flight; only this date and variant. The build it joins may have read the inputs before this change: then once more
                    flight(t, k, false).thenAccept(st -> {
                        if (!st.inputsDigest().equals(digest)) {
                            flight(t, k, false);
                        }
                    });
                }
            } catch (IOException | RuntimeException ex) {
                failure = ex.getMessage() == null ? ex.toString() : ex.getMessage();
            }
        }
        if (failure == null) {
            t.uncheckedSince = null;
            t.checkError = null;
        } else {
            if (t.uncheckedSince == null) {
                t.uncheckedSince = now;
            }
            t.checkError = failure;
        }
    }

    /** Every target (the interval tick). */
    public void checkAll() {
        lastCheck = clock.instant();
        if (config.enabled()) {
            for (Target t : targets.values().stream().filter(this::on).toList()) {
                check(t.spec.target());
                if (t.rolled && window(t, t.pins).filter(w -> !w.keySet().equals(t.window)).isPresent()) {
                    toRoll.accept(t.spec.target());               // a newer date came with no load signal, or a date is gone
                }
            }
        }
        lastChecked = clock.instant();
    }

    /** The last pass over every target that came to its end (the start of the service before the first one). */
    private volatile Instant lastChecked;

    /** How long no pass may end before the checking counts as stopped: two intervals, and never less than a few ticks of the clock. */
    private Duration checkingStoppedAfter() {
        Duration two = config.freshnessInterval().multipliedBy(2);
        return two.compareTo(Duration.ofMinutes(2)) < 0 ? Duration.ofMinutes(2) : two;
    }

    /** Moves {@code checkedAt}; the digest, data and file stay. */
    HotStamp refreshStamp(HotEntry e, Instant now) {
        HotStamp o = e.stamp;
        HotStamp s = new HotStamp(o.asOf(), o.asOfCommitted(), o.refreshedAt(), now, o.inputsDigest());
        e.stamp = s;
        return s;
    }

    /** An entry leaves the window: it unmaps now when unleased, else on its last release. */
    private void retire(Target t, HotEntry e, boolean deleteFile) {
        if (t.leave(e, deleteFile) && e.retire()) {
            finish(t, e);
        }
    }

    /** What became of a file: deleted (with its bytes), kept (a build or an entry owns it) or still there because the file system refused (with why). */
    record Freed(boolean deleted, long bytes, Exception failure) {
        static final Freed KEPT = new Freed(false, 0, null);
    }

    /** True once this memory is closed: its folder is, or will be, another's, so nothing is built or deleted in it any more. */
    private volatile boolean closed;

    boolean closed() {
        return closed;
    }

    /** The end: dates that are leased stay readable until their readers leave, but no file is built or deleted from here on. Returns when no delete is running. */
    void close() {
        closed = true;
        for (Target t : targets.values()) {
            synchronized (t) {
                t.closed = true;                                // passed only when a delete that had begun is done; the next one finds it closed
            }
        }
    }

    /**
     * The one delete of a {@code .hot} file: only when no claim and no entry of the target names it. The caller holds the target's monitor and has taken
     * its own entry out of the sets, so the question and the delete are one step. A delete that fails is remembered ({@link Target#leftBehind}) for the sweep.
     */
    Freed deleteFile(Target t, Path file) {
        if (!Thread.holdsLock(t)) {
            throw new IllegalStateException("a hot file is deleted under its target's monitor");
        }
        if (t.closed) {
            return Freed.KEPT;
        }
        if (t.claims.contains(file) || t.names(file)) {
            return Freed.KEPT;
        }
        try {
            long bytes = paths.delete(file);
            t.leftBehind.remove(file);
            return new Freed(true, bytes, null);
        } catch (IOException | RuntimeException ex) {
            t.leftBehind.put(file, ex.toString());
            return new Freed(false, 0, ex);
        }
    }

    /** A clean-up step that failed: logged and counted, never thrown into the request or the build that happened to run it. The sweep tries again. */
    private void cleanupFailed(String what, Exception ex) {
        cleanupFailures.incrementAndGet();
        LOG.warn("hot memory: {} failed, the next clean-up tries again: {}", what, ex.toString());
    }

    /** Clean-up steps that failed since the start. */
    long cleanupFailures() {
        return cleanupFailures.get();
    }

    /** The files of a target whose delete failed and that are still there, with the first reason; empty when the sweep has removed them. */
    private static Optional<String> leftBehind(Target t) {
        t.leftBehind.keySet().removeIf(f -> !Files.exists(f));
        return t.leftBehind.entrySet().stream().min(Map.Entry.comparingByKey())
                .map(f -> t.leftBehind.size() + " replaced files could not be deleted and take disk space (" + f.getValue() + "); the clean-up tries again");
    }

    /** Ends an entry's mapping: its pages are let go with it, so a later change of the residency leaves them alone. */
    void unmap(HotEntry e) {
        tiers.readLock().lock();                             // never while the residency changes and walks the promoted entries
        try {
            promoted.remove(e);
            e.unmap();
        } finally {
            tiers.readLock().unlock();
        }
    }

    /** The end of an entry nobody leases, in a reader's close, a build or a roll: none of them fails because of it. */
    void finish(Target t, HotEntry e) {
        Freed f = end(t, e);
        if (f.deleted()) {
            audit.accept("hot file deleted after its last lease: " + paths.root().relativize(e.file) + " (" + f.bytes() + " bytes)");
        } else if (f.failure() != null) {
            cleanupFailed("deleting " + e.file, f.failure());
        } else if (e.state == HotEntry.State.DELETED) {
            audit.accept("hot file kept after its last lease (another entry uses the same file): " + paths.root().relativize(e.file));
        }
    }

    /**
     * Unmaps a closing entry nobody leases, then gives its file up in one step: deleted when that was asked and nobody else names it, else kept on disk
     * for the grace, else (another entry has the same file) left to that entry.
     */
    Freed end(Target t, HotEntry e) {
        try {
            unmap(e);                                       // it is still closing: nobody deletes the file under the unmapping
        } catch (RuntimeException ex) {
            cleanupFailed("unmapping " + e.target + " " + e.date, ex);
        }
        Freed f = Freed.KEPT;
        synchronized (t) {
            t.closing.remove(e);
            if (e.deletePending || !e.keepFile) {
                f = deleteFile(t, e.file);
                e.state = f.failure() == null ? HotEntry.State.DELETED : HotEntry.State.ON_DISK;
            } else if (t.names(e.file)) {
                e.state = HotEntry.State.DELETED;
            } else {
                t.onDisk.add(e);
            }
        }
        if (f.deleted()) {
            try {
                paths.removeEmptyParents(e.file);           // its own folders only: a reader never walks the hot folder
            } catch (IOException | RuntimeException ex) {
                cleanupFailed("removing the empty folders of " + e.file, ex);
            }
        }
        return f;
    }

    /** The file name carries the whole digest (as its SHA-256), so a file is reused only for exactly the same digest. */
    private static String fullDigestName(String digest) {
        return com.ash.drishtiplatform.tools.codec.Hashes.sha256Hex(digest);
    }

    private static String safe(String s) {
        String r = s.replaceAll("[^A-Za-z0-9]", "");
        return r.length() > 16 ? r.substring(0, 16) : r.isEmpty() ? "x" : r;
    }

    private void deleteQuietly(Path p) {
        try {
            paths.delete(p);
        } catch (IOException ignored) {
            // a temporary file that is already gone
        }
    }

    // ---- admin

    @Override
    public void pin(String target, LocalDate date, Tier tier) {
        if (tier == Tier.COLD) {
            throw new IllegalArgumentException("a pin is RESIDENT or MAPPED");
        }
        Target t = target(target);
        List<HotEntry> now;
        synchronized (t) {
            t.pins.put(date, tier);
            now = t.ofDate(date);                           // the variants of a date move together
            now.forEach(e -> e.pinned = true);
        }
        now.forEach(e -> applyTier(t, e, tier));
        audit.accept("hot " + target + " " + date + " pinned " + tier);
    }

    @Override
    public void unpin(String target, LocalDate date) {
        Target t = target(target);
        synchronized (t) {
            t.pins.remove(date);
            t.all().stream().filter(e -> e.date.equals(date)).forEach(e -> e.pinned = false);
        }
        audit.accept("hot " + target + " " + date + " unpinned");
    }

    @Override
    public ScheduleId schedule(String target, LocalDate date, Tier tier, Instant at) {
        target(target);
        ScheduleId id = new ScheduleId("S-" + ids.incrementAndGet());
        schedules.put(id.id(), new Schedule(id, target, date, tier, at));
        audit.accept("hot " + target + " " + date + " scheduled " + tier + " at " + at);
        return id;
    }

    @Override
    public List<ScheduleId> schedules() {
        return schedules.values().stream().sorted(java.util.Comparator.comparing(Schedule::at)).map(Schedule::id).toList();
    }

    /** Runs the schedules that are due (the server one scheduler calls this; there is no second timer). */
    public void tick() {
        Instant now = clock.instant();
        dropUnread(now.minus(UNREAD_WHEN_OFF));
        if (config.enabled() && !config.freshnessInterval().isZero() && Duration.between(lastCheck, now).compareTo(config.freshnessInterval()) >= 0) {
            checkAll();
        }
        if (!config.cleanupInterval().isZero() && Duration.between(lastSweep, now).compareTo(config.cleanupInterval()) >= 0) {
            sweep();
        }
        for (Schedule s : new ArrayList<>(schedules.values())) {
            if (!s.at().isAfter(now) && schedules.remove(s.id().id()) != null) {
                warm(s.target(), s.date()).thenRun(() -> pin(s.target(), s.date(), s.tier()));
            }
        }
    }

    /** Switched off, a book goes with its last reader; one that was asked for and never opened goes here. */
    private void dropUnread(Instant before) {
        for (Target t : targets.values().stream().filter(x -> !on(x)).toList()) {
            for (HotEntry e : new ArrayList<>(t.entries.values())) {
                if (e.leases() == 0 && e.lastUsedMillis < before.toEpochMilli()) {
                    retire(t, e, true);                            // a reader that comes now builds it again
                }
            }
        }
    }

    @Override
    public DeleteResult delete(HotFilter f) {
        int deleted = 0;
        int marked = 0;
        long bytes = 0;
        List<String> refused = new ArrayList<>();
        for (Target t : targets.values()) {
            if (f.module().isPresent() && !f.module().get().equals(t.spec.module()) || f.target().isPresent() && !f.target().get().equals(t.spec.target())) {
                continue;
            }
            java.util.function.Predicate<HotEntry> asked = e -> (f.date().isEmpty() || f.date().get().equals(e.date))
                    && (f.variant().isEmpty() || f.variant().get().equals(e.variant));
            List<HotEntry> hit;
            synchronized (t) {
                hit = t.entries.values().stream().filter(asked).toList();
                if (f.variant().isEmpty()) {
                    hit.forEach(e -> t.pins.remove(e.date));
                }
                for (HotEntry e : t.closing) {                    // left the window or replaced, still read: its file goes with the last lease, not with the grace
                    if (asked.test(e) && !e.deletePending) {
                        e.deletePending = true;
                        marked++;
                    }
                }
                for (HotEntry e : t.onDisk.stream().filter(asked).toList()) {
                    if (t.claims.contains(e.file)) {
                        refused.add(inUseNow(e));
                        continue;
                    }
                    t.onDisk.remove(e);
                    Freed r = deleteFile(t, e.file);
                    bytes += r.bytes();
                    if (r.deleted()) {
                        e.state = HotEntry.State.DELETED;
                        deleted++;
                    } else {
                        refused.add(r.failure() == null ? inUseNow(e) : String.valueOf(r.failure().getMessage()));
                    }
                }
            }
            for (HotEntry e : hit) {
                if (!t.leave(e, true)) {
                    continue;                                     // replaced or rolled out meanwhile
                }
                if (!e.retire()) {                                // a reader holds it: its file goes with the last lease
                    marked++;
                    continue;
                }
                Freed r = end(t, e);
                bytes += r.bytes();
                if (r.deleted()) {
                    deleted++;
                } else {
                    refused.add(r.failure() == null ? inUseNow(e) : String.valueOf(r.failure().getMessage()));
                }
            }
        }
        try {
            paths.removeEmptyFolders();
        } catch (IOException ex) {
            cleanupFailed("removing empty folders", ex);
        }
        audit.accept("hot delete " + f + ": " + deleted + " removed, " + marked + " marked, " + bytes + " bytes, " + refused.size() + " refused");
        return new DeleteResult(deleted, marked, bytes, refused);
    }

    private String inUseNow(HotEntry e) {
        return paths.root().relativize(e.file) + " is kept: the date was asked again and uses the same file";
    }

    @Override
    public HotStatus status(HotFilter f) {
        List<HotStatus.Entry> out = new ArrayList<>();
        List<HotStatus.Target> ts = new ArrayList<>();
        long res = 0;
        long map = 0;
        long disk = 0;
        Set<Path> counted = new java.util.HashSet<>();            // a file two entries name (one closing, one current) is on disk once
        for (Target t : targets.values()) {
            if (f.module().isPresent() && !f.module().get().equals(t.spec.module()) || f.target().isPresent() && !f.target().get().equals(t.spec.target())) {
                continue;
            }
            for (HotEntry e : t.all()) {                          // CLOSING ones too: retired but still leased, their files are live
                if (f.date().isPresent() && !f.date().get().equals(e.date) || f.variant().isPresent() && !f.variant().get().equals(e.variant)) {
                    continue;
                }
                List<com.ash.drishtiplatform.api.hot.HotScope.Reader> rs = com.ash.drishtiplatform.api.hot.HotScope.readers(e.view);
                out.add(new HotStatus.Entry(e.module, e.target, e.date, e.variant, e.state.name(), e.tier(), e.pinned, e.bytes, e.leases(), e.deletePending,
                        e.stamp, paths.root().relativize(e.file).toString().replace('\\', '/'), rs.size(), rs.isEmpty() ? "" : rs.get(0).scope(),
                        rs.isEmpty() ? 0 : Math.max(0, Duration.between(rs.get(0).since(), clock.instant()).toMillis())));
                disk += counted.add(e.file) ? e.bytes : 0;
                if (e.state == HotEntry.State.RESIDENT) {
                    res += e.bytes;
                } else if (e.state == HotEntry.State.MAPPED) {
                    map += e.bytes;
                }
            }
            ts.add(new HotStatus.Target(t.spec.module(), t.spec.target(), t.warmed(), t.wanted.size(), java.util.Optional.ofNullable(t.inWork),
                    java.util.Optional.ofNullable(t.lastStart), java.util.Optional.ofNullable(t.lastFinish), java.util.Optional.ofNullable(withColdNotes(t, t.lastError()))));
        }
        out.sort(java.util.Comparator.comparing(HotStatus.Entry::target).thenComparing(HotStatus.Entry::date, java.util.Comparator.reverseOrder()));
        PageResidency mode = residency;
        return new HotStatus(mode.mode(), out, ts, res, map, disk, mode.note());
    }

    /** Arrow maps memory only when {@code java.nio} is open to the unnamed module; a probe the tests replace. */
    private volatile java.util.function.BooleanSupplier arrowOpen = () -> Object.class.getModule().isOpen("java.nio", HotMemoryService.class.getModule());

    /** The reads with no reader scope, counted for the whole JVM; a probe the tests replace. */
    private volatile java.util.function.LongSupplier unscopedReads = com.ash.drishtiplatform.api.hot.HotScope::unscopedReads;

    void unscopedProbe(java.util.function.LongSupplier p) {
        this.unscopedReads = p;
    }

    void arrowProbe(java.util.function.BooleanSupplier p) {
        this.arrowOpen = p;
    }

    /** The reason hot reads silently go cold without the JVM option, in words (H7 finding 5). */
    static final String ARROW_REASON = "java.base/java.nio is not open to Arrow: start the JVM with --add-opens=java.base/java.nio=ALL-UNNAMED "
            + "(bin/ launchers and images carry it); until then the hot memory cannot map its files and every read is COLD";

    /** What is wrong (empty when well); a note on the resident mode is no problem and is never here, so no connector or module reports it as its own. */
    @Override
    public List<String> problems() {
        return state().problems();
    }

    /** What the open entries of a target read cold (a column over one mapping), one line per date: never silent (H7). */
    private static List<String> coldNotes(Target t) {
        return coldNotes(t, limit -> true);
    }

    /** Those whose {@code limit} (no setting and no more memory changes it, {@link com.ash.drishtiplatform.framework.common.support.HotSizeLimits}) is wanted. */
    private static List<String> coldNotes(Target t, java.util.function.Predicate<Boolean> limit) {
        List<String> out = new ArrayList<>();
        for (HotEntry e : t.entries.values()) {
            List<String> limits = e.view instanceof com.ash.drishtiplatform.framework.common.support.HotSizeLimits v ? v.sizeLimits() : List.of();
            for (String n : e.view.coldNotes()) {
                if (limit.test(limits.contains(n))) {
                    out.add(e.date + ": " + n);
                }
            }
        }
        java.util.Collections.sort(out);
        return out;
    }

    private static String withColdNotes(Target t, String lastError) {
        List<String> notes = coldNotes(t);
        if (notes.isEmpty()) {
            return lastError;
        }
        return (lastError == null ? "" : lastError + "; ") + String.join("; ", notes);
    }

    /** The level with what is wrong ({@code problems}: none when UP) and what is only worth knowing ({@code notes}). */
    private record State(HotHealth.Level level, List<String> problems, List<String> notes) {
    }

    /** UP with the notes, or DEGRADED / DOWN with the problems first and the notes after them. */
    @Override
    public HotHealth health() {
        State s = state();
        List<String> reasons = new ArrayList<>(s.problems());
        reasons.addAll(s.notes());
        return new HotHealth(s.level(), reasons, clock.instant());
    }

    /** The one place that says how the hot memory is. */
    private State state() {
        List<String> problems = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        HotHealth.Level level = HotHealth.Level.UP;
        if (!config.enabled()) {
            notes.add("hot memory is switched off (drishti.hot.enabled=false): every read is COLD, and a module's own book is dropped when its last reader leaves");
        }
        if (!Files.isWritable(paths.root())) {
            return new State(HotHealth.Level.DOWN, List.of("the hot folder " + paths.root() + " is not writable: reads go COLD"), List.of());
        }
        if (config.enabled() && !arrowOpen.getAsBoolean()) {
            level = HotHealth.Level.DEGRADED;
            problems.add(ARROW_REASON);
        }
        PageResidency mode = residency;
        if (mode.note().isPresent()) {                       // auto uses touch because the lock cannot be used: every answer is as right, so a note
            notes.add("resident mode " + mode.mode() + " (" + mode.note().get() + ")");
        }
        List<String> notResident = targets.values().stream().flatMap(t -> t.entries.values().stream()).sorted(Comparator.comparing((HotEntry e) -> e.date))
                .map(e -> e.notResident).filter(java.util.Objects::nonNull).toList();
        if (!notResident.isEmpty()) {
            level = HotHealth.Level.DEGRADED;
            problems.add("resident mode " + mode.mode() + " (" + notResident.get(0) + ")" + (notResident.size() == 1 ? "" : " and " + (notResident.size() - 1) + " more"));
        }
        if (config.enabled() && !config.freshnessInterval().isZero() && Duration.between(lastChecked, clock.instant()).compareTo(checkingStoppedAfter()) >= 0) {
            level = HotHealth.Level.DEGRADED;
            problems.add("no freshness check has ended since " + lastChecked + " (drishti.hot.freshness.interval is " + config.freshnessInterval().toSeconds()
                    + " s): the hot dates may be older than the lake");
        }
        long unscoped = unscopedReads.getAsLong();
        if (unscoped > 0) {
            level = HotHealth.Level.DEGRADED;
            problems.add(unscoped + " hot reads with no reader scope (drishti.hot.unscoped-reads; the server log names each call site): such a "
                    + "reader is not counted, so its book may be released under it");
        }
        for (Target t : targets.values()) {
            String failed = t.lastError();
            if (failed != null) {
                level = HotHealth.Level.DEGRADED;
                int warm = t.warmed();
                int wanted = t.wanted.size();
                problems.add(t.spec.target() + ": " + (t.lastFinish != null && warm < wanted ? warm + " of " + wanted + " dates warm; " : "") + failed);
            }
            for (String note : coldNotes(t, limit -> !limit)) {
                level = HotHealth.Level.DEGRADED;
                problems.add(t.spec.target() + ": " + note);
            }
            for (String note : coldNotes(t, limit -> limit)) {           // nobody can change it: a warning that never ends would hide the real ones
                notes.add(t.spec.target() + ": " + note);
            }
            Optional<String> behind = leftBehind(t);
            if (behind.isPresent()) {
                level = HotHealth.Level.DEGRADED;
                problems.add(t.spec.target() + ": " + behind.get());
            }
            Instant since = t.uncheckedSince;
            if (since != null && !config.freshnessInterval().isZero()
                    && Duration.between(since, clock.instant()).compareTo(config.freshnessInterval().multipliedBy(2)) >= 0) {
                level = HotHealth.Level.DEGRADED;
                problems.add(t.spec.target() + " unchecked since " + since + " (" + t.checkError + ")");
            }
        }
        return new State(level, problems, notes);
    }

    /** A request's hold of one entry. */
    private static final class Lease implements HotLease {
        private final HotMemoryService svc;
        private final Target target;
        private final HotEntry entry;
        private boolean closed;

        Lease(HotMemoryService svc, Target target, HotEntry entry) {
            this.svc = svc;
            this.target = target;
            this.entry = entry;
        }

        @Override
        public HotStamp stamp() {
            return entry.stamp;
        }

        @Override
        public Tier tier() {
            return entry.tier();
        }

        @Override
        public <V extends HotView> V view(Class<V> type) {
            if (closed) {
                throw new IllegalStateException("the lease is closed");
            }
            return type.cast(entry.view);
        }

        @Override
        public synchronized void close() {
            if (!closed) {
                closed = true;
                if (entry.release()) {
                    svc.finish(target, entry);
                } else if (!svc.on(target) && entry.leases() == 0) {
                    svc.retire(target, entry, true);          // switched off: a module's book lives as long as it is open, then its file goes
                }
            }
        }
    }
}
