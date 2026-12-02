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
package com.ash.drishti.server.caches;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishti.testkit.EngineFaultJar;
import com.ash.engine.EngineException;
import com.ash.engine.RequestClass;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** MK-3: the governor's acts over the fault engines: level 2 closes idle sessions, level 3 refuses an open and serves an open session. */
class GovernorActsTest {

    static final long MB = 1L << 20;

    static HostedEngine.Ask on(String date) {
        return new HostedEngine.Ask(List.of("result"), Map.of("fault", "hold:" + MB), Map.of("date", date), RequestClass.INTERACTIVE, false);
    }

    @Test
    void levelTwoClosesTheSessionsNoCallHolds(@TempDir Path root) throws Exception {
        EngineHost host = EngineSlicesTest.host(root, 40 * MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        try {
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            FaultHome.assertRunning(faulty);
            faulty.ask(on("2026-01-02"), FaultHome.ANN);
            assertThat(faulty.sessionsOpen()).isEqualTo(1);
            assertThat(host.yieldIdle(Long.MAX_VALUE)).isPositive();
            assertThat(faulty.sessionsOpen()).as("no call held it").isZero();
            faulty.ask(on("2026-01-02"), FaultHome.ANN);                 // the engine still serves
        } finally {
            host.close();
        }
    }

    @Test
    void levelThreeRefusesAnOpenWithEng5002AndServesAnOpenSession(@TempDir Path root) throws Exception {
        EngineHost host = EngineSlicesTest.host(root, 40 * MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        try {
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            faulty.ask(on("2026-01-02"), FaultHome.ANN);
            host.refuseOpens(Duration.ofSeconds(30));
            faulty.ask(on("2026-01-02"), FaultHome.ANN);                 // its session is open: served
            assertThatThrownBy(() -> faulty.ask(on("2026-01-03"), FaultHome.ANN)).isInstanceOfSatisfying(EngineException.class, e -> {
                assertThat(e.code()).isEqualTo("ENG-5002");
                assertThat(e.getMessage()).contains("memory is short");
            });
            host.refuseOpens(Duration.ZERO);
            faulty.ask(on("2026-01-03"), FaultHome.ANN);                 // the minute passed: opens again
        } finally {
            host.close();
        }
    }
}
