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

import com.ash.drishtiplatform.framework.testkit.EngineFaultJar;
import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.EngineException;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Review B4 and the fault drill's F5 (an out-of-memory error met in a call): the faulty engine ends {@code ENG-5027} and FAILED, its sessions
 * and budget are released (nothing it mapped stays pinned: {@code sessionsOpen}, {@code memoryBytes}, {@code pinnedBytes} all 0), and the
 * neighbour is NOT quarantined and answers. The fault engine throws the error itself (an {@code OutOfMemoryError} met at the engine's
 * boundary is handled identically wherever it comes from, and no test needs to drive a heap to its end).
 *
 * <p>Written first; green since lane QUAR wired {@code EngineInstance.onQuarantine} in Drishti's {@code HostedEngine}.
 */
@Tag("kernel")
class QuarantineFreesSessionsTest {

    @Test
    void anOutOfMemoryInACallQuarantinesThatEngineAndFreesWhatItHeld(@TempDir Path root) throws Exception {
        EngineHost host = FaultHome.host(FaultHome.home(root, 30));
        try {
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            HostedEngine neighbour = host.require(EngineFaultJar.NEIGHBOUR);
            FaultHome.assertRunning(faulty);
            assertThat(FaultHome.what(faulty.ask(FaultHome.ask("ok"), FaultHome.ANN))).isEqualTo("ok");
            assertThat(faulty.sessionsOpen()).as("a warm session before the fault").isEqualTo(1);
            assertThat(faulty.memoryBytes()).as("holding its bytes").isPositive();

            assertThatThrownBy(() -> faulty.ask(FaultHome.ask("oom"), FaultHome.ANN)).isInstanceOfSatisfying(EngineException.class, e -> {
                assertThat(e.code()).isEqualTo("ENG-5027");
            });
            assertThat(faulty.state()).as(faulty.words()).isEqualTo("failed");
            assertThat(faulty.words()).as("owner Q4 words: the cause may be elsewhere").contains("out of memory");
            assertThat(faulty.sessionsOpen()).as("the quarantine frees the engine's sessions").isZero();
            assertThat(faulty.memoryBytes()).as("and its budget").isZero();
            assertThat(faulty.pinnedBytes()).as("nothing it mapped stays pinned").isZero();
            assertThatThrownBy(() -> faulty.ask(FaultHome.ask("ok"), FaultHome.ANN)).isInstanceOfSatisfying(EngineException.class, e ->
                    assertThat(e.code()).as("later asks are refused in words, never run").isIn("ENG-5027", "ENG-5001", "ENG-5003"));

            FaultHome.assertRunning(neighbour);                        // the error is that engine's alone
            Answer a = neighbour.ask(FaultHome.ask("ok"), FaultHome.ANN);
            assertThat(FaultHome.what(a)).isEqualTo("ok");
        } finally {
            host.close();
        }
    }
}
