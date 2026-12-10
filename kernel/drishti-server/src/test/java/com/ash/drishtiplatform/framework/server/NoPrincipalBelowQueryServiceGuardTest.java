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
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The person stops at the runner's closure (docs P7 design, section 2): resolving who asks, their roles, masks and row rules happens in the model
 * capability and in the three services that hold the person ({@link #ABOVE}); the planner and the query service, the SQL compiler and the DuckDB
 * engine under them take resolved data (a {@code QueryCaller}), never a {@code java.security.Principal} or the kernel API's {@code Principal}.
 * It is what lets the engine side of the seam stay free of a person (the engine never sees one) and keeps a result cache's key complete with the
 * security signature. A source scanner: it needs no build output. Written in i10 W5.3 step 10; never run by the builder (owner rule: compile only).
 */
@Tag("kernel")
class NoPrincipalBelowQueryServiceGuardTest {

    /** The packages of analytics-host that sit below {@code QueryService}: the planner and the query service's own classes. */
    private static final List<String> BELOW = List.of(
            "capabilities/drishti-cap-analytics-host/src/main/java/com/ash/drishtiplatform/framework/server/analytics/host/plan/",
            "capabilities/drishti-cap-analytics-host/src/main/java/com/ash/drishtiplatform/framework/server/analytics/host/query/");
    /** The classes of those packages that are above it: the services that take the caller and resolve it. */
    private static final Set<String> ABOVE = Set.of("DatasetService.java", "FrameService.java", "ConnectorSource.java");
    private static final Pattern PERSON = Pattern.compile(
            "java\\.security\\.Principal|api\\.kernel\\.security\\.Principal|framework\\.server\\.collab\\.Principals|\\bPrincipal\\b");

    @Test
    void noPrincipalBelowTheQueryService() throws IOException {
        Path root = Path.of(TestRoots.repo());
        List<String> problems = new ArrayList<>();
        int files = 0;
        for (String dir : BELOW) {
            Path d = root.resolve(dir);
            assertThat(d).as("the package folder " + dir).isDirectory();
            try (Stream<Path> s = Files.list(d)) {
                for (Path f : s.filter(p -> p.toString().endsWith(".java")).sorted().toList()) {
                    if (ABOVE.contains(f.getFileName().toString())) {
                        continue;
                    }
                    files++;
                    if (PERSON.matcher(Files.readString(f, StandardCharsets.UTF_8)).find()) {
                        problems.add(root.relativize(f).toString().replace('\\', '/'));
                    }
                }
            }
        }
        assertThat(files).as("the scan found the planner and the query service's classes").isGreaterThan(40);
        assertThat(problems).as("a Principal below QueryService: pass the resolved QueryCaller instead").isEmpty();
    }
}
