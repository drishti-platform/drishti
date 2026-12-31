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
package com.ash.drishtiplatform.framework.jobs;

import com.ash.drishtiplatform.api.kernel.preview.JobContext;
import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.api.kernel.preview.JobSchedule;
import com.ash.drishtiplatform.api.kernel.preview.JobResult;
import com.ash.drishtiplatform.api.kernel.preview.JobTarget;
import com.ash.drishtiplatform.api.kernel.preview.JobView;
import com.ash.drishtiplatform.api.kernel.preview.Jobs;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunRecord;
import com.ash.drishtiplatform.framework.jobs.schedule.Schedule;
import com.ash.drishtiplatform.framework.jobs.schedule.Schedules;
import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Drishti Jobs: the one scheduler of a node. One clock thread computes the next fires; each run starts on a virtual thread, through the
 * run layer's {@link RunExecutor} (its journal is the record), behind limits per job (overlap), per group and per budget class. The facts
 * it needs come through {@link Ports}; it depends on no capability.
 *
 * <ul>
 *   <li><b>Fires.</b> A job's text through {@link Schedules#of}; an {@code every} measured from the end of each run, or from fire to fire
 *       with {@code fixedRate}; the first after {@code first} (default one period). A clock that jumped fires once, never a burst.
 *   <li><b>Misfire.</b> {@code RUN_ONCE}: at start (or at registration after start) one catch-up run when the fire after the last one
 *       known is past and within the grace (null grace: however late), staggered by {@link Budgets#catchUpStagger()}. "Last fired" is the
 *       seed the host passed ({@link #seedLastFired}: the state a moved clock kept) or else the journal's newest run of the job; a job never
 *       run has no catch-up.
 *   <li><b>Quiet jobs.</b> A job with {@code every} under {@link #QUIET_UNDER} journals a run only when its state changes (ok to failed
 *       and back), every failure, and one summary an hour; a run whose target answers {@code skipped} (nothing was due) writes nothing.
 *   <li><b>Switches.</b> A job its host says is not active is journalled {@code refused} with the words, never run, never an error.
 *       Paused jobs do not fire by clock or event; Run now still works.
 * </ul>
 */
public final class JobService implements JobsAdmin, AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(JobService.class);

    /** An {@code every} under this is a quiet job (state changes, failures and an hourly summary in the journal). */
    public static final Duration QUIET_UNDER = Duration.ofMinutes(5);
    /** The longest the clock thread sleeps without looking. */
    static final Duration LOOK_AT_LEAST_EVERY = Duration.ofSeconds(30);

    // ------------------------------------------------------------------------------------------------------------ ports

    /**
     * Whether this node runs a cluster-once job now (on a single node: true). The host decides from the job: with an owner key, the owner
     * of that key; without one, a module's job follows the module's placement and a host job is owned by its id.
     */
    @FunctionalInterface
    public interface OwnerCheck {
        boolean ownsHere(JobDefinition job);
    }

    /** The existing admin switches ledger, for pauses (no table of its own). */
    public interface PauseLedger {

        /** The pause of a job, or empty when it is not paused. */
        Optional<Pause> paused(String job);

        void set(String job, boolean paused, String by, String reason);

        /** Who paused a job, when, and why. */
        record Pause(String by, Instant at, String reason) {}

        /** A ledger in memory (tests, and a node without the switches ledger). */
        static PauseLedger inMemory(Clock clock) {
            Map<String, Pause> m = new java.util.concurrent.ConcurrentHashMap<>();
            return new PauseLedger() {
                @Override
                public Optional<Pause> paused(String job) {
                    return Optional.ofNullable(m.get(job));
                }

                @Override
                public void set(String job, boolean paused, String by, String reason) {
                    if (paused) {
                        m.put(job, new Pause(by, clock.instant(), reason));
                    } else {
                        m.remove(job);
                    }
                }
            };
        }
    }

    /** One audit event per operator action. */
    @FunctionalInterface
    public interface JobAudit {
        void record(String action, String job, String by, String node, String reason);
    }

    /** The site's business zone, calendars and business date. */
    public interface BusinessDates {

        ZoneId zone();

        /** The named calendar; null = the site's. */
        BusinessCalendar calendar(String name);

        LocalDate businessDate(Instant at);
    }

    /**
     * What the scheduler asks of its host.
     *
     * @param node   this node's name
     * @param owner  the placement answer for cluster-once jobs
     * @param pauses the pause ledger
     * @param audit  operator actions
     * @param dates  zone, calendars, business date
     */
    public record Ports(Supplier<String> node, OwnerCheck owner, PauseLedger pauses, JobAudit audit, BusinessDates dates) {}

    /**
     * The node's budgets ({@code drishti.jobs.budget.io|heavy|worker}, {@code drishti.jobs.max-waiting}, {@code drishti.jobs.catch-up-stagger}):
     * slots per class ({@code light} has no limit), how many admitted fires may wait for a slot, and the spacing of catch-up runs at start.
     */
    public record Budgets(int io, int heavy, int worker, int maxWaiting, Duration catchUpStagger) {

        public static final String IO = "drishti.jobs.budget.io";
        public static final String HEAVY = "drishti.jobs.budget.heavy";
        public static final String WORKER = "drishti.jobs.budget.worker";
        public static final String MAX_WAITING = "drishti.jobs.max-waiting";
        public static final String CATCH_UP_STAGGER = "drishti.jobs.catch-up-stagger";
        public static final Budgets DEFAULTS = new Budgets(4, 1, 2, 1000, Duration.ofSeconds(5));

        public Budgets {
            if (io < 1 || heavy < 1 || worker < 1 || maxWaiting < 0) {
                throw new IllegalArgumentException("job budgets are at least 1 a class, and the waiting line 0 or more");
            }
            catchUpStagger = catchUpStagger == null ? Duration.ZERO : catchUpStagger;
        }

        /** From the settings, each with its default; durations as {@code 5s}, {@code 2m}. */
        public static Budgets of(java.util.function.BiFunction<String, String, String> property) {
            return new Budgets(whole(property, IO, "4"), whole(property, HEAVY, "1"), whole(property, WORKER, "2"), whole(property, MAX_WAITING, "1000"),
                    Duration.parse("PT" + property.apply(CATCH_UP_STAGGER, "5s").strip().toUpperCase(java.util.Locale.ROOT)));
        }

        private static int whole(java.util.function.BiFunction<String, String, String> property, String name, String dflt) {
            String v = property.apply(name, dflt);
            try {
                return Integer.parseInt(v.strip());
            } catch (RuntimeException e) {
                throw new IllegalArgumentException(name + " is a whole number (found " + v + ")");
            }
        }

        int slots(JobDefinition.Resources r) {
            return switch (r) {
                case LIGHT -> Integer.MAX_VALUE;
                case IO -> io;
                case HEAVY -> heavy;
                case WORKER -> worker;
            };
        }
    }

    // ------------------------------------------------------------------------------------------------------------ state

    /** One registered job on this node. */
    private final class Entry {
        final JobDefinition def;
        final JobTarget target;
        final Schedule schedule;
        final Instant registered;
        Instant next;
        Instant retryAt;
        Instant catchUpAt;
        Instant catchUpFor;
        int attempt;
        Instant lastFired;
        boolean skipNext;
        int running;
        Fire waiting;
        Instant lastStart;
        String lastState = "";
        Duration lastDuration;
        int failuresInARow;
        String quietState;
        Instant quietSince;
        int quietOk;
        int quietFailed;

        Entry(JobDefinition def, JobTarget target, Schedule schedule, Instant registered) {
            this.def = def;
            this.target = target;
            this.schedule = schedule;
            this.registered = registered;
        }

        boolean quiet() {
            return def.when().every() != null && def.when().every().compareTo(QUIET_UNDER) < 0;
        }
    }

    /** A fire on its way to a run. */
    private record Fire(Entry entry, Instant scheduledFor, String trigger, String by) {}

    /** A run in flight: its slots are released once, whichever comes first (the body returns, or the run layer has ended it). */
    private static final class Active {
        final String id;
        final Fire fire;
        final Instant started;
        final AtomicBoolean released = new AtomicBoolean();
        final AtomicBoolean cancel = new AtomicBoolean();
        /** The entry whose running count holds this run: the one it fired under, or the entry that replaced it (guarded by the service). */
        Entry countedOn;

        Active(String id, Fire fire, Instant started) {
            this.id = id;
            this.fire = fire;
            this.started = started;
            this.countedOn = fire.entry();
        }
    }

    private final Ports ports;
    private final RunExecutor executor;
    private final Budgets budgets;
    private final Clock clock;
    private final Map<String, Entry> jobs = new TreeMap<>();
    private final Map<String, Instant> seeds = new HashMap<>();
    private final Map<String, Integer> groupInUse = new HashMap<>();
    private final Map<JobDefinition.Resources, Integer> classInUse = new HashMap<>();
    private final Deque<Fire> waitingForSlot = new ArrayDeque<>();
    private final Map<String, Active> active = new LinkedHashMap<>();
    private volatile boolean started;
    private volatile boolean closed;
    private volatile Instant lastLook = Instant.EPOCH;
    private final java.util.concurrent.atomic.AtomicLong looks = new java.util.concurrent.atomic.AtomicLong();
    /** When the clock thread wakes next, while it sleeps (null otherwise); guarded by this. */
    private Instant wakeAt;
    private Thread clockThread;
    /** The one-shots waiting on the clock ({@link #later}). */
    private final List<Later> laters = new ArrayList<>();

    /** A one-shot of a host service: when, a name for its thread, the work. */
    private static final class Later {
        final Instant due;
        final String name;
        final Runnable work;

        Later(Instant due, String name, Runnable work) {
            this.due = due;
            this.name = name;
            this.work = work;
        }
    }

    public JobService(Ports ports, RunExecutor executor, Budgets budgets, Clock clock) {
        this.ports = Objects.requireNonNull(ports, "ports");
        this.executor = Objects.requireNonNull(executor, "executor");
        this.budgets = budgets == null ? Budgets.DEFAULTS : budgets;
        this.clock = clock;
        // told under the executor's lock: the slots are given back on a thread of their own, never waiting for this lock there
        executor.onEnd(r -> {
            if (r.job() != null && r.trigger() != null && !"action".equals(r.trigger())) {
                Thread.ofVirtual().name("jobs-run-end").start(() -> ended(r.runId(), r.state()));
            }
        });
    }

    private synchronized void ended(String runId, String state) {
        Active a = active.get(runId);
        if (a != null) {
            finished(a, state, clock.instant());
        }
    }

    // ------------------------------------------------------------------------------------------------------------ registration

    /**
     * The door a module would get: register, remove and read its own jobs only. Host only in this release: no kernel hands it to a module
     * ({@code JobsSource} has no implementation); module schedules come from their manifest's engine triggers and feed refresh.
     */
    public Jobs forModule(String module) {
        String prefix = module + "/";
        return new Jobs() {
            private void own(String job) {
                if (job == null || !job.startsWith(prefix)) {
                    throw new IllegalArgumentException("module " + module + " registers and reads only its own jobs (" + prefix + "…), not '" + job + "'");
                }
            }

            @Override
            public void register(JobDefinition definition, JobTarget target) {
                own(definition.id());
                JobService.this.register(definition, target);
            }

            @Override
            public void remove(String job) {
                own(job);
                JobService.this.remove(job);
            }

            @Override
            public List<JobView> list() {
                return JobService.this.list().stream().filter(v -> v.id().startsWith(prefix)).toList();
            }

            @Override
            public JobView show(String job) {
                own(job);
                return JobService.this.show(job);
            }

            @Override
            public Optional<Instant> next(String job) {
                own(job);
                return JobService.this.next(job);
            }
        };
    }

    /**
     * The state a moved clock kept of its last fire (a stored next run, a "last warm-up" file), passed before the job is registered so that
     * misfire on the first start after the move sees it. Host only.
     */
    public synchronized void seedLastFired(String job, Instant lastFired) {
        if (lastFired != null) {
            seeds.put(job, lastFired);
        }
    }

    /** Registers (or replaces) a job; a schedule text the job dialect does not read is refused in words. */
    public void register(JobDefinition definition, JobTarget target) {
        register(definition, target, Schedules.of(definition.when()));
    }

    /**
     * Registers (or replaces) a job whose schedule text the host read in its own dialect (a lake maintenance time, {@link
     * Schedules.Dialect#LAKE}); the definition's text and zone are what the pages show. Host only.
     */
    public void register(JobDefinition definition, JobTarget target, Schedule schedule) {
        Objects.requireNonNull(target, "target");
        synchronized (this) {
            Instant now = clock.instant();
            Entry old = jobs.get(definition.id());
            Entry e = new Entry(definition, target, schedule, now);
            if (old != null) {
                e.lastStart = old.lastStart;
                e.lastState = old.lastState;
                e.lastDuration = old.lastDuration;
                e.failuresInARow = old.failuresInARow;
                e.lastFired = old.lastFired;
                for (Active a : active.values()) {                    // the runs in flight move to the new entry: they still count against overlap
                    if (a.countedOn == old) {
                        a.countedOn = e;
                        e.running++;
                    }
                }
                old.running = 0;
            } else {
                e.lastFired = lastKnownFire(definition.id());
            }
            e.next = firstFire(e, now);
            jobs.put(definition.id(), e);
            if (started && old == null) {
                catchUp(List.of(e), now);
            }
            notifyAll();
        }
    }

    /** Removes a job's triggers at once; a run in flight ends as its on-disable says (cancel asks it to stop). Its journal stays. */
    public synchronized void remove(String job) {
        Entry e = jobs.remove(job);
        if (e == null) {
            return;
        }
        waitingForSlot.removeIf(f -> f.entry() == e);
        if (e.def.onDisable() == JobDefinition.OnDisable.CANCEL) {
            for (Active a : new ArrayList<>(active.values())) {
                if (a.countedOn == e) {
                    cancelActive(a, "system");
                }
            }
        }
    }

    private Instant firstFire(Entry e, Instant now) {
        if (e.schedule == null || !e.def.enabled()) {
            return null;                                              // declared off: listed, never fired, no row a day (Run now is refused in words)
        }
        if (e.def.when().every() != null) {
            return now.plus(e.def.when().first() != null ? e.def.when().first() : e.def.when().every());
        }
        return nextOnClock(e, now);
    }

    private Instant nextOnClock(Entry e, Instant after) {
        return e.schedule.next(after, zone(e.def), ports.dates() == null ? null : ports.dates().calendar(e.def.when().calendar())).orElse(null);
    }

    private ZoneId zone(JobDefinition d) {
        return d.when().zone() != null ? d.when().zone() : ports.dates() != null ? ports.dates().zone() : ZoneId.of("UTC");
    }

    private Instant lastKnownFire(String job) {
        Instant seed = seeds.remove(job);
        if (seed != null) {
            return seed;
        }
        return executor.journal().byJob(job, 1).stream().findFirst()
                .map(r -> r.scheduledFor() != null ? r.scheduledFor() : r.started() != null ? r.started() : r.queued()).orElse(null);
    }

    // ------------------------------------------------------------------------------------------------------------ the clock

    /**
     * Registers a host chore that runs on each node: every {@code every} measured from the end of a run, the first {@code first} after the
     * registration (null: one period). The work's exception fails the run (journalled, shown on the Jobs page); the next run is still
     * due. The handle removes the job.
     *
     * @param id the job's id ({@code host/<name>})
     */
    public AutoCloseable everyOnEachNode(String id, String title, Duration every, Duration first, Runnable work) {
        String name = id.substring(id.indexOf('/') + 1);
        register(JobDefinition.hostChore(id, title, JobSchedule.every(every, first, false), JobDefinition.Target.host(name), JobDefinition.Where.EVERY_NODE),
                ctx -> {
                    work.run();
                    return com.ash.drishtiplatform.api.kernel.preview.JobResult.ok("");
                });
        return () -> remove(id);
    }

    /**
     * Runs {@code work} once, on a virtual thread of its own, when {@code delay} has passed: the scheduler's timer for a short wait inside a
     * host service (a refresh a little after a load), with no job row and nothing in the journal. A failure is logged. The handle cancels
     * the work while it waits; a closed scheduler runs nothing more.
     */
    public synchronized AutoCloseable later(Duration delay, String name, Runnable work) {
        if (closed) {
            throw new java.util.concurrent.RejectedExecutionException("the scheduler is closed: " + name + " does not run");
        }
        Later l = new Later(clock.instant().plus(delay.isNegative() ? Duration.ZERO : delay), name, work);
        laters.add(l);
        if (wakeAt == null || l.due.isBefore(wakeAt)) {             // wake the clock only when it would sleep past this one (a re-armed timer often would not)
            notifyAll();
        }
        return () -> {
            synchronized (JobService.this) {
                laters.remove(l);
            }
        };
    }

    private void startLaters(Instant now) {
        for (java.util.Iterator<Later> it = laters.iterator(); it.hasNext(); ) {
            Later l = it.next();
            if (!l.due.isAfter(now)) {
                it.remove();
                Thread.ofVirtual().name("drishti-jobs-later-" + l.name).start(() -> {
                    try {
                        l.work.run();
                    } catch (RuntimeException e) {
                        LOG.warn("{}: {}", l.name, e.toString());
                    }
                });
            }
        }
    }

    /** Starts the clock thread, after the catch-up of the jobs registered so far. */
    public synchronized JobService start() {
        startWithoutThread();
        clockThread = Thread.ofPlatform().name("drishti-jobs-clock").daemon(true).start(this::loop);
        return this;
    }

    /** The catch-up of {@link #start} without the clock thread (tests drive {@link #tick}). */
    public synchronized JobService startWithoutThread() {
        started = true;
        catchUp(new ArrayList<>(jobs.values()), clock.instant());
        tick();
        return this;
    }

    /** How many looks of the clock this scheduler has made (a measure of its cost under load). */
    long looks() {
        return looks.get();
    }

    private void loop() {
        while (!closed) {
            try {
                tick();
                synchronized (this) {
                    Instant soonest = soonest();
                    long ms = soonest == null ? LOOK_AT_LEAST_EVERY.toMillis()
                            : Math.max(1, Math.min(LOOK_AT_LEAST_EVERY.toMillis(), Duration.between(clock.instant(), soonest).toMillis()));
                    wakeAt = clock.instant().plusMillis(ms);
                    try {
                        wait(ms);
                    } finally {
                        wakeAt = null;
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException e) {
                LOG.warn("jobs clock: {}", e.toString());
            }
        }
    }

    private Instant soonest() {
        Instant s = null;
        for (Entry e : jobs.values()) {
            for (Instant t : new Instant[] {e.next, e.retryAt, e.catchUpAt}) {
                if (t != null && (s == null || t.isBefore(s))) {
                    s = t;
                }
            }
        }
        for (Later l : laters) {
            if (s == null || l.due.isBefore(s)) {
                s = l.due;
            }
        }
        return s;
    }

    /** One look of the clock: the runs the run layer has ended, every due catch-up, retry and fire, then the waiting line. */
    public synchronized void tick() {
        Instant now = clock.instant();
        lastLook = now;
        looks.incrementAndGet();
        for (Active a : new ArrayList<>(active.values())) {
            if (!a.id.startsWith("q-")) {
                executor.journal().get(a.id).filter(RunRecord::finished).ifPresent(r -> finished(a, r.state(), now));
            }
        }
        for (Entry e : new ArrayList<>(jobs.values())) {
            try {
                look(e, now);
            } catch (RuntimeException x) {                            // one job's trouble (a journal it cannot write) never stops the others
                LOG.warn("job {}: its fire failed: {}", e.def.id(), RunExecutor.describe(x));
            }
        }
        drain(now);
        if (!closed) {
            startLaters(now);
        }
    }

    /** One job's due catch-up, retry and fire. */
    private void look(Entry e, Instant now) {
        {
            if (e.catchUpAt != null && !e.catchUpAt.isAfter(now)) {
                Instant forFire = e.catchUpFor;
                e.catchUpAt = null;
                e.catchUpFor = null;
                fire(new Fire(e, forFire, "catch-up", e.def.runAs()), now);
            }
            if (e.retryAt != null && !e.retryAt.isAfter(now)) {
                Instant at = e.retryAt;
                e.retryAt = null;
                fire(new Fire(e, at, "retry", e.def.runAs()), now);
            }
            if (e.next != null && !e.next.isAfter(now)) {
                Instant due = e.next;
                e.next = afterFire(e, due, now);
                if (paused(e)) {
                    restartEvery(e, now);
                } else if (e.skipNext) {
                    e.skipNext = false;
                    restartEvery(e, now);
                    journalNotRun(e, due, "schedule", e.def.runAs(), RunRecord.SKIPPED, "skipped once, as an operator asked");
                } else {
                    fire(new Fire(e, due, "schedule", e.def.runAs()), now);
                }
            }
        }
    }


    /** The next fire after one that is due now: on the clock (never in the past, so a clock that jumped fires once), or by its every. */
    private Instant afterFire(Entry e, Instant due, Instant now) {
        if (e.def.when().every() != null) {
            if (!e.def.when().fixedRate()) {
                return null;                                          // set when the run ends, or now when the fire does not run
            }
            Instant n = due.plus(e.def.when().every());
            while (!n.isAfter(now)) {
                n = n.plus(e.def.when().every());
            }
            return n;
        }
        Instant n = nextOnClock(e, due);
        return n != null && !n.isAfter(now) ? nextOnClock(e, now) : n;
    }

    private boolean paused(Entry e) {
        return ports.pauses() != null && ports.pauses().paused(e.def.id()).isPresent();
    }

    // ------------------------------------------------------------------------------------------------------------ fires and limits

    /** A fire: switches, owner, overlap, then a slot (or the waiting line, or refused when that is full). Answers the run's id, or null. */
    private String fire(Fire f, Instant now) {
        Entry e = f.entry();
        if (!"admin".equals(f.trigger())) {
            e.lastFired = f.scheduledFor();
        }
        if (!e.def.enabled()) {
            return endWithoutRun(f, RunRecord.REFUSED, "not active: the job is declared off", now);
        }
        if (e.def.where() == JobDefinition.Where.CLUSTER_ONCE && ports.owner() != null && !ports.owner().ownsHere(e.def)) {
            if ("admin".equals(f.trigger())) {
                return endWithoutRun(f, RunRecord.REFUSED, "another node runs this job (the owner of " + e.def.ownerKey() + "): run it there", now);
            }
            restartEvery(e, now);
            return null;                                              // the owner's node fires it; nothing to write here
        }
        if (e.running > 0) {
            switch (e.def.concurrency().self()) {
                case SKIP -> {
                    return endWithoutRun(f, RunRecord.SKIPPED, "the run before is still running", now);
                }
                case QUEUE -> {
                    if (e.waiting == null) {
                        e.waiting = f;
                        return null;
                    }
                    return endWithoutRun(f, RunRecord.SKIPPED, "the run before is still running and one more is waiting", now);
                }
                case ALLOW -> {
                    // runs beside it
                }
            }
        }
        if (!slotFree(e)) {
            if (waitingForSlot.size() >= budgets.maxWaiting()) {
                return endWithoutRun(f, RunRecord.REFUSED, "the waiting line of this node's jobs is full (" + waitingForSlot.size()
                        + " waiting): it runs at its next fire", now);
            }
            waitingForSlot.addLast(f);
            return null;
        }
        return launch(f, now);
    }

    private boolean slotFree(Entry e) {
        String g = e.def.concurrency().group();
        if (g != null && groupInUse.getOrDefault(g, 0) >= e.def.concurrency().max()) {
            return false;
        }
        return classInUse.getOrDefault(e.def.resources(), 0) < budgets.slots(e.def.resources());
    }

    private void take(Entry e, int sign) {
        String g = e.def.concurrency().group();
        if (g != null) {
            groupInUse.merge(g, sign, Integer::sum);
        }
        classInUse.merge(e.def.resources(), sign, Integer::sum);
    }

    /** Starts the fires waiting for a slot whose slot is free now, oldest first. */
    private void drain(Instant now) {
        for (Iterator<Fire> it = waitingForSlot.iterator(); it.hasNext();) {
            Fire f = it.next();
            if (jobs.get(f.entry().def.id()) != f.entry()) {
                it.remove();
                continue;
            }
            boolean selfFree = f.entry().running == 0 || f.entry().def.concurrency().self() == JobDefinition.Overlap.ALLOW;
            if (selfFree && slotFree(f.entry())) {
                it.remove();
                launch(f, now);
            }
        }
    }

    private String launch(Fire f, Instant now) {
        Entry e = f.entry();
        e.running++;
        e.lastStart = now;
        take(e, +1);
        if (e.quiet()) {
            String id = "q-" + e.def.id() + "-" + now.toEpochMilli() + "-" + System.nanoTime();
            Active a = new Active(id, f, now);
            active.put(id, a);
            Thread.ofVirtual().name("job-" + e.def.id()).start(() -> quietRun(a));
            return id;
        }
        Active[] holder = new Active[1];
        Object ready = new Object();
        String id;
        try {
            id = executor.submitScheduled(new RunExecutor.Scheduled(e.def.id(), f.trigger(), f.by(), e.def.runAs(), f.scheduledFor(), e.def.timeout(),
                run -> {
                    synchronized (ready) {
                        while (holder[0] == null) {
                            ready.wait();
                        }
                    }
                    JobResult r = e.target.run(new Context(e, f, run::cancelled, run::runId, run::progress, run::step, run::log));
                    return switch (r.state()) {
                        case JobResult.OK -> RunExecutor.Result.done(r.words(), Map.of());
                        case JobResult.FAILED -> RunExecutor.Result.failed(r.words());
                        default -> RunExecutor.Result.ended(r.state(), r.words());
                    };
                }));
        } catch (RuntimeException x) {                                // the journal could not be written, or the run layer is stopping
            e.running = Math.max(0, e.running - 1);
            take(e, -1);
            LOG.warn("job {}: the run could not start: {}", e.def.id(), RunExecutor.describe(x));
            restartEvery(e, now);
            return null;
        }
        Active a = new Active(id, f, now);
        active.put(id, a);
        synchronized (ready) {
            holder[0] = a;
            ready.notifyAll();
        }
        return id;
    }

    private void quietRun(Active a) {
        Entry e = a.fire.entry();
        String state = null;
        String words = null;
        try {
            JobResult r = e.target.run(new Context(e, a.fire, a.cancel::get, () -> a.id, (w, x) -> { }, (n, of) -> { },
                    line -> LOG.info("job {}: {}", e.def.id(), line)));
            state = switch (r.state()) {
                case JobResult.OK -> RunRecord.DONE;
                case JobResult.FAILED -> RunRecord.FAILED;
                default -> r.state();
            };
            words = r.words();
        } catch (Exception x) {
            LOG.error("job {} failed: {}", e.def.id(), RunExecutor.describe(x), x);
            state = RunRecord.FAILED;
            words = "the job failed: " + x.getClass().getSimpleName() + "; an administrator can see the server log";
        } finally {
            if (state == null) {                                      // an error of the JVM: the run still ends, the error goes on
                state = RunRecord.FAILED;
                words = "the job failed: an error of the JVM; an administrator can see the server log";
            }
            quietEnded(e, a, state, words);
        }
    }

    private synchronized void quietEnded(Entry e, Active a, String state, String words) {
        Instant now = clock.instant();
        if (!RunRecord.SKIPPED.equals(state)) {
            quietJournal(e, a, state, words, now);
        }
        finished(a, RunRecord.SKIPPED.equals(state) ? null : state, now);
    }

    /** A quiet job's journal: a run when the state changed or failed, and one summary row an hour. */
    private void quietJournal(Entry e, Active a, String state, String words, Instant now) {
        if (e.quietSince == null) {
            e.quietSince = now;
        }
        if (RunRecord.DONE.equals(state)) {
            e.quietOk++;
        } else {
            e.quietFailed++;
        }
        if (!state.equals(e.quietState) || RunRecord.FAILED.equals(state)) {
            executor.recordEnded(e.def.id(), a.fire.trigger(), a.fire.by(), e.def.runAs(), a.fire.scheduledFor(), a.started, state, words);
            e.quietState = state;
        }
        if (!e.quietSince.plus(Duration.ofHours(1)).isAfter(now)) {
            executor.recordEnded(e.def.id(), "schedule", e.def.runAs(), e.def.runAs(), now, now, RunRecord.DONE,
                    "in the last hour: " + e.quietOk + " runs ok, " + e.quietFailed + " failed");
            e.quietSince = now;
            e.quietOk = 0;
            e.quietFailed = 0;
        }
    }

    /** A run's end, once: slots back, the job's last state, retries, the waiting fire, the next every. State null: nothing was due. */
    private void finished(Active a, String state, Instant now) {
        if (!a.released.compareAndSet(false, true)) {
            return;
        }
        active.remove(a.id);
        take(a.fire.entry(), -1);                                     // the slot the fire took, by the definition it fired under
        Entry e = a.countedOn;                                        // the entry that holds its count: never one registered after a remove
        e.running = Math.max(0, e.running - 1);
        if (state != null) {
            e.lastState = state;
            e.lastDuration = Duration.between(a.started, now);
            if (RunRecord.FAILED.equals(state)) {
                e.failuresInARow++;
                retryLater(e, a.fire, now);
            } else if (RunRecord.DONE.equals(state)) {
                e.failuresInARow = 0;
                e.attempt = 0;
            }
        }
        restartEvery(e, now);
        Fire w = e.waiting;
        e.waiting = null;
        if (w != null && jobs.get(e.def.id()) == e) {
            fire(w, now);
        }
        drain(now);
        notifyAll();
    }

    /** An every measured from the end of the run: the next fire once nothing of the job runs. */
    private void restartEvery(Entry e, Instant now) {
        if (e.def.enabled() && e.def.when().every() != null && !e.def.when().fixedRate() && e.next == null && e.running == 0
                && jobs.get(e.def.id()) == e) {                       // a job declared off never gets a next fire, whatever ended
            e.next = now.plus(e.def.when().every());
        }
    }

    private void retryLater(Entry e, Fire f, Instant now) {
        JobDefinition.Retries r = e.def.retries();
        if ("admin".equals(f.trigger()) || e.attempt >= r.max()) {
            e.attempt = 0;
            return;
        }
        Duration wait = Duration.ofMillis((long) (r.backoff().toMillis() * Math.pow(r.factor(), e.attempt)));
        e.attempt++;
        e.retryAt = now.plus(wait);
    }

    private String endWithoutRun(Fire f, String state, String words, Instant now) {
        Entry e = f.entry();
        restartEvery(e, now);
        if (e.quiet() && !"admin".equals(f.trigger())) {              // a person's Run now always gets its row, so its answer can say what happened
            if (RunRecord.SKIPPED.equals(state) || state.equals(e.quietState)) {
                return null;
            }
            e.quietState = state;
        }
        return journalNotRun(e, f.scheduledFor(), f.trigger(), f.by(), state, words);
    }

    private String journalNotRun(Entry e, Instant scheduledFor, String trigger, String by, String state, String words) {
        e.lastState = state;
        return executor.recordEnded(e.def.id(), trigger, by, e.def.runAs(), scheduledFor, null, state, words);
    }

    // ------------------------------------------------------------------------------------------------------------ misfire

    /** One catch-up per job whose fire after the last one known is past (within the grace), staggered; never a burst. */
    private void catchUp(List<Entry> entries, Instant now) {
        int k = (int) jobs.values().stream().filter(x -> x.catchUpAt != null).count();
        for (Entry e : entries) {
            if (e.def.misfire() != JobDefinition.Misfire.RUN_ONCE || e.schedule == null || !e.def.enabled() || e.lastFired == null || e.def.when().every() != null
                    || e.catchUpAt != null) {
                continue;
            }
            Instant due = nextOnClock(e, e.lastFired);
            if (due == null || !due.isBefore(now) || paused(e)) {
                continue;
            }
            if (e.def.grace() != null && due.plus(e.def.grace()).isBefore(now)) {
                continue;
            }
            e.catchUpFor = due;
            e.catchUpAt = now.plus(budgets.catchUpStagger().multipliedBy(k++));
        }
    }

    // ------------------------------------------------------------------------------------------------------------ events

    /** An event the host saw ({@code load-ready} with its kind, …): every job that declared it in also-on fires once (trigger {@code event}). */
    public synchronized void event(String name, String argument) {
        Instant now = clock.instant();
        for (Entry e : new ArrayList<>(jobs.values())) {
            for (String on : e.def.alsoOn()) {
                int c = on.indexOf(':');
                String n = c < 0 ? on : on.substring(0, c);
                String arg = c < 0 ? null : on.substring(c + 1);
                if (n.equals(name) && (arg == null || arg.equals(argument)) && !paused(e)) {
                    fire(new Fire(e, now, "event", e.def.runAs()), now);
                    break;
                }
            }
        }
        drain(now);
    }

    // ------------------------------------------------------------------------------------------------------------ operators

    @Override
    public synchronized String runNow(String job, String by, String reason) {
        Entry e = entry(job);
        audit("run", job, by, reason);
        Instant now = clock.instant();
        String id = fire(new Fire(e, now, "admin", by), now);
        return id != null ? id : "waiting";
    }

    @Override
    public synchronized void pause(String job, String by, String reason) {
        entry(job);
        ports.pauses().set(job, true, by, reason);
        audit("pause", job, by, reason);
    }

    @Override
    public synchronized void resume(String job, String by, String reason) {
        Entry e = entry(job);
        ports.pauses().set(job, false, by, reason);
        audit("resume", job, by, reason);
        Instant now = clock.instant();
        if (e.next != null && !e.next.isAfter(now)) {
            e.next = firstFire(e, now);
        }
        notifyAll();
    }

    @Override
    public synchronized void skipNext(String job, String by, String reason) {
        entry(job).skipNext = true;
        audit("skip-next", job, by, reason);
    }

    @Override
    public synchronized boolean cancel(String runId, String by, String reason) {
        Active a = active.get(runId);
        if (a == null) {
            return false;
        }
        audit("cancel", a.fire.entry().def.id(), by, reason);
        cancelActive(a, by);
        return true;
    }

    private void cancelActive(Active a, String by) {
        a.cancel.set(true);
        if (!a.id.startsWith("q-")) {
            try {
                executor.cancel(a.id, by);
            } catch (RunExecutor.Refused ended) {
                LOG.debug("run {} had ended before its cancel", a.id);
            }
        }
    }

    private void audit(String action, String job, String by, String reason) {
        if (ports.audit() != null) {
            ports.audit().record(action, job, by, node(), reason == null ? "" : reason);
        }
    }

    private Entry entry(String job) {
        Entry e = jobs.get(job);
        if (e == null) {
            throw new NoSuchElementException("no job " + job + " on this node");
        }
        return e;
    }

    private String node() {
        return ports.node() == null ? "" : ports.node().get();
    }

    // ------------------------------------------------------------------------------------------------------------ reads

    /** Every job on this node, by module then id. */
    public synchronized List<JobView> list() {
        return jobs.values().stream().sorted(Comparator.comparing((Entry e) -> e.def.module()).thenComparing(e -> e.def.id())).map(this::view).toList();
    }

    /** One job. @throws NoSuchElementException a job not registered */
    public synchronized JobView show(String job) {
        return view(entry(job));
    }

    /** The next fire on this node, empty when paused, not active, or not timed. */
    public synchronized Optional<Instant> next(String job) {
        Entry e = entry(job);
        if (paused(e)) {
            return Optional.empty();
        }
        return Optional.ofNullable(e.next);
    }

    /**
     * Waits until no run of the job (null: of any job) is in flight on this node, at most {@code max}; true when none is. For an orderly
     * stop, and for tests that must not race a run's end.
     */
    public synchronized boolean awaitIdle(String job, Duration max) throws InterruptedException {
        long until = System.nanoTime() + max.toNanos();
        while (active.values().stream().anyMatch(a -> job == null || a.fire.entry().def.id().equals(job))) {
            long left = until - System.nanoTime();
            if (left <= 0) {
                return false;
            }
            java.util.concurrent.TimeUnit.NANOSECONDS.timedWait(this, left);
        }
        return true;
    }

    /** The runs in flight on this node, by id (for cancel). */
    /** A journalled run by its id (a Run now's answer), empty for a quiet job's run in flight or an unknown id. */
    public Optional<RunRecord> run(String runId) {
        executor.journal().refresh();
        return executor.journal().get(runId);
    }

    public synchronized List<String> running(String job) {
        return active.values().stream().filter(a -> a.fire.entry().def.id().equals(job)).map(a -> a.id).toList();
    }

    private JobView view(Entry e) {
        Instant now = clock.instant();
        Optional<PauseLedger.Pause> p = ports.pauses() == null ? Optional.empty() : ports.pauses().paused(e.def.id());
        String state = !e.def.enabled() ? "not active" : p.isPresent() ? "paused" : "active";
        String why = !e.def.enabled() ? "the job is declared off"
                : p.map(x -> "paused by " + x.by() + " at " + x.at() + (x.reason() == null || x.reason().isBlank() ? "" : ": " + x.reason())).orElse("");
        return new JobView(e.def.id(), e.def.title(), e.def.module(), state, why, scheduleWords(e), e.next, e.lastStart,
                e.running > 0 ? RunRecord.RUNNING : e.lastState, e.lastDuration, node(), health(e, now));
    }

    private static String scheduleWords(Entry e) {
        if (e.def.when().text() != null) {
            return e.def.when().text() + (e.def.when().zone() == null ? "" : " (" + e.def.when().zone() + ")")
                    + ("business".equals(e.def.when().days()) ? ", business days" : "");
        }
        if (e.def.when().every() != null) {
            return "every " + words(e.def.when().every()) + (e.def.when().fixedRate() ? ", fire to fire" : "");
        }
        return e.def.alsoOn().isEmpty() ? "by hand" : "on " + String.join(", ", e.def.alsoOn());
    }

    static String words(Duration d) {
        long s = d.toSeconds();
        return s % 3600 == 0 ? (s / 3600) + " h" : s % 60 == 0 ? (s / 60) + " min" : s + " s";
    }

    /** {@code ok}, or {@code late: …} / {@code degraded: …} with the words. */
    private static String health(Entry e, Instant now) {
        JobDefinition.Health h = e.def.health();
        if (h.failuresDegrade() > 0 && e.failuresInARow >= h.failuresDegrade()) {
            return "degraded: " + e.failuresInARow + " failed runs in a row";
        }
        if (h.lateAfter() != null && e.next != null && e.running == 0 && e.next.plus(h.lateAfter()).isBefore(now)) {
            return "late: the fire of " + e.next + " has not started";
        }
        return "ok";
    }

    /** The service's own health: the clock looked lately, the journal folder is writable. Words for each problem; empty when well. */
    public List<String> health() {
        List<String> out = new ArrayList<>();
        Instant now = clock.instant();
        if (started && clockThread != null && (!clockThread.isAlive() || lastLook.plus(LOOK_AT_LEAST_EVERY.multipliedBy(4)).isBefore(now))) {
            out.add("the jobs clock has not looked since " + lastLook);
        }
        java.nio.file.Path root = executor.journal().root();
        if (java.nio.file.Files.exists(root) && !java.nio.file.Files.isWritable(root)) {
            out.add("the run journal folder cannot be written");
        }
        return out;
    }

    /** The doctor's rows: schedules that never fire again, and jobs that never ran a day after registration. */
    public synchronized List<String> doctor() {
        List<String> out = new ArrayList<>();
        Instant now = clock.instant();
        for (Entry e : jobs.values()) {
            if (e.schedule != null && e.def.when().text() != null && e.next == null) {
                out.add(e.def.id() + ": its schedule '" + e.def.when().text() + "' never fires again");
            }
            if (e.schedule != null && e.lastStart == null && e.lastFired == null && e.registered.plus(Duration.ofDays(1)).isBefore(now)) {
                out.add(e.def.id() + ": registered " + e.registered + " and never ran");
            }
        }
        return out;
    }

    @Override
    public void close() {
        closed = true;
        synchronized (this) {
            laters.clear();
        }
        if (clockThread != null) {
            clockThread.interrupt();
        }
    }

    // ------------------------------------------------------------------------------------------------------------ the context

    /** A run's context: the run layer's half and the job's. */
    private final class Context implements JobContext {
        private final Entry e;
        private final Fire f;
        private final Supplier<Boolean> cancelled;
        private final Supplier<String> id;
        private final BiConsumer<String, Double> progress;
        private final BiConsumer<Integer, Integer> step;
        private final Consumer<String> log;

        Context(Entry e, Fire f, Supplier<Boolean> cancelled, Supplier<String> id, BiConsumer<String, Double> progress, BiConsumer<Integer, Integer> step,
                Consumer<String> log) {
            this.e = e;
            this.f = f;
            this.cancelled = cancelled;
            this.id = id;
            this.progress = progress;
            this.step = step;
            this.log = log;
        }

        @Override
        public String job() {
            return e.def.id();
        }

        @Override
        public String runId() {
            return id.get();
        }

        @Override
        public String runAs() {
            return e.def.runAs();
        }

        @Override
        public boolean cancelled() {
            return cancelled.get();
        }

        @Override
        public void progress(String words, double fraction) {
            progress.accept(words, fraction);
        }

        @Override
        public void step(int n, int of) {
            step.accept(n, of);
        }

        @Override
        public void log(String line) {
            log.accept(line);
        }

        @Override
        public Instant scheduledFor() {
            return f.scheduledFor();
        }

        @Override
        public LocalDate businessDate() {
            return ports.dates() == null ? f.scheduledFor().atZone(zone(e.def)).toLocalDate() : ports.dates().businessDate(f.scheduledFor());
        }

        @Override
        public String trigger() {
            return f.trigger();
        }

        @Override
        public Map<String, Object> parameters() {
            return e.def.target().with();
        }
    }
}
