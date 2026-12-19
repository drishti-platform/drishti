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

import com.ash.drishtiplatform.framework.server.loads.LoadService;
import com.ash.drishtiplatform.framework.server.memlake.LakeTablesController;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The one hot-memory service of this node (i12 hybrid memory): settings {@code drishti.hot.*} through the Spring environment (command line,
 * environment variable, settings file, default), the hot folder refused when it overlaps a lake root, the data tmp folder or the id-map
 * folder, builders on {@code warmup.threads} low-priority threads, the load-ready event of the loads service, and the server-side timers
 * (one daemon thread: the warm-up clock, the schedules, the clean-up interval and the keeper's re-touch). Modules reach it only through
 * the {@code HotMemory} API.
 */
@Configuration
public class HotMemoryConfiguration {

    /** The service, its start-up sweep run and the clock triggers armed once the targets register (they register as modules load). */
    @Bean(destroyMethod = "stop")
    public HotNode hotNode(Environment env, ObjectProvider<LoadService> loads,
            ObjectProvider<com.ash.drishtiplatform.framework.engine.time.BusinessDates> dates,
            ObjectProvider<com.ash.drishtiplatform.framework.engine.source.SourceRegistry> sources) throws IOException {
        Path data = Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.api.pluginkit.Roots.data()));
        HotConfig cfg = HotConfig.from(HotKeyAliases.apply(env::getProperty, m -> org.slf4j.LoggerFactory.getLogger(HotMemoryConfiguration.class).warn(m)), data);
        // a hot read with no reader scope (H8-4): refused when strict (tests, drills), else counted, one WARN per call site, health DEGRADED
        com.ash.drishtiplatform.api.hot.HotScope.strict(cfg.strictScopes());
        com.ash.drishtiplatform.api.hot.HotScope.onUnscoped(w -> org.slf4j.LoggerFactory.getLogger("drishti.hot").warn(
                "a hot book is read with no reader scope (not counted; drishti.hot.unscoped-reads): {}", w));
        List<Path> forbidden = new ArrayList<>(List.of(data.resolve("tmp"), data.resolve("cache")));
        for (Map<String, Object> t : LakeTablesController.localTables(false)) {
            Object root = t.get("root");
            if (root != null && !String.valueOf(root).contains("://")) {
                forbidden.add(Path.of(String.valueOf(root)));
            }
        }
        HotPaths paths = new HotPaths(cfg.dir(), forbidden);
        java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.ExecutorService builders = Executors.newFixedThreadPool(Math.max(1, cfg.warmupThreads()), r -> {
            Thread th = new Thread(r, "drishti-hot-build-" + n.incrementAndGet());
            th.setDaemon(true);
            th.setPriority(Thread.MIN_PRIORITY);                       // warm-up never competes with page requests
            return th;
        });
        ScheduledExecutorService timers = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread th = new Thread(r, "drishti-hot-timers");
            th.setDaemon(true);
            return th;
        });
        org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger("drishti.hot");
        HotMemoryService svc = new HotMemoryService(cfg, paths, HotMappers.files(), (spec, date) -> {
            if (!(spec.builder() instanceof com.ash.drishtiplatform.api.hot.HotStamping s)) {
                throw new IOException("target " + spec.target() + " has no day-stamp provider: its builder does not know its tables");
            }
            return new com.ash.drishtiplatform.api.hot.HotInputs(spec.target(), date, s.dayStamps(date), Map.of());   // a source entry: the plugin's own tables
        }, builders, java.time.Clock.systemUTC(), log::info);
        sources.ifAvailable(r -> r.useHot(svc));                       // the source plugins lease their date entries through it (SourceContext.hot())
        HotWarmup warmup = new HotWarmup(svc, timers, java.time.Clock.systemUTC(),
                () -> dates.getIfAvailable() == null ? java.time.ZoneId.systemDefault() : dates.getObject().zone(),
                () -> java.util.concurrent.ThreadLocalRandom.current().nextInt(0, 61));
        LoadService l = loads.getIfAvailable();
        if (l != null) {
            l.onReady(rec -> warmup.onTableReady(rec.kind()));
        }
        sources.ifAvailable(r -> r.onWritten(warmup::onTableReady));   // data this server wrote itself (an official capture) is a load too
        log.info("hot memory: folder {}, window {} dates ({} resident), resident mode {}", paths.root(), cfg.windowDates(), cfg.residentDates(), svc.residentMode());
        every(timers, 30, "tick", svc::tick, log);
        every(timers, Math.max(5, cfg.retouch().toSeconds()), "re-touch", svc::retouch, log);
        return new HotNode(svc, warmup, builders, timers);
    }

    /** Runs {@code job} {@code seconds} after its last run ended, for as long as the timers run: no failure of a run, a Java Error neither, ends the series. */
    static void every(ScheduledExecutorService timers, long seconds, String what, Runnable job, org.slf4j.Logger log) {
        timers.schedule(() -> {
            boolean ended = false;
            try {
                job.run();
                ended = true;
            } catch (RuntimeException e) {
                ended = true;
                log.warn("hot memory {}: {}", what, e.toString());
            } finally {
                if (!ended) {
                    log.error("hot memory {}: ended with a Java Error; it runs again in {} s", what, seconds);
                }
                if (!timers.isShutdown()) {
                    every(timers, seconds, what, job, log);
                }
            }
        }, seconds, java.util.concurrent.TimeUnit.SECONDS);
    }

    /** The node's hot memory with the things to stop. */
    public record HotNode(HotMemoryService service, HotWarmup warmup, java.util.concurrent.ExecutorService builders, ScheduledExecutorService timers) {
        /** Stops the timers and the builders; hot files stay (keep-on-shutdown) and are reused at the next start when their digest matches. */
        public void stop() {
            timers.shutdownNow();
            builders.shutdownNow();
        }
    }

    /**
     * The hot folder's row in Health, Disk (i12 ruling A2): the one cap that governs the hot files, {@code drishti.hot.disk.max-gb}, with the bytes the
     * hot files take. It frees nothing itself: {@link HotCleanup} alone frees, so the disk budget never deletes a hot file. A module's share of the
     * folder (its own {@code <module>/hot} folder) is its own row with no cap of its own.
     */
    @Bean
    public com.ash.drishtiplatform.framework.server.disk.DiskBudget.Folder hotDiskFolder(HotNode node) {
        HotMemoryService svc = node.service();
        return new com.ash.drishtiplatform.framework.server.disk.DiskBudget.Folder() {
            public String name() {
                return "hot";
            }

            public Path path() {
                return svc.root();
            }

            public long limitBytes() {
                return svc.diskCapBytes();
            }

            public long usedBytes() {
                return svc.status(com.ash.drishtiplatform.api.kernel.hot.HotFilter.ALL).diskBytes();
            }

            public long free(long targetBytes) {
                return 0;
            }
        };
    }

    /** The API bean modules are given. */
    @Bean
    public com.ash.drishtiplatform.api.kernel.hot.HotMemory hotMemory(HotNode node) {
        return node.service();
    }

    /** The hot memory's series on {@code /actuator/prometheus} when the node has a meter registry (i12 H12); targets join as modules register them. */
    @Bean
    public HotMetrics hotMetrics(com.ash.drishtiplatform.api.kernel.hot.HotMemory hot, ObjectProvider<io.micrometer.core.instrument.MeterRegistry> registry) {
        io.micrometer.core.instrument.MeterRegistry r = registry.getIfAvailable();
        return r == null ? null : new HotMetrics(hot, r).register();
    }

    /** The hot memory's rows of Admin, Caches and its off-heap bytes in the memory totals (i12 H12). */
    @Bean
    public HotCacheReports hotCacheReports(com.ash.drishtiplatform.api.kernel.hot.HotMemory hot) {
        return new HotCacheReports(hot);
    }
}
