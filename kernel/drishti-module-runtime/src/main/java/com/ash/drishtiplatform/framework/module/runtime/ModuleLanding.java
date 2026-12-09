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
package com.ash.drishtiplatform.framework.module.runtime;

import java.util.Collection;
import java.util.Optional;

/**
 * Resolves a manifest's {@code landing:} to an address, once, at load (i9f module model, section 5.1): {@code home:<id>} is
 * {@code /home/<id>}, {@code route:<id>} the path of that route of its console plugin, {@code sutra:<kind>} the address of the kind's
 * Sutra. The target is always one of the module's own package (conformance C17 holds that).
 */
public final class ModuleLanding {

    /** The address of a Home. */
    public static final String HOME = "/home/";
    /** The address of a kind's Sutra. */
    public static final String SUTRA = "/view/";

    private ModuleLanding() {
    }

    /** The landing's address; empty when the manifest has none, or its route is not among {@code routes} (the module's loaded routes). */
    public static Optional<String> address(DmodManifest m, Collection<RouteTable.Route> routes) {
        String landing = m.landing();
        if (landing == null || landing.indexOf(':') < 0) {
            return Optional.empty();
        }
        String id = landing.substring(landing.indexOf(':') + 1);
        return switch (landing.substring(0, landing.indexOf(':'))) {
            case "home" -> Optional.of(HOME + id);
            case "sutra" -> Optional.of(SUTRA + id);
            case "route" -> routes.stream().filter(r -> id.equals(r.id())).map(RouteTable.Route::path).findFirst();
            default -> Optional.empty();
        };
    }
}
