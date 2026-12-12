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
import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import com.ash.drishtiplatform.framework.server.tables.DeclaredScans;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The columnar read branch of declared tables (plans/i10-external-models.md, k4; {@link DeclaredScans}): a declared entry as the Parquet files the
 * query engine reads in place.
 * <ul>
 *   <li><b>Where.</b> The root and the path come only from the {@link DeclaredTables} entry of the reader's scope; {@link TableFiles} lists the files
 *       again at every scan, each through the source roots and the path guard (a folder, a glob, hive partitions, a Delta or Iceberg table's current
 *       files through Drishti Lake's reader of foreign tables).</li>
 *   <li><b>Parquet</b> is read where it is: no copy.</li>
 *   <li><b>CSV and JSON Lines</b> are read through a Parquet layer (decision D4): one Parquet file per source file, the declared types cast once,
 *       under {@code <data>/columnar-cache/<scope>/}, named by a hash of the scope and the file's path, size and time and the declared columns. A changed
 *       file or declaration is a new name; the old one is deleted when the new one is built. The layer is rebuildable: deleting it loses nothing.</li>
 *   <li><b>Drift</b> (D9) at query time: each file's columns are read (Parquet footers, the CSV header; kept by path, size and time) and compared with
 *       the declaration. A declared column a file no longer has, or now has as a type that does not cast to the declared one without loss, is refused
 *       by name ({@code column 'qty' was removed from trades:2026/q1.csv}) for every query that uses it; the rest of the table still runs. A table
 *       format's files are compared as one table (its schema evolution gives older files fewer columns).</li>
 * </ul>
 * Words never show a server path. The DuckDB that builds the layer and reads the schemas is held to the files read and the layer's folder.
 */
public final class ColumnarLayer implements DeclaredScans {

    private static final Logger LOG = LoggerFactory.getLogger(ColumnarLayer.class);

    private final DeclaredTables store;
    private final Supplier<SourceRoots> roots;
    private final Path cache;
    private final long maxFileBytes;
    /** One file's columns by path, size, time, format and partitioning: footers and headers are read once per version of a file. */
    private final com.github.benmanes.caffeine.cache.Cache<String, Map<String, String>> schemas = com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
            .maximumSize(20_000).build();

    /**
     * @param cache the layer's folder ({@code <data>/columnar-cache}); created when first needed
     * @param maxFileBytes the largest file read (0: no limit), D8
     */
    public ColumnarLayer(DeclaredTables store, Supplier<SourceRoots> roots, Path cache, long maxFileBytes) {
        this.store = store;
        this.roots = roots;
        this.cache = cache.toAbsolutePath().normalize();
        this.maxFileBytes = maxFileBytes;
    }

    /** The layer's folder. */
    public Path folder() {
        return cache;
    }

    @Override
    public Optional<Scan> scan(SourceRoots.Access who, String user, TableScope scope, String table) {
        if (scope == null || table == null || !scope.visibleTo(user)) {
            return Optional.empty();
        }
        String name = scope.isPersonal() ? (table.startsWith(TableScope.personalId("")) ? table.substring(TableScope.personalId("").length()) : table) : table;
        DeclaredEntry e;
        try {
            e = store.get(user, scope, name);
        } catch (DrishtiException ex) {
            if (ex.errorCode() == ErrorCode.ENTITY_NOT_FOUND || ex.errorCode() == ErrorCode.BAD_REQUEST) {
                return Optional.empty();
            }
            throw ex;
        }
        SourceRoots r = roots.get();
        Path realRoot = r.resolve(who, e.root(), "");
        TableFiles.Listing l = TableFiles.list(r, who, e.root(), e.path());
        for (Path f : l.files()) {
            long size = size(f, realRoot, e.root());
            if (maxFileBytes > 0 && size > maxFileBytes) {
                throw new DrishtiException(ErrorCode.PAYLOAD_TOO_LARGE, "Table " + e.id() + ": '" + TableFiles.name(realRoot, e.root(), f) + "' is " + (size / 1_048_576)
                        + " MB; the limit for one declared file is " + (maxFileBytes / 1_048_576) + " MB");
            }
        }
        Map<String, String> declared = new LinkedHashMap<>();
        Map<String, String> refused = new LinkedHashMap<>();
        List<String> drifted = e.drift().refusedColumns();
        for (String w : e.driftWords()) {
            for (String c : drifted) {
                if (w.contains("'" + c + "'") && !refused.containsKey(c)) {
                    refused.put(c, w);
                }
            }
        }
        e.columns().forEach((c, t) -> {
            if (!drifted.contains(c)) {
                declared.put(c, t);
            }
        });
        drift(e, l, realRoot, declared, refused);
        refused.keySet().forEach(declared::remove);
        List<Path> files = "csv".equals(l.fileFormat()) || "jsonl".equals(l.fileFormat()) ? layer(scope, e, l, realRoot, declared) : l.files();
        StringBuilder v = new StringBuilder(scope.key()).append('|').append(e.id()).append('|').append(e.root()).append(':').append(e.path()).append('|')
                .append(l.format()).append('|').append(l.version()).append('|');
        declared.forEach((c, t) -> v.append(c).append(':').append(t).append(','));
        v.append('|').append(String.join(",", refused.keySet()));
        for (Path f : l.files()) {
            v.append('|').append(f).append('@').append(size(f, realRoot, e.root())).append('@').append(modified(f));
        }
        String route = switch (l.format()) {
            case "parquet" -> "read in place from " + l.files().size() + " Parquet file(s) under the source root " + e.root();
            case "delta", "iceberg" -> "read in place from the " + l.files().size() + " current Parquet data file(s) of the " + l.format() + " table "
                    + e.root() + ":" + e.path() + " (version " + l.version() + ")";
            default -> "read from the Parquet layer of " + l.files().size() + " " + l.format().toUpperCase(java.util.Locale.ROOT)
                    + " file(s) under the source root " + e.root() + " (rebuilt when a file changes)";
        };
        long bytes = 0;
        for (Path f : files) {
            bytes += size(f, realRoot, e.root());
        }
        return Optional.of(new Scan(e.id(), l.format(), files, files == l.files() && l.hive(), declared, refused, scope.key() + "|" + sha(v.toString()), bytes, route));
    }

    // ---- drift ---------------------------------------------------------------------------------------------------------------

    /** Compares the files with the declaration; what breaks it goes into {@code refused} with its words. */
    private void drift(DeclaredEntry e, TableFiles.Listing l, Path realRoot, Map<String, String> declared, Map<String, String> refused) {
        boolean asOne = TableFiles.TABLE_FORMATS.contains(l.format());
        try (Connection c = FileInspector.confined(l.files(), null)) {
            if (asOne) {
                Map<String, String> union = new LinkedHashMap<>();
                try (Statement s = c.createStatement(); var rs = s.executeQuery("DESCRIBE SELECT * FROM " + FileInspector.from("parquet", l.files(), l.hive()))) {
                    while (rs.next()) {
                        union.put(rs.getString("column_name"), FileInspector.declaredType(rs.getString("column_type")));
                    }
                }
                compare(e, e.root() + ":" + e.path(), union, declared, refused);
                return;
            }
            for (Path f : l.files()) {
                String key = f + "|" + size(f, realRoot, e.root()) + "|" + modified(f) + "|" + l.fileFormat() + "|" + l.hive();
                Map<String, String> have = schemas.getIfPresent(key);
                if (have == null) {
                    have = FileInspector.schemaOf(c, l.fileFormat(), f, l.hive());
                    schemas.put(key, have);
                }
                compare(e, TableFiles.name(realRoot, e.root(), f), have, declared, refused);
            }
        } catch (SQLException ex) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "Table " + e.id() + ": its files could not be read as " + l.format() + ": "
                    + TableFiles.scrub(ex.getMessage(), realRoot, e.root()));
        }
    }

    private static void compare(DeclaredEntry e, String file, Map<String, String> have, Map<String, String> declared, Map<String, String> refused) {
        declared.forEach((col, type) -> {
            if (refused.containsKey(col)) {
                return;
            }
            String now = have.get(col);
            if (now == null) {
                refused.put(col, "Table " + e.id() + ": column '" + col + "' was removed from " + file + ". A query that uses '" + col
                        + "' is refused until you refresh the table to drop it, or restore the column in the file.");
            } else if (!casts(now, type)) {
                refused.put(col, "Table " + e.id() + ": column '" + col + "' was declared " + type + " and " + file + " now has it as " + now + ". A query that uses '"
                        + col + "' is refused until you refresh the table to take the new type, or fix the file.");
            }
        });
    }

    /** Whether a file's type reads as the declared type without losing values: the same, a whole number as a decimal, a date as a timestamp, anything as text. */
    static boolean casts(String file, String declared) {
        if (file.equals(declared) || "string".equals(declared)) {
            return true;
        }
        return ("decimal".equals(declared) && "integer".equals(file)) || ("timestamp".equals(declared) && "date".equals(file));
    }

    // ---- the Parquet layer of CSV and JSON Lines ----------------------------------------------------------------------------

    /** The layer's file of every source file, built when missing; the files' old layer files are deleted. */
    private List<Path> layer(TableScope scope, DeclaredEntry e, TableFiles.Listing l, Path realRoot, Map<String, String> declared) {
        Path dir = cache.resolve(sha(scope.key()).substring(0, 24));
        List<Path> out = new ArrayList<>();
        StringBuilder decl = new StringBuilder();
        declared.forEach((c, t) -> decl.append(c).append(':').append(t).append('\n'));
        try {
            Files.createDirectories(dir);
        } catch (IOException ex) {
            throw new DrishtiException(ErrorCode.SOURCE_FAILED, "the columnar layer's folder cannot be made (Admin, disk space?)");
        }
        for (Path f : l.files()) {
            String stem = sha(scope.key() + "|" + f).substring(0, 32);
            String name = stem + "-" + sha(size(f, realRoot, e.root()) + "|" + modified(f) + "|" + l.fileFormat() + "|" + l.hive() + "|" + decl).substring(0, 32) + ".parquet";
            Path target = dir.resolve(name);
            if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                build(e, l, f, realRoot, declared, dir, target);
                sweep(dir, stem, name);
            }
            out.add(target);
        }
        return out;
    }

    private void build(DeclaredEntry e, TableFiles.Listing l, Path file, Path realRoot, Map<String, String> declared, Path dir, Path target) {
        Path part = dir.resolve(target.getFileName() + ".part");
        List<String> sel = new ArrayList<>();
        Map<String, String> have;
        try (Connection c = FileInspector.confined(List.of(file), dir)) {
            have = FileInspector.schemaOf(c, l.fileFormat(), file, l.hive());
            declared.forEach((col, type) -> {
                String q = FileInspector.quote(col);
                String st = FileInspector.sqlType(type);
                sel.add(st == null || type.equals(have.get(col)) ? q : "TRY_CAST(" + q + " AS " + st + ") AS " + q);
            });
            String select = sel.isEmpty() ? "1 AS \"_\"" : String.join(", ", sel);
            try (Statement s = c.createStatement()) {
                s.execute("COPY (SELECT " + select + " FROM " + FileInspector.from(l.fileFormat(), List.of(file), l.hive()) + ") TO " + FileInspector.literal(part)
                        + " (FORMAT parquet, COMPRESSION zstd)");
            }
            Files.move(part, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (SQLException | IOException ex) {
            try {
                Files.deleteIfExists(part);
            } catch (IOException ignored) {
                // the next build overwrites it
            }
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "Table " + e.id() + ": '" + TableFiles.name(realRoot, e.root(), file) + "' could not be read as "
                    + l.fileFormat() + ": " + TableFiles.scrub(ex.getMessage(), realRoot, e.root()));
        }
    }

    /** Deletes a source file's older layer files ({@code <stem>-*.parquet} but {@code keep}). */
    private static void sweep(Path dir, String stem, String keep) {
        try (var s = Files.list(dir)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                String n = p.getFileName().toString();
                if (n.startsWith(stem + "-") && !n.equals(keep)) {
                    Files.deleteIfExists(p);
                }
            }
        } catch (IOException ex) {
            LOG.debug("columnar layer: an old file could not be deleted: {}", ex.getMessage());
        }
    }

    // ---- helpers ---------------------------------------------------------------------------------------------------------------

    private static long size(Path f, Path realRoot, String root) {
        try {
            return Files.size(f);
        } catch (IOException ex) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "'" + TableFiles.name(realRoot, root, f) + "' is gone");
        }
    }

    private static long modified(Path f) {
        try {
            return Files.getLastModifiedTime(f, LinkOption.NOFOLLOW_LINKS).toMillis();
        } catch (IOException ex) {
            return -1;
        }
    }

    static String sha(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (byte b : d) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
