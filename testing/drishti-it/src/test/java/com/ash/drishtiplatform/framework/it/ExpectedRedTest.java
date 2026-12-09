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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The tests written first and RED on purpose (the i9b tests-first lane): each carries the annotation of drishti-testkit that names its
 * blocker from the Fable review and the JUnit tag {@code i9b-red} that keeps it out of the build (run them with
 * {@code -Ddrishti.i9b.red=true}). {@code expected-red.txt} lists every file that has one, with its blockers: the list is what the blocker
 * lanes work down. A lane that fixes a blocker deletes the annotation and the line; this guard fails on an annotated file the list does not
 * know, on a listed file with no annotation (a fixed test still listed), on blockers that differ, on a blocker that is not an id of the
 * review, and on a list longer than {@link #CEILING}, which only goes down.
 */
@Tag("kernel")
class ExpectedRedTest {

    /** The most files expected-red.txt may list: lowered with every file whose blockers are fixed, never raised. */
    static final int CEILING = 0;

    private static final Pattern ANNOTATION = Pattern.compile("@ExpectedRed\\(\\s*blocker\\s*=\\s*\"([^\"]*)\"");
    private static final Pattern ID = Pattern.compile("[BM]\\d{1,2}");
    private static final Set<String> SELF = Set.of("testing/drishti-testkit/src/main/java/com/ash/drishtiplatform/framework/testkit/ExpectedRed.java",
            "testing/drishti-it/src/test/java/com/ash/drishtiplatform/framework/it/ExpectedRedTest.java");

    /** The annotated files and their blockers, from the sources. */
    static Map<String, Set<String>> found() throws IOException {
        Path root = RepositoryFiles.root();
        Map<String, Set<String>> out = new TreeMap<>();
        for (Path p : RepositoryFiles.withSuffixes(Set.of(".java"))) {
            String rel = root.relativize(p).toString().replace('\\', '/');
            if (SELF.contains(rel)) {
                continue;
            }
            Matcher m = ANNOTATION.matcher(Files.readString(p));
            while (m.find()) {
                out.computeIfAbsent(rel, k -> new TreeSet<>()).add(m.group(1));
            }
        }
        return out;
    }

    static Map<String, Set<String>> listed() throws IOException {
        Map<String, Set<String>> out = new TreeMap<>();
        for (String line : Files.readAllLines(RepositoryFiles.root().resolve("testing/drishti-it/src/test/resources/expected-red.txt"))) {
            String t = line.strip();
            if (t.isEmpty() || t.startsWith("#")) {
                continue;
            }
            String[] f = t.split("\\s+");
            assertThat(f).as("expected-red.txt: a path and its blockers: " + t).hasSize(2);
            out.put(f[0], new TreeSet<>(List.of(f[1].split(","))));
        }
        return out;
    }

    @Test
    void everyExpectedRedTestIsListedWithItsBlockersAndEveryListedFileHasOne() throws IOException {
        Map<String, Set<String>> found = found();
        Map<String, Set<String>> listed = listed();
        List<String> fresh = new ArrayList<>(found.keySet());
        fresh.removeAll(listed.keySet());
        assertThat(fresh).as("an expected-red test not in testing/drishti-it/src/test/resources/expected-red.txt").isEmpty();
        List<String> gone = new ArrayList<>(listed.keySet());
        gone.removeAll(found.keySet());
        assertThat(gone).as("listed in expected-red.txt but no longer annotated (a fixed test: take its line off, lower CEILING)").isEmpty();
        found.forEach((file, blockers) -> assertThat(listed.get(file)).as("the blockers of " + file).isEqualTo(blockers));
    }

    @Test
    void everyBlockerIsAnIdOfTheReviewAndTheListNeverGrowsPastItsCeiling() throws IOException {
        Map<String, Set<String>> found = found();
        found.forEach((file, blockers) -> blockers.forEach(b -> assertThat(b).as("a blocker id of the review (B1, M6...) in " + file).matches(ID)));
        assertThat(found.size()).as("more red files than CEILING: fix a blocker first").isLessThanOrEqualTo(CEILING);
        assertThat(found.size()).as("fewer red files than CEILING: lower CEILING to " + found.size() + " (it only goes down)").isEqualTo(CEILING);
    }
}
