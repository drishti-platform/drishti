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
package com.ash.drishtiplatform.framework.server.api.access;

import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The site's approval of access changes (owner decision O-1, KV-D1 amended 12-29): a change of a user's roles or packs needs a second
 * administrator ({@code one}, the default); a site with one administrator may lower it with
 * {@code drishti.identity.access-change.approval: none}, which the start-up log says and every such change's audit event names. Nothing raises
 * it above the contract's.
 */
@Component
public class AccessChangePolicy {

    /** The setting. */
    public static final String SETTING = "drishti.identity.access-change.approval";

    private static final Logger LOG = LoggerFactory.getLogger(AccessChangePolicy.class);

    private final boolean lowered;

    public AccessChangePolicy(@Value("${" + SETTING + ":one}") String approval) {
        String v = approval == null ? "one" : approval.strip().toLowerCase(Locale.ROOT);
        if (!v.equals("one") && !v.equals("none")) {
            throw new IllegalStateException(SETTING + " is one or none (found " + approval + ")");
        }
        this.lowered = v.equals("none");
        if (lowered) {
            LOG.warn("Access changes (roles and packs) need no second administrator on this site: {} is none; each change's audit event says so", SETTING);
        }
    }

    /**
     * The approvals an access change asks for here: at least one whatever the contract declares (four eyes on roles and packs is the owner's
     * rule, not a contract's choice); none only where the site's setting says so.
     */
    public int approval(int declared) {
        return lowered ? 0 : Math.max(1, Math.min(2, declared));
    }

    /** The setting's name when it lowered the approval, else null. */
    public String setting() {
        return lowered ? SETTING : null;
    }
}
