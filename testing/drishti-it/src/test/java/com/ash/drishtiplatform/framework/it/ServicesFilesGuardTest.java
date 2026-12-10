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
 * The services guard (i10 gate G2a): every file under {@code META-INF/services} in the main and test resources of this repository is named after a
 * class or interface that exists, and every provider line names a class that exists. A package move that does not move the file name leaves a
 * services file nobody loads and nothing fails (the wave-0 rename doubled {@code api} in four test files and in drishti-ai's two main files, so a
 * test vocabulary, the official results, the AI provider and the MCP client were never found). A name resolves when a source file of a scanned
 * repository declares it or the class loads. Scans this repository; {@code -Ddrishti.services.roots=<path>,<path>} adds the checkouts of the
 * others (engines, drishti-api, drishti-ai, Banking), whose services files are checked too.
 */
@Tag("kernel")
class ServicesFilesGuardTest {

    private static final Set<String> SKIP = Set.of("target", ".git", ".claude", ".venv", "node_modules", "vendor", "archetype-resources", ".idea");

    @Test
    void everyServicesFileAndEveryProviderNamesAClassThatExists() throws IOException {
        List<Path> roots = new ArrayList<>(List.of(RepositoryFiles.root()));
        for (String r : System.getProperty("drishti.services.roots", "").split(",")) {
            if (!r.isBlank()) {
                roots.add(Path.of(r.trim()));
            }
        }
        Set<String> sources = new HashSet<>();
        List<Path> files = new ArrayList<>();
        for (Path root : roots) {
            try (Stream<Path> walk = Files.walk(root)) {
                walk.filter(p -> p.startsWith(root) && !skipped(root.relativize(p))).forEach(p -> {
                    String rel = root.relativize(p).toString().replace('\\', '/');
                    int at = Math.max(rel.lastIndexOf("src/main/java/"), rel.lastIndexOf("src/test/java/"));
                    if (rel.endsWith(".java") && at >= 0) {
                        sources.add(rel.substring(rel.indexOf("/java/", at) + 6, rel.length() - 5).replace('/', '.'));
                    } else if ((rel.contains("src/main/resources/META-INF/services/") || rel.contains("src/test/resources/META-INF/services/")) && Files.isRegularFile(p)) {
                        files.add(p);
                    }
                });
            }
        }
        List<String> problems = new ArrayList<>();
        for (Path f : files) {
            String service = f.getFileName().toString();
            if (!exists(service, sources)) {
                problems.add(f + ": the file is named " + service + ", which is no class or interface");
            }
            for (String line : Files.readAllLines(f)) {
                String name = line.contains("#") ? line.substring(0, line.indexOf('#')).trim() : line.trim();
                if (!name.isEmpty() && !exists(name, sources)) {
                    problems.add(f + ": provider " + name + " is no class");
                }
            }
        }
        assertThat(files).as("the scan found services files").isNotEmpty();
        assertThat(problems).as("services files that name nothing").isEmpty();
    }

    private static boolean skipped(Path rel) {
        for (Path part : rel) {
            if (SKIP.contains(part.toString())) {
                return true;
            }
        }
        return false;
    }

    private static boolean exists(String name, Set<String> sources) {
        String top = name.contains("$") ? name.substring(0, name.indexOf('$')) : name;
        if (sources.contains(top)) {
            return true;
        }
        try {
            Class.forName(name, false, ServicesFilesGuardTest.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }
}
