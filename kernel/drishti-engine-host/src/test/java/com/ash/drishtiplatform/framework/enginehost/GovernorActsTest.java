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
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.RequestClass;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** MK-3: the governor's acts over the fault engines: level 2 closes idle sessions, level 3 refuses an open and serves an open session. */
@Tag("kernel")
class GovernorActsTest {

    static final long MB = 1L << 20;

    static HostedEngine.Ask on(String date) {
        return new HostedEngine.Ask(List.of("result"), Map.of("fault", "hold:" + MB), Map.of(), RequestClass.INTERACTIVE, false);
    }

    @Test
    void levelTwoClosesTheSessionsNoCallHolds(@TempDir Path root) throws Exception {
        EngineHost host = EngineSlicesTest.host(root, 40 * MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        try {
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            FaultHome.assertRunning(faulty);
            faulty.ask(on("x"), FaultHome.ANN);
            assertThat(faulty.sessionsOpen()).isEqualTo(1);
            assertThat(host.yieldIdle(Long.MAX_VALUE)).isPositive();
            assertThat(faulty.sessionsOpen()).as("no call held it").isZero();
            faulty.ask(on("x"), FaultHome.ANN);                 // the engine still serves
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
            host.refuseOpens(Duration.ofSeconds(30));
            assertThatThrownBy(() -> faulty.ask(on("x"), FaultHome.ANN)).isInstanceOfSatisfying(EngineException.class, e -> {
                assertThat(e.code()).isEqualTo("ENG-5002");
                assertThat(e.getMessage()).contains("memory is short");
            });
            host.refuseOpens(Duration.ZERO);
            faulty.ask(on("x"), FaultHome.ANN);                          // the minute passed: opens again
            host.refuseOpens(Duration.ofSeconds(30));
            faulty.ask(on("x"), FaultHome.ANN);                          // its session is open: served
            host.refuseOpens(Duration.ZERO);
        } finally {
            host.close();
        }
    }

    static HostedEngine.Ask alloc(String date, int mb) {
        return new HostedEngine.Ask(List.of("result"), Map.of("fault", "alloc:" + mb), Map.of(), RequestClass.INTERACTIVE, false);
    }

    /** Runs {@code ask} on a thread of the test; the future answers the exception it ended with. */
    static java.util.concurrent.CompletableFuture<Throwable> asking(HostedEngine e, HostedEngine.Ask ask) {
        return java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                e.ask(ask, FaultHome.ANN);
                return null;
            } catch (Throwable t) {
                return t;
            }
        });
    }

    static void until(java.util.function.BooleanSupplier c) throws Exception {
        for (int i = 0; i < 400 && !c.getAsBoolean(); i++) {
            Thread.sleep(25);
        }
        assertThat(c.getAsBoolean()).isTrue();
    }

    @Test
    void levelFourCancelsTheHeaviestRequestOfTheEngineAndNoOther(@TempDir Path root) throws Exception {
        EngineHost host = EngineSlicesTest.host(root, 40 * MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        try {
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            HostedEngine neighbour = host.require(EngineFaultJar.NEIGHBOUR);
            var big = asking(faulty, alloc("x", 24));
            var small = asking(neighbour, alloc("x", 2));
            until(() -> faulty.allocRunning() == 1 && neighbour.allocRunning() == 1);
            Thread.sleep(300);                                           // both have allocated what they will
            assertThat(host.cancelHeaviest()).startsWith(EngineFaultJar.FAULTY).contains("MB");
            Throwable t = big.get(20, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(t).isInstanceOfSatisfying(EngineException.class, e -> {
                assertThat(e.code()).isEqualTo("ENG-5002");
                assertThat(e.getMessage()).contains("allocated 2").contains("MB");
            });
            assertThat(small.isDone()).as("the lighter request is not touched").isFalse();
            assertThat(host.cancelHeaviest()).as("the next heaviest is the neighbour's").startsWith(EngineFaultJar.NEIGHBOUR);
            assertThat(small.get(20, java.util.concurrent.TimeUnit.SECONDS)).isInstanceOf(EngineException.class);
            assertThat(host.cancelHeaviest()).as("nothing runs").isNull();
        } finally {
            host.close();
        }
    }

    @Test
    void theRequestCeilingCancelsARequestPastIt(@TempDir Path root) throws Exception {
        EngineHost host = EngineSlicesTest.host(root, 40 * MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        try {
            host.requestAllocMb(8);
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            faulty.ask(on("x"), FaultHome.ANN);                 // a small request is served
            assertThatThrownBy(() -> faulty.ask(alloc("x", 20), FaultHome.ANN)).isInstanceOfSatisfying(EngineException.class, e -> {
                assertThat(e.code()).isEqualTo("ENG-5002");
                assertThat(e.getMessage()).contains("request-alloc-mb 8").contains("MB");
            });
            faulty.ask(on("x"), FaultHome.ANN);                 // the engine still serves
        } finally {
            host.close();
        }
    }

    @Test
    void aCallThatFinishedWithItsAnswerKeepsItWhenFlagged(@TempDir Path root) throws Exception {
        EngineHost host = EngineSlicesTest.host(root, 40 * MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        try {
            host.requestAllocMb(8);
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            var ask = new HostedEngine.Ask(List.of("result"), Map.of("fault", "alloc:20:finish"), Map.of(), RequestClass.INTERACTIVE, false);
            assertThat(faulty.ask(ask, FaultHome.ANN)).as("flagged over the ceiling, but it answered").isNotNull();
        } finally {
            host.close();
        }
    }
}
