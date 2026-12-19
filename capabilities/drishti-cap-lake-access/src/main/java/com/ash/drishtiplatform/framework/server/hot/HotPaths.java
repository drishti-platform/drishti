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
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The ONE place a hot file is named and deleted (i12 hybrid memory design H9). Every delete of the hot-memory service goes through
 * {@link #delete(Path)}, which resolves the real path (symbolic links and {@code ..} included) and refuses anything not strictly under the
 * hot folder. The constructor refuses a hot folder that equals, lies inside or is a parent of any forbidden root (a lake root, the data
 * tmp folder, the id-map folder). The service holds no table writer at all: this guard is the second line.
 */
public final class HotPaths {

    private final Path root;
    private final List<Path> forbidden;

    /**
     * @param hotDir    the hot folder (created if missing)
     * @param forbidden folders that must never overlap it (lake roots and the like); missing ones are compared by their absolute path
     */
    public HotPaths(Path hotDir, List<Path> forbidden) throws IOException {
        Files.createDirectories(hotDir);
        this.root = hotDir.toRealPath();
        this.forbidden = forbidden.stream().map(HotPaths::real).toList();
        for (Path f : this.forbidden) {
            if (root.equals(f) || root.startsWith(f) || f.startsWith(root)) {
                throw new HotPathRefused("the hot folder " + root + " overlaps " + f + " (a lake root, the data tmp folder or the id-map folder): "
                        + "set drishti.hot.dir to a folder of its own");
            }
        }
    }

    /** The hot folder, resolved (real path). */
    public Path root() {
        return root;
    }

    /** A variant (a currency, a shard): 1 to 32 of lower-case letters, digits and dash; {@code ""} is the base book. */
    public static boolean validVariant(String v) {
        return v.isEmpty() || v.matches("[a-z0-9-]{1,32}");
    }

    /** The folder of one (module, target, date), and of its variant when it has one: {@code <date>/<variant>/}. */
    public Path folder(String module, String target, LocalDate date, String variant) {
        if (!validVariant(variant)) {
            throw new IllegalArgumentException("a hot variant is 1 to 32 of a-z, 0-9 and dash, not " + variant);
        }
        Path d = root.resolve(module).resolve(target).resolve(date.toString());
        return variant.isEmpty() ? d : d.resolve(variant);
    }

    public Path folder(String module, String target, LocalDate date) {
        return folder(module, target, date, "");
    }

    /** A new temporary build file under {@code building/}. */
    public Path newPart() throws IOException {
        Path dir = root.resolve("building");
        Files.createDirectories(dir);
        return dir.resolve(UUID.randomUUID() + ".part");
    }

    /** True when the path resolves strictly under the hot folder. */
    public boolean contains(Path p) {
        Path r = real(p);
        return r.startsWith(root) && !r.equals(root);
    }

    /** Deletes one file or one folder tree under the hot folder; refuses anything else. Returns the bytes freed. */
    public long delete(Path p) throws IOException {
        if (!contains(p)) {
            throw new HotPathRefused("refused: " + p + " is not under the hot folder " + root);
        }
        if (Files.isSymbolicLink(p)) {
            Files.delete(p);                                        // the link only, never what it points to
            return 0;
        }
        if (!Files.exists(p)) {
            return 0;
        }
        long[] bytes = {0};
        Files.walkFileTree(p, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                bytes[0] += a.isSymbolicLink() ? 0 : a.size();
                Files.delete(f);                                    // a symbolic link inside is removed itself, not followed
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
                Files.delete(d);
                return FileVisitResult.CONTINUE;
            }
        });
        return bytes[0];
    }

    /** Removes empty folders below the hot folder (never the folder itself). */
    public void removeEmptyFolders() throws IOException {
        try (var s = Files.walk(root)) {
            for (Path d : s.filter(p -> Files.isDirectory(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)).sorted(java.util.Comparator.reverseOrder()).toList()) {
                if (!d.equals(root) && !d.startsWith(root.resolve("building"))) {   // building/ is where builders make their scratch folders: never swept from under them
                    try (var c = Files.list(d)) {
                        if (c.findAny().isEmpty()) {
                            Files.delete(d);
                        }
                    }
                }
            }
        }
    }

    /** The real path of the nearest existing ancestor, then the rest appended (so a not yet existing path is judged by where it would land). */
    static Path real(Path p) {
        Path abs = p.toAbsolutePath().normalize();
        Path probe = abs;
        java.util.Deque<Path> rest = new java.util.ArrayDeque<>();
        while (probe != null && !Files.exists(probe, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            rest.addFirst(probe.getFileName());
            probe = probe.getParent();
        }
        try {
            Path base = probe == null ? abs.getRoot() : probe.toRealPath();
            for (Path r : rest) {
                base = base.resolve(r);
            }
            return base.normalize();
        } catch (IOException e) {
            return abs;
        }
    }
}
