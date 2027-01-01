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
package com.ash.drishtiplatform.framework.server.lifecycle;

import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackLifecycles;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.server.connectors.ConnectorManager;
import com.ash.drishtiplatform.framework.server.engines.EngineRegistry;
import com.ash.drishtiplatform.framework.server.modules.ModuleNode;
import com.ash.drishtiplatform.framework.server.net.DigestService;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;

/**
 * The lifecycle of modules, packs and connectors (docs/architecture/LIFECYCLE.md): the services, the health entry {@code lifecycle} on
 * {@code /actuator/health} (beside {@code engines}: one health system), the metrics on {@code /actuator/prometheus}, the digest's
 * {@code lifecycle} service, and the wiring once the server is ready (the packs and modules that booted get RUNNING machines).
 */
@Configuration(proxyBeanMethods = false)
public class LifecycleConfiguration {

    @Bean
    public PackLifecycles packLifecycles(PackRegistry registry) {
        return new PackLifecycles(registry);
    }

    @Bean
    public ModuleLifecycles moduleLifecycles(ObjectProvider<ModuleNode> node, PackLifecycles packs, SourceRegistry sources,
            ObjectProvider<com.ash.drishtiplatform.api.kernel.hot.HotMemory> hot) {
        return new ModuleLifecycles(() -> {
            ModuleNode n = node.getIfAvailable();
            return n == null ? null : n.runtime();
        }, packs, sources, id -> {
            ModuleNode n = node.getIfAvailable();
            return n == null ? List.of() : n.entries(id);
        }).hot((id, at) -> {
            var hm = hot.getIfAvailable();
            return hm == null ? null : com.ash.drishtiplatform.framework.server.hot.HotModuleHealth.of(hm, id, at);
        }).guard((id, at) -> {
            ModuleNode n = node.getIfAvailable();
            return n == null || n.guard() == null ? null : n.guard().health(id, at);
        });
    }

    @Bean
    public LifecycleService lifecycleService(PackLifecycles packs, ModuleLifecycles modules, SourceRegistry sources, ConnectorManager connectors,
            AuditLog audit) {
        return new LifecycleService(packs, modules, sources, () -> connectorNames(connectors, sources), audit);
    }

    static Set<String> connectorNames(ConnectorManager connectors, SourceRegistry sources) {
        Set<String> out = new LinkedHashSet<>(connectors.names());
        sources.plugins().forEach(p -> out.add(p.manifest().name()));
        return out;
    }

    /**
     * {@code /actuator/health}'s {@code lifecycle}: each module, pack, connector and engine that is not UP, with its status and reasons. Always UP
     * itself: a suspended or degraded part is an administrator's choice or a dependency's state, never the server's fault (as {@code engines}).
     */
    @Bean
    public HealthIndicator lifecycleHealthIndicator(LifecycleService service) {
        return () -> org.springframework.boot.actuate.health.Health.up().withDetails(service.healthSummary()).build();
    }

    /** When the server is ready: the actions and the world wired, the booted parts RUNNING, the gate in place, the digest and metrics on. */
    @EventListener(ApplicationReadyEvent.class)
    public void ready(ApplicationReadyEvent e) {
        var ctx = e.getApplicationContext();
        Environment env = ctx.getEnvironment();
        LifecycleService service = ctx.getBean(LifecycleService.class);
        PackLifecycles packs = service.packs();
        PackRegistry registry = ctx.getBean(PackRegistry.class);
        SourceRegistry sources = ctx.getBean(SourceRegistry.class);
        ConnectorManager connectors = ctx.getBean(ConnectorManager.class);
        PackReloader reloader = ctx.getBean(PackReloader.class);
        ObjectProvider<EngineRegistry> engines = ctx.getBeanProvider(EngineRegistry.class);
        ObjectProvider<com.ash.drishtiplatform.framework.enginehost.EngineHost> hosted = ctx.getBeanProvider(com.ash.drishtiplatform.framework.enginehost.EngineHost.class);
        EngineLifecycles hostedEngines = new EngineLifecycles(hosted::getIfAvailable);
        service.engines(hostedEngines);                                       // the hosted engines on the one board
        ObjectProvider<com.ash.drishtiplatform.framework.server.bindings.BindingService> bindings = ctx.getBeanProvider(com.ash.drishtiplatform.framework.server.bindings.BindingService.class);
        // the modules' packs come from the resolution (a scan of folders): read once here and after each change of the packs, never per health call
        java.util.concurrent.atomic.AtomicReference<Map<String, List<String>>> modulePacks = new java.util.concurrent.atomic.AtomicReference<>(modulePacks(env));
        reloader.onChange(actor -> modulePacks.set(modulePacks(env)));
        packs.wire(new PackLifecycleActions(reloader, registry, sources), new PackLifecycles.World(
                () -> connectorNames(connectors, sources),
                () -> {
                    EngineRegistry r = engines.getIfAvailable();
                    Set<String> out = new LinkedHashSet<>();
                    if (r != null) {
                        r.entries().forEach(x -> out.add(x.id()));
                    }
                    com.ash.drishtiplatform.framework.enginehost.EngineHost h = hosted.getIfAvailable();
                    if (h != null) {
                        h.engines().forEach(x -> out.add(x.id()));
                    }
                    return out;
                },
                modulePacks::get,
                () -> moduleConnectors(modulePacks.get(), registry),
                ModuleLifecycles.partHealth(sources),
                id -> engineHealth(hostedEngines, hosted.getIfAvailable(), engines.getIfAvailable(), id),
                com.ash.drishtiplatform.framework.packs.PackHealth.of(() -> {
                    var b = bindings.getIfAvailable();
                    return b == null ? null : b.lastResolution();
                }, pack -> modulesOf(modulePacks.get(), pack), id -> preparing(hosted.getIfAvailable(), id))));
        reloader.onChange(packs::sync);
        packs.sync(com.ash.drishtiplatform.framework.engine.source.SourceRegistry.SYSTEM);
        service.modules().sync(com.ash.drishtiplatform.framework.engine.source.SourceRegistry.SYSTEM);
        PackAccess access = ctx.getBean(PackAccess.class);
        access.lifecycles(packs);
        access.reconcile(access.installed(), com.ash.drishtiplatform.framework.engine.source.SourceRegistry.SYSTEM);   // the stored switches hold across a restart (pre-gate S17)
        ctx.getBeanProvider(com.ash.drishtiplatform.framework.identity.SwitchLedger.class).ifAvailable(l -> l.onChange(moved -> {
            List<String> switched = moved.stream().filter(x -> com.ash.drishtiplatform.framework.identity.SwitchLedger.PACK.equals(x.scope()))
                    .map(com.ash.drishtiplatform.framework.identity.SwitchLedger.Entry::name).distinct().toList();
            if (!switched.isEmpty()) {
                access.reconcile(switched, "switch-sync");      // a pack switched on another node: suspended or resumed here too
            }
        }));
        ctx.getBeanProvider(DigestService.class).ifAvailable(d -> {
            d.service(LifecycleService.SERVICE, service::wire);
            service.onTransition(x -> d.announce());          // a suspend is seen by the peers within a gossip round
        });
        ctx.getBeanProvider(MeterRegistry.class).ifAvailable(m -> {
            LifecycleMetrics metrics = new LifecycleMetrics(m, service);
            metrics.refresh();
            service.onTransition(x -> metrics.refresh());
        });
        service.onTransition(x -> ctx.publishEvent(x));        // the kernel's events: lifecycle listeners in modules hear it
    }

    /** The packs each module brings, as the resolution found them (origin {@code module:<id>}). */
    static Map<String, List<String>> modulePacks(Environment env) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        com.ash.drishtiplatform.framework.packs.PackPaths.resolve(env).packs().packs().forEach((name, at) -> {
            String origin = at.origin();
            if (origin.startsWith("module:")) {
                out.computeIfAbsent(origin.substring("module:".length()), k -> new ArrayList<>()).add(name);
            }
        });
        return out;
    }

    /** The connectors a module brings: those its packs name that no pack outside the module names. */
    static Map<String, List<String>> moduleConnectors(Map<String, List<String>> packsOf, PackRegistry registry) {
        Map<String, String> moduleOf = new LinkedHashMap<>();
        packsOf.forEach((m, list) -> list.forEach(p -> moduleOf.put(p, m)));
        Map<String, Set<String>> byConnector = new LinkedHashMap<>();
        for (Pack p : registry.packs()) {
            String m = moduleOf.getOrDefault(p.name(), "");
            p.connectorRefs().forEach(c -> byConnector.computeIfAbsent(c, k -> new LinkedHashSet<>()).add(m));
        }
        Map<String, List<String>> out = new LinkedHashMap<>();
        byConnector.forEach((c, owners) -> {
            if (owners.size() == 1 && !owners.iterator().next().isEmpty()) {
                out.computeIfAbsent(owners.iterator().next(), k -> new ArrayList<>()).add(c);
            }
        });
        return out;
    }

    /** The modules whose packs include {@code pack}. */
    static Set<String> modulesOf(Map<String, List<String>> packsOf, String pack) {
        Set<String> out = new LinkedHashSet<>();
        packsOf.forEach((module, list) -> {
            if (list.contains(pack)) {
                out.add(module);
            }
        });
        return out;
    }

    /** A hosted engine's dates still preparing, in words; empty when ready (or not hosted here). A field read of the engine host. */
    static java.util.Optional<String> preparing(com.ash.drishtiplatform.framework.enginehost.EngineHost host, String id) {
        if (host == null) {
            return java.util.Optional.empty();
        }
        return host.engine(id).flatMap(h -> {
            List<Map<String, String>> now = h.preparingNow();
            return now.isEmpty() ? java.util.Optional.<String>empty()
                    : java.util.Optional.of(String.join(", ", now.stream().map(m -> m.get("snapshot") + " (" + m.get("stage") + ")").toList()));
        });
    }

    /**
     * An engine's health for a pack that uses it: a hosted engine's verdict from the board (the engine host's last poll); else a compute
     * engine's from the engine registry's state (running is UP, starting DEGRADED, suspended SUSPENDED, anything else DOWN with its word).
     */
    static Health engineHealth(EngineLifecycles hostedEngines, com.ash.drishtiplatform.framework.enginehost.EngineHost host, EngineRegistry r, String id) {
        Instant now = Instant.now();
        if (host != null && host.engine(id).isPresent()) {
            return hostedEngines.health(id);
        }
        if (r == null || !r.known(id)) {
            return Health.down(now, "not installed");
        }
        EngineRegistry.State s = r.state(id);
        String why = s.word() + (r.reason(id).isEmpty() ? "" : ": " + r.reason(id));
        if ("SUSPENDED".equals(s.name())) {
            return Health.suspended(now, why);   // the engine specification's suspend (section 7.1)
        }
        return switch (s) {
            case RUNNING -> Health.up(now);
            case STARTING -> Health.degraded(now, why);
            default -> Health.down(now, why);
        };
    }
}
