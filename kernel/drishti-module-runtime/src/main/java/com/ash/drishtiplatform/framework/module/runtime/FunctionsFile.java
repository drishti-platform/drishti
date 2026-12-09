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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A module's command catalogue, {@code functions.yaml}: the one place of its words, command-line group, API rows, calc functions, engines
 * and GenUI tools (i9f module model, section 7.1). A module names it with {@code functions: functions.yaml}; the inline list of words is
 * still read. An unknown section is refused, as {@code module.yaml} refuses an unknown field.
 *
 * @param sections every section as read, in the file's order
 */
public record FunctionsFile(Map<String, Object> sections) {

    /** The file's usual name at the module root. */
    public static final String NAME = "functions.yaml";

    /** The sections the catalogue reads. */
    public static final Set<String> SECTIONS = Set.of("format", "functions", "pivot-words", "cli", "api", "calc", "engines", "tools");

    /** Reads and checks the file's map; refuses (V6) with the section and row that is wrong. */
    public static FunctionsFile of(Map<String, Object> m, String label) {
        for (String k : m.keySet()) {
            if (!SECTIONS.contains(k)) {
                throw refuse(label, "unknown section `" + k + "` (the sections are " + String.join(", ", SECTIONS.stream().sorted().toList()) + ")");
            }
        }
        if (m.containsKey("format") && !"1".equals(DmodManifest.str(m.get("format")))) {
            throw refuse(label, "`format` must be 1 (found " + m.get("format") + ")");
        }
        rows(m, "functions", label, "word");
        rows(m, "calc", label, "name");
        rows(m, "tools", label, "name");
        rows(m, "engines", label, "name", "entry");
        Object api = m.get("api");
        if (api != null && !(api instanceof List<?> l && l.stream().allMatch(x -> DmodManifest.str(x) != null))) {
            throw refuse(label, "`api` is a list of rows such as \"GET /m/<id>/api/<path>\"");
        }
        Object pw = m.get("pivot-words");
        if (pw != null && !(pw instanceof List<?>)) {
            throw refuse(label, "`pivot-words` is a list of words");
        }
        Object cli = m.get("cli");
        if (cli != null) {
            for (Object g : cli instanceof List<?> l ? l : List.of(cli)) {
                if (!(g instanceof Map<?, ?> gm) || DmodManifest.str(gm.get("group")) == null) {
                    throw refuse(label, "`cli` is a group ({group, file, commands}) or a list of them");
                }
            }
        }
        return new FunctionsFile(m);
    }

    private static void rows(Map<String, Object> m, String section, String label, String... required) {
        Object o = m.get(section);
        if (o == null) {
            return;
        }
        if (!(o instanceof List<?> l)) {
            throw refuse(label, "`" + section + "` is a list of rows");
        }
        int i = 0;
        for (Object row : l) {
            i++;
            if (!(row instanceof Map<?, ?> r)) {
                throw refuse(label, "`" + section + "` row " + i + " is not a map");
            }
            for (String f : required) {
                if (DmodManifest.str(r.get(f)) == null) {
                    throw refuse(label, "`" + section + "` row " + i + " has no `" + f + "`");
                }
            }
        }
    }

    private static ModuleRefusedException refuse(String label, String why) {
        return new ModuleRefusedException("V6", label + ": " + NAME + ": " + why);
    }

    /** One section's rows, as maps (empty when absent). A {@code cli} given as one group is a list of one. */
    public List<Map<String, Object>> rows(String section) {
        Object o = sections.get(section);
        List<Map<String, Object>> out = new ArrayList<>();
        for (Object x : o instanceof List<?> l ? l : o == null ? List.of() : List.of(o)) {
            out.add(x instanceof Map<?, ?> ? DmodManifest.map(x) : new LinkedHashMap<>(Map.of("value", x)));
        }
        return out;
    }

    /** The command words, upper case, in order. */
    public List<String> words() {
        return rows("functions").stream().map(r -> DmodManifest.str(r.get("word")).toUpperCase(java.util.Locale.ROOT)).toList();
    }
}
