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
package com.ash.drishtiplatform.framework.server.items;
package com.ash.drishtiplatform.framework.server.items;

import java.util.Map;

/** The stored names of the four powers an item holder may have, and the platform permission each stands for (one place: AnalyticsAccess and ItemAccess read it). */
public final class ItemPowers {

    /** Open Analytics and published content. */
    public static final String BI = "bi";
    /** Author content, publish. */
    public static final String AUTHOR = "bi-author";
    /** Certify. */
    public static final String STEWARD = "bi-steward";
    /** Administer: holds every other power. */
    public static final String ADMIN = "bi-admin";

    /** The platform permissions the powers are known by on every site: the roles keep storing the powers under the names above (no migration). */
    public static final Map<String, String> PERMISSIONS = Map.of("analytics:use", BI, "analytics:author", AUTHOR, "analytics:steward", STEWARD, "analytics:admin", ADMIN);

    private ItemPowers() {
    }

    /** The stored power a permission name stands for (a power name stands for itself). */
    public static String powerOf(String permissionOrPower) {
        return PERMISSIONS.getOrDefault(permissionOrPower, permissionOrPower);
    }
}
