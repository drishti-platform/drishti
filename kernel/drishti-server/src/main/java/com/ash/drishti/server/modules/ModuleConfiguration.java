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
package com.ash.drishti.server.modules;

import com.ash.drishti.packs.Modules;
import com.ash.drishti.registry.AccessRegistry;
import com.ash.drishti.registry.EmbeddedAccessRegistry;
import com.ash.drishti.registry.ModuleState;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The access registry in the server (docs/architecture/KERNEL_AND_MODULES.md): the one {@link AccessRegistry} (the environment's, the same the
 * packs' start and the modules' conditions asked), watched for changes; which modules were loaded at this start; and the gate that answers a module's API with {@code 404 DRS-1025} when it is off.
 */
@Configuration
public class ModuleConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(ModuleConfiguration.class);

    /**
     * Whether a module is loaded here, for the gate and the registry: the module node answers for every module it manages (its runtime, live:
     * loaded, failed or placed on another node; i9f MM06 adds and removes them while the server runs); a module it does not manage (a built-in
     * one, a source folder not loaded as code) is as the start's switch said (a switch changed since takes effect at the next start) while the
     * registry still knows it.
     *
     * @param atStart   id → whether it was on at this start
     * @param installed whether the registry knows the module now (a module removed from the set is not)
     * @param node      the module node's answer for a module it manages ({@link ModuleNode#serving}); empty for one it does not
     */
    public record Started(Map<String, Boolean> atStart, java.util.function.Predicate<String> installed,
            java.util.function.Function<String, java.util.Optional<Boolean>> node) {

        public Started {
            atStart = Map.copyOf(atStart);
            installed = installed == null ? id -> true : installed;
            node = node == null ? id -> java.util.Optional.empty() : node;
        }

        public Started(Map<String, Boolean> loaded) {
            this(loaded, null, null);
        }

        /** True when the module is served here now. */
        public boolean loaded(String id) {
            return node.apply(id).orElseGet(() -> Boolean.TRUE.equals(atStart.get(id)) && installed.test(id));
        }

        /** id → served here now, for every module of the start the registry still knows and every module the node manages. */
        public Map<String, Boolean> loaded(java.util.Collection<String> managed) {
            Map<String, Boolean> out = new LinkedHashMap<>();
            atStart.keySet().stream().filter(id -> node.apply(id).isPresent() || installed.test(id)).forEach(id -> out.put(id, loaded(id)));
            managed.forEach(id -> out.putIfAbsent(id, loaded(id)));
            return java.util.Collections.unmodifiableMap(out);
        }

        /** As {@link #loaded(java.util.Collection)} with no module of a node. */
        public Map<String, Boolean> loaded() {
            return loaded(java.util.List.of());
        }
    }

    @Bean
    public AccessRegistry accessRegistry(Environment env) {
        EmbeddedAccessRegistry r = Modules.of(env);
        r.entitlementDefault(() -> env.getProperty("drishti.modules.entitlement.default"));       // a module with no role row: open or closed
        r.documentedModules(ModuleConfiguration::documented);           // i9f MM07: one a set document installs, with no role row: administrators only
        r.refresh();                                                  // the context's settings are all there now
        r.watch(Duration.ofSeconds(env.getProperty("drishti.modules.watch-seconds", Integer.class, 5)));
        r.warnings().forEach(w -> LOG.warn("access model: {}", w));
        LOG.info("modules: {} ({}; licence: {})", r.modules().stream().map(s -> s.id() + (s.on() ? " on" : " off: " + s.reason())).toList(),
                r.describe(), r.licence().source());
        return r;
    }

    /** The module set's store over the cluster's override store (scope module); none on a server with no override store (a test that makes its own). */
    @Bean
    public com.ash.drishti.module.runtime.ModuleSetStore moduleSetStore(ObjectProvider<com.ash.drishti.identity.OverrideStore> overrides) {
        com.ash.drishti.identity.OverrideStore o = overrides.getIfAvailable();
        return o == null ? null : new com.ash.drishti.module.runtime.ModuleSetStore(new OverrideModuleLedger(o));
    }

    /** Per-person module activation (MM11): the effective set, the person's document, the audit and the event. */
    @Bean
    public ModuleActivation moduleActivation(AccessRegistry registry, com.ash.drishti.identity.PreferenceStore store, Environment env,
            com.ash.drishti.server.security.Entitlements entitlements, com.ash.drishti.identity.AuditLog audit,
            org.springframework.context.ApplicationEventPublisher events) {
        return new ModuleActivation(registry, store, env, entitlements, audit, events);
    }

    /** The module switches from the server's switch ledger, live (decision S1); none on a server with no ledger (a test that makes its own). */
    @Bean(destroyMethod = "close")
    public ModuleSwitchLedger moduleSwitchLedger(Environment env, ObjectProvider<com.ash.drishti.identity.SwitchLedger> ledger,
            ObjectProvider<com.ash.drishti.identity.AuditLog> audit) {
        com.ash.drishti.identity.SwitchLedger l = ledger.getIfAvailable();
        return l == null ? null : new ModuleSwitchLedger(Modules.of(env), l, audit.getIfAvailable());
    }

    @Bean
    public Started modulesStarted(AccessRegistry registry, ObjectProvider<com.ash.drishti.server.modules.ModuleNode> node) {
        Map<String, Boolean> m = new LinkedHashMap<>();
        for (ModuleState s : registry.modules()) {
            m.put(s.id(), s.on());
        }
        return new Started(m, id -> registry.module(id).isPresent(), id -> {
            com.ash.drishti.server.modules.ModuleNode n = node.getIfAvailable();
            return n == null ? java.util.Optional.empty() : n.serving(id);
        });
    }

    /**
     * The readers that keep state derived from the module set follow each swap of the snapshot (i9f MM05b, MM06; KERNEL_AND_MODULES.md 4.2
     * and 18.1), each a named listener, in this order (each guarded: one that fails is named in the swap's answer and the others still run):
     * the access registry reads the modules again; the module settings' list; the engine files of the modules' (added ones join the
     * environment, a removed one's values stay for a later add); the packs (an added module's load, a removed one's unload, through the pack
     * reloader); the engines hosted for the module engine files; then, once every singleton exists, each {@link ModuleSetFollower} of a
     * capability above the module host (the BI folders, the live tables), in order. All removed with the context.
     */
    @Bean
    public org.springframework.beans.factory.DisposableBean moduleSnapshotRegistry(AccessRegistry registry,
            org.springframework.core.env.ConfigurableEnvironment env, ObjectProvider<com.ash.drishti.server.lifecycle.PackReloader> packs,
            ObjectProvider<com.ash.drishti.enginehost.EngineHost> engines) {
        Duration bound = Duration.ofSeconds(env.getProperty(ModuleSets.NOTIFY_SETTING, Long.class, 30L));
        java.util.List<AutoCloseable> held = new java.util.ArrayList<>();
        held.add(com.ash.drishti.api.resolution.ModuleHomes.listen("access-registry", (before, after) -> {
            if (registry instanceof com.ash.drishti.registry.EmbeddedAccessRegistry r) {
                r.refresh();
            }
        }));
        held.add(com.ash.drishti.api.resolution.ModuleHomes.listen("module-settings",
                (before, after) -> com.ash.drishti.packs.module.ModuleSettingsEnvironmentPostProcessor.follow(env)));
        held.add(com.ash.drishti.api.resolution.ModuleHomes.listen("engine-files",
                (before, after) -> com.ash.drishti.packs.EngineFileSources.apply(env, com.ash.drishti.packs.PackPaths.resolution(env))));
        held.add(com.ash.drishti.api.resolution.ModuleHomes.listen("packs", (before, after) -> packs.ifAvailable(p -> {
            var r = p.modulesChanged(com.ash.drishti.engine.source.SourceRegistry.SYSTEM, bound);
            if (r.changed()) {
                LOG.info("modules changed: packs loaded {}, unloaded {}", r.loaded(), r.unloaded());
            }
        })));
        held.add(com.ash.drishti.api.resolution.ModuleHomes.listen("engine-host", (before, after) -> engines.ifAvailable(h -> {
            try {
                h.filesChanged(bound);
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        })));
        return () -> {
            for (AutoCloseable c : held) {
                c.close();
            }
        };
    }

    /** The followers of the capabilities above the module host, registered after the host's own once every singleton exists. */
    @Bean
    public org.springframework.beans.factory.SmartInitializingSingleton moduleSetFollowers(ObjectProvider<ModuleSetFollower> followers,
            com.ash.drishti.common.Scope scope) {
        return () -> followers.orderedStream().forEach(f -> {
            AutoCloseable c = com.ash.drishti.api.resolution.ModuleHomes.listen(f.name(), (before, after) -> f.modulesChanged());
            scope.hold(() -> {
                try {
                    c.close();
                } catch (Exception e) {
                    LOG.debug("closing the follower {}: {}", f.name(), e.toString());
                }
            });
        });
    }

    /**
     * Once every bean exists: the registry learns which modules this server loaded (the gate's own answer), so a person is entitled only to
     * modules that are here. Before this every module counts as loaded; a module loaded or unloaded later calls {@code refresh()}.
     */
    @Bean
    public org.springframework.beans.factory.SmartInitializingSingleton moduleEntitlementLoaded(AccessRegistry registry, Started started,
            ObjectProvider<ModuleNode> node) {
        return () -> {
            registry.loaded(started::loaded);
            node.ifAvailable(n -> n.onApplied(() -> {                     // a module loaded or unloaded at run time (i9f MM06): read again
                if (registry instanceof EmbeddedAccessRegistry r) {
                    r.refresh();
                }
            }));
        };
    }

    /**
     * The module set service of this node (i9f MM06): adds and removes a module while the server runs; the one caller of the module snapshot's
     * swap. The coordinator ({@code ModuleSetCoordinator}) checks, audits and asks it.
     */
    @Bean
    public ModuleSets moduleSets(org.springframework.core.env.ConfigurableEnvironment env, ObjectProvider<ModuleNode> node,
            ObjectProvider<com.ash.drishti.module.runtime.ModuleSetStore> store, ModuleTraffic traffic,
            ObjectProvider<com.ash.drishti.enginehost.EngineHost> engines, ObjectProvider<ModuleAccessRows> access,
            ObjectProvider<ModuleRollout> rollout) {
        return new ModuleSets(env, node::getIfAvailable, store::getIfAvailable, traffic, engines::getIfAvailable, access::getIfAvailable,
                rollout::getIfAvailable);
    }

    /** The modules a set document names (staged or active) in the snapshot now: the registry's fail-closed rule reads them. */
    static java.util.Set<String> documented() {
        return com.ash.drishti.api.resolution.ModuleHomes.snapshot().flatMap(com.ash.drishti.module.runtime.ModuleSnapshots::set).map(set -> {
            java.util.Set<String> ids = new java.util.TreeSet<>();
            java.util.List<String> all = new java.util.ArrayList<>(set.installed());
            set.available().forEach(o -> all.add(o.id()));
            for (String id : all) {
                set.document(id).filter(d -> d.state() != com.ash.drishti.module.runtime.ModuleSetDocument.State.LEAVING).ifPresent(d -> ids.add(id));
            }
            return (java.util.Set<String>) ids;
        }).orElse(java.util.Set.of());
    }

    /**
     * The cluster side of the module set (i9f MM07): follows the set documents the override store replicates. The store tells it of every
     * change of scope {@code module} (its own writes included, harmlessly); its pass never runs on the telling thread.
     */
    @Bean(destroyMethod = "close")
    public ModuleRollout moduleRollout(org.springframework.core.env.ConfigurableEnvironment env, ObjectProvider<ModuleSets> sets,
            ObjectProvider<com.ash.drishti.module.runtime.ModuleSetStore> store, ObjectProvider<com.ash.drishti.server.net.NetService> net,
            ObjectProvider<com.ash.drishti.server.net.DigestService> digests, ObjectProvider<ModuleEvents> events,
            ObjectProvider<com.ash.drishti.identity.AuditLog> audit, ObjectProvider<com.ash.drishti.identity.OverrideStore> overrides) {
        ModuleRollout r = new ModuleRollout(env, new ModuleRollout.Wiring(sets::getIfAvailable, store::getIfAvailable, net::getIfAvailable,
                digests::getIfAvailable, events::getIfAvailable, audit::getIfAvailable, () -> {
                    com.ash.drishti.packs.ModuleSetPlan.Plan plan = com.ash.drishti.packs.ModuleSetPlan.plan(env);
                    if (plan == null) {
                        return java.util.List.of();
                    }
                    java.util.List<java.nio.file.Path> f = new java.util.ArrayList<>(plan.homes());
                    if (plan.added() != null) {
                        f.add(plan.added());
                    }
                    return f;
                }));
        com.ash.drishti.identity.OverrideStore o = overrides.getIfAvailable();
        if (o != null) {
            o.onChange(docs -> {
                if (docs.stream().anyMatch(d -> com.ash.drishti.identity.OverrideStore.MODULE.equals(d.scope()))) {
                    r.changed();
                }
            });
        }
        return r;
    }

    /** The one writer of module access rows (MK-G10): Admin's Access tab and a hot add's entitlement, with one role check, closure and audit. */
    @Bean
    public ModuleAccessRows moduleAccessRows(AccessRegistry registry, ObjectProvider<com.ash.drishti.identity.SwitchLedger> ledger,
            ObjectProvider<com.ash.drishti.identity.AuditLog> audit, ObjectProvider<com.ash.drishti.server.security.RoleCatalog> roles,
            org.springframework.context.ApplicationEventPublisher events, Environment env) {
        return new ModuleAccessRows(registry, ledger::getIfAvailable, audit.getIfAvailable(), roles::getIfAvailable, () -> events)
                .entitlementDefault(() -> env.getProperty("drishti.modules.entitlement.default"));
    }

    /** Health's module set row: the last add or remove, readers that were late, refusals, leaks and the packages available to add. */
    @Bean
    public com.ash.drishti.kernel.api.health.HealthFigures moduleSetHealth(ModuleSets sets, ObjectProvider<ModuleRollout> rollout) {
        return new com.ash.drishti.kernel.api.health.HealthFigures() {
            @Override
            public String key() {
                return "moduleSet";
            }

            @Override
            public Object value() {
                java.util.Map<String, Object> m = new java.util.LinkedHashMap<>(sets.figures());
                ModuleRollout r = rollout.getIfAvailable();
                if (r != null) {
                    m.put("follow", r.figures());                         // i9f MM07: level, the rows, what the last pass applied, why behind
                }
                return m;
            }
        };
    }

    /** The requests inside each module's API and the gate a remove closes (i9f MM06). */
    @Bean
    public ModuleTraffic moduleTraffic() {
        return new ModuleTraffic();
    }

    /** Just before the engine gate (4), after the caller is known: a module that is not loaded here says so, before its engines are asked. */
    @Bean
    public FilterRegistrationBean<ModuleGateFilter> moduleGateFilter(AccessRegistry registry, Started started, ObjectProvider<ModuleNode> node,
            com.ash.drishti.server.security.Entitlements entitlements, ObjectProvider<com.ash.drishti.identity.AuditLog> audit, ModuleTraffic traffic) {
        FilterRegistrationBean<ModuleGateFilter> r = new FilterRegistrationBean<>(new ModuleGateFilter(registry, started::loaded, () -> {
            ModuleNode n = node.getIfAvailable();
            return n == null ? null : n.guard();
        }, entitlements::subject, audit::getIfAvailable, traffic));
        r.addUrlPatterns("/api/*");
        r.setOrder(3);
        return r;
    }
}
