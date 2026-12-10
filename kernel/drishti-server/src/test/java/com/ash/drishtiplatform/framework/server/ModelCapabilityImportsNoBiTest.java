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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The model capability ({@code capabilities/drishti-cap-model}, i10 W4) imports no BI: of the packages under {@code …server.bi} it names only the ones it
 * owns ({@code mq, layer, dataset, model, expr}), whether by {@code import} or by full name in the code. What it needs of BI (the item store, the report
 * grammar, where a bound question runs, the engine's plan check) comes through its ports ({@code ModelItems}, {@code ReportModels}, {@code ModelRuntime},
 * {@code QueryPlanCheck}); BI implements them. A source scanner, like {@code CapabilityDependencyGuardTest}: it needs no build output.
 */
@Tag("kernel")
class ModelCapabilityImportsNoBiTest {

    private static final Set<String> OWNED = Set.of("mq", "layer", "dataset", "model", "expr");
    private static final Pattern BI = Pattern.compile("com\\.ash\\.drishtiplatform\\.framework\\.server\\.bi\\.([a-z]\\w*)\\.");
    /** A name straight under {@code bi} (a class of the BI package itself: {@code bi.BiService}). */
    private static final Pattern BI_ROOT = Pattern.compile("com\\.ash\\.drishtiplatform\\.framework\\.server\\.bi\\.([A-Z]\\w*)");

    @Test
    void theModelCapabilityNamesNoBiPackageItDoesNotOwn() throws IOException {
        Path root = Path.of(TestRoots.repo(), "capabilities", "drishti-cap-model", "src", "main", "java");
        List<String> problems = new ArrayList<>();
        int files = 0;
        try (Stream<Path> s = Files.walk(root)) {
            for (Path f : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                files++;
                int n = 0;
                for (String l : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                    n++;
                    Matcher m = BI.matcher(l);
                    while (m.find()) {
                        if (!OWNED.contains(m.group(1))) {
                            problems.add(root.relativize(f) + ":" + n + " names bi." + m.group(1));
                        }
                    }
                    Matcher r = BI_ROOT.matcher(l);
                    while (r.find()) {
                        problems.add(root.relativize(f) + ":" + n + " names bi." + r.group(1));
                    }
                }
            }
        }
        assertThat(files).as("the capability has sources").isGreaterThan(50);
        assertThat(problems).as("the model capability imports BI: cut it through a port").isEmpty();
    }

    @Test
    void theModelCapabilityNamesNoOtherServerPackageThanItsModulesOffer() throws IOException {
        Path root = Path.of(TestRoots.repo(), "capabilities", "drishti-cap-model", "src", "main", "java");
        Pattern any = Pattern.compile("com\\.ash\\.drishtiplatform\\.framework\\.server\\.([a-z]\\w*)\\.");
        Set<String> allowed = Set.of("bi", "security", "data");                      // entitlements and lake-access (capability-modules.yaml: model depends on them)
        List<String> problems = new ArrayList<>();
        try (Stream<Path> s = Files.walk(root)) {
            for (Path f : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                Matcher m = any.matcher(Files.readString(f, StandardCharsets.UTF_8));
                while (m.find()) {
                    if (!allowed.contains(m.group(1))) {
                        problems.add(root.relativize(f) + " names " + m.group(1));
                    }
                }
            }
        }
        assertThat(problems).isEmpty();
    }
}
