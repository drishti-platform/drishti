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
package com.ash.drishtiplatform.framework.server.api.admin;

import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The site's approval of administration changes through the action door (KV-D1 section 6, "approval by site"): switching a module or a pack,
 * granting or denying a module to a role, draining a server ({@code one} by contract) and taking a member out of the cluster's table
 * ({@code two}). A site with fewer administrators may lower them all with {@code drishti.admin.change.approval: none}, which the start-up log
 * says and each such change's audit event names. Nothing raises an approval above the contract's. The admin routes are not changed by this.
 */
@Component
public class AdminChangePolicy {

    /** The setting. */
    public static final String SETTING = "drishti.admin.change.approval";

    private static final Logger LOG = LoggerFactory.getLogger(AdminChangePolicy.class);

    private final boolean lowered;

    public AdminChangePolicy(@Value("${" + SETTING + ":contract}") String approval) {
        String v = approval == null ? "contract" : approval.strip().toLowerCase(Locale.ROOT);
        if (!v.equals("contract") && !v.equals("none")) {
            throw new IllegalStateException(SETTING + " is contract or none (found " + approval + ")");
        }
        this.lowered = v.equals("none");
        if (lowered) {
            LOG.warn("Administration changes through the action door need no second administrator on this site: {} is none; each change's audit event "
                    + "says so", SETTING);
        }
    }

    /** The approvals a change asks for here: the contract's, or none where the site's setting says so. */
    public int approval(int declared) {
        return lowered ? 0 : declared;
    }

    /** The setting's name when it lowered the approval, else null. */
    public String setting() {
        return lowered ? SETTING : null;
    }
}
