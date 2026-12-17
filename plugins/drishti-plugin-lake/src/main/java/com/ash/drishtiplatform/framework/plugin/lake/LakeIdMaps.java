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
package com.ash.drishtiplatform.framework.plugin.lake;

import com.ash.drishtiplatform.framework.lakehost.MappedIdMap;
import com.ash.drishtiplatform.lake.read.DayFiles;
import com.ash.drishtiplatform.lake.read.IdMap;
import com.ash.drishtiplatform.lake.read.TableSnapshot;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import com.ash.drishtiplatform.framework.plugin.lake.LakeSourcePlugin.PartKey;

/** LakeIdMaps: a part of {@link LakeSourcePlugin}, moved out of it without change of behaviour (i12 S3). */
final class LakeIdMaps {
    final LakeSourcePlugin p;

    LakeIdMaps(LakeSourcePlugin p) {
        this.p = p;
    }


    IdMap idMap(String kind, TableSnapshot l, LocalDate date) {
        PartKey key = p.lakeTables.key(kind, l, date);
        IdMap held = LakeDocs.join(loadIdMap(key, kind, l, date));
        if (held instanceof MappedIdMap mm && mm.closed()) {             // its file was pruned or trimmed meanwhile: mapped or read again
            p.idMaps.synchronous().asMap().remove(key, held);
            held = LakeDocs.join(loadIdMap(key, kind, l, date));
        }
        return held;
    }

    /** The index of the file holding {@code id} on {@code date}, or -1; a map released meanwhile (replaced, dropped) is asked again. */
    int fileOf(String kind, TableSnapshot l, LocalDate date, String id) {
        for (int tries = 0;; tries++) {
            try {
                return idMap(kind, l, date).file(id);
            } catch (com.ash.drishtiplatform.framework.common.support.MappedIdFile.Closed e) {
                if (tries >= 3) {
                    throw e;
                }
            }
        }
    }

    /** The date's ids; a map released meanwhile is asked again. */
    String[] idsOf(String kind, TableSnapshot l, LocalDate date) {
        for (int tries = 0;; tries++) {
            try {
                return idMap(kind, l, date).ids();
            } catch (com.ash.drishtiplatform.framework.common.support.MappedIdFile.Closed e) {
                if (tries >= 3) {
                    throw e;
                }
            }
        }
    }

    /** An id map leaving the cache releases its mapping (once its readers are done): a deleted file never stays mapped. */
    static void unmap(IdMap m) {
        if (m instanceof MappedIdMap mm) {
            mm.close();
        }
    }

    java.util.concurrent.CompletableFuture<IdMap> loadIdMap(PartKey key, String kind, TableSnapshot l, LocalDate date) {
        return p.idMaps.get(key, k -> {
            long started = System.nanoTime();
            java.nio.file.Path file = p.idMapDir == null ? null : p.idMapDir.resolve(safeName(kind))
                    .resolve((date == LocalDate.MIN ? "undated" : date.toString()) + "@" + diskStamp(key) + ".idmap");
            IdMap m = file == null ? null : MappedIdMap.open(file);   // written before (by this run or an earlier one)
            String how = "mapped from disk";
            if (m != null) {
                p.mappedFromDisk.incrementAndGet();
            }
            if (m == null) {
                try {
                    m = l.ids(date);
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
                how = "read";
                if (file != null) {
                    try {
                        m = MappedIdMap.write(m, file);
                        how = "read, mapped to disk";
                        pruneOtherFiles(file, p.idMapFolder);
                        p.idMapFolder.trim(file);                         // never this map, nor another in use
                    } catch (java.io.IOException | RuntimeException e) {
                        LakeSourcePlugin.LOG.debug("{}: id map of {} {} kept in the heap: {}", p.sourceName, kind, date, e.toString());
                    }
                }
            }
            // one line per large table and date, when it is first read (the rest at DEBUG): the Parquet reader's per-record lines are off (application.yaml)
            LakeSourcePlugin.LOG.atLevel(m.size() >= LakeSourcePlugin.ANNOUNCE_IDS ? org.slf4j.event.Level.INFO : org.slf4j.event.Level.DEBUG).log("{}: {} {} loaded ({}), {} ids in {} files ({} ms)", p.sourceName, kind, date == LocalDate.MIN ? "(no dates)" : date,
                    how, String.format("%,d", m.size()), LakeTables.fileCount(l, date), (System.nanoTime() - started) / 1_000_000);
            return m;
        });
    }

    /**
     * The day's name on disk: its files' stamp, and, where the snapshot carries deletion vectors or delete files (the stamp does not see
     * them), a digest of the version too. A commit of another date leaves it alone, so a map or document read before a restart serves again.
     */
    static String diskStamp(PartKey k) {
        if (k.deletes().isEmpty()) {
            return k.dayStamp();
        }
        java.security.MessageDigest md = com.ash.drishtiplatform.tools.codec.Hashes.sha256();
        com.ash.drishtiplatform.tools.codec.Hashes.update(md, k.deletes());
        return k.dayStamp() + "-" + com.ash.drishtiplatform.tools.codec.Hashes.hex(md).substring(0, 8);
    }

    static String diskStamp(TableSnapshot l, LocalDate date) {
        return diskStamp(new PartKey("", "", date, l.day(date).map(DayFiles::stamp).orElse(""), "", l.deletes() ? l.version() + "@" + l.committed().toEpochMilli() : ""));
    }

    /**
     * The same date's maps of other files go (a new commit of that date made them unused): a mapped one is unmapped once its readers are
     * done, then deleted; each is dropped through {@code folder} ("replaced" on Admin -> Caches).
     */
    static void pruneOtherFiles(java.nio.file.Path file, com.ash.drishtiplatform.framework.common.support.IdMapFolder folder) {
        String prefix = file.getFileName().toString();
        prefix = prefix.substring(0, prefix.indexOf('@') + 1);
        try (var files = java.nio.file.Files.list(file.getParent())) {
            for (java.nio.file.Path other : files.filter(p -> !p.equals(file)).toList()) {
                String name = other.getFileName().toString();
                if (name.startsWith(prefix) && name.endsWith(".idmap")) {
                    if (folder != null) {
                        folder.drop(other, com.ash.drishtiplatform.framework.common.support.IdMapFolder.Drop.REPLACED);
                    } else {
                        com.ash.drishtiplatform.framework.common.support.MappedIdFile.release(other, true);
                    }
                }
            }
        } catch (java.io.IOException e) {
            // nothing to prune
        }
    }

    /** At start (nothing mapped yet): per kind and date only the newest map stays, by the time it was last written. */
    static void sweepDays(java.nio.file.Path root) {
        if (root == null || !java.nio.file.Files.isDirectory(root)) {
            return;
        }
        try (var kinds = java.nio.file.Files.list(root)) {
            for (java.nio.file.Path kind : kinds.filter(java.nio.file.Files::isDirectory).toList()) {
                Map<String, java.nio.file.Path> newest = new java.util.HashMap<>();
                try (var fs = java.nio.file.Files.list(kind)) {
                    for (java.nio.file.Path f : fs.filter(p -> p.getFileName().toString().endsWith(".idmap")).toList()) {
                        String n = f.getFileName().toString();
                        String day = n.contains("@") ? n.substring(0, n.indexOf('@')) : n;
                        java.nio.file.Path other = newest.get(day);
                        if (other == null) {
                            newest.put(day, f);
                        } else {
                            boolean newer = java.nio.file.Files.getLastModifiedTime(f).compareTo(java.nio.file.Files.getLastModifiedTime(other)) > 0;
                            java.nio.file.Files.deleteIfExists(newer ? other : f);
                            if (newer) {
                                newest.put(day, f);
                            }
                        }
                    }
                }
            }
        } catch (java.io.IOException | java.io.UncheckedIOException e) {
            // nothing to sweep
        }
    }

    /** A kind's name as a folder name. */
    static String safeName(String kind) {
        return kind.replaceAll("[^A-Za-z0-9._-]", "_");
    }

    /**
     * The id map files of older versions of the table go (a new load made them unused), all but the newest version before
     * {@code versionDir}'s: a request started on it finishes (2.9.7). A file still mapped is unmapped first, once its readers are done, and
     * deleted then (before 2.9.7 it was deleted while mapped: its disk stayed held on Linux, the delete failed on Windows).
     */
    static void pruneOtherVersions(java.nio.file.Path versionDir) {
        pruneOtherVersions(versionDir, null);
    }

    /** As {@link #pruneOtherVersions(java.nio.file.Path)}, each map dropped through {@code folder} ("replaced (new version)" on Admin -> Caches). */
    static void pruneOtherVersions(java.nio.file.Path versionDir, com.ash.drishtiplatform.framework.common.support.IdMapFolder folder) {
        List<java.nio.file.Path> others;
        try (var dirs = java.nio.file.Files.list(versionDir.getParent())) {
            others = dirs.filter(d -> !d.equals(versionDir) && java.nio.file.Files.isDirectory(d)).sorted(LakeIdMaps::newerFirst).toList();
        } catch (java.io.IOException e) {
            return;                                                    // nothing to prune
        }
        long mine = versionOf(versionDir);
        boolean keptPrevious = false;
        for (java.nio.file.Path other : others) {
            if (!keptPrevious && versionOf(other) < mine) {
                keptPrevious = true;                                   // the version just before this one stays
                continue;
            }
            deleteVersion(other, folder);
        }
    }

    /** A version folder's table version ({@code <version>@<timestamp>}), -1 when it is not one. */
    static long versionOf(java.nio.file.Path dir) {
        String n = dir.getFileName().toString();
        int at = n.indexOf('@');
        try {
            return Long.parseLong(at < 0 ? n : n.substring(0, at));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    static int newerFirst(java.nio.file.Path a, java.nio.file.Path b) {
        return Long.compare(versionOf(b), versionOf(a));
    }

    static void deleteVersion(java.nio.file.Path dir, com.ash.drishtiplatform.framework.common.support.IdMapFolder folder) {
        try (var files = java.nio.file.Files.walk(dir)) {
            for (java.nio.file.Path f : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                if (java.nio.file.Files.isDirectory(f)) {
                    try {
                        java.nio.file.Files.deleteIfExists(f);
                    } catch (java.io.IOException e) {
                        // a file inside still waits for its readers: the next prune or sweep removes the folder
                    }
                } else if (folder != null && f.getFileName().toString().endsWith(".idmap")) {
                    folder.drop(f, com.ash.drishtiplatform.framework.common.support.IdMapFolder.Drop.REPLACED);   // unmapped, then deleted (tried again when that fails)
                } else {
                    com.ash.drishtiplatform.framework.common.support.MappedIdFile.release(f, true);
                }
            }
        } catch (java.io.IOException | java.io.UncheckedIOException e) {
            // removed at a later load or start
        }
    }

    /**
     * At start: per kind, every version folder but the newest two goes (nothing is mapped yet), half-written files go, and the folder is
     * brought under its cap.
     */
    static void sweepIdMaps(java.nio.file.Path root, long maxBytes) {
        sweepVersions(root);
        com.ash.drishtiplatform.framework.common.support.MappedIdFile.trim(root, maxBytes, null);
    }

    /** At start: per kind, every version folder but the newest two goes (nothing is mapped yet). */
    static void sweepVersions(java.nio.file.Path root) {
        if (root == null || !java.nio.file.Files.isDirectory(root)) {
            return;
        }
        try (var kinds = java.nio.file.Files.list(root)) {
            for (java.nio.file.Path kind : kinds.filter(java.nio.file.Files::isDirectory).toList()) {
                List<java.nio.file.Path> versions;
                try (var vs = java.nio.file.Files.list(kind)) {
                    versions = vs.filter(java.nio.file.Files::isDirectory).sorted(LakeIdMaps::newerFirst).toList();
                }
                for (java.nio.file.Path old : versions.subList(Math.min(2, versions.size()), versions.size())) {
                    deleteVersion(old, null);
                }
            }
        } catch (java.io.IOException | java.io.UncheckedIOException e) {
            // nothing to sweep
        }
    }
}
