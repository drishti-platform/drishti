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
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * An engine whose file comes and goes with a module (i9f MM06; KERNEL_AND_MODULES.md 4.9): {@link EngineHost#filesChanged} hosts it when
 * its file comes and shuts it down when the file leaves, and its schedule triggers go with it (review U1: a timer left behind kept firing
 * on the dead engine, one more for every add and remove cycle).
 */
@Tag("kernel")
class EngineComesAndGoesTest {

    private static final String SCHEDULED = """
            drishti:
              engines:
                group-totals:
                  enabled: true
                  inputs:
                    items: { kinds: [ item ] }
                  access:
                    visibility: row-rules
                  asks:
                    hourly: { outputs: [ totals ] }
                  triggers:
                    - on: schedule
                      every: 1h
                      ask: hourly
            """;

    @Test
    void anEngineThatComesAndGoesWithItsModuleTakesItsScheduleWithIt(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", SCHEDULED), null);
        Path file = root.resolve("config/engines/group-totals.yaml");
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            assertThat(host.require("group-totals").state()).as(host.require("group-totals").words()).isEqualTo("running");
            assertThat(host.scheduled("group-totals")).as("its schedule trigger").isEqualTo(1);

            for (int cycle = 0; cycle < 3; cycle++) {
                Files.delete(file);                                         // the module that brought the file is removed
                assertThat(host.filesChanged(Duration.ofSeconds(10))).singleElement().asString().contains("shut down");
                assertThat(host.require("group-totals").state()).as("shut down: its file left").isEqualTo("not configured");
                assertThat(host.scheduled("group-totals")).as("no timer left on the engine that left (cycle %s)", cycle).isZero();

                Files.writeString(file, SCHEDULED);                         // and added again
                assertThat(host.filesChanged(Duration.ofSeconds(10))).singleElement().asString().contains("hosted");
                awaitRunning(host);
                assertThat(host.scheduled("group-totals")).as("one timer, never one more per cycle (cycle %s)", cycle).isEqualTo(1);
            }
        }
    }

    /** The JAR was installed before any file named its engine (a module added later brings the file): the engine starts without a restart. */
    @Test
    void anInstalledEngineWhoseFileComesForTheFirstTimeIsStarted(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of(), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            assertThat(host.require("group-totals").state()).isEqualTo("not configured");
            Files.writeString(root.resolve("config/engines/group-totals.yaml"), SCHEDULED);
            assertThat(host.filesChanged(Duration.ofSeconds(10))).singleElement().asString().contains("hosted");
            awaitRunning(host);
        }
    }

    private static void awaitRunning(EngineHost host) throws Exception {
        long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (!"running".equals(host.require("group-totals").state()) && System.nanoTime() < end) {
            Thread.sleep(20);
        }
        assertThat(host.require("group-totals").state()).isEqualTo("running");
    }
}
