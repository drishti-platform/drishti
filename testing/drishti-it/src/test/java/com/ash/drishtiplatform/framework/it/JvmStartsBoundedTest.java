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

import com.ash.drishtiplatform.framework.testkit.ChildJvm;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Every JVM the build's tests start has an explicit, modest heap and its temp folder named (owner 2026-12-01: "heap should never go to
 * 18 GB"; "java.io.tmpdir ... does not use /tmp"). A JVM without {@code -Xmx} takes a quarter of the machine (about 15 GB a test fork here,
 * four forks a module).
 *
 * <ul>
 *   <li>every surefire/failsafe {@code <argLine>} that forks ({@code @{argLine} ...}) names {@code -Xmx} and {@code -Djava.io.tmpdir=};
 *   <li>no {@code -Xmx} and no {@code drishti.test.heap} in any pom is above 4 GB unless {@link #OVER_4G} lists the pom with its reason;
 *   <li>every test source that starts a {@code java} of its own ({@code java.home}/bin/java or this process's command) names {@code -Xmx} and
 *       {@code java.io.tmpdir} there, or goes through {@link ChildJvm}, which adds both.
 * </ul>
 */
@Tag("kernel")
class JvmStartsBoundedTest {

    /** Poms allowed a heap above 4 GB, each with its reason (may only shrink). */
    static final Map<String, String> OVER_4G = Map.of();

    /** Test sources whose own java start has no tmpdir by design, each with its reason (may only shrink). */
    static final Map<String, String> NO_TMPDIR = Map.of();

    private static final Pattern ARGLINE = Pattern.compile("<argLine>(.*?)</argLine>", Pattern.DOTALL);
    private static final Pattern HEAP = Pattern.compile("(?:-Xmx|<drishti\\.test\\.heap>)(\\d+)([gGmM])");
    /** A java of the test's own: this JVM's executable ({@code java.home}/bin/java, or this process's command). */
    private static final Pattern OWN_JAVA = Pattern.compile("\"bin\",\\s*\"java\"|info\\(\\)\\.command\\(\\)");

    @Test
    void everyForkingArgLineNamesItsHeapAndTempFolder() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Path pom : RepositoryFiles.withSuffixes(Set.of(".xml"))) {
            if (!pom.getFileName().toString().equals("pom.xml")) {
                continue;
            }
            String text = Files.readString(pom, StandardCharsets.UTF_8);
            Matcher m = ARGLINE.matcher(text);
            while (m.find()) {
                String line = m.group(1);
                if (line.contains("@{argLine}") && (!line.contains("-Xmx") || !line.contains("-Djava.io.tmpdir="))) {
                    bad.add(RepositoryFiles.root().relativize(pom) + ": <argLine>" + line.strip() + "</argLine>");
                }
            }
            Matcher h = HEAP.matcher(text);
            while (h.find()) {
                long mb = Long.parseLong(h.group(1)) * (h.group(2).equalsIgnoreCase("g") ? 1024 : 1);
                String rel = RepositoryFiles.root().relativize(pom).toString().replace('\\', '/');
                if (mb > 4096 && !OVER_4G.containsKey(rel)) {
                    bad.add(rel + ": a test heap of " + h.group() + " (above 4 GB; list it in OVER_4G with its reason, or find the holder)");
                }
            }
        }
        assertThat(bad).as("test JVM forks without an explicit modest heap or temp folder").isEmpty();
    }

    @Test
    void everyJavaATestStartsNamesItsHeapAndTempFolder() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Path f : RepositoryFiles.withSuffixes(Set.of(".java"))) {
            String rel = RepositoryFiles.root().relativize(f).toString().replace('\\', '/');
            if (!rel.contains("/src/test/java/")) {
                continue;
            }
            String code = GuardSources.blankComments(Files.readString(f, StandardCharsets.UTF_8));
            if (!OWN_JAVA.matcher(code).find()) {
                continue;
            }
            if (!code.contains("-Xmx")) {
                bad.add(rel + ": starts java without -Xmx");
            }
            if (!code.contains("java.io.tmpdir") && !NO_TMPDIR.containsKey(rel)) {
                bad.add(rel + ": starts java without -Djava.io.tmpdir=");
            }
        }
        assertThat(bad).as("start a child JVM with ChildJvm.of, or name -Xmx and -Djava.io.tmpdir= on its line").isEmpty();
    }

    @Test
    void childJvmAddsBothBoundsUnlessNamed() {
        List<String> plain = ChildJvm.of(List.of(), "x.Main").command();
        assertThat(plain).contains(ChildJvm.DEFAULT_HEAP).anyMatch(a -> a.startsWith("-Djava.io.tmpdir="));
        List<String> own = ChildJvm.of(List.of("-Xmx64m", "-Djava.io.tmpdir=/x"), "x.Main").command();
        assertThat(own).doesNotContain(ChildJvm.DEFAULT_HEAP).filteredOn(a -> a.startsWith("-Djava.io.tmpdir=")).containsExactly("-Djava.io.tmpdir=/x");
        assertThat(ChildJvm.ofWithoutTmpdir(List.of(), "x.Main").command()).contains(ChildJvm.DEFAULT_HEAP)
                .noneMatch(a -> a.startsWith("-Djava.io.tmpdir="));
    }
}
