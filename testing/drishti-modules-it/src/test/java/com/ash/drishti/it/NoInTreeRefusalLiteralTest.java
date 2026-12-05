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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The source guard of T4 (docs/plans/I9A_ANALYSIS.md, section 6): no refusal sentence of the banking module sends the person to
 * "path=in-tree" but the rollback sentence listed below (none today). Fails when a line is left or added.
 */
@Tag("kernel")
class NoInTreeRefusalLiteralTest {

    static final Path BS = PackagedServer.REPO.resolve("modules/banking/java/banking-service/src/main/java/com/ash/drishti/banking");
    /** The lines of the rollback sentence allowed to name path=in-tree (file name, a part of the line). Empty today. */
    static final List<String[]> ROLLBACK = List.of();
    /**
     * The refusal sentences still naming path=in-tree (the count only falls: lower it when one closes, never raise it): none after C20.
     * The shapes answered in-tree by design (docs/architecture/ENGINES_IN_DRISHTI.md) carry no sentence: they throw InTreeShape.
     */
    static final int MAX_LEFT = 0;

    @Test
    void noRefusalSendsThePersonToTheInTreePath() throws IOException {
        List<String> left = new ArrayList<>();
        try (Stream<Path> files = Files.walk(BS)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                List<String> lines = Files.readAllLines(f);
                for (int i = 0; i < lines.size(); i++) {
                    String t = lines.get(i).trim();
                    boolean comment = t.startsWith("*") || t.startsWith("//") || t.startsWith("/*");
                    if (!comment && (t.contains("path=in-tree)") || t.contains("(path=in\"") || t.contains("(path=in-tree "))) {
                        String at = f.getFileName() + ":" + (i + 1);
                        if (ROLLBACK.stream().noneMatch(r -> r[0].equals(f.getFileName().toString()) && t.contains(r[1]))) {
                            left.add(at);
                        }
                    }
                }
            }
        }
        assertThat(left.size()).as("refusal sentences naming path=in-tree (only falls from %s): %s", MAX_LEFT, left).isLessThanOrEqualTo(MAX_LEFT);
        assertThat(left).isEmpty();
    }
}
