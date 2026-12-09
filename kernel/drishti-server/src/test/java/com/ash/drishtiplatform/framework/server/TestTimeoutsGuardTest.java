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

import com.ash.drishtiplatform.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.RegisterExtension;

/**
 * The guard for hung tests (owner 2026-12-07): a test that never ends must fail in minutes. The parent pom names ONE default for every
 * module (JUnit 5 {@code timeout.default}, testable and lifecycle methods) and a limit for every test fork; this test checks that the
 * configuration exists, that it reaches the running tests, and that no {@code @Timeout} above ten minutes lacks a reason comment.
 */
@Tag("kernel")
class TestTimeoutsGuardTest {

    static final Path REPO = Path.of(TestRoots.repo());
    static final Duration LONGEST_WITHOUT_REASON = Duration.ofMinutes(10);

    static final Pattern TIMEOUT = Pattern.compile("@Timeout\\(\\s*(?:value\\s*=\\s*)?(\\d+)\\s*(?:,\\s*unit\\s*=\\s*TimeUnit\\.(\\w+))?\\s*\\)");

    private static volatile String applied;
    private static volatile String appliedLifecycle;

    @RegisterExtension
    static final BeforeEachCallback READ = (ExtensionContext c) -> {
        applied = c.getConfigurationParameter("junit.jupiter.execution.timeout.default").orElse("");
        appliedLifecycle = c.getConfigurationParameter("junit.jupiter.execution.timeout.lifecycle.method.default").orElse("");
    };

    @Test
    void theParentPomNamesTheDefaultsOnce() throws IOException {
        String pom = Files.readString(REPO.resolve("pom.xml"));
        assertThat(pom).contains("junit.jupiter.execution.timeout.default=", "junit.jupiter.execution.timeout.testable.method.default=",
                "junit.jupiter.execution.timeout.lifecycle.method.default=", "<forkedProcessTimeoutInSeconds>", "<forkedProcessExitTimeoutInSeconds>");
    }

    @Test
    void theDefaultReachesTheRunningTests() {
        assertThat(applied).as("junit.jupiter.execution.timeout.default of the surefire configuration").isNotBlank();
        assertThat(appliedLifecycle).isNotBlank();
        assertThat(minutes(applied)).isLessThanOrEqualTo(LONGEST_WITHOUT_REASON.toMinutes());
    }

    @Test
    void aTimeoutAboveTenMinutesSaysWhy() throws IOException {
        List<String> offenders = new ArrayList<>();
        for (Path file : TrackedFiles.withSuffix(REPO, ".java")) {
            String rel = REPO.relativize(file).toString().replace('\\', '/');
            if (!rel.contains("/src/test/java/") || rel.endsWith("TestTimeoutsGuardTest.java")) continue;
            List<String> lines = Files.readAllLines(file);
            for (int i = 0; i < lines.size(); i++) {
                Matcher m = TIMEOUT.matcher(lines.get(i));
                if (!m.find()) continue;
                TimeUnit unit = m.group(2) == null ? TimeUnit.SECONDS : TimeUnit.valueOf(m.group(2));
                if (unit.toMinutes(Long.parseLong(m.group(1))) <= LONGEST_WITHOUT_REASON.toMinutes()) continue;
                boolean reason = lines.get(i).contains("//") || (i > 0 && (lines.get(i - 1).trim().startsWith("//") || lines.get(i - 1).trim().startsWith("*")
                        || lines.get(i - 1).trim().endsWith("*/")));
                if (!reason) offenders.add(rel + ":" + (i + 1));
            }
        }
        assertThat(offenders).as("@Timeout above 10 minutes without a reason comment on the line or the line above").isEmpty();
    }

    private static long minutes(String v) {
        v = v.trim().toLowerCase();
        long n = Long.parseLong(v.replaceAll("\\D", ""));
        if (v.endsWith("ms")) return n / 60000;
        if (v.endsWith("s")) return n / 60;
        if (v.endsWith("h")) return n * 60;
        return n;
    }
}
