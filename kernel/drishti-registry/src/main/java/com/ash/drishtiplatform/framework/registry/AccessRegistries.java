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
package com.ash.drishtiplatform.framework.registry;

import java.time.Clock;
import java.util.function.Function;

/**
 * Makes the registry from a server's settings, so the server's wiring never names the store: {@code drishti.modules.dir} (default
 * {@code <config>/modules}), {@code drishti.access.dir} (default {@code <config>/access}), each absolute (com.ash.drishtiplatform.framework.common.support.Roots) and each module's {@code drishti.modules.<id>.enabled}
 * (set on the command line or in the environment, {@code DRISHTI_MODULES_<ID>_ENABLED}: it wins over the site's file).
 */
public final class AccessRegistries {

    private AccessRegistries() {
    }

    /**
     * The embedded registry over the YAML store, from the server's settings.
     *
     * @param property a setting of the server, resolved (null when not set)
     * @param loader   where the modules' shipped manifests are looked for (the server's class loader)
     */
    public static EmbeddedAccessRegistry embedded(Function<String, String> property, ClassLoader loader) {
        String modules = orDefault(property.apply("drishti.modules.dir"), com.ash.drishtiplatform.framework.common.support.Roots.site("modules"));
        String access = orDefault(property.apply("drishti.access.dir"), com.ash.drishtiplatform.framework.common.support.Roots.site("access"));
        Function<String, Boolean> overrides = id -> com.ash.drishtiplatform.framework.common.resolution.ModuleSwitches.setting(property, id);
        // the module snapshot (the launch publishes it, a swap replaces it), asked at every read: each module's manifest is read from its folder
        return new EmbeddedAccessRegistry(new YamlAccessStore(com.ash.drishtiplatform.framework.common.support.Roots.anchored(com.ash.drishtiplatform.framework.common.support.Roots.config("modules")), com.ash.drishtiplatform.framework.common.support.Roots.anchored(modules), com.ash.drishtiplatform.framework.common.support.Roots.anchored(access), loader,
                () -> com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.of(property).orElse(null)), overrides, Clock.systemUTC());
    }

    private static final java.util.Map<Object, EmbeddedAccessRegistry> SHARED = new java.util.WeakHashMap<>();

    /**
     * The one registry of a server, shared by everything that asks before the server's beans exist (the packs' start, the connector
     * plugins' discovery, the modules' conditions) and by the server's {@code AccessRegistry} bean: made the first time the key (the
     * server's environment) asks, held as long as the key lives.
     */
    public static synchronized EmbeddedAccessRegistry shared(Object key, Function<String, String> property, ClassLoader loader) {
        return SHARED.computeIfAbsent(key, k -> embedded(property, loader));
    }

    /** Forgets a registry that closed with its server, so the shared map keeps nothing of a closed context (its value reaches its key). */
    static synchronized void release(EmbeddedAccessRegistry registry) {
        SHARED.values().removeIf(r -> r == registry);
    }

    private static String orDefault(String v, String d) {
        return v == null || v.isBlank() ? d : v.strip();
    }
}
