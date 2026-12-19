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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * An engine JAR a module ships ({@code <module>/engines/*.jar}) is installed with the module through the host's one scan: hosted when the
 * module's folder comes, shut down and its loader closed when it goes. No second loader: the JAR is read by {@link EngineLibs} as any other.
 */
@Tag("kernel")
class ModuleShippedJarTest {

    private static final String FILE = """
            drishti:
              engines:
                group-totals:
                  enabled: true
                  inputs:
                    items: { kinds: [ item ] }
                  access:
                    visibility: row-rules
            """;

    @Test
    void aJarInAModulesEnginesFolderIsHostedWithTheModuleAndGoesWithIt(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, null, Map.of("group-totals", FILE), null);
        Path folder = Files.createDirectories(root.resolve("modules/m1/engines"));
        Files.copy(Fixtures.sampleJar(), folder.resolve("engine-sample-1.0.0.jar"));
        AtomicReference<List<Path>> on = new AtomicReference<>(List.of());
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.moduleJars(on::get);
            host.start();
            assertThat(host.require("group-totals").state()).as("no JAR installed yet").isEqualTo("not installed");

            on.set(List.of(folder));                                        // the module is added or switched on
            assertThat(host.filesChanged(Duration.ofSeconds(10))).anyMatch(w -> w.contains("hosted"));
            awaitRunning(host);
            assertThat(host.jars()).extracting(j -> j.toString()).anyMatch(j -> j.contains("engine-sample-1.0.0.jar"));

            on.set(List.of());                                              // the module is removed or switched off
            assertThat(host.filesChanged(Duration.ofSeconds(10))).anyMatch(w -> w.contains("removed"));
            assertThat(host.require("group-totals").state()).as("its JAR left with it").isEqualTo("not installed");
            assertThat(host.jars()).isEmpty();
        }
    }

    @Test
    void aModuleJarFolderPresentAtTheStartIsHostedAtOnce(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, null, Map.of("group-totals", FILE), null);
        Path folder = Files.createDirectories(root.resolve("modules/m1/engines"));
        Files.copy(Fixtures.sampleJar(), folder.resolve("engine-sample-1.0.0.jar"));
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.moduleJars(() -> List.of(folder));
            host.start();
            assertThat(host.require("group-totals").state()).as(host.require("group-totals").words()).isEqualTo("running");
        }
    }

    private static void awaitRunning(EngineHost host) throws Exception {
        long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (host.engine("group-totals").map(HostedEngine::state).filter("running"::equals).isEmpty() && System.nanoTime() < end) {
            Thread.sleep(20);
        }
        assertThat(host.require("group-totals").state()).isEqualTo("running");
    }
}
