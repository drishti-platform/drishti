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

import com.ash.drishti.testkit.EngineFaultJar;
import com.ash.drishti.testkit.ExpectedRed;
import com.ash.engine.Answer;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Review B1 (docs: the i9b Fable review, section 1; design D2): engine code never runs on the start thread under the host lock. The
 * test-only fault engine {@code engine-fault} hangs in {@code init} for ever; {@code engine-fault-ok} is its healthy neighbour. Written first:
 * both are RED until lane B1 (L2) gives each engine a lifecycle gate, so the host's start returns, the hanging engine ends FAILED
 * ({@code ENG-1017}, "did not start within the bound") and every other engine's transition answers at once.
 *
 * <p>Each test bounds every wait itself: a red run fails in words, it never hangs. The start bound of both engine files is 4 s.
 */
class HostStartBoundTest {

    static final int BOUND = 4;
    /** Far longer than the bound, and far shorter than a hung start would ever end by itself. */
    static final int SLACK = 25;

    @AfterEach
    void clear() {
        System.clearProperty("engine.fault.init");
    }

    @ExpectedRed(blocker = "B1", because = "EngineHost.start runs each engine's init on the start thread under the host lock: a hanging init holds the start for ever")
    @Test
    void aHangingInitNeverHoldsTheStartAndTheEngineEndsFailedEng1017(@TempDir Path root) throws Exception {
        System.setProperty("engine.fault.init", "hang");
        EngineHost host = FaultHome.host(FaultHome.home(root, BOUND));
        ExecutorService pool = FaultHome.daemons();
        try {
            FaultHome.within(pool, SLACK, "EngineHost.start() does not return while engine-fault's init hangs (it runs on the start thread under the host lock)",
                    () -> {
                        host.start();
                        return null;
                    });
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            assertThat(faulty.state()).as(faulty.words()).isEqualTo("failed");
            assertThat(faulty.code()).as("the code of the late start").isEqualTo("ENG-1017");
            assertThat(faulty.words()).as("in words").contains("did not start within");
            HostedEngine neighbour = host.require(EngineFaultJar.NEIGHBOUR);
            FaultHome.assertRunning(neighbour);
            Answer a = FaultHome.within(pool, 10, "the neighbour does not answer", () -> neighbour.ask(FaultHome.ask("ok"), FaultHome.ANN));
            assertThat(FaultHome.what(a)).isEqualTo("ok");
        } finally {
            FaultHome.end(pool, host);
        }
    }

    @ExpectedRed(blocker = "B1", because = "transition() holds the one host lock through every engine's init and start: a neighbour's suspend waits behind a starting engine")
    @Test
    void aTransitionOfOneEngineAnswersAtOnceWhileAnotherStarts(@TempDir Path root) throws Exception {
        System.setProperty("engine.fault.init", "hang");
        EngineHost host = FaultHome.host(FaultHome.home(root, 20));      // a bound long enough that engine-fault is still starting while the neighbour is moved
        ExecutorService pool = FaultHome.daemons();
        try {
            pool.submit(() -> {
                host.start();
                return null;
            });
            long until = System.currentTimeMillis() + 15_000;
            while (!"running".equals(host.engine(EngineFaultJar.NEIGHBOUR).map(HostedEngine::state).orElse("absent")) && System.currentTimeMillis() < until) {
                Thread.sleep(100);
            }
            HostedEngine neighbour = host.engine(EngineFaultJar.NEIGHBOUR).orElseThrow(() -> new AssertionError(
                    "engine-fault-ok is not even known 15 s after the start began: the start holds the host before it starts the healthy engines"));
            FaultHome.assertRunning(neighbour);
            FaultHome.within(pool, 5, "suspend of engine-fault-ok does not answer while engine-fault starts (host lock held through the start)", () -> {
                host.transition(EngineFaultJar.NEIGHBOUR, "suspend", "test", "T-D2-3");
                return null;
            });
            assertThat(neighbour.state()).isEqualTo("suspended");
            FaultHome.within(pool, 5, "resume of engine-fault-ok does not answer while engine-fault starts", () -> {
                host.transition(EngineFaultJar.NEIGHBOUR, "resume", "test", "T-D2-3");
                return null;
            });
            FaultHome.assertRunning(neighbour);
            assertThat(host.require(EngineFaultJar.FAULTY).state()).as("the hanging engine is still starting, not running").isIn("starting", "failed");
        } finally {
            FaultHome.end(pool, host);
        }
    }
}
