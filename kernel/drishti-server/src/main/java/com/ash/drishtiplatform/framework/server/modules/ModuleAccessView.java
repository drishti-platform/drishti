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
package com.ash.drishtiplatform.framework.server.modules;

import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.registry.ModuleGrants;
import com.ash.drishtiplatform.framework.registry.ModuleManifest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;

/**
 * The Access tab's answer ({@code GET /api/v1/admin/modules/access}): per module the roles granted and denied by the role rows of the switch
 * ledger, whether everyone is granted, whether any role row exists (without one the entitlement default decides), the activation policy and the
 * modules that require it (what a deny leaves in place). Pure over the ledger's entries: nothing per person, nothing kept.
 */
final class ModuleAccessView {

    private ModuleAccessView() {
    }

    /**
     * @param entries    the ledger's entries (any scope; only the role rows of the scope {@code module} are read)
     * @param ids        the module ids to list (the core is not listed: it is always entitled)
     * @param roles      the roles defined here, in the order to draw them
     * @param policy     a module's activation policy word ({@code always}, {@code on}, {@code off})
     * @param dependents the modules that require a module
     */
    static Map<String, Object> build(List<SwitchLedger.Entry> entries, List<String> ids, List<String> roles, Function<String, String> policy,
            Function<String, List<String>> dependents) {
        Map<String, TreeSet<String>> granted = new LinkedHashMap<>();
        Map<String, TreeSet<String>> denied = new LinkedHashMap<>();
        Map<String, Boolean> everyone = new LinkedHashMap<>();
        for (SwitchLedger.Entry e : entries) {
            if (!SwitchLedger.MODULE.equals(e.scope()) || e.grantee() == null || !e.grantee().startsWith(ModuleGrants.ROLE)) {
                continue;
            }
            String role = e.grantee().substring(ModuleGrants.ROLE.length()).strip();
            String id = ModuleManifest.id(e.name());
            if (role.isEmpty()) {
                continue;
            }
            if ("*".equals(role)) {
                everyone.put(id, e.on());
            } else {
                (e.on() ? granted : denied).computeIfAbsent(id, k -> new TreeSet<>()).add(role);
            }
        }
        List<String> known = new ArrayList<>(roles);
        List<Map<String, Object>> modules = new ArrayList<>();
        for (String raw : ids) {
            String id = ModuleManifest.id(raw);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("entitled", List.copyOf(granted.getOrDefault(id, new TreeSet<>())));
            m.put("denied", List.copyOf(denied.getOrDefault(id, new TreeSet<>())));
            m.put("everyone", Boolean.TRUE.equals(everyone.get(id)));
            m.put("rows", everyone.containsKey(id) || granted.containsKey(id) || denied.containsKey(id));
            m.put("policy", policy.apply(id));
            m.put("dependents", dependents.apply(id));
            modules.add(m);
            for (String r : List.of(m.get("entitled"), m.get("denied")).stream().flatMap(x -> ((List<?>) x).stream()).map(String::valueOf).toList()) {
                if (!known.contains(r)) {
                    known.add(r);                     // a role with a row that the catalogue no longer has stays visible
                }
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("roles", known);
        out.put("modules", modules);
        return out;
    }
}
