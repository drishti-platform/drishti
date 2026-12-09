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

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;

/**
 * {@code /actuator/health}'s {@code moduleSettings}: each setting of a required module that the server ignores, with the reason and what to
 * do. An ignored setting is a mistake in the configuration, not a fault: the server stays {@code UP}; the details say it in words.
 */
public final class ModuleSettingsHealth implements HealthIndicator {

    private final ModuleActivation activation;

    public ModuleSettingsHealth(ModuleActivation activation) {
        this.activation = activation;
    }

    @Override
    public Health health() {
        for (String id : activation.required().ids()) {
            activation.policy(id);  // reads the setting, so an ignored one is known before anyone asks the module's policy
        }
        Map<String, Object> d = new LinkedHashMap<>();
        for (String id : activation.ignoredSettings()) {
            String key = "drishti.modules." + id.toLowerCase(Locale.ROOT) + ".activation";
            d.put(key, "ignored: " + id + " is required by " + activation.required().application() + ", so it is always on whatever this"
                    + " setting says. Remove the setting from the configuration, or set it to always; to turn the module off, the application"
                    + " must stop requiring it.");
        }
        return Health.up().withDetails(d).build();
    }
}
