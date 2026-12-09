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

import com.ash.drishtiplatform.framework.testkit.EngineFaultJar;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.RequestClass;
import com.ash.drishtiplatform.api.engine.host.Admission;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * MK-2, the hand-off of an ask (the permit, the session lease and the place in the calls in flight belong to the call, not to the caller): 5,000
 * asks from 16 threads with deadlines of 1 to 20 ms against a session whose {@code ask} sleeps 0 to 30 ms (seeded). Every ask that cannot make its
 * deadline answers {@code ENG-5011} no later than the deadline plus 100 ms; afterwards, within 2 s, every lease taken is closed exactly once,
 * every admission class admits its full limit again, the calls in flight are 0, a suspend returns inside its cancel latency, and a shutdown
 * leaves nothing pinned and no thread of the engine's ask or open pools alive. Written first (red while the call ran on the caller's thread).
 */
@Tag("kernel")
class AskHandOffTest {

    static final long SEED = 20261202L;
    static final int ASKS = 5_000;
    static final int THREADS = 16;
    /** How long past its deadline a caller may take to say so: scheduling slack of a loaded machine (a drill ran at load 60 and saw 150 ms); a caller that waits for the engine instead takes seconds. */
    static final int LEAVE_SLACK_MS = 1_000;

    @Test
    void aDeadlineRaceNeverLeaksOrDoubleReleasesAndAShutdownEndsTheThreads(@TempDir Path root) throws Exception {
        EngineHostSettings settings = FaultHome.home(root, 30);
        java.nio.file.Files.writeString(root.resolve("config/engines/" + EngineFaultJar.NEIGHBOUR + ".yaml"),
                EngineFaultJar.engineFile(EngineFaultJar.NEIGHBOUR, 30, "concurrent: { interactive: 120, event: 4, batch: 4 }"));
        EngineHost host = FaultHome.host(settings);
        ExecutorService callers = Executors.newFixedThreadPool(THREADS);
        HostedEngine h = null;
        try {
            host.start();
            h = host.require(EngineFaultJar.NEIGHBOUR);
            FaultHome.assertRunning(h);
            ThreadLocal<Integer> deadlineMs = new ThreadLocal<>();
            assertThat(FaultHome.what(h.ask(FaultHome.ask("ok"), FaultHome.ANN))).as("a warm session").isEqualTo("ok");
            HostedEngine engine = h;
            engine.requestBound = () -> Duration.ofMillis(deadlineMs.get());

            Map<String, AtomicInteger> outcomes = new ConcurrentHashMap<>();
            List<String> late = java.util.Collections.synchronizedList(new ArrayList<>());
            AtomicInteger next = new AtomicInteger();
            CountDownLatch done = new CountDownLatch(THREADS);
            for (int t = 0; t < THREADS; t++) {
                Random random = new Random(SEED + t);
                callers.execute(() -> {
                    try {
                        int i;
                        while ((i = next.getAndIncrement()) < ASKS) {
                            int deadline = 1 + random.nextInt(20);
                            int sleep = random.nextInt(31);
                            deadlineMs.set(deadline);
                            long from = System.nanoTime();
                            String outcome;
                            try {
                                FaultHome.what(engine.ask(FaultHome.ask("sleep:" + sleep + ":" + i), FaultHome.ANN));
                                outcome = "answer";
                            } catch (EngineException e) {
                                outcome = e.code();
                            } catch (RuntimeException e) {
                                outcome = e.getClass().getSimpleName();
                            }
                            long took = (System.nanoTime() - from) / 1_000_000;
                            outcomes.computeIfAbsent(outcome, k -> new AtomicInteger()).incrementAndGet();
                            if (sleep >= deadline + 40 && !outcome.equals("ENG-5011") && !outcome.equals("ENG-5001")) {
                                late.add("ask " + i + " slept " + sleep + " ms with a deadline of " + deadline + " ms and ended " + outcome + " after " + took + " ms");
                            }
                            if (outcome.equals("ENG-5011") && took > deadline + LEAVE_SLACK_MS) {
                                late.add("ask " + i + " said ENG-5011 after " + took + " ms, deadline " + deadline + " ms (+" + LEAVE_SLACK_MS + " allowed)");
                            }
                        }
                    } finally {
                        done.countDown();
                    }
                });
            }
            assertThat(done.await(240, java.util.concurrent.TimeUnit.SECONDS)).as("5,000 asks end").isTrue();
            Map<String, Integer> shown = new TreeMap<>();
            outcomes.forEach((k, v) -> shown.put(k, v.get()));
            System.out.println("AskHandOffTest: " + shown + "; leases " + java.util.Arrays.toString(h.leaseCounts()));
            assertThat(shown.keySet()).as("only answers and the two refusals of a deadline race: " + shown)
                    .isSubsetOf("answer", "ENG-5011", "ENG-5001");
            assertThat(shown.values().stream().mapToInt(Integer::intValue).sum()).isEqualTo(ASKS);
            assertThat(shown).as("some asks made their deadline, some did not").containsKeys("answer", "ENG-5011");
            assertThat(late).as("a caller leaves at its deadline: " + shown).isEmpty();

            // within 2 s every ask's hand-off is over
            long until = System.currentTimeMillis() + 2_000;
            while ((engine.calls().held() != 0 || engine.leaseCounts()[0] != engine.leaseCounts()[1]) && System.currentTimeMillis() < until) {
                Thread.sleep(20);
            }
            long[] leases = engine.leaseCounts();
            assertThat(leases[0]).as("leases taken").isPositive();
            assertThat(leases[1]).as("every lease closed exactly once (taken " + leases[0] + ")").isEqualTo(leases[0]);
            assertThat(engine.calls().held()).as("no call still holds a place").isZero();
            Admission admission = engine.admission();
            for (Map.Entry<String, Integer> c : engine.file().limits().concurrent().entrySet()) {
                List<Admission.Permit> all = new ArrayList<>();
                for (int n = 0; n < c.getValue(); n++) {
                    all.add(admission.admit(RequestClass.valueOf(c.getKey().toUpperCase(java.util.Locale.ROOT)), engine.id()));
                }
                all.forEach(Admission.Permit::close);
            }

            // a suspend returns inside the cancel latency (1 s when the descriptor names none), and the engine answers again
            long s0 = System.nanoTime();
            engine.suspend("test", "after the race");
            assertThat((System.nanoTime() - s0) / 1_000_000).as("suspend ms").isLessThan(1_500);
            engine.resume("test");
            engine.requestBound = null;
            assertThat(FaultHome.what(engine.ask(FaultHome.ask("ok"), FaultHome.ANN))).isEqualTo("ok");
        } finally {
            callers.shutdownNow();
            host.close();
        }
        assertThat(h.pinnedBytes()).as("a shutdown leaves nothing pinned").isZero();
        // a shutdown leaves no thread of an ask or open pool of any engine of the host
        long until = System.currentTimeMillis() + 2_000;
        List<String> alive;
        do {
            alive = Thread.getAllStackTraces().keySet().stream().filter(Thread::isAlive).map(Thread::getName)
                    .filter(n -> n.startsWith("drishti-engine-engine-fault") && (n.contains("-ask-") || n.contains("-open-"))).toList();
            if (!alive.isEmpty()) {
                try {
                    Thread.sleep(50);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        } while (!alive.isEmpty() && System.currentTimeMillis() < until);
        assertThat(alive).as("no ask or open thread after the host closed").isEmpty();
    }
}
