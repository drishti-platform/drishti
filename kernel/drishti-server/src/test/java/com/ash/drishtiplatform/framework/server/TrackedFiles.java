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
package com.ash.drishtiplatform.framework.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * The files a source-scanning guard may read: the files git tracks, never the data folder. A drill part that is shed or aborted leaves its
 * temporary clone under {@code data/tmp}; a scanner that walked the repository read it and failed the next gate. In a tree with no
 * {@code .git} (a drill copy) the walk skips {@code data}, {@code target}, {@code node_modules} and the hidden folders of the top level.
 */
public final class TrackedFiles {

    private static final Set<String> SKIPPED_TOP = Set.of("data", "target", "node_modules");

    private TrackedFiles() {
    }

    /** Every file of the repository ending in {@code suffix}: tracked ones (git), else the walk without data/. Absolute paths. */
    public static List<Path> withSuffix(Path repo, String suffix) throws IOException {
        List<Path> tracked = gitTracked(repo, suffix);
        if (tracked != null) {
            return tracked;
        }
        try (Stream<Path> s = Files.walk(repo)) {
            return s.filter(p -> p.toString().endsWith(suffix)).filter(p -> {
                String first = repo.relativize(p).getName(0).toString();
                return !SKIPPED_TOP.contains(first) && !first.startsWith(".");
            }).toList();
        }
    }

    private static List<Path> gitTracked(Path repo, String suffix) {
        if (!Files.exists(repo.resolve(".git"))) {
            return null;
        }
        try {
            Process p = new ProcessBuilder("git", "-C", repo.toString(), "ls-files", "-z", "--", "*" + suffix)
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            byte[] out = p.getInputStream().readAllBytes();
            if (!p.waitFor(60, TimeUnit.SECONDS) || p.exitValue() != 0) {
                return null;
            }
            List<Path> files = new ArrayList<>();
            for (String name : new String(out, StandardCharsets.UTF_8).split("\0")) {
                Path f = repo.resolve(name);
                if (!name.isEmpty() && Files.isRegularFile(f)) {
                    files.add(f);
                }
            }
            return files;
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }
}
