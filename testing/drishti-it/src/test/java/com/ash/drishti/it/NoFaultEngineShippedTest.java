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
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The test-only fault engines (drishti-testkit's {@code EngineFaultJar}: {@code engine-fault}, {@code engine-fault-ok}) are built by a test, in
 * its own folder, and never ship: nothing under {@code packaging/}, {@code config/}, {@code lib/} or {@code modules/}, and no shipped
 * source ({@code src/main}) outside the test kit itself, names them. (The i9b fault drill, review section 7 item 1.)
 */
class NoFaultEngineShippedTest {

    private static final List<String> NAMES = List.of("engine-fault", "EngineFaultJar", "com.ash.drishti.faults");

    @Test
    void theFaultEnginesAreNotInAnythingTheBuildShips() throws IOException {
        var root = RepositoryFiles.root();
        List<String> hits = new ArrayList<>();
        for (var p : RepositoryFiles.withSuffixes(Set.of(".xml", ".yaml", ".yml", ".properties", ".json", ".java", ".txt", ".md", ".py", ".sh"))) {
            String rel = root.relativize(p).toString().replace('\\', '/');
            boolean shipped = rel.startsWith("packaging/") || rel.startsWith("config/") || rel.startsWith("lib/") || rel.startsWith("modules/")
                    || rel.contains("/src/main/") && !rel.startsWith("testing/");
            if (!shipped) {
                continue;
            }
            String text = Files.readString(p);
            for (String n : NAMES) {
                if (text.contains(n)) {
                    hits.add(rel + " names " + n);
                }
            }
        }
        assertThat(hits).as("the fault engines belong to the tests only").isEmpty();
    }
}
