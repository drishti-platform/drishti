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

import com.ash.drishtiplatform.framework.testkit.ClosedContextCollectable;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

/**
 * A context owns what it puts into the process: a closed server context is collectable (a static registration or a running thread that
 * reaches it would keep its beans, caches and documents for the life of the JVM). Two in a row, so the last one clears too.
 */
@Tag("kernel")
class ClosedContextCollectableTest {

    @Test
    void aClosedServerContextIsCollected() throws Exception {
        String held = ClosedContextCollectable.uncollected(() -> new SpringApplicationBuilder(DrishtiApplication.class)
                .web(WebApplicationType.NONE).properties("drishti.rachana.hot-reload=false").run(), dumps());
        assertThat(held).isNull();
    }

    /** Where a failure writes its live heap dump: the fork's heap-dump folder when it has one (it outlives the run), else the run's own. */
    private static java.nio.file.Path dumps() {
        String d = java.lang.management.ManagementFactory.getRuntimeMXBean().getInputArguments().stream()
                .filter(a -> a.startsWith("-XX:HeapDumpPath=")).map(a -> a.substring("-XX:HeapDumpPath=".length())).findFirst().orElse(null);
        return d == null || d.isBlank() ? TestRun.temp("closed-context") : java.nio.file.Path.of(d);
    }
}
