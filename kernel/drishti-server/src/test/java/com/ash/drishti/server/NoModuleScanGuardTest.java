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
package com.ash.drishti.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The guard: no main code of any repository module scans the class path for Jackson modules ({@code findAndAddModules},
 * {@code findAndRegisterModules}, {@code findModules}). The scan is a {@code ServiceLoader} pass on the thread-context loader; in a static
 * initialiser one failed pass kills the class for the life of the JVM. Register the modules by name: {@code KernelJson}.
 */
@Tag("kernel")
class NoModuleScanGuardTest {

    @Test
    void noMainCodeScansTheClassPathForJacksonModules() throws IOException {
        List<String> found;
        try (Stream<Path> s = Files.walk(Path.of(TestRoots.repo()))) {
            found = s.filter(p -> p.toString().endsWith(".java") && p.toString().contains("/src/main/java/") && !p.toString().contains("/target/"))
                    .filter(p -> {
                        try {
                            String t = Files.readString(p);
                            return t.contains("findAndAddModules") || t.contains("findAndRegisterModules") || t.contains(".findModules(");
                        } catch (IOException e) {
                            throw new IllegalStateException(e);
                        }
                    }).map(Path::toString).sorted().toList();
        }
        assertThat(found).as("register the Jackson modules by name (KernelJson), never scan for them").isEmpty();
    }
}
