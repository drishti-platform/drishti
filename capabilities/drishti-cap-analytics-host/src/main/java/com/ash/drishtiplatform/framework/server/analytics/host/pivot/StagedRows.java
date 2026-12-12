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
package com.ash.drishtiplatform.framework.server.analytics.host.pivot;

import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.engines.analytics.sql.DuckDbExecutor;
import com.ash.drishtiplatform.engines.analytics.sql.TabularSource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Rows already read in memory (a panel's, a virtual table's) staged once in the pivot engine's executor under a name that carries their
 * version, the most recent {@code keep} kept: the one staging of {@link PanelSources} and {@code TableSources}.
 */
public final class StagedRows {

    private final Map<String, String> staged = java.util.Collections.synchronizedMap(new LinkedHashMap<>(16, 0.75f, true));
    private final Map<String, Object> locks = new ConcurrentHashMap<>();
    private final int keep;

    public StagedRows(int keep) {
        this.keep = Math.max(4, keep);
    }

    /**
     * The staged name of {@code key}: {@code prefix} and 32 hex characters of SHA-256 over the key. The key holds the source, its scope and its
     * version, so two keys share a name only by a 128-bit collision; and {@code relation} checks the key besides, so even that is never reused.
     */
    public static String name(String prefix, String key) {
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-256").digest(key.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder b = new StringBuilder(prefix);
            for (int i = 0; i < 16; i++) {
                b.append(Character.forDigit((d[i] >> 4) & 15, 16)).append(Character.forDigit(d[i] & 15, 16));
            }
            return b.toString();
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is part of every Java runtime", ex);
        }
    }

    /**
     * The relation of {@code rows} (the columns at {@code cols}, as {@code fields}) staged as {@code table}, staged now if it is not. {@code key} is
     * what the table stands for (source, scope, version): a staged table is reused only when it was staged for this very key.
     */
    public TabularSource.Relation relation(DuckDbExecutor e, String table, String key, List<PivotProvider.Field> fields, List<Integer> cols,
            List<List<Object>> rows) {
        return relation(e, table, key, fields, cols, () -> rows);
    }

    /** As above, the rows asked for only when the table must be staged (what was staged under this name for this key is still there otherwise). */
    public TabularSource.Relation relation(DuckDbExecutor e, String table, String key, List<PivotProvider.Field> fields, List<Integer> cols,
            java.util.function.Supplier<List<List<Object>>> read) {
        Object lock = locks.computeIfAbsent(table, k -> new Object());
        synchronized (lock) {
            if (!key.equals(staged.get(table)) || !e.exists(table)) {
                if (staged.containsKey(table)) {
                    // staged under this name for another key: never read as this one's
                    staged.remove(table);
                    try {
                        e.drop(table);
                    } catch (RuntimeException ex) {
                        // restaged below
                    }
                }
                List<DuckDbExecutor.Column> dc = fields.stream().map(f -> new DuckDbExecutor.Column(f.name(), "number".equals(f.type()) ? "number"
                        : "text")).toList();
                List<List<Object>> rows = read.get();
                e.stage(table, dc, sink -> {
                    for (List<Object> row : rows) {
                        Object[] vals = new Object[cols.size()];
                        for (int i = 0; i < vals.length; i++) {
                            Object o = row.get(cols.get(i));
                            vals[i] = o == null || o instanceof Number || o instanceof String ? o : String.valueOf(o);
                        }
                        sink.row(vals);
                    }
                    return rows.size();
                });
                staged.put(table, key);
                synchronized (staged) {
                    while (staged.size() > keep) {
                        String eldest = staged.keySet().iterator().next();
                        staged.remove(eldest);
                        try {
                            e.drop(eldest);
                        } catch (RuntimeException ex) {
                            // dropped later
                        }
                    }
                }
            }
        }
        return new TabularSource.Relation(DuckDbExecutor.quote(table), List.of(), null, List.of());
    }

    /** Drops every staged table (the engine switched off). */
    public void release(DuckDbExecutor e) {
        Set<String> names;
        synchronized (staged) {
            names = Set.copyOf(staged.keySet());
            staged.clear();
        }
        for (String t : names) {
            try {
                e.drop(t);
            } catch (RuntimeException ex) {
                // already gone
            }
        }
    }
}
