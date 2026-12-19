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
package com.ash.drishtiplatform.framework.server.hot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.DoubleSupplier;

/**
 * Clean-up of RAM and hot files, never the lake (i12 hybrid memory design section 7). Rules, at start and every {@code cleanup.interval}:
 * (1) {@code building/*.part} of no build in flight; (2) a file of a date that has a newer current entry, once unleased; (3) a file of a date
 * outside the window, older than {@code cleanup.grace}, not pinned; (4) the disk budget by least-recently-used ({@code disk.max-gb},
 * {@code disk.min-free-pct}): ON_DISK files first, then unpinned MAPPED dates outside RESIDENT, never a leased or pinned one. Every delete
 * goes through {@link HotPaths#delete}; a name that is none of these shapes is reported, not deleted. The walk never follows a link.
 */
final class HotCleanup {

    /** What one sweep did: deleted files, the refusals and the names it did not understand, all in words. */
    record Result(int deleted, long bytes, List<String> refused, List<String> unknown) {
    }

    /** A hot file named before the whole-digest naming ({@code <format>-<16 characters>.hot}): no digest names it any more, so it is never reused. */
    private static final java.util.regex.Pattern LEGACY_NAME = java.util.regex.Pattern.compile(".+-[A-Za-z0-9]{16}\\.hot");

    private final HotMemoryService svc;
    private final DoubleSupplier freePct;

    HotCleanup(HotMemoryService svc, DoubleSupplier freePct) {
        this.svc = svc;
        this.freePct = freePct;
    }

    static DoubleSupplier freeOf(Path root) {
        return () -> {
            try {
                var fs = Files.getFileStore(root);
                return fs.getTotalSpace() == 0 ? 100.0 : 100.0 * fs.getUsableSpace() / fs.getTotalSpace();
            } catch (IOException e) {
                return 100.0;
            }
        };
    }

    Result sweep(boolean atStart, boolean forceBudget) {
        HotPaths paths = svc.paths();
        Instant now = svc.clock().instant();
        long graceMs = svc.config().cleanupGrace().toMillis();
        int[] n = {0};
        long[] bytes = {0};
        List<String> refused = new ArrayList<>();
        List<String> unknown = new ArrayList<>();
        Set<Path> live = new HashSet<>();
        svc.targets().values().forEach(t -> {
            t.entries.values().forEach(e -> live.add(e.file.toAbsolutePath().normalize()));
            t.closing.forEach(e -> live.add(e.file.toAbsolutePath().normalize()));   // a leased file is never deleted
            synchronized (t) {
                t.onDisk.forEach(e -> live.add(e.file.toAbsolutePath().normalize()));
            }
        });
        Set<Path> entryFiles = new HashSet<>();
        svc.targets().values().forEach(t -> {
            t.entries.values().forEach(e -> entryFiles.add(e.file.toAbsolutePath().normalize()));
            t.closing.forEach(e -> entryFiles.add(e.file.toAbsolutePath().normalize()));
        });
        List<Path> files = new ArrayList<>();
        try {
            Files.walkFileTree(paths.root(), java.util.Set.of(), Integer.MAX_VALUE, new HotPaths.GoneIsFine() {
                @Override
                public java.nio.file.FileVisitResult visitFile(Path f, BasicFileAttributes a) {
                    files.add(f);                                    // a symbolic link is a file here: judged, never followed
                    return java.nio.file.FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException e) {
            refused.add("walk of " + paths.root() + " failed: " + e.getMessage());
        }
        // rules 1 to 3
        for (Path f : files) {
            Path rel = paths.root().relativize(f);
            int depth = rel.getNameCount();
            String name = f.getFileName().toString();
            Path abs = f.toAbsolutePath().normalize();
            String rule = null;
            if (depth == 2 && rel.getName(0).toString().equals("building") && name.endsWith(".part")) {
                rule = svc.activeParts().contains(abs) && !atStart ? null : "stale .part";
            } else if ((depth == 4 || depth == 5) && name.endsWith(".hot")) {
                String variant = depth == 5 ? rel.getName(3).toString() : "";
                HotMemoryService.Target t = svc.targets().get(rel.getName(1).toString());
                LocalDate date = parse(rel.getName(2).toString());
                if (t == null || !t.spec.module().equals(rel.getName(0).toString()) || date == null || !HotPaths.validVariant(variant)) {
                    unknown.add(rel.toString());
                } else if (!live.contains(abs)) {
                    HotEntry cur = t.get(date, variant);
                    if (atStart && LEGACY_NAME.matcher(name).matches()) {
                        rule = "legacy name: a 16-character digest, never reused since files carry the whole digest";
                    } else if (cur != null) {
                        rule = "replaced: the date has a newer file";
                    } else if (svc.outsideWindow(t, date) && ageMs(f, now) > graceMs) {
                        rule = "outside the window, older than the grace";
                    }
                } else if (!entryFiles.contains(abs)) {
                    HotEntry gone = svc.onDiskEntry(t, abs);
                    if (gone != null && !gone.pinned && svc.outsideWindow(t, date) && ageMs(f, now) > graceMs) {
                        rule = "outside the window, older than the grace";
                    }
                }
            } else if (!rel.getName(0).toString().equals("state")) {   // state/ holds the warm-up's last-run date: ours, left alone
                unknown.add(rel.toString());
            }
            if (rule != null) {
                delete(f, rule, n, bytes, refused);
            }
        }
        budget(forceBudget, n, bytes, refused);
        try {
            paths.removeEmptyFolders();
        } catch (IOException e) {
            refused.add("empty folders: " + e.getMessage());
        }
        if (n[0] > 0 || !refused.isEmpty()) {
            svc.audit("hot clean-up" + (atStart ? " at start" : "") + ": " + n[0] + " files, " + bytes[0] + " bytes, " + refused.size() + " refused");
        }
        return new Result(n[0], bytes[0], refused, unknown);
    }

    /** Rule 4: under {@code disk.max-gb} and above {@code disk.min-free-pct}, least recently used first; never leased, never pinned. */
    private void budget(boolean force, int[] n, long[] bytes, List<String> refused) {
        HotConfig c = svc.config();
        long cap = c.diskMaxGb() <= 0 ? Long.MAX_VALUE : (long) (c.diskMaxGb() * (1L << 30));   // 0: no byte cap, the free-space floor only (ruling 5)
        List<Cand> cands = new ArrayList<>();
        long total = 0;
        for (HotMemoryService.Target t : svc.targets().values()) {
            for (HotEntry e : t.entries.values()) {
                total += e.bytes;
                if (e.state == HotEntry.State.MAPPED && !e.pinned && e.leases() == 0 && svc.outsideWindow(t, e.date)) {   // an in-window file is never evicted by the cap
                    cands.add(new Cand(t, e, 1, e.lastUsedMillis));
                }
            }
            synchronized (t) {
                for (HotEntry e : t.onDisk) {
                    total += e.bytes;
                    if (!e.pinned) {
                        cands.add(new Cand(t, e, 0, e.lastUsedMillis));
                    }
                }
            }
        }
        cands.sort(Comparator.comparingInt((Cand x) -> x.rank).thenComparingLong(x -> x.used));   // ON_DISK first, then MAPPED, each by LRU
        for (Cand x : cands) {
            boolean over = total > cap || freePct.getAsDouble() < c.diskMinFreePct() || force && x.rank == 0;   // forced (disk full): every unpinned ON_DISK file goes
            if (!over) {
                break;
            }
            if (x.rank == 1) {
                if (!svc.targets().get(x.t.spec.target()).entries.remove(x.e.key(), x.e)) {
                    continue;
                }
                x.e.deletePending = true;
                x.t.closing.add(x.e);
                if (!x.e.retire()) {
                    continue;                                        // a reader took it meanwhile: its file goes with the last lease
                }
                x.t.closing.remove(x.e);
                svc.unmap(x.e);
            } else {
                synchronized (x.t) {
                    x.t.onDisk.remove(x.e);
                }
            }
            long before = bytes[0];
            delete(x.e.file, "disk budget (least recently used)", n, bytes, refused);
            total -= x.e.bytes;
            if (bytes[0] == before && x.e.bytes > 0 && !refused.isEmpty()) {
                break;
            }
        }
    }

    private record Cand(HotMemoryService.Target t, HotEntry e, int rank, long used) {
    }

    private void delete(Path f, String rule, int[] n, long[] bytes, List<String> refused) {
        try {
            long b = svc.paths().delete(f);
            n[0]++;
            bytes[0] += b;
            svc.audit("hot clean-up deleted " + svc.paths().root().relativize(f.toAbsolutePath().normalize()) + " (" + b + " bytes): " + rule);
        } catch (IOException e) {
            refused.add(e.getMessage());
        }
    }

    private static long ageMs(Path f, Instant now) {
        try {
            return now.toEpochMilli() - Files.readAttributes(f, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).lastModifiedTime().toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    private static LocalDate parse(String s) {
        try {
            return LocalDate.parse(s);
        } catch (RuntimeException e) {
            return null;
        }
    }

}
