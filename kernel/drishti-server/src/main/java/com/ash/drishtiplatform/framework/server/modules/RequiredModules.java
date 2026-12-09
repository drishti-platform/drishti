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

import com.ash.drishtiplatform.framework.packs.ModuleSetPlan;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Supplier;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;

/**
 * The modules the application marks {@code required: true} in its manifest ({@code config/distributions/<app>.yaml}, a {@code modules:} entry),
 * closed under {@code requires}: always installed, never removed or switched off, activation {@code always}, entitled for everyone. One reader
 * for the registry, the activation policy, the access writer and Admin; the plan of the start holds the application's list, the manifests of
 * the registry say what each requires.
 */
public final class RequiredModules {

    private final Supplier<Set<String>> listed;
    private final AccessRegistry registry;
    private final Supplier<String> application;
    private volatile String title;

    /** The required set of the application this server started with. */
    public RequiredModules(Environment env, AccessRegistry registry) {
        this(() -> {
            ModuleSetPlan.Plan plan = env instanceof ConfigurableEnvironment c ? ModuleSetPlan.plan(c) : null;
            return plan == null ? Set.of() : Set.copyOf(plan.base().required());
        }, registry, () -> {
            try {
                return com.ash.drishtiplatform.framework.packs.distribution.Distributions.of(env).title();
            } catch (RuntimeException e) {
                return null;
            }
        });
    }

    /** A fixed list (tests, and callers that already hold the plan). */
    public RequiredModules(Supplier<Set<String>> listed, AccessRegistry registry, Supplier<String> application) {
        this.listed = listed;
        this.registry = registry;
        this.application = application;
    }

    /** The listed modules and what they require, at any depth (the core is not named). */
    public Set<String> ids() {
        Set<String> out = new LinkedHashSet<>();
        for (String id : listed.get()) {
            add(ModuleManifest.id(id), out);
        }
        return out;
    }

    private void add(String id, Set<String> out) {
        if (ModuleManifest.CORE.equals(id) || !out.add(id) || registry == null) {
            return;
        }
        for (String r : new ArrayList<>(registry.manifest(id).map(m -> m.requires()).orElse(java.util.List.of()))) {
            add(ModuleManifest.id(r), out);
        }
    }

    public boolean is(String id) {
        return ids().contains(ModuleManifest.id(id));
    }

    /** The application's name for the words ("this application" when it has none). */
    public String application() {
        String t = title;
        if (t == null) {
            t = application == null ? null : application.get();
            t = t == null || t.isBlank() ? "this application" : t.strip();
            title = t;
        }
        return t;
    }
}
