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
     * The modules as this server started: which were loaded (a switch changed since takes effect at the next start), and the {@code .dmod}
     * packages the module node holds now ({@code live}: a package deployed after the start is loaded without one). Read against the module
     * snapshot of the call (i9f MM05b): a module of the start that a swap took out of the snapshot is not loaded any more.
     *
     * @param atStart  id → whether it was loaded at this start
     * @param live     whether the module node holds the module's package loaded now
     * @param version  the snapshot version of the start (0: no snapshot; nothing is taken out)
     * @param homeIds  the ids of the start's snapshot (a module of the start that is not among them, a built-in one, is never taken out)
     */
    public record Started(Map<String, Boolean> atStart, java.util.function.Predicate<String> live, long version, java.util.Set<String> homeIds) {

        public Started {
            atStart = Map.copyOf(atStart);
            live = live == null ? id -> false : live;
            homeIds = homeIds == null ? java.util.Set.of() : java.util.Set.copyOf(homeIds);
        }

        public Started(Map<String, Boolean> loaded, java.util.function.Predicate<String> live) {
            this(loaded, live, 0, null);
        }

        public Started(Map<String, Boolean> loaded) {
            this(loaded, null);
        }

        /** True when the module's code was loaded at this start and is still in the module snapshot, or its package is loaded on this node now. */
        public boolean loaded(String id) {
            return live.test(id) || Boolean.TRUE.equals(atStart.get(id)) && present(id, com.ash.drishti.api.resolution.ModuleHomes.snapshot().orElse(null));
        }

        /** id → loaded at this start and still in the module snapshot now (one snapshot for the whole map). */
        public Map<String, Boolean> loaded() {
            com.ash.drishti.api.resolution.ModuleHomes.Snapshot s = com.ash.drishti.api.resolution.ModuleHomes.snapshot().orElse(null);
            Map<String, Boolean> out = new LinkedHashMap<>();
            atStart.forEach((id, on) -> out.put(id, on && present(id, s)));
            return java.util.Collections.unmodifiableMap(out);
        }

        private boolean present(String id, com.ash.drishti.api.resolution.ModuleHomes.Snapshot s) {
            return s == null || version == 0 || s.version() == version || !homeIds.contains(id) || s.homes().home(id).isPresent();
        }
    }

    @Bean
    public AccessRegistry accessRegistry(Environment env) {
        EmbeddedAccessRegistry r = Modules.of(env);
        r.entitlementDefault(() -> env.getProperty("drishti.modules.entitlement.default"));       // a module with no role row: open or closed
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
        com.ash.drishti.api.resolution.ModuleHomes.Snapshot s = com.ash.drishti.api.resolution.ModuleHomes.snapshot().orElse(null);
        return new Started(m, id -> {
            com.ash.drishti.server.modules.ModuleNode n = node.getIfAvailable();
            return n != null && n.runtime() != null && n.runtime().loaded(id).isPresent();
        }, s == null ? 0 : s.version(), s == null ? null : s.homes().homes().keySet());
    }

    /**
     * The registry follows the module snapshot (i9f MM05b): after each swap it reads the modules again (its manifests come from the homes of
     * the snapshot), so a module swapped in or out is known or forgotten at once; one listener, removed with the context.
     */
    @Bean
    public org.springframework.beans.factory.DisposableBean moduleSnapshotRegistry(AccessRegistry registry) {
        AutoCloseable l = com.ash.drishti.api.resolution.ModuleHomes.listen("access-registry", (before, after) -> {
            if (registry instanceof com.ash.drishti.registry.EmbeddedAccessRegistry r) {
                r.refresh();
            }
        });
        return l::close;
    }

    /**
     * Once every bean exists: the registry learns which modules this server loaded (the gate's own answer), so a person is entitled only to
     * modules that are here. Before this every module counts as loaded; a module loaded or unloaded later calls {@code refresh()}.
     */
    @Bean
    public org.springframework.beans.factory.SmartInitializingSingleton moduleEntitlementLoaded(AccessRegistry registry, Started started) {
        return () -> registry.loaded(started::loaded);
    }

    /** Just before the engine gate (4), after the caller is known: a module that is not loaded here says so, before its engines are asked. */
    @Bean
    public FilterRegistrationBean<ModuleGateFilter> moduleGateFilter(AccessRegistry registry, Started started, ObjectProvider<ModuleNode> node,
            com.ash.drishti.server.security.Entitlements entitlements, ObjectProvider<com.ash.drishti.identity.AuditLog> audit) {
        FilterRegistrationBean<ModuleGateFilter> r = new FilterRegistrationBean<>(new ModuleGateFilter(registry, started::loaded, () -> {
            ModuleNode n = node.getIfAvailable();
            return n == null ? null : n.guard();
        }, entitlements::subject, audit::getIfAvailable));
        r.addUrlPatterns("/api/*");
        r.setOrder(3);
        return r;
    }
}
