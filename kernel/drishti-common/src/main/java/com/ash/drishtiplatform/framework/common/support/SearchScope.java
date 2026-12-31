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
package com.ash.drishtiplatform.framework.common.support;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which kinds of a lake connector (Delta, Iceberg, the file store) hold their ids in the {@link com.ash.drishtiplatform.api.pluginkit.HitIndex}: one rule for every
 * connector, read from the connector's settings.
 *
 * <ul>
 *   <li>{@code layout.<kind>.search: true|false} decides the kind when present;</li>
 *   <li>a non-empty {@code layout.<kind>.type-ahead} indexes the kind (its columns' words join the entries);</li>
 *   <li>a kind with neither key is indexed unless the connector has such a key for some kind (its layout then lists what is
 *       searched) or the kind is a bulk kind by name ({@link #BULK_KINDS}), which is read by its keys and never searched by name.</li>
 * </ul>
 *
 * So a site connector with no layout keeps every kind searchable except the bulk ones, and a pack's layout decides exactly.
 */
public final class SearchScope {

    /** Kinds that are bulk data (vectors, paths, valuations, sensitivities), never indexed unless their layout says {@code search: true}. */
    public static final Set<String> BULK_KINDS = Set.of("pnl-vector", "scenario-pv", "exposure-path", "trade-valuation",
            "frtb-sensitivity", "position-sensitivity");

    private final Map<String, List<String>> typeAhead = new ConcurrentHashMap<>();
    private final Map<String, Boolean> search = new ConcurrentHashMap<>();

    /** Reads {@code layout.<kind>.type-ahead} and {@code layout.<kind>.search} from the connector's settings. */
    public SearchScope(Map<String, String> settings) {
        settings.forEach((k, v) -> {
            if (k.startsWith("layout.") && k.endsWith(".type-ahead")) {
                typeAhead.put(k.substring(7, k.length() - 11), Arrays.stream(v.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList());
            } else if (k.startsWith("layout.") && k.endsWith(".search")) {
                search.put(k.substring(7, k.length() - 7), Boolean.parseBoolean(v.trim()));
            }
        });
    }

    /** The plugins whose kinds are indexed by the connector's layout: the lake plugin under each of its names, and the file store. */
    public static final Set<String> LAKE_PLUGINS = Set.of("lake", "delta", "iceberg", "postgres", "aerospike", "memory");
    /** The file store's plugin name. */
    public static final String FILE_PLUGIN = "files";

    /** The file store's scope: a kind's {@code layout.<kind>.title} columns are its type-ahead columns when it names none. */
    public static SearchScope forFileStore(Map<String, String> settings) {
        Map<String, String> scoped = new java.util.HashMap<>(settings);
        settings.forEach((k, v) -> {
            if (k.startsWith("layout.") && k.endsWith(".title")) {
                scoped.putIfAbsent(k.substring(0, k.length() - 6) + ".type-ahead", v);
            }
        });
        return new SearchScope(scoped);
    }

    /** The scope a connector of {@code plugin} holds over {@code settings}; empty for a plugin whose search is not decided by a layout. */
    public static java.util.Optional<SearchScope> of(String plugin, Map<String, String> settings) {
        if (FILE_PLUGIN.equals(plugin)) {
            return java.util.Optional.of(forFileStore(settings));
        }
        return LAKE_PLUGINS.contains(plugin) ? java.util.Optional.of(new SearchScope(settings)) : java.util.Optional.empty();
    }

    /** True when the kind's ids are held in the search index. */
    public boolean indexed(String kind) {
        Boolean s = search.get(kind);
        if (s != null) {
            return s;
        }
        if (!typeAhead.getOrDefault(kind, List.of()).isEmpty()) {
            return true;
        }
        boolean layoutDecides = !search.isEmpty() || typeAhead.values().stream().anyMatch(l -> !l.isEmpty());
        return !layoutDecides && !BULK_KINDS.contains(kind);
    }

    /** The promoted columns whose words the kind's entries carry (empty: ids alone). */
    public List<String> typeAhead(String kind) {
        return typeAhead.getOrDefault(kind, List.of());
    }
}
