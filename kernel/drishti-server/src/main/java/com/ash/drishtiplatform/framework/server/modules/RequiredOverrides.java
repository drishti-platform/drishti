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
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The ledger rows a {@code required: true} module overrides (owner 2026-12-07: required means always active and entitled for everyone):
 * a deny row of a role, or an off row of everyone, node or role {@code *}, written before the application named the module or gossiped from a
 * node that did not know. The registry ignores such a row at read; this lists each one in words, for Health and Admin → Modules → Access.
 * Pure over the entries: nothing kept.
 */
public final class RequiredOverrides {

    private RequiredOverrides() {
    }

    /**
     * Each off row of a required module, as {@code module}, {@code grantee} ({@code everyone}, {@code role:<role>} or a node key),
     * {@code effect} and {@code says}.
     */
    public static List<Map<String, Object>> of(Collection<SwitchLedger.Entry> entries, Set<String> required, String application) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (entries == null || required == null || required.isEmpty()) {
            return out;
        }
        for (SwitchLedger.Entry e : entries) {
            String id = ModuleManifest.id(e.name());
            if (!SwitchLedger.MODULE.equals(e.scope()) || e.on() || !required.contains(id)) {
                continue;
            }
            String g = e.grantee();
            boolean role = g != null && g.startsWith(ModuleGrants.ROLE);
            boolean everyone = !role ? SwitchLedger.EVERYONE.equals(g) : "*".equals(g.substring(ModuleGrants.ROLE.length()).strip());
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("module", id);
            row.put("grantee", everyone ? "everyone" : g);
            row.put("effect", role && !everyone ? "denied to the role" : everyone ? "switched off for everyone" : "switched off on one node");
            row.put("says", "ignored: part of " + application);
            out.add(row);
        }
        out.sort((a, b) -> (a.get("module") + "|" + a.get("grantee")).compareTo(b.get("module") + "|" + b.get("grantee")));
        return out;
    }
}
