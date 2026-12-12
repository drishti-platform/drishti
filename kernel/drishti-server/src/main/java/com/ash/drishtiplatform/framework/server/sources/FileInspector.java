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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Reads a file the caller was already allowed to reach (the path comes from {@code SourceRoots.resolve}, never from the caller's text): proposes a
 * typed schema and a typed preview. Parquet types come from the footer; CSV and JSON Lines are sniffed from their first rows (delimiter, header,
 * types, date formats). One reader for all three formats (DuckDB, the analytics engine's own), so what the preview shows is what a query reads. The
 * read is confined to the one file: the engine is told that file is the only path it may open, and that no other external access exists.
 */
public final class FileInspector {

    /** Rows of a preview unless asked otherwise (docs: a typed preview of 200 rows). */
    public static final int DEFAULT_PREVIEW = 200;
    private static final int MAX_PREVIEW = 1000;

    private FileInspector() {
    }

    /** The format a file's name says: {@code parquet}, {@code csv} ({@code .tsv} too) or {@code jsonl} ({@code .json}, {@code .ndjson}); a {@code .gz} suffix is looked through. */
    public static String formatOf(String fileName) {
        String n = fileName.toLowerCase(Locale.ROOT);
        if (n.endsWith(".gz")) {
            n = n.substring(0, n.length() - 3);
        }
        if (n.endsWith(".parquet")) {
            return "parquet";
        }
        if (n.endsWith(".csv") || n.endsWith(".tsv")) {
            return "csv";
        }
        if (n.endsWith(".jsonl") || n.endsWith(".ndjson") || n.endsWith(".json")) {
            return "jsonl";
        }
        throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + fileName + "' is not a file that can be read as a table: Parquet (.parquet), CSV (.csv, .tsv) or JSON Lines (.jsonl, .ndjson, .json), "
                + "each optionally .gz");
    }

    /** The one declared type for a DuckDB type name. */
    static String declaredType(String duck) {
        String t = duck.toUpperCase(Locale.ROOT);
        if (t.endsWith("]") || t.startsWith("LIST")) {
            return "list";
        }
        if (t.startsWith("DECIMAL") || t.equals("DOUBLE") || t.equals("FLOAT") || t.equals("REAL")) {
            return "decimal";
        }
        if (t.equals("BOOLEAN")) {
            return "boolean";
        }
        if (t.equals("DATE")) {
            return "date";
        }
        if (t.startsWith("TIMESTAMP")) {
            return "timestamp";
        }
        if (t.endsWith("INT") || t.endsWith("INTEGER") || t.equals("BIGINT") || t.equals("SMALLINT") || t.equals("TINYINT") || t.equals("HUGEINT")
                || t.equals("UBIGINT") || t.equals("UINTEGER") || t.equals("USMALLINT") || t.equals("UTINYINT") || t.equals("UHUGEINT")) {
            return "integer";
        }
        return "string";
    }

    /**
     * Inspects {@code file}.
     *
     * @param file the real path the guard returned
     * @param maxBytes the largest file read (0 for no limit)
     * @param previewRows how many rows to show; 0 for none
     */
    public static FileInspection inspect(Path file, long maxBytes, int previewRows) {
        return inspect(file, maxBytes, previewRows, Map.of());
    }

    /** SQL type of a declared type. */
    static String sqlType(String declared) {
        return switch (declared) {
            case "integer" -> "BIGINT";
            case "decimal" -> "DOUBLE";
            case "boolean" -> "BOOLEAN";
            case "date" -> "DATE";
            case "timestamp" -> "TIMESTAMP";
            case "list" -> null;
            default -> "VARCHAR";
        };
    }

    static String quote(String id) {
        return "\"" + id.replace("\"", "\"\"") + "\"";
    }

    /** As {@link #inspect(Path, long, int)}, the preview's values cast to the types in {@code declared} (a column not in it keeps the type found; a value that does not parse shows as null). */
    public static FileInspection inspect(Path file, long maxBytes, int previewRows, Map<String, String> declared) {
        long size;
        long modified;
        Object key;
        try {
            // the path is the real path the guard returned: it must still be exactly that, a regular file and no link (nothing swapped in since)
            java.nio.file.attribute.BasicFileAttributes at = Files.readAttributes(file, java.nio.file.attribute.BasicFileAttributes.class,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS);
            if (!at.isRegularFile() || !file.toRealPath().equals(file)) {
                throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "'" + file.getFileName() + "' is not a file under the source root");
            }
            size = at.size();
            modified = at.lastModifiedTime().toMillis();
            key = at.fileKey();
        } catch (java.nio.file.NoSuchFileException e) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "'" + file.getFileName() + "' is not a file under the source root");
        } catch (java.io.IOException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + file.getFileName() + "' cannot be read (" + e.getClass().getSimpleName() + ")");
        }
        if (maxBytes > 0 && size > maxBytes) {
            throw new DrishtiException(ErrorCode.PAYLOAD_TOO_LARGE, "'" + file.getFileName() + "' is " + (size / 1_048_576) + " MB; the limit for one declared file is "
                    + (maxBytes / 1_048_576) + " MB (an administrator may raise it)");
        }
        String format = formatOf(file.getFileName().toString());
        int n = Math.max(0, Math.min(previewRows, MAX_PREVIEW));
        String from = switch (format) {
            case "parquet" -> "read_parquet(?)";
            case "csv" -> "read_csv(?, sample_size = 20480)";
            default -> "read_json(?, format = 'newline_delimited', sample_size = 20480)";
        };
        try (Connection c = DriverManager.getConnection("jdbc:duckdb:")) {
            try (Statement s = c.createStatement()) {
                s.execute("SET threads = 1");
                s.execute("SET memory_limit = '256MB'");
                s.execute("SET allowed_paths = ['" + file.toString().replace("'", "''") + "']");
                s.execute("SET enable_external_access = false");
            }
            List<FileInspection.Column> cols = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("DESCRIBE SELECT * FROM " + from)) {
                ps.setString(1, file.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        cols.add(new FileInspection.Column(rs.getString("column_name"), declaredType(rs.getString("column_type"))));
                    }
                }
            }
            if (cols.isEmpty()) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + file.getFileName() + "' has no columns");
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            if (n > 0) {
                StringBuilder sel = new StringBuilder();
                for (FileInspection.Column col : cols) {
                    String st = declared.containsKey(col.name()) && !declared.get(col.name()).equals(col.type()) ? sqlType(declared.get(col.name())) : null;
                    sel.append(sel.length() == 0 ? "" : ", ").append(st == null ? quote(col.name()) : "TRY_CAST(" + quote(col.name()) + " AS " + st + ") AS " + quote(col.name()));
                }
                try (PreparedStatement ps = c.prepareStatement("SELECT " + sel + " FROM " + from + " LIMIT " + n)) {
                    ps.setString(1, file.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        ResultSetMetaData md = rs.getMetaData();
                        while (rs.next()) {
                            Map<String, Object> row = new LinkedHashMap<>();
                            for (int i = 1; i <= md.getColumnCount(); i++) {
                                row.put(md.getColumnLabel(i), plain(rs.getObject(i)));
                            }
                            rows.add(row);
                        }
                    }
                }
            }
            unchanged(file, size, modified, key);
            return new FileInspection(format, List.copyOf(cols), List.copyOf(rows), size, modified);
        } catch (SQLException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + file.getFileName() + "' could not be read as " + format + ": " + withoutPaths(firstLine(e.getMessage()), file));
        }
    }

    /** A path as a SQL text literal. */
    static String literal(Path p) {
        return "'" + p.toString().replace("'", "''") + "'";
    }

    /**
     * The FROM item that reads {@code files} of one {@code format} ({@code parquet}, {@code csv}, {@code jsonl}) as one table: columns matched by
     * name across files, {@code name=value} folders as columns when {@code hive}.
     */
    public static String from(String format, List<Path> files, boolean hive) {
        String list = "[" + String.join(", ", files.stream().map(FileInspector::literal).toList()) + "]";
        String h = ", hive_partitioning = " + hive;
        return switch (format) {
            case "parquet" -> "read_parquet(" + list + ", union_by_name = true" + h + ")";
            case "csv" -> "read_csv(" + list + ", union_by_name = true, sample_size = 20480" + h + ")";
            default -> "read_json(" + list + ", format = 'newline_delimited', union_by_name = true, sample_size = 20480" + h + ")";
        };
    }

    /** A DuckDB connection held to {@code paths} (read) and {@code writable} (null: none), one thread, a small memory cap, nothing else reachable. */
    static Connection confined(List<Path> paths, Path writable) throws SQLException {
        Connection c = DriverManager.getConnection("jdbc:duckdb:");
        try (Statement s = c.createStatement()) {
            s.execute("SET threads = 1");
            s.execute("SET memory_limit = '256MB'");
            s.execute("SET autoinstall_known_extensions = false");
            s.execute("SET autoload_known_extensions = false");
            s.execute("SET allowed_paths = [" + String.join(", ", paths.stream().map(FileInspector::literal).toList()) + "]");
            if (writable != null) {
                s.execute("SET allowed_directories = [" + literal(writable) + "]");
                s.execute("SET temp_directory = " + literal(writable));
            }
            s.execute("SET enable_external_access = false");
        } catch (SQLException e) {
            c.close();
            throw e;
        }
        return c;
    }

    /**
     * Inspects every file of a listing as one table (a folder, a glob, a Delta or Iceberg table's current files): the columns across the files, the
     * first {@code previewRows} rows cast to {@code declared}, the files' total size and newest time. Each file must be within {@code maxBytes}.
     * Words name files by their path under the root, never the server's path.
     */
    public static FileInspection inspect(TableFiles.Listing l, Path realRoot, String root, long maxBytes, int previewRows, Map<String, String> declared) {
        if (l.single()) {
            try {
                return inspect(l.files().get(0), maxBytes, previewRows, declared);
            } catch (DrishtiException e) {
                throw new DrishtiException(e.errorCode(), TableFiles.scrub(e.getMessage(), realRoot, root));
            }
        }
        for (Path f : l.files()) {
            try {
                if (maxBytes > 0 && Files.size(f) > maxBytes) {
                    throw new DrishtiException(ErrorCode.PAYLOAD_TOO_LARGE, "'" + TableFiles.name(realRoot, root, f) + "' is " + (Files.size(f) / 1_048_576)
                            + " MB; the limit for one declared file is " + (maxBytes / 1_048_576) + " MB (an administrator may raise it)");
                }
            } catch (java.io.IOException e) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + TableFiles.name(realRoot, root, f) + "' cannot be read");
            }
        }
        int n = Math.max(0, Math.min(previewRows, MAX_PREVIEW));
        String from = from(l.fileFormat(), l.files(), l.hive());
        try (Connection c = confined(l.files(), null)) {
            List<FileInspection.Column> cols = new ArrayList<>();
            try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("DESCRIBE SELECT * FROM " + from)) {
                while (rs.next()) {
                    cols.add(new FileInspection.Column(rs.getString("column_name"), declaredType(rs.getString("column_type"))));
                }
            }
            List<Map<String, Object>> rows = new ArrayList<>();
            if (n > 0) {
                StringBuilder sel = new StringBuilder();
                for (FileInspection.Column col : cols) {
                    String st = declared.containsKey(col.name()) && !declared.get(col.name()).equals(col.type()) ? sqlType(declared.get(col.name())) : null;
                    sel.append(sel.length() == 0 ? "" : ", ").append(st == null ? quote(col.name()) : "TRY_CAST(" + quote(col.name()) + " AS " + st + ") AS " + quote(col.name()));
                }
                try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT " + sel + " FROM " + from + " LIMIT " + n)) {
                    ResultSetMetaData md = rs.getMetaData();
                    while (rs.next()) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        for (int i = 1; i <= md.getColumnCount(); i++) {
                            row.put(md.getColumnLabel(i), plain(rs.getObject(i)));
                        }
                        rows.add(row);
                    }
                }
            }
            return new FileInspection(l.format(), List.copyOf(cols), List.copyOf(rows), l.size(), l.modified());
        } catch (SQLException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the files of a " + l.format() + " table under the source root '" + root + "' could not be read: "
                    + TableFiles.scrub(firstLine(e.getMessage()), realRoot, root));
        }
    }

    /** One file's columns and declared types, as read now (its partition folders as columns when {@code hive}). */
    static Map<String, String> schemaOf(Connection c, String format, Path file, boolean hive) throws SQLException {
        Map<String, String> out = new LinkedHashMap<>();
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("DESCRIBE SELECT * FROM " + from(format, List.of(file), hive))) {
            while (rs.next()) {
                out.put(rs.getString("column_name"), declaredType(rs.getString("column_type")));
            }
        }
        return out;
    }

    /** After the read: the same real path, the same file (identity, size, time): nothing was swapped in while it was read. */
    private static void unchanged(Path file, long size, long modified, Object key) {
        try {
            java.nio.file.attribute.BasicFileAttributes at = Files.readAttributes(file, java.nio.file.attribute.BasicFileAttributes.class,
                    java.nio.file.LinkOption.NOFOLLOW_LINKS);
            if (at.isRegularFile() && file.toRealPath().equals(file) && at.size() == size && at.lastModifiedTime().toMillis() == modified
                    && java.util.Objects.equals(at.fileKey(), key)) {
                return;
            }
        } catch (java.io.IOException e) {
            // refused below
        }
        throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + file.getFileName() + "' changed while it was read: try again");
    }

    /** A message of the engine without any server path: the file's own path is its name, any other absolute path is hidden. */
    static String withoutPaths(String message, Path file) {
        String m = message == null ? "unreadable" : message;
        for (Path p : new Path[] {file, file.getParent()}) {
            if (p != null) {
                m = m.replace(p.toString() + java.io.File.separator, "").replace(p.toString(), p == file ? file.getFileName().toString() : "");
            }
        }
        return m.replaceAll("(?:[A-Za-z]:)?[\\\\/][^\\s'\"<>|,;]+(?:[\\\\/][^\\s'\"<>|,;]+)+", "<path>");
    }

    private static String firstLine(String s) {
        if (s == null) {
            return "unreadable";
        }
        int i = s.indexOf('\n');
        return i < 0 ? s : s.substring(0, i);
    }

    /** A value as JSON carries it: null, a boolean, a number, a list of those, or text (dates and times in ISO form). */
    static Object plain(Object v) throws SQLException {
        if (v == null || v instanceof Boolean || v instanceof Long || v instanceof Integer || v instanceof Double || v instanceof String) {
            return v;
        }
        if (v instanceof BigDecimal d) {
            return d.doubleValue();
        }
        if (v instanceof Number x) {
            return x instanceof Float || x instanceof java.math.BigInteger ? x.doubleValue() : x.longValue();
        }
        if (v instanceof java.sql.Array a) {
            List<Object> out = new ArrayList<>();
            for (Object o : (Object[]) a.getArray()) {
                out.add(plain(o));
            }
            return out;
        }
        if (v instanceof java.sql.Timestamp t) {
            return t.toLocalDateTime().toString();
        }
        if (v instanceof java.sql.Date d) {
            return d.toLocalDate().toString();
        }
        return v.toString();
    }
}
