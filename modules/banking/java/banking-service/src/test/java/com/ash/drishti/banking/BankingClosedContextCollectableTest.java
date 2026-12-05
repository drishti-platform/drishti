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
package com.ash.drishti.banking;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.server.TestRun;
import com.ash.drishti.testkit.ClosedContextCollectable;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * A closed context with the banking module on is collectable, with no VaR data in its lake (the date-before thread then waits for a date:
 * it must go with the context, as must the module's static registrations: the VaR, exposure and positions views, the PV sink).
 */
@Tag("module")
@Tag("module-banking")
class BankingClosedContextCollectableTest {

    @Test
    void aClosedBankingContextIsCollected() throws Exception {
        Path work = TestRun.temp("banking-closed");
        String held = ClosedContextCollectable.uncollected(() -> {
            try {
                return new SpringApplicationBuilder(BankingTestServer.class).web(WebApplicationType.NONE).properties(
                        "drishti.data.dir=" + Files.createDirectories(work.resolve("data")),
                        "drishti.sources.connectors-dir=" + Files.createDirectories(work.resolve("connectors")),
                        "drishti.identity.database-url=jdbc:sqlite:" + work.resolve("identity" + System.nanoTime() + ".db"),
                        "drishti.sources.plugins.demo.enabled=false",
                        "drishti.rachana.hot-reload=false",
                        "drishti.var.official.on-start=false").run();
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }, dumps());
        assertThat(held).isNull();
    }

    /** Where a failure writes its live heap dump: the fork's heap-dump folder when it has one (it outlives the run), else the run's own. */
    private static java.nio.file.Path dumps() {
        String d = java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                .filter(a -> a.startsWith("-XX:HeapDumpPath=")).map(a -> a.substring("-XX:HeapDumpPath=".length())).findFirst().orElse(null);
        return d == null || d.isBlank() ? TestRun.temp("closed-context") : java.nio.file.Path.of(d);
    }
}
