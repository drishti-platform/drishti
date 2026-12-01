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
package com.ash.drishti.enginehost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishti.testkit.EngineFaultJar;
import com.ash.drishti.testkit.ExpectedRed;
import com.ash.engine.Answer;
import com.ash.engine.EngineException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Review B4 and the fault drill's F5 (an out-of-memory error met in a call): the faulty engine ends {@code ENG-5027} and FAILED, its sessions
 * and budget are released (nothing it mapped stays pinned: {@code sessionsOpen}, {@code memoryBytes}, {@code pinnedBytes} all 0), and the
 * neighbour is NOT quarantined and answers. The fault engine throws the error itself (an {@code OutOfMemoryError} met at the engine's
 * boundary is handled identically wherever it comes from, and no test needs to drive a heap to its end).
 *
 * <p>RED until lane B2/QUAR: the library quarantines the instance, but Drishti's {@code HostedEngine} never wires {@code onQuarantine}, so the
 * engine's sessions and bytes stay held.
 */
class QuarantineFreesSessionsTest {

    @ExpectedRed(blocker = "B4", because = "HostedEngine never wires EngineInstance.onQuarantine: the quarantined engine keeps its sessions and its budget")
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
