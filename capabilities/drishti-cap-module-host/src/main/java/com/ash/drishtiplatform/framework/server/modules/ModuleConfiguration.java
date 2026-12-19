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
package com.ash.drishtiplatform.framework.server.modules;

import com.ash.drishtiplatform.framework.packs.Modules;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.EmbeddedAccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleState;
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
        r.documentedModules(ModuleConfiguration::documented);           // a module a set document installs, with no role row: administrators only
        r.requiredModules(new RequiredModules(env, r)::ids);             // a module the application requires: entitled for everyone
        r.refresh();                                                  // the context's settings are all there now
        r.watch(Duration.ofSeconds(env.getProperty("drishti.modules.watch-seconds", Integer.class, 5)));
        r.warnings().forEach(w -> LOG.warn("access model: {}", w));
        LOG.info("modules: {} ({}; licence: {})", r.modules().stream().map(s -> s.id() + (s.on() ? " on" : " off: " + s.reason())).toList(),
                r.describe(), r.licence().source());
        return r;
    }

    /**
     * The Rachana library names the installed modules list ({@code module.yaml libraries:}): the union over every INSTALLED module, switched
     * on or off, so only an install or a removal changes it. Rachana resolves these libraries (one writer, {@code RachanaConfiguration}); who sees
     * one is decided per request ({@code GenUiVisibility}).
     */
    @Bean
    public com.ash.drishtiplatform.framework.rachana.ModuleLibraryNames moduleLibraryNames(AccessRegistry registry) {
        return new com.ash.drishtiplatform.framework.rachana.ModuleLibraryNames() {
            @Override
            public java.util.Collection<String> names() {
                java.util.Set<String> out = new java.util.TreeSet<>();
                for (ModuleState s : registry.modules()) {
                    if (s.installed()) {
                        registry.manifest(s.id()).ifPresent(m -> out.addAll(m.libraries()));
                    }
                }
                return java.util.List.copyOf(out);
            }

            @Override
            public AutoCloseable onChange(Runnable r) {
                return registry.onChange(r);
            }
        };
    }

    /** The module set's store over the cluster's override store (scope module); none on a server with no override store (a test that makes its own). */
    @Bean
    public com.ash.drishtiplatform.framework.module.runtime.ModuleSetStore moduleSetStore(ObjectProvider<com.ash.drishtiplatform.framework.identity.OverrideStore> overrides) {
        com.ash.drishtiplatform.framework.identity.OverrideStore o = overrides.getIfAvailable();
        return o == null ? null : new com.ash.drishtiplatform.framework.module.runtime.ModuleSetStore(new OverrideModuleLedger(o));
    }

    /** Per-person module activation (MM11): the effective set, the person's document, the audit and the event. */
    @Bean
    public ModuleActivation moduleActivation(AccessRegistry registry, com.ash.drishtiplatform.framework.identity.PreferenceStore store, Environment env,
            com.ash.drishtiplatform.framework.server.security.Entitlements entitlements, com.ash.drishtiplatform.framework.identity.AuditLog audit,
            org.springframework.context.ApplicationEventPublisher events) {
        return new ModuleActivation(registry, store, env, entitlements, audit, events);
    }

    /** {@code /actuator/health}'s {@code moduleSettings}: the settings of required modules that are ignored, in words. */
    @Bean
    public ModuleSettingsHealth moduleSettingsHealthIndicator(ModuleActivation activation) {
        return new ModuleSettingsHealth(activation);
    }

    /** The module switches from the server's switch ledger, live (decision S1); none on a server with no ledger (a test that makes its own). */
    @Bean(destroyMethod = "close")
    public ModuleSwitchLedger moduleSwitchLedger(Environment env, ObjectProvider<com.ash.drishtiplatform.framework.identity.SwitchLedger> ledger,
            ObjectProvider<com.ash.drishtiplatform.framework.identity.AuditLog> audit) {
        com.ash.drishtiplatform.framework.identity.SwitchLedger l = ledger.getIfAvailable();
        return l == null ? null : new ModuleSwitchLedger(Modules.of(env), l, audit.getIfAvailable());
    }

    /** Whether a module is loaded here: the answer a Run now of a module's feed refresh needs. */
    @Bean
    public com.ash.drishtiplatform.framework.server.feeds.ModuleFeedRefresh.ModuleOn moduleFeedModuleOn(ObjectProvider<ModuleNode> node) {
        return module -> {
            ModuleNode n = node.getIfAvailable();
            return n == null || n.runtime() == null || n.runtime().loaded(module).isPresent();
        };
    }

    @Bean
    public Started modulesStarted(AccessRegistry registry, ObjectProvider<com.ash.drishtiplatform.framework.server.modules.ModuleNode> node) {
        Map<String, Boolean> m = new LinkedHashMap<>();
        for (ModuleState s : registry.modules()) {
            m.put(s.id(), s.on());
        }
        return new Started(m, id -> registry.module(id).isPresent(), id -> {
            com.ash.drishtiplatform.framework.server.modules.ModuleNode n = node.getIfAvailable();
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
            org.springframework.core.env.ConfigurableEnvironment env, ObjectProvider<com.ash.drishtiplatform.framework.server.lifecycle.PackReloader> packs,
            ObjectProvider<com.ash.drishtiplatform.framework.enginehost.EngineHost> engines) {
        Duration bound = Duration.ofSeconds(env.getProperty(ModuleSets.NOTIFY_SETTING, Long.class, 30L));
        java.util.List<AutoCloseable> held = new java.util.ArrayList<>();
        held.add(com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.listen("access-registry", (before, after) -> {
            if (registry instanceof com.ash.drishtiplatform.framework.registry.EmbeddedAccessRegistry r) {
                r.refresh();
            }
        }));
        held.add(com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.listen("module-settings",
                (before, after) -> com.ash.drishtiplatform.framework.packs.module.ModuleSettingsEnvironmentPostProcessor.follow(env)));
        held.add(com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.listen("engine-files",
                (before, after) -> com.ash.drishtiplatform.framework.packs.EngineFileSources.apply(env, com.ash.drishtiplatform.framework.packs.PackPaths.resolution(env))));
        held.add(com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.listen("packs", (before, after) -> packs.ifAvailable(p -> {
            var r = p.modulesChanged(com.ash.drishtiplatform.framework.engine.source.SourceRegistry.SYSTEM, bound);
            if (r.changed()) {
                LOG.info("modules changed: packs loaded {}, unloaded {}", r.loaded(), r.unloaded());
            }
        })));
        held.add(com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.listen("engine-host", (before, after) -> engines.ifAvailable(h -> {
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
            com.ash.drishtiplatform.framework.common.Scope scope) {
        return () -> followers.orderedStream().forEach(f -> {
            AutoCloseable c = com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.listen(f.name(), (before, after) -> f.modulesChanged());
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
            ObjectProvider<com.ash.drishtiplatform.framework.module.runtime.ModuleSetStore> store, ModuleTraffic traffic,
            ObjectProvider<com.ash.drishtiplatform.framework.enginehost.EngineHost> engines, ObjectProvider<ModuleAccessRows> access,
            ObjectProvider<ModuleEvents> events) {
        return new ModuleSets(env, node::getIfAvailable, store::getIfAvailable, traffic, engines::getIfAvailable, access::getIfAvailable,
                events::getIfAvailable);
    }

    /** The modules a set document names (and a snapshot installs) now: the registry's fail-closed rule reads them. */
    static java.util.Set<String> documented() {
        return com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.snapshot().flatMap(com.ash.drishtiplatform.framework.module.runtime.ModuleSnapshots::set).map(set -> {
            java.util.Set<String> ids = new java.util.TreeSet<>();
            java.util.List<String> all = new java.util.ArrayList<>(set.installed());
            set.available().forEach(o -> all.add(o.id()));
            for (String id : all) {
                set.document(id).filter(d -> d.state() != com.ash.drishtiplatform.framework.module.runtime.ModuleSetDocument.State.LEAVING).ifPresent(d -> ids.add(id));
            }
            return (java.util.Set<String>) ids;
        }).orElse(java.util.Set.of());
    }

    /** The one writer of module access rows (MK-G10): Admin's Access tab and a hot add's entitlement, with one role check, closure and audit. */
    @Bean
    public ModuleAccessRows moduleAccessRows(AccessRegistry registry, ObjectProvider<com.ash.drishtiplatform.framework.identity.SwitchLedger> ledger,
            ObjectProvider<com.ash.drishtiplatform.framework.identity.AuditLog> audit, ObjectProvider<com.ash.drishtiplatform.framework.server.security.RoleCatalog> roles,
            org.springframework.context.ApplicationEventPublisher events, Environment env) {
        return new ModuleAccessRows(registry, ledger::getIfAvailable, audit.getIfAvailable(), roles::getIfAvailable, () -> events)
                .required(new RequiredModules(env, registry))
                .entitlementDefault(() -> env.getProperty("drishti.modules.entitlement.default"));
    }

    /** Health's module set row: the last add or remove, readers that were late, refusals, leaks and the packages available to add. */
    @Bean
    public com.ash.drishtiplatform.api.kernel.health.HealthFigures moduleSetHealth(ModuleSets sets) {
        return new com.ash.drishtiplatform.api.kernel.health.HealthFigures() {
            @Override
            public String key() {
                return "moduleSet";
            }

            @Override
            public Object value() {
                return sets.figures();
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
            com.ash.drishtiplatform.framework.server.security.Entitlements entitlements, ObjectProvider<com.ash.drishtiplatform.framework.identity.AuditLog> audit, ModuleTraffic traffic,
            org.springframework.context.ApplicationContext ctx) {
        FilterRegistrationBean<ModuleGateFilter> r = new FilterRegistrationBean<>(new ModuleGateFilter(registry, started::loaded, () -> {
            ModuleNode n = node.getIfAvailable();
            return n == null ? null : n.guard();
        }, entitlements::subject, audit::getIfAvailable, traffic, req -> kernelAnswers(ctx, req), ModuleConfiguration::offeredPrefixes));
        r.addUrlPatterns("/api/*");
        r.setOrder(3);
        return r;
    }

    /**
     * Whether a handler of the kernel's request mapping answers the request (a controller of the kernel or of a loaded module; the
     * static-resource fallback is another mapping, so a path nobody answers is not "answered"). A path that matches on another method
     * (405) is answered too: something is mapped there.
     */
    static boolean kernelAnswers(org.springframework.context.ApplicationContext ctx, jakarta.servlet.http.HttpServletRequest req) {
        org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping m;
        try {
            m = ctx.getBean("requestMappingHandlerMapping", org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping.class);
        } catch (org.springframework.beans.BeansException e) {
            return false;
        }
        boolean parsed = org.springframework.web.util.ServletRequestPathUtils.hasParsedRequestPath(req);
        try {
            if (!parsed) {
                org.springframework.web.util.ServletRequestPathUtils.parseAndCache(req);
            }
            return m.getHandler(req) != null;
        } catch (Exception e) {
            return true;
        } finally {
            if (!parsed) {
                org.springframework.web.util.ServletRequestPathUtils.clearParsedRequestPath(req);
            }
        }
    }

    /** {@code /api/v1/<prefix>} to the module id, for the packages the module folders offer that are not installed (their manifests' {@code api.prefix}). */
    static Map<String, String> offeredPrefixes() {
        Map<String, String> out = new LinkedHashMap<>();
        com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.snapshot()
                .flatMap(com.ash.drishtiplatform.framework.module.runtime.ModuleSnapshots::set)
                .ifPresent(set -> set.available().stream().filter(o -> !o.apiPrefix().isEmpty()).forEach(o -> out.putIfAbsent(o.apiPrefix(), o.id())));
        return out;
    }
}
