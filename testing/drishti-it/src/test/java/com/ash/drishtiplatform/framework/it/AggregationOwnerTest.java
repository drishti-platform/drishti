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
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The architecture rule of the pivot engine (ARCHITECTURE.md section 26.10): no code but the analytics engine ({@code engine-analytics} of
 * drishti-platform-engines, package {@code engines.analytics}) re-implements aggregation for a pivot. A source scan of every main Java file of
 * this repository: no class implements the function SPI ({@code implements AggFunction}, {@code new AggFunction<}), no class writes
 * {@code GROUPING SETS}, and nothing in the server's pivot code or the console's pivot screen writes a {@code GROUP BY} or adds up figures
 * itself (the console only draws). A second test reads the engine's sources, so the rule is not left matching nothing.
 */
@Tag("kernel")
class AggregationOwnerTest {

    private static final Pattern SPI = Pattern.compile("implements\\s+(?:[\\w.]+\\.)?AggFunction\\b|new\\s+(?:[\\w.]+\\.)?AggFunction\\s*<");
    private static final Pattern GROUPING_SETS = Pattern.compile("GROUPING\\s+SETS", Pattern.CASE_INSENSITIVE);
    private static final Pattern GROUP_BY = Pattern.compile("GROUP\\s+BY", Pattern.CASE_INSENSITIVE);

    @Test
    void onlyTheAnalyticsEngineAggregatesForAPivot() throws IOException {
        Path root = RepositoryFiles.root();
        List<String> found = new ArrayList<>();
        int scanned = 0;
        for (Path p : RepositoryFiles.withSuffixes(Set.of(".java", ".js", ".py"))) {
            String rel = root.relativize(p).toString().replace('\\', '/');
            if (rel.contains("/src/test/") || rel.contains("/tests/") || rel.startsWith("tools/")) {
                continue;
            }
            scanned++;
            String text = Files.readString(p);
            if (rel.endsWith(".java") && SPI.matcher(text).find()) {
                found.add(rel + ": implements the aggregation-function SPI (put the function in engines.analytics)");
            }
            if (rel.endsWith(".java") && GROUPING_SETS.matcher(text).find()) {
                found.add(rel + ": writes GROUPING SETS (the grouping-sets compiler is engines.analytics')");
            }
            boolean pivotCode = rel.startsWith("capabilities/drishti-cap-pivot/src/main/java/com/ash/drishtiplatform/framework/server/pivot/") || rel.endsWith("VarPivotProvider.java")
                    || rel.contains("/static/js/drishti_pivot") || rel.contains("routes/pivot");
            if (pivotCode && GROUP_BY.matcher(text).find()) {
                found.add(rel + ": writes GROUP BY in pivot code (ask the engine)");
            }
        }
        assertThat(found).as("ARCHITECTURE.md section 26.10: no other module re-implements aggregation").isEmpty();
        assertThat(scanned).as("the scan reads this repository's main sources").isGreaterThan(1000);
    }

    /** The positive control: the engine's own sources are where the SPI and the grouping-sets compiler are, as the patterns see them. */
    @Test
    void theEngineHoldsWhatTheRuleKeepsOutOfTheOthers() throws IOException {
        String home = System.getProperty("drishti.engines.home", RepositoryFiles.root().resolve("../drishti-platform-engines").normalize().toString());
        Path main = Path.of(home, "java", "engine-analytics", "src", "main", "java");
        assertThat(main).as("the engines checkout (-Ddrishti.engines.home)").isDirectory();
        boolean spi = false;
        boolean groupingSets = false;
        try (java.util.stream.Stream<Path> files = Files.walk(main)) {
            for (Path p : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".java"))::iterator) {
                String text = Files.readString(p);
                spi |= SPI.matcher(text).find();
                groupingSets |= GROUPING_SETS.matcher(text).find();
            }
        }
        assertThat(spi).as("engine-analytics implements the aggregation-function SPI").isTrue();
        assertThat(groupingSets).as("engine-analytics writes GROUPING SETS").isTrue();
    }
}
