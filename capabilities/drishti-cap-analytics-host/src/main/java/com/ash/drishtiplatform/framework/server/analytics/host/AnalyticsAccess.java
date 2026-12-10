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

    /** Open BI and published content. */
    String BI = "bi";
    /** Author content, publish. */
    String AUTHOR = "bi-author";
    /** Certify. */
    String STEWARD = "bi-steward";
    /** Administer: holds every other power. */
    String ADMIN = "bi-admin";

    /**
     * The platform permissions the powers are known by on every site (rupaka on or off): {@code analytics:use} (open Analytics and published content,
     * the pivot and function powers), {@code analytics:author}, {@code analytics:steward} and {@code analytics:admin}. The roles keep storing the powers
     * under the names above (no migration: the same people hold the same access); a check may name either.
     */
    java.util.Map<String, String> PERMISSIONS = java.util.Map.of("analytics:use", BI, "analytics:author", AUTHOR, "analytics:steward", STEWARD, "analytics:admin", ADMIN);

    /** The stored power a permission name stands for (a power name stands for itself). */
    static String powerOf(String permissionOrPower) {
        return PERMISSIONS.getOrDefault(permissionOrPower, permissionOrPower);
    }

    /** True when the caller holds the power (an administrator holds them all); no failure when not. */
    boolean has(Principal p, String power);

    /** The caller must hold the power (and Analytics itself must be on); a refusal with a code otherwise. */
    void requirePower(Principal p, String power);

    /** True when the caller may author ({@link #AUTHOR}); no failure when not. */
    boolean mayAuthor(Principal p);
}
