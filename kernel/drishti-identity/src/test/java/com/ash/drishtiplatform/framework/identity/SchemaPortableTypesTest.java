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
package com.ash.drishtiplatform.framework.identity;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Owner rule 2026-11-30: no BOOLEAN and no BIT column type in any DDL file of the repository; flags are numbers. */
@Tag("kernel")
class SchemaPortableTypesTest {

    private static final Pattern BANNED = Pattern.compile("\\b(BOOLEAN|BOOL|BIT)\\b", Pattern.CASE_INSENSITIVE);

    private static Path repoRoot() {                                   // anchored on lake.repo.root (TestPathsGuardTest), never the working folder
        String root = System.getProperty("lake.repo.root");
        if (root == null || root.isBlank()) {
            throw new IllegalStateException("lake.repo.root is not set: run the test through Maven (the root pom names it)");
        }
        return Path.of(root);
    }

    @Test
    void noDdlFileDeclaresBooleanOrBit() throws IOException {
        Path root = repoRoot();
        assertThat(root).isNotNull();
        try (Stream<Path> files = Files.walk(root)) {
            List<Path> ddl = files.filter(f -> !f.toString().contains("/target/") && !f.toString().contains("/.git/"))
                    .filter(f -> f.getFileName().toString().matches("(?i).*\\.(sql|ddl)"))
                    .toList();
            assertThat(ddl).as("the two identity schema files at least").hasSizeGreaterThanOrEqualTo(2);
            for (Path f : ddl) {
                for (String line : Files.readAllLines(f)) {
                    String code = line.replaceAll("--.*", "");
                    assertThat(BANNED.matcher(code).find()).as(f + ": " + line).isFalse();
                }
            }
        }
    }
}
