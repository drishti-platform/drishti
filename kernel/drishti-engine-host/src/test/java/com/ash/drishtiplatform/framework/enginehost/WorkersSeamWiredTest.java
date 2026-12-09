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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.api.engine.LifecycleState;
import com.ash.drishtiplatform.api.engine.RequestClass;
import com.ash.drishtiplatform.api.engine.Worker;
import com.ash.drishtiplatform.api.engine.WorkerSpec;
import com.ash.drishtiplatform.api.engine.host.HostControl;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Lane H0: the host's one worker supervisor reaches every engine's context ({@code ctx.workers()}). With an interpreter the engine is
 * offered {@code python}; with none (a missing file) the host starts all the same and the offers lack it; a switched-off engine's workers
 * end with its generation; the budget view says what its workers weigh; a host with no supervisor offers no workers.
 */
@Tag("kernel")
class WorkersSeamWiredTest {

    private static final String WORKER = """
            import os
            import channel
            ch = channel.Channel()
            ch.ready()
            for call in ch.calls():
                ch.result(call.id, str(os.getpid()).encode())
            """;

    private static String python() {
        String p = System.getenv("DRISHTI_PYTHON");
        return p == null || p.isBlank() ? "python3" : p;
    }

    private static EngineHost host(EngineHostSettings s, Supervisor supervisor) {
        return new EngineHost(s, Fixtures.class.getClassLoader(), new EngineHost.Ports(Fixtures.items(), KindContracts.NONE, PackUses.NONE,
                Fixtures::where, new Outputs(null), null, Set.of("row-rules"), Function.identity(), id -> false, null, (id, file) -> file, supervisor));
    }

    private static EngineHostSettings home(Path root) throws Exception {
        return Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
    }

    @Test
    void withAnInterpreterTheEngineIsOfferedPythonAndWithNoneTheHostStartsAndTheOffersLackIt(@TempDir Path root) throws Exception {
        Path py = Path.of(python());
        assumeTrue(Files.isExecutable(py), "no interpreter in DRISHTI_PYTHON");
        try (Supervisor with = new Supervisor(root.resolve("w1"), Supervisor.Os.current(), py.toString());
                EngineHost host = host(home(root.resolve("a")), with)) {
            host.start();
            assertThat(host.require("group-totals").context().workers().offers()).contains("python");
        }
        try (Supervisor without = new Supervisor(root.resolve("w2"), Supervisor.Os.current(), root.resolve("no-such-python").toString());
                EngineHost host = host(home(root.resolve("b")), without)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThat(gt.lifecycle()).as("the host starts and the engine runs").isEqualTo(LifecycleState.RUNNING);
            assertThat(gt.context().workers().offers()).doesNotContain("python");
            assertThat(without.pythonVerdict()).as("the words of why").isNotBlank();
        }
    }

    @Test
    void aHostWithNoSupervisorOffersNoWorkers(@TempDir Path root) throws Exception {
        try (EngineHost host = Fixtures.host(home(root), Fixtures.items())) {
            host.start();
            assertThat(host.require("group-totals").context().workers().offers()).isEmpty();
            assertThat(host.require("group-totals").budgetView()).containsEntry("workersRamBytes", 0L);
        }
    }

    @Test
    void anEnginesWorkersEndWithItsGenerationAndTheBudgetViewCountsTheirRam(@TempDir Path root) throws Exception {
        Path py = Path.of(python());
        assumeTrue(Files.isExecutable(py), "no interpreter in DRISHTI_PYTHON");
        try (Supervisor sup = new Supervisor(root.resolve("w"), Supervisor.Os.current(), py.toString());
                EngineHost host = host(home(root.resolve("h")), sup)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            Path work = gt.context().workDir();
            Files.createDirectories(work.resolve("code"));
            Files.writeString(work.resolve("code/hello_worker.py"), WORKER, StandardCharsets.UTF_8);
            Worker w = gt.context().workers().start(new WorkerSpec("hello", WorkerSpec.Kind.PYTHON, "hello_worker", List.of(), List.of("code"), 0, 1,
                    "warm", "standard", 512L << 20, 0, 0, Duration.ofMinutes(5), Duration.ofSeconds(60), 0.5));
            long pid = Long.parseLong(new String(w.call("pid", new byte[0], RequestClass.INTERACTIVE, HostControl.open()), StandardCharsets.UTF_8));
            assertThat(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)).isTrue();
            assertThat(gt.budgetView().get("workersRamBytes")).as("the workers' allowance (max x memory limit)").isInstanceOfSatisfying(Long.class,
                    b -> assertThat(b).isEqualTo(512L << 20));
            assertThat(sup.engines()).anyMatch(k -> k.startsWith("group-totals#"));

            gt.shutdown("test");
            long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false) && System.nanoTime() < end) {
                Thread.sleep(50);
            }
            assertThat(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)).as("the worker ended with the generation").isFalse();
            assertThat(sup.ramBytes()).isZero();
        }
    }

    @Test
    void theHostsStartSweepsTheWorkersARunThatDidNotEndLeft(@TempDir Path root) throws Exception {
        Path py = Path.of(python());
        assumeTrue(Files.isExecutable(py), "no interpreter in DRISHTI_PYTHON");
        Path shared = root.resolve("w");
        long pid;
        try (Supervisor dead = new Supervisor(shared, Supervisor.Os.current(), py.toString());
                EngineHost first = host(home(root.resolve("h1")), dead)) {
            first.start();
            HostedEngine gt = first.require("group-totals");
            Path work = gt.context().workDir();
            Files.createDirectories(work.resolve("code"));
            Files.writeString(work.resolve("code/hello_worker.py"), WORKER, StandardCharsets.UTF_8);
            Worker w = gt.context().workers().start(new WorkerSpec("hello", WorkerSpec.Kind.PYTHON, "hello_worker", List.of(), List.of("code"), 0, 1,
                    "warm", "standard", 512L << 20, 0, 0, Duration.ofMinutes(5), Duration.ofSeconds(60), 0.5));
            pid = Long.parseLong(new String(w.call("pid", new byte[0], RequestClass.INTERACTIVE, HostControl.open()), StandardCharsets.UTF_8));
            assertThat(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)).isTrue();
            // a second node process starts over the same root while the first one's worker is still recorded: its start sweep ends it
            try (Supervisor next = new Supervisor(shared, Supervisor.Os.current(), py.toString());
                    EngineHost second = host(home(root.resolve("h2")), next)) {
                second.start();
                long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
                while (ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false) && System.nanoTime() < end) {
                    Thread.sleep(50);
                }
                assertThat(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false)).as("swept at the start").isFalse();
            }
        }
    }

    @Test
    void aLateReleaseOfAnOldGenerationNeverStopsTheNewGenerationsWorkers(@TempDir Path root) throws Exception {
        Path py = Path.of(python());
        assumeTrue(Files.isExecutable(py), "no interpreter in DRISHTI_PYTHON");
        try (Supervisor sup = new Supervisor(root.resolve("w"), Supervisor.Os.current(), py.toString());
                EngineHost host = host(home(root.resolve("h")), sup)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            long old = startWorker(gt);
            HostControl call = HostControl.open();
            CallsInFlight generation = gt.calls();
            assertThat(generation.enter(call)).isTrue();                // a call holds the old generation: its release waits for the call
            host.transition("group-totals", "shutdown", "ops", null);
            host.transition("group-totals", "start", "ops", null);      // the new generation beside the pinned one
            long current = startWorker(gt);
            assertThat(gt.budgetView().get("workersRamBytes")).isEqualTo(512L << 20);
            generation.exit(call);                                      // the old generation is released now, late
            long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (alive(old) && System.nanoTime() < end) {
                Thread.sleep(50);
            }
            assertThat(alive(old)).as("the old generation's worker ended with its release").isFalse();
            assertThat(alive(current)).as("the new generation's worker is untouched").isTrue();
            assertThat(gt.budgetView().get("workersRamBytes")).isEqualTo(512L << 20);
        }
    }

    private static boolean alive(long pid) {
        return ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);
    }

    private static long startWorker(HostedEngine gt) throws Exception {
        Path work = gt.context().workDir();
        Files.createDirectories(work.resolve("code"));
        Files.writeString(work.resolve("code/hello_worker.py"), WORKER, StandardCharsets.UTF_8);
        Worker w = gt.context().workers().start(new WorkerSpec("hello", WorkerSpec.Kind.PYTHON, "hello_worker", List.of(), List.of("code"), 0, 1,
                "warm", "standard", 512L << 20, 0, 0, Duration.ofMinutes(5), Duration.ofSeconds(60), 0.5));
        return Long.parseLong(new String(w.call("pid", new byte[0], RequestClass.INTERACTIVE, HostControl.open()), StandardCharsets.UTF_8));
    }
}
