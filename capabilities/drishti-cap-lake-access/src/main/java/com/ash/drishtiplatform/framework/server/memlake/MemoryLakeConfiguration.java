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
package com.ash.drishtiplatform.framework.server.memlake;

import com.ash.drishtiplatform.framework.server.placement.MemoryBinding;
import com.ash.drishtiplatform.framework.engine.command.Mnemonics;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.server.security.RetentionHolder;
import com.ash.drishtiplatform.lake.memory.MemoryLake;
import com.ash.drishtiplatform.lake.memory.MemoryLakeSettings;
import com.ash.drishtiplatform.lake.memory.ReplenishSource;
import com.ash.drishtiplatform.lake.memory.Retention;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;

/**
 * The server's wiring of the in-memory lake (docs/architecture/DATA_ARCHITECTURE.md; the lake itself is the plain-Java module
 * Drishti Lake's {@code lake-memory}): {@code drishti.lake.memory.*} bound onto {@link MemoryLakeSettings}, the stores and replenish jobs, the guard
 * that keeps memory-only data off every disk, and the joins to the memory budget (an off-heap pool) and busy protection. The stores are
 * defined when the bean is made, before the connectors read them; the warm-up starts when the server is ready, and the tables' refills are
 * jobs of the node's scheduler ({@link MemoryLakeJobs}).
 */
@Configuration
public class MemoryLakeConfiguration {

    /** {@code drishti.lake.memory.*}, bound onto the module's settings record (none configured: no stores, no tables). */
    @Bean
    public MemoryLakeSettings memoryLakeSettings(Environment env) {
        MemoryLakeSettings bound = Binder.get(env).bind("drishti.lake.memory", MemoryLakeSettings.class).orElseGet(MemoryLakeSettings::none);
        // the stores are lakes (config/lakes/<store>.yaml, root: mem://<store>, docs/guides/DATA_LAKE_GUIDE.md); the engine file keeps the switch,
        // the replenish jobs and the compaction policy (the engine's work, not the lake's description)
        return bound.withLakeStores(com.ash.drishtiplatform.lake.config.Lakes.current(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime()),
                m -> org.slf4j.LoggerFactory.getLogger(MemoryLakeConfiguration.class).warn(m));
    }

    @Bean(destroyMethod = "close")
    public MemoryLake memoryLake(MemoryLakeSettings configured, SourceRegistry registry,
            ObjectProvider<com.ash.drishtiplatform.framework.server.net.NetService> net,
            ObjectProvider<com.ash.drishtiplatform.framework.server.admission.RequestsInFlight> inFlight,
            ObjectProvider<com.ash.drishtiplatform.framework.server.engines.EngineSwitches> switches, com.ash.drishtiplatform.framework.common.Scope scope) {
        // off (config/engines/memory-lake.yaml, ADMIN_GUIDE.md): no store, no table, no job; on needs a restart (the direct-memory limit)
        com.ash.drishtiplatform.framework.server.engines.EngineSwitches sw = switches.getIfAvailable();
        MemoryLakeSettings props = sw == null || sw.of("memory-lake").on() ? configured : MemoryLakeSettings.none();
        Set<String> owned = ownedHere(net.getIfAvailable());
        com.ash.drishtiplatform.framework.server.admission.RequestsInFlight f = inFlight.getIfAvailable();
        MemoryLake lake = new MemoryLake(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime(), props, new ReplenishSource(new ConnectorRows(registry)), owned,
                () -> f == null || f.counter().get() <= 1);
        scope.hold(MemoryBinding.install(lake, registry));             // the registry holds the whole context's connectors and caches: it leaves with the context
        lake.onChange(() -> registry.plugins().stream().filter(com.ash.drishtiplatform.api.SourcePlugin::memoryOnly)
                .forEach(com.ash.drishtiplatform.api.SourcePlugin::refreshVersions));
        return lake;
    }

    /**
     * The in-memory lake as a compute engine (docs/guides/ADMIN_GUIDE.md): off live releases its stores; on needs a restart (the
     * launchers add the stores' caps to the direct-memory limit at start), so Admin, Engines writes the file and says "restart needed".
     */
    @Bean
    public com.ash.drishtiplatform.framework.server.engines.BasicEngine memoryLakeComputeEngine(MemoryLake lake) {
        return new com.ash.drishtiplatform.framework.server.engines.BasicEngine("memory-lake").onStop(() -> {
            MemoryLakeJobs j = tableJobs;
            if (j != null) {
                j.close();
            }
            lake.close();
        }).memory(lake::usedBytes).threads("memory-lake-");
    }

    /** The tables' refill jobs, once the server is ready. */
    private volatile MemoryLakeJobs tableJobs;

    /** node.yaml {@code memory-stores} when this node is in a cluster and names some; otherwise null (each store's {@code owner}). */
    static Set<String> ownedHere(com.ash.drishtiplatform.framework.server.net.NetService net) {
        if (net == null || !net.config().node().enabled()) {
            return null;
        }
        List<String> named = net.config().node().memoryStores();
        return named.isEmpty() ? null : new LinkedHashSet<>(named);
    }

    @Bean
    public Retention retention(SourceRegistry registry, ObjectProvider<Mnemonics> mnemonics, MemoryLakeSettings props, com.ash.drishtiplatform.framework.common.Scope scope) {
        Mnemonics m = mnemonics.getIfAvailable();
        Retention r = new Retention(new ConnectorRows(registry), m == null ? k -> null : m::codeFor,
                store -> props.stores().containsKey(store) ? props.stores().get(store).contract() : "");
        scope.hold(RetentionHolder.install(r));
        return r;
    }

    @Bean
    public MemoryLakeController memoryLakeController(MemoryLake lake, Retention retention,
            com.ash.drishtiplatform.framework.server.security.Entitlements entitlements, ObjectProvider<com.ash.drishtiplatform.framework.identity.AuditLog> audit) {
        return new MemoryLakeController(lake, retention, entitlements, audit.getIfAvailable());
    }

    @Bean
    public LakeTablesController lakeTablesController(com.ash.drishtiplatform.framework.server.security.Entitlements entitlements) {
        return new LakeTablesController(entitlements);
    }

    /** When the server is ready: the joins to the memory budget and busy protection, then the warm-up. */
    @EventListener(ApplicationReadyEvent.class)
    public void start(ApplicationReadyEvent e) {
        var ctx = e.getApplicationContext();
        MemoryLake lake = ctx.getBean(MemoryLake.class);
        if (!lake.configured()) {
            return;
        }
        ctx.getBeanProvider(com.ash.drishtiplatform.framework.server.caches.MemoryBudget.class).ifAvailable(b ->
                b.offHeap(new com.ash.drishtiplatform.framework.server.caches.MemoryBudget.OffHeap("memory-lake", lake::usedBytes, lake::capBytes)));
        ctx.getBeanProvider(com.ash.drishtiplatform.framework.server.admission.AdmissionGate.class).ifAvailable(g -> {
            for (String store : lake.stores().keySet()) {
                if (lake.owns(store)) {
                    var stores = com.ash.drishtiplatform.lake.memory.store.MemoryStores.of(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime());
                    g.memoryStore(store, () -> stores.store(store).pool().allocatedBytes(), () -> stores.store(store).pool().capBytes());
                }
            }
        });
        tableJobs = MemoryLakeJobs.start(lake, ctx.getBean(MemoryLakeSettings.class),
                ctx.getBeanProvider(com.ash.drishtiplatform.framework.jobs.JobService.class).getIfAvailable());
    }
}
