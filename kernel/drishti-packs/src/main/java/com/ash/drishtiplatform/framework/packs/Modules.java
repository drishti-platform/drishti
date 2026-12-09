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
package com.ash.drishtiplatform.framework.packs;

import com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot;
import com.ash.drishtiplatform.framework.registry.AccessRegistries;
import com.ash.drishtiplatform.framework.registry.EmbeddedAccessRegistry;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.core.env.PropertySource;

/**
 * The access registry of a server's environment (docs/architecture/KERNEL_AND_MODULES.md): one per environment, made the first time it is asked,
 * so the packs' start ({@link PackEnvironmentPostProcessor}), the modules' conditions and the server's {@code AccessRegistry} bean ask the
 * same one. The settings it reads are {@link AccessRegistries}'s. A module's switch (i9b lane C, decision S1), highest first: a launch
 * setting {@code drishti.modules.<id>.enabled} (above the {@value SwitchSnapshot#PROPERTY_SOURCE} source: the command line, the system
 * properties, the environment), the switch ledger's entry (read at start, {@link #switchSnapshot}; the server's ledger live once its
 * context runs), the setting in a configuration file, the module's file in {@code config/modules}, the shipped default.
 */
public final class Modules {

    private Modules() {
    }

    /** The registry of the environment. */
    public static EmbeddedAccessRegistry of(Environment env) {
        java.lang.ref.WeakReference<Environment> ref = new java.lang.ref.WeakReference<>(env);   // the shared map holds the environment weakly
        EmbeddedAccessRegistry r = AccessRegistries.shared(env, k -> property(ref.get(), k), Modules.class.getClassLoader());
        // whoever made it first (the connector plugins' discovery has no access to this class), the start's ledger joins it here, once
        r.startLedger(id -> launched(ref.get(), id), id -> switchSnapshot(ref.get()).all(SwitchSnapshot.MODULE, id).orElse(null));
        return r;
    }

    /**
     * The switch ledger as the start read it (the {@value SwitchSnapshot#PROPERTY_SOURCE} property source), or {@link SwitchSnapshot#EMPTY}
     * when it was not read (a tool, a test with no server).
     */
    public static SwitchSnapshot switchSnapshot(Environment env) {
        if (env instanceof ConfigurableEnvironment c && c.getPropertySources().get(SwitchSnapshot.PROPERTY_SOURCE) instanceof SwitchSnapshot.Carrier k) {
            return k.switchSnapshot();
        }
        return SwitchSnapshot.EMPTY;
    }

    /**
     * Whether a module's setting {@code drishti.modules.<id>.enabled} is a launch setting, which decides above the switch ledger (decision
     * O2): set above the {@value SwitchSnapshot#PROPERTY_SOURCE} source; with no ledger source, set on the command line, as a system
     * property or in the environment. A setting in a configuration file sits below the ledger.
     */
    static boolean launched(Environment env, String id) {
        if (!(env instanceof ConfigurableEnvironment c)) {
            return true;
        }
        String key = "drishti.modules." + id + ".enabled";
        boolean ledger = c.getPropertySources().contains(SwitchSnapshot.PROPERTY_SOURCE);
        for (PropertySource<?> ps : c.getPropertySources()) {
            String n = ps.getName();
            if (SwitchSnapshot.PROPERTY_SOURCE.equals(n)) {
                return false;
            }
            if ("configurationProperties".equals(n) || !ps.containsProperty(key)) {
                continue;
            }
            return ledger || "commandLineArgs".equals(n) || "systemProperties".equals(n) || "systemEnvironment".equals(n) || n.startsWith("environment ");
        }
        return false;
    }

    /** A setting of the environment, or null when it is not set or the environment is gone. */
    public static String property(Environment env, String key) {
        if (env == null) {
            return null;
        }
        try {
            return env.getProperty(key);
        } catch (IllegalArgumentException e) {
            return null;                                     // a placeholder that does not resolve: not set
        }
    }
}
