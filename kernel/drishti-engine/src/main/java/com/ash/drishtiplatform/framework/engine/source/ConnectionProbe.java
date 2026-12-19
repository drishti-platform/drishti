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
package com.ash.drishtiplatform.framework.engine.source;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Tries a connector's settings without touching the running server: a fresh instance of the plugin is started on the
 * given settings, asked what it holds for each of the connector's kinds (business dates and how many entities each),
 * and closed. Nothing it reads is kept. A plugin that cannot count (no {@code inventory}) is asked to search and the
 * count is "at least" what one search returns.
 */
public final class ConnectionProbe {

    /** One business date of a kind and how many entities the source holds for it. */
    public record DateRows(LocalDate date, long rows) {}

    /** What a source holds for one kind; {@code exact} is false when the count is a search's size (a lower bound). */
    public record KindRows(String kind, List<DateRows> dates, boolean exact, String note) {}

    /** The outcome: {@code ok} when the plugin started and answered; {@code error} says why not. */
    public record Result(boolean ok, String health, long ms, String error, List<KindRows> kinds) {}

    /** The guard of a probe's health check: a test connection may take longer than a running part's bound. */
    private static final com.ash.drishtiplatform.framework.common.lifecycle.HealthCalls CHECKS = new com.ash.drishtiplatform.framework.common.lifecycle.HealthCalls(java.time.Duration.ofSeconds(5));

    private static final int SEARCH_CAP = 10_000;

    private final List<SourcePlugin> discovered;
    private final JsonCodec codec;

    public ConnectionProbe(List<SourcePlugin> discovered, JsonCodec codec) {
        this.discovered = List.copyOf(discovered);
        this.codec = codec;
    }

    /** The plugin prototypes this probe starts fresh instances of. */
    public List<SourcePlugin> discovered() {
        return discovered;
    }

    /** The plugin names this server can probe. */
    public Set<String> plugins() {
        java.util.TreeSet<String> names = discovered.stream().map(p -> p.manifest().name()).collect(java.util.stream.Collectors.toCollection(java.util.TreeSet::new));
        if (names.contains(PluginAliases.LAKE)) {
            names.addAll(PluginAliases.names());            // the older names stay listed: Admin shows the same plugins
        }
        return names;
    }

    public Result probe(String plugin, List<String> kinds, Map<String, String> settings, int maxDates, long timeoutMs) {
        long t0 = System.nanoTime();
        SourcePlugin proto = discovered.stream().filter(p -> p.manifest().name().equals(plugin) || p.manifest().name().equals(PluginAliases.target(plugin))).findFirst().orElse(null);
        Map<String, String> given = PluginAliases.withFormat(plugin, settings);
        if (proto == null) {
            return new Result(false, "DOWN", 0, "no plugin named '" + plugin + "' (installed: " + String.join(", ", plugins()) + ")", List.of());
        }
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("drishti-probe-", 0).factory());
        try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Result> f = exec.submit(() -> run(proto, kinds, given, maxDates, scheduler, t0));
            try {
                return f.get(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                f.cancel(true);
                return new Result(false, "DOWN", ms(t0), "no answer within " + timeoutMs / 1000 + " seconds", List.of());
            } catch (ExecutionException e) {
                Throwable c = e.getCause() == null ? e : e.getCause();
                return new Result(false, "DOWN", ms(t0), c instanceof com.ash.drishtiplatform.api.PluginNotConfigured ? "not configured: " + c.getMessage()
                        : String.valueOf(c.getMessage() == null ? c.getClass().getSimpleName() : c.getMessage()), List.of());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new Result(false, "DOWN", ms(t0), "interrupted", List.of());
            }
        } finally {
            scheduler.shutdownNow();
        }
    }

    /** Real records of one kind on a business date (or the latest): {@code ok}, {@code error} and the first {@code limit} documents as JSON text. */
    public record Sample(boolean ok, String error, long ms, List<String> documents) {}

    /** Starts a throwaway instance, reads up to {@code limit} records of {@code kind} (the whole day in one pass when the source can, else by search and fetch) and closes it. */
    public Sample sample(String plugin, String kind, Map<String, String> settings, LocalDate date, int limit, long timeoutMs) {
        long t0 = System.nanoTime();
        SourcePlugin proto = discovered.stream().filter(p -> p.manifest().name().equals(plugin) || p.manifest().name().equals(PluginAliases.target(plugin))).findFirst().orElse(null);
        Map<String, String> given = PluginAliases.withFormat(plugin, settings);
        if (proto == null) {
            return new Sample(false, "no plugin named '" + plugin + "' (installed: " + String.join(", ", plugins()) + ")", 0, List.of());
        }
        ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("drishti-sample-", 0).factory());
        try (var exec = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<List<String>> f = exec.submit(() -> readSample(proto, kind, given, date, limit, scheduler));
            try {
                return new Sample(true, null, ms(t0), f.get(timeoutMs, TimeUnit.MILLISECONDS));
            } catch (TimeoutException e) {
                f.cancel(true);
                return new Sample(false, "no answer within " + timeoutMs / 1000 + " seconds", ms(t0), List.of());
            } catch (ExecutionException e) {
                Throwable c = e.getCause() == null ? e : e.getCause();
                return new Sample(false, String.valueOf(c.getMessage() == null ? c.getClass().getSimpleName() : c.getMessage()), ms(t0), List.of());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new Sample(false, "interrupted", ms(t0), List.of());
            }
        } finally {
            scheduler.shutdownNow();
        }
    }

    private List<String> readSample(SourcePlugin proto, String kind, Map<String, String> settings, LocalDate date, int limit, ScheduledExecutorService scheduler)
            throws Exception {
        SourcePlugin fresh = ComputedKindSource.fresh(proto);
        SourcePlugin instance = new ConnectorInstance("probe", new java.util.HashSet<>(List.of(kind)), fresh);
        Map<String, String> own = new LinkedHashMap<>(settings);
        own.putIfAbsent("source-name", "probe");
        own.putIfAbsent("refresh-seconds", "3600");
        own.putIfAbsent("warm-dates", "0");
        try {
            instance.start(new EngineSourceContext(own, codec, scheduler, null));
            AsOf asOf = date == null ? AsOf.LATEST : AsOf.of(date);
            List<String> out = new ArrayList<>();
            class Enough extends RuntimeException {
                Enough() {
                    super(null, null, false, false);
                }
            }
            try {
                boolean bulk = instance.documents(kind, asOf, d -> {
                    if (!d.deleted()) {
                        out.add(codec.toJson(d.data()));
                    }
                    if (out.size() >= limit) {
                        throw new Enough();
                    }
                });
                if (!bulk) {
                    for (EntityHit h : instance.search(kind, "", limit, asOf)) {
                        instance.fetch(h.ref(), asOf).filter(d -> !d.deleted()).ifPresent(d -> out.add(codec.toJson(d.data())));
                        if (out.size() >= limit) {
                            break;
                        }
                    }
                }
            } catch (Enough done) {
                // the first rows are all a preview wants
            }
            return out;
        } finally {
            try {
                instance.close();
            } catch (Exception ignored) {
                // nothing more to say
            }
        }
    }

    private Result run(SourcePlugin proto, List<String> kinds, Map<String, String> settings, int maxDates, ScheduledExecutorService scheduler, long t0)
            throws Exception {
        SourcePlugin fresh = ComputedKindSource.fresh(proto);
        SourcePlugin instance = new ConnectorInstance("probe", new java.util.HashSet<>(kinds), fresh);
        Map<String, String> own = new LinkedHashMap<>(settings);
        own.putIfAbsent("source-name", "probe");
        own.putIfAbsent("refresh-seconds", "3600");
        own.putIfAbsent("warm-dates", "0");
        try {
            instance.start(new EngineSourceContext(own, codec, scheduler, null));
            List<KindRows> rows = new ArrayList<>();
            for (String kind : kinds) {
                rows.add(rowsOf(instance, kind, maxDates));
            }
            String part = "probe:" + System.identityHashCode(instance);
            com.ash.drishtiplatform.api.engine.Health h = CHECKS.bounded(part, instance::health);   // the one guard, with a probe's longer bound
            CHECKS.forget(part);
            boolean up = h.state() == com.ash.drishtiplatform.api.engine.Health.State.UP;
            String health = com.ash.drishtiplatform.api.lifecycle.HealthView.line(h);
            return new Result(up, health, ms(t0), up ? null : health, rows);
        } finally {
            try {
                instance.close();
            } catch (Exception ignored) {
                // a probe that cannot close has nothing more to say
            }
        }
    }

    private static KindRows rowsOf(SourcePlugin p, String kind, int maxDates) {
        try {
            Map<LocalDate, Long> inv = p.inventory(kind, maxDates);
            if (!inv.isEmpty()) {
                return new KindRows(kind, inv.entrySet().stream().map(e -> new DateRows(LocalDate.MIN.equals(e.getKey()) ? null : e.getKey(), e.getValue())).toList(), true, "");
            }
            List<EntityHit> hits = p.search(kind, "", SEARCH_CAP, AsOf.LATEST);
            if (!hits.isEmpty()) {
                return new KindRows(kind, List.of(new DateRows(null, hits.size())), hits.size() < SEARCH_CAP,
                        hits.size() < SEARCH_CAP ? "latest data only; this connector does not list its dates" : "at least " + SEARCH_CAP + "; this connector does not list its dates");
            }
            // a table the source cannot read finds nothing too: say why rather than "nothing found" (QA4-01)
            return new KindRows(kind, List.of(), true, p.listingProblem(kind).map(why -> "cannot read: " + why).orElse("nothing found for this kind"));
        } catch (RuntimeException e) {
            return new KindRows(kind, List.of(), true, "cannot read: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    private static long ms(long t0) {
        return (System.nanoTime() - t0) / 1_000_000;
    }
}
