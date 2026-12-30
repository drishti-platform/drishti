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

import com.ash.drishtiplatform.engines.analytics.sql.DuckDbExecutor;
import com.ash.drishtiplatform.framework.engine.source.Overrides;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Write-back's corrections laid over the pivot's direct lake route in its SQL (the files hold the source's values): one {@code VALUES} table
 * of the corrected records, joined to the files by the row's id, so the SQL grows with the corrections, not one {@code CASE} branch per
 * record per column, and DuckDB still reads only the columns asked. Each corrected value is cast to its column's own type in the files
 * ({@code DATE}, {@code BOOLEAN}, {@code BIGINT}, {@code DECIMAL(18,2)}, ...): a column keeps its type whether or not a record of it is
 * corrected, and a value that is not of that type reads as no value (as a scan writes it).
 */
public final class CorrectedColumns {

    /** A field of the relation: its name in the relation and its column in the files. */
    public record Col(String name, String physical) {}

    private CorrectedColumns() {}

    /** The fields with at least one corrected value (never the key: a record's id is not corrected). */
    public static List<Col> corrected(List<Col> cols, String key, Overrides laid) {
        List<Col> out = new ArrayList<>();
        if (laid.isEmpty()) {
            return out;
        }
        for (Col c : cols) {
            if (c.name().equals(key)) {
                continue;
            }
            String path = Overrides.plain(c.name());
            if (laid.values().values().stream().anyMatch(m -> m.containsKey(path))) {
                out.add(c);
            }
        }
        return out;
    }

    /**
     * The relation's SQL over {@code from} (a {@code read_parquet(...)} call): each field under its own name; the corrected ones from the
     * joined values where a record has one.
     *
     * @param types the files' type of each corrected field's column (as DuckDB names it), from {@link #types}
     */
    public static String select(List<Col> cols, String key, String idColumn, String from, Overrides laid, Map<String, String> types) {
        List<Col> fixed = corrected(cols, key, laid);
        List<String> out = new ArrayList<>();
        if (fixed.isEmpty()) {
            for (Col c : cols) {
                out.add(DuckDbExecutor.quote(c.physical()) + " AS " + DuckDbExecutor.quote(c.name()));
            }
            return "(SELECT " + (out.isEmpty() ? "1 AS \"_\"" : String.join(", ", out)) + " FROM " + from + ")";
        }
        for (Col c : cols) {
            int i = fixed.indexOf(c);
            String source = "_src." + DuckDbExecutor.quote(c.physical());
            if (i < 0) {
                out.add(source + " AS " + DuckDbExecutor.quote(c.name()));
                continue;
            }
            String type = types.get(c.physical());
            if (type == null || type.isBlank()) {
                throw new IllegalStateException("the type of column " + c.physical() + " in the files is not known: its corrections cannot be laid over");
            }
            out.add("CASE WHEN _fix._h" + i + " THEN TRY_CAST(_fix._v" + i + " AS " + type + ") ELSE " + source + " END AS " + DuckDbExecutor.quote(c.name()));
        }
        List<String> rows = new ArrayList<>();
        List<String> names = new ArrayList<>(List.of("_id"));
        for (int i = 0; i < fixed.size(); i++) {
            names.add("_v" + i);
            names.add("_h" + i);
        }
        for (Map.Entry<String, Map<String, Object>> e : laid.values().entrySet()) {
            StringBuilder row = new StringBuilder("(").append(literal(e.getKey()));
            boolean any = false;
            for (Col c : fixed) {
                String path = Overrides.plain(c.name());
                boolean has = e.getValue().containsKey(path);
                any |= has;
                String v = has ? text(e.getValue().get(path)) : null;
                row.append(", ").append(v == null ? "CAST(NULL AS VARCHAR)" : literal(v)).append(", ").append(has ? "TRUE" : "FALSE");
            }
            if (any) {
                rows.add(row.append(')').toString());
            }
        }
        return "(SELECT " + String.join(", ", out) + " FROM " + from + " AS _src LEFT JOIN (VALUES " + String.join(", ", rows) + ") AS _fix("
                + String.join(", ", names) + ") ON CAST(_src." + DuckDbExecutor.quote(idColumn) + " AS VARCHAR) = _fix._id)";
    }

    /** The files' type of each corrected column (DuckDB's names), read from the files' schema: nothing is scanned. */
    public static Map<String, String> types(DuckDbExecutor e, List<Col> fixed, String from) {
        if (fixed.isEmpty()) {
            return Map.of();
        }
        List<String> cols = fixed.stream().map(c -> DuckDbExecutor.quote(c.physical())).distinct().toList();
        return e.query("DESCRIBE SELECT " + String.join(", ", cols) + " FROM " + from, List.of(), rs -> {
            Map<String, String> out = new java.util.LinkedHashMap<>();
            while (rs.next()) {
                out.put(rs.getString("column_name"), rs.getString("column_type"));
            }
            return out;
        });
    }

    /** A corrected value as text for its cast: a number written in full (never {@code 1.0E7}), anything else as a text column holds it. */
    static String text(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Number n) {
            try {
                return new BigDecimal(n.toString()).stripTrailingZeros().toPlainString();
            } catch (NumberFormatException ex) {
                return null;                                    // NaN or infinite: no value
            }
        }
        return Overrides.text(v);
    }

    private static String literal(String text) {
        return "'" + text.replace("'", "''") + "'";
    }
}
