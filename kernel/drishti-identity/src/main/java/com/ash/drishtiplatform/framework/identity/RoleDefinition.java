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
package com.ash.drishtiplatform.framework.identity;

import java.time.Instant;
import java.util.List;

/**
 * A role: the kinds it may open ({@code *} for all) and what else it may do.
 *
 * @param name the role name users are given ({@code [a-z][a-z0-9-]{1,63}})
 * @param description what it is for
 * @param kinds kinds it may open; {@code *} is every kind
 * @param raw sees every field: nothing in {@code drishti.security.redact} is masked for the role, on any path
 * @param author may write Sutras in Studio
 * @param approve may approve proposed Sutras
 * @param admin may administer users, roles, caches and packs
 * @param calc may use Calc: Python run in the browser on what the holder may open (USER_GUIDE.md)
 * @param layout may customise layouts: arrange a view's panels and keep the arrangement (USER_GUIDE.md, Layout mode)
 * @param collaborate may share, comment and mention (docs/architecture/ARCHITECTURE.md §31); true unless a role is marked otherwise
 * @param compliance may place legal holds, export the collaboration record and read any share; false unless granted
 * @param builtIn defined in configuration or a pack (read-only in the UI) rather than by an administrator
 * @param updatedAt last change (null for built-in roles)
 * @param updatedBy who made it (empty for built-in roles)
 * @param bi business-intelligence powers held ({@link #BI_POWERS}); each one above {@code bi} also needs {@code bi} to open the page
 * @param edit may submit changes through write-back (ADMIN_GUIDE.md › The design and its reasons, section 12: the {@code edit} power); false unless granted
 * @param permissions the module permissions held ({@link #PERMISSIONS}, such as {@code var:system-baskets}); an administrator holds every one
 */
public record RoleDefinition(String name, String description, List<String> kinds, boolean raw, boolean author, boolean approve,
        boolean admin, boolean calc, boolean layout, boolean collaborate, boolean compliance, boolean builtIn, Instant updatedAt, String updatedBy,
        java.util.Set<String> bi, boolean edit, java.util.Set<String> permissions) {

    /**
     * The module permissions a role may hold (docs/architecture/KERNEL_AND_MODULES.md section 19.8): {@code var:system-baskets} creates, edits and
     * retires the engine's system baskets and imports them (VAR_GUIDE.md section 5.7); {@code modules:install} adds and removes modules
     * (ADMIN_GUIDE.md, Modules); {@code sources:upload} uploads a file into the person's own upload space (DATA_GUIDE.md, Upload space);
     * {@code quality:run}, {@code quality:hold} and {@code quality:release} check a kind's date again, place and release a data hold, and
     * {@code issues:manage} acts on data issues (DATA_QUALITY.md); {@code data:lookup} starts a live lookup of one id outside the site
     * (WORLD_DATA_GUIDE.md, "Live lookup"; no shipped role lists it, so only administrators hold it as shipped).
     */
    public static final List<String> PERMISSIONS = List.of("var:system-baskets", "modules:install", "sources:upload", "quality:run", "quality:hold",
            "quality:release", "issues:manage", "data:lookup");

    /**
     * The permission families: a name with a parameter, {@code <prefix><parameter>}. {@code sources:declare:<root>} lets a role declare external
     * tables under one source root (ADMIN_GUIDE.md section 23.1). The parameter is validated against the configured choices by the role catalogue
     * when a role is saved; storage and configuration only check the shape ({@link #isPermission}).
     */
    public static final List<String> PERMISSION_FAMILIES = List.of("sources:declare:", "functions:");

    /** A parameter of a permission family: a lower-case name as a source root's name is. */
    private static final java.util.regex.Pattern PARAMETER = java.util.regex.Pattern.compile("[a-z0-9][a-z0-9_-]*");

    /** Whether the text is a permission a role may store: one of {@link #PERMISSIONS}, or a family prefix with a well-formed parameter. */
    public static boolean isPermission(String name) {
        if (name == null) {
            return false;
        }
        if (PERMISSIONS.contains(name)) {
            return true;
        }
        return PERMISSION_FAMILIES.stream().anyMatch(f -> name.startsWith(f) && PARAMETER.matcher(name.substring(f.length())).matches());
    }

    /**
     * The permission names the stored business-intelligence powers are known by, for display only (Admin, Roles): the platform's {@code analytics:*} on every site
     * and the rupaka module's {@code rupaka:*} while that module is on. A role keeps storing the powers {@link #BI_POWERS} (no migration: the same people hold
     * the same access), so these names are never stored or accepted by a save: {@link #PERMISSIONS} stays the list of the permissions a role stores under their own name.
     */
    public static final java.util.Map<String, List<String>> DISPLAYED_PERMISSIONS = java.util.Map.of(
            "bi", List.of("analytics:use", "rupaka:open"),
            "bi-author", List.of("analytics:author", "rupaka:author", "rupaka:passage"),
            "bi-steward", List.of("analytics:steward", "rupaka:steward"),
            "bi-admin", List.of("analytics:admin", "rupaka:admin"));

    /** The display names of the permissions a set of stored business-intelligence powers stands for, sorted (an administrator's powers are all of them). */
    public static java.util.SortedSet<String> displayedPermissions(java.util.Collection<String> biPowers) {
        java.util.SortedSet<String> out = new java.util.TreeSet<>();
        for (String power : biPowers) {
            out.addAll(DISPLAYED_PERMISSIONS.getOrDefault(power, List.of()));
        }
        return out;
    }

    /** A role without module permissions. */
    public RoleDefinition(String name, String description, List<String> kinds, boolean raw, boolean author, boolean approve, boolean admin,
            boolean calc, boolean layout, boolean collaborate, boolean compliance, boolean builtIn, Instant updatedAt, String updatedBy,
            java.util.Set<String> bi, boolean edit) {
        this(name, description, kinds, raw, author, approve, admin, calc, layout, collaborate, compliance, builtIn, updatedAt, updatedBy, bi, edit,
                java.util.Set.of());
    }

    /** A role without the write-back {@code edit} power. */
    public RoleDefinition(String name, String description, List<String> kinds, boolean raw, boolean author, boolean approve, boolean admin,
            boolean calc, boolean layout, boolean collaborate, boolean compliance, boolean builtIn, Instant updatedAt, String updatedBy,
            java.util.Set<String> bi) {
        this(name, description, kinds, raw, author, approve, admin, calc, layout, collaborate, compliance, builtIn, updatedAt, updatedBy, bi, false);
    }

    /** The business-intelligence powers (Rupaka): open BI, author, steward (certify), administer BI settings. */
    public static final List<String> BI_POWERS = List.of("bi", "bi-author", "bi-steward", "bi-admin");

    /** A role without business-intelligence powers. */
    public RoleDefinition(String name, String description, List<String> kinds, boolean raw, boolean author, boolean approve, boolean admin,
            boolean calc, boolean layout, boolean collaborate, boolean compliance, boolean builtIn, Instant updatedAt, String updatedBy) {
        this(name, description, kinds, raw, author, approve, admin, calc, layout, collaborate, compliance, builtIn, updatedAt, updatedBy, java.util.Set.of());
    }

    public RoleDefinition {
        bi = bi == null ? java.util.Set.of() : java.util.Set.copyOf(bi);
        permissions = permissions == null ? java.util.Set.of() : java.util.Set.copyOf(permissions);
        description = description == null ? "" : description;
        kinds = kinds == null ? List.of() : List.copyOf(kinds);
        updatedBy = updatedBy == null ? "" : updatedBy;
    }

    /** Whether the role holds the module permission (an administrator holds every one). */
    public boolean holds(String permission) {
        return admin || permissions.contains(permission);
    }

    public boolean mayOpen(String kind) {
        return kinds.contains("*") || kinds.contains(kind);
    }
}
