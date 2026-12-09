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

import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.framework.module.runtime.LoadedModule;
import com.ash.drishtiplatform.framework.module.runtime.ModuleRuntime;
import com.ash.drishtiplatform.framework.server.engines.EngineCatalogue;
import com.ash.drishtiplatform.framework.server.engines.EngineRegistry;
import com.ash.drishtiplatform.framework.server.modules.ModuleNode;
import com.ash.drishtiplatform.framework.server.profile.ProductionProfile;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Production rule P18 at start (docs/admin/PRODUCTION_STANDARD.md): every loaded module's {@code compute.engines} is held against the engines
 * installed ({@link ModuleEngines}). A manifest in the old ids-only form refuses the start under every profile (there is no alias); a
 * required engine that is missing or outside its version range refuses it under production, one line per engine; an optional one is only
 * logged. It runs last of the ready listeners (the modules are loaded and the engine host has read its folder by then).
 */
@Component
class ModuleEnginesCheck {

    private static final Logger LOG = LoggerFactory.getLogger(ModuleEnginesCheck.class);

    @EventListener(ApplicationReadyEvent.class)
    @Order(Ordered.LOWEST_PRECEDENCE)
    void check(ApplicationReadyEvent event) {
        var ctx = event.getApplicationContext();
        ModuleNode node = ctx.getBeanProvider(ModuleNode.class).getIfAvailable();
        ModuleRuntime runtime = node == null ? null : node.runtime();
        if (runtime == null) {
            return;
        }
        EngineHost host = ctx.getBeanProvider(EngineHost.class).getIfAvailable();
        EngineCatalogue catalogue = ctx.getBeanProvider(EngineCatalogue.class).getIfAvailable();
        EngineRegistry registry = ctx.getBeanProvider(EngineRegistry.class).getIfAvailable();
        List<ModuleEngines.Need> needs = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        java.util.Map<String, String> moduleVersions = new java.util.HashMap<>();
        for (String id : new java.util.TreeSet<>(runtime.loadedIds())) {
            LoadedModule m = runtime.loaded(id).orElse(null);
            if (m != null) {
                ModuleEngines.Read r = ModuleEngines.read(id, m.manifest().sections());
                needs.addAll(r.needs());
                problems.addAll(r.problems());
                moduleVersions.put(id, m.manifest().version());
            }
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException(ProductionProfile.message(problems));
        }
        ModuleEngines.Result result = ModuleEngines.check(needs, n -> {
            String hosted = host == null ? null : host.engines().stream().filter(h -> h.id().equals(n.id()) && h.descriptor() != null)
                    .map(HostedEngine::descriptor).map(d -> d.version()).findFirst().orElse(null);
            if (hosted != null) {
                return hosted;
            }
            boolean inTree = catalogue != null && catalogue.get(n.id()).isPresent() || registry != null && registry.known(n.id());
            return inTree ? moduleVersions.get(n.module()) : null;     // an engine built into the server comes with its module
        }, host == null ? "lib/engines" : host.settings().libPathsText());
        result.notes().forEach(LOG::warn);
        Environment env = ctx.getEnvironment();
        if (ProductionProfile.production(env) && !result.refusals().isEmpty()) {
            throw new IllegalStateException(ProductionProfile.message(result.refusals()));
        }
        result.refusals().forEach(LOG::warn);
    }
}
