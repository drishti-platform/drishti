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
package com.ash.drishtiplatform.framework.server.items;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The kinds of item the store holds, as registrations: the capability that owns a kind registers it (the model layer: dataset, table, model; the Analytics
 * product: report, board, notebook, python, theme), and the store asks this registry instead of naming a kind. A kind has a name, the authored folder its files
 * come from (none for a kind that is only written in the console), and roles: {@link #DATA} (a dataset or table: what a report reads), {@link #TITLED} (its body
 * carries the title), {@link #TESTED} (its {@code tests:} gate a publish), {@link #LAYER} (a definition of the table layer, found by its file name suffix).
 */
public final class ItemKinds {

    /** The names of the kinds the platform and the Analytics product register: written here once, so no other class spells a kind. */
    public static final String DATASET = "dataset";
    public static final String MODEL = "model";
    public static final String TABLE = "table";
    public static final String REPORT = "report";
    public static final String BOARD = "board";
    public static final String NOTEBOOK = "notebook";
    public static final String PYTHON = "python";
    public static final String THEME = "theme";

    /** The tag of sample content, hidden from business users. */
    public static final String SAMPLE_TAG = "sample";

    /** True for an item that comes from a file (its id starts {@code file:}): shipped by a module or the site, read-only. */
    public static boolean isShipped(String id) {
        return id != null && id.startsWith("file:");
    }

    /** Roles of a kind. */
    public static final String DATA = "data";
    public static final String TITLED = "titled";
    public static final String TESTED = "tested";
    public static final String LAYER = "layer";

    /** One registered kind; {@code folder} and {@code suffix} are null when the kind has none ({@code suffix}: the file name ending of a layer definition, such as {@code .table.yaml}). */
    public record Kind(String name, String folder, String suffix, Set<String> roles) {
        public Kind {
            roles = Set.copyOf(roles);
        }
    }

    private final Map<String, Kind> kinds = Collections.synchronizedMap(new LinkedHashMap<>());

    /** Registers (or replaces) a kind; the order of registration is the order the kinds are listed in. */
    public ItemKinds register(String name, String folder, String suffix, String... roles) {
        kinds.put(name, new Kind(name, folder, suffix, Set.of(roles)));
        return this;
    }

    /** The kind names, in registration order. */
    public List<String> names() {
        synchronized (kinds) {
            return List.copyOf(new ArrayList<>(kinds.keySet()));
        }
    }

    public boolean has(String kind) {
        return kinds.containsKey(kind);
    }

    /** True when the kind is registered and holds the role. */
    public boolean is(String kind, String role) {
        Kind k = kinds.get(kind);
        return k != null && k.roles().contains(role);
    }

    /** The kinds that hold a role, in registration order. */
    public List<String> withRole(String role) {
        synchronized (kinds) {
            return kinds.values().stream().filter(k -> k.roles().contains(role)).map(Kind::name).toList();
        }
    }

    /** The authored folder name to the kind it holds (reports to report), in registration order. */
    public Map<String, String> byFolder() {
        Map<String, String> out = new LinkedHashMap<>();
        synchronized (kinds) {
            kinds.values().stream().filter(k -> k.folder() != null).forEach(k -> out.put(k.folder(), k.name()));
        }
        return out;
    }

    /** The kind a layer definition file is, by its name ({@code x.table.yaml}); null when the name is none. */
    public String layerKindOf(String fileName) {
        synchronized (kinds) {
            return kinds.values().stream().filter(k -> k.suffix() != null && fileName.endsWith(k.suffix())).map(Kind::name).findFirst().orElse(null);
        }
    }
}
