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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The analytics engine ({@code com.ash.drishtiplatform.engines.analytics}, the jar of drishti-platform-engines' {@code engine-analytics}) is called in
 * process by ONE module of the framework: the capability {@code analytics-host}. No other main source names its package, whether by {@code import}
 * or by full name. The only others allowed are the files of {@link #WIRING}: drishti-server's wiring that still builds the engine's objects (the list
 * shrinks as the doors move into the host; it never grows); Rupaka never. A source scanner, like {@code CapabilityDependencyGuardTest}: it needs no
 * build output. Written in i10 W5.2, when nothing names the engine yet.
 */
@Tag("kernel")
class AnalyticsEngineImportsGuardTest {

    private static final String ENGINE = "com.ash.drishtiplatform.engines.analytics";
    /** The one module that may import the engine. */
    private static final String HOST = "capabilities/drishti-cap-analytics-host/";
    /** drishti-server's wiring that may import it until the doors move (paths from the repository root); empty now. */
    private static final Set<String> WIRING = Set.of();

    @Test
    void onlyTheAnalyticsHostNamesTheEngine() throws IOException {
        Path root = Path.of(TestRoots.repo());
        List<String> problems = new ArrayList<>();
        int files = 0;
        try (Stream<Path> s = Files.walk(root)) {
            for (Path f : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                String rel = root.relativize(f).toString().replace('\\', '/');
                if (!rel.contains("/src/main/java/") || rel.contains("/target/") || rel.contains("/node_modules/")) {
                    continue;
                }
                files++;
                if (rel.startsWith(HOST) || WIRING.contains(rel)) {
                    continue;
                }
                if (Files.readString(f, StandardCharsets.UTF_8).contains(ENGINE)) {
                    problems.add(rel);
                }
            }
        }
        assertThat(files).as("the scan found the framework's main sources").isGreaterThan(1000);
        assertThat(problems).as("only analytics-host may name " + ENGINE).isEmpty();
    }
}
