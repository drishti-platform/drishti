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
package com.ash.drishti.registry;

import com.ash.drishti.api.resolution.SwitchSnapshot;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The role rows of the switch ledger for modules, read once into an immutable table (the i9f module model, section 3.1): scope {@code module},
 * grantee {@code role:<role>} (on: granted; off: denied, and a deny wins over every grant) or {@code role:*} (on: everyone is granted).
 * A row of grantee {@code *} (the module's enabled switch) and a reset row say nothing here. Nothing is kept per person: the table is
 * pure data, the answer for a person is a few set lookups over it.
 *
 * <p>{@code role:*} off is not a deny: it withdraws the grant to everyone and leaves the grants of single roles in force (a deny of
 * everyone, administrators included, would lock the administrators out of what they administer).
 */
public final class ModuleGrants {

    /** The grantee prefix of a role row. */
    public static final String ROLE = "role:";
    /** The grantee of the row that grants everyone. */
    public static final String ALL = ROLE + "*";
    /** The role a runtime add grants, so that the module has rows and is open to administrators only until granted further. */
    public static final String ADMIN_ROLE = "admin";

    /** What the rows of one module say. */
    private record Rule(Set<String> granted, Set<String> denied, boolean everyone) {
    }

    /** No rows at all: every module is decided by the default. */
    public static final ModuleGrants NONE = new ModuleGrants(Map.of());

    private final Map<String, Rule> byModule;

    private ModuleGrants(Map<String, Rule> byModule) {
        this.byModule = byModule;
    }

    /** The grantee of a role's row. */
    public static String grantee(String role) {
        return ROLE + role.strip();
    }

    /** Reads the rows of the scope {@code module}; any other row is ignored. */
    public static ModuleGrants of(Collection<SwitchSnapshot.Entry> rows) {
        Map<String, Set<String>> granted = new HashMap<>();
        Map<String, Set<String>> denied = new HashMap<>();
        Set<String> everyone = new HashSet<>();
        Set<String> any = new HashSet<>();
        for (SwitchSnapshot.Entry e : rows == null ? List.<SwitchSnapshot.Entry>of() : rows) {
            if (!SwitchSnapshot.MODULE.equals(e.scope()) || e.reset() || e.grantee() == null || !e.grantee().startsWith(ROLE)) {
                continue;
            }
            String role = e.grantee().substring(ROLE.length()).strip();
            if (role.isEmpty()) {
                continue;
            }
            String id = ModuleManifest.norm(e.name());
            any.add(id);
            if ("*".equals(role)) {
                if (e.on()) {
                    everyone.add(id);
                }
            } else {
                (e.on() ? granted : denied).computeIfAbsent(id, k -> new TreeSet<>()).add(role);
            }
        }
        Map<String, Rule> out = new HashMap<>();
        for (String id : any) {
            out.put(id, new Rule(Set.copyOf(granted.getOrDefault(id, Set.of())), Set.copyOf(denied.getOrDefault(id, Set.of())), everyone.contains(id)));
        }
        return new ModuleGrants(Map.copyOf(out));
    }

    /** True when the module has at least one role row (so the default no longer decides it). */
    public boolean hasRows(String module) {
        return byModule.containsKey(module);
    }

    /**
     * The grants' answer for a person holding {@code roles}: {@code null} when the module has no role row (the default decides), else
     * {@code false} when a role of theirs is denied, else true when {@code role:*} or a role of theirs is granted, else {@code admin}.
     */
    public Boolean decide(String module, Set<String> roles, boolean admin) {
        Rule r = byModule.get(module);
        if (r == null) {
            return null;
        }
        for (String role : roles) {
            if (r.denied.contains(role)) {
                return false;
            }
        }
        if (r.everyone) {
            return true;
        }
        for (String role : roles) {
            if (r.granted.contains(role)) {
                return true;
            }
        }
        return admin;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ModuleGrants g && byModule.equals(g.byModule);
    }

    @Override
    public int hashCode() {
        return byModule.hashCode();
    }
}
