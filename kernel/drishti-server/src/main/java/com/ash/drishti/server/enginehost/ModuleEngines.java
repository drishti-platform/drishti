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
package com.ash.drishti.server.enginehost;
package com.ash.drishti.server.enginehost;

import com.ash.drishti.enginehost.VersionRange;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The engines a module needs (docs/DEPLOYMENT_AND_QA_GUIDE.md, "Install the engines"): the manifest's {@code compute.engines} list, each entry
 * {@code {id, required, version}}. {@code required: true} means the module cannot run without the engine; {@code version} is the range the
 * engine API's own rule reads ({@link VersionRange}: {@code ">=1.0 <2"}, empty for any). The old form (a bare id, or a map without
 * {@code required} and {@code version}) is refused, naming the new form: there is no alias.
 */
public final class ModuleEngines {

    /** One engine a module needs. */
    public record Need(String module, String id, boolean required, String version) {
    }

    /** The entries of one manifest and what is wrong with the entries that are not in the form. */
    public record Read(List<Need> needs, List<String> problems) {
    }

    /** What a check found: the lines that refuse a start, and the notes of optional engines that are not there. */
    public record Result(List<String> refusals, List<String> notes) {
    }

    private ModuleEngines() {
    }

    /** The needs of a module from its manifest's {@code sections} ({@code compute.engines}); none when it names no engines. */
    public static Read read(String module, Map<String, Object> sections) {
        List<Need> needs = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (sections == null || !(sections.get("compute") instanceof Map<?, ?> compute) || !(compute.get("engines") instanceof List<?> list)) {
            return new Read(needs, problems);
        }
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> e)) {
                problems.add(old(module, String.valueOf(o)));
                continue;
            }
            String id = e.get("id") == null ? "" : String.valueOf(e.get("id")).strip();
            if (id.isEmpty()) {
                problems.add("module " + module + ": a `compute.engines` entry has no `id`. Write each entry as " + FORM);
            } else if (!(e.get("required") instanceof Boolean) || !(e.get("version") instanceof String)) {
                problems.add(!e.containsKey("required") && !e.containsKey("version") ? old(module, id)
                        : "module " + module + ": the `compute.engines` entry '" + id + "' needs `required: true` or `false` and `version` as a quoted range"
                                + " (`version: '>=1.0'`; '' for any). Write it as " + FORM);
            } else {
                String version = ((String) e.get("version")).strip();
                try {
                    VersionRange.contains(version, "0.0.0");
                    needs.add(new Need(module, id, (Boolean) e.get("required"), version));
                } catch (IllegalArgumentException ex) {
                    problems.add("module " + module + ": the `compute.engines` entry '" + id + "' has the version range '" + version
                            + "', which is not a range (comparisons such as `>=1.0 <2`, separated by spaces)");
                }
            }
        }
        return new Read(needs, problems);
    }

    private static final String FORM = "`{id: var, required: true, version: '>=1.0'}`";

    private static String old(String module, String id) {
        return "module " + module + ": the `compute.engines` entry '" + id + "' is the old ids-only form. Write it as `{id: " + id
                + ", required: true, version: '>=1.0'}` (`required: false` for an engine the module can run without)";
    }

    /**
     * Holds each need against what is installed. {@code found} answers the installed version of the engine a need names, or null when it is
     * not installed. A required engine that is missing or outside its range is a refusal naming the engine, the version found and the version
     * wanted; an optional one is a note (its feature stays off).
     */
    public static Result check(List<Need> needs, Function<Need, String> found, String enginePath) {
        List<String> refusals = new ArrayList<>();
        List<String> notes = new ArrayList<>();
        for (Need n : needs) {
            String have = found.apply(n);
            String wanted = n.version().isEmpty() ? "any version" : n.version();
            String problem = null;
            if (have == null) {
                problem = "is not installed (found: none; wanted: " + wanted + ")";
            } else {
                try {
                    if (!VersionRange.contains(n.version(), have)) {
                        problem = "is installed as " + have + " (found: " + have + "; wanted: " + wanted + ")";
                    }
                } catch (IllegalArgumentException e) {
                    problem = "is installed with the version '" + have + "', which is not a version number (found: " + have + "; wanted: " + wanted + ")";
                }
            }
            if (problem == null) {
                continue;
            }
            if (n.required()) {
                refusals.add("module " + n.module() + " requires the engine '" + n.id() + "', which " + problem + ". Fix: install the engine '" + n.id()
                        + "' in " + enginePath + " at " + wanted + " (drishti.engine-lib.path), or mark it `required: false` in the module's manifest if the module can run without it");
            } else {
                notes.add("module " + n.module() + ": the optional engine '" + n.id() + "' " + problem + "; the feature that uses it stays off");
            }
        }
        return new Result(refusals, notes);
    }
}
