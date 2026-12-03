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
package com.ash.drishti.banking.var;

import com.ash.drishti.banking.compute.var.PositionRules;
import com.ash.drishti.compute.vector.ParallelSums;
import com.ash.drishti.engine.source.SourceRouter;
import com.ash.drishti.identity.AuditLog;
import com.ash.drishti.identity.content.ContentStore;
import com.ash.drishti.packs.Pack;
import com.ash.drishti.packs.PackRegistry;
import com.ash.drishti.server.loads.LoadService;
import com.ash.drishti.server.security.Entitlements;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

/**
 * The VaR engine's beans: its settings, the bounded pool its sums run on, the service the API answers from, the position rules (a
 * loaded pack's {@code positions:} section, else {@code drishti.var.positions}), the official end-of-day captures (run after the
 * data-load signal of an input, and once at start for the newest date), the {@code var-positions} connector's engine, and the VaR
 * figures the position, portfolio and desk pages show.
 */
@Configuration
@EnableConfigurationProperties({VarShardingProperties.class, VarReadProperties.class, StressWindowProperties.class,
        VarExplainProperties.class, VarParametricProperties.class})
public class VarConfiguration {

    /** The VaR settings: {@code drishti.var.*}, and the ones the banking module owns from {@code drishti.module.banking.var.*} (the manifest's settings). */
    @Bean
    public VarProperties varProperties(org.springframework.core.env.Environment env) {
        VarCurrencies.reporting(env.getProperty("drishti.module.banking.var.reporting-currency", VarDate.USD));
        return com.ash.drishti.banking.ModuleBound.bind(env, "drishti.var", VarProperties.class, java.util.Map.ofEntries(
                java.util.Map.entry("scenario-window", "var.window"), java.util.Map.entry("confidence", "var.confidence"),
                java.util.Map.entry("es-confidence", "var.es-confidence"), java.util.Map.entry("ten-day-method", "var.ten-day-method"),
                java.util.Map.entry("rank-rule", "var.rank-rule"), java.util.Map.entry("threads", "var.threads"),
                java.util.Map.entry("hot-dates", "var.hot-dates"), java.util.Map.entry("root-name", "var.root-name"),
                java.util.Map.entry("hierarchy.empty-label", "var.hierarchy.empty-label")));
    }

    @Bean(destroyMethod = "close")
    public VarService varService(VarProperties props, VarShardingProperties sharding, SourceRouter router, Entitlements entitlements,
            ContentStore store, ObjectProvider<AuditLog> audit, ObjectProvider<PackRegistry> packs,
            ObjectProvider<com.ash.drishti.server.net.NetService> net, ObjectProvider<com.ash.drishti.server.net.DigestService> digests,
            ObjectProvider<com.ash.drishti.server.disk.DiskBudget> disk, VarReadProperties reads,
            ObjectProvider<com.ash.drishti.engine.time.BusinessDates> businessDates,
            ObjectProvider<com.ash.drishti.server.nativelib.NativeLibraries> nativeLibraries, org.springframework.core.env.Environment env,
            com.ash.drishti.common.Scope scope, com.ash.drishti.kernel.api.services.ModuleExecutors executors) {
        nativeLibraries.getIfAvailable();                                 // BLAS bound from drishti.native.* before any sum (OPERATIONS_GUIDE.md 2.1)
        ParallelSums sums = new ParallelSums(props.threads(), props.parallelRows());
        com.ash.drishti.banking.compute.var.VarBook.positionCacheBytes(props.memoryBudgetMb() * 1024 * 1024 / 4);   // heap tier: a quarter of a date's budget
        VarAccess access = new VarAccess(props, entitlements);
        java.util.function.Supplier<Hierarchies> hierarchies = Hierarchies.of(props, packs::getIfAvailable);   // a bad setting refuses the start
        VarLoader loader = new VarLoader(router, props, sums, rules(props, packs), new VarTier(props.tier(), executors).start().budget(disk.getIfAvailable()),
                hierarchies);
        loader.reads(reads.options());                                  // a first open's files decoded several at once (VAR_GUIDE.md 27a.6)
        VarService svc = new VarService(props, loader, access, new VarSaved(store, access::seesAll), new VarOfficialStore(store),
                audit.getIfAvailable(), sums, executors);
        svc.saved().words(() -> svc.words().keySet());
        com.ash.drishti.engine.time.BusinessDates bd = businessDates.getIfAvailable();
        svc.calendar(bd == null ? null : bd.calendar());                 // the pinned dates' calendars (VAR_GUIDE.md section 26.8)
        // VaR sharding across Drishti*net (DATA_ARCHITECTURE.md#13-var-sharding-how-it-is-built): off unless the pack's sharding block or drishti.var.sharding switches it on
        java.util.function.Supplier<VarSharding> shardSettings = VarSharding.of(sharding, props, packs::getIfAvailable);
        svc.shards(new VarShards(props, sharding, shardSettings, loader, new com.ash.drishti.server.shard.ShardPeers(VarSharding.MEASURE.service(), net::getIfAvailable, digests::getIfAvailable), access,
                sums, executors).start());
        scope.hold(VarPositions.install(new VarPositions(svc)));
        svc.onEngineRoute(() -> VarService.engineRoute(env));          // i9a heap A2: no in-tree currency books built ahead on the engine route
        seedSystemBaskets(svc, packs, env);
        return svc;
    }

    /**
     * The demo's system baskets (VAR_GUIDE.md section 5.7): when {@code drishti.module.banking.var.system-baskets.seed} is on (it follows
     * {@code DRISHTI_DEMO_ENABLED}) and the basket store's system scope is empty and was never seeded, the seed file a loaded pack names
     * ({@code system-baskets: {seed: seeds/system-baskets.yaml}} in the market-risk pack) is imported once, audited as
     * {@code var-system-basket-create} by {@code system (seed)}. A bank's installation turns the seed off and imports its own file.
     */
    static int seedSystemBaskets(VarService svc, ObjectProvider<PackRegistry> packs, org.springframework.core.env.Environment env) {
        if (env != null && !env.getProperty(com.ash.drishti.banking.ModuleBound.PREFIX + "var.system-baskets.seed", Boolean.class, Boolean.TRUE)) {
            return 0;
        }
        PackRegistry r = packs == null ? null : packs.getIfAvailable();
        if (r == null) {
            return 0;
        }
        for (Pack p : r.packs()) {
            if (p.manifest().get("system-baskets") instanceof Map<?, ?> m && m.get("seed") != null) {
                Path file = p.resolve(String.valueOf(m.get("seed")));
                try {
                    Object doc = VarSystemBasketEdit.YAML.readValue(java.nio.file.Files.readAllBytes(file), Object.class);
                    String actor = "system (seed)";
                    int n = svc.saved().system().seed(doc, actor, (action, b) -> svc.audit(actor, "var-system-basket-" + action, b.id(),
                            "seeded from " + p.name() + "/" + m.get("seed") + " version=" + b.version() + " type=" + b.type()));
                    if (n > 0) {
                        org.slf4j.LoggerFactory.getLogger(VarConfiguration.class).info("VaR: {} system baskets seeded from the {} pack's {}", n, p.name(),
                                m.get("seed"));
                    }
                    return n;
                } catch (java.io.IOException | RuntimeException e) {
                    org.slf4j.LoggerFactory.getLogger(VarConfiguration.class).warn("VaR: the system baskets' seed {} of the {} pack was not imported: {}",
                            file, p.name(), e.getMessage());
                    return 0;
                }
            }
        }
        return 0;
    }

    /** The VaR engine's figures on Admin -> Capacity (KERNEL_AND_MODULES.md J3). */
    /** The VaR intake's rules, for the checks of a file before it is pushed (DATA_LAKE_GUIDE.md section 3.5). */
    @Bean
    com.ash.lake.inbox.ReadyRule varReadyRule(VarProperties props, ObjectProvider<PackRegistry> packs) {
        return new VarReadyRule(props::input, Hierarchies.of(props, packs::getIfAvailable));
    }

    @Bean
    VarCapacityFigures varCapacityFigures(VarController controller) {
        return new VarCapacityFigures(controller);
    }

    /**
     * {@code /api/v1/health}'s {@code hierarchyWarnings} (KERNEL_AND_MODULES.md J4): a level column the VaR or exposure engine's source does not
     * promote (its rows sit under (Blank) at that level), "var LL LIMIT_LETTER scenario-pv" to the words and the fix (DRS-5211, a warning).
     */
    @Bean
    com.ash.drishti.kernel.api.health.HealthFigures hierarchyWarningsHealth() {
        return new com.ash.drishti.kernel.api.health.HealthFigures() {
            @Override
            public String key() {
                return "hierarchyWarnings";
            }

            @Override
            public Object value() {
                return Hierarchies.warnings();
            }
        };
    }

    /** {@code /api/v1/health}'s {@code varMaturedWarnings}: per open date, the matured records excluded and the matured trades inside live positions. */
    @Bean
    com.ash.drishti.kernel.api.health.HealthFigures varMaturedHealth(VarService svc) {
        return new com.ash.drishti.kernel.api.health.HealthFigures() {
            @Override
            public String key() {
                return "varMaturedWarnings";
            }

            @Override
            public Object value() {
                return svc.maturedWarnings();
            }
        };
    }

    /** Readiness waits for the VaR engine's newest date (CD1, drishti.node.readiness.engines). */
    @Bean
    com.ash.drishti.server.node.ReadinessGate varNewestDateReady(VarService svc, ObjectProvider<VarEnginePath> enginePath) {
        return VarNodeParts.newestDate(svc, enginePath::getIfAvailable);
    }

    /** Readiness waits for the VaR shards this member owns (CD1, drishti.node.readiness.shards). */
    @Bean
    com.ash.drishti.server.node.ReadinessGate varShardsReady(VarService svc) {
        return VarNodeParts.shards(svc);
    }

    /** The VaR shards in the drain before a stop (CD2). */
    @Bean
    com.ash.drishti.server.node.Drainable varShardsDrain(VarService svc) {
        return VarNodeParts.drain(svc);
    }

    /**
     * The VaR engine as a compute engine (docs/guides/ADMIN_GUIDE.md): the registry turns it on and off; off, its dates, answers,
     * views and refusals are released (as Admin, Caches' purge of var) and every request answers 404 DRS-1020. Regulatory VaR is part of it.
     */
    @Bean
    public com.ash.drishti.server.engines.BasicEngine varComputeEngine(VarService svc, VarCaches caches) {
        com.ash.drishti.server.engines.BasicEngine eng = new com.ash.drishti.server.engines.BasicEngine("var")
                .onStop(() -> caches.purge("all", null))
                .memory(svc::openHeapBytesUsed)
                .dates(() -> svc.openDates().size())
                .threads("drishti-m-banking-var-");
        svc.running(() -> eng.on(() -> svc.props().enabled()));
        return eng;
    }

    /** The VaR engine's caches in Admin, Caches (2.9.7). */
    @Bean
    public VarCaches varCaches(VarService svc) {
        return new VarCaches(svc);
    }

    /** The rules of the first loaded pack with a {@code positions:} section (the market-risk pack), else the server's setting. */
    static Supplier<PositionRules> rules(VarProperties props, ObjectProvider<PackRegistry> packs) {
        return () -> {
            PackRegistry r = packs.getIfAvailable();
            if (r != null) {
                for (Pack p : r.packs()) {
                    if (p.manifest().get("positions") instanceof Map<?, ?> m) {
                        return PositionRules.of(m);
                    }
                }
            }
            return props.positions().toRules();
        };
    }

    /** Why VaR moved (VAR_GUIDE.md section 3.11, RO1): the explanation of a VaR change between two business dates. */
    @Bean
    VarExplain varExplain(VarService svc, VarExplainProperties props, ObjectProvider<VarEnginePath> engine) {
        return new VarExplain(svc, props, new EngineVectors(engine.getIfAvailable()));   // i9a step 10: the engine's vectors on var.route=engine
    }

    /** Explain a VaR figure (kind var, the one Explain of THIN_CONSOLE_DESIGN.md section 8.3): formula, inputs and lineage, why it moved, workbook. */
    @Bean
    com.ash.drishti.kernel.api.explain.Explainer varNumberExplainer(VarService svc, VarViews views, VarExplain explain,
            ObjectProvider<VarEnginePath> engine) {
        return new VarNumberExplainer(svc, views, explain).engine(engine.getIfAvailable());   // i9a step 10: the engine's on var.route=engine
    }

    @Bean
    VarViews varViews(VarService svc, VarParametricProperties parametric, com.ash.drishti.banking.RiskLimits limits, com.ash.drishti.common.Scope scope) {
        VarViews v = new VarViews(svc).parametric(new VarParametric(parametric)).limits(limits);
        scope.hold(VarResultEngine.install(v));                                    // the computed kind var-result (the reactive connector var-engine)
        return v;
    }

    /** VaR's vectors for Arrow Flight ({@code form: measure}, docs/guides/INTEGRATION_GUIDE.md): the engine's figures, read as the person. */
    @Bean
    com.ash.drishti.server.flight.FlightForm varFlightForm(VarService svc, VarViews views, ObjectProvider<VarEnginePath> engine) {
        return new VarFlightForm(svc, views, new EngineVectors(engine.getIfAvailable()));   // i9a step 10: the engine's on var.route=engine
    }

    @Bean(destroyMethod = "close")
    VarOfficial varOfficial(VarService svc, VarViews views, VarProperties props, ObjectProvider<LoadService> loads,
            ObjectProvider<com.ash.drishti.engine.source.SourceRegistry> sources,
            ObjectProvider<com.ash.drishti.kernel.api.services.Engines> engines, ObjectProvider<VarEnginePath> enginePath,
            com.ash.drishti.kernel.api.services.ModuleExecutors executors) {
        var off = props.official();                                      // a folder or s3://, Delta (the default) or Iceberg (2.9.5)
        VarOfficial o = new VarOfficial(svc, views, new VarPublisher(com.ash.drishti.banking.official.OfficialSink.of(off.format(), off.root(),
                off.storage(), off.retentionYears(),
                com.ash.drishti.banking.official.OfficialSink.uris("var-official", java.util.List.of(VarPublisher.TABLE,
                        VarPublisher.SYNTHETIC_TABLE), off.root())), off.jsonl()), executors);
        o.engine(enginePath.getIfAvailable());                         // i9a step 10: the record's figures the engine's on var.route=engine
        LoadService l = loads.getIfAvailable();
        if (l != null) {
            l.onReady(r -> o.onLoad(r.kind(), r.businessDate()));          // the data-load signal reloads the date, then captures it
            l.onDeleted(r -> o.onDeleted(r.kind(), r.businessDate()));     // a date deleted from the lake: dropped, never captured
        }
        o.onPublished(kind -> {
            // the var-results connector serves the new commit from now on (its cached layout dropped; a failing one tried), then the
            // engines that read the kind (market-risk's var-history: var-official, and var-official-synthetic on a demo server) look at its
            // data version: a session that read the records before this commit is stale by the one staleness path, so backtests,
            // statistics and reports read the published records
            sources.ifAvailable(r -> r.written(kind));
            engines.ifAvailable(e -> e.inputsChanged(kind));
        });
        return o;
    }

    /**
     * The PV topic's windows into the lake (the {@code var-pv-stream} connector, VAR_GUIDE.md section 8.4): each window written to the risk
     * lake (its {@code lake} setting, else drishti.var.official.root, the risk lake's root) with the trades' tables' layout of the loaded
     * pack, then announced as a data-load of the kind (LoadService), so the intraday layer applies it as it applies a file.
     */
    /**
     * Where the PV topic's windows are written: {@code lake: <name>} (a lake of config/lakes/, its root: {@code demo} as the pack ships it),
     * or a folder named directly; unset, the demo lake's.
     */
    static String pvLake(String lake) {
        String ref = lake == null || lake.isBlank() ? "demo" : lake.strip();
        if (com.ash.lake.config.Lakes.validName(ref)) {
            return com.ash.lake.config.Lakes.current(com.ash.drishti.lakehost.DrishtiLake.runtime()).get(ref).root();
        }
        return ref;
    }

    @Bean
    Object varPvStreamSinks(VarService svc, VarOfficial official, VarProperties props, ObjectProvider<LoadService> loads,
            ObjectProvider<PackRegistry> packs, com.ash.drishti.engine.source.SourceRegistry registry, com.ash.drishti.common.Scope scope,
            com.ash.drishti.kernel.api.services.ModuleExecutors executors) {
        VarPvStreamPlugin.executors(executors);
        java.util.function.Function<Map<String, String>, VarPvStream> sink = settings -> {
            String root = pvLake(settings.get("lake"));
            if (root == null || root.isBlank()) {
                throw new com.ash.drishti.api.PluginNotConfigured("var-pv-stream needs settings.lake (the lake the PVs go to: demo)");
            }
            String pack = settings.getOrDefault("pack", "market-risk");
            String topic = settings.getOrDefault("topic", "drishti.risk.pv-updates");
            return new VarPvStream(svc, Path.of(root), (kind, what) -> layout(packs, kind, what), (kind, date, batch, rows) -> {
                LoadService l = loads.getIfAvailable();
                try {
                    if (l != null) {
                        l.announce(pack, new LoadService.Announcement(kind, date.toString(), null, "ready", rows, 0L, "kafka:" + topic, batch,
                                "a window of the PV topic: " + rows + " intraday updates"), VarPvStreamPlugin.NAME);
                        return;
                    }
                } catch (com.ash.drishti.api.error.DrishtiException e) {
                    // the pack not loaded under that name (another pack serves the kinds): the engine is told directly
                }
                registry.plugins().stream().filter(x -> x.manifest().serves(kind))
                        .forEach(com.ash.drishti.api.SourcePlugin::refreshVersions);   // the new version seen at once
                official.onLoad(kind, date);
            });
        };
        scope.hold(VarPvStreamPlugin.install(sink, props.intraday().kafka()));   // closing the context takes it back
        return new Object();                                            // a marker: the install is what this bean is for
    }

    /** The promoted columns of a trades' table in the loaded pack's Delta layout ({@code layout.<kind>.columns}); the engine's own else. */
    @SuppressWarnings("unchecked")
    static java.util.List<String> layout(ObjectProvider<PackRegistry> packs, String kind, String what) {
        PackRegistry r = packs == null ? null : packs.getIfAvailable();
        if (r != null) {
            for (Pack p : r.packs()) {
                if (p.manifest().get("connectors") instanceof Map<?, ?> cs) {
                    for (Object c : cs.values()) {
                        if (c instanceof Map<?, ?> cm && cm.get("settings") instanceof Map<?, ?> st && st.get("layout") instanceof Map<?, ?> lay
                                && lay.get(kind) instanceof Map<?, ?> k && k.get(what) instanceof java.util.List<?> l) {
                            return l.stream().map(String::valueOf).toList();
                        }
                    }
                }
            }
        }
        java.util.List<String> out = new java.util.ArrayList<>(java.util.List.of("TRADE_ID"));
        com.ash.drishti.banking.compute.var.VarBook.TRADE_TEXTS.stream().filter(c -> !c.startsWith("POSITION_") && !c.equals("PV_CURRENCY")).forEach(out::add);
        out.addAll(com.ash.drishti.banking.compute.var.VarBook.TRADE_NUMBERS);
        out.addAll(VarIntake.OPTIONAL);
        if (kind.equals("scenario-pv")) {
            out.remove("PV");
            out.addAll(VarIntake.PV_COLUMNS);
        }
        return out;
    }

    /** The VaR figures views show (the kernel collects every ViewAugmenter: its own context's beans, a module's through the bridge). */
    @Bean
    VarFigures varFigures(VarService svc, VarViews views, org.springframework.beans.factory.ObjectProvider<VarEnginePath> engine,
            com.ash.drishti.common.Scope scope) {
        scope.hold(VarResultEngine.installEngine(engine.getIfAvailable()));       // R2: var-result's figures from the engine on var.consumers.route
        return new VarFigures(svc, views, engine.getIfAvailable());   // R2: var.consumers.route
    }

    /** A trade page's Risk links: its P&L vector and its VaR. */
    @Bean
    com.ash.drishti.kernel.api.view.ViewAugmenter varTradeLinks(VarFigures f) {
        return new VarTradeLinks(f.service());
    }

    /**
     * At start (this context refreshed: the server's, or the module's own when banking loads as a module): the newest date captured
     * officially when it has not been (a lake built while the server was down).
     */
    @EventListener(org.springframework.context.event.ContextRefreshedEvent.class)
    void captureNewest(org.springframework.context.event.ContextRefreshedEvent e) {
        if (!(e.getApplicationContext().getAutowireCapableBeanFactory() instanceof org.springframework.beans.factory.config.SingletonBeanRegistry r)
                || !r.containsSingleton("varService")) {
            return;                                                    // another context's refresh, or the engine not made (lazy)
        }
        VarProperties props = e.getApplicationContext().getBean(VarProperties.class);
        VarService svc = e.getApplicationContext().getBean(VarService.class);
        if (!svc.running()) {
            return;
        }
        // drishti.var.preload-previous-date (config/engines/var.yaml): the business date before the newest opened too, after the newest,
        // so the first "Why it moved" after a start compares two open dates; a date the busy protection refuses is left for the first ask.
        // i9a heap A2: on var.route engine the date before is not opened (only the in-tree "Why it moved" reads it); the newest is still
        // captured at start on both routes: the official record is what the engine reads (var-history) and the pages ask for
        boolean engine = VarService.engineRoute(e.getApplicationContext().getEnvironment());
        boolean previous = !engine && e.getApplicationContext().getEnvironment().getProperty("drishti.var.preload-previous-date", Boolean.class, true);
        if (engine) {
            org.slf4j.LoggerFactory.getLogger(VarConfiguration.class).info("VaR: var.route engine: the date before is not opened at start");
        }
        if (props.official().enabled() && props.official().onStart()) {
            VarOfficial official = e.getApplicationContext().getBean(VarOfficial.class);
            official.later(() -> svc.loader().latest());
            if (previous) {
                official.then(() -> openPrevious(svc));
            }
        } else if (previous) {
            ObjectProvider<PackRegistry> packs, com.ash.drishti.engine.source.SourceRegistry registry, com.ash.drishti.common.Scope scope,
            com.ash.drishti.kernel.api.services.ModuleExecutors executors) {
        VarPvStreamPlugin.executors(executors);
        java.util.function.Function<Map<String, String>, VarPvStream> sink = settings -> {
        }
    }

    /** Opens the business date before the newest (waiting up to ten minutes for the lake's connectors to list a date); never fails the start. */
    static void openPrevious(VarService svc) {
        org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(VarConfiguration.class);
        try {
            java.time.LocalDate newest = null;
            for (long until = System.nanoTime() + java.time.Duration.ofMinutes(10).toNanos(); newest == null && System.nanoTime() < until; ) {
                newest = svc.loader().latest();
                if (newest == null) {
                    Thread.sleep(2_000);
                }
            }
            java.time.LocalDate before = newest == null ? null : svc.loader().previous(newest);
            if (before == null) {
                log.info("VaR: no business date before the newest to open at start");
                return;
            }
            long t0 = System.nanoTime();
            svc.date(before);
            log.info("VaR: {}, the date before the newest, opened at start in {} ms (Why it moved compares it)", before, (System.nanoTime() - t0) / 1_000_000);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException ex) {
            log.info("VaR: the date before the newest was not opened at start (it opens on the first ask): {}", ex.getMessage());
        }
    }
}
