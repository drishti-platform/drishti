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
package com.ash.drishti.server.feeds;

import com.ash.drishti.identity.AuditLog;
import com.ash.drishti.server.security.Entitlements;
import io.micrometer.core.instrument.MeterRegistry;
import java.nio.file.Path;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The server's view of the data feeds (docs/guides/WORLD_DATA_GUIDE.md): the feed files (the one resolution's {@code feeds}: the
 * site's folder, default {@code ./config/feeds}, and the modules'), {@code drishti.feeds.root} (where {@code tools/drishti.py} is, for Run now; default {@code .}),
 * and {@code drishti.feeds.sample-seconds} (how often the ledger is read for the gauge {@code drishti.datafeed.failed}; default 60).
 */
@Configuration
public class DataFeedsConfiguration {

    /** The data feeds, their gauge sampled every {@code drishti.feeds.sample-seconds}. */
    @Bean(destroyMethod = "stop")
    public DataFeeds dataFeeds(Environment env, ObjectProvider<MeterRegistry> registry, com.ash.engine.host.process.Supervisor workerSupervisor) {
        DataFeeds f = new DataFeeds(DataFeeds.siteFolder(env), DataFeeds.resolved(env),
                Path.of(env.getProperty("drishti.data.dir", com.ash.drishti.api.Roots.data())), java.util.Optional.ofNullable(env.getProperty("drishti.feeds.root")).filter(s -> !s.isBlank()).map(com.ash.drishti.api.Roots::anchored).orElseGet(com.ash.drishti.api.Roots::home),
                registry.getIfAvailable(), workerSupervisor);
        f.start(Math.max(5, env.getProperty("drishti.feeds.sample-seconds", Long.class, 60L)));
        return f;
    }

    /**
     * The modules' scheduled refreshes ({@code feeds.refresh}): one daemon thread, the site's business-date zone, the ledger of the feeds. A fire
     * runs on the owner of the module's {@code feed} singleton ({@link com.ash.drishti.server.placement.PlacementService#ownsSingleton}); the
     * recompute is the data-version event the load of a kind's inputs makes ({@code ReactiveHub}), once per kind.
     */
    @Bean(destroyMethod = "close")
    public ModuleFeedRefresh moduleFeedRefresh(Environment env, DataFeeds feeds, ObjectProvider<com.ash.drishti.engine.time.BusinessDates> dates,
            ObjectProvider<com.ash.drishti.server.placement.PlacementService> placement, ObjectProvider<ModuleFeedRefresh.ModuleOn> moduleOn) {
        java.util.concurrent.ScheduledExecutorService pool = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "module-feed-refresh");
            t.setDaemon(true);
            return t;
        });
        ModuleFeedRefresh r = new ModuleFeedRefresh(
                Path.of(env.getProperty("drishti.data.dir", com.ash.drishti.api.Roots.data())).resolve("datafeeds").resolve("ledger.jsonl"),
                pool, java.time.Clock.systemUTC(),
                () -> dates.getIfAvailable() == null ? java.time.ZoneId.systemDefault() : dates.getObject().zone(),
                () -> dates.getIfAvailable() == null ? java.time.LocalDate.now(java.time.ZoneOffset.UTC) : dates.getObject().current(),
                module -> placement.getIfAvailable() == null || placement.getObject().ownsSingleton(module + ".feed"),
                module -> moduleOn.getIfAvailable() == null || moduleOn.getObject().test(module),
                (module, kinds, date, trigger) -> {
                    for (String kind : kinds) {
                        com.ash.drishti.compute.reactive.ReactiveHub.get().publish(new com.ash.drishti.api.compute.ComputeEvent(
                                "module-refresh/" + module + "/" + kind + "/" + date + "/" + java.time.Instant.now().toEpochMilli(),
                                com.ash.drishti.api.compute.ComputeEvent.DATA_VERSION, kind, "", date, java.util.Map.of(), java.time.Instant.now(),
                                "feeds.refresh", java.util.List.of(), java.util.Map.of("module", module, "trigger", trigger)));
                    }
                });
        feeds.moduleRefresh(r);
        return r;
    }

    /** {@code /api/v1/admin/feeds}: administrators only. */
    @Bean
    public DataFeedsController dataFeedsController(DataFeeds feeds, Entitlements entitlements, ObjectProvider<AuditLog> audit) {
        return new DataFeedsController(feeds, entitlements, audit.getIfAvailable());
    }
}
