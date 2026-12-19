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
package com.ash.drishtiplatform.framework.engine.source;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The connector names that are the one {@code lake} plugin over one store: {@code plugin: delta} is {@code plugin: lake} with
 * {@code format: delta}. One table, used wherever a plugin is looked up by name (start, probe, sample, module types), so a connector file
 * written for an older plugin name keeps working and Admin lists the same names.
 */
public final class PluginAliases {

    /** The plugin every alias resolves to. */
    public static final String LAKE = "lake";

    private static final Map<String, String> FORMAT = new LinkedHashMap<>();

    static {
        FORMAT.put("delta", "delta");
        FORMAT.put("postgres", "postgres");
        FORMAT.put("aerospike", "aerospike");
        FORMAT.put("iceberg", "iceberg");
        FORMAT.put("files", "files");
        FORMAT.put("memory", "delta");   // a lake held in memory (root mem://): the Delta store over the in-memory folder; never {@code file}, the JSONL connector
    }

    private PluginAliases() {
    }

    /** The alias names, in a stable order. */
    public static Set<String> names() {
        return java.util.Collections.unmodifiableSet(FORMAT.keySet());
    }

    /** Whether the name is an alias of {@code lake}. */
    public static boolean isAlias(String plugin) {
        return plugin != null && FORMAT.containsKey(plugin);
    }

    /** The store an alias stands for ({@code postgres} gives {@code postgres}); empty for any other name. */
    public static Optional<String> format(String plugin) {
        return Optional.ofNullable(plugin == null ? null : FORMAT.get(plugin));
    }

    /** The plugin that serves the name: {@code lake} for an alias, the name itself otherwise. */
    public static String target(String plugin) {
        return isAlias(plugin) ? LAKE : plugin;
    }

    /** The settings with the alias's {@code format} put in when the connector gave none (the settings of any other plugin unchanged). */
    public static Map<String, String> withFormat(String plugin, Map<String, String> settings) {
        Optional<String> f = format(plugin);
        if (f.isEmpty() || settings == null || (settings.get("format") != null && !settings.get("format").isBlank())) {
            return settings;
        }
        Map<String, String> out = new LinkedHashMap<>(settings);
        out.put("format", f.get());
        return out;
    }
}
