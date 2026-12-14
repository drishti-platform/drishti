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
 * The model capability ({@code capabilities/drishti-cap-model}, i10 W4) imports no BI: of the packages under {@code …server} it owns {@code server.model} (mq, layer, dataset,
 * expr) and names the analytics host and items ({@code server.analytics}) never, whether by {@code import} or by full name in the code; of the item store it names only what the
 * items capability ({@code server.items}, A1 S7) offers it to register with (the kinds, the rules port, the YAML message). What it needs of the rest (the stored items, the report
 * grammar, where a bound question runs, the engine's plan check) comes through its ports ({@code ModelItems},
 * {@code ReportModels}, {@code ModelRuntime}, {@code QueryPlanCheck}); analytics implements them. A source scanner, like {@code CapabilityDependencyGuardTest}: it needs no build output.
 */
@Tag("kernel")
class ModelCapabilityImportsNoBiTest {

    /** The packages the model capability may not name: the analytics host and items ({@code server.analytics}) and every type of {@code server.items} but ItemKinds, ItemRules, YamlErrors and ItemFolder (the two shipped-file constants of ModelItems). */
    private static final Pattern FORBIDDEN = Pattern.compile("com\\.ash\\.drishtiplatform\\.framework\\.server\\.(analytics\\b|items\\.(?!(ItemKinds|ItemRules|YamlErrors|ItemFolder)\\b))");

    @Test
    void theModelCapabilityNamesNoAnalyticsPackage() throws IOException {
        Path root = Path.of(TestRoots.repo(), "capabilities", "drishti-cap-model", "src", "main", "java");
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
        assertThat(files).as("the capability has sources").isGreaterThan(50);
        assertThat(problems).as("the model capability imports BI: cut it through a port").isEmpty();
    }

    @Test
    void theModelCapabilityNamesNoOtherServerPackageThanItsModulesOffer() throws IOException {
        Path root = Path.of(TestRoots.repo(), "capabilities", "drishti-cap-model", "src", "main", "java");
        Pattern any = Pattern.compile("com\\.ash\\.drishtiplatform\\.framework\\.server\\.([a-z]\\w*)\\.");
        Set<String> allowed = Set.of("model", "security", "data", "items");               // entitlements, items and lake-access (capability-modules.yaml: model depends on them)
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
