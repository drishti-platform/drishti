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

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * The settings an engine's node grants are read from (engine specification 8.6 rule 8, {@code access.grants.from}): the entries
 * {@code <from>.<role>[<node>]: <level>} bound by name exactly as a module's own settings bind them (a node id such as {@code MGMT~DESK-Y}
 * kept whole by the brackets), once per key at first use, as a module's settings are bound once at start; and whether security is on
 * ({@code drishti.security.enabled}: off, every caller sees every node).
 */
@Component
public class GrantEntries {

    private final Environment env;
    private final Map<String, Map<String, Map<String, String>>> bound = new ConcurrentHashMap<>();

    public GrantEntries(Environment env) {
        this.env = env;
    }

    /** Role to node to level under {@code from}; empty when nothing is set. */
    public Map<String, Map<String, String>> entries(String from) {
        return bound.computeIfAbsent(from, k -> Map.copyOf(Binder.get(env).bind(k, roleMap()).orElse(Map.of())));
    }

    private static Bindable<Map<String, Map<String, String>>> roleMap() {
        return Bindable.of(org.springframework.core.ResolvableType.forClassWithGenerics(Map.class,
                org.springframework.core.ResolvableType.forClass(String.class),
                org.springframework.core.ResolvableType.forClassWithGenerics(Map.class, String.class, String.class)));
    }

    /** True when the server checks who asks ({@code drishti.security.enabled}). */
    public boolean securityOn() {
        return env.getProperty("drishti.security.enabled", Boolean.class, false);
    }
}
