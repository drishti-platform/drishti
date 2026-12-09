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

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

/**
 * The one map from a module id that carried a hyphen (before i9f) to its current id. Every store that names modules reads through it, so a
 * database that ran an earlier release needs no migration: the switch ledger and its log, the module-set documents, the activation
 * preferences and the proposals file read an old id as the new one and write it back in the new form the next time they write.
 * The map is {@code module-id-renames.properties}; an id that is not in it is returned unchanged.
 */
public final class ModuleIdMap {

    private static final Map<String, String> MAP = load();

    private ModuleIdMap() {
    }

    private static Map<String, String> load() {
        Properties p = new Properties();
        try (InputStream in = ModuleIdMap.class.getResourceAsStream("module-id-renames.properties")) {
            if (in == null) {
                throw new IllegalStateException("module-id-renames.properties is missing from the drishti-api jar");
            }
            p.load(in);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read module-id-renames.properties", e);
        }
        Map<String, String> m = new HashMap<>();
        p.forEach((k, v) -> m.put(String.valueOf(k).strip(), String.valueOf(v).strip()));
        return Map.copyOf(m);
    }

    /** The current id of {@code id}: the renamed id when it is an old one, else {@code id} itself (null stays null). */
    public static String current(String id) {
        if (id == null) {
            return null;
        }
        String n = MAP.get(id);
        return n == null ? id : n;
    }

    /** True when {@code id} is an old id that the map renames. */
    public static boolean isOld(String id) {
        return id != null && MAP.containsKey(id);
    }

    /** The name of a row of {@code scope}: the current id for the scope {@code module}, else the name unchanged. */
    public static String name(String scope, String name) {
        return "module".equals(scope) ? current(name) : name;
    }

    /** Every old id and its current id (read only). */
    public static Map<String, String> all() {
        return MAP;
    }
}
