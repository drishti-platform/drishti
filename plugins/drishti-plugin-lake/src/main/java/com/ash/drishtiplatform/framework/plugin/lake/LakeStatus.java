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

import com.ash.drishtiplatform.lake.read.LakeHealth;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** LakeStatus: the health of {@link LakeSourcePlugin}, moved out of it without change of behaviour (i12 S3). */
final class LakeStatus {
    /** What the status says of a lake held in memory: it reads cold (it is in memory already) and the hot memory keeps nothing of it. */
    static final String MEMORY_NOT_MANAGED = "memory lake: not managed";

    /** What the status says of a store over what a feed loads, before its first load. */
    static final String EMPTY_NOT_LOADED = "empty: nothing loaded yet";

    final LakeSourcePlugin p;

    LakeStatus(LakeSourcePlugin p) {
        this.p = p;
    }

    /** In plain words: which lake and tables were looked for, where, and what to do. */
    String unreachable() {
        String which = p.lakeName.isEmpty() ? "this connector's tables" : "lake " + p.lakeName + (p.domain.isEmpty() ? "" : ", tables " + p.domain + ".*");
        return "cannot reach " + p.lake.health(Instant.now()).describe() + ": " + which + ": no such folder. Check config/lakes/" + (p.lakeName.isEmpty() ? "<p.lake>" : p.lakeName)
                + ".yaml, load the pack's data, or see Admin > Connectors (a shared edit may be in force over the file)";
    }


    /**
     * A store that {@code may-be-empty} (what it reads is loaded by a feed a person runs, or written by the server itself, as official results are) before the first load: its folder, on local disk, is
     * not there. A folder that is there and cannot be read, or one in object storage (absent and unreachable look alike), is not this.
     */
    boolean nothingLoadedYet() {
        if (!p.mayBeEmpty || p.root.isEmpty() || (p.root.contains("://") && !p.root.startsWith("file:"))) {
            return false;
        }
        try {
            java.nio.file.Path base = p.root.startsWith("file:") ? java.nio.file.Path.of(java.net.URI.create(p.root)) : java.nio.file.Path.of(p.root);
            return java.nio.file.Files.notExists(p.domain.isEmpty() ? base : base.resolve(p.domain));
        } catch (IllegalArgumentException | java.nio.file.FileSystemNotFoundException e) {
            return false;                                      // not a path this can look at: the status says what the store says
        }
    }

    public com.ash.drishtiplatform.api.engine.Health health() {
        Instant now = Instant.now();
        LakeHealth h = p.lake.health(now);
        String engineName = "engine: " + h.engine();
        if (!h.reachable() && p.memoryOnly) {
            return new com.ash.drishtiplatform.api.engine.Health(com.ash.drishtiplatform.api.engine.Health.State.UP, List.of(h.describe() + " is held in memory only and is empty now: its replenish job refills it (Admin > Lakes)"), now);
        }
        if (!h.reachable() && nothingLoadedYet()) {
            return new com.ash.drishtiplatform.api.engine.Health(com.ash.drishtiplatform.api.engine.Health.State.UP, List.of(EMPTY_NOT_LOADED, engineName), now);
        }
        if (!h.reachable()) {
            return com.ash.drishtiplatform.api.engine.Health.down(now, unreachable(), engineName);
        }
        if (p.tables.isEmpty() && p.mayBeEmpty) {
            // its folder is there (another table of the same folder was written first) but none of its own tables yet: still nothing loaded
            return new com.ash.drishtiplatform.api.engine.Health(com.ash.drishtiplatform.api.engine.Health.State.UP, List.of(EMPTY_NOT_LOADED, engineName), now);
        }
        if (p.tables.isEmpty()) {
            return com.ash.drishtiplatform.api.engine.Health.down(now, "no Delta tables under " + h.describe(), engineName);
        }
        // a pack declared a layout the table does not have: it works, but searches over it read documents
        List<String> notLaidOut = new ArrayList<>();
        p.promoted.forEach((kind, paths) -> {
            try {
                p.lakeTables.layout(kind, null).ifPresent(l -> {
                    int have = p.lakeTables.promotedColumns(kind, l).size();
                    if (have < paths.size()) {
                        notLaidOut.add(kind + " (" + have + " of " + paths.size() + " columns)");
                    }
                });
            } catch (RuntimeException e) {
                // reported by reads
            }
        });
        List<String> notes = new ArrayList<>();
        notes.add(engineName);
        if (p.memoryOnly) {                                 // a lake in memory reads cold by design: the hot memory does not manage it (i12 H7-4)
            notes.add(MEMORY_NOT_MANAGED);
        }
        List<String> hotProblems = p.hotProblems();
        if (!hotProblems.isEmpty()) {                       // the hot memory's trouble: reads go cold, the lake still serves (i12 H12)
            List<String> all = new ArrayList<>();
            if (!p.listings.isEmpty(p.lake.problems())) {   // the lake's own failed reads are never hidden behind the hot memory's
                all.add("cannot read " + p.listings.summary(p.lake.problems(), 5));
            }
            all.add("hot memory: " + String.join("; ", hotProblems));
            all.addAll(notes);
            return com.ash.drishtiplatform.api.engine.Health.degraded(now, all);
        }
        if (!notLaidOut.isEmpty()) {
            notes.add("not laid out as the pack declares: " + String.join(", ", notLaidOut) + "; searches read documents");
        }
        if (!p.listings.isEmpty(p.lake.problems())) {
            // it serves, but reads of these tables and dates failed the last time they were tried: say which, and why
            notes.add(0, "cannot read " + p.listings.summary(p.lake.problems(), 5));
            return com.ash.drishtiplatform.api.engine.Health.degraded(now, notes);
        }
        if (p.dated.enabled()) {
            notes.add(p.dated.summary());
        }
        notes.addAll(h.notes());
        return new com.ash.drishtiplatform.api.engine.Health(com.ash.drishtiplatform.api.engine.Health.State.UP, notes, now);
    }
}
