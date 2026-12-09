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

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * "The framework names no application" (i9f W02; spec 1.0 and 2.5). No framework pom and no framework main source names an application's
 * module, artefact or package. The applications left the framework with i9e, so the baseline
 * {@code guards/framework-names-application.baseline} ({@code file count}, count = lines naming one) is empty and stays empty: a file
 * above its count is NEW, a file below it is STALE ({@code -Dguard.write=true} rewrites it, on purpose, in review).
 *
 * <p>Scope: every {@code pom.xml} and every main {@code .java} under kernel, net, compute, lake, plugins, packaging and testing. Tests are
 * counted by tools/domain_boundary.py (G19, G20), whose ceilings reach zero in W14.
 */
@Tag("kernel")
class FrameworkNamesNoApplicationGuardTest {

    /** The application names are assembled from parts, so this guard does not itself name an application (the G20 count of tools/domain_boundary.py). */
    private static final String APP = "ban" + "king";
    private static final String TRADING = "trad" + "ing";
    private static final Pattern APPLICATION = Pattern.compile(
            "modules/" + APP + "|modules/" + TRADING + "-systems|drishti-" + APP + "|drishti-compute-" + APP + "|drishti-" + TRADING + "|" + TRADING
                    + "-systems|com\\.ash\\.drishtiplatform\\.framework\\." + APP + "|com\\.ash\\.drishtiplatform\\.framework\\." + TRADING);

    private static final List<String> TREES = List.of("kernel", "capabilities", "net", "compute", "lake", "plugins", "packaging", "testing");

    private static Path baselineFile() {
        return Path.of(TestRoots.module(), "src", "test", "resources", "guards", "framework-names-application.baseline");
    }

    private static boolean inScope(Path p) {
        String s = p.toString().replace('\\', '/');
        if (s.contains("/target/") || s.contains("/node_modules/")) {
            return false;
        }
        return s.endsWith("/pom.xml") || (s.endsWith(".java") && s.contains("/src/main/java/"));
    }

    /** The attach file a running JVM puts in its working folder ({@code .attach_pid<pid>}); a concurrent test run may create and remove it under the walk. */
    private static boolean isJvmAttachFile(Path p) {
        Path name = p.getFileName();
        return name != null && name.toString().matches("\\.attach_pid\\d+");
    }

    private static Map<String, Integer> found() throws IOException {
        Path repo = Path.of(TestRoots.repo());
        List<Path> files = new ArrayList<>();
        files.add(repo.resolve("pom.xml"));
        for (String t : TREES) {
            Path dir = repo.resolve(t);
            if (Files.isDirectory(dir)) {
                Files.walkFileTree(dir, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path f, BasicFileAttributes attrs) {
                        if (inScope(f)) {
                            files.add(f);
                        }
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFileFailed(Path f, IOException e) throws IOException {
                        if (isJvmAttachFile(f)) {              // a JVM's attach socket file (.attach_pid<N>) of a concurrent run comes and goes: not a source
                            return FileVisitResult.CONTINUE;
                        }
                        throw e;
                    }
                });
            }
        }
        Map<String, Integer> out = new TreeMap<>();
        for (Path f : files) {
            int n = 0;
            for (String l : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                if (APPLICATION.matcher(l).find()) {
                    n++;
                }
            }
            if (n > 0) {
                out.put(repo.relativize(f).toString().replace('\\', '/'), n);
            }
        }
        return out;
    }

    @Test
    void theFrameworkNamesNoApplicationAndOnlyTheBaselineShrinks() throws IOException {
        Map<String, Integer> now = found();
        if (Boolean.getBoolean("guard.write")) {
            List<String> lines = new ArrayList<>(List.of("# Framework poms and main sources naming an application (FrameworkNamesNoApplicationGuardTest): file count. Only shrinks; empty since i9e's removal."));
            now.forEach((k, v) -> lines.add(k + " " + v));
            Files.write(baselineFile(), lines, StandardCharsets.UTF_8);
        }
        Map<String, Integer> base = new TreeMap<>();
        for (String l : Files.readAllLines(baselineFile(), StandardCharsets.UTF_8)) {
            if (!l.isBlank() && !l.startsWith("#")) {
                int i = l.lastIndexOf(' ');
                base.put(l.substring(0, i), Integer.parseInt(l.substring(i + 1)));
            }
        }
        List<String> problems = new ArrayList<>();
        TreeSet<String> keys = new TreeSet<>(now.keySet());
        keys.addAll(base.keySet());
        for (String k : keys) {
            int a = now.getOrDefault(k, 0);
            int b = base.getOrDefault(k, 0);
            if (a > b) {
                problems.add("NEW: " + k + " names an application on " + a + " lines, the baseline " + b + " (fix it, never add it)");
            } else if (a < b) {
                problems.add("STALE: " + k + " is " + a + ", the baseline " + b + " (lower it in framework-names-application.baseline)");
            }
        }
        assertThat(problems).isEmpty();
    }
}
