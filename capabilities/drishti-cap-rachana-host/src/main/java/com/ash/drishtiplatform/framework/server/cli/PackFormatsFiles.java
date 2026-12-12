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
package com.ash.drishtiplatform.framework.server.cli;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * The packs' own format names ({@code config/formats.yaml}) for the headless {@code sutra} tool: the server reads them from every pack it
 * serves ({@code drishti.rachana.pack-formats-files}); a command line that names a pack folder, or a Sutra file inside one, reads the
 * same files, so {@code sutra lint} accepts exactly the names the server does. The pack named, then the packs it {@code extends:}
 * (found beside it, or in a sibling module's {@code packs/} folder), each one's {@code config/formats.yaml} when it has one.
 */
final class PackFormatsFiles {

    private PackFormatsFiles() {
    }

    /** The formats files of the packs the paths name or sit in, and of the packs those extend; empty when no path is in a pack. */
    static List<String> of(List<Path> paths) throws IOException {
        Set<Path> packs = new LinkedHashSet<>();
        for (Path p : paths) {
            Path pack = packOf(p);
            if (pack != null) {
                packs.add(pack);
            }
        }
        List<String> files = new ArrayList<>();
        Set<Path> seen = new LinkedHashSet<>();
        ArrayDeque<Path> todo = new ArrayDeque<>(packs);
        while (!todo.isEmpty()) {
            Path pack = todo.poll();
            if (!seen.add(pack)) {
                continue;
            }
            Path f = pack.resolve("config").resolve("formats.yaml");
            if (Files.isRegularFile(f)) {
                files.add(0, f.toString());                       // a parent's names first: the extending pack's own names win
            }
            for (String name : extendsOf(pack)) {
                Path parent = find(pack, name);
                if (parent != null) {
                    todo.add(parent);
                }
            }
        }
        return files;
    }

    /** The pack folder (one with a pack.yaml) that is the path or holds it, at most six levels up; null when there is none. */
    private static Path packOf(Path path) {
        Path p = path.toAbsolutePath().normalize();
        for (int i = 0; p != null && i < 7; i++, p = p.getParent()) {
            if (Files.isDirectory(p) && Files.isRegularFile(p.resolve("pack.yaml"))) {
                return p;
            }
        }
        return null;
    }

    /** The names under {@code extends:} of the pack's pack.yaml, as a list or inline. */
    private static List<String> extendsOf(Path pack) throws IOException {
        List<String> out = new ArrayList<>();
        boolean in = false;
        for (String line : Files.readAllLines(pack.resolve("pack.yaml"))) {
            String t = line.strip();
            if (line.startsWith("extends:")) {
                in = true;
                for (String n : t.substring("extends:".length()).replaceAll("[\\[\\]]", "").split(",")) {
                    if (!n.isBlank()) {
                        out.add(n.strip());
                    }
                }
            } else if (in && t.startsWith("- ")) {
                out.add(t.substring(2).strip());
            } else if (in && !t.isEmpty() && !t.startsWith("#")) {
                in = false;
            }
        }
        return out;
    }

    /** The pack folder of that name: beside this one, else {@code <modules>/<module>/packs/<name>} of a sibling module. */
    private static Path find(Path pack, String name) throws IOException {
        Path packs = pack.getParent();
        if (packs == null) {
            return null;
        }
        if (Files.isRegularFile(packs.resolve(name).resolve("pack.yaml"))) {
            return packs.resolve(name);
        }
        Path modules = packs.getParent() == null ? null : packs.getParent().getParent();
        if (modules == null || !Files.isDirectory(modules)) {
            return null;
        }
        try (Stream<Path> m = Files.list(modules)) {
            return m.map(x -> x.resolve("packs").resolve(name)).filter(x -> Files.isRegularFile(x.resolve("pack.yaml"))).sorted().findFirst().orElse(null);
        }
    }
}
