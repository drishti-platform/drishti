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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.framework.testkit.EngineFaultJar;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The host's one build queue seen from a request (i11 V1, plan tests 2 and 4): with one build slot (builds.force 1) taken by a long build, an
 * interactive ask that needs another image waits its engine's {@code open-wait-seconds}, then is told {@code ENG-5025} in the queue's words, not
 * faulted: the engine stays running and nothing counts toward its quarantine, however often it is asked; once the slot frees the same ask is answered.
 */
@Tag("kernel")
class HostedBuildQueueTest {

    @Test
    void anInteractiveAskBehindALongBuildIsToldPreparingInTheQueuesWordsAndTheEngineIsNeverFaulted(@TempDir Path root) throws Exception {
        EngineFaultJar.build(Files.createDirectories(root.resolve("lib/engines")));
        Path config = Files.createDirectories(root.resolve("config/engines"));
        Files.writeString(config.resolve(EngineFaultJar.NEIGHBOUR + ".yaml"), EngineFaultJar.engineFile(EngineFaultJar.NEIGHBOUR, 30, "open-wait-seconds: 1"));
        EngineHostSettings s = EngineHostSettings.of(k -> "drishti.engine-lib.builds.force".equals(k) ? "1" : null, root, root.resolve("config"), root.resolve("data"));
        EngineHost host = FaultHome.host(s);
        ExecutorService pool = FaultHome.daemons();
        try {
            host.start();
            HostedEngine engine = host.require(EngineFaultJar.NEIGHBOUR);
            Future<?> longBuild = pool.submit(() -> engine.ask(FaultHome.ask("keep:long:4000"), FaultHome.ANN));
            for (long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(10); host.builds().describe().get("running") instanceof java.util.List<?> l && l.isEmpty()
                    && System.nanoTime() < until; ) {
                Thread.sleep(20);
            }
            for (int i = 0; i < 3; i++) {
                assertThatThrownBy(() -> engine.ask(FaultHome.ask("keep:other:50"), FaultHome.ANN)).isInstanceOfSatisfying(EngineException.class, e -> {
                    assertThat(e.code()).isEqualTo("ENG-5025");
                    assertThat(e.getMessage()).contains("waiting for a build slot");
                });
                FaultHome.assertRunning(engine);
            }
            longBuild.get(30, TimeUnit.SECONDS);
            assertThat(FaultHome.what(engine.ask(FaultHome.ask("keep:other:50"), FaultHome.ANN))).as("the slot is free: answered").isEqualTo("keep:other:50");
            FaultHome.assertRunning(engine);
            assertThat(((java.util.Map<?, ?>) host.builds().describe().get("counts")).get("completed")).isEqualTo(2L);
        } finally {
            FaultHome.end(pool, host);
        }
    }
}
