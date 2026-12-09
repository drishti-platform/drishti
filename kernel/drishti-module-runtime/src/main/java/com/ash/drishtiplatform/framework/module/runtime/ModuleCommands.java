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
package com.ash.drishtiplatform.framework.module.runtime;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The command catalogue of a module as the API and {@code MODULE <id> COMMANDS} show it: the sections of its {@code functions.yaml}. */
public final class ModuleCommands {

    private ModuleCommands() {
    }

    /**
     * {@code {module, title, functions, pivot-words, cli, api, calc, engines, tools}}: every section of the module's catalogue, empty when
     * it has none; a module with only an inline list of words shows those.
     */
    public static Map<String, Object> catalogue(ModuleCandidate c) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("module", c.id());
        out.put("title", c.manifest().title());
        FunctionsFile f = c.functionsFile().orElse(null);
        for (String section : List.of("functions", "pivot-words", "cli", "api", "calc", "engines", "tools")) {
            Object rows;
            if (f != null && f.sections().get(section) != null) {
                rows = "pivot-words".equals(section) || "api".equals(section) ? f.sections().get(section) : f.rows(section);
            } else if ("functions".equals(section)) {
                rows = c.words().stream().map(w -> Map.of("word", w)).toList();
            } else {
                rows = List.of();
            }
            out.put(section, rows);
        }
        return out;
    }
}
