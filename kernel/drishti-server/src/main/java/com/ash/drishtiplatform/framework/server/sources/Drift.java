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
package com.ash.drishtiplatform.framework.server.sources;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * How a file's columns differ from the columns a table declared (decision D9): a <b>new</b> column is offered, never added silently; a
 * <b>removed</b> or <b>retyped</b> one marks the table drifted, and a query that uses it is refused naming the column.
 *
 * @param added column name to its type, in the file and not declared
 * @param removed the declared columns the file no longer has
 * @param retyped column name to {@code [declared type, type now]}
 */
public record Drift(Map<String, String> added, List<String> removed, Map<String, List<String>> retyped) {

    public static final Drift NONE = new Drift(Map.of(), List.of(), Map.of());

    /** What a file shows against what was declared. */
    public static Drift between(Map<String, String> declared, Map<String, String> now) {
        Map<String, String> added = new LinkedHashMap<>();
        List<String> removed = new ArrayList<>();
        Map<String, List<String>> retyped = new LinkedHashMap<>();
        now.forEach((n, t) -> {
            if (!declared.containsKey(n)) {
                added.put(n, t);
            }
        });
        declared.forEach((n, t) -> {
            if (!now.containsKey(n)) {
                removed.add(n);
            } else if (!now.get(n).equals(t)) {
                retyped.put(n, List.of(t, now.get(n)));
            }
        });
        return new Drift(added, removed, retyped);
    }

    /** True when something that breaks a query changed: a column removed or retyped. */
    public boolean breaking() {
        return !removed.isEmpty() || !retyped.isEmpty();
    }

    public boolean none() {
        return added.isEmpty() && !breaking();
    }

    /** The columns a query may not use until the table is refreshed or edited. */
    public List<String> refusedColumns() {
        List<String> out = new ArrayList<>(removed);
        out.addAll(retyped.keySet());
        return out;
    }

    /** One sentence per change, in words a user can act on; {@code table} is the table's name, {@code file} the file's path. */
    public List<String> words(String table, String file) {
        List<String> out = new ArrayList<>();
        for (String c : removed) {
            out.add("Table " + table + ": column '" + c + "' is no longer in " + file + ". A query that uses '" + c
                    + "' is refused until you refresh the table to drop it, or restore the column in the file.");
        }
        retyped.forEach((c, t) -> out.add("Table " + table + ": column '" + c + "' was declared " + t.get(0) + " and " + file + " now has it as " + t.get(1)
                + ". A query that uses '" + c + "' is refused until you refresh the table to take the new type, or fix the file."));
        added.forEach((c, t) -> out.add("Table " + table + ": " + file + " has a new column '" + c + "' (" + t + "). It is not added until you refresh the table and accept it."));
        return out;
    }
}
