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
 *   <li>{@link #access}: a change of who may do what (a user's roles or packs, a module granted to a role, a password reset, disabling an
 *       administrator). At least one second administrator whatever the contract declares, as long as a second one exists: with fewer than two
 *       active administrators (enabled, with the role {@code admin}) the change runs at once and its audit event says {@value #SOLE}. A site may
 *       also say {@code drishti.identity.access-change.approval: none}.</li>
 *   <li>{@link #operations}: switching a module or a pack on or off, draining a server, taking a member out of the cluster's table. The
 *       contract's approvals; {@code drishti.admin.change.approval: none} on a site with fewer administrators.</li>
 * </ul>
 * The admin routes of user accounts follow the access policy too ({@code IdentityController}).
 */
public final class ApprovalPolicy {

    /** The setting of access changes. */
    public static final String ACCESS = "drishti.identity.access-change.approval";
    /** The setting of operations changes. */
    public static final String OPERATIONS = "drishti.admin.change.approval";

    private static final Logger LOG = LoggerFactory.getLogger(ApprovalPolicy.class);

    /** The audit words of an access change that ran at once because no second administrator exists. */
    public static final String SOLE = "direct: sole administrator";

    private final String setting;
    private final boolean lowered;
    private final int floor;
    private final java.util.function.IntSupplier admins;

    private ApprovalPolicy(String setting, String approval, String usual, int floor, String what, java.util.function.IntSupplier admins) {
        this.admins = admins;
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
        return access(approval, null);
    }

    /** Access changes, with the count of active administrators that decides whether a second one exists ({@code null}: always assumed). */
    public static ApprovalPolicy access(String approval, java.util.function.IntSupplier activeAdmins) {
        return new ApprovalPolicy(ACCESS, approval, "one", 1, "Access changes (roles, packs, module access, password resets)", activeAdmins);
    }

    /** Operations changes: {@code contract} (the default: the contract's approvals) or {@code none}. */
    public static ApprovalPolicy operations(String approval) {
        return new ApprovalPolicy(OPERATIONS, approval, "contract", 0, "Module, pack and cluster member changes", null);
    }

    /** The approvals a change asks for here: the contract's, never under the floor, at most two; none where the site's setting says so. */
    public int approval(int declared) {
        return direct() ? 0 : Math.max(floor, Math.min(2, declared));
    }

    /** Whether no administrator but the one making it could approve a change now: fewer than two active administrators. */
    public boolean sole() {
        return admins != null && admins.getAsInt() < 2;
    }

    /** Whether a change of this class runs at once now: the site lowered it, or there is no second administrator. */
    public boolean direct() {
        return lowered || sole();
    }

    /** Whether the site's setting lowered the approval to none. */
    public boolean lowered() {
        return lowered;
    }

    /** Why a change runs at once: the setting's name when it lowered the approval, {@value #SOLE} with no second administrator; else null. */
    public String setting() {
        return lowered ? setting : sole() ? SOLE : null;
    }

    /** The two policies as beans, each read from its setting. */
    @Configuration(proxyBeanMethods = false)
    public static class Beans {

        /** The bean name of the access policy. */
        public static final String ACCESS_BEAN = "accessChangePolicy";
        /** The bean name of the operations policy. */
        public static final String OPERATIONS_BEAN = "adminChangePolicy";

        @Bean(ACCESS_BEAN)
        ApprovalPolicy accessChangePolicy(@Value("${" + ACCESS + ":one}") String approval,
                org.springframework.beans.factory.ObjectProvider<com.ash.drishtiplatform.framework.identity.UserService> users) {
            return access(approval, () -> {
                var u = users.getIfAvailable();
                return u == null ? 2 : u.activeAdmins();
            });
        }

        @Bean(OPERATIONS_BEAN)
        ApprovalPolicy adminChangePolicy(@Value("${" + OPERATIONS + ":contract}") String approval) {
            return operations(approval);
        }
    }
}
