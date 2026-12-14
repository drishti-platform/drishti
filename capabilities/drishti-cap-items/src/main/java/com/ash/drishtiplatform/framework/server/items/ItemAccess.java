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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.RoleDefinition;
import com.ash.drishtiplatform.framework.server.security.RoleCatalog;
import com.ash.drishtiplatform.framework.server.security.SecurityProperties;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * What a principal may do in business intelligence (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 11): the powers {@code bi} (open BI and published content),
 * {@code bi-author} (workspaces' content, publish), {@code bi-steward} (certify) and {@code bi-admin} (BI settings, every workspace),
 * granted on roles; an administrator holds all four, and with security off everyone does. A higher power also opens BI, so a role
 * granted only {@code bi-author} still sees the catalogue. Workspace roles are ranked here too.
 */
public final class ItemAccess {

    /** Open Analytics and published content. */
    public static final String BI = "bi";
    /** Author content, publish. */
    public static final String AUTHOR = "bi-author";
    /** Certify. */
    public static final String STEWARD = "bi-steward";
    /** Administer: holds every other power. */
    public static final String ADMIN = "bi-admin";

    /** The platform permissions the powers are known by on every site: the roles keep storing the powers under the names above (no migration). */
    public static final java.util.Map<String, String> PERMISSIONS = java.util.Map.of("analytics:use", BI, "analytics:author", AUTHOR, "analytics:steward", STEWARD, "analytics:admin", ADMIN);

    /** The stored power a permission name stands for (a power name stands for itself). */
    public static String powerOf(String permissionOrPower) {
        return PERMISSIONS.getOrDefault(permissionOrPower, permissionOrPower);
    }
    /** Workspace roles, lowest first. */
    public static final List<String> ROLES = List.of("viewer", "contributor", "member", "admin");

    /**
     * The permission names modules give to the powers ({@code rupaka:author} is {@code bi-author}): registered while a module is on. The registry is
     * per JVM, so each registration is counted: a name stays known until every application context that registered it has withdrawn it (closing one
     * of several contexts in a JVM, as a test run's context cache does, must not remove the names for the others).
     */
    private static final java.util.Map<String, Registration> ALIASES = new java.util.concurrent.ConcurrentHashMap<>();

    /** A registered name: the power it stands for and how many registrations hold it. */
    private record Registration(String power, int holders) {
    }

    /** A module's permission name for a stored power; a check naming the permission asks for the power. Every call is matched by one {@link #unalias}. */
    public static void alias(String permission, String power) {
        ALIASES.merge(permission, new Registration(power, 1), (old, added) -> new Registration(power, old.holders() + 1));
    }

    /** Withdraws one registration of a module's permission name; the name goes when the last holder withdraws it. */
    public static void unalias(String permission) {
        ALIASES.computeIfPresent(permission, (k, r) -> r.holders() <= 1 ? null : new Registration(r.power(), r.holders() - 1));
    }

    private static String power(String name) {
        String platform = powerOf(name);
        Registration r = ALIASES.get(platform);
        return r == null ? platform : r.power();
    }

    private final SecurityProperties props;
    private final RoleCatalog roles;

    public ItemAccess(SecurityProperties props, RoleCatalog roles) {
        this.props = props;
        this.roles = roles;
    }

    /** The powers the principal holds, sorted; {@code bi} is included whenever any is. */
    public Set<String> powers(Principal p) {
        if (!props.enabled() || p.roles().contains("*")) {
            return new TreeSet<>(RoleDefinition.BI_POWERS);
        }
        Set<String> out = new TreeSet<>();
        for (String r : p.roles()) {
            roles.find(r).ifPresent(d -> out.addAll(d.bi()));
        }
        if (!out.isEmpty()) {
            out.add(BI);
        }
        return out;
    }

    public boolean has(Principal p, String permission) {
        String power = power(permission);
        Set<String> held = powers(p);
        return held.contains(ADMIN) || held.contains(power);
    }

    public void require(Principal p, String power) {
        if (!has(p, power)) {
            throw new DrishtiException(ErrorCode.BI_FORBIDDEN, p.user() + " does not hold the " + power(power) + " power (an administrator grants it on a role)");
        }
    }

    public static int rank(String role) {
        return role == null ? -1 : ROLES.indexOf(role);
    }
}
