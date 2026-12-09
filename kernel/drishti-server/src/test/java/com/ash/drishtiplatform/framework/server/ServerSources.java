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

import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Where the server's main sources are: the server's own folder and the folder of every capability jar ({@code capabilities/drishti-cap-*}). The
 * guards that read the server's code read it through here, so a package that moves between capabilities (or into the server) stays read.
 */
public final class ServerSources {

    private static final String JAVA = "src/main/java/com/ash/drishtiplatform/framework/server";

    private ServerSources() {
    }

    /** Every folder that holds a part of {@code com.ash.drishtiplatform.framework.server}: the server's, then each capability's, by name. */
    public static List<Path> roots() throws IOException {
        Path repo = Path.of(TestRoots.repo());
        List<Path> out = new ArrayList<>();
        Path caps = repo.resolve("capabilities");
        if (Files.isDirectory(caps)) {
            try (Stream<Path> s = Files.list(caps)) {
                s.filter(p -> p.getFileName().toString().startsWith("drishti-cap-")).sorted().map(p -> p.resolve(JAVA)).filter(Files::isDirectory).forEach(out::add);
            }
        }
        out.add(repo.resolve("kernel").resolve("drishti-server").resolve(JAVA));
        return out;
    }

    /** The root that holds this file or folder (path relative to the server package, such as {@code security/Entitlements.java}), or the server's own root. */
    public static Path root(String rel) throws IOException {
        List<Path> roots = roots();
        for (Path r : roots) {
            if (Files.exists(r.resolve(rel))) {
                return r;
            }
        }
        return roots.get(roots.size() - 1);
    }

    /** The file or folder of the server package, wherever it lives now. */
    public static Path resolve(String rel) throws IOException {
        return root(rel).resolve(rel);
    }

    /** Every {@code .java} file of the server package, sorted by path relative to its root. */
    public static List<Path> files() throws IOException {
        List<Path> out = new ArrayList<>();
        for (Path r : roots()) {
            try (Stream<Path> s = Files.walk(r)) {
                s.filter(p -> p.toString().endsWith(".java")).forEach(out::add);
            }
        }
        out.sort((a, b) -> relative(a).compareTo(relative(b)));
        return out;
    }

    /** A file's path relative to the server package, with {@code /} (the key the guards and their baselines use). */
    public static String relative(Path file) {
        String s = file.toString().replace('\\', '/');
        int i = s.indexOf("/framework/server/");
        return s.substring(i + "/framework/server/".length());
    }

    /** The names of the package folders of the server package (the first level), across every root. */
    public static List<String> packageDirs() throws IOException {
        List<String> out = new ArrayList<>();
        for (Path r : roots()) {
            try (Stream<Path> s = Files.list(r)) {
                s.filter(Files::isDirectory).map(p -> p.getFileName().toString()).filter(n -> !out.contains(n)).forEach(out::add);
            }
        }
        return out;
    }
}
