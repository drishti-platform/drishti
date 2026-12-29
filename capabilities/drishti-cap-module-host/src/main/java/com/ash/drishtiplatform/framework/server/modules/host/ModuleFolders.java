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
package com.ash.drishtiplatform.framework.server.modules.host;

import com.ash.drishtiplatform.framework.common.support.ModuleIdMap;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The upgrade of on-disk folders named after a module id that carried a hyphen before i9f (kernel-internal: it moves directories, so it is
 * not on the module-facing API surface). Each folder moves once, by one rename on the same file system, which is all or nothing: a start that
 * stops half way finds the rest still under the old name and moves it at the next start. A folder under the old id and one under the new id
 * both present are never merged: the start is refused in words naming both.
 */
public final class ModuleFolders {

    private static final Logger LOG = LoggerFactory.getLogger(ModuleFolders.class);

    /**
     * The data-folder parents the upgrade looks in. FROZEN until {@link com.ash.drishtiplatform.framework.common.ReleaseNames#OLD_FORMS_REMOVED_IN} (where it is retired with the old ids): no new
     * entry, emitters write the new form only; a guard test holds the list shrink-only.
     */
    static final List<String> LEGACY_PARENTS = List.of("modules", "compute/modules", "delta", "delta/demo", "iceberg", "files", "lake", "feeds");

    private ModuleFolders() {
    }

    /**
     * The folder of module {@code id} under {@code parent}: when only the folder of an old id exists it is moved to the new name once.
     *
     * @throws IllegalStateException when the folder of an old id and the folder of the new id both exist (nothing is moved)
     */
    public static Path folder(Path parent, String id) {
        Path now = parent.resolve(id);
        for (Map.Entry<String, String> e : ModuleIdMap.all().entrySet()) {
            Path old = parent.resolve(e.getKey());
            if (e.getValue().equals(id) && Files.isDirectory(old)) {
                if (Files.exists(now)) {
                    throw new IllegalStateException(both(old, now));
                }
                move(old, now);
            }
        }
        return now;
    }

    /**
     * Moves every folder named after an old module id that a data folder holds: the module data and compute folders, the lake roots (delta,
     * delta/demo, iceberg, files, lake) and the feed state ({@code feeds}, or the folder {@code DRISHTI_FEEDS} names).
     *
     * @param dataDir the site's data folder
     * @param setting a setting or environment lookup (null answers allowed), for the folders a site relocated
     * @return the moves made, as "old -> new"
     * @throws IllegalStateException with every old and new pair that both exist, when there is any (those moved before it stay moved)
     */
    public static List<String> upgrade(Path dataDir, UnaryOperator<String> setting) {
        List<Path> parents = new ArrayList<>();
        for (String p : LEGACY_PARENTS) {
            parents.add(dataDir.resolve(p));
        }
        String feeds = setting == null ? null : setting.apply("DRISHTI_FEEDS");
        if (feeds != null && !feeds.isBlank()) {
            parents.add(Path.of(feeds.strip()).toAbsolutePath().normalize());
        }
        List<String> moved = new ArrayList<>();
        List<String> clashes = new ArrayList<>();
        for (Path parent : parents.stream().distinct().toList()) {
            if (!Files.isDirectory(parent)) {
                continue;
            }
            for (Map.Entry<String, String> e : new java.util.TreeMap<>(ModuleIdMap.all()).entrySet()) {
                Path old = parent.resolve(e.getKey());
                Path now = parent.resolve(e.getValue());
                if (!Files.isDirectory(old)) {
                    continue;
                }
                if (Files.exists(now)) {
                    clashes.add(both(old, now));
                } else {
                    move(old, now);
                    moved.add(old + " -> " + now);
                }
            }
        }
        if (!clashes.isEmpty()) {
            throw new IllegalStateException("the server cannot start: " + String.join(" ", clashes));
        }
        return moved;
    }

    private static String both(Path old, Path now) {
        return "the folder " + old + " (a module's old id) and the folder " + now + " (its id since the hyphen was retired) both exist. "
                + "Fix: keep the one that holds your data, merge by hand if both do, and remove the other, then start again";
    }

    private static void move(Path old, Path now) {
        try {
            Files.move(old, now, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException ex) {
            throw new UncheckedIOException("cannot move " + old + " to " + now + " (the folder of the module's old id)", ex);
        }
        LOG.info("module folder of an old id moved: {} -> {}", old, now);
    }
}
