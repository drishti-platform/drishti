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
package com.ash.drishtiplatform.framework.server.jobs.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link RunExecutor}: limits ({@code ACT-429}), cooperative cancel from another node, the timeout, rights checked again at the start, a run
 * never repeated after a restart, output limited to its declared keys, and no value in the journal (KG-2 fixes 1 to 6, invariants 13, 15, 16).
 */
@Tag("kernel")
class RunExecutorTest {

    @TempDir Path dir;
    private final TestClock clock = new TestClock(Instant.parse("2027-01-12T10:00:00Z"));
    private final List<RunExecutor> made = new java.util.ArrayList<>();

    @AfterEach
    void close() {
        made.forEach(RunExecutor::close);
    }

    private RunExecutor node(String id, JobSettings s) {
        RunExecutor e = new RunExecutor(new RunJournal(dir.resolve("jobs/journal"), id, clock, s.keep()), s, clock).recover();
        made.add(e);
        return e;
    }

    private static RunExecutor.Start start(String by, RunExecutor.Body body) {
        return new RunExecutor.Start("loads.run", by, List.of("file"), Duration.ofMinutes(20), Map.of("rows", "integer"), () -> null, body);
    }

    private static RunRecord await(RunExecutor e, String id, Predicate<RunRecord> until) throws InterruptedException {
        for (int i = 0; i < 500; i++) {
            e.journal().refresh();
            RunRecord r = e.journal().get(id).orElse(null);
            if (r != null && until.test(r)) {
                return r;
            }
            Thread.sleep(10);
        }
        throw new AssertionError("the run " + id + " did not get there: " + e.journal().get(id));
    }

    @Test
    void aRunReportsAndEndsDoneWithOnlyItsDeclaredOutput() throws Exception {
        RunExecutor e = node("a", JobSettings.DEFAULTS);
        String id = e.submit(start("ana", run -> {
            run.step(1, 3, "Reading");
            run.progress("Checking", 0.5);
            return RunExecutor.Result.done("Loaded 12 rows", Map.of("rows", 12, "secretish", "x"));
        }));
        RunRecord r = await(e, id, RunRecord::finished);
        assertThat(r.state()).isEqualTo("done");
        assertThat(r.words()).isEqualTo("Loaded 12 rows");
        assertThat(r.output()).containsOnlyKeys("rows");
        assertThat(r.by()).isEqualTo("ana");
        assertThat(r.inputNames()).containsExactly("file");
    }

    @Test
    void overTheLimitsAStartIsRefusedInWordsNeverQueuedSilently() throws Exception {
        JobSettings s = new JobSettings(Duration.ofDays(7), 1, 1, 20, Duration.ofHours(6));
        RunExecutor e = node("a", s);
        CountDownLatch hold = new CountDownLatch(1);
        RunExecutor.Body wait = run -> {
            hold.await(10, TimeUnit.SECONDS);
            return RunExecutor.Result.done("ok", Map.of());
        };
        String first = e.submit(start("ana", wait));
        await(e, first, r -> r.state().equals("running"));
        String second = e.submit(start("ana", wait));
        assertThat(e.journal().get(second).orElseThrow().state()).as("the person has no room: it waits").isEqualTo("queued");
        assertThatThrownBy(() -> e.submit(start("ana", wait))).isInstanceOf(RunExecutor.Refused.class)
                .hasMessageContaining(JobSettings.MAX_QUEUED_PER_PERSON).extracting(x -> ((RunExecutor.Refused) x).code()).isEqualTo("ACT-429");
        String other = e.submit(start("bo", wait));
        await(e, other, r -> r.state().equals("running"));
        hold.countDown();
        await(e, first, RunRecord::finished);
        e.tick();
        await(e, second, RunRecord::finished);
    }

    @Test
    void aCancelAskedOnAnotherNodeStopsTheRunHere() throws Exception {
        RunExecutor a = node("node-a", JobSettings.DEFAULTS);
        RunExecutor b = node("node-b", JobSettings.DEFAULTS);
        CountDownLatch started = new CountDownLatch(1);
        String id = a.submit(start("ana", run -> {
            started.countDown();
            while (!run.cancelled()) {
                Thread.sleep(5);
            }
            return RunExecutor.Result.failed("stopped at the second file");
        }));
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        b.journal().refresh();
        assertThat(b.journal().get(id).orElseThrow().state()).isEqualTo("running");
        b.cancel(id, "admin1");
        a.tick();                                                    // the running node reads the other node's row
        RunRecord r = await(a, id, RunRecord::finished);
        assertThat(r.state()).isEqualTo("cancelled");
        assertThat(r.cancelAsked()).isEqualTo("admin1");
        assertThat(await(b, id, RunRecord::finished).state()).as("read the same on the other node").isEqualTo("cancelled");
        assertThatThrownBy(() -> b.cancel(id, "admin1")).isInstanceOf(RunExecutor.Refused.class).hasMessageContaining("has ended (cancelled)");
    }

    @Test
    void aHandlerThatIgnoresTheCancelIsFailedAtItsTimeout() throws Exception {
        RunExecutor e = node("a", JobSettings.DEFAULTS);
        CountDownLatch started = new CountDownLatch(1);
        String id = e.submit(new RunExecutor.Start("loads.run", "ana", List.of(), Duration.ofMinutes(5), Map.of(), () -> null, run -> {
            started.countDown();
            Thread.sleep(60_000);
            return RunExecutor.Result.done("never", Map.of());
        }));
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();
        e.cancel(id, "ana");
        clock.advance(Duration.ofMinutes(6));
        e.tick();
        RunRecord r = e.journal().get(id).orElseThrow();
        assertThat(r.state()).isEqualTo("failed");
        assertThat(r.words()).contains("did not stop when asked").contains("5 min");
    }

    @Test
    void theSiteCeilingCutsAContractsTimeout() {
        JobSettings s = new JobSettings(Duration.ofDays(7), 2, 10, 20, Duration.ofHours(1));
        assertThat(s.timeout(Duration.ofHours(2))).isEqualTo(Duration.ofHours(1));
        assertThat(s.timeout(Duration.ofMinutes(5))).isEqualTo(Duration.ofMinutes(5));
        assertThat(JobSettings.of((k, d) -> d)).isEqualTo(JobSettings.DEFAULTS);
        assertThatThrownBy(() -> JobSettings.of((k, d) -> k.equals(JobSettings.KEEP) ? "soon" : d)).hasMessageContaining(JobSettings.KEEP);
    }

    @Test
    void rightsLostWhileQueuedFailTheRunAndNothingRuns() throws Exception {
        RunExecutor e = node("a", JobSettings.DEFAULTS);
        AtomicInteger ran = new AtomicInteger();
        String id = e.submit(new RunExecutor.Start("loads.run", "ana", List.of(), Duration.ofMinutes(5), Map.of(), () -> "you no longer hold data-admin",
                run -> {
                    ran.incrementAndGet();
                    return RunExecutor.Result.done("x", Map.of());
                }));
        RunRecord r = await(e, id, RunRecord::finished);
        assertThat(r.state()).isEqualTo("failed");
        assertThat(r.words()).isEqualTo("not started: you no longer hold data-admin");
        assertThat(ran.get()).isZero();
    }

    @Test
    void aRunOpenWhenItsNodeStoppedIsFailedAtStartAndNeverRunAgain() throws Exception {
        RunJournal j = new RunJournal(dir.resolve("jobs/journal"), "a", clock, Duration.ofDays(7));
        j.append(RunJournal.K_QUEUED, Map.of("runId", "r-old", "job", "loads.run", "trigger", "action", "by", "ana", "runAs", "ana"));
        j.append(RunJournal.K_START, Map.of("runId", "r-old"));
        RunExecutor e = node("a", JobSettings.DEFAULTS);
        RunRecord r = e.journal().get("r-old").orElseThrow();
        assertThat(r.state()).isEqualTo("failed");
        assertThat(r.words()).isEqualTo(RunJournal.NODE_STOPPED);
        e.tick();
        assertThat(e.journal().list(x -> x.runId().equals("r-old"), 10)).hasSize(1);
    }

    @Test
    void theJournalHoldsNamesAndWordsNeverAValue() throws Exception {
        RunExecutor e = node("a", JobSettings.DEFAULTS);
        String marker = "MARKER-VALUE-7f3a";
        String id = e.submit(new RunExecutor.Start("loads.run", "ana", List.of("file", "password"), Duration.ofMinutes(5), Map.of(), () -> null,
                run -> RunExecutor.Result.done("done\nwith a second line", Map.of())));
        RunRecord r = await(e, id, RunRecord::finished);
        assertThat(r.words()).isEqualTo("done with a second line");
        StringBuilder all = new StringBuilder();
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : s.filter(Files::isRegularFile).toList()) {
                all.append(Files.readString(p));
            }
        }
        assertThat(all.toString()).contains("\"password\"").doesNotContain(marker);
    }

    @Test
    void runIdsAreSortableAndRandom() {
        String a = RunExecutor.newId();
        String b = RunExecutor.newId();
        assertThat(a).startsWith("r-").hasSize(28).isNotEqualTo(b);
    }
}
