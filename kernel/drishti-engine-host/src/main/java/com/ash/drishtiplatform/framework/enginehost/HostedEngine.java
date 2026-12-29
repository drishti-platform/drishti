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

import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.Descriptor;
import com.ash.drishtiplatform.api.engine.Engine;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineException.Kind;
import com.ash.drishtiplatform.api.engine.EngineStats;
import com.ash.drishtiplatform.api.engine.Filter;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.api.engine.LifecycleState;
import com.ash.drishtiplatform.api.engine.Request;
import com.ash.drishtiplatform.api.engine.RequestClass;
import com.ash.drishtiplatform.api.engine.Snapshot;
import com.ash.drishtiplatform.api.engine.Visibility;
import com.ash.drishtiplatform.api.engine.host.Admission;
import com.ash.drishtiplatform.api.engine.host.AskPool;
import com.ash.drishtiplatform.api.engine.host.AnswerCache;
import com.ash.drishtiplatform.api.engine.host.AnswerSpill;
import com.ash.drishtiplatform.api.engine.host.KeptImages;
import com.ash.drishtiplatform.api.engine.host.Lifecycles;
import com.ash.drishtiplatform.api.engine.host.Budget;
import com.ash.drishtiplatform.api.engine.host.EngineFile;
import com.ash.drishtiplatform.api.engine.host.EngineInstance;
import com.ash.drishtiplatform.api.engine.host.EngineJar;
import com.ash.drishtiplatform.api.engine.host.EngineLib;
import com.ash.drishtiplatform.api.engine.host.HostContext;
import com.ash.drishtiplatform.api.engine.host.HostControl;
import com.ash.drishtiplatform.api.engine.host.Params;
import com.ash.drishtiplatform.api.engine.host.Problem;
import com.ash.drishtiplatform.api.engine.host.Sessions;
import com.ash.drishtiplatform.api.engine.host.StartChecks;
import com.ash.drishtiplatform.api.engine.host.Watchdog;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * One engine id on this node: its JAR's registration, its engine file, the start checks' verdict, the binding of its inputs, and (when it
 * may run) its instance with its lifecycle (init, start, suspend, resume, shutdown; engine specification 7.1), its sessions per snapshot and
 * per viewer (7.2, 8.6 rule 7), its admission, budget and work folder. {@link #ask} is the one way a request reaches the engine: access,
 * visibility, parameters, snapshot, session, control and the output gate are the host's, every time.
 */
public final class HostedEngine implements AutoCloseable {

    /**
     * Guards the swap of a generation's fields (instance, sessions, images, threads): held for field reads and writes only, never across a
     * call of the engine's code (review D2: no engine code under a kernel lock; a ReentrantLock: synchronized would pin a virtual thread).
     */
    private final java.util.concurrent.locks.ReentrantLock lock = new java.util.concurrent.locks.ReentrantLock();

    /** One data-version look at a time (it runs asks and preparations: a ReentrantLock, as synchronized would pin a virtual thread). */
    private final java.util.concurrent.locks.ReentrantLock looking = new java.util.concurrent.locks.ReentrantLock();

    /** A request as the host takes it: outputs, parameters, snapshot dimensions, the class, and whether its tables go to live and stored outputs. */
    public record Ask(List<String> outputs, Map<String, Object> params, Map<String, String> snapshot, RequestClass requestClass, boolean publish) {

        public Ask {
            outputs = List.copyOf(outputs == null ? List.of() : outputs);
            params = params == null ? Map.of() : params;
            snapshot = snapshot == null ? Map.of() : snapshot;
            requestClass = requestClass == null ? RequestClass.INTERACTIVE : requestClass;
        }
    }

    /** What the host writes to the audit log: one line per ask, transition and refusal. */
    @FunctionalInterface
    public interface Auditor {
        void record(String actor, String action, String target, String details);
    }

    private final String id;
    private final EngineLib.Entry entry;
    private final EngineFile file;
    private final String fileProblem;
    private final EngineHostSettings settings;
    private final KindData data;
    private final WhereCompiler wheres;
    private final Outputs outputs;
    private final Auditor audit;
    private final InputBinder.Binding binding;
    private final List<Problem> problems = new ArrayList<>();
    private final Map<String, RowRule> compiledWheres = new LinkedHashMap<>();
    private final AtomicLong hostRefused = new AtomicLong();
    private final AtomicLong rowsIn = new AtomicLong();
    private final Map<String, ViewerAccess> viewers = new ConcurrentHashMap<>();
    private final Map<String, ViewerAccess> askers = new ConcurrentHashMap<>();   // request id to the person it runs for, while it runs (the function catalogue's forRequest)
    private final Map<Sessions.Key, LakeInputs> inputsByKey = new ConcurrentHashMap<>();
    private volatile String isolation = "per-viewer";
    private volatile EngineInstance instance;
    /**
     * The generation's lifecycle gate (review D2): its own daemon thread, {@code drishti-engine-<id>-life}, on which create, init, start,
     * suspend, resume and shutdown of the engine run, each bounded by {@code limits.start-timeout}. A new generation has a new gate.
     */
    private volatile Lifecycles gate;
    /** The lifecycle transition running now, one at a time (a second is {@code ENG-5020} at once; a switch-off is never refused). */
    private final AtomicReference<Busy> busy = new AtomicReference<>();
    /** A transition running: which and since when. */
    private record Busy(String step, long since) {}
    /** Moves on at each switch-off: a boot whose create returns after it is discarded (its engine shut down, never used). */
    private final AtomicLong generation = new AtomicLong();
    /** The gates of lifecycle calls given up on after their bound (ENG-1017): while one still runs, its thread is left (counted). */
    private final List<Lifecycles> lateGates = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Why the last start failed before an instance existed (its create refused or late), in words; null otherwise. */
    private volatile String startFailure;
    /** The code of the last start's failure ({@code ENG-1017} late, {@code ENG-1009} not made, the engine's own), null when it did not fail. */
    private volatile String failureCode;
    /**
     * The instance switched off while a call still held it (item 7.2): Admin reads "off" at once, and the engine's own shutdown runs in
     * the generation's release, after the last call and after its sessions closed, never under a running ask.
     */
    private volatile EngineInstance switchedOff;
    /** The host's hook for each new instance (the health board registers it at its creation, so Health reads "starting" from the first second). */
    private volatile java.util.function.Consumer<EngineInstance> onInstance = x -> { };
    /** A data-version look dispatched and not ended (one at a time; the host's watch thread never runs it itself, review D3). */
    private final AtomicBoolean lookDispatched = new AtomicBoolean();
    /** The schedule triggers whose asks run now (a fire while the last still runs is skipped, said in the log). */
    private final Set<Object> firing = ConcurrentHashMap.newKeySet();
    private volatile HostContext context;
    /** The host's worker supervisor (Drishti's one), or null: no workers are offered. */
    private volatile Supervisor supervisor;
    /** Each start's own key at the supervisor ({@code <id>#<n>}): a late release of an old generation never stops a newer one's workers. */
    private volatile String workersKey = "";
    private final java.util.concurrent.atomic.AtomicInteger workerStarts = new java.util.concurrent.atomic.AtomicInteger();
    private volatile Sessions sessions;
    /**
     * The engine's slice of the host's engines pool (design S2, section 4): its floor (its own, always given), its ceiling (with the loan
     * from the pool) and the pool; set by the host at its start, before any generation is made ({@link #slice}).
     */
    private volatile Slice slice;
    /** The live generation's budget: a slice of the engines pool, wired to its sessions' yields; null before the first start. */
    private volatile Budget budget;
    /** The snapshots pinned now (newest first), and the newest date they were derived from (a look re-pins only when it moves). */
    private volatile String pinnedFor = "";

    /** An engine's slice: its floor and ceiling in bytes, the pool it borrows from, and how they were resolved, in words. */
    public record Slice(long floor, long ceiling, com.ash.drishtiplatform.api.engine.host.BudgetPool pool, String words) {}
    /** The engine's kept images (ENGINE_SPEC 18 rule 8): {@code <data>/engines/<id>/kept}, mapped through the kernel's FileMaps. */
    private volatile KeptImages kept;
    /** This engine's kept files on disk, made at its first start in this process (its start scan) and kept across generations (V1). */
    private volatile com.ash.drishtiplatform.api.engine.host.KeptDisk keptDisk;
    private volatile com.ash.drishtiplatform.api.engine.host.BuildQueue buildQueue;
    /** The calls of the live generation (review D1): each ask that leases a session is counted; a switch-off drains them, then pins. */
    private volatile CallsInFlight calls = new CallsInFlight();
    /** Generations switched off while a call still held them: their sessions and images stay mapped until it ends (owner Q1). */
    private final List<CallsInFlight> pinned = new java.util.concurrent.CopyOnWriteArrayList<>();
    /**
     * The host's answer cache (engine specification 13 rule 6), one for every engine of the host (null: off): a final answer kept by its
     * stamp (engine version, descriptor, options, the input stamps of the session that answered, the request with its visibility
     * signature), so a kept answer is served only to the same question, from the same viewer's rows, over the same data. This engine's
     * entries leave when an instance starts or shuts down (an options change is a new instance), when their session closes or goes stale.
     */
    private final AnswerCache answers;
    /** Writes a big answer to a file and reads it in place (null: spilling off); the cache's eviction hook deletes the file. */
    private final AnswerSpill spill;
    private final AtomicLong cacheHits = new AtomicLong();
    private final AtomicLong cacheMisses = new AtomicLong();
    /** The heaviest answer the cache refused lately (M1b: refused bytes are demand), and when; the hook tells the host to share again. */
    private final AtomicLong unmetBytes = new AtomicLong();
    private volatile long unmetAt;
    private volatile Runnable refused;
    /** The session key of the request on this thread: the input stamps a stamp names are that session's own (never another viewer's). */
    static final ScopedValue<Sessions.Key> ASKING = ScopedValue.newInstance();     // scoped values (Java 25): bound for the ask's extent
    static final ScopedValue<RequestClass> ASKING_CLASS = ScopedValue.newInstance();   // the class of the request on this ask thread (a build waits as it does)
    /** A snapshot being prepared (a {@code prepare} ask running): since when, its control (the engine's stage words) and its end. */
    private record Preparing(Instant since, java.util.concurrent.atomic.AtomicReference<HostControl> control,
            java.util.concurrent.CompletableFuture<Void> done) {}

    /** The snapshots being prepared now: an interactive ask of one waits at most the open wait, then is told "preparing" (7.2 rule 5). */
    private final Map<Snapshot, Preparing> preparing = new ConcurrentHashMap<>();
    /** The preparation this thread runs (its own ask never waits for itself). */
    private static final ThreadLocal<Preparing> PREPARER = new ThreadLocal<>();
    /**
     * The snapshot word of a named ask for the business date before the newest ({@code snapshot: { date: previous }}, i9a): the date a
     * "Why it moved" compares the newest with, prepared after the newest into its kept image and kept open beside it ({@code hot: 2}).
     */
    static final String PREVIOUS = "previous";
    /** The snapshots of the date before being prepared now: readiness never waits for them (the newest answers meanwhile). */
    private final Set<Snapshot> warming = ConcurrentHashMap.newKeySet();

    /** The session being asked on this thread: its own inputs stamp the answer (a stale session and its successor share a key). */
    static final ScopedValue<com.ash.drishtiplatform.api.engine.Session> ASKING_SESSION = ScopedValue.newInstance();
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(HostedEngine.class);
    /** How many of the instance's log lines are already in the server's log. */
    private final java.util.concurrent.atomic.AtomicInteger logged = new java.util.concurrent.atomic.AtomicInteger();
    private volatile Admission admission;
    private volatile ExecutorService executor;
    /** The generation's ask and open threads (the library's {@link AskPool}); ended by {@link #release} with the generation. */
    private volatile AskPool askPool;
    /** The host's one watchdog (given by the host before the first start; null in a test that makes an engine alone). */
    private volatile Watchdog watchdog;
    /** Session leases taken and given back by the asks (each exactly once: the hand-off's proof reads both). */
    private final AtomicLong leasesTaken = new AtomicLong();
    private final AtomicLong leasesClosed = new AtomicLong();
    /** A test's request bound per ask ({@code null}: the engine file's {@code limits.request-seconds}, whole seconds, at least one). */
    volatile java.util.function.Supplier<Duration> requestBound;
    private volatile String by = "";
    private volatile Instant since = Instant.now();

    HostedEngine(String id, EngineLib.Entry entry, EngineFile file, String fileProblem, EngineHostSettings settings, KindData data,
            KindContracts contracts, WhereCompiler wheres, Outputs outputs, Auditor audit, Set<String> visibilityRules, AnswerCache answers, AnswerSpill spill) {
        this.id = id;
        this.answers = answers;
        this.spill = spill;
        this.entry = entry;
        this.file = file;
        this.fileProblem = fileProblem;
        this.settings = settings;
        this.data = data;
        this.wheres = wheres;
        this.outputs = outputs;
        this.audit = audit;
        Descriptor d = descriptor();
        if (fileProblem != null) {
            problems.add(new Problem("ENG-1010", fileProblem));
        }
        if (d != null && file != null && entry.jar() != null && entry.state() != EngineLib.State.BLOCKED) {
            StartChecks.Verdict v = StartChecks.check(entry.jar(), entry.engine(), file, settings.trust(), settings.kitMajor(), FileLicence.read(settings.licenceFile()));
            problems.addAll(v.problems());
            isolation = v.isolation() == null ? "per-viewer" : v.isolation();
            if (!visibilityRules.contains(file.access().visibility())) {
                problems.add(new Problem("ENG-1010", id + ": access.visibility names " + file.access().visibility() + ", which is not a rule of this host; "
                        + "its rules are " + new java.util.TreeSet<>(visibilityRules)));
            }
            this.binding = InputBinder.bind(d, file, contracts, data::serves);
            problems.addAll(binding.problems());
            file.inputs().forEach((name, b) -> {
                if (b.where() != null && !b.where().isBlank()) {
                    try {
                        compiledWheres.put(name, wheres.compile(b.where()));
                    } catch (IllegalArgumentException e) {
                        problems.add(new Problem("ENG-1010", id + ": inputs." + name + ".where: " + e.getMessage()));
                    }
                }
            });
        } else {
            this.binding = new InputBinder.Binding(Map.of(), List.of());
        }
    }

    // ------------------------------------------------------------------------------------------------------------- what it is

    public String id() {
        return id;
    }

    /** The descriptor, or null when no JAR registers the id (not installed) or it could not be read. */
    public Descriptor descriptor() {
        return entry.engine() == null ? null : entry.engine().descriptor();
    }

    public EngineLib.Entry entry() {
        return entry;
    }

    /** The engine file, or null when there is none (not configured) or it is not valid ({@link #problems}). */
    public EngineFile file() {
        return file;
    }

    public InputBinder.Binding binding() {
        return binding;
    }

    /** What blocks the engine besides the lib folder's own state (the file, the start checks, the binding); empty: it may start. */
    public List<Problem> problems() {
        return List.copyOf(problems);
    }

    /** True when the engine may run here: installed, configured, every check passed. */
    public boolean startable() {
        return (entry.state() == EngineLib.State.RUNNING || entry.state() == EngineLib.State.OFF) && file != null && problems.isEmpty();
    }

    /** The engine file's switch. */
    public boolean enabled() {
        return file != null && file.enabled();
    }

    /** The state in Admin's words: running, suspended, off, failed, shut down, not configured, not installed, blocked. */
    public String state() {
        if (entry.state() == EngineLib.State.NOT_INSTALLED || entry.state() == EngineLib.State.NOT_CONFIGURED) {
            return entry.state().words();
        }
        if (entry.state() == EngineLib.State.BLOCKED || !problems.isEmpty()) {
            return "blocked";
        }
        EngineInstance i = current();
        if (i == null) {
            return booting() ? "starting" : startFailure != null ? "failed" : "off";
        }
        return switch (i.state()) {
            case RUNNING -> "running";
            case SUSPENDED -> "suspended";
            case FAILED -> "failed";
            case SHUTDOWN -> "off";
            case NEW, INITIALISED -> "starting";
        };
    }

    /**
     * The live instance: null when there is none, or when it was switched off and only waits for its last call to end before the engine's
     * own shutdown runs (item 7.2: Admin reads "off" from the first moment, and no ask reaches it).
     */
    private EngineInstance current() {
        EngineInstance i = instance;
        return i != null && i == switchedOff ? null : i;
    }

    /** True while a start (create, init, start) runs and its bound has not passed. */
    boolean booting() {
        Busy b = busy.get();
        return b != null && ("start".equals(b.step()) || "init".equals(b.step()));     // a late one ends FAILED and clears it
    }

    /** "<engine> is starting (12 s)" while a start runs, else null. */
    private String startingWords() {
        Busy b = busy.get();
        if (!booting() || b == null) {
            return null;
        }
        return id + " is starting (" + Duration.ofNanos(System.nanoTime() - b.since()).toSeconds() + " s)";
    }

    /** Lifecycle calls of this engine given up on after their bound ({@code ENG-1017}) whose threads still run (left, daemon). */
    public int stuckStarts() {
        lateGates.removeIf(g -> !g.stuck());
        return lateGates.size();
    }

    /** A lifecycle call given up on: its gate counted while its thread still runs. */
    private void late(EngineException e, Lifecycles g) {
        if ("ENG-1017".equals(e.code()) && g != null && !lateGates.contains(g)) {
            lateGates.add(g);
        }
    }

    /** The host's hook for each new instance: called once, as the instance is made, before its init runs. */
    void onInstance(java.util.function.Consumer<EngineInstance> hook) {
        onInstance = hook == null ? x -> { } : hook;
    }

    /** Why it is in its state, in words (empty for running). */
    public String words() {
        if (entry.state() != EngineLib.State.RUNNING && entry.state() != EngineLib.State.OFF) {
            return entry.words();
        }
        if (!problems.isEmpty()) {
            return problems.get(0).words();
        }
        EngineInstance i = current();
        if (i == null) {
            String starting = startingWords();
            return starting != null ? starting : startFailure != null ? startFailure : id + " is switched off";
        }
        if (i.starting() || i.state() == LifecycleState.NEW || i.state() == LifecycleState.INITIALISED) {
            String starting = startingWords();
            return starting == null ? "" : starting;
        }
        if (i.state() == LifecycleState.SUSPENDED) {
            return i.suspendedBecause();
        }
        return i.state() == LifecycleState.FAILED ? i.failure() : "";
    }

    /** The code of the state's words ({@code ENG-1014}, {@code ENG-5034}), or null. */
    public String code() {
        if (entry.state() != EngineLib.State.RUNNING && entry.state() != EngineLib.State.OFF) {
            return entry.code();
        }
        if (!problems.isEmpty()) {
            return problems.get(0).code();
        }
        EngineInstance i = current();
        if (i != null && i.quarantined()) {
            try {
                i.admit();                                              // refuses with the instance's own quarantine code: ENG-5027 (the virtual machine) or ENG-5026 (a request that did not stop)
            } catch (EngineException e) {
                return e.code();
            }
            return "ENG-5027";
        }
        return "failed".equals(state()) ? failureCode : null;
    }

    public LifecycleState lifecycle() {
        EngineInstance i = current();
        return i == null ? LifecycleState.SHUTDOWN : i.state();
    }

    /** The instance's health (the host's correction of the engine's own verdict), or DOWN with the state's words when there is none. */
    public Health health() {
        EngineInstance i = current();
        if (i == null) {
            String w = words();
            Health down = Health.down(Instant.now(), w == null || w.isBlank() ? state() : w);
            return instance == null ? down : withNotes(down);         // switched off, a call still running: its pinned memory said
        }
        return withNotes(i.health());
    }

    /** Host-supplied reason lines added to every live engine's health (the linear-algebra binding), set once by the host; none by default. */
    private volatile java.util.function.Supplier<List<String>> hostNotes = List::of;

    public void hostNotes(java.util.function.Supplier<List<String>> notes) {
        hostNotes = notes == null ? List::of : notes;
    }

    /** Where an answer's data quality findings go (engine API 0.1.12; the server's data quality), set once by the host; nowhere by default. */
    private volatile java.util.function.Consumer<List<com.ash.drishtiplatform.api.engine.Finding>> findings = f -> { };

    public void findings(java.util.function.Consumer<List<com.ash.drishtiplatform.api.engine.Finding>> sink) {
        findings = sink == null ? f -> { } : sink;
    }

    /**
     * The engine's verdict with the host's additive reason lines (i9a, no SPI change): each snapshot being prepared as "preparing 2026-09-30"
     * (the first ask of it waits for the preparation, so the reason says why), then the host's notes. The state is never changed here.
     */
    private Health withNotes(Health h) {
        List<String> extra = new ArrayList<>();
        preparing.keySet().stream().map(sn -> "preparing " + sn.text()).sorted().forEach(extra::add);
        extra.addAll(calls.notes());                                    // switching off: calls in flight (review D1)
        pinned.forEach(g -> extra.addAll(g.notes()));                   // switched off, a call still running: memory pinned (owner Q1)
        EngineInstance i = current();
        if (i != null && i.quarantined() && i.failure() != null && i.failure().startsWith("out of memory")) {
            extra.add("out of memory met in a call of " + id + "; the cause may be elsewhere");   // owner Q4
        }
        int stuck = stuckStarts();
        if (stuck > 0) {
            extra.add(stuck + " lifecycle call" + (stuck == 1 ? "" : "s") + " of " + id + " did not end within its bound; "
                    + (stuck == 1 ? "its thread is" : "their threads are") + " left running");
        }
        extra.addAll(hostNotes.get());
        if (extra.isEmpty()) {
            return h;
        }
        List<String> all = new ArrayList<>(h.reasons());
        for (String x : extra) {
            if (!all.contains(x)) {
                all.add(x);
            }
        }
        return new Health(h.state(), all, h.checkedAt());
    }

    /** The engine's counters, or empty when there is no instance. */
    public EngineStats stats() {
        EngineInstance i = current();
        return i == null ? EngineStats.empty(Instant.now()) : i.stats();
    }

    /** Requests the host refused before the engine (suspended, not permitted, over the admission limit): the host's own counter (7.5 rule 2). */
    public long refusedByHost() {
        return hostRefused.get();
    }

    public long rowsDelivered() {
        return rowsIn.get();
    }

    public long memoryBytes() {
        Sessions s = sessions;
        return s == null ? 0 : s.memoryBytes();
    }

    /** Sets this engine's slice of the engines pool (the host, at its start, before any generation is made). */
    void slice(Slice s) {
        slice = s;
    }

    /** The host found no room in the engines pool for this engine's explicit {@code memory-mb} ({@code ENG-1016}): off in words. */
    void noRoom(String words) {
        problems.add(new Problem("ENG-1016", words));
    }

    /** This engine's slice of the engines pool, or null before the host's start. */
    public Slice slice() {
        return slice;
    }

    /**
     * The engine's memory as Admin shows it (design S2): its floor and ceiling, what it holds now, what of that it borrowed from the pool
     * over its floor, its peak, how many reservations fitted only after something was given back and the last one's words, its refusals,
     * the snapshots pinned; empty before the host gave it a slice.
     */
    public Map<String, Object> budgetView() {
        Slice sl = slice;
        if (sl == null) {
            return Map.of();
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("floorBytes", sl.floor());
        m.put("ceilingBytes", sl.ceiling() == Long.MAX_VALUE ? null : sl.ceiling());
        m.put("how", sl.words());
        Budget b = budget;
        boolean live = b != null && current() != null && current().state() != LifecycleState.SHUTDOWN;
        m.put("usedBytes", live ? b.used() : 0L);
        m.put("borrowedBytes", live ? b.borrowed() : 0L);
        m.put("peakBytes", b == null ? 0L : b.peak());
        m.put("yields", b == null ? 0L : b.yields());
        m.put("lastYield", b == null ? "" : b.lastYield());
        m.put("refusals", b == null ? 0L : b.refusals());
        m.put("memoryBytes", live ? memoryBytes() : 0L);                // what the sessions weigh (heap), beside what is reserved
        KeptImages k = kept;
        m.put("mappedBytes", live && k != null ? k.bytes() : 0L);       // the kept images mapped: node RAM outside the heap, never in the slice
        Supervisor sup = supervisor;
        m.put("workersRamBytes", live && sup != null ? sup.ramBytes(workersKey) : 0L);   // the engine's worker processes (their resident set): outside the heap and the slice
        Sessions s = sessions;
        m.put("pinned", s == null || !live ? List.of() : s.pinned().stream().map(Snapshot::text).toList());
        return m;
    }

    /**
     * Pins the shared sessions of the newest dates the engine file names ({@code snapshot.pinned: { date: [latest, previous] }}, design S2):
     * they stay while any warm session exists and yield last. Set at the start and again whenever the newest date moves; a date that
     * leaves the list is warm from then on. No {@code pinned} key: nothing is pinned.
     */
    private void pinNewest() {
        Sessions s = sessions;
        Descriptor d = descriptor();
        if (s == null || d == null || file == null) {
            return;
        }
        Descriptor.Dimension dim = d.snapshot().stream().filter(x -> "date".equals(x.type())).findFirst().orElse(null);
        List<String> words = dim == null ? List.of() : file.snapshot().pinnedOf(dim.name());
        if (words.isEmpty()) {
            return;
        }
        Optional<LocalDate> newest = latestDate();
        String key = newest.map(LocalDate::toString).orElse("");
        if (key.equals(pinnedFor)) {
            return;
        }
        List<Snapshot> pins = new ArrayList<>();
        for (String w : words) {
            Optional<LocalDate> date = "latest".equals(w) ? newest : previousDate();
            if (date.isPresent()) {
                try {
                    Snapshot snap = snapshot(d, Map.of(dim.name(), date.get().toString()));
                    if (!pins.contains(snap)) {
                        pins.add(snap);
                    }
                } catch (EngineException e) {
                    LOG.info("engine {}: {} not pinned: {}", id, date.get(), e.getMessage());   // another snapshot dimension has no value
                }
            }
        }
        s.pin(pins);
        pinnedFor = key;
    }

    /** Bytes kept mapped for calls that were running when the engine was switched off (owner Q1: pinned until they end or the node restarts). */
    public long pinnedBytes() {
        return pinned.stream().mapToLong(CallsInFlight::pinnedBytes).sum();
    }

    /** Calls still running in generations already switched off (their sessions and images pinned). */
    public int pinnedCalls() {
        return pinned.stream().mapToInt(CallsInFlight::held).sum();
    }

    /** The live generation's admission (package: the tests read each class's limit). */
    Admission admission() {
        return admission;
    }

    /** Session leases taken and closed by asks since this object was made (package: equal once every ask has ended). */
    long[] leaseCounts() {
        return new long[] {leasesTaken.get(), leasesClosed.get()};
    }

    /** The stacks of this engine's requests that did not stop at their deadline plus the cancel latency and are still running (each headed with the id). */
    public List<String> stuckRequests() {
        Watchdog w = watchdog;
        String head = id + ": ";
        return w == null ? List.of() : w.stuckWords().stream().filter(x -> x.startsWith(head)).map(x -> x.substring(head.length())).toList();
    }

    /** The live generation's context (package: the tests ask its worker seam). */
    HostContext context() {
        return context;
    }

    /** The person a request in flight on this engine runs for (the function catalogue's {@code forRequest}); empty once it has ended. */
    public Optional<ViewerAccess> viewerOf(String requestId) { return Optional.ofNullable(askers.get(requestId)); }

    /** The live generation's calls (package: the tests hold a call through it). */
    CallsInFlight calls() {
        return calls;
    }

    /** The engine's own log lines (its context's log) into the server's log, each once, as they are written. */
    private void forwardLog() {
        HostContext c = context;
        if (c == null) {
            return;
        }
        int from = logged.get();
        List<String> lines = c.logLines(from);                         // only what is new since the last look
        for (int i = 0; i < lines.size(); i++) {
            if (logged.compareAndSet(from + i, from + i + 1)) {
                LOG.info("engine {}: {}", id, lines.get(i));
            }
        }
    }

    /** The host's hook for a refused answer (it shares the answers' total again at once). */
    void onRefused(Runnable r) {
        refused = r;
    }

    /** An answer of {@code bytes} did not fit this engine's share: counted as demand for a minute, and the host is told. */
    void unmet(long bytes) {
        unmetBytes.accumulateAndGet(bytes, Math::max);
        unmetAt = System.currentTimeMillis();
        Runnable r = refused;
        if (r != null) {
            r.run();
        }
    }

    /** The heaviest answer refused in the last minute, in bytes (0 after it: no state to clear). */
    public long unmet() {
        if (System.currentTimeMillis() - unmetAt > 60_000) {
            unmetBytes.set(0);
            return 0;
        }
        return unmetBytes.get();
    }

    /** This engine's part of the answer cache for Admin, Caches: entries, bytes, hits and misses since the start (zeros when off). */
    public long[] answerCache() {
        long[] mine = answers == null ? new long[2] : answers.of(id);
        return new long[] {mine[0], mine[1], cacheHits.get(), cacheMisses.get()};
    }

    /** Drops this engine's kept answers ({@code date} null: all; else those of snapshots of that business date); the next asks run again. */
    public void purgeAnswers(LocalDate date) {
        if (answers != null) {
            String d = date == null ? null : ",date=" + date + ",";
            answers.removeIf(k -> k.engine().equals(id) && (d == null || ("," + k.snapshot() + ",").contains(d)));
        }
    }

    /**
     * Data of {@code kind} was written by this server (a capture's publish): when this engine binds the kind, the data-version look runs now
     * instead of at its next poll (ENGINE_SPEC 9.3 rule 5), the one way the host learns that inputs changed. The writer tells the kind's
     * connectors first ({@code SourceRegistry.written}), so the sources report the new commit's version: a session that read the kind
     * before is stale by that look (it answers, noted, until its successor is ready). True when it binds the kind.
     */
    public boolean inputsChanged(String kind) {
        if (binding.inputs().values().stream().noneMatch(b -> b.kinds().contains(kind))) {
            return false;
        }
        lookAtDataVersions();
        return true;
    }

    public int sessionsOpen() {
        Sessions s = sessions;
        return s == null ? 0 : s.keys().size();
    }

    public String isolation() {
        return isolation;
    }

    EngineInstance instance() {
        return current();
    }

    /** The engine JAR's class loader (its own, under the JDK); a module's Python engine (no class of its own): its source's loader; null when not installed. */
    public ClassLoader engineClassLoader() {
        Class<?> t = entry.engine() == null ? null : entry.engine().type();
        return entry.engine() == null ? null : t != null ? t.getClassLoader() : entry.jar() == null ? null : entry.jar().classLoader();
    }

    // ------------------------------------------------------------------------------------------------------------- the lifecycle

    /**
     * The lifecycle (review D2, I9B_KERNEL_STATE_DESIGN section 1): no engine code runs on the caller's thread or under a lock of the host.
     * Each generation has its own gate ({@link Lifecycles}: one daemon thread, made before any class of the engine is touched); create,
     * init, start, suspend, resume and shutdown run there, each bounded by {@code limits.start-timeout}. A call still running at its bound
     * is late: the generation is FAILED in words ({@code ENG-1017}), its thread is left and counted ({@link #stuckStarts}), and the next
     * start is a new generation on a new gate. One transition at a time: a second is {@code ENG-5020} at once; a switch-off is never refused.
     */
    private void enter(String step) throws EngineException {
        Busy mine = new Busy(step, System.nanoTime());
        if (!busy.compareAndSet(null, mine)) {
            Busy b = busy.get();
            String doing = b == null ? "busy" : switch (b.step()) {
                case "init", "start" -> "starting";
                case "suspend" -> "suspending";
                case "resume" -> "resuming";
                default -> "in " + b.step();
            };
            long s = b == null ? 0 : Duration.ofNanos(System.nanoTime() - b.since()).toSeconds();
            throw new EngineException("ENG-5020", Kind.REFUSED, id + " is " + doing + " (" + s + " s); ask again", Map.of("step", step), null);
        }
    }

    private void leave() {
        busy.set(null);
    }

    /** A new instance, initialised (NEW to INITIALISED); refused when the engine may not run or an instance is live. */
    public void init(String actor) throws EngineException {
        enter("init");
        try {
            initNow(actor);
        } finally {
            leave();
        }
    }

    /** INITIALISED to RUNNING; from nothing, after a shutdown or after a failure (a new generation) a new instance is made first. Bounded. */
    public void start(String actor) throws EngineException {
        enter("start");
        try {
            startNow(actor);
        } finally {
            leave();
        }
    }

    /**
     * The host's start of this engine (review D2): the start runs on a thread of its own, so the server's start never waits for engine
     * code; this returns at once. Health and Admin read "starting (N s)" meanwhile, then running, or failed in words.
     */
    void boot() {
        try {
            enter("start");
        } catch (EngineException e) {
            return;                                                     // a transition runs already
        }
        background("boot", () -> {
            try {
                startNow("");
            } catch (EngineException e) {
                LOG.warn("engines: {} did not start: {} {}", id, e.code(), e.getMessage());
            } catch (RuntimeException e) {
                LOG.warn("engines: {} did not start: {}", id, e.toString());
            } finally {
                leave();
            }
        });
    }

    private void startNow(String actor) throws EngineException {
        failureCode = null;
        try {
            startGeneration(actor);
        } catch (EngineException e) {
            failureCode = e.code();
            throw e;
        }
    }

    private void startGeneration(String actor) throws EngineException {
        EngineInstance now = current();
        if (now != null && now.state() == LifecycleState.FAILED) {
            shutdown(actor);                                            // a failed or quarantined generation released; the start is a new one
            now = null;
        }
        if (now == null || now.state() == LifecycleState.SHUTDOWN) {
            initNow(actor);
            now = instance;
        }
        EngineInstance i = now;
        try {
            transition(actor, "start", i::start);
        } catch (EngineException e) {
            late(e, gate);
            throw e;
        } finally {
            onInstance.accept(i);                                       // the board polls again at once: RUNNING is never answered with the stale verdict of NEW
        }
        pinNewest();                                                    // the newest dates' shared sessions yield last (design S2)
        prepareOn("start", null);                                       // 9.3: after RUNNING, the newest snapshot prepared before any user asks
    }

    /** Ask threads of a request class that {@code limits.concurrent} does not name (it is unlimited there): lazily made, never queued. */
    static final int UNNAMED_CLASS_ASKS = 64;

    /** The ask threads of an engine: the sum of {@code limits.concurrent} over the three classes, an unnamed class counting {@link #UNNAMED_CLASS_ASKS}. */
    static int askThreadsFor(Map<String, Integer> concurrent) {
        int sum = 0;
        for (RequestClass c : RequestClass.values()) {
            Integer n = concurrent.get(c.name().toLowerCase(java.util.Locale.ROOT));
            sum += n == null ? UNNAMED_CLASS_ASKS : n;
        }
        return sum;
    }

    /** The host's one watchdog: given before the first start; each generation's instance is watched by it (MK-2). */
    void watchdog(Watchdog w) {
        this.watchdog = w;
    }

    /** The host's table files (null: this engine's {@code tableFiles()} is NONE); given before the first start. */
    void tableFiles(TableFileWiring w) {
        this.tableWiring = w;
    }

    private volatile TableFileWiring tableWiring;
    /** Each live generation's table-file budget, by its slice's budget: leaves with it. */
    private final java.util.Map<Budget, TableFileWiring.Wired> tables = new java.util.concurrent.ConcurrentHashMap<>();

    /** The host's one worker supervisor (null: this engine is offered no workers); given before the first start. */
    void workerCap(com.ash.drishtiplatform.framework.common.support.WorkerCap c) {
        this.workerCap = c;
    }

    private volatile com.ash.drishtiplatform.framework.common.support.WorkerCap workerCap;

    void supervisor(Supervisor s) {
        this.supervisor = s;
    }

    private void initNow(String actor) throws EngineException {
        if (!startable()) {
            throw new EngineException(code() == null ? "ENG-5033" : code(), Kind.REFUSED, id + " cannot start: " + words());
        }
        EngineInstance now = current();
        if (now != null && now.state() != LifecycleState.SHUTDOWN) {
            throw new EngineException("ENG-5020", Kind.REFUSED, id + " is " + now.state() + "; init needs no live instance (shut it down first)");
        }
        long gen = generation.get();
        Descriptor d = descriptor();
        EngineJar jar = entry.jar();
        Duration bound = file.limits().startTimeout();
        Lifecycles life = new Lifecycles(id);                           // its thread made before any class of the engine is touched
        startFailure = null;
        Engine engine;
        try {
            engine = life.call("create", bound, () -> create(jar), this::discard);
        } catch (EngineException e) {
            late(e, life);
            life.close();                                               // a late create ends on its own thread: the engine shut down there
            startFailure = e.getMessage();
            if (audit != null) {
                audit.record(actor == null ? "" : actor, "engine-init-failed", "engine/" + id, "NEW: " + e.code() + " " + e.getMessage());
            }
            throw e;
        }
        SortedMap<String, Object> options = Params.options(d, file.options());
        Path work = settings.workRoot().resolve(id);
        try {
            Files.createDirectories(work);
        } catch (java.io.IOException e) {
            life.close();
            discard(engine);
            throw new EngineException("ENG-1009", Kind.FAILED, id + ": its work folder " + work + " cannot be made: " + e.getMessage(), Map.of(), e);
        }
        int threads = file.limits().threads() > 0 ? file.limits().threads() : Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
        ExecutorService ex = Executors.newFixedThreadPool(threads, Thread.ofPlatform().daemon(true).name("drishti-engine-" + id + "-", 0).factory());
        Slice sl = slice;
        if (sl == null) {                                               // a host always sets it; never a share of the heap read here (G7)
            life.close();
            ex.shutdownNow();
            discard(engine);
            throw new EngineException("ENG-1016", Kind.FAILED, id + " has no memory slice: the host sets one at its start");
        }
        AskPool askThreads = new AskPool(id, askThreadsFor(file.limits().concurrent()), file.snapshot().hot() + 2);
        Budget b = sl.pool() == null ? new Budget(sl.floor()) : new Budget(sl.floor(), sl.ceiling(), sl.pool());
        Supervisor sup = supervisor;
        String wk = id + "#" + workerStarts.incrementAndGet();
        workersKey = wk;
        HostContext ctx = sup == null ? new HostContext(d, options, work, Clock.systemUTC(), ex, b, Map.of(), null, this::inputStamps)
                : new HostContext(d, options, work, Clock.systemUTC(), ex, b, Map.of(), null, this::inputStamps,
                        workerCap == null ? sup.workersFor(wk, work) : workerCap.wrap(sup.workersFor(wk, work)));
        TableFileWiring tw = tableWiring;
        TableFileWiring.Wired wired = tw == null ? null : tw.open(id, work);
        if (wired != null) {
            ctx.tableFiles(wired.files());
            tables.put(b, wired);
        }
        EngineInstance inst = new EngineInstance(id, engine, jar.classLoader(), life, bound, askThreads);
        Watchdog dog = watchdog;
        if (dog != null) {
            Descriptor.Limits dl = d.limits();
            inst.watchdog(dog, dl == null ? null : dl.cancelLatency(), file.limits().stuckRequests());
        }
        inst.onQuarantine(() -> quarantined(inst));
        lock.lock();
        try {
            if (generation.get() != gen) {                              // switched off while it was made: never used
                b.leave();
                if (wired != null) {
                    tables.remove(b);
                    wired.leave();
                }
                ex.shutdownNow();
                askThreads.close();
                life.close();
                discard(engine);
                throw new EngineException("ENG-5020", Kind.REFUSED, id + " was switched off while it started");
            }
            gate = life;
            executor = ex;
            askPool = askThreads;
            context = ctx;
            calls = new CallsInFlight();                                 // a new generation: its own calls (an old one may still be pinned)
            admission = new Admission(file.limits().concurrent());
            instance = inst;
            switchedOff = null;
            sessions = new Sessions(inst, file.snapshot().hot(), file.snapshot().viewers(), this::inputsFor, this::sessionClosed);
            sessions.grace(Duration.ofSeconds(file.snapshot().graceSeconds()));   // snapshot.grace-seconds: the file's word, not the default
            Sessions pool = sessions;
            b.yielding(pool.asYield());                                 // a reservation that does not fit asks these sessions for room first
            // what the sessions weigh (memoryBytes: reserved or not) stays within the ceiling, or the pool when the slice names none:
            // warm sessions no call holds leave first, least recently used (memory always wins over hot and the grace)
            pool.target(Math.min(sl.ceiling(), sl.pool() == null ? sl.ceiling() : sl.pool().total()));
            budget = b;
            pinnedFor = "";
            String optionsHash = com.ash.drishtiplatform.api.engine.host.Stamping.options(options);
            var disk = new com.ash.drishtiplatform.api.engine.host.KeptDisk.Settings((long) file.limits().diskGb() << 30, file.limits().diskDates(), Duration.ofMinutes(10));
            var instance = KeptImages.instance(d.id(), d.version(), ctx.descriptorHash(), optionsHash);
            if (keptDisk == null) {                                     // the first start in this process: the start scan runs
                keptDisk = new com.ash.drishtiplatform.api.engine.host.KeptDisk(settings.keptRoot().resolve(id), instance, disk, java.time.Clock.systemUTC(), true);
            }
            keptDisk.settings(disk);
            keptDisk.instance(instance);
            kept = new KeptImages(keptDisk, d.id(), d.version(), ctx.descriptorHash(), optionsHash, session -> keyed(pool, session), HostedEngine::map, buildQueue,
                    () -> EngineBuilds.waiter(id, bound(ASKING_CLASS) == null ? RequestClass.BATCH : ASKING_CLASS.get(), openWait(bound(ASKING_CLASS)),
                            bound(ASKING) == null ? "" : ASKING.get().snapshot().text()), () -> budget);
            kept.room(keptRoom);                                        // the host's disk guard for the scratch rows of a build
            KeptImages images = kept;
            pool.onClose(images::release);                              // a closed session's leases end with it
            ctx.kept(images);
        } finally {
            lock.unlock();
        }
        onInstance.accept(inst);                                        // the health board reads "starting" from here
        logged.set(0);
        purgeAnswers(null);                                              // a new instance (a start, an options change) answers afresh
        try {
            transition(actor, "init", () -> inst.init(ctx));
        } catch (EngineException e) {
            late(e, life);
            throw e;
        } finally {
            onInstance.accept(inst);                                    // the board polls again at once: never "not initialised" from the poll made at NEW
        }
    }

    /** The engine made from its JAR (on the gate: the first run of its static initialisers). */
    private Engine create(EngineJar jar) throws EngineException {
        try {
            return jar.create(entry.engine());
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new EngineException("ENG-1009", Kind.FAILED, id + " could not be made from " + jar.path().getFileName() + ": " + e, Map.of(), e);
        }
    }

    /** An engine made but never used (its create returned late, or the engine was switched off meanwhile): shut down at once, at the boundary. */
    private void discard(Engine engine) {
        if (engine != null) {
            new EngineInstance(id, engine, engineClassLoader()).shutdown();   // through the instance: the one boundary for engine calls (G5)
        }
    }

    /** RUNNING to SUSPENDED: new requests refused at once (ENG-5023), those in flight drain within the cancel latency; state and sessions kept. */
    public void suspend(String actor, String why) throws EngineException {
        enter("suspend");
        try {
            EngineInstance i = require("suspend");
            Duration grace = cancelLatency();
            String reason = (why == null || why.isBlank() ? "suspended" : why) + (actor == null || actor.isBlank() ? "" : " (by " + actor + " at " + Instant.now() + ")");
            transition(actor, "suspend", () -> i.suspend(reason, grace, null));
        } finally {
            leave();
        }
    }

    /** SUSPENDED to RUNNING: nothing reloaded, the same answers as before. */
    public void resume(String actor) throws EngineException {
        enter("resume");
        try {
            EngineInstance i = require("resume");
            transition(actor, "resume", i::resume);
        } finally {
            leave();
        }
    }

    /** The descriptor's cancel latency (one second when it names none): the bounded wait of a suspend and of a switch-off. */
    private Duration cancelLatency() {
        Descriptor d = descriptor();
        return d == null || d.limits() == null || d.limits().cancelLatency() == null ? Duration.ofSeconds(1) : d.limits().cancelLatency();
    }

    /**
     * The switch-off (review D1, owner Q1; item 7.2): Admin reads "off" and new asks are refused at once ({@code ENG-5023}, "switching
     * off"); the calls in flight get the cancel latency to end, are cancelled through their controls, and get it again. The generation's
     * release (its sessions closed, then the engine's own shutdown, then its kept images unmapped and its threads ended) runs at once when
     * no call holds it; a call still running (one that ignores its cancel) holds it: it stays mapped, <b>pinned</b> ({@link #pinnedBytes},
     * said in the health), and is released when the last such call ends, never under it: the engine's shutdown never runs under its own
     * ask, and an unmap under a reading thread is a fault of the process. A start meanwhile is a new generation beside the pinned one. A
     * start still running (a stuck init) is not waited for: its own thread shuts the engine down when it returns. Never refused, harmless
     * twice. The live outputs are forgotten.
     */
    public void shutdown(String actor) {
        EngineInstance i;
        CallsInFlight held;
        Sessions s;
        KeptImages k;
        ExecutorService ex;
        AskPool threads;
        Lifecycles life;
        Budget bg;
        String wk;
        LifecycleState from;
        lock.lock();
        try {
            generation.incrementAndGet();                               // a create still running is discarded when it returns
            i = current();
            if (i == null || i.state() == LifecycleState.SHUTDOWN) {
                startFailure = null;
                return;
            }
            from = i.state();
            switchedOff = i;                                            // "off" from this moment (item 7.2)
            held = calls;
            s = sessions;
            k = kept;
            ex = executor;
            threads = askPool;
            life = gate;
            bg = budget;
            wk = workersKey;
        } finally {
            lock.unlock();
        }
        java.util.function.BooleanSupplier opening = () -> s != null && s.states().stream().anyMatch(x -> "opening".equals(x.state()));
        boolean idle = held.stop(cancelLatency(), opening);           // no new ask; bounded wait, cancel, bounded wait
        inputsByKey.clear();
        viewers.clear();
        purgeAnswers(null);
        by = actor == null ? "" : actor;
        since = Instant.now();
        if (actor != null && !actor.isBlank() && audit != null) {
            audit.record(actor, "engine-shutdown", "engine/" + id, from + " -> " + LifecycleState.SHUTDOWN);
        }
        if (!idle) {
            pinned.add(held);
            LOG.warn("engine {}: switched off with {} call(s) still running after twice its cancel latency; their sessions and kept images "
                    + "stay mapped (pinned) and its shutdown waits until they end", id, held.held());
        }
        held.releaseWhenIdle(release(i, s, k, ex, threads, life, held, true, bg, wk), () -> k == null ? 0 : k.bytes(), opening);
        outputs.forget(id);
    }

    /** The host's hook for an out-of-memory quarantine (the memory governor's level 2 runs once). */
    private volatile Runnable culprit;

    public void onCulprit(Runnable hook) {
        culprit = hook;
    }

    /** No new session opens until this time (epoch ms; 0: none): the governor's level 3. */
    private volatile long refuseOpensUntil;

    /** Level 3: new session opens are refused for {@code howLong}; open sessions are served. */
    public void refuseOpens(Duration howLong) {
        refuseOpensUntil = System.currentTimeMillis() + howLong.toMillis();
    }

    /** {@code ENG-5002} when opens are refused now and no session of {@code key} is open or opening (those are served). */
    private void refuseNewOpen(Sessions.Key key) throws EngineException {
        if (System.currentTimeMillis() >= refuseOpensUntil) {
            return;
        }
        Sessions s = sessions;
        if (s != null && s.states().stream().anyMatch(x -> x.key().equals(key))) {
            return;
        }
        throw new EngineException("ENG-5002", Kind.LIMIT, id + ": memory is short: no further date is opened now; ask again");
    }

    /** How far over its floor this engine is now, in bytes (the governor's order of engines); 0 when it has no slice. */
    public long overFloor() {
        return budgetView().get("borrowedBytes") instanceof Number n ? n.longValue() : 0;
    }

    /**
     * Level 2 of the memory governor: closes the sessions no call leases, least recently used first, then asks the rest for their warm
     * state, then closes the pinned ones no call holds; answers the bytes given back. A session a call holds is never taken.
     */
    public long yieldIdle(long bytes) {
        Sessions s = sessions;
        if (s == null) {
            return 0;
        }
        long gave = s.yieldWarm(bytes);
        if (gave < bytes) {
            gave += s.trim(bytes - gave);
        }
        if (gave < bytes) {
            gave += s.yieldPinned(bytes - gave);
        }
        return gave;
    }

    /**
     * An error of the virtual machine in a call quarantined {@code inst} (review D4, {@code ENG-5027}): on the thread that met it, its
     * sessions are abandoned (each closes when the call that holds it ends, never under it), new asks are refused, and the generation's
     * release runs when its last call ends: the sessions' memory and budget come back, the kept images are unmapped, the threads end. The
     * instance stays FAILED in words ("out of memory met in a call of ...") until an administrator starts it again (a new generation).
     */
    private void quarantined(EngineInstance inst) {
        if (instance != inst) {
            return;
        }
        if (inst.failure() != null && inst.failure().startsWith("out of memory")) {
            Runnable hook = culprit;
            if (hook != null) {
                hook.run();                                             // the governor's level 2, once (MK-3, K D4)
            }
        }
        CallsInFlight held = calls;
        Sessions s = sessions;
        KeptImages k = kept;
        ExecutorService ex = executor;
        AskPool threads = askPool;
        Budget bg = budget;
        java.util.function.BooleanSupplier opening = () -> s != null && s.states().stream().anyMatch(x -> "opening".equals(x.state()));
        boolean idle = held.stop(Duration.ZERO, opening);              // no new ask, no wait: the calls running are cancelled
        if (s != null) {
            s.abandon();
        }
        inputsByKey.clear();
        purgeAnswers(null);
        if (!idle && !pinned.contains(held)) {
            pinned.add(held);
        }
        held.releaseWhenIdle(release(inst, s, k, ex, threads, null, held, false, bg, workersKey), () -> k == null ? 0 : k.bytes(), opening);
        LOG.warn("engine {}: quarantined ({}); its sessions abandoned, its memory released when its last call ends", id, inst.failure());
    }

    /**
     * The one release of a generation (a switch-off, a quarantine): its sessions closed (none is held any more), then the engine's own
     * shutdown when {@code shut} (after its sessions, as the engine API says; bounded on its gate), then its kept images unmapped, its
     * threads ended and its gate closed, and its budget leaves the engines pool (its sessions' bytes came back as they closed; what the
     * engine itself still reserved stays counted until it releases it). Each step is harmless twice (a quarantined generation is released
     * again when it is shut down).
     */
    private Runnable release(EngineInstance i, Sessions s, KeptImages k, ExecutorService ex, AskPool threads, Lifecycles life,
            CallsInFlight held, boolean shut, Budget bg, String workers) {
        return () -> {
            try {
                if (s != null) {
                    s.close();                                          // the calls ended: no session is held
                }
                if (shut && i != null) {
                    i.shutdown();                                       // the engine's own shutdown: after its last call (item 7.2)
                }
                if (k != null) {
                    k.close();                                          // unmapped; the files stay for the next start to find
                }
                if (ex != null) {
                    ex.shutdownNow();
                }
                if (threads != null) {
                    threads.close();                                    // the generation's ask and open threads end with it
                }
                if (life != null) {
                    life.close();
                }
                Supervisor sup = supervisor;
                if (sup != null) {
                    sup.stop(workers);                                     // the generation's worker processes end with it
                }
                if (bg != null) {
                    bg.leave();                                         // no longer lends nor borrows: the pool's other slices see its room
                }
                TableFileWiring.Wired tf = bg == null ? null : tables.remove(bg);
                if (tf != null) {
                    tf.leave();                                         // its table-file budget leaves the direct pool the same way
                }
            } finally {
                pinned.remove(held);
            }
        };
    }

    private EngineInstance require(String what) throws EngineException {
        EngineInstance i = current();
        if (i == null) {
            throw new EngineException("ENG-5020", Kind.REFUSED, id + " has no instance; " + what + " needs one (start it first)");
        }
        return i;
    }

    @FunctionalInterface
    private interface Step {
        void run() throws EngineException;
    }

    private void transition(String actor, String what, Step step) throws EngineException {
        EngineInstance was = current();
        LifecycleState from = was == null ? LifecycleState.NEW : was.state();
        try {
            step.run();
            by = actor == null ? "" : actor;
            since = Instant.now();
            if (actor != null && !actor.isBlank() && audit != null) {
                audit.record(actor, "engine-" + what, "engine/" + id, from + " -> " + lifecycle());
            }
        } catch (EngineException e) {
            if (audit != null) {
                audit.record(actor == null ? "" : actor, "engine-" + what + ("ENG-5020".equals(e.code()) ? "-refused" : "-failed"), "engine/" + id,
                        from + ": " + e.code() + " " + e.getMessage());
            }
            throw e;
        }
    }

    /** Runs {@code work} on a virtual thread of this engine's own ({@code drishti-engine-<id>-<what>}): never on a thread of the host's. */
    private Thread background(String what, Runnable work) {
        return Thread.ofVirtual().name("drishti-engine-" + id + "-" + what).start(work);
    }

    /** Who made the last transition and when. */
    public Map<String, Object> since() {
        return Map.of("by", by, "at", since.toString());
    }

    // ------------------------------------------------------------------------------------------------------------- asking

    /**
     * One request as {@code viewer}: the engine must be running here; the caller may open it and each output asked; the visibility is the
     * host's; the parameters are normalised; the session is the snapshot's (and the caller's, per viewer); the answer passes the output gate.
     */
    public Answer ask(Ask ask, ViewerAccess viewer) throws EngineException {
        return answer(ask, viewer).answer();
    }

    /**
     * An answer as the caller may see it, with its entry in the host's answer cache ({@code kept}, null when the answer is not kept: the
     * cache off, a published ask, an interim answer): what a reader derives from the answer is kept there ({@link Answered#keep}), so it
     * is reachable only through the same stamp (the same question, rows and data) and leaves with the answer.
     */
    public record Answered(Answer answer, AnswerCache.Kept kept, AnswerCache cache, String gate, HostedEngine engine) {

        /**
         * Keeps a value derived from the answer under {@code name} and the output gate's masks ({@code gate}: a shape made through one
         * viewer's masks is never another's), counted as {@code bytes}; returns the value kept first for that name.
         */
        public Object keep(String name, Object value, long bytes) {
            if (kept == null) {
                return value;
            }
            Object had = kept.shaped().putIfAbsent(gate + "|" + name, value);
            if (had != null) {
                return had;
            }
            cache.grow(kept, bytes);
            if (engine != null && kept.bytes() > cache.maximum()) {     // the book made the entry heavier than the share: demand
                engine.unmet(kept.bytes());
            }
            return value;
        }

        /** A value kept under {@code name}, or null. */
        public Object kept(String name) {
            return kept == null ? null : kept.shaped().get(gate + "|" + name);
        }
    }

    /** As {@link #ask}, with the answer's entry in the host's answer cache. */
    public Answered answer(Ask ask, ViewerAccess viewer) throws EngineException {
        try {
            return doAsk(ask, viewer);
        } catch (EngineException e) {
            if (Set.of("ENG-5023", "ENG-5020", "ENG-5030", "ENG-5031", "ENG-5032", "ENG-5033", "ENG-5034", "ENG-4001", "ENG-4003", "ENG-5001")
                    .contains(e.code())) {
                hostRefused.incrementAndGet();
            }
            if (audit != null && viewer != null) {
                audit.record(viewer.actor(), "engine-ask-refused", "engine/" + id, ask.outputs() + ": " + e.code() + " " + e.getMessage());
            }
            throw e;
        }
    }

    /**
     * Whether {@code viewer} may ask {@code outputs} over the host's own engine routes: with {@code access.direct: admin} administrators only,
     * for the engine belongs to a module that applies limits the host does not know. Asks in process ({@link #answer}) are the module's own and
     * do not pass here. A refusal is counted and is a line in the audit log, as an ask's is.
     */
    public void admitDirect(ViewerAccess viewer, List<String> outputs) throws EngineException {
        EngineFile f = file;
        if (f == null || !f.access().directAdminOnly() || viewer != null && viewer.admin()) {
            return;
        }
        String who = viewer == null ? "a caller with no name" : viewer.actor();
        EngineException e = new EngineException("ENG-4003", Kind.NOT_PERMITTED, who + " may not ask " + id + " directly: its engine routes answer "
                + "administrators only (access.direct: admin). Its figures are on the pages and routes of the module it belongs to");
        hostRefused.incrementAndGet();
        if (audit != null) {
            audit.record(who, "engine-ask-refused", "engine/" + id, outputs + ": " + e.code() + " " + e.getMessage());
        }
        throw e;
    }

    /** Refuses a caller who may not open the engine ({@code access.opens}) or one of {@code outputs} (its own {@code access.opens}), and an output switched off. */
    public void mayAsk(ViewerAccess viewer, List<String> outputs) throws EngineException {
        if (file == null) {
            throw unavailable();
        }
        if (!ViewerAccess.opens(viewer, file.access().opens())) {
            throw new EngineException("ENG-4003", Kind.NOT_PERMITTED, viewer.actor() + " may not open " + id);
        }
        for (String o : outputs) {
            EngineFile.OutputUse use = file.outputs().get(o);
            if (use != null && !use.enabled()) {
                throw new EngineException("ENG-5031", Kind.UNAVAILABLE, id + "." + o + " is switched off in config/engines/" + id + ".yaml");
            }
            Object opens = use == null ? null : use.access().get("opens");
            if (opens instanceof List<?> l && !ViewerAccess.opens(viewer, l.stream().map(String::valueOf).toList())) {
                throw new EngineException("ENG-4003", Kind.NOT_PERMITTED, viewer.actor() + " may not ask " + id + "." + o);
            }
        }
    }

    private Answered doAsk(Ask ask, ViewerAccess viewer) throws EngineException {
        EngineInstance i = current();
        if (i == null) {
            throw unavailable();
        }
        if (viewer == null) {
            throw new EngineException("ENG-4001", Kind.NOT_PERMITTED, "a request to " + id + " with no caller is refused");
        }
        Descriptor d = descriptor();
        mayAsk(viewer, ask.outputs());
        i.admit();
        SortedMap<String, Object> params = Params.request(d, ask.outputs(), ask.params());
        Snapshot snapshot = snapshot(d, ask.snapshot());
        boolean perViewer = !"shared".equals(isolation);
        String signature = perViewer ? signature(viewer) : null;
        Visibility visibility = visibility(d, viewer, perViewer, signature);
        Request unhashed = new Request(UUID.randomUUID().toString(), ask.outputs(), params, visibility, viewer.actor(), 0L, ask.requestClass());
        // hashed once: the cache's look-up and the engine's own stamp (Stamps.of) both read the hash the request carries
        Request request = unhashed.withHash(snapshot, com.ash.drishtiplatform.api.engine.host.Stamping.request(snapshot, unhashed));
        askers.put(request.id(), viewer);
        Sessions.Key key = new Sessions.Key(snapshot, signature);
        if (perViewer) {
            viewers.put(signature, viewer);
        }
        java.util.function.Supplier<Duration> bound = requestBound;
        Duration timeout = bound != null ? bound.get() : Duration.ofSeconds(Math.max(1, file.limits().requestSeconds()));
        Instant deadline = Instant.now().plus(timeout);
        HostControl control = new HostControl(deadline, Clock.systemUTC(), false);
        Preparing mine = PREPARER.get();
        AnswerCache cache = ask.publish() ? null : answers;             // a published ask always runs (its tables are written)
        Answer answer = null;
        AnswerCache.Kept entry = null;
        if (cache != null && mine == null) {
            // the answer of this question over the data as it is now, kept by whoever asked it (a preparation, another session of the
            // date, a session since closed): served without opening a session (two dates or two viewers in turn never reopen a book)
            String now = currentStamp(key, snapshot, request);
            entry = now == null ? null : cache.get(now);
            if (entry != null) {
                cacheHits.incrementAndGet();
                answer = entry.answer();
            }
        }
        boolean fromCache = answer != null;
        if (answer == null) {
            refuseNewOpen(key);                                         // the governor's level 3: no further date is opened while memory is short
        }
        CallsInFlight held = calls;                                     // review D1: a call that leases a session is counted
        for (int attempt = 0; answer == null && attempt < 2; attempt++) {   // none kept: asked of a session (once more when its input moved)
            // the first try waits (briefly) the open wait; the once more after a moved input waits for the successor's preparation up
            // to the request's own deadline: a commit is never a reason to say "ask again" (a real timeout still is, in words)
            Duration wait = attempt == 0 ? openWait(ask.requestClass()) : untilDeadline(ask.requestClass(), deadline);
            if (mine != null) {
                mine.control().set(control);                            // the stage the engine names while it prepares, for those who wait
            } else if (attempt > 0 || !sessions.servesStale(key)) {
                awaitPrepared(snapshot, wait);                          // no stale version answers meanwhile: wait for the preparation
            }
            Running running = take(held, control, ask.requestClass(), key, wait, mine != null);
            try {
                // bound for this call only (scoped values): the asking thread's control, key and session, gone when it returns
                Flight done = ScopedValue.where(LakeInputs.CURRENT, control).where(ASKING, key).where(ASKING_SESSION, running.lease.session()).call(() -> {
                    // the stamp after the lease: the session is open, so the stamp names the input versions it holds; a stamp naming a
                    // source with no version is never kept nor served (two contents could share it)
                    String stamp = cache == null || unversioned(running.lease.session()) ? null : context.stamp(snapshot, request).text();
                    Sessions.Older from = running.lease.older();        // read before the call: after it the lease may be closed (R3)
                    AskContext asking = new AskContext(key, running.lease.session(), control);
                    Flight got = stamp == null ? null : singleFlight(stamp, cache, control,
                            () -> askSession(i, running, asking, request, late -> kept(i, held, late, snapshot)), snapshot);
                    Answer a;
                    if (got == null) {
                        a = askSession(i, running, asking, request, late -> { });
                        forwardLog();
                    } else {
                        a = got.answer();
                    }
                    if (from != null) {                                 // a stale session answering: its newer version opens or failed to (7.2 rule 4)
                        List<String> notes = new ArrayList<>(a.notes());
                        notes.add(from.text(false));                    // the code, never the failure's own words: a module may keep what it shapes for others
                        a = new Answer(a.status(), a.tables(), a.missing(), a.stamp(), notes, a.findings());
                    }
                    return new Flight(a, got == null ? null : got.kept());
                });
                answer = done.answer();
                entry = done.kept() != null ? done.kept() : entry;
            } catch (EngineException e) {
                // an input moved past the version the session opened on (a capture, a seeding, the start's source systems): that session
                // is out of service; the ask is made once more on a session of the new version (an interactive ask waits for the
                // successor's preparation up to its own deadline, a preparation waits for its open), so neither a user nor a preparation is told "ask again" for a commit
                if (attempt > 0 || !LakeInputs.movedSinceOpened(e)) {
                    throw e;
                }
                LOG.info("engine {}: {} {}: {}; asked once more on the new version", id, ask.outputs(), snapshot.text(), e.getMessage());
            } finally {
                running.releaseUnlessHanded();                          // served from the cache, or never reached the engine: the caller frees it
            }
        }
        if (!fromCache && answer != null && !answer.findings().isEmpty()) {   // a computed answer's findings, once (an answer served from the cache told them when made)
            try {
                findings.accept(answer.findings());
            } catch (RuntimeException e) {
                LOG.warn("engine {}: its data quality findings could not be kept: {}", id, e.getMessage());
            }
        }
        Answer gated = OutputGate.apply(d, answer, viewer, binding);   // on every answer, kept or not
        if (ask.publish()) {
            List<String> notes = outputs.publish(id, file, snapshot, gated);
            if (!notes.isEmpty()) {
                List<String> all = new ArrayList<>(gated.notes());
                all.addAll(notes);
                gated = new Answer(gated.status(), gated.tables(), gated.missing(), gated.stamp(), all, gated.findings());
            }
        }
        if (audit != null) {
            audit.record(viewer.actor(), "engine-ask", "engine/" + id, ask.outputs() + " " + EngineRules.auditParams(params) + " " + snapshot.text() + " -> "
                    + gated.status() + (gated.stamp() == null ? "" : " stamp " + gated.stamp().request()));
        }
        return new Answered(gated, entry, answers, OutputGate.key(gated), this);
    }

    /** An answer one caller computed for a stamp, handed to the callers that asked the same stamp meanwhile (with its cache entry, if kept). */
    private record Flight(Answer answer, AnswerCache.Kept kept) {}

    /** The stamps being computed now (single flight: the 100,000-position index is computed once, not once per caller asking at once). */
    private final java.util.concurrent.ConcurrentMap<String, java.util.concurrent.CompletableFuture<Flight>> inFlight =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The session's answer to {@code request}; when a read it made in the call was refused (an input moved past the version its stamp
     * names: {@link LakeInputs#refused}), the answer is not of one version, whatever the engine made of the refusal (an engine reading
     * through {@code present()} takes it for an absent input): the session is taken out of service ({@link Sessions#discard}) and the
     * ask is refused as "preparing" ({@code ENG-5025}), never answered, kept or served stale.
     */
    private Answer askSession(EngineInstance i, Running running, AskContext asking, Request request, java.util.function.Consumer<Answer> late)
            throws EngineException {
        running.hand();                                                 // from here the call owns the lease, the permit and the place (R1)
        return i.request(() -> asked(asking, request), asking.control(), running::release, late);
    }

    /**
     * The call into the session, on an ask thread of the engine's pool (R3): it installs what the engine reads on its own thread, and
     * clears it in its {@code finally}; a read refused in it (an input moved past the version the session opened on) takes the session
     * out of service and the answer is refused as "preparing", whatever the engine made of the refusal.
     */
    private Answer asked(AskContext asking, Request request) throws EngineException {
        com.ash.drishtiplatform.api.engine.Session session = asking.session();
        boolean answered = false;
        allocWatch.begin(asking.control());
        try {
            // bound on the ask thread for this call only (scoped values): the hand-off from the asking thread re-binds them here
            Answer a = ScopedValue.where(LakeInputs.CURRENT, asking.control()).where(ASKING, asking.key()).where(ASKING_CLASS, request.requestClass())
                    .where(ASKING_SESSION, session).call(() -> askedBound(session, asking, request));
            answered = true;                                            // a call that finished with its answer keeps it, flagged or not
            return a;
        } finally {
            askers.remove(request.id());
            String words = allocWatch.end(asking.control());
            if (words != null && !answered) {                           // cancelled for what it allocated (the ceiling, or level 4) and left with no answer: told why
                throw new EngineException("ENG-5002", Kind.LIMIT, id + ": " + words);
            }
        }
    }

    /** The session's answer within the ask's bindings: a read refused in it takes the session out of service, whatever the engine made of it. */
    private Answer askedBound(com.ash.drishtiplatform.api.engine.Session session, AskContext asking, Request request) throws EngineException {
        try {
            Answer a = session.ask(request, asking.control());
            EngineException refused = refusedIn(session);
            if (refused != null) {
                sessions.discard(session);
                throw refused;
            }
            return a;
        } catch (EngineException e) {
            EngineException refused = refusedIn(session);
            if (refused != null) {
                sessions.discard(session);
                throw refused;                                          // the host's words (ENG-5025, the input that moved), whatever the engine made of it
            }
            throw e;
        }
    }

    /** The value bound on this thread, or null when none is (a scoped value's {@code orElse} refuses null). */
    private static <T> T bound(ScopedValue<T> v) {
        return v.isBound() ? v.get() : null;
    }

    /** The allocation of each running call of this engine (MK-3): the request ceiling and the governor's level 4. */
    private final AllocWatch allocWatch = new AllocWatch();

    /** Cancels the calls that allocated over {@code limitMb} (0: none); the host's watch tick calls it. */
    void watchAllocation(long limitMb) {
        allocWatch.over(limitMb);
    }

    /** Calls of this engine being watched for allocation now. */
    int allocRunning() {
        return allocWatch.running();
    }

    /** The bytes the heaviest running call has allocated (0: none runs). */
    long heaviestBytes() {
        return allocWatch.heaviestBytes();
    }

    /** Level 4: cancels the running call that allocated most; its megabytes in words, or null when none runs. */
    String cancelHeaviest() {
        return allocWatch.cancelHeaviest();
    }

    /** What an ask task installs on its thread: the session key (whose input stamps the answer names), the session and the control. */
    private record AskContext(Sessions.Key key, com.ash.drishtiplatform.api.engine.Session session, HostControl control) {}

    /** An answer that ended after its caller left: kept only for the generation that asked it (R4), through the spill as any answer; a quarantined or switching-off one drops it. */
    private void kept(EngineInstance i, CallsInFlight held, Answer a, Snapshot snapshot) {
        if (instance == i && !i.quarantined() && !held.stopping()) {
            forwardLog();
            cacheMisses.incrementAndGet();
            answers.put(spill == null ? a : spill.keep(a), id, snapshot.text());   // a late answer goes through the spill like any other
        }
    }

    /** The place, the permit and the lease of one attempt, in that order (R2); what was taken is given back when a later one throws. */
    Running take(CallsInFlight held, HostControl control, RequestClass requestClass, Sessions.Key key, Duration wait, boolean preparing)
            throws EngineException {
        if (!held.enter(control)) {
            throw new EngineException("ENG-5023", Kind.REFUSED, id + " is switching off; ask again when it is started");
        }
        Admission.Permit permit = null;
        try {
            permit = admission.admit(requestClass, id);
            Sessions.Lease lease = sessions.lease(key, control, wait, preparing);
            leasesTaken.incrementAndGet();
            return new Running(held, control, permit, lease, leasesClosed);
        } catch (EngineException | RuntimeException e) {
            try {
                if (permit != null) {
                    permit.close();
                }
            } finally {
                held.exit(control);
            }
            throw e;
        }
    }

    private EngineException refusedIn(com.ash.drishtiplatform.api.engine.Session session) {
        Sessions pool = sessions;
        return pool != null && pool.inputsOf(session) instanceof LakeInputs own ? own.refused() : null;
    }

    /** One computation of an engine answer (the call into the session). */
    @FunctionalInterface
    private interface Compute {
        Answer run() throws EngineException;
    }

    /**
     * The answer of {@code stamp}, computed once however many callers ask it at the same time (single flight): kept already, it is
     * served; another caller computing it now, this one waits within its own deadline ({@code ENG-5011} past it, never computing again
     * late; {@code ENG-5010} interrupted) and takes its answer, or its failure (no herd after a failed computation); else this caller
     * computes, after looking at the cache once more as the owner (an answer put between the first look and the ownership is served).
     * An owner that ended past its own deadline or interrupted hands nothing on: the next waiter becomes the owner.
     */
    private Flight singleFlight(String stamp, AnswerCache cache, HostControl control, Compute compute, Snapshot snapshot) throws EngineException {
        while (true) {
            AnswerCache.Kept have = cache.get(stamp);
            if (have != null) {
                cacheHits.incrementAndGet();
                return new Flight(have.answer(), have);
            }
            java.util.concurrent.CompletableFuture<Flight> flight = new java.util.concurrent.CompletableFuture<>();
            java.util.concurrent.CompletableFuture<Flight> other = inFlight.putIfAbsent(stamp, flight);
            if (other != null) {
                Flight f = awaitFlight(other, control);
                if (f != null) {
                    cacheHits.incrementAndGet();
                    return f;
                }
                continue;                                               // its owner stopped on its own deadline: one waiter owns it next
            }
            try {
                have = cache.get(stamp);                                // put by an owner that ended between the first look and now
                if (have != null) {
                    cacheHits.incrementAndGet();
                    Flight f = new Flight(have.answer(), have);
                    flight.complete(f);
                    return f;
                }
                Answer a = compute.run();
                forwardLog();
                cacheMisses.incrementAndGet();
                Answer k = spill == null ? a : spill.keep(a);          // a big answer's tables move to a mapped file (the cache's hook deletes it again when it is not kept)
                AnswerCache.Kept kept = cache.put(k, id, snapshot.text());   // under its own stamp; an interim answer is never kept
                if (kept == null && k.stamp() != null && k.status() != com.ash.drishtiplatform.api.engine.Status.INTERIM && AnswerCache.weigh(k) > cache.maximum()) {
                    unmet(AnswerCache.weigh(k));                        // refused as too heavy for the share: it is demand (M1b)
                }
                Flight f = new Flight(kept != null ? kept.answer() : a, kept);   // the kept one (read in place), else the heap answer
                flight.complete(f);                                     // an interim answer too: the same question, the same answer
                return f;
            } catch (EngineException | RuntimeException e) {
                flight.completeExceptionally(e);
                throw e;
            } finally {
                inFlight.remove(stamp, flight);
                if (!flight.isDone()) {
                    flight.complete(null);
                }
            }
        }
    }

    /**
     * Waits within this ask's deadline for another caller's computation of the same stamp: its answer; null when its owner stopped on
     * its own deadline or was interrupted (this caller may own it next); its failure rethrown otherwise.
     */
    private Flight awaitFlight(java.util.concurrent.CompletableFuture<Flight> f, HostControl control) throws EngineException {
        try {
            // review D3: never unbounded; a control without a deadline waits at most the engine's request time
            Instant until = control.deadline().equals(Instant.MAX) ? Instant.now().plusSeconds(Math.max(1, file.limits().requestSeconds()))
                    : control.deadline();
            long left = Math.max(1, Duration.between(Instant.now(), until).toMillis());
            return f.get(left, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EngineException("ENG-5010", Kind.CANCELLED, "interrupted while waiting for the same question asked by another caller");
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof EngineException ee && !Set.of("ENG-5010", "ENG-5011").contains(ee.code())) {
                throw ee;                                               // the question's own failure: every waiter is told it, once computed
            }
            if (e.getCause() instanceof RuntimeException re) {
                throw re;
            }
            return null;
        } catch (java.util.concurrent.TimeoutException e) {
            control.check();                                            // past the deadline: ENG-5011, as any ask
            throw new EngineException("ENG-5011", Kind.TIMED_OUT, "the deadline passed while the same question was computed for another caller");
        }
    }

    /** A look-up's input stamps, on this thread only (no session asked yet): {@link #inputStamps} returns them. */
    private static final ThreadLocal<SortedMap<String, String>> PROBE = new ThreadLocal<>();

    /**
     * The stamp {@code request} would have over the data as the sources hold it now, without a session: the key's inputs' versions now
     * (the open session's inputs, or a reading of the versions for a key with none open), or null when any source names no version.
     */
    private String currentStamp(Sessions.Key key, Snapshot snapshot, Request request) {
        LakeInputs in = inputsByKey.get(key);
        if (in == null) {
            String date = snapshot.dimensions().get("date");
            ViewerAccess v = key.signature() == null ? null : viewers.get(key.signature());
            in = new LakeInputs(descriptor(), binding.inputs(), data, v, date == null ? null : LocalDate.parse(date), compiledWheres, rowsIn, v == null ? null : NodeGrants.of(file, v), settings.leaseSeveralDates());
        }
        SortedMap<String, String> now = in.currentStamps();
        if (LakeInputs.unversioned(now)) {
            return null;
        }
        PROBE.set(now);
        try {
            return context.stamp(snapshot, request).text();
        } finally {
            PROBE.remove();
        }
    }

    /** True when the session's own input stamps name a source with no version (its answers are neither kept nor served from the cache). */
    private boolean unversioned(com.ash.drishtiplatform.api.engine.Session session) {
        Sessions pool = sessions;
        return pool != null && pool.inputsOf(session) instanceof LakeInputs own && LakeInputs.unversioned(own.stamps());
    }

    /**
     * A session closed (evicted, retired, the instance shut down): its inputs go with it, unless the key's live session now is its
     * successor (whose inputs stay). Its kept answers stay: each is valid for the data versions its stamp names, served without a session
     * ({@link #currentStamp}) while the sources are at those versions, and leaves the cache least recently used first.
     */
    private void sessionClosed(Sessions.Key key) {
        Sessions s = sessions;
        if (s != null && s.inputsOf(key) instanceof LakeInputs live) {
            inputsByKey.put(key, live);
        } else {
            inputsByKey.remove(key);
        }
    }

    private EngineException unavailable() {
        String c = code();
        String st = state();
        String codeNow = c != null ? c : switch (st) {
            case "not installed" -> "ENG-5030";
            case "off" -> "ENG-5031";
            case "not configured" -> "ENG-5034";
            default -> "ENG-5033";
        };
        return new EngineException(codeNow, Kind.UNAVAILABLE, id + " is " + st + (words().isBlank() ? "" : ": " + words()));
    }

    /** The snapshot asked, with a missing {@code date} dimension filled with the newest date of the first bound input. */
    Snapshot snapshot(Descriptor d, Map<String, String> asked) throws EngineException {
        Map<String, String> dims = new TreeMap<>();
        for (Descriptor.Dimension dim : d.snapshot()) {
            String v = asked.get(dim.name());
            if (v == null && "date".equals(dim.type())) {
                v = binding.inputs().values().stream().flatMap(b -> b.kinds().stream()).map(data::latest).flatMap(Optional::stream).findFirst()
                        .map(LocalDate::toString).orElse(LocalDate.now(java.time.ZoneOffset.UTC).toString());
            }
            if (v == null) {
                throw new EngineException("ENG-3002", Kind.REFUSED, id + " needs the snapshot dimension " + dim.name());
            }
            if ("date".equals(dim.type())) {
                try {
                    LocalDate.parse(v);
                } catch (java.time.format.DateTimeParseException e) {
                    throw new EngineException("ENG-3002", Kind.REFUSED, "the snapshot date " + v + " is not a date (yyyy-MM-dd)");
                }
            }
            dims.put(dim.name(), v);
        }
        for (String k : asked.keySet()) {
            if (d.snapshot().stream().noneMatch(x -> x.name().equals(k))) {
                throw new EngineException("ENG-3002", Kind.REFUSED, k + " is not a snapshot dimension of " + id + "; it has "
                        + d.snapshot().stream().map(Descriptor.Dimension::name).toList());
            }
        }
        return Snapshot.of(dims);
    }

    /** Equal for two callers exactly when they read the same rows, see the same fields masked and hold the same grants (a session per signature, 7.2 rule 3). */
    private String signature(ViewerAccess viewer) {
        StringBuilder b = new StringBuilder();
        Descriptor d = descriptor();
        binding.inputs().forEach((name, bound) -> {
            b.append(name).append('{');
            for (String kind : bound.kinds()) {
                b.append(kind).append(viewer.mayOpen(kind) ? ":open:" : ":closed:").append(viewer.rows(kind).text()).append(';');
            }
            Descriptor.Input in = d.inputs().get(name);
            for (String c : in.columns()) {
                if (viewer.masked(bound.column(c)) || viewer.masked(c)) {
                    b.append("mask:").append(c).append(';');
                }
            }
            b.append('}');
        });
        b.append(NodeGrants.signature(file, viewer));                   // grants are part of the rule: no session, kept rows or answer crosses two (8.6 rule 8)
        return com.ash.drishtiplatform.tools.codec.Hashes.hex(com.ash.drishtiplatform.tools.codec.Hashes.of(com.ash.drishtiplatform.tools.codec.Hashes.SHA_256, b.toString())).substring(0, 32);
    }

    /**
     * The request's visibility (8.6): per viewer, every input with scope columns is {@code Filter.ALL} (the rows are already the caller's);
     * shared, each such input's filter is the caller's row rule made a filter, and a rule that cannot be one refuses the request.
     */
    private Visibility visibility(Descriptor d, ViewerAccess viewer, boolean perViewer, String signature) throws EngineException {
        Map<String, Filter> rows = new TreeMap<>();
        Set<String> masked = new java.util.TreeSet<>();
        for (Map.Entry<String, Descriptor.Input> e : d.inputs().entrySet()) {
            InputBinder.Bound b = binding.inputs().get(e.getKey());
            if (e.getValue().scopeColumns().isEmpty()) {
                continue;
            }
            if (perViewer || b == null || b.kinds().isEmpty() || e.getValue().open()) {
                rows.put(e.getKey(), Filter.ALL);
                continue;
            }
            List<Filter> any = new ArrayList<>();
            for (String kind : b.kinds()) {
                Optional<Filter> f = viewer.rows(kind).asFilter();
                if (f.isEmpty()) {
                    throw new EngineException("ENG-4001", Kind.NOT_PERMITTED, id + " runs shared, and " + viewer.actor() + "'s row rule on " + kind
                            + " cannot be given to an engine as a filter; run it per-viewer (access.isolation) to serve this caller");
                }
                any.add(f.get());
            }
            rows.put(e.getKey(), any.size() == 1 ? any.get(0) : new Filter.Or(any));
        }
        for (Descriptor.Output o : d.outputs().values()) {
            for (Descriptor.Column c : o.columns()) {
                if (c.passes() != null && c.passes().indexOf('.') > 0) {
                    String in = c.passes().substring(0, c.passes().indexOf('.'));
                    String col = c.passes().substring(c.passes().indexOf('.') + 1);
                    InputBinder.Bound b = binding.inputs().get(in);
                    if (viewer.masked(b == null ? col : b.column(col)) || viewer.masked(col)) {
                        masked.add(c.name());
                    }
                }
            }
        }
        return new Visibility(perViewer ? signature : "shared:" + signature(viewer), rows, masked, NodeGrants.of(file, viewer));
    }

    /** The key parts of a session this host opened: its snapshot, its inputs' stamps and its visibility ({@code all}: shared). */
    private KeptImages.Keyed keyed(Sessions pool, com.ash.drishtiplatform.api.engine.Session session) {
        Sessions.Key key = pool.keyOf(session);
        LakeInputs in = pool.inputsOf(session) instanceof LakeInputs l ? l : null;
        return in == null ? null : new KeptImages.Keyed(key.snapshot().text(), in.stamps(), key.signature() == null ? "all" : key.signature());
    }

    /** A region of a kept image mapped by the kernel's FileMaps (released explicitly when no session leases the image). */
    private static KeptImages.Region map(java.nio.channels.FileChannel ch, long offset, long length) throws java.io.IOException {
        com.ash.drishtiplatform.framework.common.support.FileMaps.Mapping m = com.ash.drishtiplatform.framework.common.support.FileMaps.map(ch, offset, length);
        return new KeptImages.Region(m.buffer(), m::release);
    }

    /** The host's guard of the disk an image build's scratch rows grow on. */
    private volatile KeptImages.Room keptRoom;
    void keptRoom(KeptImages.Room r) { this.keptRoom = r; }

    /** The host's build queue (set by the host before the engine starts). */
    void buildQueue(com.ash.drishtiplatform.api.engine.host.BuildQueue q) {
        this.buildQueue = q;
    }

    /** The engine card's {@code kept} block: its images, disk and builds. */
    public java.util.Map<String, Object> keptCard() {
        return EngineBuilds.card(kept, buildQueue, id);
    }

    /** This engine's kept files on disk; null before its first start. */
    public com.ash.drishtiplatform.api.engine.host.KeptDisk keptDisk() {
        return keptDisk;
    }

    /** The kept images for Admin, Caches ({@code engines.kept}); empty when the engine has no instance. */
    public java.util.List<KeptImages.Listed> keptImages() {
        KeptImages k = kept;
        return k == null ? java.util.List.of() : k.list();
    }

    /** Releases and deletes the kept images no session leases (Admin, Caches: purge); how many. */
    public int purgeKept() {
        KeptImages k = kept;
        return k == null ? 0 : k.purge();
    }

    /** One session's inputs: its date, its viewer. No signature (isolation shared, a declared call): every row, no grants, so the lease is allowed; each request's Visibility carries its caller's filters and node grants. */
    private LakeInputs inputsFor(Sessions.Key key) {
        String date = key.snapshot().dimensions().get("date");
        ViewerAccess v = key.signature() == null ? null : viewers.get(key.signature());
        LakeInputs in = new LakeInputs(descriptor(), binding.inputs(), data, v, date == null ? null : LocalDate.parse(date), compiledWheres, rowsIn, v == null ? null : NodeGrants.of(file, v), settings.leaseSeveralDates());
        in.stamps();                                                    // the versions it reads, fixed before it opens (5.2 rule 8): a later commit makes it stale
        in.onMoved(() -> {                                              // a read found a newer version than the stamp: stale now, not at the next look
            Sessions s = sessions;
            if (s != null) {
                java.util.Set<String> moved = EngineRules.moved(in.stamps(), in.currentStamps());
                boolean due = preparationDue(key.snapshot(), moved);
                s.stale(key.snapshot(), due);
                if (due) {
                    prepareOn("data-version", t -> EngineRules.watches(t, moved));
                }
            }
        });
        inputsByKey.put(key, in);
        return in;
    }

    /** The input stamps an answer's stamp names: those of the session being asked (the inputs it read). */
    private SortedMap<String, String> inputStamps(Snapshot snapshot) {
        SortedMap<String, String> probe = PROBE.get();
        if (probe != null) {
            return probe;                                               // a look-up before any session (currentStamp)
        }
        com.ash.drishtiplatform.api.engine.Session session = bound(ASKING_SESSION);
        Sessions pool = sessions;
        if (session != null && pool != null && pool.inputsOf(session) instanceof LakeInputs own && session.snapshot().equals(snapshot)) {
            return own.stamps();
        }
        Sessions.Key asking = bound(ASKING);
        if (asking != null && asking.snapshot().equals(snapshot)) {
            LakeInputs own = inputsByKey.get(asking);
            if (own != null) {
                return own.stamps();
            }
        }
        for (Map.Entry<Sessions.Key, LakeInputs> e : inputsByKey.entrySet()) {
            if (e.getKey().snapshot().equals(snapshot)) {
                return e.getValue().stamps();
            }
        }
        return new TreeMap<>();
    }

    // ------------------------------------------------------------------------------------------------------------- triggers

    /** Runs a named ask of the engine file as its identity ({@code as}, default {@code system}) and publishes its tables. */
    public Answer runAsk(String name, RequestClass c) throws EngineException {
        List<Answer> a = runAsks(List.of(name), c);
        if (a.isEmpty()) {                                              // an ask of the date before, and the inputs hold one date only
            throw new EngineException("ENG-2001", Kind.UNAVAILABLE, id + ": its inputs hold no business date before the newest for " + name);
        }
        return a.get(0);
    }

    /**
     * Runs named asks in order (a trigger's {@code ask: [a, b]}, 9.3). Consecutive prepare asks of one snapshot are one preparation: the
     * snapshot shows "preparing" from the first until the last has filled the answer cache, so nobody sees it ready half prepared.
     */
    public List<Answer> runAsks(List<String> names, RequestClass c) throws EngineException {
        List<Answer> out = new ArrayList<>(runInOrder(names.stream().filter(n -> !before(n) && !recent(n)).toList(), c));
        out.addAll(prepareBefore(names.stream().filter(this::before).toList(), c));
        out.addAll(prepareRecent(names.stream().filter(this::recent).toList(), c));
        return out;
    }

    /** True when the named ask's snapshot date is {@code recent-<n>} (a pre-warm of the n newest dates). */
    private boolean recent(String name) {
        EngineFile.NamedAsk a = file.asks().get(name);
        return a != null && String.valueOf(a.snapshot().get("date")).startsWith("recent-");
    }

    /** The asks of the n newest dates, newest first, each date one preparation (a nightly pre-warm: the kept images built or mapped, the answers cached). */
    private List<Answer> prepareRecent(List<String> names, RequestClass c) throws EngineException {
        int most = 0;
        for (String name : names) {
            most = Math.max(most, EngineBuilds.recentCount(id, String.valueOf(file.asks().get(name).snapshot().get("date"))));
        }
        int n = most;
        List<LocalDate> dates = latestDate().map(d -> EngineBuilds.recentDates(data, EngineBuilds.dateKinds(file, binding, data), d, n)).orElse(List.of());
        if (dates.isEmpty() && n > 0) {
            LOG.info("engine {}: no business date held: {} not prepared", id, names);
        }
        List<Answer> out = new ArrayList<>();
        for (LocalDate date : dates) {
            out.addAll(runInOrder(names, c, date));
        }
        return out;
    }

    /** True when the named ask is of the business date before the newest ({@code snapshot: { date: previous }}). */
    private boolean before(String name) {
        EngineFile.NamedAsk a = file.asks().get(name);
        return a != null && PREVIOUS.equals(String.valueOf(a.snapshot().get("date")));
    }

    /**
     * The asks of the date before the newest, after the newest's (i9a): prepared into the date's kept image and kept open as a mapped
     * snapshot beside the newest ({@code snapshot.hot} 2), so a "Why it moved" of the newest never opens it on a person's click. No date
     * before the newest: nothing, said once in the log. The newest's sessions are used last, so a third date asked later evicts the date
     * before, never the newest. Readiness never waits for this preparation ({@link #preparingWords}).
     */
    private List<Answer> prepareBefore(List<String> names, RequestClass c) throws EngineException {
        if (names.isEmpty()) {
            return List.of();
        }
        Optional<LocalDate> newest = latestDate();
        if (previousDate().isEmpty()) {
            LOG.info("engine {}: no business date before the newest ({}): {} not prepared", id, newest.map(LocalDate::toString).orElse("none"), names);
            return List.of();
        }
        Named first = named(names.get(0), c);
        warming.add(first.snapshot());
        try {
            long t0 = System.nanoTime();
            List<Answer> out = runInOrder(names, c);
            LOG.info("engine {}: {}, the date before the newest, prepared in {} ms and kept open beside it", id, first.snapshot().text(),
                    (System.nanoTime() - t0) / 1_000_000);
            return out;
        } finally {
            warming.remove(first.snapshot());
            newest.ifPresent(d -> touch(d.toString()));
        }
    }

    /** Uses each open, ready session of the date once more (no ask): the most recently used, so the pool's {@code hot} bound evicts others first. */
    private void touch(String date) {
        Sessions s = sessions;
        if (s == null) {
            return;
        }
        for (Sessions.Key k : s.keys()) {
            if (date.equals(k.snapshot().dimensions().get("date")) && !s.isStale(k)) {
                try (Sessions.Lease ignored = s.lease(k, HostControl.open(), Duration.ZERO)) {
                    // used: nothing to do
                } catch (EngineException | RuntimeException e) {
                    // opening or closing: it is used soon enough by whoever asks
                }
            }
        }
    }

    /** {@link #runAsks}' order: consecutive prepare asks of one snapshot are one preparation. */
    private List<Answer> runInOrder(List<String> names, RequestClass c) throws EngineException {
        return runInOrder(names, c, null);
    }

    private List<Answer> runInOrder(List<String> names, RequestClass c, LocalDate on) throws EngineException {
        List<Answer> out = new ArrayList<>();
        int i = 0;
        while (i < names.size()) {
            Named first = named(names.get(i), c, on);
            if (!first.ask().prepare()) {
                out.add(ask(first.request(), first.as()));
                i++;
                continue;
            }
            List<Named> group = new ArrayList<>(List.of(first));       // the prepare asks of the same snapshot that follow it
            while (i + group.size() < names.size()) {
                Named next = named(names.get(i + group.size()), c, on);
                if (!next.ask().prepare() || !next.snapshot().equals(first.snapshot())) {
                    break;
                }
                group.add(next);
            }
            out.addAll(prepare(first.snapshot(), group));
            i += group.size();
        }
        return out;
    }

    /** A named ask resolved: the file's ask, the request it makes, its snapshot, its identity. */
    private record Named(EngineFile.NamedAsk ask, Ask request, Snapshot snapshot, ViewerAccess as) {}

    private Named named(String name, RequestClass c) throws EngineException {
        return named(name, c, null);
    }

    /** {@code on}: the date a {@code recent-<n>} ask runs for (null: the ask's own word). */
    private Named named(String name, RequestClass c, LocalDate on) throws EngineException {
        EngineFile.NamedAsk a = file.asks().get(name);
        if (a == null) {
            throw new EngineException("ENG-3003", Kind.REFUSED, id + " has no named ask " + name + "; its asks are " + file.asks().keySet());
        }
        Map<String, String> snap = new TreeMap<>();
        a.snapshot().forEach((k, v) -> snap.put(k, String.valueOf(v)));
        if (on != null) {
            snap.put("date", on.toString());
        } else if ("latest".equals(snap.get("date"))) {
            snap.put("date", latestDate().map(LocalDate::toString).orElse(null));
            if (snap.get("date") == null) {
                throw new EngineException("ENG-2001", Kind.UNAVAILABLE, id + ": no input of its data-version trigger holds a date yet");
            }
        } else if (PREVIOUS.equals(snap.get("date"))) {
            snap.put("date", previousDate().map(LocalDate::toString).orElse(null));
            if (snap.get("date") == null) {
                throw new EngineException("ENG-2001", Kind.UNAVAILABLE, id + ": its inputs hold no business date before the newest yet");
            }
        }
        // a prepare ask opens the session and fills the answer cache, published nowhere (9.3 rule 4); any other publishes its tables
        Ask ask = new Ask(a.outputs(), a.params(), snap, c, !a.prepare());
        return new Named(a, ask, snapshot(descriptor(), snap), ViewerAccess.system(a.as() == null ? "system" : a.as()));
    }

    /** One preparation of {@code snapshot}: its prepare asks in order, under one "preparing" mark (one preparation of a snapshot at a time). */
    private List<Answer> prepare(Snapshot snapshot, List<Named> group) throws EngineException {
        List<Answer> out = new ArrayList<>();
        Preparing p = new Preparing(Instant.now(), new java.util.concurrent.atomic.AtomicReference<>(),
                new java.util.concurrent.CompletableFuture<>());
        Preparing was = preparing.putIfAbsent(snapshot, p);
        if (was != null) {
            awaitPrepared(snapshot, openWait(RequestClass.EVENT));     // another preparation of it runs: these after it (from its cache)
            for (Named n : group) {
                out.add(ask(n.request(), n.as()));
            }
            return out;
        }
        PREPARER.set(p);
        try {
            EngineException failed = null;
            for (Named n : group) {                                     // each ask tried: one that fails leaves the others' answers cached
                try {
                    out.add(ask(n.request(), n.as()));
                } catch (EngineException e) {
                    LOG.warn("engine {}: preparing {}: {} failed: {}", id, snapshot.text(), n.request().outputs(), e.getMessage());
                    failed = failed == null ? e : failed;
                }
            }
            if (failed != null) {
                throw failed;
            }
            // per viewer: each other viewer with a session open (a restricted viewer reading before a load) gets this snapshot prepared
            // too, so no viewer who was reading builds its book in an ask after the load
            for (ViewerAccess v : otherViewers(snapshot, group.get(0).as())) {
                for (Named n : group) {
                    try {
                        ask(n.request(), v);
                    } catch (EngineException e) {
                        LOG.warn("engine {}: preparing {} for {}: {} failed: {}", id, snapshot.text(), v.actor(), n.request().outputs(), e.getMessage());
                    }
                }
            }
            return out;
        } finally {
            PREPARER.remove();
            Sessions s = sessions;
            if (s != null) {
                s.prepared(snapshot);                                   // a held new version swapped in, its answers cached
            }
            preparing.remove(snapshot, p);
            p.done().complete(null);
        }
    }

    /**
     * The viewers (per-viewer isolation) with a session open now, of any snapshot, other than {@code as}'s: those a preparation of
     * {@code snapshot} covers too (a viewer reading the date before a load, or the date before when a new one arrives).
     */
    private List<ViewerAccess> otherViewers(Snapshot snapshot, ViewerAccess as) {
        Sessions s = sessions;
        if (s == null || "shared".equals(isolation)) {
            return List.of();
        }
        String mine = signature(as);
        return s.keys().stream().filter(k -> k.signature() != null && !k.signature().equals(mine))
                .map(k -> viewers.get(k.signature())).filter(java.util.Objects::nonNull).distinct().toList();
    }

    /**
     * Waits for a preparation of {@code snapshot} running now: at most {@code wait} (an interactive ask: the open wait, or its own deadline
     * after a moved input), then {@code ENG-5025} with the stage the engine names; {@code null}: until it ends. Nothing to wait for: returns
     * at once.
     */
    private void awaitPrepared(Snapshot snapshot, Duration wait) throws EngineException {
        Preparing p = preparing.get(snapshot);
        if (p == null) {
            return;
        }
        try {
            if (wait == null) {
                p.done().get();
            } else {
                p.done().get(Math.max(0, wait.toMillis()), java.util.concurrent.TimeUnit.MILLISECONDS);
            }
        } catch (java.util.concurrent.TimeoutException e) {
            HostControl ctl = p.control().get();
            String stage = ctl == null || ctl.words() == null ? "opening the date" : ctl.words();
            throw new EngineException("ENG-5025", Kind.UNAVAILABLE, "preparing " + snapshot.text() + " since " + p.since() + ": " + stage
                    + "; ask again in a few seconds", Map.of("snapshot", snapshot.text(), "since", p.since().toString(), "stage", stage,
                    "retry-after-seconds", "2"), null);
        } catch (java.util.concurrent.ExecutionException e) {
            // the preparation failed (audited by its ask): this ask opens the date itself
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EngineException("ENG-5010", Kind.CANCELLED, "interrupted while " + snapshot.text() + " was prepared");
        }
    }

    /**
     * How long the once more after a moved input waits for the successor's preparation and open: an interactive ask until its own deadline
     * ({@code limits.request-seconds}, at least one second), others until it opens.
     */
    private static Duration untilDeadline(RequestClass c, Instant deadline) {
        return c == RequestClass.INTERACTIVE ? Duration.ofMillis(Math.max(1000, Duration.between(Instant.now(), deadline).toMillis())) : null;
    }

    /** How long a request of {@code c} waits for an opening session: interactive ones {@code limits.open-wait-seconds}, others until it opens. */
    Duration openWait(RequestClass c) {
        return c == RequestClass.INTERACTIVE ? Duration.ofSeconds(file.limits().openWaitSeconds()) : null;
    }

    /** The business date before the newest (the snapshot {@code previous}); see {@link EngineBuilds#previousDate}. */
    private Optional<LocalDate> previousDate() {
        return EngineBuilds.previousDate(file, binding, data);
    }

    /** The newest date of the snapshot {@code latest} (9.3 rule 4); see {@link EngineBuilds#latestDate}. */
    private Optional<LocalDate> latestDate() {
        return EngineBuilds.latestDate(file, binding, data);
    }

    /**
     * Runs, on a host thread of its own, the named ask of each trigger {@code on} (a {@code prepare} ask opens the newest snapshot and fills
     * the answer cache before any user asks); {@code only}: the triggers of these names only (null: all). Failures are audited by ask.
     */
    private void prepareOn(String on, java.util.function.Predicate<EngineFile.Trigger> only) {
        List<String> names = file.triggers().stream().filter(t -> on.equals(t.on()) && (only == null || only.test(t)))
                .flatMap(t -> t.asks().stream()).distinct().toList();
        if (names.isEmpty()) {
            return;
        }
        List<String> newest = names.stream().filter(n -> !before(n)).toList();
        List<String> previous = names.stream().filter(this::before).toList();
        Runnable work = () -> {
            try {
                runInOrder(newest, RequestClass.EVENT);
            } catch (EngineException | RuntimeException e) {
                LOG.warn("engine {}: the {} trigger's asks {} failed: {}", id, on, newest, e.getMessage());
            }
            if ("start".equals(on)) {
                startQueued = false;                                    // readiness waits for the newest only, never the date before
            }
            try {
                prepareBefore(previous, RequestClass.EVENT);
            } catch (EngineException | RuntimeException e) {
                LOG.warn("engine {}: the {} trigger's asks {} of the date before failed: {}", id, on, previous, e.getMessage());
            }
        };
        if (!"start".equals(on)) {
            background(on, work);
            return;
        }
        // i9a heap A7: the start's preparations run one engine at a time (each reads its tables onto the heap; all at once filled it
        // before anyone asked), and the start's other warm-up work waits for them (StartPreparations.busy). Review D3: a preparation
        // holds the turn at most its trigger's max-wait; one still running then gives the turn up (it goes on, the engine says
        // "preparing"), so an engine whose preparation never ends never stops another's
        Duration turnFor = startTurn();
        com.ash.drishtiplatform.framework.common.support.StartPreparations.Ticket turn = com.ash.drishtiplatform.framework.common.support.StartPreparations.enqueue();
        startQueued = true;
        background(on, () -> {
            try {
                turn.run(() -> {
                    Thread running = background(on + "-asks", work);
                    try {
                        if (!running.join(turnFor)) {
                            LOG.warn("engine {}: its preparation at start still runs after {} s; the next engine's turn begins (it goes on)", id,
                                    turnFor.toSeconds());
                        }
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            } finally {
                startQueued = false;
            }
        });
    }

    /** How long a preparation at start holds the turn: its {@code on: start} trigger's {@code max-wait}, else {@link #START_TURN}. */
    private Duration startTurn() {
        long ms = file.triggers().stream().filter(t -> "start".equals(t.on())).mapToLong(t -> EngineRules.millis(t.maxWait(), START_TURN.toMillis())).max()
                .orElse(START_TURN.toMillis());
        return Duration.ofMillis(Math.max(1, ms));
    }

    /** The turn of a preparation at start when its trigger names no {@code max-wait}. */
    static final Duration START_TURN = Duration.ofMinutes(5);

    /**
     * The data-version look, dispatched from the host's watch thread to a thread of this engine (review D3): the watch thread never runs
     * an engine's asks or preparations. One at a time: a look still running when the next poll comes is not stacked.
     */
    void lookSoon() {
        if (lookDispatched.compareAndSet(false, true)) {
            background("look", () -> {
                try {
                    lookAtDataVersions();
                } catch (RuntimeException e) {
                    LOG.warn("engines: looking at {}'s data versions failed: {}", id, e.toString());
                } finally {
                    lookDispatched.set(false);
                }
            });
        }
    }

    /**
     * A {@code schedule} trigger's asks, dispatched from the host's watch thread to a thread of this engine (review D3): a slow scheduled
     * ask never stalls another engine's health poll or data-version look. A fire while the trigger's last asks still run is skipped.
     */
    void fireSoon(Object trigger, List<String> asks) {
        if (!"running".equals(state())) {
            return;
        }
        if (!firing.add(trigger)) {
            LOG.info("engine {}: the scheduled asks {} still run; this fire is skipped", id, asks);
            return;
        }
        background("schedule", () -> {
            try {
                runAsks(asks, RequestClass.BATCH);
            } catch (EngineException | RuntimeException e) {
                LOG.warn("engines: {}'s scheduled asks {} did not answer: {}", id, asks, e.getMessage());
            } finally {
                firing.remove(trigger);
            }
        });
    }

    /** True from a start's preparation queued until it ended (it may wait for another engine's turn: {@link #preparingWords}). */
    private volatile boolean startQueued;

    /**
     * What readiness waits for of this engine (i9a heap A1), in words, or null when nothing: its preparation at start queued or running,
     * or a preparation of a snapshot no session of which is ready yet (a new date). A new version of a date that answers (stale, its
     * successor preparing) is not waited for: the date answers, noted.
     */
    public String preparingWords() {
        String starting = startingWords();
        if (starting != null) {
            return starting;                                            // readiness waits for a start at most its bound (then FAILED in words)
        }
        Sessions s = sessions;
        java.util.Set<String> answering = new java.util.HashSet<>();
        if (s != null) {
            for (Sessions.State st : s.states()) {
                if (!"opening".equals(st.state())) {
                    answering.add(st.key().snapshot().text());
                }
            }
        }
        for (Map.Entry<Snapshot, Preparing> e : preparing.entrySet()) {
            if (!answering.contains(e.getKey().text()) && !warming.contains(e.getKey())) {
                HostControl c = e.getValue().control().get();
                return id + " prepares " + e.getKey().text() + ": " + (c == null || c.words() == null ? "opening" : c.words());
            }
        }
        return startQueued ? id + " waits its turn to prepare at start (one engine at a time)" : null;
    }

    /** True when a data-version trigger will prepare {@code snapshot}: its prepare ask's snapshot is the newest date, and this is it. */
    private boolean preparationDue(Snapshot snapshot, java.util.Set<String> moved) {
        boolean prepares = file.triggers().stream().filter(t -> "data-version".equals(t.on()) && EngineRules.watches(t, moved)).flatMap(t -> t.asks().stream())
                .map(n -> file.asks().get(n)).anyMatch(a -> a != null && a.prepare() && "latest".equals(String.valueOf(a.snapshot().get("date"))));
        String date = snapshot.dimensions().get("date");
        return prepares && date != null && latestDate().map(d -> d.toString().equals(date)).orElse(false);
    }

    /** Per data-version trigger: the newest snapshot and its inputs' versions last seen, and a change waiting for its quiet period. */
    private final Map<Integer, String> seenLatest = new ConcurrentHashMap<>();
    private final Map<Integer, long[]> pendingLatest = new ConcurrentHashMap<>();

    /**
     * The data-version look (9.3), the one way this host learns that inputs changed (a module that commits data tells the host through
     * {@code inputsChanged}, which looks at once), run for every running engine whether or not its file has a {@code data-version}
     * trigger: when a bound kind's stamp for an open snapshot moved, the snapshot's sessions are stale (each answers, noted, until its
     * successor is ready), so a new data version is always a new key; with the trigger, the named asks are also run again; when the newest snapshot of
     * the trigger's inputs is new (a newer date, or a new version of it: the lake's commit), after the trigger's quiet period (at most its
     * max-wait) its ask runs (a {@code prepare} ask: the new snapshot opened and cached before users ask). Returns the snapshots found stale.
     */
    public List<Snapshot> lookAtDataVersions() {
        looking.lock();
        try {
            return lookAtDataVersionsLocked();
        } finally {
            looking.unlock();
        }
    }

    private List<Snapshot> lookAtDataVersionsLocked() {
        Sessions s = sessions;
        EngineInstance i = current();
        if (s == null || i == null || i.state() != LifecycleState.RUNNING) {
            return List.of();                                           // every running engine's sessions are watched; a trigger only adds its asks
        }
        pinNewest();                                                    // the pin follows a new newest date
        List<Snapshot> stale = new ArrayList<>();
        java.util.Set<String> movedWatched = new java.util.HashSet<>();
        boolean prepareNow = false;
        for (Sessions.Key key : s.keys()) {                            // an open session whose inputs' versions moved since it read them
            // a stale session whose newer version could not be opened: the versions that failed are the ones to compare, so a later load is tried
            boolean failed = s.newerFailed(key);
            if (s.isStale(key) && !failed || stale.contains(key.snapshot())
                    || !((failed ? inputsByKey.get(key) : s.inputsOf(key)) instanceof LakeInputs in)) {
                continue;
            }
            SortedMap<String, String> current = in.currentStamps();
            if (!in.stamps().equals(current)) {
                java.util.Set<String> moved = EngineRules.moved(in.stamps(), current);
                boolean due = preparationDue(key.snapshot(), moved);
                s.stale(key.snapshot(), due);
                if (due) {
                    movedWatched.addAll(moved);
                }
                prepareNow |= due;
                stale.add(key.snapshot());
            }
        }
        if (prepareNow) {
            // the stale newest date prepared at once (its successor is held for it), by the triggers that watch an input that moved
            java.util.Set<String> moved = java.util.Set.copyOf(movedWatched);
            prepareOn("data-version", t -> EngineRules.watches(t, moved));
        }
        if (!stale.isEmpty() && file.triggers().stream().anyMatch(t -> "data-version".equals(t.on()))) {   // re-asks: the trigger's
            for (Map.Entry<String, EngineFile.NamedAsk> a : file.asks().entrySet()) {
                if (a.getValue().prepare()) {
                    continue;                                           // preparations run by their triggers below
                }
                try {
                    runAsk(a.getKey(), RequestClass.EVENT);
                } catch (EngineException e) {
                    // recorded in the audit log by ask
                }
            }
        }
        long nowMs = System.currentTimeMillis();
        for (int t = 0; t < file.triggers().size(); t++) {
            EngineFile.Trigger trig = file.triggers().get(t);
            if (!"data-version".equals(trig.on()) || trig.asks().isEmpty()) {
                continue;
            }
            String newest = newestSignature(trig);
            String was = seenLatest.put(t, newest);
            if (was != null && !was.equals(newest)) {
                boolean first = !pendingLatest.containsKey(t);
                long[] p = pendingLatest.computeIfAbsent(t, k -> new long[] {nowMs, nowMs});
                p[1] = nowMs;
                if (first) {                                            // looked at again when the quiet period ends, not at the next poll
                    long wait = EngineRules.millis(trig.quiet(), 0) + 50;
                    background("quiet", () -> {
                        try {
                            Thread.sleep(wait);
                            lookAtDataVersions();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    });
                }
            }
            long[] p = pendingLatest.get(t);
            if (p != null && (nowMs - p[1] >= EngineRules.millis(trig.quiet(), 0) || nowMs - p[0] >= EngineRules.millis(trig.maxWait(), 60_000))) {
                pendingLatest.remove(t);
                int at = t;
                prepareOn("data-version", x -> file.triggers().indexOf(x) == at);
            }
        }
        return stale;
    }

    /** The newest date of the trigger's inputs and the versions of its inputs on it: a change is a new snapshot to prepare. */
    private String newestSignature(EngineFile.Trigger t) {
        Optional<LocalDate> newest = latestDate();
        StringBuilder sig = new StringBuilder(newest.map(LocalDate::toString).orElse("none")).append('|');
        List<String> names = t.inputs().isEmpty() ? List.copyOf(binding.inputs().keySet()) : t.inputs();
        for (String input : names) {
            InputBinder.Bound b = binding.inputs().get(input);
            if (b != null) {
                b.kinds().forEach(k -> sig.append(k).append('=').append(newest.flatMap(d -> data.stamp(k, d)).orElse("?")).append(';'));
            }
        }
        return sig.toString();
    }

    /** The snapshots being prepared now, each with since when and the stage the engine names (the engine card). */
    public List<Map<String, String>> preparingNow() {
        List<Map<String, String>> out = new ArrayList<>();
        preparing.forEach((snap, p) -> {
            HostControl c = p.control().get();
            out.add(Map.of("snapshot", snap.text(), "since", p.since().toString(), "stage", c == null || c.words() == null ? "opening" : c.words()));
        });
        return out;
    }

    /** Each session as the engine card shows it: opening (the stage the engine named), ready, or stale (its successor opening). */
    public List<Sessions.State> sessionStates() {
        Sessions s = sessions;
        return s == null ? List.of() : s.states();
    }

    /** The triggers the host does not run yet, in words for the Admin card (9.3 rule 2: not an error). */
    public List<String> waiting() {
        List<String> out = new ArrayList<>();
        for (EngineFile.Trigger t : file == null ? List.<EngineFile.Trigger>of() : file.triggers()) {
            if ("changes".equals(t.on()) || "after".equals(t.on())) {
                out.add(t.on() + (t.input() != null ? " on " + t.input() : "") + ": waiting: not configured on this server yet");
            }
        }
        return out;
    }

    @Override
    public void close() {
        shutdown("");
    }
}
