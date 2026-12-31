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
package com.ash.drishtiplatform.framework.server.feeds;

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.api.kernel.preview.JobResult;
import com.ash.drishtiplatform.api.kernel.preview.JobSchedule;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The scheduled refresh of a module's computed kinds ({@code feeds.refresh} in {@code module.yaml}; i9f manifest keys). At the module's time,
 * in the site's business-date zone, the server recomputes the module's kinds: the one recompute a load of their inputs makes
 * ({@code recompute}), nothing else; no Python-side scheduler and no feed file. Each module's refresh is a Drishti Jobs job,
 * {@code <module>/feed-refresh} (target {@code feed}), registered when the module loads and removed when it is gated, unloaded or switched
 * off; the refreshes of all modules run one at a time (group {@code module-feed-refresh}), and a fire that comes while the module's run
 * before still runs waits for it. Each run appends one row to the feed ledger ({@code feed} = the module id, trigger {@code schedule},
 * {@code admin} for Run now), so Admin → Data feeds lists it beside the pulled feeds and the {@code data-feed-failed} alert covers it. On a
 * cluster exactly one node runs a fire: the owner of the module's {@code feed} singleton (the job is cluster-once, owned by its module);
 * a time missed while the server was down is not replayed (misfire skip).
 */
public final class ModuleFeedRefresh implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ModuleFeedRefresh.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    /** One engine row of the module's {@code functions.yaml}: its name, its entry and the computed kind it produces. */
    public record Engine(String name, String entry, String kind) {}

    /** One module's refresh: its id, title, the schedule, the kinds it recomputes and the engines of the module that produce them. */
    public record Spec(String module, String title, String at, String days, List<String> kinds, boolean enabled, List<Engine> engines) {
        public Spec {
            kinds = List.copyOf(kinds);
            engines = List.copyOf(engines);
        }

        public Spec(String module, String title, String at, String days, List<String> kinds, boolean enabled) {
            this(module, title, at, days, kinds, enabled, List.of());
        }

        /** The words of Admin → Data feeds' schedule column. */
        public String words() {
            return days + " " + at + " · runs in the server";
        }
    }

    /**
     * Recomputes the module's own kinds for the business date and returns what it did, in words for the ledger; throws when it failed (the ledger
     * then says {@code failed}, with the words of the exception).
     */
    @FunctionalInterface
    public interface Recompute {
        String run(Spec spec, LocalDate businessDate, String trigger);
    }

    /** The group every module's refresh shares: one refresh at a time on a node. */
    public static final String GROUP = "module-feed-refresh";

    private final Path ledger;
    private final JobService jobs;
    private final Clock clock;
    private final Supplier<ZoneId> zone;
    private final Supplier<LocalDate> businessDate;
    private final Predicate<String> owns;
    private final Predicate<String> moduleOn;
    private final Recompute recompute;
    private final Map<String, Spec> specs = new ConcurrentHashMap<>();

    /**
     * @param ledger       {@code <data>/datafeeds/ledger.jsonl}
     * @param jobs         the node's scheduler; null: the refreshes are listed and run only by Run now
     * @param zone         the zone the schedules are read in (the site's business zone), read when a refresh is armed
     * @param owns         whether this node runs the module's fires now (the owner of its {@code feed} singleton; always true on a single node)
     * @param moduleOn     whether the module is loaded and on here (a Run now of one that is not is refused in words)
     */
    /** Whether a module is loaded and on here; the module host supplies it, so this package never reaches the module host. */
    public interface ModuleOn extends Predicate<String> {
    }

    public ModuleFeedRefresh(Path ledger, JobService jobs, Clock clock, Supplier<ZoneId> zone, Supplier<LocalDate> businessDate,
            Predicate<String> owns, Predicate<String> moduleOn, Recompute recompute) {
        this.ledger = ledger;
        this.jobs = jobs;
        this.clock = clock;
        this.zone = zone;
        this.businessDate = businessDate;
        this.owns = owns;
        this.moduleOn = moduleOn;
        this.recompute = recompute;
    }

    /** The job id of a module's refresh. */
    public static String jobId(String module) {
        return module + "/feed-refresh";
    }

    /**
     * Registers the module's refresh job (replacing an earlier one): {@code days at} ({@code daily} or {@code weekdays}) in the site's zone,
     * one node (the module's feed owner), queued behind its own run, one refresh of any module at a time. A disabled refresh is listed and
     * registered off, so it never fires.
     */
    public void arm(Spec spec) {
        cancel(spec.module());
        specs.put(spec.module(), spec);
        if (jobs != null) {
            jobs.register(definition(spec, zone.get()), ctx -> {
                if (specs.get(spec.module()) != spec) {
                    return JobResult.skipped("the module's refresh was replaced");
                }
                Outcome o = run(spec, ctx.trigger());
                return switch (o.status()) {
                    case "ok" -> JobResult.ok(o.words() == null ? "" : o.words());
                    case "refused" -> JobResult.refused(o.words());
                    default -> JobResult.failed(o.words());
                };
            });
        }
    }

    /** The job of a module's refresh, its schedule read in {@code zone}. */
    static JobDefinition definition(Spec spec, ZoneId zone) {
        return JobDefinition.of(jobId(spec.module()), spec.title() + " refresh", JobSchedule.at(("weekdays".equals(spec.days()) ? "weekdays" : "daily") + " " + spec.at(), zone),
                        JobDefinition.Target.feed(spec.module()))
                .concurrency(new JobDefinition.Concurrency(JobDefinition.Overlap.QUEUE, GROUP, 1))
                .changesData(true)
                .enabled(spec.enabled());
    }

    /** Removes the module's refresh job and forgets its row (it was gated, unloaded or switched off). */
    public void cancel(String module) {
        if (specs.remove(module) != null && jobs != null) {
            jobs.remove(jobId(module));
        }
    }

    /** The armed refreshes, by module id (what Admin → Data feeds lists). */
    public List<Spec> specs() {
        return specs.values().stream().sorted(java.util.Comparator.comparing(Spec::module)).toList();
    }

    public boolean has(String module) {
        return specs.containsKey(module);
    }

    /**
     * One run: {@code schedule} runs only on the node that owns the module's feed; Run now ({@code admin}) runs here. A module that is off gets a
     * refused row and no recompute. Returns the status written ({@code ok}, {@code failed}, {@code refused}), or null when this node does not run it.
     */
    public String fire(Spec spec, String trigger) {
        if ("schedule".equals(trigger) && !owns.test(spec.module())) {
            return null;
        }
        return run(spec, trigger).status();
    }

    /** How a run ended: its ledger status and words (what it did, or why it did not). */
    private record Outcome(String status, String words) {}

    private Outcome run(Spec spec, String trigger) {
        Instant started = clock.instant();
        LocalDate date = businessDate.get();
        if (!moduleOn.test(spec.module())) {
            String why = spec.title() + " is switched off: its refresh did not run.";
            append(row(spec, trigger, "refused", started, date, 0, why, null));
            return new Outcome("refused", why);
        }
        try {
            String did = recompute.run(spec, date, trigger);
            append(row(spec, trigger, "ok", started, date, Duration.between(started, clock.instant()).toMillis() / 1000.0, null, did));
            return new Outcome("ok", did);
        } catch (RuntimeException e) {
            LOG.warn("module feed {}: the refresh failed: {}", spec.module(), e.toString());
            String why = e.getMessage() == null ? e.toString() : e.getMessage();
            append(row(spec, trigger, "failed", started, date, Duration.between(started, clock.instant()).toMillis() / 1000.0, why, null));
            return new Outcome("failed", why);
        }
    }

    /** Run now of a module's refresh, on the caller's thread: the same recompute, trigger {@code admin}. */
    public Map<String, Object> runNow(String module, String user) {
        Spec spec = specs.get(module);
        if (spec == null) {
            throw new IllegalArgumentException("no module refresh '" + module + "'");
        }
        String status = fire(spec, "admin");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("feed", module);
        out.put("by", user);
        out.put("started", "ok".equals(status));
        if ("refused".equals(status)) {
            out.put("skipped", spec.title() + " is switched off: its refresh did not run.");
        } else if ("failed".equals(status)) {
            out.put("skipped", "the refresh failed: see the ledger");
        }
        return out;
    }

    private Map<String, Object> row(Spec spec, String trigger, String status, Instant at, LocalDate date, double seconds, String error, String did) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("at", at.toString());
        m.put("feed", spec.module());
        m.put("trigger", trigger);
        m.put("status", status);
        m.put("exit", "ok".equals(status) ? 0 : 1);
        m.put("businessDate", String.valueOf(date));
        m.put("seconds", seconds);
        m.put("kinds", spec.kinds());
        if (error != null) {
            m.put("error", error);
        }
        if (did != null && !did.isBlank()) {
            m.put("did", did);
        }
        return m;
    }

    private void append(Map<String, Object> row) {
        try {
            Files.createDirectories(ledger.getParent());
            Files.writeString(ledger, JSON.writeValueAsString(row) + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOG.warn("module feed: the ledger {} did not take a row: {}", ledger, e.getMessage());
        }
    }

    @Override
    public void close() {
        new ArrayList<>(specs.keySet()).forEach(this::cancel);
    }
}
