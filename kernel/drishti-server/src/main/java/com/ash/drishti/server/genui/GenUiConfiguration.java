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
package com.ash.drishti.server.genui;

import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.registry.AccessRegistry;
import com.ash.drishti.registry.ModuleManifest;
import com.ash.drishti.server.security.Entitlements;
import com.ash.drishti.server.security.PackAccess;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The GenUI endpoint set's beans, present only while {@code drishti.genui.enabled} is true (default false): off means the controller, the
 * catalogue and the rule do not exist, so the routes are absent, not refused.
 */
@Configuration
@ConditionalOnProperty(name = "drishti.genui.enabled", havingValue = "true")
public class GenUiConfiguration {

    @Bean
    GenUiCatalogue genUiCatalogue(AccessRegistry registry) {
        return new GenUiCatalogue(GenUiSource.live(pack -> registry.modules().stream().map(m -> registry.manifest(m.id()))
                .flatMap(java.util.Optional::stream).filter(m -> m.packs().contains(pack)).map(ModuleManifest::id).findFirst().orElse(null)));
    }

    @Bean
    GenUiVisibility genUiVisibility(AccessRegistry registry, PackAccess packs, Entitlements entitlements) {
        return new GenUiVisibility(new GenUiVisibility.Access() {
            @Override
            public boolean moduleOn(String module) {
                return registry.moduleOn(module);
            }

            @Override
            public boolean packVisible(Principal who, String pack) {
                if (!packs.isEnabled(pack) || packs.hidden(pack) || !packs.effective(who.user()).contains(pack)) {
                    return false;
                }
                var owned = packs.ownedKinds().stream().filter(k -> pack.equals(packs.ownerOf(k))).toList();
                return owned.isEmpty() || owned.stream().anyMatch(k -> entitlements.mayOpen(who, k));
            }
        });
    }
}
