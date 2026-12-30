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
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * A site's approval of a class of changes made through the action door: each class has its setting, its usual word and its floor, and only
 * the site lowers it ({@code none}), which the start-up log says and every such change's audit event names. Nothing raises an approval above
 * the contract's. Two classes:
 * <ul>
 *   <li>{@link #access}: a change of who may do what (a user's roles or packs, a module granted to a role). At least one second administrator
 *       whatever the contract declares; {@code drishti.identity.access-change.approval: none} on a site with one administrator.</li>
 *   <li>{@link #operations}: switching a module or a pack on or off, draining a server, taking a member out of the cluster's table. The
 *       contract's approvals; {@code drishti.admin.change.approval: none} on a site with fewer administrators.</li>
 * </ul>
 * The admin routes are not changed by either.
 */
public final class ApprovalPolicy {

    /** The setting of access changes. */
    public static final String ACCESS = "drishti.identity.access-change.approval";
    /** The setting of operations changes. */
    public static final String OPERATIONS = "drishti.admin.change.approval";

    private static final Logger LOG = LoggerFactory.getLogger(ApprovalPolicy.class);

    private final String setting;
    private final boolean lowered;
    private final int floor;

    private ApprovalPolicy(String setting, String approval, String usual, int floor, String what) {
        String v = approval == null || approval.isBlank() ? usual : approval.strip().toLowerCase(Locale.ROOT);
        if (!v.equals(usual) && !v.equals("none")) {
            throw new IllegalStateException(setting + " is " + usual + " or none (found " + approval + ")");
        }
        this.setting = setting;
        this.floor = floor;
        this.lowered = v.equals("none");
        if (lowered) {
            LOG.warn("{} need no second administrator on this site: {} is none; each change's audit event says so", what, setting);
        }
    }

    /** Access changes: {@code one} (the default, a floor of one approval) or {@code none}. */
    public static ApprovalPolicy access(String approval) {
        return new ApprovalPolicy(ACCESS, approval, "one", 1, "Access changes (roles, packs, module access)");
    }

    /** Operations changes: {@code contract} (the default: the contract's approvals) or {@code none}. */
    public static ApprovalPolicy operations(String approval) {
        return new ApprovalPolicy(OPERATIONS, approval, "contract", 0, "Module, pack and cluster member changes");
    }

    /** The approvals a change asks for here: the contract's, never under the floor, at most two; none where the site's setting says so. */
    public int approval(int declared) {
        return lowered ? 0 : Math.max(floor, Math.min(2, declared));
    }

    /** The setting's name when it lowered the approval, else null. */
    public String setting() {
        return lowered ? setting : null;
    }

    /** The two policies as beans, each read from its setting. */
    @Configuration(proxyBeanMethods = false)
    public static class Beans {

        /** The bean name of the access policy. */
        public static final String ACCESS_BEAN = "accessChangePolicy";
        /** The bean name of the operations policy. */
        public static final String OPERATIONS_BEAN = "adminChangePolicy";

        @Bean(ACCESS_BEAN)
        ApprovalPolicy accessChangePolicy(@Value("${" + ACCESS + ":one}") String approval) {
            return access(approval);
        }

        @Bean(OPERATIONS_BEAN)
        ApprovalPolicy adminChangePolicy(@Value("${" + OPERATIONS + ":contract}") String approval) {
            return operations(approval);
        }
    }
}
