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
package com.ash.drishtiplatform.framework.server.analytics.host;

import com.ash.drishtiplatform.api.analytics.preview.Dim;
import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.api.analytics.preview.PivotView;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.engines.analytics.sql.DuckDbExecutor;
import com.ash.drishtiplatform.engines.analytics.sql.TabularSource;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * A declared table as a pivot source, read in place (plans/i10-external-models.md, k4): the query engine scans the scan's Parquet files directly
 * (Parquet where it is; CSV and JSON Lines through their Parquet layer), each declared column cast to its declared type. Nothing is staged and
 * nothing is copied into memory. Undated: the table is its files as they are now. Its version (every cache key: the engine's partial states, a
 * Flight read of the same view) leads with the reader's scope and names every file's fingerprint, so a changed file is a new version and one
 * person's table is never served from another's entry.
 *
 * <p>A column the files no longer give as declared (drift, D9) is not a field, and a view that uses it is refused with the words that name the
 * column and the file.
 */
public final class DeclaredSource implements TabularSource {

    private final String id;
    private final String title;
    private final Read scan;
    private final List<PivotProvider.Field> fields;

    /**
     * What a declared table's scan gives this source (the server's {@code DeclaredScans.Scan}, which this module cannot name, as plain values).
     *
     * @param table the table's id
     * @param files the Parquet files to read, sorted; empty: no rows
     * @param hive true when {@code name=value} folders of the files are columns
     * @param columns the declared columns, name to declared type, in order
     * @param refused columns the files no longer give as declared, with the words of the refusal
     * @param version what changes the rows (part of every cache key)
     * @param bytes the files' bytes
     * @param route what the provenance says of the route, in words
     */
    public record Read(String table, List<Path> files, boolean hive, Map<String, String> columns, Map<String, String> refused, String version, long bytes,
            String route) {}

    /** @param pivotType the pivot's type of a declared column type */
    public DeclaredSource(String id, String title, Read scan, java.util.function.UnaryOperator<String> pivotType) {
        this.id = id;
        this.title = title;
        this.scan = scan;
        List<PivotProvider.Field> f = new ArrayList<>();
        scan.columns().forEach((c, t) -> f.add(new PivotProvider.Field(c, pivotType.apply(t), c.toLowerCase(java.util.Locale.ROOT).replace('_', ' '), t, "")));
        this.fields = List.copyOf(f);
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String title() {
        return title;
    }

    @Override
    public List<PivotProvider.Field> fields() {
        return fields;
    }

    @Override
    public int masked() {
        return 0;
    }

    @Override
    public String date() {
        return null;
    }

    @Override
    public List<String> dates() {
        return List.of();
    }

    @Override
    public String version() {
        return scan.version();
    }

    @Override
    public long rows() {
        return -1;
    }

    @Override
    public long bytes() {
        return scan.bytes();
    }

    @Override
    public Map<String, Object> notes() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("route", "the declared table " + scan.table() + ", " + scan.route());
        m.put("grain", "one row per row of its files");
        m.put("masks", "none");
        if (!scan.refused().isEmpty()) {
            m.put("problems", List.copyOf(scan.refused().values()));
        }
        return m;
    }

    /** Refuses a view that uses a drifted column, with the words that name it and the file. */
    @Override
    public PivotView prepare(PivotView view) {
        if (scan.refused().isEmpty()) {
            return view;
        }
        for (Map.Entry<String, String> r : scan.refused().entrySet()) {
            if (uses(view, r.getKey())) {
                throw new DrishtiException(ErrorCode.TABLE_READ, r.getValue());
            }
        }
        return view;
    }

    public static boolean uses(PivotView v, String column) {
        Pattern word = Pattern.compile("(?<![A-Za-z0-9_])" + Pattern.quote(column) + "(?![A-Za-z0-9_])");
        for (List<Dim> dims : List.of(v.rows(), v.columns())) {
            for (Dim d : dims) {
                if (column.equals(d.field())) {
                    return true;
                }
            }
        }
        for (PivotView.Value val : v.values()) {
            if (val.measure() != null && word.matcher(val.measure()).find()) {
                return true;
            }
        }
        return v.filters() != null && v.filters().containsKey(column) || v.slicers() != null && v.slicers().contains(column);
    }

    @Override
    public Relation relation(DuckDbExecutor exec) {
        List<String> cols = new ArrayList<>();
        if (scan.files().isEmpty()) {
            scan.columns().forEach((c, t) -> cols.add("CAST(NULL AS " + sqlType(t, "VARCHAR") + ") AS " + DuckDbExecutor.quote(c)));
            return new Relation("(SELECT " + (cols.isEmpty() ? "1 AS \"_\"" : String.join(", ", cols)) + " WHERE 1 = 0)", List.of(), null, List.of());
        }
        scan.columns().forEach((c, t) -> {
            String st = sqlType(t, null);
            cols.add(st == null ? DuckDbExecutor.quote(c) : "TRY_CAST(" + DuckDbExecutor.quote(c) + " AS " + st + ") AS " + DuckDbExecutor.quote(c));
        });
        List<String> files = new ArrayList<>();
        for (Path p : scan.files()) {
            files.add("'" + p.toString().replace("'", "''") + "'");
        }
        return new Relation("(SELECT " + (cols.isEmpty() ? "1 AS \"_\"" : String.join(", ", cols)) + " FROM read_parquet([" + String.join(", ", files)
                + "], union_by_name = true, hive_partitioning = " + scan.hive() + "))", List.of(), null, List.of());
    }

    /** The SQL type of a declared type; {@code fallback} for a list (kept as read). */
    public static String sqlType(String declared, String fallback) {
        return switch (declared == null ? "" : declared) {
            case "integer" -> "BIGINT";
            case "decimal" -> "DOUBLE";
            case "boolean" -> "BOOLEAN";
            case "date" -> "DATE";
            case "timestamp" -> "TIMESTAMP";
            case "list" -> fallback;
            default -> "VARCHAR";
        };
    }
}
