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
package com.ash.drishti.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * One built lake and one server per lane (the owner's rule, shared-test-servers): a test class under {@code testing/} or {@code kernel/} that
 * starts its own packaged server ({@code PackagedServer.start}) fails the build unless it is listed with its reason in
 * {@code own-test-servers.txt}, and no test builds a lake ({@code drishti.py lake demo}) but the shared fixture,
 * {@code PackagedServer.buildLake} (one build per {@code --only} set per run, a copy per class). The list only shrinks.
 */
class OwnTestServersTest {

    /** This guard itself: its source names what it looks for. */
    static final String SELF = "testing/drishti-it/src/test/java/com/ash/drishti/it/OwnTestServersTest.java";

    static final String FIXTURE = "testing/drishti-modules-it/src/test/java/com/ash/drishti/it/PackagedServer.java";
    /** This guard: it names what it looks for, so it is not one of them. */
    static final String SELF = "testing/drishti-it/src/test/java/com/ash/drishti/it/OwnTestServersTest.java";

    /** The test sources of testing/ and kernel/ that start a packaged server, and those that build a lake outside the fixture. */
    static Set<String> found(boolean lakes) throws IOException {
        Path root = RepositoryFiles.root();
        Set<String> out = new TreeSet<>();
        for (Path p : RepositoryFiles.withSuffixes(Set.of(".java"))) {
            String rel = root.relativize(p).toString().replace('\\', '/');
            if (!(rel.startsWith("testing/") || rel.startsWith("kernel/")) || !rel.contains("/src/test/") || rel.equals(FIXTURE) || rel.equals(SELF)) {
                continue;
            }
            String code = Files.readString(p, StandardCharsets.UTF_8);
            if (lakes ? buildsLake(code) : code.contains("PackagedServer.start(")) {
                out.add(rel);
            }
        }
        return out;
    }

    /** A lake build of its own: drishti.py's {@code lake demo} run by the test. */
    static boolean buildsLake(String code) {
        return code.matches("(?s).*\"lake\",\\s*\"demo\",\\s*\"--lake\".*") || code.contains("buildLockedLake(");
    }

    static Set<String> allowed() throws IOException {
        Set<String> out = new TreeSet<>();
        for (String line : Files.readAllLines(RepositoryFiles.root().resolve("testing/drishti-it/src/test/resources/own-test-servers.txt"))) {
            String t = line.strip();
            if (!t.isEmpty() && !t.startsWith("#")) {
                String[] f = t.split("\\s+", 2);
                assertThat(f).as("own-test-servers.txt: every entry gives its reason: " + t).hasSize(2);
                out.add(f[0]);
            }
        }
        return out;
    }

    @Test
    void noNewClassStartsItsOwnServer() throws IOException {
        Set<String> found = found(false);
        Set<String> allowed = allowed();
        List<String> fresh = new ArrayList<>(found);
        fresh.removeAll(allowed);
        assertThat(fresh).as("share a packaged server, or list the class with the server-wide state it changes in "
                + "testing/drishti-it/src/test/resources/own-test-servers.txt").isEmpty();
        List<String> gone = new ArrayList<>(allowed);
        gone.removeAll(found);
        assertThat(gone).as("these start no server of their own now (or are gone): take them off own-test-servers.txt").isEmpty();
    }

    @Test
    void noTestBuildsALakeOutsideTheSharedFixture() throws IOException {
        assertThat(found(true)).as("build the lake with PackagedServer.buildLake (one build per run, a copy per class)").isEmpty();
    }

    @Test
    void theScansSeeWhatTheyLookFor() {
        assertThat(buildsLake("List.of(py, \"lake\", \"demo\",\n  \"--lake\", x)")).isTrue();
        assertThat(buildsLake("Map.of(\"lake\", \"demo\")")).isFalse();
    }
}
