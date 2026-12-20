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
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The ONE place a hot file is named and deleted (i12 hybrid memory design H9). Every delete of the hot-memory service goes through
 * {@link #delete(Path)}, which resolves the real path (symbolic links and {@code ..} included) and refuses anything not strictly under the
 * hot folder. The constructor refuses a hot folder that equals, lies inside or is a parent of any forbidden root (a lake root, the data
 * tmp folder, the id-map folder). The service holds no table writer at all: this guard is the second line.
 */
public final class HotPaths {

    private final Path root;
    private final List<Path> forbidden;
    private final ReentrantLock folders = new ReentrantLock();   // held only to make a folder with its file in it, or to remove one empty folder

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
        Files.walkFileTree(p, new GoneIsFine() {
            @Override
            public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                if (Files.deleteIfExists(f)) {                      // a symbolic link inside is removed itself, not followed
                    bytes[0] += a.isSymbolicLink() ? 0 : a.size();
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
                super.postVisitDirectory(d, e);
                Files.deleteIfExists(d);
                return FileVisitResult.CONTINUE;
            }
        });
        return bytes[0];
    }

    /** Moves a finished build to its final name; the folder it makes for it is never removed before the file is in it. */
    void publish(Path part, Path dest) throws IOException {
        folders.lock();
        try {
            Files.createDirectories(dest.getParent());
            Files.move(part, dest, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            folders.unlock();
        }
    }

    /** Removes one folder if it is empty; false when it holds something. */
    private boolean removeIfEmpty(Path d) throws IOException {
        folders.lock();
        try {
            Files.deleteIfExists(d);
            return true;
        } catch (DirectoryNotEmptyException inUse) {
            return false;
        } finally {
            folders.unlock();
        }
    }

    /** Removes the folders that the delete of {@code file} left empty: its own, then the ones above it, below the hot folder. */
    void removeEmptyParents(Path file) throws IOException {
        for (Path d = file.getParent(); d != null && d.startsWith(root) && !d.equals(root) && removeIfEmpty(d); d = d.getParent()) {
            // the next one up
        }
    }

    /** Removes empty folders below the hot folder (never the folder itself). Other threads build and delete files meanwhile. */
    public void removeEmptyFolders() throws IOException {
        Path building = root.resolve("building");                   // where builders make their scratch folders: never swept from under them
        Files.walkFileTree(root, new GoneIsFine() {
            @Override
            public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes a) {
                return d.equals(building) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
                super.postVisitDirectory(d, e);
                if (!d.equals(root)) {
                    removeIfEmpty(d);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    /** A walk of the hot folder while other threads delete in it: a file or folder that is gone when the walk reaches it is passed over. */
    static class GoneIsFine extends SimpleFileVisitor<Path> {
        @Override
        public FileVisitResult visitFileFailed(Path f, IOException e) throws IOException {
            if (e instanceof NoSuchFileException) {
                return FileVisitResult.CONTINUE;
            }
            throw e;
        }

        @Override
        public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
            if (e != null && !(e instanceof NoSuchFileException)) {
                throw e;
            }
            return FileVisitResult.CONTINUE;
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
