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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The items capability ({@code capabilities/drishti-cap-items}, the package {@code server.items}; A1 S7) names neither the model layer ({@code server.model}) nor the analytics host
 * and items ({@code server.analytics}), by {@code import} or by full name. What it needs of them (the kinds, a model's rules, the notices) comes through its ports
 * ({@code ItemKinds}, {@code ItemRules}, {@code ItemNotifier}, {@code ItemHooks}); they implement or register with them. A source scanner, like {@code ModelCapabilityImportsNoBiTest}.
 */
@Tag("kernel")
class ItemsCapabilityNamesNoModelNorAnalyticsTest {

    private static final Pattern FORBIDDEN = Pattern.compile("com\\.ash\\.drishtiplatform\\.framework\\.server\\.(model|analytics)\\b");

    @Test
    void theItemsCapabilityNamesNoModelAndNoAnalyticsClass() throws IOException {
        Path root = Path.of(TestRoots.repo(), "capabilities", "drishti-cap-items", "src", "main", "java");
        List<String> problems = new ArrayList<>();
        int files = 0;
        try (Stream<Path> s = Files.walk(root)) {
            for (Path f : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                files++;
                int n = 0;
                for (String l : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                    n++;
                    Matcher m = FORBIDDEN.matcher(l);
                    while (m.find()) {
                        problems.add(root.relativize(f) + ":" + n + " names server." + m.group(1));
                    }
                }
            }
        }
        assertThat(files).as("the capability has sources").isGreaterThan(10);
        assertThat(problems).as("the items capability names the model layer or analytics: cut it through a port").isEmpty();
    }
}
