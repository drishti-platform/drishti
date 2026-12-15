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
package com.ash.drishtiplatform.framework.server.enginehost;

import com.ash.drishtiplatform.api.engine.host.BuildQueue;
import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The build queue and the kept images as metrics: {@code drishti.engines.builds.running|waiting|limit} (gauges), {@code .completed},
 * {@code .failed}, {@code .skips}, {@code .abandoned}, {@code .wait.seconds} and {@code .build.seconds} (counters), and per engine
 * {@code drishti.engines.kept.disk.bytes|files|leased.bytes|pinned.bytes|scratch.bytes} and {@code drishti.engines.kept.deleted{reason}}, refreshed every
 * few seconds as the pool metrics are. Without a registry it does nothing.
 */
@Component
public class EngineBuildMetrics {

    private final ObjectProvider<EngineHost> host;
    private final MultiGauge diskBytes;
    private final MultiGauge files;
    private final MultiGauge leased;
    private final MultiGauge pinned;
    private final MultiGauge scratch;
    private final MultiGauge deleted;
    private final ScheduledExecutorService refresher;
    private final MeterRegistry registry;
    private final List<Meter> meters = new ArrayList<>();

    public EngineBuildMetrics(ObjectProvider<MeterRegistry> registry, ObjectProvider<EngineHost> host) {
        this.host = host;
        MeterRegistry m = registry.getIfAvailable();
        this.registry = m;
        if (m == null) {
            diskBytes = files = leased = pinned = scratch = deleted = null;
            refresher = null;
            return;
        }
        meters.add(Gauge.builder("drishti.engines.builds.running", () -> queue("running", true)).description("Builds of kept images running now").register(m));
        meters.add(Gauge.builder("drishti.engines.builds.waiting", () -> queue("waiting", true)).description("Builds waiting for a slot").register(m));
        meters.add(Gauge.builder("drishti.engines.builds.limit", () -> queue("limit", false)).description("Builds allowed at once").register(m));
        for (String c : List.of("completed", "failed", "skips", "abandoned")) {
            meters.add(FunctionCounter.builder("drishti.engines.builds." + c, this, x -> x.count(c)).description("Builds " + c + " since start").register(m));
        }
        meters.add(FunctionCounter.builder("drishti.engines.builds.wait.seconds", this, x -> x.millis("waitMillis") / 1000.0).baseUnit("seconds").register(m));
        meters.add(FunctionCounter.builder("drishti.engines.builds.build.seconds", this, x -> x.millis("buildMillis") / 1000.0).baseUnit("seconds").register(m));
        diskBytes = MultiGauge.builder("drishti.engines.kept.disk.bytes").register(m);
        files = MultiGauge.builder("drishti.engines.kept.files").register(m);
        leased = MultiGauge.builder("drishti.engines.kept.leased.bytes").register(m);
        pinned = MultiGauge.builder("drishti.engines.kept.pinned.bytes").register(m);
        scratch = MultiGauge.builder("drishti.engines.kept.scratch.bytes").description("Scratch rows of image builds running now").baseUnit("bytes").register(m);
        deleted = MultiGauge.builder("drishti.engines.kept.deleted").register(m);
        refresher = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "drishti-engine-build-metrics");
            t.setDaemon(true);
            return t;
        });
        refresher.scheduleWithFixedDelay(this::refresh, 2, 5, TimeUnit.SECONDS);
    }

    private BuildQueue queue() {
        EngineHost h = host.getIfAvailable();
        return h == null ? null : h.builds();
    }

    private double queue(String key, boolean list) {
        BuildQueue q = queue();
        if (q == null) {
            return 0;
        }
        Object v = q.describe().get(key);
        return list ? ((List<?>) v).size() : ((Number) v).doubleValue();
    }

    private double count(String name) {
        BuildQueue q = queue();
        return q == null ? 0 : ((Number) ((Map<?, ?>) q.describe().get("counts")).get(name)).doubleValue();
    }

    private double millis(String key) {
        BuildQueue q = queue();
        return q == null ? 0 : ((Number) ((Map<?, ?>) q.describe().get(key)).get("total")).doubleValue();
    }

    /** Re-reads every engine's images and replaces the per-engine series. */
    public void refresh() {
        EngineHost h = host.getIfAvailable();
        if (h == null || diskBytes == null) {
            return;
        }
        List<MultiGauge.Row<?>> disk = new ArrayList<>();
        List<MultiGauge.Row<?>> file = new ArrayList<>();
        List<MultiGauge.Row<?>> lease = new ArrayList<>();
        List<MultiGauge.Row<?>> pin = new ArrayList<>();
        List<MultiGauge.Row<?>> rows = new ArrayList<>();
        List<MultiGauge.Row<?>> gone = new ArrayList<>();
        for (HostedEngine e : h.engines()) {
            if (e.keptDisk() == null) {
                continue;
            }
            Map<String, Object> card = e.keptCard();
            Tags t = Tags.of("engine", e.id());
            disk.add(MultiGauge.Row.of(t, card, x -> ((Number) x.get("diskBytes")).doubleValue()));
            file.add(MultiGauge.Row.of(t, card, x -> ((Number) x.get("files")).doubleValue()));
            lease.add(MultiGauge.Row.of(t, card, x -> ((Number) x.get("leasedBytes")).doubleValue()));
            pin.add(MultiGauge.Row.of(t, card, x -> ((Number) x.get("pinnedBytes")).doubleValue()));
            rows.add(MultiGauge.Row.of(t, card, x -> ((Number) x.get("scratchBytes")).doubleValue()));
            e.keptDisk().deleted().forEach((reason, n) -> gone.add(MultiGauge.Row.of(t.and("reason", reason), n, Long::doubleValue)));
        }
        diskBytes.register(disk, true);
        files.register(file, true);
        leased.register(lease, true);
        pinned.register(pin, true);
        scratch.register(rows, true);
        deleted.register(gone, true);
    }

    @PreDestroy
    void stop() {
        if (refresher != null) {
            refresher.shutdownNow();
        }
        // the registry outlives the context (a datasource's metrics keep it reachable from a static cache): the meters, whose functions reach this bean and so the context, leave with it
        if (registry != null) {
            meters.forEach(registry::remove);
            meters.clear();
            List<MultiGauge.Row<?>> none = List.of();
            for (MultiGauge g : List.of(diskBytes, files, leased, pinned, scratch, deleted)) {
                g.register(none, true);
            }
        }
    }
}
