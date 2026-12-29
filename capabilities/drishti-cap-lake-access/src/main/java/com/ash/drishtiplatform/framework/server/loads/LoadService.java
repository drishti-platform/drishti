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
package com.ash.drishtiplatform.framework.server.loads;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.engine.ViewPipeline;
import com.ash.drishtiplatform.rachana.bind.SourceFailures;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * "A batch landed": records the announcement (once per pack, kind, date and batch) and, when the load is {@code ready}, makes
 * Drishti act on it, each as a step with its own result: <b>refresh</b> (the pack's connectors drop what they cached, so dates and
 * views include the new data now), <b>verify</b> (the kind has entities on the date), <b>alerts</b> (the alert engine
 * looks at the alerts that follow loads of the kind, after its load delay), <b>smoke</b> (open a few sample entities, when the pack asks), <b>notices</b> (the people the pack names).
 * A {@code failed} load is recorded and told, and nothing else runs. Drishti never ingests: the data is where the ETL put it.
 */
public final class LoadService {

    /** What the ETL sends. {@code businessDate} may also arrive as {@code asOf}; {@code status} defaults to ready. */
    public record Announcement(String kind, String businessDate, String asOf, String status, Long rows, Long rejected, String source,
            String batchId, String note, String dayStamp) {

        /** An announcement that carries no day stamp. */
        public Announcement(String kind, String businessDate, String asOf, String status, Long rows, Long rejected, String source, String batchId, String note) {
            this(kind, businessDate, asOf, status, rows, rejected, source, batchId, note, null);
        }
    }

    /** The answer: the record, and whether it was an announcement seen before (then nothing ran again). */
    public record Outcome(LoadRecord load, boolean duplicate) {}

    private static final Pattern BATCH = Pattern.compile("[A-Za-z0-9._:/#@ -]{1,100}");

    private final PackRegistry packs;
    private final LoadStore store;
    private final LoadsConfig.Overrides configs;
    private final LoadsProperties props;
    private final SourceRegistry sources;
    private final SourceRouter router;
    private final ViewPipeline pipeline;
    /** The alert engine's look after a load: how many alerts will look at the kind's new date (set by the alert engine, which reads loads). */
    private volatile java.util.function.ToIntBiFunction<String, LocalDate> alerts = (k, d) -> 0;
    private final LoadNotifier notifier;
    private final BusinessDates dates;
    private final AuditLog audit;
    private final Clock clock;
    /** At most one refresh running and one waiting per connector, however many signals arrive (QA3A-01). */
    private final RefreshCoalescer refreshes;

    @SuppressWarnings("java:S107")
    public LoadService(PackRegistry packs, LoadStore store, LoadsConfig.Overrides configs, LoadsProperties props, SourceRegistry sources,
            SourceRouter router, ViewPipeline pipeline, LoadNotifier notifier, BusinessDates dates, AuditLog audit, Clock clock) {
        this.packs = packs;
        this.store = store;
        this.configs = configs;
        this.props = props;
        this.sources = sources;
        this.router = router;
        this.pipeline = pipeline;
        this.notifier = notifier;
        this.dates = dates;
        this.audit = audit;
        this.clock = clock;
        this.refreshes = new RefreshCoalescer(props.refreshWindow());
    }

    /**
     * Data quality's step after a ready load (docs/guides/DATA_QUALITY.md, section 3): it queues the checks of the kind and date and answers
     * at once with the step's words, or null when the kind has no rules; the announce call never waits for the checks.
     */
    private volatile java.util.function.Function<LoadRecord, String> quality;

    /** Data quality registers its step here (it reads loads, so it cannot be given to the constructor). */
    public void qualityOnLoad(java.util.function.Function<LoadRecord, String> queue) {
        this.quality = queue;
    }

    /** The alert engine registers its look after a load here (it reads loads, so it cannot be given to the constructor). */
    public void alertsOnLoad(java.util.function.ToIntBiFunction<String, LocalDate> look) {
        this.alerts = look;
    }

    /** The refreshes of the connectors (tests and the health page: how many ran, how many wait). */
    public RefreshCoalescer refreshes() {
        return refreshes;
    }

    private final java.util.List<java.util.function.Consumer<LoadRecord>> readyListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    private final java.util.List<java.util.function.Consumer<LoadRecord>> deletedListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * Calls {@code listener} after a business date of a kind was deleted from the lake ({@code lake delete}, status {@code deleted}): an
     * engine drops the date (the VaR engine: its book, hot file and cached answers), so nothing is answered from the deleted data. A
     * listener's failure never fails the signal.
     */
    public void onDeleted(java.util.function.Consumer<LoadRecord> listener) {
        if (deletedListeners.isEmpty()) {         // a module's listeners leave with it
            com.ash.drishtiplatform.framework.common.ModuleLoaders.onLeave(this, (s, loader) -> s.deletedListeners.removeIf(x -> com.ash.drishtiplatform.framework.common.ModuleLoaders.of(x, loader)));
        }
        deletedListeners.add(listener);
    }

    /** Calls {@code listener} after every load that finished ready (BI layers rebuild the date it names). A listener's failure never fails the load. */
    public void onReady(java.util.function.Consumer<LoadRecord> listener) {
        if (readyListeners.isEmpty()) {           // a module's listeners leave with it
            com.ash.drishtiplatform.framework.common.ModuleLoaders.onLeave(this, (s, loader) -> s.readyListeners.removeIf(x -> com.ash.drishtiplatform.framework.common.ModuleLoaders.of(x, loader)));
        }
        readyListeners.add(listener);
    }

    public LoadStore store() {
        return store;
    }

    public LoadsConfig.Overrides configs() {
        return configs;
    }

    public LoadsProperties properties() {
        return props;
    }

    public Clock clock() {
        return clock;
    }

    public Pack pack(String name) {
        return packs.packs().stream().filter(p -> p.name().equals(name)).findFirst()
                .orElseThrow(() -> new DrishtiException(ErrorCode.LOAD_PACK_NOT_FOUND, "no loaded pack named '" + name + "'"));
    }

    public List<Pack> loadedPacks() {
        return packs.packs();
    }

    /** Records the announcement and runs the steps; {@code by} is the user the request is made as (for the history and the audit log). */
    public Outcome announce(String packName, Announcement a, String by) {
        Pack pack = pack(packName);
        String kind = text(a.kind(), "kind", 100);
        if (!pack.kinds().contains(kind)) {
            throw new DrishtiException(ErrorCode.LOAD_KIND_UNKNOWN, "pack '" + packName + "' has no kind '" + kind + "'; its kinds are " + pack.kinds());
        }
        String status = a.status() == null || a.status().isBlank() ? LoadRecord.READY : a.status().trim().toLowerCase(Locale.ROOT);
        if (!LoadRecord.READY.equals(status) && !LoadRecord.FAILED.equals(status) && !LoadRecord.DELETED.equals(status)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "status must be ready, failed or deleted");
        }
        LocalDate date = date(a);
        if (a.rows() != null && a.rows() < 0 || a.rejected() != null && a.rejected() < 0) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "rows and rejected cannot be negative");
        }
        String batch = a.batchId() == null || a.batchId().isBlank() ? null : a.batchId().trim();
        if (batch != null && !BATCH.matcher(batch).matches()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "batchId may hold letters, digits and . _ : / # @ - and spaces, up to 100 characters");
        }
        String source = optional(a.source(), "source", 200);
        String note = optional(a.note(), "note", 1000);
        Instant start = clock.instant();
        LoadStore.Begun begun = store.begin(packName, kind, date, status, a.rows(), a.rejected(), source, batch, note, start, by, optional(a.dayStamp(), "dayStamp", 200));
        if (begun.duplicate()) {
            return new Outcome(begun.record(), true);
        }
        LoadRecord r = begun.record();
        long t0 = System.nanoTime();
        LoadsConfig cfg = configs.effective(pack);
        List<LoadRecord.Step> steps = new ArrayList<>();
        steps.add(new LoadRecord.Step("record", "ok", (r.reload() ? "recorded as a reload of an earlier ready load" : r.attempt() > 1 ? "recorded as attempt " + r.attempt() : "recorded"), 0));
        String verified = "skipped";
        Long entities = null;
        int fired = 0;
        List<EntityRef> sample = List.of();
        if (LoadRecord.READY.equals(status)) {
            steps.add(refresh(kind));
            Verify v = verify(kind, date);
            steps.add(v.step());
            verified = v.state();
            entities = v.count();
            sample = v.sample();
            if (quality != null) {
                steps.add(qualityStep(r, verified));
            }
            if (!"verified".equals(verified)) {
                // nothing to evaluate on a date the data is not on: the alert step says so rather than reading nothing
                steps.add(new LoadRecord.Step("alerts", "skipped", "the data is not readable for " + date + ", so no rule was evaluated", 0));
            } else {
                long a0 = System.nanoTime();
                LoadRecord.Step st;
                try {
                    fired = alerts.applyAsInt(kind, date);
                    st = new LoadRecord.Step("alerts", "ok", fired + " alert" + (fired == 1 ? "" : "s") + " to look at " + kind + " " + date
                            + (fired == 0 ? "" : " (after the load delay)"), ms(a0));
                } catch (RuntimeException e) {
                    st = new LoadRecord.Step("alerts", "failed", message(e), ms(a0));
                }
                steps.add(st);
            }
            steps.add(smoke(cfg, date, sample));
            if (store.clearLate(packName, kind, date)) {
                steps.add(new LoadRecord.Step("late", "ok", "the late-data flag for " + kind + " " + date + " is cleared", 0));
            }
        } else if (LoadRecord.DELETED.equals(status)) {
            // the date was removed from the lake (lake delete): the caches of the kind go, the engines drop the date (deleted listeners)
            steps.add(refresh(kind));
            steps.add(new LoadRecord.Step("verify", "skipped", kind + " " + date + " was deleted from the lake: nothing to verify", 0));
        } else {
            steps.add(new LoadRecord.Step("late", "skipped", "a failed load does not clear a late-data flag", 0));
        }
        LoadRecord counted = r.completed(verified, entities, fired, 0, steps, 0);
        String summary = summary(counted);
        int told = notifier.tell(cfg, packName, kind, date, LoadNotifier.TYPE, summary, "load:" + packName + ":" + r.id(), by);
        steps.add(new LoadRecord.Step("notices", told == 0 ? "skipped" : "ok", told == 0 ? "no one to tell: nobody with the roles " + cfg.notifyRoles()
                + (cfg.notifyUsers().isEmpty() ? "" : " or the users " + cfg.notifyUsers()) + " may open " + kind
                : told + " " + (told == 1 ? "person" : "people") + " told" + (cfg.email() ? " (email queued where an address is set)" : ""), 0));
        LoadRecord done = r.completed(verified, entities, fired, told, steps, ms(t0));
        store.update(done);
        if (LoadRecord.READY.equals(status) || LoadRecord.DELETED.equals(status)) {
            for (java.util.function.Consumer<LoadRecord> l : LoadRecord.READY.equals(status) ? readyListeners : deletedListeners) {
                try {
                    l.accept(done);
                } catch (RuntimeException e) {
                    org.slf4j.LoggerFactory.getLogger(LoadService.class).warn("a data-load listener failed: {}", e.getMessage());
                }
            }
        }
        audit.record(by, "data-load-" + status, packName, kind + " " + date + (batch == null ? "" : " batch " + batch) + ", " + verified + ", " + fired + " alerts to look, " + told + " told");
        return new Outcome(done, false);
    }

    /** The quality step: the checks queued (they run after this call returns), skipped when the data is not readable or the kind has no rules. */
    private LoadRecord.Step qualityStep(LoadRecord r, String verified) {
        if (!"verified".equals(verified)) {
            return new LoadRecord.Step("quality", "skipped", "the data is not readable, so no check was queued", 0);
        }
        try {
            String said = quality.apply(r);
            return said == null ? new LoadRecord.Step("quality", "skipped", "no data quality rules run for " + r.kind(), 0)
                    : new LoadRecord.Step("quality", "ok", said, 0);
        } catch (RuntimeException e) {
            return new LoadRecord.Step("quality", "failed", message(e), 0);
        }
    }

    /** The one-line notice: {@code trade for 2026-10-06 loaded: 48,213 rows, 12 rejected; 3 alerts to look}. */
    public static String summary(LoadRecord r) {
        StringBuilder s = new StringBuilder(r.kind()).append(' ');
        if (LoadRecord.DELETED.equals(r.status())) {
            s.append("for ").append(r.businessDate()).append(" deleted from the lake");
            if (r.rows() != null) {
                s.append(String.format(Locale.ROOT, ": %,d rows", r.rows()));
            }
            return s.toString();
        }
        if (LoadRecord.FAILED.equals(r.status())) {
            s.append("load for ").append(r.businessDate()).append(" FAILED");
            if (r.note() != null && !r.note().isBlank()) {
                s.append(": ").append(r.note());
            }
            return s.toString();
        }
        s.append("for ").append(r.businessDate()).append(r.reload() ? " reloaded" : " loaded");
        List<String> parts = new ArrayList<>();
        if (r.rows() != null) {
            parts.add(String.format(Locale.ROOT, "%,d rows", r.rows()));
        }
        if (r.rejected() != null) {
            parts.add(String.format(Locale.ROOT, "%,d rejected", r.rejected()));
        }
        if (!parts.isEmpty()) {
            s.append(": ").append(String.join(", ", parts));
        }
        if ("not-found".equals(r.verified())) {
            s.append("; NOT FOUND in the data");
        } else if ("verified".equals(r.verified())) {
            s.append("; ").append(r.alerts()).append(" alert").append(r.alerts() == 1 ? "" : "s").append(" to look");
        }
        return s.toString();
    }

    // -- steps -------------------------------------------------------------------------------------------------------------------

    private LoadRecord.Step refresh(String kind) {
        long t0 = System.nanoTime();
        List<String> purged = new ArrayList<>();
        List<String> merged = new ArrayList<>();
        long in = 0;
        try {
            for (SourcePlugin p : sources.plugins()) {
                // the kind's own stores, and the pages built from it (a derived connector groups loaded documents: its pages are stale now)
                if (p.manifest().serves(kind) || p.dependsOn(kind)) {
                    // a connector refreshed moments ago is not dropped again: the signal joins one more refresh at the end of the window,
                    // and the connector only looks at its newest version now, so the checks below still see the new data (QA3A-01)
                    RefreshCoalescer.Outcome o = refreshes.request(p.manifest().name(), p::purgeCaches);
                    if (o.now()) {
                        purged.add(p.manifest().name());
                    } else {
                        p.refreshVersions();
                        merged.add(p.manifest().name());
                        in = Math.max(in, o.inMillis());
                    }
                }
            }
            pipeline.purgeCaches();
            String detail = purged.isEmpty() && merged.isEmpty() ? "no connector serves " + kind + "; engine caches dropped"
                    : (purged.isEmpty() ? "" : "caches dropped: " + String.join(", ", purged))
                    + (merged.isEmpty() ? "" : (purged.isEmpty() ? "" : "; ") + "merged with a refresh moments ago: " + String.join(", ", merged)
                    + " (their caches are dropped once more in " + Math.max(1, Math.round(in / 1000.0)) + " s)");
            return new LoadRecord.Step("refresh", "ok", detail, ms(t0));
        } catch (RuntimeException e) {
            return new LoadRecord.Step("refresh", "failed", message(e), ms(t0));
        }
    }

    private record Verify(LoadRecord.Step step, String state, Long count, List<EntityRef> sample) {}

    private Verify verify(String kind, LocalDate date) {
        long t0 = System.nanoTime();
        try {
            SourceFailures failures = new SourceFailures();
            List<EntityHit> hits = router.list(kind, "", props.verifyLimit(), props.verifyTimeout(), AsOf.of(date), failures).hits();
            long n = hits.size();
            String more = n >= props.verifyLimit() ? " or more" : "";
            if (n > 0) {
                return new Verify(new LoadRecord.Step("verify", failures.isEmpty() ? "ok" : "warn", n + more + " " + kind + " entities on " + date
                        + (failures.isEmpty() ? "" : "; some sources could not answer: " + failures.asMap()), ms(t0)), "verified", n,
                        hits.stream().map(EntityHit::ref).toList());
            }
            return new Verify(new LoadRecord.Step("verify", "warn", "no " + kind + " entities found on " + date
                    + (failures.isEmpty() ? "; check the connector's root, dates and caches" : "; sources that could not answer: " + failures.asMap()), ms(t0)),
                    "not-found", 0L, List.of());
        } catch (RuntimeException e) {
            return new Verify(new LoadRecord.Step("verify", "failed", message(e), ms(t0)), "not-found", null, List.of());
        }
    }

    private LoadRecord.Step smoke(LoadsConfig cfg, LocalDate date, List<EntityRef> sample) {
        if (cfg.smoke() <= 0) {
            return new LoadRecord.Step("smoke", "skipped", "not asked for (loads.smoke is 0)", 0);
        }
        long t0 = System.nanoTime();
        if (sample.isEmpty()) {
            return new LoadRecord.Step("smoke", "skipped", "no entities to open", 0);
        }
        int opened = 0;
        List<String> bad = new ArrayList<>();
        for (EntityRef ref : sample.stream().limit(cfg.smoke()).toList()) {
            try {
                pipeline.view(ref, AsOf.of(date));
                opened++;
            } catch (RuntimeException e) {
                bad.add(ref.id() + ": " + message(e));
            }
        }
        return new LoadRecord.Step("smoke", bad.isEmpty() ? "ok" : "failed", "opened " + opened + " of " + (opened + bad.size()) + " sample entities"
                + (bad.isEmpty() ? "" : "; failed: " + String.join("; ", bad.subList(0, Math.min(3, bad.size())))), ms(t0));
    }

    // -- input -------------------------------------------------------------------------------------------------------------------

    private LocalDate date(Announcement a) {
        String raw = a.businessDate() != null && !a.businessDate().isBlank() ? a.businessDate() : a.asOf();
        if (raw == null || raw.isBlank()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "businessDate (or asOf) is required, as yyyy-MM-dd");
        }
        try {
            LocalDate d = LocalDate.parse(raw.trim());
            if (d.isAfter(LocalDate.now(clock.withZone(dates.zone())))) {
                throw new DrishtiException(ErrorCode.BAD_BUSINESS_DATE, "business date " + d + " is in the future");
            }
            return d;
        } catch (DateTimeException e) {
            throw new DrishtiException(ErrorCode.BAD_BUSINESS_DATE, "cannot read business date '" + raw + "' (use yyyy-MM-dd)");
        }
    }

    private static String text(String s, String name, int max) {
        if (s == null || s.isBlank()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, name + " is required");
        }
        String t = s.trim();
        if (t.length() > max) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, name + " is longer than " + max + " characters");
        }
        return t;
    }

    private static String optional(String s, String name, int max) {
        return s == null || s.isBlank() ? null : text(s, name, max);
    }

    private static long ms(long nanos) {
        return Math.round((System.nanoTime() - nanos) / 1e6);
    }

    private static String message(Throwable e) {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    /** For callers that need a wait bound of their own. */
    public Duration verifyTimeout() {
        return props.verifyTimeout();
    }
}
