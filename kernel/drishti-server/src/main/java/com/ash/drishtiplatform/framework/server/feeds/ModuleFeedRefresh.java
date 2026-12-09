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

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The scheduled refresh of a module's computed kinds ({@code feeds.refresh} in {@code module.yaml}; i9f manifest keys). At the module's time,
 * in the site's business-date zone, the server recomputes the module's kinds: the one recompute a load of their inputs makes
 * ({@code recompute}), nothing else; no Python-side scheduler and no feed file. One timer per module, armed when the module loads and
 * cancelled when it is gated, unloaded or switched off. Each run appends one row to the feed ledger ({@code feed} = the module id,
 * trigger {@code schedule}, {@code admin} for Run now), so Admin → Data feeds lists it beside the pulled feeds and the
 * {@code data-feed-failed} alert covers it. On a cluster exactly one node runs a fire: the owner of the module's {@code feed} singleton
 * ({@code owns}); a time missed while the server was down is not replayed.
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

    private final Path ledger;
    private final ScheduledExecutorService scheduler;
    private final Clock clock;
    private final Supplier<ZoneId> zone;
    private final Supplier<LocalDate> businessDate;
    private final Predicate<String> owns;
    private final Predicate<String> moduleOn;
    private final Recompute recompute;
    private final Map<String, Spec> specs = new ConcurrentHashMap<>();
    private final Map<String, ScheduledFuture<?>> timers = new ConcurrentHashMap<>();

    /**
     * @param ledger       {@code <data>/datafeeds/ledger.jsonl}
     * @param owns         whether this node runs the module's fires now (the owner of its {@code feed} singleton; always true on a single node)
     * @param moduleOn     whether the module is loaded and on here (a Run now of one that is not is refused in words)
     */
    /** Whether a module is loaded and on here; the module host supplies it, so this package never reaches the module host. */
    public interface ModuleOn extends Predicate<String> {
    }

    public ModuleFeedRefresh(Path ledger, ScheduledExecutorService scheduler, Clock clock, Supplier<ZoneId> zone, Supplier<LocalDate> businessDate,
            Predicate<String> owns, Predicate<String> moduleOn, Recompute recompute) {
        this.ledger = ledger;
        this.scheduler = scheduler;
        this.clock = clock;
        this.zone = zone;
        this.businessDate = businessDate;
        this.owns = owns;
        this.moduleOn = moduleOn;
        this.recompute = recompute;
    }

    /** The next fire strictly after {@code after}: {@code at} on a day of {@code days} ({@code daily} or {@code weekdays}), in {@code zone}. */
    public static Instant next(String at, String days, ZoneId zone, Instant after) {
        LocalTime t = LocalTime.parse(at);
        ZonedDateTime from = after.atZone(zone);
        for (int d = 0; d < 9; d++) {
            ZonedDateTime c = from.toLocalDate().plusDays(d).atTime(t).atZone(zone);
            boolean day = !"weekdays".equals(days) || c.getDayOfWeek() != DayOfWeek.SATURDAY && c.getDayOfWeek() != DayOfWeek.SUNDAY;
            if (day && c.toInstant().isAfter(after)) {
                return c.toInstant();
            }
        }
        throw new IllegalStateException("no fire in the next 9 days for " + days + " " + at);
    }

    /** Arms the module's timer (replacing an earlier one); a disabled refresh is listed and never armed. */
    public void arm(Spec spec) {
        cancel(spec.module());
        specs.put(spec.module(), spec);
        if (spec.enabled() && scheduler != null) {
            schedule(spec, clock.instant());
        }
    }

    /** Cancels the module's timer and forgets its row (it was gated, unloaded or switched off). */
    public void cancel(String module) {
        specs.remove(module);
        ScheduledFuture<?> f = timers.remove(module);
        if (f != null) {
            f.cancel(false);
        }
    }

    /** The armed refreshes, by module id (what Admin → Data feeds lists). */
    public List<Spec> specs() {
        return specs.values().stream().sorted(java.util.Comparator.comparing(Spec::module)).toList();
    }

    public boolean has(String module) {
        return specs.containsKey(module);
    }

    private void schedule(Spec spec, Instant after) {
        Instant at = next(spec.at(), spec.days(), zone.get(), after);
        long delay = Math.max(0, Duration.between(clock.instant(), at).toMillis());
        timers.put(spec.module(), scheduler.schedule(() -> {
            try {
                if (specs.get(spec.module()) == spec) {
                    fire(spec, "schedule");
                }
            } finally {
                if (specs.get(spec.module()) == spec) {
                    schedule(spec, at);
                }
            }
        }, delay, TimeUnit.MILLISECONDS));
    }

    /**
     * One run: {@code schedule} runs only on the node that owns the module's feed; Run now ({@code admin}) runs here. A module that is off gets a
     * refused row and no recompute. Returns the status written ({@code ok}, {@code failed}, {@code refused}), or null when this node does not run it.
     */
    public String fire(Spec spec, String trigger) {
        if ("schedule".equals(trigger) && !owns.test(spec.module())) {
            return null;
        }
        Instant started = clock.instant();
        LocalDate date = businessDate.get();
        if (!moduleOn.test(spec.module())) {
            append(row(spec, trigger, "refused", started, date, 0, spec.title() + " is switched off: its refresh did not run.", null));
            return "refused";
        }
        try {
            String did = recompute.run(spec, date, trigger);
            append(row(spec, trigger, "ok", started, date, Duration.between(started, clock.instant()).toMillis() / 1000.0, null, did));
            return "ok";
        } catch (RuntimeException e) {
            LOG.warn("module feed {}: the refresh failed: {}", spec.module(), e.toString());
            append(row(spec, trigger, "failed", started, date, Duration.between(started, clock.instant()).toMillis() / 1000.0,
                    e.getMessage() == null ? e.toString() : e.getMessage(), null));
            return "failed";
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
        new ArrayList<>(timers.keySet()).forEach(this::cancel);
    }
}
