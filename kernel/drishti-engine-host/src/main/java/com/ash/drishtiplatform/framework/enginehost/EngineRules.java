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
package com.ash.drishtiplatform.framework.enginehost;

import com.ash.drishtiplatform.api.engine.host.EngineFile;
import java.util.List;
import java.util.SortedMap;

/**
 * The pure rules a hosted engine applies to its file and its asks, apart from any state: the audit line's parameters, which inputs a
 * data-version trigger watches, which inputs moved, and the engine file's durations.
 */
final class EngineRules {

    private EngineRules() {
    }

    /** The longest list an audit line writes out item by item (specification 3.2); a longer one is named by its count. */
    static final int AUDIT_LIST_ITEMS = 32;

    /**
     * The parameters as the audit line names them: a list longer than {@link #AUDIT_LIST_ITEMS} items and a table by their size, never
     * their values (the line's request hash, its {@code stamp}, is their digest): an audit line of a scope of 200,000 rows stays short.
     */
    static String auditParams(SortedMap<String, Object> params) {
        StringBuilder b = new StringBuilder("{");
        params.forEach((k, v) -> {
            b.append(b.length() == 1 ? "" : ", ").append(k).append('=');
            if (v instanceof java.util.Collection<?> c && c.size() > AUDIT_LIST_ITEMS) {
                b.append("list:").append(c.size()).append(" items");
            } else if (v instanceof com.ash.drishtiplatform.api.engine.Table t) {
                b.append("table:").append(t.rows()).append(" rows");
            } else {
                b.append(v);
            }
        });
        return b.append('}').toString();
    }

    /**
     * Whether a data-version trigger watches one of the inputs that moved: its {@code inputs:} list (none: every input). An input it does not
     * watch (an engine's official-records input: a capture, a seeding) leaves the session stale for its next ask but never re-prepares the date.
     */
    static boolean watches(EngineFile.Trigger t, java.util.Set<String> moved) {
        List<String> watched = t.inputs() != null && !t.inputs().isEmpty() ? t.inputs() : t.input() == null ? List.of() : List.of(t.input());
        return watched.isEmpty() || moved.stream().anyMatch(watched::contains);
    }

    /** The inputs whose stamps moved (a stamp key {@code name} or {@code name:part} named by its input). */
    static java.util.Set<String> moved(SortedMap<String, String> was, SortedMap<String, String> now) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        java.util.Set<String> keys = new java.util.HashSet<>(was.keySet());
        keys.addAll(now.keySet());
        for (String k : keys) {
            if (!java.util.Objects.equals(was.get(k), now.get(k))) {
                out.add(k.contains(":") ? k.substring(0, k.indexOf(':')) : k);
            }
        }
        return out;
    }

    /** A duration of the engine file ({@code 5s}, {@code 500ms}, {@code 2m}) in milliseconds; {@code dflt} when absent. */
    static long millis(String d, long dflt) {
        if (d == null || d.isBlank()) {
            return dflt;
        }
        String t = d.strip();
        if (t.endsWith("ms")) {
            return Long.parseLong(t.substring(0, t.length() - 2));
        }
        long n = Long.parseLong(t.substring(0, t.length() - 1));
        return switch (t.charAt(t.length() - 1)) {
            case 's' -> n * 1_000;
            case 'm' -> n * 60_000;
            case 'h' -> n * 3_600_000;
            default -> throw new IllegalArgumentException("a duration is a number with ms, s, m or h, not " + d);
        };
    }
}
