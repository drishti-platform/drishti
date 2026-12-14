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
package com.ash.drishtiplatform.framework.server.analytics.host;

import com.ash.drishtiplatform.api.kernel.security.Principal;

/**
 * What Analytics asks of the platform about who may do what (a port: the powers are granted on roles by the platform, today through BI's access
 * service, later through the platform permission). The runs, model-query and SQL code check a caller's power through this, never through BI.
 */
public interface AnalyticsAccess {

    /** Open Analytics and published content. */
    String BI = com.ash.drishtiplatform.framework.server.items.ItemPowers.BI;
    /** Author content, publish. */
    String AUTHOR = com.ash.drishtiplatform.framework.server.items.ItemPowers.AUTHOR;
    /** Certify. */
    String STEWARD = com.ash.drishtiplatform.framework.server.items.ItemPowers.STEWARD;
    /** Administer: holds every other power. */
    String ADMIN = com.ash.drishtiplatform.framework.server.items.ItemPowers.ADMIN;

    /** The platform permissions the powers are known by on every site (rupaka on or off); the roles keep storing the powers under the names above (no migration). */
    java.util.Map<String, String> PERMISSIONS = com.ash.drishtiplatform.framework.server.items.ItemPowers.PERMISSIONS;

    /** The stored power a permission name stands for (a power name stands for itself). */
    static String powerOf(String permissionOrPower) {
        return com.ash.drishtiplatform.framework.server.items.ItemPowers.powerOf(permissionOrPower);
    }

    /** True when the caller holds the power (an administrator holds them all); no failure when not. */
    boolean has(Principal p, String power);

    /** The caller must hold the power (and Analytics itself must be on); a refusal with a code otherwise. */
    void requirePower(Principal p, String power);

    /** True when the caller may author ({@link #AUTHOR}); no failure when not. */
    boolean mayAuthor(Principal p);
}
