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
package com.ash.drishti.server.modules;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What {@code admin-modules/2} adds to {@code admin-modules/1} (KERNEL_AND_MODULES.md; API_REFERENCE.md "Admin → Modules"): per module
 * {@code required}, {@code requiredBy}, {@code removable}, {@code removeNote}; at the top {@code available} (packages the module set does
 * not name), {@code pending} (four-eyes proposals still waiting) and, in {@code install}, what the caller and the server may do now:
 * {@code mayInstall}, {@code fourEyes}, {@code runtime}, the {@code commands}. Every field of version 1 is kept.
 */
final class ModuleSetView {

    private ModuleSetView() {
    }

    /** Adds the version 2 fields to {@code answer} (the cluster answer of {@link ModuleClusterView}). */
    @SuppressWarnings("unchecked")
    static Map<String, Object> extend(Map<String, Object> answer, ModuleSetCoordinator c, boolean mayInstall) {
        for (Object o : (List<Object>) answer.getOrDefault("modules", List.of())) {
            Map<String, Object> row = (Map<String, Object>) o;
            row.putAll(c.removal(String.valueOf(row.get("id"))));
        }
        List<Map<String, Object>> available = c.available().stream().map(ModuleSetCoordinator.Available::toMap).toList();
        answer.put("available", available);
        answer.put("pending", c.proposals().stream().filter(ModuleSetProposals.Proposal::pending).map(ModuleSetCoordinator::proposalMap).toList());
        Map<String, Object> install = (Map<String, Object>) answer.computeIfAbsent("install", k -> new LinkedHashMap<String, Object>());
        install.put("mayInstall", mayInstall);
        install.put("fourEyes", c.fourEyes());
        Map<String, Object> runtime = new LinkedHashMap<>();
        int members = c.clusterMembers();
        boolean up = c.runtimeAvailable();
        runtime.put("available", up);
        runtime.put("cluster", members > 1);
        runtime.put("says", members > 1 ? "adding or removing a module while the server runs is refused on a cluster: " + ModuleSetCoordinator.clusterWords(members)
                : up ? "a module is added and removed while the server runs" : "adding and removing while the server runs is " + ModuleSetService.NOT_YET);
        install.put("runtime", runtime);
        List<String> folders = new ArrayList<>();
        c.folders().forEach(f -> folders.add(f.toString()));
        install.put("folders", folders);
        install.put("commands", List.of("python tools/drishti.py module list --available", "python tools/drishti.py module add <id|file.dmod> --reason \"...\"",
                "python tools/drishti.py module remove <id> --reason \"...\"", "python tools/drishti.py module status [<id>]"));
        return answer;
    }
}
