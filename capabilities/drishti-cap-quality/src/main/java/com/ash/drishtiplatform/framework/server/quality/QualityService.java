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
package com.ash.drishtiplatform.framework.server.quality;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.quality.Finding;
import com.ash.drishtiplatform.api.kernel.quality.Quality;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.api.kernel.services.Kernel;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.issues.Issue;
import com.ash.drishtiplatform.framework.server.issues.IssueService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.UnaryOperator;

/**
 * Data quality on the server (docs/guides/DATA_QUALITY.md): runs a kind's rules after each ready load (queued, off the announce thread,
 * one run per kind and date at a time, a newer load replacing a queued run) and on ask; keeps the results; places and releases data
 * holds; raises and resolves issues; answers a kind's state on a date. Also the kernel API's {@link Quality} (1.2): a module's findings and
 * the data-hold check before an official publish. Counts and at most 20 sample keys, never a row.
 */
public final class QualityService implements Quality, AutoCloseable {

    /** The settings ({@code drishti.quality.*}). */
    public record Settings(boolean enabled, int threads, Duration timeout, long linkMaxRows, int maxRules, int keepDays, boolean holdEnabled,
            boolean fourEyes, long uniqueMaxKeys) {}

    /** The power to ask for a run. */
    public static final String RUN = "quality:run";
    /** The power to place a data hold by hand. */
    public static final String HOLD = "quality:hold";
    /** The power to release a data hold (a waive of a hold issue needs it too). */
    public static final String RELEASE = IssueService.RELEASE;
    /** The notice type of hold placed and released. */
    public static final String NOTICE = "data-quality";
    /** How long a node keeps a computed state before reading the tables again (other nodes' changes show within it). */
    static final long STATE_CACHE_MS = 5_000;

    /** One queued run. */
    record Job(String pack, String kind, LocalDate date, String loadId, Long announced, String by) {}

    /** A kind's state on a date with the counts the marks carry. */
    public record DateState(State state, int warn, int fail, int notRun, int pass, String runAt, List<StoreHold> holds, long at) {}

    /** A hold as a reader sees it. */
    public record StoreHold(QualityStore.Hold hold) {}

    private final QualityStore store;
    private final QualityEngine engine;
    private final PackRegistry packs;
    private final QualityOverrides overrides;
    private final IssueService issues;
    private final AuditLog audit;
    private final Entitlements entitlements;
    private final Settings settings;
    private final Clock clock;
    private final ExecutorService worker;
    private volatile Runnable unstamp = () -> { };                 // takes this service's marks out of QualityStamp at close
    private final Map<String, Job> queued = new ConcurrentHashMap<>();
    private final Set<String> running = ConcurrentHashMap.newKeySet();
    private final Map<String, DateState> states = new ConcurrentHashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private volatile UnaryOperator<LocalDate> nextBusinessDay = d -> d.plusDays(1);
    /** Who to tell when a hold is placed or released: (kind, words) to the kind's load notice list (set by the configuration). */
    private volatile BiConsumer<Job, String> notices = (j, w) -> { };
    /** What changed, for the live channel and the optional Events signals: (kind, date). */
    private final List<BiConsumer<String, LocalDate>> changed = new java.util.concurrent.CopyOnWriteArrayList<>();

    @SuppressWarnings("java:S107")
    public QualityService(QualityStore store, RowReader reader, PackRegistry packs, QualityOverrides overrides, IssueService issues, AuditLog audit,
            Entitlements entitlements, Settings settings, Clock clock) {
        this.store = store;
        this.engine = new QualityEngine(reader);
        this.packs = packs;
        this.overrides = overrides;
        this.issues = issues;
        this.audit = audit;
        this.entitlements = entitlements;
        this.settings = settings;
        this.clock = clock;
        this.worker = Executors.newFixedThreadPool(Math.max(1, settings.threads()), r -> {
            Thread t = new Thread(r, "drishti-quality");
            t.setDaemon(true);
            return t;
        });
        issues.holdWaiver((p, issue, reason) -> waiveHold(p, issue, reason));
    }

    /** The site's business calendar (the next business day after a date): issue due dates. */
    public void businessDays(UnaryOperator<LocalDate> next) {
        this.nextBusinessDay = next;
        issues.businessDays(next::apply);
    }

    /** The notice sender for hold placed and released (the kind's load notice list). */
    void notices(BiConsumer<Job, String> tell) {
        this.notices = tell;
    }

    /** Calls {@code listener} after a kind's state on a date may have changed (a run ended, a hold placed or released). */
    public void onChange(BiConsumer<String, LocalDate> listener) {
        changed.add(listener);
    }

    public Settings settings() {
        return settings;
    }

    // ---- runs ----------------------------------------------------------------------------------------------------------------------

    /**
     * Queues the checks of a kind on a date and answers at once: the words of the load's quality step, or null when the kind has no rules
     * (or data quality is off). A queued run of the same kind and date is replaced by this one.
     */
    public String queue(String kind, LocalDate date, String loadId, Long announced, String by) {
        if (!settings.enabled()) {
            return null;
        }
        Pack pack = packOf(kind).orElse(null);
        if (pack == null) {
            return null;
        }
        RuleCompiler.Compiled c = compile(pack, kind);
        if (c.rules().isEmpty()) {
            return null;
        }
        String key = key(kind, date);
        Job job = new Job(pack.name(), kind, date, loadId, announced, by);
        boolean fresh = queued.put(key, job) == null;
        states.remove(key);
        if (fresh) {
            worker.submit(() -> runQueued(key));
        }
        return c.rules().size() + " rule" + (c.rules().size() == 1 ? "" : "s") + " of " + kind + " " + date + " queued"
                + (fresh ? "" : " (replacing the queued run)");
    }

    /** "Check again": the same path as a load's run, asked by a person with the run power. */
    public String ask(Principal p, String kind, LocalDate date) {
        requirePower(p, RUN);
        entitlements.requireOpen(p, kind);
        String said = queue(kind, date, null, null, p.user());
        if (said == null) {
            throw new DrishtiException(ErrorCode.QUALITY_RUN_REFUSED, settings.enabled() ? "no data quality rules run for " + kind
                    : "data quality is off (drishti.quality.enabled)");
        }
        audit.record(p.user(), "data-quality:run", kind + " " + date, said);
        return said;
    }

    private void runQueued(String key) {
        Job job = queued.remove(key);
        if (job == null) {
            return;
        }
        running.add(key);
        try {
            run(job);
        } catch (Exception e) {
            org.slf4j.LoggerFactory.getLogger(QualityService.class).warn("the data quality run of {} {} failed: {}", job.kind(), job.date(), e.getMessage());
        } finally {
            running.remove(key);
            states.remove(key);
            changed.forEach(l -> safely(() -> l.accept(job.kind(), job.date())));
        }
    }

    /** Runs a job now (the worker's call; tests call it through {@link #runNow}). */
    List<RuleResult> run(Job job) throws java.io.IOException {
        Pack pack = packOf(job.kind()).orElseThrow(() -> new DrishtiException(ErrorCode.QUALITY_RUN_REFUSED, "no loaded pack declares " + job.kind()));
        RuleCompiler.Compiled c = compile(pack, job.kind());
        long deadline = settings.timeout().isZero() ? 0 : System.nanoTime() + settings.timeout().toNanos();
        QualityEngine.Context ctx = new QualityEngine.Context(job.announced(), deadline, settings.linkMaxRows(), settings.uniqueMaxKeys(),
                (rule, n) -> store.previous(job.kind(), rule, job.date(), n));
        List<RuleResult> results = engine.run(job.kind(), job.date(), c.rules(), ctx);
        String runId = newId("R");
        long now = clock.millis();
        store.save(runId, pack.name(), job.kind(), job.date(), job.loadId(), results, now);
        after(pack.name(), job, runId, results, c.owner());
        return results;
    }

    /** Runs the checks of a kind on a date at once on the caller's thread (tests and the command line's {@code --wait}). */
    public List<RuleResult> runNow(String kind, LocalDate date, String loadId, Long announced, String by) throws java.io.IOException {
        Pack pack = packOf(kind).orElseThrow(() -> new DrishtiException(ErrorCode.QUALITY_RUN_REFUSED, "no loaded pack declares " + kind));
        try {
            return run(new Job(pack.name(), kind, date, loadId, announced, by));
        } finally {
            states.remove(key(kind, date));
            changed.forEach(l -> safely(() -> l.accept(kind, date)));
        }
    }

    /** What a run's results do: issues opened, updated or resolved; a hold placed for a failed hold rule; a hold lifted by a passing reload. */
    private void after(String pack, Job job, String runId, List<RuleResult> results, String owner) {
        for (RuleResult r : results) {
            if (r.failed()) {
                issues.raise(new IssueService.Raise("check", pack, job.kind(), job.date(), r.rule(), title(r), r.fields(), r.sampleKeys(),
                        r.onFail(), r.failing(), runId, owner, null));
            } else if (RuleResult.PASS.equals(r.state())) {
                issues.passed(job.kind(), job.date(), r.rule(), runId);
            }
        }
        List<RuleResult> failedHold = results.stream().filter(r -> RuleResult.FAIL.equals(r.state())).toList();
        List<QualityStore.Hold> active = store.holds(job.kind(), job.date(), true);
        if (!failedHold.isEmpty() && settings.holdEnabled() && active.isEmpty()) {
            RuleResult first = failedHold.get(0);
            QualityStore.Hold h = store.place(new QualityStore.Hold(newId("H"), pack, job.kind(), job.date(), first.rule(), runId,
                    ruleReason(first.rule()), "rule", clock.millis(), QualityStore.Hold.HELD, null, null, null));
            audit.record("system", "data-hold-placed", job.kind() + " " + job.date(), h.id() + " by the rule " + first.rule() + " in " + runId);
            notices.accept(job, job.kind() + " " + job.date() + " is held: " + ruleReason(first.rule()));
        } else if (failedHold.isEmpty() && job.loadId() != null) {
            for (QualityStore.Hold h : active) {
                if ("rule".equals(h.placedBy()) && store.move(h.id(), QualityStore.Hold.RELEASED, "load " + job.loadId(), clock.millis(),
                        "released by load " + job.loadId() + ": every hold rule passes")) {
                    audit.record("system", "data-hold-released", job.kind() + " " + job.date(), h.id() + " released by load " + job.loadId() + " (" + runId + ")");
                    notices.accept(job, job.kind() + " " + job.date() + " is released: the reload " + job.loadId() + " passes every hold rule");
                }
            }
        }
    }

    // ---- what a module reports (kernel API 1.2) --------------------------------------------------------------------------------------

    @Override
    public void report(Finding f) {
        if (!settings.enabled()) {
            return;
        }
        Pack pack = packOf(f.kind()).orElse(null);
        String packName = pack == null ? "" : pack.name();
        boolean failed = f.failing() > 0;
        String state = !failed ? RuleResult.PASS : "hold".equals(f.onFail()) ? RuleResult.FAIL : RuleResult.WARN;
        RuleResult r = new RuleResult("engine:" + f.rule(), "engine", f.onFail(), state, f.checked(), f.failing(), null, null, f.sampleKeys(),
                f.words().isBlank() ? f.failing() + " of " + f.checked() + " rows refused by the engine's intake" : f.words(), List.of(), "engine");
        String runId = newId("E");
        store.save(runId, packName, f.kind(), f.date(), null, List.of(r), clock.millis());
        Job job = new Job(packName, f.kind(), f.date(), null, null, "engine");
        String owner = pack == null ? null : overrides.owner(pack.name(), f.kind());
        if (failed) {
            issues.raise(new IssueService.Raise("engine", packName, f.kind(), f.date(), r.rule(), title(r), List.of(), r.sampleKeys(), r.onFail(), r.failing(), runId, owner, null));
        } else {
            issues.passed(f.kind(), f.date(), r.rule(), runId);
        }
        if (RuleResult.FAIL.equals(state) && settings.holdEnabled() && store.holds(f.kind(), f.date(), true).isEmpty()) {
            QualityStore.Hold h = store.place(new QualityStore.Hold(newId("H"), packName, f.kind(), f.date(), r.rule(), runId, ruleReason(r.rule()),
                    "rule", clock.millis(), QualityStore.Hold.HELD, null, null, null));
            audit.record("system", "data-hold-placed", f.kind() + " " + f.date(), h.id() + " by the engine finding " + f.rule());
            notices.accept(job, f.kind() + " " + f.date() + " is held: " + ruleReason(r.rule()));
        }
        states.remove(key(f.kind(), f.date()));
        changed.forEach(l -> safely(() -> l.accept(f.kind(), f.date())));
    }

    @Override
    public void requirePublishable(Collection<String> inputKinds, LocalDate date) {
        if (!settings.enabled() || !settings.holdEnabled() || inputKinds == null || date == null) {
            return;
        }
        for (String kind : inputKinds) {
            List<QualityStore.Hold> active = store.holds(kind, date, true);
            if (!active.isEmpty()) {
                QualityStore.Hold h = active.get(0);
                audit.record("system", "data-hold-refused-publish", kind + " " + date, "an official result of " + date + " reads " + kind + ", held by " + h.id());
                throw new Kernel.Refused(409, ErrorCode.DATA_HOLD_PUBLISH_REFUSED.code(), kind + " " + date + " is under a data hold (" + h.id() + ", placed by "
                        + (h.rule() == null ? h.placedBy() : "the rule " + h.rule()) + " at " + Instant.ofEpochMilli(h.placedAtMs()) + "): the official result is not"
                        + " published. A person with the " + RELEASE + " permission releases it (Data quality page, or drishti.py quality release).");
            }
            if (queued.containsKey(key(kind, date)) || running.contains(key(kind, date))) {
                audit.record("system", "data-hold-refused-publish", kind + " " + date, "an official result of " + date + " reads " + kind + ", still being checked");
                throw new Kernel.Refused(409, ErrorCode.DATA_HOLD_PUBLISH_REFUSED.code(), kind + " " + date
                        + " is still being checked: the official result is not published until the checks end (publish again in a moment).");
            }
        }
    }

    // ---- state ---------------------------------------------------------------------------------------------------------------------

    @Override
    public State state(String kind, LocalDate date) {
        return dateState(kind, date).state();
    }

    /** A kind's state on a date with its counts and active holds (cached {@link #STATE_CACHE_MS} per node). */
    public DateState dateState(String kind, LocalDate date) {
        String key = key(kind, date);
        long now = clock.millis();
        if (queued.containsKey(key) || running.contains(key)) {
            return new DateState(State.CHECKING, 0, 0, 0, 0, null, holds(kind, date), now);
        }
        DateState s = states.get(key);
        if (s != null && now - s.at() < STATE_CACHE_MS) {
            return s;
        }
        List<QualityStore.Stored> latest = store.latest(kind, date);
        List<StoreHold> holds = holds(kind, date);
        int warn = 0;
        int fail = 0;
        int notRun = 0;
        int pass = 0;
        long at = 0;
        for (QualityStore.Stored x : latest) {
            switch (x.result().state()) {
                case RuleResult.WARN -> warn++;
                case RuleResult.FAIL -> fail++;
                case RuleResult.NOT_RUN -> notRun++;
                default -> pass++;
            }
            at = Math.max(at, x.atMs());
        }
        State state = !holds.isEmpty() ? State.HELD : latest.isEmpty() ? State.NOT_CHECKED : fail > 0 ? State.FAILED : warn > 0 ? State.WARNED : State.PASSED;
        DateState d = new DateState(state, warn, fail, notRun, pass, at == 0 ? null : Instant.ofEpochMilli(at).toString(), holds, now);
        states.put(key, d);
        return d;
    }

    private List<StoreHold> holds(String kind, LocalDate date) {
        return store.holds(kind, date, true).stream().map(StoreHold::new).toList();
    }

    /** The newest result of each rule of a kind on a date. */
    public List<QualityStore.Stored> latest(String kind, LocalDate date) {
        return store.latest(kind, date);
    }

    /** Results of a kind between two dates (the trend), newest first. */
    public List<QualityStore.Stored> results(String kind, LocalDate from, LocalDate to, String rule, int limit) {
        return store.results(kind, from, to, rule, limit);
    }

    /** The compiled rules of a kind (with the site's changes) and the problems compiling them. */
    public RuleCompiler.Compiled rules(String kind) {
        Pack pack = packOf(kind).orElseThrow(() -> new DrishtiException(ErrorCode.QUALITY_RUN_REFUSED, "no loaded pack declares " + kind));
        return compile(pack, kind);
    }

    // ---- holds by a person -----------------------------------------------------------------------------------------------------------

    /** Places a data hold by hand (power {@code quality:hold}, a reason required). */
    public QualityStore.Hold place(Principal p, String kind, LocalDate date, String reason) {
        requirePower(p, HOLD);
        entitlements.requireOpen(p, kind);
        String why = reason(reason);
        if (!settings.holdEnabled()) {
            throw new DrishtiException(ErrorCode.DATA_HOLD_REFUSED, "data holds are off (drishti.quality.hold.enabled)");
        }
        if (!store.holds(kind, date, true).isEmpty()) {
            throw new DrishtiException(ErrorCode.DATA_HOLD_REFUSED, kind + " " + date + " is held already");
        }
        String pack = packOf(kind).map(Pack::name).orElse("");
        QualityStore.Hold h = store.place(new QualityStore.Hold(newId("H"), pack, kind, date, null, null, why, p.user(), clock.millis(),
                QualityStore.Hold.HELD, null, null, null));
        audit.record(p.user(), "data-hold-placed", kind + " " + date, h.id() + ": " + why);
        notices.accept(new Job(pack, kind, date, null, null, p.user()), kind + " " + date + " is held by " + p.user() + ": " + why);
        touched(kind, date);
        return h;
    }

    /**
     * Releases a hold (power {@code quality:release}, a reason required). With four-eyes on it goes to the approval queue and the person who
     * placed it may not ask; answers the hold as it now stands.
     */
    public QualityStore.Hold release(Principal p, String id, String reason) {
        requirePower(p, RELEASE);
        String why = reason(reason);
        QualityStore.Hold h = store.hold(id).filter(x -> entitlements.mayOpen(p, x.kind()))
                .orElseThrow(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no data hold " + id));
        if (!h.active()) {
            throw new DrishtiException(ErrorCode.DATA_HOLD_REFUSED, id + " is released already");
        }
        if (settings.fourEyes()) {
            if (p.user().equals(h.placedBy())) {
                throw new DrishtiException(ErrorCode.DATA_HOLD_REFUSED, "four-eyes: " + p.user() + " placed " + id + " and cannot release it");
            }
            if (QualityStore.Hold.RELEASING.equals(h.state())) {
                throw new DrishtiException(ErrorCode.DATA_HOLD_REFUSED, id + " waits for approval of its release already");
            }
            store.move(id, QualityStore.Hold.RELEASING, p.user(), clock.millis(), why);
            audit.record(p.user(), "data-hold-release-asked", h.kind() + " " + h.date(), id + ": " + why);
            return store.hold(id).orElse(h);
        }
        store.move(id, QualityStore.Hold.RELEASED, p.user(), clock.millis(), why);
        audit.record(p.user(), "data-hold-released", h.kind() + " " + h.date(), id + ": " + why);
        notices.accept(new Job(h.pack(), h.kind(), h.date(), null, null, p.user()), h.kind() + " " + h.date() + " is released by " + p.user() + ": " + why);
        touched(h.kind(), h.date());
        return store.hold(id).orElse(h);
    }

    /** A four-eyes decision on a release asked for (the approval source): approve releases it, reject puts it back to held. */
    QualityStore.Hold decide(Principal p, String id, boolean approve, String comment) {
        requirePower(p, RELEASE);
        QualityStore.Hold h = store.hold(id).orElseThrow(() -> new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no data hold " + id));
        if (!QualityStore.Hold.RELEASING.equals(h.state())) {
            throw new DrishtiException(ErrorCode.DATA_HOLD_REFUSED, id + " has no release waiting for approval");
        }
        if (p.user().equals(h.releasedBy()) || p.user().equals(h.placedBy())) {
            throw new DrishtiException(ErrorCode.DATA_HOLD_REFUSED, "four-eyes: " + p.user() + " placed " + id + " or asked for its release");
        }
        if (approve) {
            store.move(id, QualityStore.Hold.RELEASED, h.releasedBy() + ", approved by " + p.user(), clock.millis(), h.releaseReason());
            audit.record(p.user(), "data-hold-released", h.kind() + " " + h.date(), id + ": approved the release asked by " + h.releasedBy());
            notices.accept(new Job(h.pack(), h.kind(), h.date(), null, null, p.user()), h.kind() + " " + h.date() + " is released (approved by " + p.user() + ")");
        } else {
            store.back(id);
            audit.record(p.user(), "data-hold-release-rejected", h.kind() + " " + h.date(), id + ": " + (comment == null ? "" : comment));
        }
        touched(h.kind(), h.date());
        return store.hold(id).orElse(h);
    }

    /** The holds waiting for a four-eyes release decision. */
    List<QualityStore.Hold> releasing() {
        return store.holds(null, null, true).stream().filter(h -> QualityStore.Hold.RELEASING.equals(h.state())).toList();
    }

    /** The holds of a kind on a date (null: every), as the person may see them. */
    public List<QualityStore.Hold> holds(Principal p, String kind, LocalDate date, boolean activeOnly) {
        return store.holds(kind, date, activeOnly).stream().filter(h -> entitlements.mayOpen(p, h.kind())).toList();
    }

    /** A waive of a hold issue: releases the date's holds placed by that rule (four-eyes: asks); true when released now. */
    private boolean waiveHold(Principal p, Issue issue, String reason) {
        boolean now = true;
        for (QualityStore.Hold h : store.holds(issue.kind(), issue.date(), true)) {
            if (issue.rule().equals(h.rule()) || h.rule() == null && "rule".equals(h.placedBy())) {
                QualityStore.Hold after = release(p, h.id(), "waived " + issue.id() + ": " + reason);
                now &= !after.active();
            }
        }
        return now;
    }

    // ---- helpers -------------------------------------------------------------------------------------------------------------------

    private RuleCompiler.Compiled compile(Pack pack, String kind) {
        return RuleCompiler.compile(DataViewService.contract(pack.dir(), kind), overrides.changes(pack.name(), kind), overrides.owner(pack.name(), kind),
                settings.maxRules());
    }

    private Optional<Pack> packOf(String kind) {
        return packs.packs().stream().filter(p -> p.kinds().contains(kind)).findFirst();
    }

    private void requirePower(Principal p, String power) {
        if (!entitlements.holds(p, power)) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, p.user() + " does not hold the permission " + power + " (Admin -> Roles: a role with it)");
        }
    }

    private static String reason(String r) {
        String why = r == null ? "" : r.strip();
        if (why.isEmpty() || why.length() > 1000) {
            throw new DrishtiException(ErrorCode.DATA_HOLD_REFUSED, "say why (a reason of at most 1,000 characters)");
        }
        return why;
    }

    private void touched(String kind, LocalDate date) {
        states.remove(key(kind, date));
        changed.forEach(l -> safely(() -> l.accept(kind, date)));
    }

    private static String title(RuleResult r) {
        return r.rule() + " failed";
    }

    private String newId(String prefix) {
        return prefix + "-" + Long.toString(clock.millis(), 36).toUpperCase(java.util.Locale.ROOT) + "-" + ids.incrementAndGet();
    }

    static String key(String kind, LocalDate date) {
        return kind + "|" + date;
    }

    private static void safely(Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger(QualityService.class).warn("a data quality listener failed: {}", e.getMessage());
        }
    }

    /** Removes results older than the kept days; returns how many. */
    public int purge() {
        return store.purge(clock.millis() - Duration.ofDays(Math.max(1, settings.keepDays())).toMillis());
    }

    /** Installs this service's marks as the quality stamp of every answer; {@link #close()} takes them out again. */
    public void stampMarks() {
        unstamp = com.ash.drishtiplatform.framework.server.data.QualityStamp.install(this::marks);
    }

    /** Stops the checks and takes this service's marks out of the quality stamp (a static: a closed context must not stay reachable from it). */
    @Override
    public void close() {
        worker.shutdownNow();
        unstamp.run();
    }

    /**
     * The mark an answer of a kind as of a date carries ({@code marks.quality}), or null when there is nothing to say (passed, not checked,
     * checking): the state and the number of rules in each state, the holds (reason, placer, time), the columns of failed rules with the
     * rule's name, and the links to the issues and the Data quality page. The mark is not built per reader (one mark per kind and date
     * stamps every answer), so it carries no row count, no measured figure and no key: only names, states and how many rules.
     */
    public Map<String, Object> marks(String kind, LocalDate date) {
        if (!settings.enabled()) {
            return null;
        }
        DateState s = dateState(kind, date);
        if (s.state() != State.HELD && s.state() != State.FAILED && s.state() != State.WARNED) {
            return null;
        }
        Map<String, Object> m = words(s);
        Map<String, String> columnWords = new LinkedHashMap<>();
        for (QualityStore.Stored x : store.latest(kind, date)) {
            RuleResult r = x.result();
            if (r.failed()) {
                for (String f : r.fields()) {
                    columnWords.merge(f, r.rule() + " " + (RuleResult.FAIL.equals(r.state()) ? "failed (hold)" : "failed (warn)"), (a, b) -> a + "; " + b);
                }
            }
        }
        m.put("columns", List.copyOf(columnWords.keySet()));
        m.put("columnWords", columnWords);
        m.put("issues", issues.liveCount(kind, date));
        m.put("links", Map.of("issues", "/issues?kind=" + kind + "&date=" + date, "page", "/quality?kind=" + kind + "&date=" + date));
        return m;
    }

    /** The state words as a map (the API's and the marks' form). */
    public static Map<String, Object> words(DateState s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("state", s.state().word());
        m.put("warn", s.warn());
        m.put("fail", s.fail());
        m.put("notRun", s.notRun());
        m.put("pass", s.pass());
        m.put("runAt", s.runAt());
        m.put("held", !s.holds().isEmpty());
        List<Map<String, Object>> hs = new ArrayList<>();
        s.holds().forEach(h -> hs.add(hold(h.hold())));
        m.put("holds", hs);
        return m;
    }

    /**
     * The reason of a hold a rule or an engine finding placed: the rule's name only. A rule's result words may carry its figures (a range or
     * total over a column masked for a reader, a row count of the whole kind), and a hold is shown to every reader who may open the kind.
     */
    static String ruleReason(String rule) {
        return "the rule " + rule + " failed";
    }

    /** The reason as shown: a hold placed by a rule says the rule's name only, whatever was stored (holds placed before this rule too). */
    static String shownReason(QualityStore.Hold h) {
        return "rule".equals(h.placedBy()) && h.rule() != null ? ruleReason(h.rule()) : h.reason();
    }

    /** A hold as the API shows it (no data value, no count: a rule's hold names the rule only). */
    public static Map<String, Object> hold(QualityStore.Hold h) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", h.id());
        m.put("kind", h.kind());
        m.put("date", h.date().toString());
        m.put("rule", h.rule());
        m.put("runId", h.runId());
        m.put("reason", shownReason(h));
        m.put("placedBy", h.placedBy());
        m.put("placedAt", Instant.ofEpochMilli(h.placedAtMs()).toString());
        m.put("state", h.state());
        m.put("releasedBy", h.releasedBy());
        m.put("releasedAt", h.releasedAtMs() == null ? null : Instant.ofEpochMilli(h.releasedAtMs()).toString());
        m.put("releaseReason", h.releaseReason());
        return m;
    }
}
