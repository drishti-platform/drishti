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

import com.ash.drishtiplatform.framework.common.Branding;
import com.ash.drishtiplatform.framework.server.loads.LoadService;
import com.ash.drishtiplatform.framework.server.memlake.LakeTablesController;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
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
            ObjectProvider<com.ash.drishtiplatform.framework.engine.source.SourceRegistry> sources,
            ObjectProvider<com.ash.drishtiplatform.framework.jobs.JobService> jobs) throws IOException {
        String node = com.ash.drishtiplatform.framework.identity.IdentityConfiguration.nodeName(env);
        Path data = Path.of(env.getProperty("drishti.data.dir", com.ash.drishtiplatform.api.pluginkit.Roots.data()));
        HotConfig cfg = HotConfig.from(HotKeyAliases.apply(env::getProperty, m -> org.slf4j.LoggerFactory.getLogger(HotMemoryConfiguration.class).warn(m)), HotConfig.nodeFolder(data, node));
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
        HotFolderLock lock = HotFolderLock.take(paths.root(), node);   // before anything is read or deleted in it
        try {
            return hotNode(cfg, env::getProperty, paths, lock, loads, dates, sources, jobs.getIfAvailable());
        } catch (RuntimeException e) {
            lock.close();                                              // this server does not start: the folder is free again
            throw e;
        }
    }

    private static HotNode hotNode(HotConfig cfg, java.util.function.Function<String, String> settings, HotPaths paths, HotFolderLock lock, ObjectProvider<LoadService> loads,
            ObjectProvider<com.ash.drishtiplatform.framework.engine.time.BusinessDates> dates,
            ObjectProvider<com.ash.drishtiplatform.framework.engine.source.SourceRegistry> sources, com.ash.drishtiplatform.framework.jobs.JobService jobs) {
        java.util.concurrent.atomic.AtomicInteger n = new java.util.concurrent.atomic.AtomicInteger();
        int building = Math.max(1, cfg.warmupThreads());
        java.util.concurrent.ExecutorService builders = new java.util.concurrent.ThreadPoolExecutor(building, building, 0, java.util.concurrent.TimeUnit.SECONDS, HotMemoryService.queue(), r -> {
            Thread th = new Thread(r, "drishti-hot-build-" + n.incrementAndGet());
            th.setDaemon(true);
            th.setPriority(Thread.MIN_PRIORITY);                       // warm-up never competes with page requests
            return th;
        });
        java.util.concurrent.ExecutorService readers = Executors.newFixedThreadPool(Math.max(2, cfg.warmupThreads()), r -> {
            Thread th = new Thread(r, "drishti-hot-read-" + n.incrementAndGet());   // the builds a request waits for
            th.setDaemon(true);
            return th;
        });
        java.util.concurrent.ExecutorService books = Executors.newFixedThreadPool(Math.max(2, cfg.warmupThreads()), r -> {
            Thread th = new Thread(r, "drishti-hot-book-" + n.incrementAndGet());   // the modules' files a request waits for: they read tables, whose files the readers build
            th.setDaemon(true);
            return th;
        });
        java.util.concurrent.ExecutorService warming = Executors.newSingleThreadExecutor(r -> {
            Thread th = new Thread(r, "drishti-hot-warmup");
            th.setDaemon(true);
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
        }, builders, readers, books, java.time.Clock.systemUTC(), log::info);
        sources.ifAvailable(r -> r.useHot(cfg.enabled() ? svc : null));   // switched off: every table is read through the lake. The source plugins lease their date entries through it (SourceContext.hot())
        HotWarmup warmup = new HotWarmup(svc, jobs == null ? HotWarmup.DailyClock.NONE : warmupClock(jobs), job -> warming.execute(() -> guarded(job, log)), java.time.Clock.systemUTC(),
                () -> dates.getIfAvailable() == null ? java.time.ZoneId.systemDefault() : dates.getObject().zone(),
                () -> java.util.concurrent.ThreadLocalRandom.current().nextInt(0, 60));
        svc.settings(settings);
        svc.onWindowToRoll(warmup::roll);
        LoadService l = loads.getIfAvailable();
        if (l != null) {
            l.onReady(rec -> warmup.onTableReady(rec.kind()));
        }
        sources.ifAvailable(r -> r.onWritten(warmup::onTableReady));   // data this server wrote itself (an official capture) is a load too
        log.info("hot memory: folder {}, window {} dates ({} resident), resident mode {}", paths.root(), cfg.windowDates(), cfg.residentDates(), svc.residentMode());
        List<String> jobIds = new ArrayList<>();
        if (jobs != null) {
            jobIds.add(every(jobs, TICK, Duration.ofSeconds(30), "Hot memory tick (freshness and clean-up when their interval has passed)", svc::tick, log));
            jobIds.add(every(jobs, KEEPER, Duration.ofSeconds(Math.max(5, cfg.retouch().toSeconds())), "Hot memory keeper (re-touch of resident dates)",
                    svc::retouch, log));
        }
        return new HotNode(svc, warmup, List.of(builders, readers, books, warming), timers, lock, jobs, jobIds);
    }

    /** The job of the 30 s tick: it runs the freshness check and the clean-up when their own interval has passed, as the tick always did. */
    static final String TICK = "host/hot-tick";
    /** The job of the resident keeper's re-touch. */
    static final String KEEPER = "host/hot-keeper";
    /** The tick and the keeper share this group, one run at a time, as they shared one timer thread. */
    static final String GROUP = "hot-memory";
    /** The job of the daily warm-up. */
    static final String WARMUP = "host/hot-warmup";

    /**
     * A hot-memory chore as a Drishti Jobs job on every node: {@code period} after the last run ended (the first one period after the start), quiet
     * in the journal, in the group {@link #GROUP} (at most one of the chores runs at a time; a due one waits); a failure is logged as before and
     * the series goes on.
     */
    static String every(com.ash.drishtiplatform.framework.jobs.JobService jobs, String id, Duration period, String title, Runnable job, org.slf4j.Logger log) {
        jobs.register(com.ash.drishtiplatform.api.kernel.preview.JobDefinition.hostChore(id, title,
                com.ash.drishtiplatform.api.kernel.preview.JobSchedule.every(period), com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Target.host(id.substring(5)),
                com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Where.EVERY_NODE)
                .concurrency(new com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Concurrency(
                        com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Overlap.SKIP, GROUP, 1)), ctx -> {
                    try {
                        job.run();
                    } catch (RuntimeException e) {
                        log.warn("hot memory {}: {}", id.substring(5), e.toString());
                        throw e;
                    }
                    return com.ash.drishtiplatform.api.kernel.preview.JobResult.ok("");
                });
        return id;
    }

    /** The warm-up's clock as the job {@link #WARMUP} on every node: each fire starts the warm-up on its thread and ends. */
    static HotWarmup.DailyClock warmupClock(com.ash.drishtiplatform.framework.jobs.JobService jobs) {
        return (line, zone, fire) -> {
            jobs.register(com.ash.drishtiplatform.api.kernel.preview.JobDefinition.hostChore(WARMUP, "Hot memory warm-up",
                    com.ash.drishtiplatform.api.kernel.preview.JobSchedule.at(line, zone), com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Target.host("hot-warmup"),
                    com.ash.drishtiplatform.api.kernel.preview.JobDefinition.Where.EVERY_NODE), ctx -> {
                        fire.run();
                        return com.ash.drishtiplatform.api.kernel.preview.JobResult.ok("the warm-up started");
                    });
            return () -> jobs.remove(WARMUP);
        };
    }

    /** One job of the warm-up: its failure is logged and never ends the thread. */
    private static void guarded(Runnable job, org.slf4j.Logger log) {
        try {
            job.run();
        } catch (RuntimeException e) {
            log.warn("hot memory warm-up: {}", e.toString());
        }
    }

    /**
     * The dates of a target: a table's as its builder tells them ({@link com.ash.drishtiplatform.framework.common.support.HotHeld}), a module's as its builder
     * tells them ({@link com.ash.drishtiplatform.framework.common.support.HotReadyDates}), else those of the first of its tables that holds any. The
     * window of both is built ahead; a module that does not want that for its books says so ({@code warmAtStart} false).
     */
    private record TablesDates(ObjectProvider<com.ash.drishtiplatform.framework.engine.source.SourceRouter> router) implements HotHeldDates {
        @Override
        public boolean warms(com.ash.drishtiplatform.api.hot.HotSpec spec) {
            return spec.warmAtStart() || spec.builder() instanceof com.ash.drishtiplatform.framework.common.support.HotHeld;
        }

        @Override
        public List<java.time.LocalDate> held(com.ash.drishtiplatform.api.hot.HotSpec spec) {
            if (spec.builder() instanceof com.ash.drishtiplatform.framework.common.support.HotHeld h) {
                return List.copyOf(h.heldDates().orElseThrow(() -> new IllegalStateException("its table cannot be read")));
            }
            if (spec.builder() instanceof com.ash.drishtiplatform.framework.common.support.HotReadyDates r) {
                return List.copyOf(r.readyDates().orElseThrow(() -> new IllegalStateException("its tables cannot be read")));
            }
            for (String table : spec.tables()) {
                java.util.Set<java.time.LocalDate> dates = router.getObject().heldDates(table).orElse(new java.util.TreeSet<>());
                if (!dates.isEmpty()) {
                    return List.copyOf(dates);
                }
            }
            throw new IllegalStateException("none of its tables tells its dates");
        }
    }

    /**
     * Once the server answers requests, all in the background (the start waits for none of it): the tables that are hot with no read are declared, stale files
     * are removed and the window of each declared target is warmed. Those tables are the ones the modules' targets are built from, the ones the site names
     * ({@code drishti.hot.target.<name>.enabled: true}) and the ones that were read hot before the restart (they have a folder). On a Drishti*net
     * member all of it waits until the node has joined and its members have settled ({@link HotClusterGate}): a target that builds each date on one
     * member can only say which are its own then. After that, a member that joins or leaves rolls every window again.
     */
    @Bean
    public org.springframework.context.ApplicationListener<org.springframework.boot.context.event.ApplicationReadyEvent> hotStart(HotNode node,
            ObjectProvider<com.ash.drishtiplatform.framework.engine.source.SourceRegistry> sources,
            ObjectProvider<com.ash.drishtiplatform.framework.engine.source.SourceRouter> router, org.springframework.core.env.Environment env,
            ObjectProvider<com.ash.drishtiplatform.framework.server.net.NetService> net) {
        node.service().heldDates(new TablesDates(router));
        Runnable begin = () -> node.begin(() -> sources.ifAvailable(r -> r.plugins().forEach(p -> {
            if (p instanceof com.ash.drishtiplatform.framework.common.support.HotDeclares d) {
                d.declareHot((target, kind) -> node.service().tablesOfModules().contains(kind)
                        || HotConfig.TargetSettings.of(env::getProperty, target).enabled().orElse(false)
                        || java.nio.file.Files.isDirectory(node.service().root().resolve("lake").resolve(target)));
            }
        })));
        return e -> {
            HotClusterGate gate = new HotClusterGate(HotClusterGate.of(net::getIfAvailable), node.service().config().clusterSettle(), java.time.Clock.systemUTC());
            if (!node.service().config().enabled() || gate.alone()) {
                begin.run();
            } else {
                node.afterCluster(gate, begin);
            }
        };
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
    public record HotNode(HotMemoryService service, HotWarmup warmup, List<java.util.concurrent.ExecutorService> workers, ScheduledExecutorService timers,
            HotFolderLock lock, com.ash.drishtiplatform.framework.jobs.JobService jobs, List<String> jobIds) {
        /** The server has started: {@code declare} declares the known targets, then the start-up sweep and the warm-up, on the warm-up's thread. */
        void begin(Runnable declare) {
            workers.getLast().execute(() -> guarded(() -> {
                try {
                    declare.run();
                    service.start();
                } finally {
                    warmup.start();
                }
            }, org.slf4j.LoggerFactory.getLogger("drishti.hot")));
        }

        /**
         * On a Drishti*net member: {@code begin} once the gate says the members have settled, then every window rolled again each time they
         * change and settle (a member that left: its dates fall to another, which builds them now). One look a second on the hot timer.
         */
        void afterCluster(HotClusterGate gate, Runnable begin) {
            org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger("drishti.hot");
            log.info("hot warm-up: waits until this Drishti*net member has joined and its members have settled");
            warmup.holdLoads();
            every(timers, 1, "cluster settle", () -> {
                switch (gate.tick()) {
                    case FIRST -> {
                        log.info("hot warm-up: Drishti*net members settled {}: the warm-up starts", gate.settled());
                        begin.run();
                    }
                    case CHANGED -> {
                        log.info("hot warm-up: Drishti*net members now {}: every window rolls again", gate.settled());
                        workers.getLast().execute(() -> guarded(() -> warmup.runAll(Branding.netName() + " members changed"), log));
                    }
                    case NONE -> { }
                }
            }, log);
        }

        /**
         * Stops the timers and the builders, then gives the folder up; hot files stay and are reused at the next start when their digest
         * matches. A build that does not end keeps the folder locked until it does (or the process is gone).
         */
        public void stop() {
            warmup.stop();
            if (jobs != null) {
                jobIds.forEach(jobs::remove);
            }
            timers.shutdownNow();
            workers.forEach(java.util.concurrent.ExecutorService::shutdownNow);
            service.close();
            if (!released(java.time.Duration.ofSeconds(10))) {
                org.slf4j.LoggerFactory.getLogger("drishti.hot").warn("hot memory: a build is still running; the folder {} stays locked until it ends", service.root());
                Thread.ofVirtual().name("drishti-hot-release").start(() -> released(java.time.Duration.ofDays(1)));
            }
        }

        /** Waits for the builders and the timers, then releases the folder; false when they did not end in time. */
        private boolean released(java.time.Duration wait) {
            try {
                long end = System.nanoTime() + wait.toNanos();
                for (java.util.concurrent.ExecutorService w : workers) {
                    if (!w.awaitTermination(Math.max(0, end - System.nanoTime()), java.util.concurrent.TimeUnit.NANOSECONDS)) {
                        return false;
                    }
                }
                if (!timers.awaitTermination(Math.max(0, end - System.nanoTime()), java.util.concurrent.TimeUnit.NANOSECONDS)) {
                    return false;
                }
                lock.close();
                return true;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            } catch (IOException e) {
                throw new java.io.UncheckedIOException("the hot folder's lock cannot be released", e);
            }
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
