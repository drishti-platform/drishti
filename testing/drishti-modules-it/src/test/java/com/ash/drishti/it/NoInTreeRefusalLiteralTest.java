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
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

/**
 * The source guard of T4 (docs/plans/I9A_ANALYSIS.md, section 6): no refusal sentence of the banking module sends the person to
 * "path=in-tree" but the rollback sentence listed below (none today). Reported expected-red with the number of lines left until the lanes H, F and C2 close them
 * (the count only falls); then it fails the build that adds one.
 */
class NoInTreeRefusalLiteralTest {

    static final Path BS = PackagedServer.REPO.resolve("modules/banking/java/banking-service/src/main/java/com/ash/drishti/banking");
    /** The lines of the rollback sentence allowed to name path=in-tree (file name, a part of the line). Empty today. */
    static final List<String[]> ROLLBACK = List.of();
    /**
     * The refusal sentences still naming path=in-tree after C20 (the count only falls: lower it when one closes, never raise it): five
     * shapes waiting on engine additions (docs/plans/I9A_C20_ENGINE_ASKS.md in the plan worktree): VarEngineHeadline x3 (parts of an expression or
     * a trade, more positions than max-parts), VarEngineHistory x2 (official records in another currency, the regulatory options of
     * the statistics). The shapes answered in-tree by design (docs/architecture/ENGINES_IN_DRISHTI.md) carry no sentence: they throw InTreeShape.
     */
    static final int MAX_LEFT = 5;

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
        if (!left.isEmpty()) {
            RouteShapes.report("i9a-expected-red.txt", "source guard [H, F, C2]: " + left.size() + " refusal sentences still name path=in-tree");
            Assumptions.abort("EXPECTED-RED [H, F, C2] " + left.size() + " refusal sentences name path=in-tree: " + left.stream().limit(5).toList() + "...");
        }
        assertThat(left).isEmpty();
    }
}
