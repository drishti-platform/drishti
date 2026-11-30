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
package com.ash.drishti.banking.official;

import com.ash.drishti.lakehost.DrishtiLake;
import com.ash.drishti.server.dist.JsonlWriter;
import com.ash.lake.load.LakeStorage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Where the official end-of-day results go (VAR_GUIDE.md section 19, EXPOSURE_GUIDE.md's official records; 2.9.5): the tables
 * {@code <root>/risk-results/<table>} as <b>Delta</b> (the default, {@link DeltaSink}) or <b>Iceberg</b> ({@link IcebergSink}), by
 * configuration ({@code drishti.var.official.format}, {@code drishti.ccr.exposure.official.format}), the root a local or shared folder
 * or {@code s3://bucket/prefix} (credentials from the {@code s3.*} settings, else the AWS default chain). Every write is an append:
 * nothing is overwritten (a restated date adds rows with the next result version). Beside each table, each commit's rows as JSON Lines
 * at {@code <root>/risk-results/jsonl/<table>/<date>/<table>-v<version>.jsonl}, on the same storage. Thread-safe per call.
 */
public interface OfficialSink {

    String FOLDER = "risk-results";

    /** The format's name: {@code delta} or {@code iceberg}. */
    String format();

    /** The root the results go under (without a trailing slash). */
    String root();

    /** The tables whose lake file entry names their own {@code uri:} (table name to location); none: every table is by the lake's layout. */
    default Map<String, String> uris() {
        return Map.of();
    }

    /** The table's location: its lake file entry's {@code uri:} when it has one, else {@code <root>/risk-results/<table>}. */
    default String where(String table) {
        String own = uris().get(table);
        return own != null && !own.isBlank() ? own : com.ash.drishti.api.resolution.TableCatalogue.join(root(), FOLDER, table);
    }

    /**
     * The own locations the official lake file {@code lake} ({@code var-official}, {@code ccr-official}) gives its {@code risk-results.<table>}
     * entries: only a table with a {@code uri:} is in the map, so without one nothing moves (the default stays {@code <root>/risk-results/<table>}).
     * The lake file's {@code uri:} is relative to the lake's own root; when the publisher's {@code root} (drishti.var.official.root,
     * drishti.ccr.exposure.official.root) is another one, that explicitly set root wins and the map is empty. A lake file that cannot be
     * read gives an empty map.
     */
    static Map<String, String> uris(String lake, List<String> tables, String root) {
        try {
            com.ash.lake.config.Lake l = com.ash.lake.config.Lakes.current(DrishtiLake.runtime()).find(lake).orElse(null);
            return l == null ? Map.of() : uris(l, tables, root);
        } catch (RuntimeException e) {
            return Map.of();                                         // no readable lake file: the layout decides
        }
    }

    /** As {@link #uris(String, List, String)} for a lake already read. */
    static Map<String, String> uris(com.ash.lake.config.Lake l, List<String> tables, String root) {
        if (!sameRoot(l.root(), root)) {
            return Map.of();                                         // an explicitly set root wins over the lake file's uri
        }
        Map<String, String> out = new java.util.LinkedHashMap<>();
        for (String t : tables) {
            l.entry(FOLDER + "." + t).filter(e -> e.uri() != null && !e.uri().isBlank()).ifPresent(e -> out.put(t, l.location(e)));
        }
        return Map.copyOf(out);
    }

    private static boolean sameRoot(String a, String b) {
        return a == null || b == null || a.strip().replaceAll("/+$", "").equals(b.strip().replaceAll("/+$", ""));
    }

    /**
     * The table properties every official table is created with, one map for both formats (Drishti Lake maps each to the format's own
     * property): append only, and the retention in hours (time travel reaches back that far).
     */
    static Map<String, String> properties(int retentionDays) {
        return Map.of("lake.append-only", "true", "lake.retention-hours", String.valueOf(retentionDays * 24L));
    }

    /** How the version an append returned is said: "Delta version 4", "Iceberg version 4" (the loader's version: one meaning in both formats). */
    default String describe(long version) {
        return ("iceberg".equals(format()) ? "Iceberg version " : "Delta version ") + version;
    }

    /**
     * Appends one date's rows to the table in one commit, creating the table on the first write; returns the version written (Delta's
     * table version, Iceberg's sequence number: the commit's number).
     *
     * @param columns the published columns and their types ({@code string}, {@code long}, {@code double}), in order
     * @param rows the rows, each a map of {@code columns}
     * @param id a row's id in the table
     */
    default long append(String table, LocalDate date, Map<String, String> columns, List<Map<String, Object>> rows,
            Function<Map<String, Object>, String> id) throws IOException {
        return appendDates(table, Map.of(date, rows), columns, (d, r) -> id.apply(r)).get(date);
    }

    /**
     * Appends several dates' rows to the table in ONE load (a seeded history), creating the table on the first write; Drishti Lake's
     * loader commits each date as its own commit. Returns each date's version, in date order.
     *
     * @param id a row's id in the table, given its date
     */
    java.util.SortedMap<LocalDate, Long> appendDates(String table, Map<LocalDate, List<Map<String, Object>>> rows, Map<String, String> columns,
            java.util.function.BiFunction<LocalDate, Map<String, Object>, String> id) throws IOException;

    /** The loader's rows of each date: the published columns promoted, the document those columns and {@code BUSINESS_DATE}. */
    static Map<LocalDate, List<com.ash.drishti.lakehost.LakeRowsLoad.Row>> loaderRows(Map<LocalDate, List<Map<String, Object>>> rows,
            Map<String, String> columns, java.util.function.BiFunction<LocalDate, Map<String, Object>, String> id) throws IOException {
        com.fasterxml.jackson.databind.ObjectMapper json = new com.fasterxml.jackson.databind.ObjectMapper();
        Map<LocalDate, List<com.ash.drishti.lakehost.LakeRowsLoad.Row>> out = new java.util.TreeMap<>();
        for (Map.Entry<LocalDate, List<Map<String, Object>>> e : rows.entrySet()) {
            List<com.ash.drishti.lakehost.LakeRowsLoad.Row> day = new java.util.ArrayList<>(e.getValue().size());
            for (Map<String, Object> r : e.getValue()) {
                Map<String, Object> promoted = new java.util.LinkedHashMap<>();
                columns.keySet().forEach(c -> promoted.put(c, r.get(c)));
                Map<String, Object> doc = new java.util.LinkedHashMap<>(promoted);
                doc.put("BUSINESS_DATE", e.getKey().toString());
                day.add(new com.ash.drishti.lakehost.LakeRowsLoad.Row(id.apply(e.getKey(), r), json.writeValueAsString(doc), promoted));
            }
            out.put(e.getKey(), day);
        }
        return out;
    }

    /** The JSON Lines of one commit beside the table: written whole, on the sink's storage. */
    default void writeJsonl(String table, LocalDate date, long version, List<? extends Map<String, ?>> docs) throws IOException {
        String path = com.ash.drishti.api.resolution.TableCatalogue.join(root(), FOLDER + "/jsonl", table) + "/" + date + "/" + table + "-v" + version + ".jsonl";
        if (LakeStorage.isLocal(path)) {
            JsonlWriter.writeFile(LakeStorage.localPath(path), docs);
            return;
        }
        StringBuilder b = new StringBuilder();
        for (Map<String, ?> d : docs) {
            b.append(JsonlWriter.line(d)).append('\n');
        }
        try (LakeStorage files = LakeStorage.open(DrishtiLake.runtime(), settings())) {
            files.storage(path).put(path, b.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    /** The storage settings ({@code s3.endpoint}, {@code s3.region}, {@code s3.access-key}, {@code s3.secret-key}, …). */
    Map<String, String> settings();

    /**
     * The sink of {@code format} ({@code delta} when blank) at {@code root}; null when there is no root (nothing is published).
     *
     * @param retentionYears how long time travel reaches back (7 years for the risk results)
     */
    static OfficialSink of(String format, String root, Map<String, String> settings, int retentionYears) {
        return of(format, root, settings, retentionYears, Map.of());
    }

    /** As {@link #of(String, String, Map, int)} with the tables' own locations ({@link #uris(String, List)}). */
    static OfficialSink of(String format, String root, Map<String, String> settings, int retentionYears, Map<String, String> uris) {
        if (root == null || root.isBlank()) {
            return null;
        }
        String r = root.strip().replaceAll("/+$", "");
        Map<String, String> s = settings == null ? Map.of() : Map.copyOf(settings);
        int days = retentionYears * 365 + (retentionYears + 3) / 4;                  // whole years with their leap days
        String f = format == null || format.isBlank() ? "delta" : format.strip().toLowerCase(Locale.ROOT);
        return switch (f) {
            case "delta" -> new DeltaSink(r, s, days, uris);
            case "iceberg" -> new IcebergSink(r, s, days, uris);
            default -> throw new IllegalArgumentException("the official results' format is delta or iceberg, not '" + format + "'");
        };
    }

    /** Whether the root is a local or shared folder (a {@code file:} path or a plain one). */
    static boolean local(String root) {
        return LakeStorage.isLocal(root);
    }

    /**
     * Refuses to append to a table (a folder or an object-store prefix) of the other format (the format changed while the root stayed): an official table keeps the
     * format it was created in, and a second format's files in one folder would make a table neither reader trusts.
     */
    default void sameFormat(String table) throws java.io.IOException {
        String t = where(table);
        boolean delta;
        boolean iceberg;
        if (local(t)) {
            java.nio.file.Path f = folder(t);
            t = f.toString();
            delta = java.nio.file.Files.isDirectory(f.resolve("_delta_log"));
            iceberg = !delta && java.nio.file.Files.isDirectory(f.resolve("metadata"));
        } else {                                                       // an object store: a prefix with objects under it
            try (LakeStorage files = LakeStorage.open(DrishtiLake.runtime(), settings())) {
                com.ash.lake.spi.Storage s3 = files.storage(t);
                delta = s3.isDirectory(t + "/_delta_log");
                iceberg = !delta && s3.isDirectory(t + "/metadata");
            }
        }
        if ("iceberg".equals(format()) ? delta : iceberg) {
            throw new java.io.IOException("the table " + t + " is " + (delta ? "a Delta" : "an Iceberg") + " table and the official format is "
                    + format() + ": an official table keeps its format; give the new format another root (drishti.*.official.root)");
        }
    }

    /** A local root as a folder path. */
    static java.nio.file.Path folder(String root) {
        return LakeStorage.localPath(root);
    }
}
