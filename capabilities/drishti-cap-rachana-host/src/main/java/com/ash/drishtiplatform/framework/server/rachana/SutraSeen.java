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
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.rachana.model.Sutra;

/**
 * Whether a person may know of a loaded Sutra at all: the module that owns its pack (a site Sutra belongs to no pack) and the module of the
 * kind it matches are theirs. A Sutra they may not know of is absent from every list and read as one that does not exist; its name is not
 * theirs to propose or save over.
 */
public final class SutraSeen {

    private SutraSeen() {
    }

    /** Whether {@code who} may know of the Sutra {@code s}. */
    public static boolean seen(SutraRegistry sutras, Entitlements entitlements, Principal who, Sutra s) {
        return sutras.fileOf(s.id()).flatMap(sutras::packOf).map(p -> entitlements.mayPack(who, p)).orElse(true)
                && (s.match() == null || s.match().kind() == null || entitlements.mayKindModule(who, s.match().kind()));
    }

    /** Whether {@code who} may know of the Sutra named {@code name}: no version is loaded, or its latest is one they may know of. */
    public static boolean seenName(SutraRegistry sutras, Entitlements entitlements, Principal who, String name) {
        return name == null || sutras.latest(name).map(s -> seen(sutras, entitlements, who, s)).orElse(true);
    }
}
