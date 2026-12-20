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

import com.ash.drishtiplatform.api.hot.Tier;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotHealth;
import com.ash.drishtiplatform.api.kernel.hot.HotMemory;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Tags;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToDoubleFunction;

/**
 * The hot memory on {@code /actuator/prometheus} (i12 H12), one series per tier and per target, read from {@link HotMemory#status} when scraped
 * (a snapshot is shared for a second, so a scrape reads the status once):
 * <ul>
 *   <li>{@code drishti.hot.entries} and {@code drishti.hot.bytes}, tag {@code tier} (the entry's tier) and {@code tier=disk} (every file on disk);</li>
 *   <li>{@code drishti.hot.leases} (open leases), {@code drishti.hot.pinned} (pinned entries), {@code drishti.hot.delete.pending};</li>
 *   <li>{@code drishti.hot.target.warmed} and {@code .wanted}, tags {@code module} and {@code target};</li>
 *   <li>{@code drishti.hot.unscoped-reads}: hot reads made with no reader scope (H8-4; the health is DEGRADED while above 0);</li>
 *   <li>{@code drishti.hot.health}: 0 up, 1 degraded, 3 down (as {@code drishti.lifecycle.health}).</li>
 * </ul>
 */
public final class HotMetrics {

    private final HotMemory hot;
    private final MeterRegistry registry;
    private final Set<String> seen = ConcurrentHashMap.newKeySet();
    private volatile long at;
    private volatile HotStatus snap;

    public HotMetrics(HotMemory hot, MeterRegistry registry) {
        this.hot = hot;
        this.registry = registry;
    }

    private HotStatus status() {
        long now = System.currentTimeMillis();
        HotStatus s = snap;
        if (s == null || now - at > 1000) {
            s = hot.status(new HotFilter(Optional.empty(), Optional.empty(), Optional.empty()));
            snap = s;
            at = now;
        }
        return s;
    }

    private void gauge(String name, Tags tags, String help, ToDoubleFunction<HotStatus> f) {
        if (seen.add(name + tags)) {
            Gauge.builder(name, this, m -> f.applyAsDouble(m.status())).tags(tags).description(help).register(registry);
        }
    }

    /** Registers the series; the targets are registered as modules load, so this is called again by {@link #refresh}. */
    public HotMetrics register() {
        for (Tier t : Tier.values()) {
            Tags tags = Tags.of("tier", t.name().toLowerCase(java.util.Locale.ROOT));
            gauge("drishti.hot.entries", tags, "hot entries in the tier", s -> s.entries().stream().filter(e -> e.tier() == t).count());
            gauge("drishti.hot.bytes", tags, "bytes of the hot entries in the tier", s -> s.entries().stream().filter(e -> e.tier() == t).mapToLong(HotStatus.Entry::bytes).sum());
        }
        gauge("drishti.hot.bytes", Tags.of("tier", "disk"), "bytes of every hot file on disk", s -> s.diskBytes());
        gauge("drishti.hot.leases", Tags.empty(), "open leases", s -> s.entries().stream().mapToLong(HotStatus.Entry::leases).sum());
        gauge("drishti.hot.pinned", Tags.empty(), "pinned entries", s -> s.entries().stream().filter(HotStatus.Entry::pinned).count());
        Gauge.builder("drishti.hot.unscoped-reads", com.ash.drishtiplatform.api.hot.HotScope::unscopedReads)
                .description("hot reads made with no reader scope (drishti.hot.strict-scopes off)").register(registry);
        gauge("drishti.hot.delete.pending", Tags.empty(), "entries whose delete waits for the last lease", s -> s.entries().stream().filter(HotStatus.Entry::deletePending).count());
        if (hot instanceof HotMemoryService s && seen.add("cleanup")) {
            Gauge.builder("drishti.hot.cleanup.failures", s, HotMemoryService::cleanupFailures)
                    .description("clean-up steps that failed since the start (the next clean-up tries again)").register(registry);
        }
        if (seen.add("health")) {
            Gauge.builder("drishti.hot.health", hot, h -> severity(h.health().level())).description("0 up, 1 degraded, 3 down").register(registry);
        }
        refresh();
        return this;
    }

    /** Registers the targets not seen yet. */
    public void refresh() {
        for (HotStatus.Target t : status().targets()) {
            Tags tags = Tags.of("module", t.module(), "target", t.target());
            gauge("drishti.hot.target.warmed", tags, "dates of the target warmed", s -> targetOf(s, t).map(HotStatus.Target::warmed).orElse(0));
            gauge("drishti.hot.target.wanted", tags, "dates of the target wanted warm", s -> targetOf(s, t).map(HotStatus.Target::wanted).orElse(0));
        }
    }

    private static Optional<HotStatus.Target> targetOf(HotStatus s, HotStatus.Target t) {
        return s.targets().stream().filter(x -> x.module().equals(t.module()) && x.target().equals(t.target())).findFirst();
    }

    static int severity(HotHealth.Level l) {
        return switch (l) {
            case UP -> 0;
            case DEGRADED -> 1;
            case DOWN -> 3;
        };
    }
}
