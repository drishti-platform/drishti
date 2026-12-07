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
package com.ash.drishti.api;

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

    /**
     * A folder named by a module id, under {@code parent}: when the install still holds the folder of the module's old id (a data folder of an
     * earlier release) and none of the new one, the old folder is moved to the new name once; the folder's path either way. Nothing is created.
     */
    public static java.nio.file.Path folder(java.nio.file.Path parent, String id) {
        java.nio.file.Path now = parent.resolve(id);
        if (java.nio.file.Files.exists(now)) {
            return now;
        }
        for (Map.Entry<String, String> e : MAP.entrySet()) {
            java.nio.file.Path old = parent.resolve(e.getKey());
            if (e.getValue().equals(id) && java.nio.file.Files.isDirectory(old)) {
                try {
                    java.nio.file.Files.move(old, now, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                } catch (java.io.IOException ex) {
                    throw new java.io.UncheckedIOException("cannot move " + old + " to " + now + " (the folder of the module's old id)", ex);
                }
                break;
            }
        }
        return now;
    }

    /** Every old id and its current id (read only). */
    public static Map<String, String> all() {
        return MAP;
    }
}
