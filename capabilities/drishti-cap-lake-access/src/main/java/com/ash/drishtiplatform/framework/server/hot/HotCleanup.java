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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleSupplier;

/**
 * Clean-up of RAM and hot files, never the lake (i12 hybrid memory design section 7). Rules, at start and every {@code cleanup.interval}:
 * (1) {@code building/*.part} of no build in flight; (2) a file of a date that has a newer current entry, once unleased; (3) a file of a date
 * outside the window, older than {@code cleanup.grace}, not pinned; (4) the disk budget by least-recently-used ({@code disk.max-gb},
 * {@code disk.min-free-pct}): ON_DISK files first, then unpinned MAPPED dates outside RESIDENT, never a leased or pinned one. Every delete
 * of a hot file goes through {@link HotMemoryService#deleteFile}, under its target's monitor; a name that is none of these shapes is reported, not deleted. The walk never follows a link.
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
            if (depth == 2 && rel.getName(0).toString().equals("building") && name.endsWith(".part")) {
                String rule = svc.activeParts().contains(abs) ? null : "stale .part";
                if (rule != null) {
                    deletePart(f, rule, n, bytes, refused);
                }
            } else if ((depth == 4 || depth == 5) && name.endsWith(".hot")) {
                String variant = depth == 5 ? rel.getName(3).toString() : "";
                HotMemoryService.Target t = svc.targets().get(rel.getName(1).toString());
                LocalDate date = parse(rel.getName(2).toString());
                if (t == null || !t.spec.module().equals(rel.getName(0).toString()) || date == null || !HotPaths.validVariant(variant)) {
                    unknown.add(rel.toString());
                } else {
                    boolean old = svc.outsideWindow(t, date) && ageMs(f, now) > graceMs;   // asked before the target's monitor: it may read the store's dates
                    hotFile(t, new HotMemoryService.Key(date, variant), abs, atStart && LEGACY_NAME.matcher(name).matches(), old, n, bytes, refused);
                }
            } else if (!rel.getName(0).toString().equals("state") && !rel.toString().equals(HotFolderLock.FILE)) {   // the warm-up's last-run date and the folder's lock: ours, left alone
                unknown.add(rel.toString());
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

    /** Rules 2 and 3 for one {@code .hot} file: whether it goes is decided and done in one step under the target's monitor. */
    private void hotFile(HotMemoryService.Target t, HotMemoryService.Key key, Path file, boolean legacy, boolean old, int[] n, long[] bytes, List<String> refused) {
        synchronized (t) {
            if (t.claims.contains(file) || t.inUse(file)) {
                return;                                              // being built or reused, current, or still read
            }
            String rule = null;
            if (legacy) {
                rule = "legacy name: a 16-character digest, never reused since files carry the whole digest";
            } else if (t.entries.containsKey(key)) {
                rule = "replaced: the date has a newer file";
            } else if (t.leftBehind.containsKey(file)) {
                rule = "left behind by a delete that failed";
            } else if (old && !t.pins.containsKey(key.date())) {
                rule = "outside the window, older than the grace";
            }
            if (rule != null) {
                t.onDisk.removeIf(e -> e.file.equals(file));
                count(file, svc.deleteFile(t, file), rule, n, bytes, refused);
            }
        }
    }

    /** Rule 4: under {@code disk.max-gb} and above {@code disk.min-free-pct}, least recently used first; never leased, never pinned. */
    private void budget(boolean force, int[] n, long[] bytes, List<String> refused) {
        HotConfig c = svc.config();
        long cap = c.diskMaxGb() <= 0 ? Long.MAX_VALUE : (long) (c.diskMaxGb() * (1L << 30));   // 0: no byte cap, the free-space floor only (ruling 5)
        List<Cand> cands = new ArrayList<>();
        Map<Path, Long> sizes = new HashMap<>();                     // by file: one that two entries name is on disk once
        for (HotMemoryService.Target t : svc.targets().values()) {
            for (HotEntry e : t.all()) {
                sizes.put(e.file, e.bytes);
                if (t.pins.containsKey(e.date)) {
                    continue;
                }
                if (e.state == HotEntry.State.ON_DISK) {
                    cands.add(new Cand(t, e, 0, e.lastUsedMillis));
                } else if (e.state == HotEntry.State.MAPPED && e.leases() == 0 && svc.outsideWindow(t, e.date)) {   // an in-window file is never evicted by the cap
                    cands.add(new Cand(t, e, 1, e.lastUsedMillis));
                }
            }
        }
        long total = sizes.values().stream().mapToLong(Long::longValue).sum();
        cands.sort(Comparator.comparingInt((Cand x) -> x.rank).thenComparingLong(x -> x.used));   // ON_DISK first, then MAPPED, each by LRU
        for (Cand x : cands) {
            boolean over = total > cap || freePct.getAsDouble() < c.diskMinFreePct() || force && x.rank == 0;   // forced (disk full): every unpinned ON_DISK file goes
            if (!over) {
                break;
            }
            HotMemoryService.Freed freed;
            if (x.rank == 1) {
                if (!x.t.leave(x.e, true) || !x.e.retire()) {
                    continue;                                        // replaced meanwhile, or a reader took it: its file goes with the last lease
                }
                freed = svc.end(x.t, x.e);
            } else {
                synchronized (x.t) {
                    if (x.t.claims.contains(x.e.file) || x.t.pins.containsKey(x.e.date) || !x.t.onDisk.remove(x.e)) {
                        continue;                                    // a build reuses it, it was pinned, or it is an entry's file again
                    }
                    freed = svc.deleteFile(x.t, x.e.file);
                }
            }
            count(x.e.file, freed, "disk budget (least recently used)", n, bytes, refused);
            total -= freed.deleted() ? x.e.bytes : 0;
            if (freed.failure() != null) {
                break;
            }
        }
    }

    private record Cand(HotMemoryService.Target t, HotEntry e, int rank, long used) {
    }

    private void deletePart(Path f, String rule, int[] n, long[] bytes, List<String> refused) {
        if (svc.closed()) {
            return;
        }
        try {
            count(f, new HotMemoryService.Freed(true, svc.paths().delete(f), null), rule, n, bytes, refused);
        } catch (IOException e) {
            refused.add(e.getMessage());
        }
    }

    private void count(Path f, HotMemoryService.Freed freed, String rule, int[] n, long[] bytes, List<String> refused) {
        if (freed.deleted()) {
            n[0]++;
            bytes[0] += freed.bytes();
            svc.audit("hot clean-up deleted " + svc.paths().root().relativize(f.toAbsolutePath().normalize()) + " (" + freed.bytes() + " bytes): " + rule);
        } else if (freed.failure() != null) {
            refused.add(String.valueOf(freed.failure().getMessage()));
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
