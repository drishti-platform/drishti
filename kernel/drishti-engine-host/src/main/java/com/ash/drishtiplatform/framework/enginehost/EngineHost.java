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

import com.ash.drishtiplatform.api.engine.Descriptor;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineException.Kind;
import com.ash.drishtiplatform.api.engine.host.AnswerCache;
import com.ash.drishtiplatform.api.engine.host.AnswerSpill;
import com.ash.drishtiplatform.api.engine.host.EngineFile;
import com.ash.drishtiplatform.api.engine.host.EngineJar;
import com.ash.drishtiplatform.api.engine.host.EngineLib;
import com.ash.drishtiplatform.api.engine.host.EngineTemplate;
import com.ash.drishtiplatform.api.engine.host.HealthBoard;
import com.ash.drishtiplatform.api.engine.host.KeptImages;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The engines of this node (ENGINES_IN_DRISHTI.md, the minimal host): at start the engine lib folder is read once
 * with {@code engine-host}'s {@link EngineLib} (a class loader per JAR, discovery by {@code ServiceLoader}, the version and licence checks),
 * each engine file of {@code config/engines} read strictly, every engine put in exactly one state with its words, and those switched on
 * started. No state of any engine stops the server, a module, a pack or another engine. Health and stats are polled onto a
 * {@link HealthBoard} (pages and metrics read memory, never an engine); the packs that use an engine are degraded while it is not serving.
 * Adding, replacing or removing a JAR takes effect at the next start (17.7); the switch, a restart of an engine and the lifecycle
 * transitions work live.
 */
public final class EngineHost implements AutoCloseable {

    /**
     * Guards the host's own maps while they are built at the start and torn down at the end, never an engine's code (review D2): the
     * engines start on threads of their own after it is released, and a transition finds its engine without it (a ReentrantLock:
     * synchronized would pin a virtual thread).
     */
    private final java.util.concurrent.locks.ReentrantLock lock = new java.util.concurrent.locks.ReentrantLock();

    private static final Logger LOG = LoggerFactory.getLogger(EngineHost.class);

    /**
     * One {@code schedule} trigger of a running engine as the node's scheduler takes it: the engine, its place among the engine file's
     * schedule triggers (1, 2, ...), its asks, and either {@code every} (elapsed, measured from fire to fire) or a {@code cron} line read in
     * {@code zone} (the trigger's, else UTC: always given).
     */
    public record ScheduledTrigger(String engine, int index, List<String> asks, Duration every, String cron, java.time.ZoneId zone) {
        public ScheduledTrigger {
            asks = List.copyOf(asks);
        }
    }

    /** One fire of a schedule trigger, run to its end: null when its asks ran, else why nothing ran, in words. */
    @FunctionalInterface
    public interface ScheduledFire {
        String fire() throws EngineException;
    }

    /**
     * Where the engines' {@code schedule} triggers run: the node's scheduler (the server: Drishti Jobs, a job per trigger on every node that
     * runs the engine). Null: the triggers do not fire.
     */
    public interface ScheduleTriggers {
        /** Starts firing one trigger of a running engine. */
        void add(ScheduledTrigger trigger, ScheduledFire fire);

        /** Stops every trigger of the engine (it was shut down or replaced). */
        void remove(String engine);

        /** The engine's triggers that fire now. */
        int count(String engine);
    }

    /** The ports a host is built with. */
    public record Ports(KindData data, KindContracts contracts, PackUses uses, WhereCompiler wheres, Outputs outputs, HostedEngine.Auditor audit,
            Set<String> visibilityRules, Function<String, String> placeholders, Predicate<String> inTreeEngine, ScheduleTriggers triggers,
            java.util.function.BiPredicate<String, Boolean> switchedOn, com.ash.drishtiplatform.api.engine.host.process.Supervisor supervisor) {

        /** Without a supervisor: an engine is offered no workers. */
        public Ports(KindData data, KindContracts contracts, PackUses uses, WhereCompiler wheres, Outputs outputs, HostedEngine.Auditor audit,
                Set<String> visibilityRules, Function<String, String> placeholders, Predicate<String> inTreeEngine, ScheduleTriggers triggers,
                java.util.function.BiPredicate<String, Boolean> switchedOn) {
            this(data, contracts, uses, wheres, outputs, audit, visibilityRules, placeholders, inTreeEngine, triggers, switchedOn, null);
        }

        /** Without a ledger: the engine file's switch decides. */
        public Ports(KindData data, KindContracts contracts, PackUses uses, WhereCompiler wheres, Outputs outputs, HostedEngine.Auditor audit,
                Set<String> visibilityRules, Function<String, String> placeholders, Predicate<String> inTreeEngine, ScheduleTriggers triggers) {
            this(data, contracts, uses, wheres, outputs, audit, visibilityRules, placeholders, inTreeEngine, triggers, (id, file) -> file);
        }
    }

    private final EngineHostSettings settings;
    private final ClassLoader platform;
    private final Ports ports;
    private final HealthBoard board = new HealthBoard();
    /** Every engine of this node, by id in name order: built once at the start, read without a lock (never changed after). */
    private volatile Map<String, HostedEngine> engines = Map.of();
    private final Map<String, String> fileProblems = new TreeMap<>();
    private final List<String> packNotes = new ArrayList<>();
    private final List<ScheduledFuture<?>> timers = new ArrayList<>();
    private volatile EngineLibs lib;
    /**
     * The engines the modules ship: what is on now, and one {@link EngineLibs} for each source (a module's engine JARs, its Python engines), read
     * through the same scan and the same checks as {@code lib/engines}: no second loader. Changed under {@link #lock} only.
     */
    private volatile java.util.function.Supplier<List<ShippedEngines>> moduleEngines = List::of;
    private volatile com.ash.drishtiplatform.api.engine.host.PythonEngines.Maker pythonMaker;
    /** Every engine the modules ship, by id, an id two modules ship blocked. */
    private volatile Map<String, EngineLib.Entry> moduleEntries = Map.of();
    private final Map<String, EngineLibs> moduleLibs = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile FileLicence licence;
    private ScheduledExecutorService scheduler;
    /** The one watchdog of the host's engines (MK-2): ticked every 250 ms by the watch scheduler; no thread of its own. */
    private final com.ash.drishtiplatform.api.engine.host.Watchdog watchdog = new com.ash.drishtiplatform.api.engine.host.Watchdog();

    /**
     * The engines' answer caches (specification 13 rule 6; heap review item 8): one an engine, so one engine's many answers never evict
     * another's; together at most {@link #answersMaximum}, split by the engines' floors (an engine switched off keeps a share of zero).
     */
    private final Map<String, AnswerCache> answerCaches = new java.util.concurrent.ConcurrentHashMap<>();
    /** The engines' answer files, one {@link AnswerSpill} an engine ({@code <data>/engines/<id>/answers}); empty when spilling is off. */
    private final Map<String, AnswerSpill> answerSpills = new java.util.concurrent.ConcurrentHashMap<>();
    /** The answers' bytes together ({@code drishti.engine-lib.answers-mb}, then the memory budget's {@code engine.answers} share); 0: off. */
    private volatile long answersMaximum;

    /**
     * The engines pool (design S2, section 4): one a host, heap x (squeeze-at - cache share - in-flight share), resolved by the server
     * ({@link #memory}); each engine's budget is a slice of it: a floor of its own and a loan from the pool's room up to its ceiling.
     */
    private final com.ash.drishtiplatform.api.engine.host.BudgetPool pool;
    /** The heap the slices' shares are fractions of (the server's one read, {@code KernelMemory}). */
    private volatile long heapBytes;

    /** The share of the heap an engine whose file names neither {@code limits.memory-share} nor {@code limits.memory-mb} takes as its floor. */
    public static final double DEFAULT_SHARE = 0.02;
    /** The engines pool before the server resolves it: a quarter of the heap (a host built without a server: tests, the command line). */
    static final double DEFAULT_POOL_SHARE = 0.25;

    /**
     * @param platform the loader of the platform classes the engines share (engine-api, tools, Lake, Rachana): the server's own
     */
    /** Reason lines every hosted engine's health carries besides its own (the linear-algebra binding when it fell back to Java). */
    public void hostNotes(java.util.function.Supplier<List<String>> notes) {
        hostNotes = notes;
        for (HostedEngine h : engines.values()) {
            h.hostNotes(notes);
        }
    }

    /** Where every hosted engine's answer findings go (the server's data quality); set once by the host. */
    public void findings(java.util.function.Consumer<List<com.ash.drishtiplatform.api.engine.Finding>> sink) {
        findings = sink;
        for (HostedEngine h : engines.values()) {
            h.findings(sink);
        }
    }

    private volatile java.util.function.Consumer<List<com.ash.drishtiplatform.api.engine.Finding>> findings;

    /** Level 2 of the memory governor over every engine, the one furthest over its floor first; answers the bytes given back. */
    public long yieldIdle(long bytes) {
        long gave = 0;
        List<HostedEngine> order = new java.util.ArrayList<>(engines.values());
        order.sort(java.util.Comparator.comparingLong(HostedEngine::overFloor).reversed());
        for (HostedEngine e : order) {
            if (gave >= bytes) {
                break;
            }
            gave += e.yieldIdle(bytes - gave);
        }
        if (gave > 0) {
            LOG.info("engines: memory governor: {} MB of idle sessions closed", gave >> 20);
        }
        return gave;
    }

    /** Level 3: no engine opens a further session for {@code howLong}. */
    public void refuseOpens(java.time.Duration howLong) {
        engines.values().forEach(e -> e.refuseOpens(howLong));
    }

    /**
     * Level 4: cancels the one running call that has allocated most, in the engine furthest over its floor (engines that run nothing are
     * passed over); its caller gets {@code ENG-5002} with the megabytes. Answers "engine, N MB", or null when no call runs.
     */
    public String cancelHeaviest() {
        HostedEngine pick = null;
        for (HostedEngine e : engines.values()) {
            if (e.heaviestBytes() <= 0 && e.allocRunning() == 0) {
                continue;
            }
            if (pick == null || e.overFloor() > pick.overFloor() || e.overFloor() == pick.overFloor() && e.heaviestBytes() > pick.heaviestBytes()) {
                pick = e;
            }
        }
        String c = pick == null ? null : pick.cancelHeaviest();
        return c == null ? null : pick.id() + ", " + c;
    }

    /**
     * Gives every engine's instance table files ({@link TableFileWiring}: Arrow buffers from {@code allocators}, the calls' reservations on a
     * direct-memory budget of {@code totalBytes}); before the first start. Without it an engine's {@code tableFiles()} is {@code NONE}.
     */
    public void tableFiles(com.ash.drishtiplatform.api.engine.host.arrow.ArrowTableFiles.Allocators allocators, long totalBytes) {
        this.tableFiles = new TableFileWiring(allocators, totalBytes);
    }

    private volatile TableFileWiring tableFiles;

    /**
     * Gives every engine instance the function catalogue as that engine sees it (engine API 0.1.6, {@code context.functions()}); before the
     * first start. Without it an engine's {@code functions()} is {@code Functions.NONE}.
     */
    public void functions(java.util.function.Function<HostedEngine, com.ash.drishtiplatform.api.engine.Functions> forEngine) {
        this.functions = forEngine;
    }

    private volatile java.util.function.Function<HostedEngine, com.ash.drishtiplatform.api.engine.Functions> functions;

    /**
     * Gives every engine instance the host's frames as that engine sees them (engine API 0.1.11, {@code context.frames()}); before the first
     * start. Without it an engine's {@code frames()} is {@code Frames.NONE}.
     */
    public void frames(java.util.function.Function<HostedEngine, com.ash.drishtiplatform.api.engine.Frames> forEngine) {
        this.frames = forEngine;
    }

    private volatile java.util.function.Function<HostedEngine, com.ash.drishtiplatform.api.engine.Frames> frames;

    /** Bytes the table-file calls of all engines hold now (direct memory); 0 without table files. */
    public long tableFilesBytes() {
        TableFileWiring t = tableFiles;
        return t == null ? 0 : t.usedBytes();
    }

    /** The table-file budget ({@code drishti.engine-lib.table-files-mb}); 0 without table files. */
    public long tableFilesMaximum() {
        TableFileWiring t = tableFiles;
        return t == null ? 0 : t.maximumBytes();
    }

    /** {@code drishti.engine-lib.request-alloc-mb}: the most one request may allocate (the watch tick cancels past it); 0: none. */
    public void requestAllocMb(long mb) {
        requestAllocMb = Math.max(0, mb);
    }

    private volatile long requestAllocMb;

    /** The node's one cap on Python worker processes ({@code drishti.python-workers-max}) every hosted engine's workers count against; null: none. */
    public void workerCap(com.ash.drishtiplatform.framework.common.support.WorkerCap cap) {
        this.workerCap = cap;
    }

    private volatile com.ash.drishtiplatform.framework.common.support.WorkerCap workerCap;

    private void watchAllocation() {
        long limit = requestAllocMb;
        if (limit > 0) {
            try {
                engines.values().forEach(e -> e.watchAllocation(limit));
            } catch (RuntimeException x) {
                LOG.warn("engines: the allocation watch failed: {}", x.toString());     // never ends the scheduled run
            }
        }
    }

    /** The hook run when an engine is quarantined by an out-of-memory error (the server wires the governor's culprit rule). */
    public void onCulprit(Runnable hook) {
        culpritHook = hook;
        engines.values().forEach(e -> e.onCulprit(hook));
    }

    private volatile Runnable culpritHook;

    /** The host's reason lines, given to each engine as it is made at the start (the server sets them before it). */
    private volatile java.util.function.Supplier<List<String>> hostNotes;

    /** The builds of kept images across every engine of this host (V1); each engine is handed it as it is made. */
    private final com.ash.drishtiplatform.api.engine.host.BuildQueue buildQueue;
    private volatile long keptLimitBytes;
    private volatile com.ash.drishtiplatform.api.engine.host.KeptImages.Room keptRoom;
    private volatile int legacyRemoved;

    public EngineHost(EngineHostSettings settings, ClassLoader platform, Ports ports) {
        this.buildQueue = new com.ash.drishtiplatform.api.engine.host.BuildQueue(settings.builds(), Runtime.getRuntime()::availableProcessors,
                java.time.Clock.systemUTC(), this::trimKept);
        this.answersMaximum = settings.answersBytes();
        this.heapBytes = com.ash.drishtiplatform.framework.common.support.KernelMemory.heapBytes();
        this.pool = new com.ash.drishtiplatform.api.engine.host.BudgetPool((long) (heapBytes * DEFAULT_POOL_SHARE));
        this.settings = settings;
        this.platform = platform;
        this.ports = ports;
    }

    /**
     * The heap and the engines pool in bytes, from the server's memory budget (before {@link #start}): the slices' shares are fractions of
     * {@code heap}; together they may hold at most {@code poolBytes} beyond their floors.
     */
    public void memory(long heap, long poolBytes) {
        heapBytes = heap;
        pool.total(poolBytes);
    }

    /** The engines pool: its total, what the slices hold, each engine's slice (Admin, Caches; the memory budget's ledger). */
    public com.ash.drishtiplatform.api.engine.host.BudgetPool pool() {
        return pool;
    }

    /**
     * Heap pressure (the memory budget's squeeze, design S2): every engine gives back up to {@code bytes} of what it borrowed over its floor,
     * the most borrowed first: its warm sessions no call holds, then its sessions' warm state. A floor, a pinned session and a session a
     * call holds are never taken. Outside every lock; answers the bytes given back.
     */
    public long yieldWarm(long bytes) {
        long gave = pool.reclaim(null, bytes);
        if (gave > 0) {
            LOG.info("engines: heap pressure: {} MB borrowed over their floors given back", gave >> 20);
        }
        return gave;
    }

    /**
     * Each engine's slice (design S2): {@code limits.memory-share} x heap is its floor ({@code limits.memory-mb} beside it is the ceiling);
     * {@code limits.memory-mb} alone is floor and ceiling; neither: {@link #DEFAULT_SHARE}. Shares always fit: when the floors of the
     * engines switched on sum over the pool, each share's floor is scaled down in proportion and the log says the figures. Explicit
     * {@code memory-mb} floors that sum over the pool: the engines that do not fit (in id order) are off in words ({@code ENG-1016}).
     */
    private void slices(Map<String, HostedEngine> all, Map<String, Boolean> switches) {
        long total = pool.total();
        long heap = heapBytes;
        Map<String, Long> shares = new TreeMap<>();
        Map<String, Long> explicit = new TreeMap<>();
        Map<String, Long> ceilings = new TreeMap<>();
        for (HostedEngine h : all.values()) {
            EngineFile f = h.file();
            double share = f == null ? 0 : f.limits().memoryShare();
            long mb = f == null ? 0 : f.limits().memoryMb() << 20;
            if (share > 0 || mb == 0) {
                shares.put(h.id(), (long) (heap * (share > 0 ? share : DEFAULT_SHARE)));
                ceilings.put(h.id(), mb > 0 ? mb : Long.MAX_VALUE);
            } else {
                explicit.put(h.id(), mb);
                ceilings.put(h.id(), mb);
            }
        }
        java.util.function.Predicate<String> on = id -> switches.getOrDefault(id, false) && all.get(id).startable();
        long fixed = 0;
        for (Map.Entry<String, Long> e : explicit.entrySet()) {
            if (!on.test(e.getKey())) {
                continue;
            }
            if (fixed + e.getValue() > total) {
                all.get(e.getKey()).noRoom(e.getKey() + ": its limits.memory-mb of " + (e.getValue() >> 20) + " MB does not fit the engines pool of "
                        + (total >> 20) + " MB beside the " + (fixed >> 20) + " MB the engines before it take (memory-mb sum "
                        + (explicit.entrySet().stream().filter(x -> on.test(x.getKey())).mapToLong(Map.Entry::getValue).sum() >> 20)
                        + " MB); lower it, or name limits.memory-share instead");
                continue;
            }
            fixed += e.getValue();
        }
        long wanted = shares.entrySet().stream().filter(e -> on.test(e.getKey())).mapToLong(Map.Entry::getValue).sum();
        long room = Math.max(0, total - fixed);
        double scale = wanted > room && wanted > 0 ? (double) room / wanted : 1.0;
        if (scale < 1.0) {
            LOG.warn("engines: the memory shares of the engines switched on ask {} MB, the engines pool has {} MB beside {} MB of explicit "
                    + "memory-mb: each share's floor is scaled to {}% ({})", wanted >> 20, room >> 20, fixed >> 20, Math.round(scale * 100),
                    shares.entrySet().stream().filter(e -> on.test(e.getKey())).map(e -> e.getKey() + " " + ((long) (e.getValue() * scale) >> 20) + " MB").toList());
        }
        for (HostedEngine h : all.values()) {
            String id = h.id();
            Long sh = shares.get(id);
            long ceiling = ceilings.get(id);
            String words;
            long floor;
            if (sh != null) {
                floor = Math.min((long) (sh * scale), ceiling);
                double named = h.file() == null ? 0 : h.file().limits().memoryShare();
                words = (named > 0 ? "limits.memory-share " + named : "the default share " + DEFAULT_SHARE) + " of the heap"
                        + (scale < 1.0 ? ", scaled to " + Math.round(scale * 100) + "% to fit the engines pool" : "")
                        + (ceiling == Long.MAX_VALUE ? "" : "; limits.memory-mb " + (ceiling >> 20) + " its ceiling");
            } else {
                floor = explicit.get(id);
                words = "limits.memory-mb " + (floor >> 20) + " (floor and ceiling)";
            }
            h.slice(new HostedEngine.Slice(floor, ceiling, pool, words));
        }
        LOG.info("engines: the engines pool {} MB; floors {}", total >> 20, all.values().stream().filter(h -> on.test(h.id()))
                .map(h -> h.id() + " " + (h.slice().floor() >> 20) + " MB").toList());
    }

    /**
     * Reads the folder and the files, puts every engine in its state, and begins polling; then, the host lock released, starts those
     * switched on beside each other, each on its own lifecycle thread (review D2: no engine code on the server's start thread or under a
     * lock of the host). It returns with every engine's first verdict, after at most the longest bound ({@code limits.start-timeout} for
     * each of create, init and start): a late one is FAILED in words ({@code ENG-1017}), its thread left, so a hanging engine never holds
     * the server's start nor any other engine. Called once.
     */
    /** The engine files by engine id: the text of each (a merged one's: the module's default, then the site's, key over key). */
    private volatile java.util.function.Supplier<Map<String, String>> engineFiles;

    /**
     * Reads the engine files through the one resolution ({@code engines} kind: each id's module default and the site's, merged key over key)
     * instead of the folder {@link EngineHostSettings#enginesDir()}. The supplier may throw {@link java.io.UncheckedIOException}.
     */
    public void engineFiles(java.util.function.Supplier<Map<String, String>> files) {
        this.engineFiles = files;
    }

    /**
     * What the modules that are on ship ({@link ShippedEngines}: engine JARs, Python engines); read at the start and at each module-set change.
     * {@code python} makes the engine of a Python class.
     */
    public void moduleEngines(java.util.function.Supplier<List<ShippedEngines>> shipped, com.ash.drishtiplatform.api.engine.host.PythonEngines.Maker python) {
        this.moduleEngines = shipped == null ? List::of : shipped;
        this.pythonMaker = python;
    }

    /**
     * Reads what the modules now on ship into {@link #moduleLibs}, each source under its folder and the digest of its content, so a module whose
     * content changed in place is read again. {@code came}: the engines that are new or changed; {@code left}: the ids that went or changed.
     * Answers the sources that are no longer used, to be closed once their engines are shut down.
     */
    private List<EngineLibs> readModuleLibs(Map<String, Boolean> switches, List<EngineLib.Entry> came, List<String> left) throws IOException {
        Map<String, EngineLibs> now = new LinkedHashMap<>();
        Map<String, String> owner = new java.util.HashMap<>();
        for (ShippedEngines m : moduleEngines.get()) {
            if (m.jars()) {
                String key = m.engines() + " jars " + jarsDigest(m.engines());
                owner.put(key, m.module());
                EngineLibs held = moduleLibs.get(key);
                now.put(key, held != null ? held : EngineLibs.scan(List.of(m.engines()), platform, settings.provided(), switches, licence, false));
            }
            if (m.python() != null) {
                EngineJar read = EngineJar.python(m.python(), pythonMaker, platform, settings.provided());
                String key = m.engines() + " python " + read.sha384() + " " + read.problems() + " " + m.python().problems();
                owner.put(key, m.module());
                EngineLibs held = moduleLibs.get(key);
                now.put(key, held != null ? held : EngineLibs.of(EngineLib.source(read, switches, licence)));
            }
        }
        Map<String, EngineLib.Entry> entries = new LinkedHashMap<>();
        Map<String, java.util.SortedSet<String>> modules = new java.util.HashMap<>();
        now.forEach((key, l) -> {
            for (EngineLib.Entry e : l.entries()) {
                if (e.jar() != null || e.state() == EngineLib.State.BLOCKED) {
                    modules.computeIfAbsent(e.id(), k -> new java.util.TreeSet<>()).add(owner.get(key));
                    entries.merge(e.id(), e, EngineHost::both);
                }
            }
        });
        modules.forEach((id, by) -> {
            if (by.size() > 1) {                                         // nobody's engine silently wins: blocked until one of the modules goes
                entries.put(id, new EngineLib.Entry(id, EngineLib.State.BLOCKED, "the engine '" + id + "' is shipped by the modules " + String.join(" and ", by)
                        + "; it is blocked: switch off or remove one of them", "ENG-1006", null, null));
            }
        });
        moduleEntries.forEach((id, e) -> {
            if (!e.equals(entries.get(id))) {
                left.add(id);
            }
        });
        entries.forEach((id, e) -> {
            if (!e.equals(moduleEntries.get(id))) {
                came.add(e);
            }
        });
        List<EngineLibs> unused = new ArrayList<>();
        moduleLibs.forEach((key, l) -> {
            if (!now.containsKey(key)) {
                unused.add(l);
            }
        });
        moduleLibs.clear();
        moduleLibs.putAll(now);
        moduleEntries = java.util.Collections.unmodifiableMap(entries);
        return unused;
    }

    /** One module that ships an id as a JAR's engine and as a Python engine: blocked, for the module's author to mend. */
    private static EngineLib.Entry both(EngineLib.Entry a, EngineLib.Entry b) {
        return new EngineLib.Entry(a.id(), EngineLib.State.BLOCKED, "the engine '" + a.id() + "' is in an engine JAR and in the Python engines of one module"
                + "; it is blocked: the module names it once", "ENG-1006", null, null);
    }

    /** A digest of the JARs of a folder: names and bytes. */
    private static String jarsDigest(Path folder) throws IOException {
        StringBuilder all = new StringBuilder();
        if (Files.isDirectory(folder)) {
            try (Stream<Path> s = Files.list(folder)) {
                for (Path p : s.filter(f -> f.getFileName().toString().endsWith(".jar")).sorted().toList()) {
                    all.append(p.getFileName()).append(' ').append(com.ash.drishtiplatform.api.engine.text.Canonical.sha384(Files.readAllBytes(p))).append('\n');
                }
            }
        }
        return com.ash.drishtiplatform.api.engine.text.Canonical.sha384(all.toString());
    }

    private Map<String, String> engineFileTexts() throws IOException {
        Map<String, String> out = new TreeMap<>();
        java.util.function.Supplier<Map<String, String>> given = engineFiles;
        if (given != null) {
            try {
                out.putAll(given.get());
            } catch (java.io.UncheckedIOException e) {
                throw e.getCause();
            }
            return out;
        }
        if (Files.isDirectory(settings.enginesDir())) {
            try (Stream<Path> s = Files.list(settings.enginesDir())) {
                for (Path f : s.filter(p -> p.getFileName().toString().endsWith(".yaml") && Files.isRegularFile(p)).sorted().toList()) {
                    out.put(f.getFileName().toString().replaceFirst("\\.yaml$", ""), Files.readString(f, StandardCharsets.UTF_8));
                }
            }
        }
        return out;
    }

    /** The host's build queue (Admin, Health and the metrics read it). */
    public com.ash.drishtiplatform.api.engine.host.BuildQueue builds() {
        return buildQueue;
    }

    /** The guard of the disk an image build's scratch rows grow on, handed to every hosted engine (null: the free space of the folder). */
    public void keptRoom(com.ash.drishtiplatform.api.engine.host.KeptImages.Room room) {
        this.keptRoom = room;
    }

    public com.ash.drishtiplatform.api.engine.host.KeptImages.Room keptRoom() {
        return keptRoom;
    }

    /** The most all engines' kept images take on disk together (0: none). */
    public void keptLimitBytes(long bytes) {
        this.keptLimitBytes = bytes;
    }

    public long keptLimitBytes() {
        return keptLimitBytes;
    }

    /** The folder of the engines' kept images ({@code <keptRoot>/<id>}). */
    public java.nio.file.Path keptRoot() {
        return settings.keptRoot();
    }

    /** The least recently used kept file across the engines, in words (empty: none). */
    public String keptOldest() {
        return engines.values().stream().map(HostedEngine::keptDisk).filter(java.util.Objects::nonNull)
                .min(java.util.Comparator.comparingLong(com.ash.drishtiplatform.api.engine.host.KeptDisk::oldestUsed)).map(com.ash.drishtiplatform.api.engine.host.KeptDisk::oldest)
                .orElse("");
    }

    /** The bytes of every engine's kept files on disk, from their inventories (no walk). */
    public long keptBytes() {
        return engines.values().stream().map(HostedEngine::keptDisk).filter(java.util.Objects::nonNull).mapToLong(com.ash.drishtiplatform.api.engine.host.KeptDisk::diskBytes).sum();
    }

    /** Deletes the least recently used kept files of every engine, oldest first across them, until all together hold at most {@code target} bytes; the bytes freed. */
    public long freeKept(long target) {
        long freed = 0;
        while (keptBytes() > target) {
            List<com.ash.drishtiplatform.api.engine.host.KeptDisk> order = engines.values().stream().map(HostedEngine::keptDisk).filter(java.util.Objects::nonNull)
                    .sorted(java.util.Comparator.comparingLong(com.ash.drishtiplatform.api.engine.host.KeptDisk::oldestUsed)).toList();
            long got = 0;
            for (com.ash.drishtiplatform.api.engine.host.KeptDisk d : order) {
                got = d.dropOldest("host-cap");
                if (got > 0) {
                    break;
                }
            }
            if (got == 0) {
                break;                                                  // what is left is in use
            }
            freed += got;
        }
        return freed;
    }

    /** After a build: the host-wide cap (the engines' own bounds are kept by each engine's disk). */
    void trimKept() {
        long limit = keptLimitBytes;
        if (limit > 0 && keptBytes() > limit) {
            freeKept(limit);
        }
    }

    /** The files removed from the old default folders of kept images at start (V1: they moved under the kept-dir). */
    public int legacyRemoved() {
        return legacyRemoved;
    }

    /**
     * Once at start: the image files and part files of the old default folder {@code <data>/engines/<id>/kept} are removed when the kept
     * images now live elsewhere. Only {@code .part} files and {@code .kept} files with an image header go; every other file stays. (Removed
     * in i13, with the roots.)
     */
    private void legacyKept() {
        java.nio.file.Path engineRoot = settings.workRoot().getParent();
        if (engineRoot == null || !java.nio.file.Files.isDirectory(engineRoot) || engineRoot.startsWith(settings.keptRoot())) {
            return;
        }
        int n = 0;
        long bytes = 0;
        java.nio.file.Path first = null;
        try (java.util.stream.Stream<java.nio.file.Path> ids = java.nio.file.Files.list(engineRoot)) {
            for (java.nio.file.Path kept : ids.map(i -> i.resolve("kept")).filter(java.nio.file.Files::isDirectory).toList()) {
                if (kept.startsWith(settings.keptRoot())) {
                    continue;
                }
                try (java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(kept)) {
                    for (java.nio.file.Path f : files.filter(java.nio.file.Files::isRegularFile).toList()) {
                        String name = f.getFileName().toString();
                        if (name.endsWith(".part") || name.endsWith(".kept") && com.ash.drishtiplatform.api.engine.host.ImageFile.readHeader(f) != null) {
                            long size = java.nio.file.Files.size(f);
                            if (java.nio.file.Files.deleteIfExists(f)) {
                                n++;
                                bytes += size;
                                first = first == null ? kept : first;
                            }
                        }
                    }
                }
                try (java.util.stream.Stream<java.nio.file.Path> dirs = java.nio.file.Files.walk(kept)) {
                    for (java.nio.file.Path d : dirs.sorted(java.util.Comparator.reverseOrder()).toList()) {
                        if (java.nio.file.Files.isDirectory(d)) {
                            try (java.util.stream.Stream<java.nio.file.Path> in = java.nio.file.Files.list(d)) {
                                if (in.findAny().isEmpty()) {
                                    java.nio.file.Files.deleteIfExists(d);   // the empty folders, deepest first; one that still holds another file stays
                                }
                            }
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("engine images: the old default folders under {} could not all be cleaned: {}", engineRoot, e.toString());
        }
        legacyRemoved = n;
        if (n > 0) {
            LOG.info("engine images: removed {} files ({} MB) of the old default folder {}; kept images now live in {}", n, bytes >> 20, first, settings.keptRoot());
        }
    }

    public void start() throws IOException {
        legacyKept();
        List<HostedEngine> boot = new ArrayList<>();
        lock.lock();
        try {
            licence = FileLicence.read(settings.licenceFile());
            if (licence.problem() != null) {
                LOG.warn("engines: {}", licence.problem());
            }
            Map<String, EngineFile> files = new TreeMap<>();
            Map<String, Boolean> switches = new TreeMap<>();
            readFiles(files, switches);
            if (ports.supervisor() != null) {
                int swept = ports.supervisor().sweep();                 // a worker or job a dead run left: killed by its PID record, once, before any start
                if (swept > 0) {
                    LOG.warn("engines: the start sweep ended {} worker process(es) left by a run that did not end cleanly", swept);
                }
            }
            lib = EngineLibs.scan(settings.libPaths(), platform, settings.provided(), switches, licence, true);
            Map<String, HostedEngine> all = new LinkedHashMap<>();
            List<EngineLib.Entry> shipped = new ArrayList<>();
            readModuleLibs(switches, shipped, new ArrayList<>());
            Map<String, EngineLib.Entry> entries = new LinkedHashMap<>();
            for (EngineLib.Entry e : lib.entries()) {
                entries.put(e.id(), e);
            }
            for (EngineLib.Entry e : shipped) {                          // a module's engine registers through the same entries as lib/engines
                EngineLib.Entry held = entries.get(e.id());
                if (held != null && (held.jar() != null || held.state() == EngineLib.State.BLOCKED)) {
                    LOG.warn("engines: the module-shipped engine {} is also in {}: the one in the engine folder is kept", e.id(), settings.libPathsText());
                } else {
                    entries.put(e.id(), e);
                }
            }
            for (EngineLib.Entry e : entries.values()) {
                all.put(e.id(), hosted(e, files.get(e.id())));
            }
            engines = java.util.Collections.unmodifiableMap(all);
            slices(all, switches);
            answersMaximum(answersMaximum);
            LOG.info("engines: the answers kept hold {}; the memory budget may lend less heap", settings.answersWords());
            checkPackUses();
            pruneWork();
            for (HostedEngine h : all.values()) {
                if (h.startable() && switches.getOrDefault(h.id(), false)) {
                    boot.add(h);
                }
            }
            ports.uses().byPack().forEach(board::pack);
            LOG.info("engines: {}; {} in {}: {}; starting {}", settings.provided().line(), lib.jars().size() == 1 ? "1 JAR" : lib.jars().size() + " JARs",
                    settings.libPathsText(), all.values().stream().filter(h -> !boot.contains(h)).map(h -> h.id() + " " + h.state()).toList(),
                    boot.stream().map(HostedEngine::id).toList());
            for (HostedEngine h : all.values()) {                    // one loud line for each blocked engine: which one and why, the code first
                if ("blocked".equals(h.state())) {
                    String code = h.problems().isEmpty() ? "" : h.problems().get(0).code() + " ";
                    LOG.error("engines: BLOCKED {}: {}{} (Admin -> Engines shows it; the engine's results are missing until this is mended)", h.id(), code, h.words());
                }
            }
            // review D3: the host's one watch thread runs the health board's rounds (each call bounded, on the board's own poll threads)
            // and only dispatches the data-version looks and the schedule triggers to each engine's own threads: a slow ask of one
            // engine never stalls another's poll or look
            scheduler = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon(true).name("drishti-engine-watch").factory());
            long poll = Math.max(1, settings.poll().toSeconds());
            timers.add(board.every(scheduler, poll, TimeUnit.SECONDS));
            timers.add(scheduler.scheduleWithFixedDelay(this::lookAtDataVersions, poll, poll, TimeUnit.SECONDS));
            timers.add(scheduler.scheduleWithFixedDelay(() -> watchdog.tick(System.currentTimeMillis()), 250, 250, TimeUnit.MILLISECONDS));
            timers.add(scheduler.scheduleWithFixedDelay(this::watchAllocation, 250, 250, TimeUnit.MILLISECONDS));
            all.values().forEach(this::schedule);

        } finally {
            lock.unlock();
        }
        boot.forEach(HostedEngine::boot);                               // outside the lock, beside each other, each on its own thread
        // the start's verdict of each engine within its own bound (create, init and start each at most limits.start-timeout): a late one
        // is FAILED in words (ENG-1017) and its thread left; the starts run beside each other, so this waits the longest bound, not the sum
        Duration longest = boot.stream().map(h -> h.file().limits().startTimeout()).max(Duration::compareTo).orElse(Duration.ZERO);
        if (!boot.isEmpty() && !awaitStarts(longest.multipliedBy(3).plusSeconds(5))) {
            LOG.warn("engines: {} still starting past their bounds", starting());
        }
    }

    /** Reads every engine file (the one resolution's, or the folder's) with its effective switch; a file that does not read is a problem. */
    private void readFiles(Map<String, EngineFile> files, Map<String, Boolean> switches) throws IOException {
        for (Map.Entry<String, String> f : engineFileTexts().entrySet()) {
            String id = f.getKey();
            if (ports.inTreeEngine().test(id)) {
                continue;                                                // a switch file of an engine built into this server
            }
            try {
                EngineFile ef = EngineFile.read(id, ports.placeholders().apply(f.getValue()));
                files.put(id, ef);
                fileProblems.remove(id);
                switches.put(id, ports.switchedOn().test(id, ef.enabled()));   // the effective switch: the ledger above the file
            } catch (EngineException e) {
                fileProblems.put(id, e.getMessage());
                switches.put(id, false);
            }
        }
    }

    /** One hosted engine of a JAR's entry and its file (null: none), with its answer cache and spill, wired to the host. */
    private HostedEngine hosted(EngineLib.Entry e, EngineFile file) {
        AnswerCache answers = answersMaximum > 0 ? new AnswerCache(answersMaximum) : null;
        AnswerSpill spill = null;
        if (answers != null) {
            answerCaches.put(e.id(), answers);
            spill = answerSpill(e.id());
            if (spill != null) {
                answers.onEvict(k -> answerSpills.get(e.id()).drop(k.answer()));      // its file goes with its entry
                answerSpills.put(e.id(), spill);
                spill.clear();                                          // a file is never read by a later run: empty before any engine starts
            }
        }
        HostedEngine h = new HostedEngine(e.id(), e, file, fileProblems.get(e.id()), settings, ports.data(), ports.contracts(),
                ports.wheres(), ports.outputs(), ports.audit(), ports.visibilityRules(), answers, spill);
        h.onInstance(i -> {
            board.register(h.id(), i);
            java.util.function.Function<HostedEngine, com.ash.drishtiplatform.api.engine.Functions> f = functions;
            if (f != null && h.context() != null) {
                h.context().functions(f.apply(h));                   // set before the engine's init runs (the hook is called between the two)
            }
            java.util.function.Function<HostedEngine, com.ash.drishtiplatform.api.engine.Frames> fr = frames;
            if (fr != null && h.context() != null) {
                h.context().frames(fr.apply(h));
            }
        });
        h.buildQueue(buildQueue);
        h.keptRoom(keptRoom);
        h.watchdog(watchdog);
        h.supervisor(ports.supervisor());
        h.workerCap(workerCap);
        h.tableFiles(tableFiles);
        h.onCulprit(culpritHook);
        h.onRefused(this::answerRefused);
        h.hostNotes(hostNotes);                // every new instance on the board from its creation ("starting")
        h.findings(findings);
        return h;
    }

    /**
     * The engine files changed with the module set (i9f MM06, a listener of the module snapshot): an engine whose file an added module
     * brings is hosted and, switched on, started; an engine whose file left with a removed module is shut down (its JAR stays installed:
     * "not configured", as at a start without the file). Engines whose file did not come or go are not touched. Bounded: a host busy with a
     * transition longer than {@code bound} refuses in words. Returns what changed, in words.
     */
    public List<String> filesChanged(Duration bound) throws IOException {
        if (lib == null) {
            return List.of();                                          // not started
        }
        List<HostedEngine> boot = new ArrayList<>();
        List<String> out = new ArrayList<>();
        try {
            if (!lock.tryLock(bound.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("the engine host was busy for " + bound.toSeconds() + " s: the engines follow the module set at the next start");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while the engine host was busy", e);
        }
        try {
            Map<String, EngineFile> files = new TreeMap<>();
            Map<String, Boolean> switches = new TreeMap<>();
            readFiles(files, switches);
            Map<String, HostedEngine> all = new LinkedHashMap<>(engines);
            List<EngineLib.Entry> shipped = new ArrayList<>();
            List<String> gone = new ArrayList<>();
            List<EngineLibs> unused = readModuleLibs(switches, shipped, gone);
            for (String id : gone) {                                     // the module that shipped it was removed, switched off or changed
                HostedEngine h = all.get(id);
                if (h != null && !ownEngine(h)) {
                    all.remove(id);
                    unschedule(id);
                    h.shutdown("");
                    board.unregister(id);
                    out.add(id + ": removed (its module left)");
                }
            }
            unused.forEach(EngineLibs::close);
            for (EngineLib.Entry e : shipped) {                          // a module's engine came: it takes the place of "not installed"
                HostedEngine h = all.get(e.id());
                if (h != null && ownEngine(h)) {
                    continue;
                }
                if (h != null) {
                    unschedule(e.id());
                    h.shutdown("");
                    board.unregister(e.id());
                }
                HostedEngine n = hosted(e, files.get(e.id()));
                all.put(e.id(), n);
                if (files.get(e.id()) != null && n.startable() && switches.getOrDefault(e.id(), false)) {
                    boot.add(n);
                }
                out.add(e.id() + ": hosted (its module came)");
            }
            List<EngineLib.Entry> every = new ArrayList<>(lib.entries().stream().filter(x -> x.jar() != null || !moduleEntries.containsKey(x.id())).toList());
            moduleEntries.values().stream().filter(x -> every.stream().noneMatch(y -> y.id().equals(x.id()))).forEach(every::add);
            for (EngineLib.Entry e : every) {
                HostedEngine h = all.get(e.id());
                EngineFile f = files.get(e.id());
                boolean had = h != null && h.file() != null;
                if (f != null && !had) {
                    if (h != null) {
                        unschedule(e.id());
                        h.shutdown("");
                        board.unregister(e.id());
                    }
                    HostedEngine n = hosted(configured(e, switches), f);
                    all.put(e.id(), n);
                    if (n.startable() && switches.getOrDefault(e.id(), false)) {
                        boot.add(n);
                    }
                    out.add(e.id() + ": hosted (its file came with a module)");
                } else if (f == null && had) {
                    unschedule(e.id());                                  // its schedule triggers go with it (fix U1)
                    h.shutdown("");
                    board.unregister(e.id());
                    all.put(e.id(), hosted(configured(e, switches), null));
                    out.add(e.id() + ": shut down (its file left with a module)");
                }
            }
            if (!out.isEmpty()) {
                engines = java.util.Collections.unmodifiableMap(all);
                slices(all, switches);
                answersMaximum(answersMaximum);
                boot.forEach(this::schedule);
                LOG.info("engines: the module set changed: {}", out);
            }
        } finally {
            lock.unlock();
        }
        boot.forEach(HostedEngine::boot);
        return out;
    }

    /** True when the engine is one of the engine folder's own (installed there, not by a module): a module never takes its place. */
    private boolean ownEngine(HostedEngine h) {
        return lib.entries().stream().anyMatch(e -> e.id().equals(h.id()) && (e.jar() != null || e.state() == EngineLib.State.BLOCKED));
    }

    /** An installed engine's entry as the engine files are now: the library's scan read them once, at the start ({@code switches}: the files read, by id). */
    private static EngineLib.Entry configured(EngineLib.Entry e, Map<String, Boolean> switches) {
        if (e.state() == EngineLib.State.BLOCKED || e.state() == EngineLib.State.NOT_INSTALLED) {
            return e;
        }
        String name = e.id() + " " + e.engine().version();
        String jar = String.valueOf(e.jar().path().getFileName());
        Boolean on = switches.get(e.id());
        if (on == null) {
            return new EngineLib.Entry(e.id(), EngineLib.State.NOT_CONFIGURED, name + " is installed (" + jar + ") but has no engine file now: it left with its module.",
                    "ENG-5034", e.engine(), e.jar());
        }
        return on ? new EngineLib.Entry(e.id(), EngineLib.State.RUNNING, name + " from " + jar, null, e.engine(), e.jar())
                : new EngineLib.Entry(e.id(), EngineLib.State.OFF, name + " is switched off", "ENG-5031", e.engine(), e.jar());
    }

    /** Waits at most {@code bound} until no engine of this node is starting: true when none is. */
    private boolean awaitStarts(Duration bound) {
        long end = System.nanoTime() + bound.toNanos();
        while (engines.values().stream().anyMatch(HostedEngine::booting)) {
            if (System.nanoTime() >= end) {
                return false;
            }
            try {
                Thread.sleep(10);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    /** The engines whose start still runs within its bound, in words (empty: none). */
    private List<String> starting() {
        List<String> out = new ArrayList<>();
        for (HostedEngine h : engines.values()) {
            if (h.booting()) {
                String w = h.words();
                out.add(w == null || w.isBlank() ? h.id() + " is starting" : w);
            }
        }
        return out;
    }

    /**
     * The host's own work folder of an engine whose JAR is gone: removed at the start that finds it so (the engine's removal leaves nothing
     * behind; engine specification section 0, A7). An engine that is installed keeps its folder, switched on or off.
     */
    private void pruneWork() {
        Path root = settings.workRoot();
        if (root == null || !Files.isDirectory(root)) {
            return;
        }
        try (Stream<Path> kids = Files.list(root)) {
            for (Path dir : kids.filter(Files::isDirectory).toList()) {
                HostedEngine h = engines.get(dir.getFileName().toString());
                if (h != null && h.descriptor() != null) {
                    continue;
                }
                try (Stream<Path> tree = Files.walk(dir)) {
                    for (Path f : tree.sorted(java.util.Comparator.reverseOrder()).toList()) {
                        Files.deleteIfExists(f);
                    }
                    LOG.info("engines: the work folder {} of an engine that is no longer installed was removed", dir);
                }
            }
        } catch (IOException | RuntimeException e) {
            LOG.warn("engines: the work folder {} could not be cleaned: {}", root, e.toString());
        }
    }

    /** A pack's use of an engine held against the installed descriptor (EN-41): the id is installed, the version within the range, the outputs exist. */
    private void checkPackUses() {
        for (PackUses.Use u : ports.uses().uses()) {
            HostedEngine h = engines.get(u.engine());
            Descriptor d = h == null ? null : h.descriptor();
            if (d == null) {
                packNotes.add("pack " + u.pack() + " uses " + u.engine() + ", which no JAR in " + settings.libPathsText() + " provides (ENG-5030)"
                        + (u.optional() ? "; the use is optional" : "; its uses are off"));
                continue;
            }
            if (!VersionRange.contains(u.version(), d.version())) {
                packNotes.add("pack " + u.pack() + " needs " + u.engine() + " " + u.version() + "; " + d.version() + " is installed: its uses are off (ENG-5032)");
            }
            for (String o : u.outputs()) {
                if (!d.outputs().containsKey(o)) {
                    packNotes.add("pack " + u.pack() + " uses " + u.engine() + "." + o + ", which " + u.engine() + " " + d.version()
                            + " does not answer; its outputs are " + d.outputs().keySet());
                }
            }
        }
    }

    /**
     * The {@code schedule} triggers of a running engine, handed to the node's scheduler ({@link Ports#triggers}): {@code every} from fire to
     * fire, {@code cron} in the trigger's zone (UTC when it names none). A fire while the trigger's last asks still run is skipped.
     */
    private void schedule(HostedEngine h) {
        ScheduleTriggers st = ports.triggers();
        if (st == null || h.file() == null || !h.startable()) {
            return;
        }
        int index = 0;
        for (EngineFile.Trigger t : h.file().triggers()) {
            if (!"schedule".equals(t.on())) {
                continue;
            }
            index++;
            if (t.every() == null && t.cron() == null) {
                continue;
            }
            ScheduledTrigger st1 = new ScheduledTrigger(h.id(), index, t.asks(), t.every() == null ? null : duration(t.every()),
                    t.every() == null ? t.cron() : null, java.time.ZoneId.of(t.zone() == null ? "UTC" : t.zone()));
            st.add(st1, () -> engines.get(h.id()) != h ? "the engine was replaced" : h.fireScheduled(t, t.asks()));
        }
    }

    /** Stops every schedule trigger of an engine (its engine is shut down or replaced; fix U1). */
    private void unschedule(String engine) {
        ScheduleTriggers st = ports.triggers();
        if (st != null) {
            st.remove(engine);
        }
    }

    /** The schedule triggers of an engine that fire now (a test's view; 0 for an engine with none). */
    int scheduled(String engine) {
        ScheduleTriggers st = ports.triggers();
        return st == null ? 0 : st.count(engine);
    }

    /** Data of {@code kind} was written by this server: the engines that read it open fresh sessions (HostedEngine#inputsChanged). */
    public int inputsChanged(String kind) {
        int n = 0;
        for (HostedEngine h : engines.values()) {
            n += h.inputsChanged(kind) ? 1 : 0;
        }
        return n;
    }

    /** The watch thread's data-version round: each engine's look dispatched to its own thread (review D3), never run here. */
    private void lookAtDataVersions() {
        engines.values().forEach(HostedEngine::lookSoon);
    }

    /** {@code 30s}, {@code 5m}, {@code 1h}, {@code 2d} or an ISO-8601 duration. */
    static Duration duration(String text) {
        String t = text.strip();
        if (t.matches("\\d+(ms|s|m|h|d)")) {
            long n = Long.parseLong(t.replaceAll("\\D", ""));
            return switch (t.replaceAll("\\d", "")) {
                case "ms" -> Duration.ofMillis(n);
                case "s" -> Duration.ofSeconds(n);
                case "m" -> Duration.ofMinutes(n);
                case "h" -> Duration.ofHours(n);
                default -> Duration.ofDays(n);
            };
        }
        return Duration.parse(t);
    }

    // ------------------------------------------------------------------------------------------------------------- what others ask

    /**
     * Every engine id known here (a JAR registers it, or an engine file names it), in name order, except the engines built into this server:
     * a module's engines (VaR, exposure and the like) attach after the host reads its folder, so at that moment a file naming one found no JAR
     * and the host held it as "not installed". It is asked again each time (the server's one in-tree test: catalogue and registry), so such a
     * file is never listed here, not on the health board, not in Admin, whatever its route says: the engine behind it runs in-tree or on a
     * hosted engine, and either way it is not a hosted engine without a JAR.
     */
    public List<HostedEngine> engines() {
        return engines.values().stream().filter(h -> !builtIn(h)).toList();
    }

    public Optional<HostedEngine> engine(String id) {
        return Optional.ofNullable(engines.get(id)).filter(h -> !builtIn(h));
    }

    /** True for an engine file that names an engine of this server itself and has no JAR (see {@link #engines()}). */
    private boolean builtIn(HostedEngine h) {
        return h.descriptor() == null && ports.inTreeEngine().test(h.id());
    }

    /** The engine, or ENG-5030 in words when neither a JAR nor an engine file names it. */
    public HostedEngine require(String id) throws EngineException {
        HostedEngine h = engines.get(id);
        if (h == null) {
            throw new EngineException("ENG-5030", Kind.UNAVAILABLE, "no engine " + id + " here: no JAR in " + settings.libPathsText()
                    + " registers it and config/engines has no file for it");
        }
        return h;
    }

    /** Every JAR of the folder: file, SHA-384, engines and versions, publishers, certificate, notes (17.4 rule 5). */
    public List<EngineLib.JarLine> jars() {
        EngineLibs l = lib;
        if (l == null) {
            return List.of();
        }
        List<EngineLib.JarLine> out = new ArrayList<>(l.jars());
        moduleLibs.values().forEach(m -> out.addAll(m.jars()));
        return out;
    }

    /** "provides engine API 0.1.1, tools 1.1, Lake 0.9, Rachana 1.0" (17.5 rule 5). */
    public String platform() {
        return settings.provided().line();
    }

    /**
     * The answer files of engine {@code id}, or null when spilling is off ({@code answers-spill-kb} or {@code answers-mapped-mb} 0). The
     * mapper is the JDK's: a mapping of an answer is released when the last table reading it is collected, never by a call (an answer
     * has no lease), so {@code HostedEngine::map}, which on Java 22 and later uses an arena closed only by hand, must not be used here.
     */
    private AnswerSpill answerSpill(String id) {
        if (settings.answersSpillBytes() <= 0 || settings.answersMappedBytes() <= 0 || settings.workRoot() == null) {
            return null;
        }
        return new AnswerSpill(settings.workRoot().getParent().resolve(id).resolve("answers"), KeptImages.Mapper.JDK, settings.answersSpillBytes());
    }

    /** Each engine's answer cache by id (empty: off, {@code drishti.engine-lib.answers-mb} 0). */
    public Map<String, AnswerCache> answerCaches() {
        return Map.copyOf(answerCaches);
    }

    /** The answers' bytes together now. */
    public long answersBytes() {
        return answerCaches.values().stream().mapToLong(AnswerCache::bytes).sum();
    }

    /** The bytes the engines' spilled answers map together now (disk and page cache, not heap). */
    public long answersMappedBytes() {
        return answerCaches.values().stream().mapToLong(AnswerCache::mappedBytes).sum();
    }

    /** The most the spilled answers may map together ({@code drishti.engine-lib.answers-mapped-mb}); 0 when spilling is off. */
    public long answersMappedMaximum() {
        return answerSpills.isEmpty() ? 0 : settings.answersMappedBytes();
    }

    /** Answers that could not be written to a file and stayed on the heap, by engine id (never thrown: counted). */
    public long spillFailures(String id) {
        AnswerSpill s = answerSpills.get(id);
        return s == null ? 0 : s.failures();
    }

    /** The most the answers may hold together. */
    public long answersMaximum() {
        return answersMaximum;
    }

    /**
     * Sets the most the answers may hold together and gives each engine its share (i9b M1, M1b): see {@link #answerShares}. An engine
     * off keeps one byte until it starts and the shares are set again.
     */
    public void answersMaximum(long bytes) {
        answersMaximum = Math.max(0, settings.answersBytes() > 0 ? Math.min(bytes, settings.answersBytes()) : bytes);   // a loan from the pool never lifts the heap tier over its cap
        Map<String, HostedEngine> all = engines;
        List<String> ids = new ArrayList<>(answerCaches.keySet());
        long[] weight = new long[ids.size()];
        long[] held = new long[ids.size()];
        long[] unmet = new long[ids.size()];
        long sum = 0;
        for (int i = 0; i < ids.size(); i++) {
            HostedEngine h = all.get(ids.get(i));
            weight[i] = h == null || h.slice() == null || !h.startable() || !(h.enabled() || h.lifecycle() == com.ash.drishtiplatform.api.engine.LifecycleState.RUNNING)
                    ? 0 : Math.max(1, h.slice().floor());
            held[i] = Math.max(0, answerCaches.get(ids.get(i)).bytes());
            unmet[i] = h == null ? 0 : h.unmet();
            sum += weight[i];
        }
        if (sum == 0) {
            for (AnswerCache c : answerCaches.values()) {
                c.maximum(Math.max(1, answersMaximum / Math.max(1, answerCaches.size())));
                c.maximumMapped(Math.max(1, settings.answersMappedBytes() / Math.max(1, answerCaches.size())));
            }
            return;
        }
        long[] share = answerShares(answersMaximum, weight, held, unmet);
        long[] mapped = new long[ids.size()];
        for (int i = 0; i < ids.size(); i++) {
            mapped[i] = Math.max(0, answerCaches.get(ids.get(i)).mappedBytes());
        }
        long[] mappedShare = answerShares(settings.answersMappedBytes(), weight, mapped, new long[ids.size()]);
        for (int i = 0; i < ids.size(); i++) {
            AnswerCache c = answerCaches.get(ids.get(i));
            if (c != null) {
                c.maximum(share[i]);
                c.maximumMapped(mappedShare[i]);
            }
        }
    }

    /**
     * The split of the answers' total among the engines (pure). An engine with weight 0 is off and takes one byte. Of the others, each one
     * whose demand {@code 2 x (bytes + unmet)} is under its part (the total by weight) takes {@code max(total / (8 x on), demand)}; the rest of the
     * total goes by weight to the engines over their part, and when none is over, to every engine on: the shares always add up to the total
     * (less one byte for each engine off). An answer refused is demand ({@code unmet}): the share grows to take it at once.
     */
    public static long[] answerShares(long total, long[] weight, long[] bytes, long[] unmet) {
        int n = weight.length;
        long[] out = new long[n];
        long sum = 0;
        int on = 0;
        for (long w : weight) {
            sum += Math.max(0, w);
            on += w > 0 ? 1 : 0;
        }
        long left = Math.max(0, total) - (n - on);
        if (on == 0) {
            java.util.Arrays.fill(out, 1);
            return out;
        }
        boolean[] over = new boolean[n];
        long overWeight = 0;
        for (int i = 0; i < n; i++) {
            if (weight[i] <= 0) {
                out[i] = 1;
                continue;
            }
            long part = (long) ((double) Math.max(0, total) * weight[i] / sum);
            long demand = 2 * (Math.max(0, bytes[i]) + Math.max(0, unmet[i]));
            if (demand < part) {
                out[i] = Math.min(part, Math.max(Math.max(0, total) / (8L * on), demand));
                left -= out[i];
            } else {
                over[i] = true;
                overWeight += weight[i];
            }
        }
        boolean anyOver = overWeight > 0;
        long denominator = anyOver ? overWeight : sum;
        long handed = 0;
        int last = -1;
        for (int i = 0; i < n; i++) {
            if (weight[i] > 0 && (!anyOver || over[i])) {
                long give = Math.max(0, (long) ((double) left * weight[i] / denominator));
                out[i] += give;
                handed += give;
                last = i;
            }
        }
        if (last >= 0 && left > handed) {
            out[last] += left - handed;                                 // the rounding stays with an engine on
        }
        for (int i = 0; i < n; i++) {
            out[i] = Math.max(1, out[i]);
        }
        return out;
    }

    private volatile Runnable pressure;
    private final java.util.concurrent.atomic.AtomicLong pressureAt = new java.util.concurrent.atomic.AtomicLong();

    /** What runs when an answer was refused (the memory budget's rebalance); none: the host splits its own total again. */
    public void onPressure(Runnable r) {
        pressure = r;
    }

    /**
     * An engine's answer was too heavy for its share (M1b): the shares are set again at once, at most once a second, on the host's watch
     * thread (no thread of its own) and never under a cache lock.
     */
    public void answerRefused() {
        long now = System.currentTimeMillis();
        long was = pressureAt.get();
        if (now - was < 1000 || !pressureAt.compareAndSet(was, now)) {
            return;
        }
        ScheduledExecutorService watch = scheduler;
        if (watch == null || watch.isShutdown()) {
            return;
        }
        watch.execute(() -> {
            try {
                Runnable r = pressure;
                if (r != null) {
                    r.run();
                } else {
                    answersMaximum(answersMaximum);
                }
            } catch (RuntimeException e) {
                LOG.warn("engines: the answers' shares could not be set again: {}", e.toString());
            }
        });
    }

    public EngineHostSettings settings() {
        return settings;
    }

    /** The live and stored outputs. */
    public Outputs outputs() {
        return ports.outputs();
    }

    public FileLicence licence() {
        return licence;
    }

    /** What the running packs use of engines that does not hold, in words. */
    public List<String> packNotes() {
        return List.copyOf(packNotes);
    }

    /** The last poll of every running engine and the packs that use them: no engine is called. */
    public HealthBoard.Report report() {
        return board.report();
    }

    /** Polls every engine now (a test; Admin's refresh). */
    public void poll() {
        board.pollAll();
    }

    /** An engine file made from the engine's descriptor, for an engine that is installed but not configured. */
    public String template(String id) throws EngineException {
        Descriptor d = require(id).descriptor();
        if (d == null) {
            throw new EngineException("ENG-5030", Kind.UNAVAILABLE, id + " is not installed: no descriptor to make a template from");
        }
        return EngineTemplate.of(d);
    }

    /**
     * One lifecycle transition asked by a person or the switch: {@code init}, {@code start}, {@code suspend}, {@code resume},
     * {@code shutdown}. The health board follows the instance. No lock of the host is held (review D2): the engine is found in the map
     * built at the start, and the transition waits on that engine's own gate, bounded; one engine's slow start never holds another's
     * transition. A second transition of an engine while one runs is {@code ENG-5020} at once; a shutdown is never refused.
     */
    public void transition(String id, String action, String actor, String why) throws EngineException {
        HostedEngine h = require(id);
        switch (action) {
            case "init" -> h.init(actor);
            case "start" -> {
                h.start(actor);
                answersMaximum(answersMaximum);                         // a started engine's answers get their share
            }
            case "suspend" -> {
                h.suspend(actor, why);
                board.pollAll();
            }
            case "resume" -> {
                h.resume(actor);
                board.pollAll();
            }
            case "shutdown" -> {
                h.shutdown(actor);
                board.unregister(id);
            }
            default -> throw new EngineException("ENG-5020", Kind.REFUSED, action + " is not a transition; they are init, start, suspend, resume, shutdown");
        }
    }

    /** JARs in the site's shared folder ({@code lib/ext}) that register engines: never loaded from there (17.4 rule 1); Health says where they belong. */
    public static List<String> misplaced(Path sharedLib, Path engineLib) {
        List<String> out = new ArrayList<>();
        if (sharedLib == null || !Files.isDirectory(sharedLib)) {
            return out;
        }
        try (Stream<Path> s = Files.list(sharedLib)) {
            for (Path p : s.filter(x -> x.getFileName().toString().endsWith(".jar")).sorted().toList()) {
                if (isEngineJar(p)) {
                    out.add(p.getFileName() + " in " + sharedLib + " registers engines: it is not loaded from there; move it to " + engineLib);
                }
            }
        } catch (IOException e) {
            out.add(sharedLib + " cannot be listed: " + e.getMessage());
        }
        return out;
    }

    /** True when the JAR registers engines ({@code META-INF/services/com.ash.drishtiplatform.api.engine.Engine}): the one test, the shared folder's. */
    public static boolean isEngineJar(Path jar) {
        return com.ash.drishtiplatform.framework.common.SharedLib.isEngineJar(jar);
    }

    @Override
    public void close() {
        lock.lock();
        try {
            timers.forEach(t -> t.cancel(false));
            engines.keySet().forEach(this::unschedule);
            if (scheduler != null) {
                scheduler.shutdownNow();
            }
            engines.values().forEach(HostedEngine::close);
            EngineLibs l = lib;
            if (l != null) {
                l.close();
            }
            moduleLibs.values().forEach(EngineLibs::close);
            moduleLibs.clear();
            answerSpills.values().forEach(AnswerSpill::clear);                  // a file is never read by a later run

        } finally {
            lock.unlock();
        }
    }
}
