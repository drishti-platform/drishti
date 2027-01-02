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
package com.ash.drishtiplatform.framework.server.rachana;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.framework.server.security.PackAccess;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The one rule of what a person may use of Rachana ({@link RachanaVisibility}), from the access registry, the packs and the entitlements:
 * every route that compiles, edits or lists Sutra vocabulary for a person asks it, with or without GenUI.
 */
@Configuration
public class RachanaVisibilityConfiguration {

    @Bean
    RachanaVisibility rachanaVisibility(AccessRegistry registry, PackAccess packs, Entitlements entitlements,
            org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.api.kernel.module.ActiveModules> activation,
            com.ash.drishtiplatform.framework.rachana.LibraryProperties libraryProps) {
        return new RachanaVisibility(new RachanaVisibility.Access() {
            @Override
            public java.util.List<String> modulesOfLibrary(String library) {
                return registry.modulesOfLibrary(library);
            }

            /** A framework library, or one no module names (a site folder's: platform and site vocabulary is everyone's). */
            @Override
            public boolean libraryEveryones(String library) {
                return libraryProps.bundledNames().contains(library) || registry.modulesOfLibrary(library).isEmpty();
            }

            @Override
            public boolean moduleOn(String module) {
                return registry.moduleOn(module);
            }

            @Override
            public boolean moduleAllowed(Principal who, String module) {
                return registry.moduleAllowed(entitlements.subject(who), module);
            }

            @Override
            public boolean moduleEntitled(Principal who, String module) {
                return registry.moduleEntitled(entitlements.subject(who), module);
            }

            @Override
            public boolean moduleActive(Principal who, String module) {
                com.ash.drishtiplatform.api.kernel.module.ActiveModules act = activation == null ? null : activation.getIfAvailable();
                return act == null || act.active(who).contains(module);
            }

            @Override
            public String moduleOfPack(String pack) {
                return registry.moduleOfPack(pack).orElse(null);
            }

            @Override
            public boolean packVisible(Principal who, String pack) {
                if (!packs.isEnabled(pack) || packs.hidden(pack) || !packs.effective(who.user()).contains(pack)) {
                    return false;
                }
                var owned = packs.ownedKinds().stream().filter(k -> pack.equals(packs.ownerOf(k))).toList();
                return owned.isEmpty() || owned.stream().anyMatch(k -> entitlements.mayOpenKind(who, k));
            }
        });
    }
}
