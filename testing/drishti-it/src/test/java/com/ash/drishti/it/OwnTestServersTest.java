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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * One built lake and one server per lane (the owner's rule, shared-test-servers; docs/architecture/TEST_HARNESS.md section 3.32): a
 * test class under {@code testing/} or {@code kernel/} that starts its own packaged server ({@code PackagedServer.start}) fails the build
 * unless it is listed in {@code own-test-servers.txt} with a reason of {@link #REASONS}; every other class asks the lane's server of a
 * profile ({@code PackagedServer.shared}). The list never grows past {@link #CEILING}, which only goes down. No test builds a lake
 * ({@code drishti.py lake demo}, the lake cache) but the fixture, {@code PackagedServer} (the lake cache, keyed by the hash of the test data,
 * its generators and the loader), and the Java shared lake is the browser lanes' one.
 */
@Tag("kernel")
class OwnTestServersTest {

    /**
     * The reasons a class may start its own server (the file's header explains each). Sharing later ("to share") is no reason: a class that
     * could share does.
     */
    static final Set<String> REASONS = Set.of("start-time setting", "boot", "run-time change", "restart", "timing");

    /** The most classes own-test-servers.txt may list: lowered with every class that moves to a lane server, never raised. */
    // raised 3 -> 4 once, by the owner's decision of 2026-12-07 02:26 (i9f MM07), for ModuleClusterRolloutTest only: the cluster rollout's
    // process test stops and starts its two lean nodes, so it cannot be a lane server
    static final int CEILING = 4;

    /** This guard itself: its source names what it looks for. */
    static final String SELF = "testing/drishti-it/src/test/java/com/ash/drishti/it/OwnTestServersTest.java";

    static final String FIXTURE = "testing/drishti-modules-it/src/test/java/com/ash/drishti/it/PackagedServer.java";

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
            if (lakes ? buildsLake(code) : (code.contains("PackagedServer.start(") || code.contains("PackagedServer.startNode("))) {
                out.add(rel);
            }
        }
        return out;
    }

    /** A lake build of its own: drishti.py's {@code lake demo} run by the test, or the lake cache asked directly. */
    static boolean buildsLake(String code) {
        return code.matches("(?s).*\"lake\",\\s*\"demo\",\\s*\"--lake\".*") || code.contains("buildLockedLake(") || code.contains("lake_cache")
                || code.contains("demo_lake(");
    }

    static Set<String> allowed() throws IOException {
        Set<String> out = new TreeSet<>();
        for (String line : Files.readAllLines(RepositoryFiles.root().resolve("testing/drishti-it/src/test/resources/own-test-servers.txt"))) {
            String t = line.strip();
            if (!t.isEmpty() && !t.startsWith("#")) {
                String[] f = t.split("\\s+", 2);
                assertThat(f).as("own-test-servers.txt: every entry gives its reason: " + t).hasSize(2);
                String kind = f[1].contains(":") ? f[1].substring(0, f[1].indexOf(':')).strip() : "";
                assertThat(REASONS).as("own-test-servers.txt: the reason of " + f[0] + " starts with one of " + REASONS + " and a colon: " + f[1])
                        .contains(kind);
                assertThat(f[1].substring(f[1].indexOf(':') + 1).strip()).as("own-test-servers.txt: " + f[0] + " says what it is after '" + kind + ":'")
                        .isNotEmpty();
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
    void theListNeverGrowsPastItsCeiling() throws IOException {
        int n = allowed().size();
        assertThat(n).as("own-test-servers.txt lists more classes than CEILING: share a lane server (PackagedServer.shared)").isLessThanOrEqualTo(CEILING);
        assertThat(n).as("own-test-servers.txt lists fewer classes than CEILING: lower CEILING to " + n + " (it only goes down)").isEqualTo(CEILING);
    }

    @Test
    void noTestBuildsALakeOutsideTheSharedFixture() throws IOException {
        assertThat(found(true)).as("take the lake from the fixture: PackagedServer.lake(only) or sharedLake() (the lake cache)").isEmpty();
    }

    /**
     * The Java lane servers read the lake the browser lanes read: the same last date and options as tools/lane_profile.py (AS_OF, EXTRA),
     * which drishti-console/tests/var_stack.py takes as SHARED_AS_OF / SHARED_EXTRA.
     */
    @Test
    void theJavaSharedLakeIsTheBrowserLanesLake() throws IOException {
        String fixture = Files.readString(RepositoryFiles.root().resolve(FIXTURE), StandardCharsets.UTF_8);
        String profile = Files.readString(RepositoryFiles.root().resolve("tools/lane_profile.py"), StandardCharsets.UTF_8);
        String python = Files.readString(RepositoryFiles.root().resolve("drishti-console/tests/var_stack.py"), StandardCharsets.UTF_8);
        java.util.regex.Matcher j = java.util.regex.Pattern.compile("SHARED_AS_OF = \"([0-9-]+)\"").matcher(fixture);
        java.util.regex.Matcher p = java.util.regex.Pattern.compile("(?m)^AS_OF = \"([0-9-]+)\"").matcher(profile);
        assertThat(j.find() && p.find()).as("PackagedServer.SHARED_AS_OF and lane_profile.AS_OF").isTrue();
        assertThat(j.group(1)).as("PackagedServer.SHARED_AS_OF = lane_profile.AS_OF").isEqualTo(p.group(1));
        assertThat(fixture).as("PackagedServer.SHARED_EXTRA = lane_profile.EXTRA").contains("SHARED_EXTRA = List.of(\"--exposure\", \"committed\")");
        assertThat(profile).contains("EXTRA = (\"--exposure\", \"committed\")");
        assertThat(python).as("var_stack takes the lane profile's lake").contains("SHARED_AS_OF = lane_profile.AS_OF").contains("SHARED_EXTRA = lane_profile.EXTRA");
    }

    @Test
    void theScansSeeWhatTheyLookFor() {
        assertThat(buildsLake("List.of(py, \"lake\", \"demo\",\n  \"--lake\", x)")).isTrue();
        assertThat(buildsLake("Map.of(\"lake\", \"demo\")")).isFalse();
        assertThat(buildsLake("import lake_cache; lake_cache.demo_lake(only)")).isTrue();
    }
}
