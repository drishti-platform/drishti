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
package com.ash.drishtiplatform.framework.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Guard (i10 W5 E2): the name of every {@code META-INF/services} file, in the main and the test resources of the repository, is the name of
 * a real interface or class: one a source of the repository declares, or one on the class path of this build. A file whose name does not
 * resolve registers nothing, and nothing says so: the wave-0 rename once doubled {@code api} in such names ({@code ...api.kernel.api...}) and
 * the providers silently never registered. Every provider line of such a file must name a class too. {@code -Ddrishti.services.roots=<path>,<path>}
 * adds the checkouts of the other repositories (engines, drishti-api, drishti-ai, Banking): their services files and sources are read the same way.
 */
@Tag("kernel")
class ServicesFileNamesResolveTest {

    /** The names of the services files under {@code src/main/resources} and {@code src/test/resources}, with the path of each. */
    static List<String[]> serviceFiles() {
        Path root = RepositoryFiles.root();
        List<String[]> out = new ArrayList<>();
        for (Path p : RepositoryFiles.withSuffixes(Set.of(""))) {
            add(out, root, p);
        }
        for (Path other : others()) {
            for (Path p : walk(other)) {
                add(out, other, p);
            }
        }
        return out;
    }

    private static void add(List<String[]> out, Path root, Path p) {
        String rel = root.relativize(p).toString().replace('\\', '/');
        int at = rel.indexOf("/META-INF/services/");
        if (at > 0 && (rel.contains("/src/main/resources/") || rel.contains("/src/test/resources/")) && rel.lastIndexOf('/') == at + "/META-INF/services".length()) {
            out.add(new String[] {rel.substring(rel.lastIndexOf('/') + 1), p.toString()});
        }
    }

    /** The other repositories' checkouts ({@code -Ddrishti.services.roots}). */
    static List<Path> others() {
        List<Path> out = new ArrayList<>();
        for (String r : System.getProperty("drishti.services.roots", "").split(",")) {
            if (!r.isBlank()) {
                out.add(Path.of(r.trim()));
            }
        }
        return out;
    }

    private static List<Path> walk(Path root) {
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(p -> Files.isRegularFile(p) && !root.relativize(p).toString().matches(".*(^|/)(target|\\.git|node_modules|vendor|\\.venv)/.*")).toList();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** The declared types of the repository's Java sources, as dotted names: {@code .../src/{main,test}/java/a/b/C.java} is {@code a.b.C}. */
    static Set<String> declared() {
        Path root = RepositoryFiles.root();
        Set<String> names = new HashSet<>();
        for (Path p : RepositoryFiles.withSuffixes(Set.of(".java"))) {
            declare(names, root, p);
        }
        for (Path other : others()) {
            for (Path p : walk(other)) {
                if (p.toString().endsWith(".java")) {
                    declare(names, other, p);
                }
            }
        }
        return names;
    }

    private static void declare(Set<String> names, Path root, Path p) {
        String rel = root.relativize(p).toString().replace('\\', '/');
        for (String marker : List.of("/src/main/java/", "/src/test/java/")) {
            int at = rel.indexOf(marker);
            if (at >= 0) {
                names.add(rel.substring(at + marker.length(), rel.length() - ".java".length()).replace('/', '.'));
            }
        }
    }

    static boolean resolves(String name, Set<String> declared) {
        if (declared.contains(name.contains("$") ? name.substring(0, name.indexOf('$')) : name)) {
            return true;
        }
        try {
            Class.forName(name, false, ServicesFileNamesResolveTest.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    @Test
    void everyServicesFileIsNamedAfterARealType() throws IOException {
        List<String[]> files = serviceFiles();
        assertThat(files).as("the services files are found").isNotEmpty();
        Set<String> declared = declared();
        List<String> out = new ArrayList<>();
        for (String[] f : files) {
            if (!resolves(f[0], declared)) {
                out.add(f[1] + ": " + f[0] + " is no class or interface (a doubled or stale package in the file name registers nothing, silently)");
            }
            for (String line : Files.readAllLines(Path.of(f[1]))) {
                String provider = line.contains("#") ? line.substring(0, line.indexOf('#')).trim() : line.trim();
                if (!provider.isEmpty() && !resolves(provider, declared)) {
                    out.add(f[1] + ": the provider " + provider + " is no class");
                }
            }
        }
        assertThat(out).isEmpty();
    }

    @Test
    void theScanSeesAWrongName() {
        assertThat(resolves("com.ash.drishtiplatform.api.kernel.api.vocabulary.DomainVocabulary", Set.of())).isFalse();
        assertThat(resolves("java.lang.Runnable", Set.of())).isTrue();
        assertThat(resolves("a.b.Declared", Set.of("a.b.Declared"))).isTrue();
    }
}
