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
import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import com.ash.drishtiplatform.lake.read.DataFile;
import com.ash.drishtiplatform.lake.read.DayFiles;
import com.ash.drishtiplatform.lake.read.LakeReader;
import com.ash.drishtiplatform.lake.read.TableShape;
import com.ash.drishtiplatform.lake.read.TableSnapshot;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a declared path under a source root stands for, as files to read (plans/i10-external-models.md, k4): one file; a folder or a glob of
 * Parquet, CSV or JSON Lines files (hive partitions {@code day=2026-12-01/} read as columns); or a Delta or Iceberg table folder, whose
 * <b>current</b> data files come from its log or metadata through Drishti Lake's reader of foreign tables (Delta Kernel, iceberg-core), never
 * by parsing them here. Every file, a table's data files included, is a real path that {@link SourceRoots#resolve} accepted for the caller at
 * this call (permission, then the path guard): a listing is made again at every read, never kept as a handle.
 *
 * <p>Words never show a server path: a file is named by its path under the root ({@code <root>:<path>}).
 */
public final class TableFiles {

    /** Formats read as tables: the three file formats and the two table formats. */
    public static final Set<String> TABLE_FORMATS = Set.of("delta", "iceberg");

    private TableFiles() {
    }

    /**
     * One listing.
     *
     * @param format {@code parquet}, {@code csv}, {@code jsonl}, {@code delta} or {@code iceberg}
     * @param files the files read (for a table format: its current Parquet data files), sorted
     * @param hive true when the files sit under {@code name=value} folders whose values are columns
     * @param size the files' bytes
     * @param modified the newest file's time (epoch ms); for a table format its current version's commit time
     * @param version a table format's current version (-1 for files)
     */
    public record Listing(String format, List<Path> files, boolean hive, long size, long modified, long version) {

        /** The format the files themselves are read in: Parquet for a table format. */
        public String fileFormat() {
            return TABLE_FORMATS.contains(format) ? "parquet" : format;
        }

        /** True for a single file (the k3 shape). */
        public boolean single() {
            return files.size() == 1 && !TABLE_FORMATS.contains(format);
        }
    }

    /** The files of {@code path} under {@code root} for {@code who}, as they are now. */
    public static Listing list(SourceRoots roots, SourceRoots.Access who, String root, String path) {
        Path realRoot = roots.resolve(who, root, "");
        String rel = path == null ? "" : path;
        if (SourceRoots.firstGlob(rel) < 0) {
            Path at = roots.resolve(who, root, rel);
            if (Files.isDirectory(at, LinkOption.NOFOLLOW_LINKS)) {
                if (Files.isDirectory(at.resolve("_delta_log"), LinkOption.NOFOLLOW_LINKS)) {
                    return table("delta", roots, who, root, realRoot, at, rel);
                }
                if (Files.isDirectory(at.resolve("metadata"), LinkOption.NOFOLLOW_LINKS) && hasMetadataJson(at.resolve("metadata"))) {
                    return table("iceberg", roots, who, root, realRoot, at, rel);
                }
            }
        }
        List<Path> files = roots.resolveAll(who, root, rel, TableFiles::isTableFile);
        if (files.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "'" + rel + "' under the source root '" + root
                    + "' holds no Parquet, CSV or JSON Lines file");
        }
        Set<String> formats = new LinkedHashSet<>();
        long size = 0;
        long modified = 0;
        boolean hive = false;
        for (Path f : files) {
            formats.add(FileInspector.formatOf(f.getFileName().toString()));
            try {
                size += Files.size(f);
                modified = Math.max(modified, Files.getLastModifiedTime(f, LinkOption.NOFOLLOW_LINKS).toMillis());
            } catch (IOException e) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + name(realRoot, root, f) + "' cannot be read");
            }
            hive |= hivePart(realRoot.relativize(f));
        }
        if (formats.size() > 1) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + rel + "' under the source root '" + root + "' mixes formats " + formats
                    + ": a table is read from files of one format; narrow the glob (" + rel + "/*.parquet)");
        }
        return new Listing(formats.iterator().next(), List.copyOf(files), hive, size, modified, -1);
    }

    /** The name a file is shown by: {@code <root>:<path under the root>}, never the server's path. */
    public static String name(Path realRoot, String root, Path file) {
        String rel = file.startsWith(realRoot) ? realRoot.relativize(file).toString().replace(java.io.File.separatorChar, '/') : file.getFileName().toString();
        return root + ":" + rel;
    }

    /** A file name that is a table file: Parquet, CSV or JSON Lines (optionally {@code .gz}); never a hidden or underscore file. */
    static boolean isTableFile(String name) {
        if (name.startsWith(".") || name.startsWith("_")) {
            return false;
        }
        try {
            FileInspector.formatOf(name);
            return true;
        } catch (DrishtiException e) {
            return false;
        }
    }

    private static boolean hivePart(Path relative) {
        Path parent = relative.getParent();
        if (parent == null) {
            return false;
        }
        for (Path part : parent) {
            String n = part.toString();
            int eq = n.indexOf('=');
            if (eq > 0 && eq < n.length() - 1) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasMetadataJson(Path metadata) {
        try (var s = Files.list(metadata)) {
            return s.anyMatch(p -> p.getFileName().toString().endsWith(".metadata.json"));
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * A Delta or Iceberg table's current data files, through Drishti Lake's foreign-table reader (the official libraries): the table's folder is
     * opened as the one table of its parent folder, read undated, and every data file it names must be a local file the guard accepts under the root.
     * A table with deleted rows (deletion vectors, delete files) is refused: reading its bare files would show deleted rows.
     */
    private static Listing table(String format, SourceRoots roots, SourceRoots.Access who, String root, Path realRoot, Path folder, String rel) {
        Path parent = folder.getParent();
        String table = folder.getFileName().toString();
        Map<String, String> settings = new java.util.LinkedHashMap<>();
        settings.put("root", parent.toString());
        settings.put("domain", "");
        TableSnapshot snap;
        try (LakeReader lake = com.ash.drishtiplatform.framework.lakehost.LakeReads.open(format, settings)) {
            snap = snapshot(lake, root + ":" + rel, table, List.of(), folder);
            if (snap == null) {
                throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "'" + root + ":" + rel + "' is a " + format + " table with no version yet");
            }
            if (snap.deletes()) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + root + ":" + rel + "' is a " + format + " table with deleted rows (deletion vectors or delete files): "
                        + "it is not read in place, as its bare files still hold the deleted rows; compact it (OPTIMIZE / rewrite) or load it into a lake");
            }
            List<Path> files = new ArrayList<>();
            long size = 0;
            for (LocalDate d : snap.dates()) {
                DayFiles day = snap.day(d).orElse(null);
                if (day == null) {
                    continue;
                }
                for (DataFile f : day.files()) {
                    if (f.format() != com.ash.drishtiplatform.lake.read.FileFormat.PARQUET) {
                        throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + root + ":" + rel + "' holds data files that are not Parquet: only Parquet data files are read in place");
                    }
                    Path local = f.local().orElseThrow(() -> new DrishtiException(ErrorCode.BAD_REQUEST, "'" + root + ":" + rel
                            + "' names a data file outside the local disk: it is not read in place"));
                    Path abs = local.toAbsolutePath().normalize();
                    if (!abs.startsWith(realRoot)) {
                        throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + root + ":" + rel + "' names a data file outside the source root: it is not read");
                    }
                    Path checked = roots.resolve(who, root, realRoot.relativize(abs).toString().replace(java.io.File.separatorChar, '/'));   // every file through the guard
                    if (!Files.isRegularFile(checked, LinkOption.NOFOLLOW_LINKS)) {
                        throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "'" + root + ":" + rel + "' names a data file that is missing: " + name(realRoot, root, abs));
                    }
                    if (!files.contains(checked)) {
                        files.add(checked);
                        size += f.size();
                    }
                }
            }
            java.util.Collections.sort(files);
            boolean hive = files.stream().anyMatch(p -> hivePart(folder.relativize(p)));
            return new Listing(format, List.copyOf(files), hive, size, snap.committed().toEpochMilli(), snap.version());
        } catch (IOException | RuntimeException e) {
            if (e instanceof DrishtiException de) {
                throw de;
            }
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + root + ":" + rel + "' could not be read as a " + format + " table: " + scrub(e.getMessage(), realRoot, root));
        }
    }

    /**
     * The table's newest version, read undated. The shape rule wants an id; only the file list is used here, so a table without identifier fields
     * (any Delta table, most Iceberg ones) is read with its first column as the id, the column taken from a data file's footer, never from the log.
     */
    private static TableSnapshot snapshot(LakeReader lake, String name, String table, List<String> id, Path folder) throws IOException {
        TableShape shape = new TableShape("declared", table, id, ":", null, false, java.time.ZoneOffset.UTC, null, Set.of(), Map.of(), Map.of(), 1, false, false);
        try {
            return lake.foreign(name + (id.isEmpty() ? "" : "#" + id.get(0)), shape).snapshot(com.ash.drishtiplatform.lake.spi.AsOf.LATEST).orElse(null);
        } catch (RuntimeException e) {
            String m = String.valueOf(e.getMessage());
            if (!id.isEmpty() || !m.contains("no id:")) {
                throw e;
            }
            String first = firstColumn(folder);
            if (first == null) {
                throw e;
            }
            return snapshot(lake, name, table, List.of(first), folder);
        }
    }

    /** The first column of the first Parquet file under a table's folder (its data, not its log), or null. */
    private static String firstColumn(Path folder) {
        Path any;
        try (var walk = Files.walk(folder)) {
            any = walk.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS) && p.getFileName().toString().endsWith(".parquet")
                    && !hasHiddenPart(folder.relativize(p))).sorted().findFirst().orElse(null);
        } catch (IOException e) {
            return null;
        }
        if (any == null) {
            return null;
        }
        try (java.sql.Connection c = FileInspector.confined(List.of(any), null)) {
            Map<String, String> cols = FileInspector.schemaOf(c, "parquet", any, false);
            return cols.isEmpty() ? null : cols.keySet().iterator().next();
        } catch (java.sql.SQLException e) {
            return null;
        }
    }

    private static boolean hasHiddenPart(Path relative) {
        for (Path part : relative) {
            String n = part.toString();
            if (n.startsWith(".") || n.startsWith("_")) {
                return true;
            }
        }
        return false;
    }

    /** A library's message with the server's root path replaced by the root's name. */
    static String scrub(String message, Path realRoot, String root) {
        if (message == null) {
            return "unreadable";
        }
        String m = message.lines().findFirst().orElse(message);
        m = m.replace("file:" + realRoot, root + ":").replace(realRoot.toString(), root + ":");
        return m.length() > 300 ? m.substring(0, 300) + "…" : m;
    }
}
