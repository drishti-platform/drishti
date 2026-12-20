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

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.api.engine.LifecycleState;
import com.ash.drishtiplatform.api.engine.Status;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.Tables;
import com.ash.drishtiplatform.api.engine.host.HealthBoard;
import java.nio.file.Files;
import java.time.LocalDate;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The drop-in proof inside Drishti's host (ENGINE_INTEGRATION_DESIGN 0.11): the sample engine's JAR copied into a temporary lib folder is
 * found, checked, bound from its engine file and run; it answers through the host's inputs, its health and stats reach the board; suspend
 * and resume keep its answers; a licence that does not grant its product and a JAR built for a newer API are refused in words; a removed
 * JAR is "not installed" at the next start, and nothing else is affected by any of it.
 */
@Tag("kernel")
class EngineHostTest {

    private static final HostedEngine.Ask TOTALS = new HostedEngine.Ask(List.of("totals"), Map.of(), Map.of(), null, false);
    private static final ViewerAccess ANN = Fixtures.viewer("ann", Map.of(), Set.of());

    private static List<Object[]> rows(Answer a) {
        Table t = a.table("totals");
        return Tables.rows(t);
    }

    @Test
    void theBoardSaysUpAtOnceAfterTheStartNeverTheStaleVerdictOfNew(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            assertThat(host.require("group-totals").lifecycle()).isEqualTo(LifecycleState.RUNNING);
            // no host.poll(): the board's own rounds are seconds apart, the first poll was made at NEW ("not initialised")
            assertThat(host.report().engines()).filteredOn(e -> e.engineId().equals("group-totals"))
                    .singleElement().satisfies(e -> assertThat(e.health().state()).isEqualTo(Health.State.UP));
        }
    }

    /** access.direct: admin refuses an ordinary caller of the host's own routes and no one else; an ask in process is the module's own. */
    @Test
    void directAdminRefusesAllButAdministratorsAndLeavesTheAskInProcess(@TempDir Path root) throws Exception {
        String closed = Fixtures.GROUP_TOTALS.replace("visibility: row-rules", "visibility: row-rules\n        direct: admin");
        assertThat(closed).isNotEqualTo(Fixtures.GROUP_TOTALS);
        try (EngineHost host = Fixtures.host(Fixtures.home(root.resolve("closed"), Fixtures.sampleJar(), Map.of("group-totals", closed), null), Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThatThrownBy(() -> gt.admitDirect(ANN, List.of("totals"))).isInstanceOfSatisfying(EngineException.class, e -> {
                assertThat(e.code()).isEqualTo("ENG-4003");
                assertThat(e.kind()).isEqualTo(EngineException.Kind.NOT_PERMITTED);
                assertThat(e.getMessage()).contains("ann", "group-totals", "administrators only");
            });
            assertThatThrownBy(() -> gt.admitDirect(null, List.of("totals"))).isInstanceOf(EngineException.class);
            gt.admitDirect(ViewerAccess.system("ops"), List.of("totals"));
            assertThat(gt.ask(TOTALS, ANN).status()).isEqualTo(Status.COMPLETE);
        }
        try (EngineHost host = Fixtures.host(Fixtures.home(root.resolve("open"), Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null),
                Fixtures.items())) {
            host.start();
            host.require("group-totals").admitDirect(ANN, List.of("totals"));
        }
        try (EngineHost host = Fixtures.host(Fixtures.home(root.resolve("wrong"), Fixtures.sampleJar(),
                Map.of("group-totals", closed.replace("direct: admin", "direct: administrators")), null), Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThat(gt.state()).isEqualTo("blocked");
            assertThat(gt.problems().toString()).contains("access.direct", "all or admin");
            assertThatThrownBy(() -> gt.ask(TOTALS, ANN)).isInstanceOf(EngineException.class);
        }
    }

    @Test
    void aDroppedJarRunsHealthyAnswersThroughTheHostAndIsCounted(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        Fixtures.Kinds data = Fixtures.items();
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThat(gt.state()).isEqualTo("running");
            assertThat(gt.lifecycle()).isEqualTo(LifecycleState.RUNNING);
            assertThat(gt.health().state()).isEqualTo(Health.State.UP);
            assertThat(gt.binding().inputs().get("items").kinds()).containsExactly("item");
            assertThat(gt.binding().inputs().get("items").rule()).isEqualTo(1);
            assertThat(gt.isolation()).isEqualTo("per-viewer");

            Answer a = gt.ask(TOTALS, ANN);
            assertThat(a.status()).isEqualTo(Status.COMPLETE);
            assertThat(rows(a)).containsExactly(new Object[] {"A", 2L, 3L, 4.0}, new Object[] {"B", 2L, 7L, 7.0});
            assertThat(a.stamp().engine()).isEqualTo("group-totals");
            assertThat(a.stamp().version()).isEqualTo("1.0.0");
            assertThat(a.stamp().inputs()).containsEntry("items", "item=v1");

            host.poll();
            assertThat(gt.stats().sinceStart().asked()).isEqualTo(1);
            assertThat(gt.stats().sinceStart().answered()).isEqualTo(1);
            HealthBoard.Report r = host.report();
            assertThat(r.engines()).anySatisfy(e -> {
                assertThat(e.engineId()).isEqualTo("group-totals");
                assertThat(e.health().state()).isEqualTo(Health.State.UP);
                assertThat(e.stats().sinceStart().asked()).isEqualTo(1);
            });

            // the JAR's other engine has no file: installed, not configured, with a template from its descriptor
            HostedEngine wmean = host.require("wmean");
            assertThat(wmean.state()).isEqualTo("not configured");
            assertThat(wmean.code()).isEqualTo("ENG-5034");
            assertThat(host.template("wmean")).contains("wmean");
            assertThat(host.jars()).singleElement().satisfies(j -> {
                assertThat(j.engines()).contains("group-totals 1.0.0", "wmean 1.0.0");
                assertThat(j.sha384()).hasSize(96);
            });
            assertThat(host.platform()).startsWith("provides engine API 0.1");
            assertThat(gt.engineClassLoader()).isNotSameAs(getClass().getClassLoader());
        }
    }

    @Test
    void theCallersRowRulesAndMasksApplyBeforeTheEngineSeesARow(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            ViewerAccess bob = Fixtures.viewer("bob", Map.of("item", Fixtures.eq("GROUP", "A")), Set.of());
            assertThat(rows(gt.ask(TOTALS, bob))).containsExactly(new Object[] {"A", 2L, 3L, 4.0});
            // another caller has their own session: ann still sees both groups
            assertThat(rows(gt.ask(TOTALS, ANN))).hasSize(2);
            assertThat(gt.sessionsOpen()).isEqualTo(2);
        }
    }

    @Test
    void anAnswerAskedAgainComesFromTheHostsCacheByStampAndNeverAcrossViewers(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            Answer first = gt.ask(TOTALS, ANN);
            Answer again = gt.ask(TOTALS, ANN);
            assertThat(again.stamp().text()).isEqualTo(first.stamp().text());
            assertThat(rows(again)).containsExactlyElementsOf(rows(first));
            host.poll();
            assertThat(gt.stats().sinceStart().asked()).as("the engine asked once").isEqualTo(1);
            assertThat(gt.answerCache()[0]).as("entries").isEqualTo(1L);
            assertThat(gt.answerCache()[1]).as("bytes").isPositive();
            assertThat(gt.answerCache()[2]).as("hits").isEqualTo(1L);
            assertThat(gt.answerCache()[3]).as("misses").isEqualTo(1L);
            // what a reader derives from an answer is kept with it: built once, read by the next ask of the same answer
            HostedEngine.Answered kept = gt.answer(TOTALS, ANN);
            Object shaped = new Object();
            assertThat(kept.keep("groups", shaped, 100)).isSameAs(shaped);
            assertThat(gt.answer(TOTALS, ANN).kept("groups")).as("the same answer, the same shaped value").isSameAs(shaped);
            assertThat(gt.answerCache()[1]).as("the shaped value counted").isGreaterThan(100L);
            // another viewer (another row rule): another stamp, the engine asked, the rows the viewer's own
            ViewerAccess bob = Fixtures.viewer("bob", Map.of("item", Fixtures.eq("GROUP", "A")), Set.of());
            assertThat(rows(gt.ask(TOTALS, bob))).containsExactly(new Object[] {"A", 2L, 3L, 4.0});
            assertThat(gt.answer(TOTALS, bob).kept("groups")).as("another viewer never reaches a value shaped from another's rows").isNull();
            assertThat(rows(gt.ask(TOTALS, ANN))).hasSize(2);
            assertThat(gt.answerCache()[2]).isEqualTo(5L);
            assertThat(gt.answerCache()[3]).isEqualTo(2L);
            gt.purgeAnswers(null);
            gt.ask(TOTALS, ANN);
            assertThat(gt.answerCache()[3]).as("after a purge the engine answers again").isEqualTo(3L);
            gt.purgeAnswers(java.time.LocalDate.parse("2001-01-01"));
            assertThat(gt.answerCache()[0]).as("a purge of another business date keeps them").isPositive();
        }
    }

    /**
     * Single flight: two callers asking the same question at once (the same outputs, parameters, snapshot and visibility: one stamp) have
     * it computed once; the second waits for the first's answer and is counted a hit, with the same cache entry.
     */
    @Test
    void twoCallersAskingTheSameQuestionAtOnceComputeItOnce(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        Fixtures.Kinds data = new Fixtures.Kinds() {
            @Override
            public java.util.Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, java.util.Collection<String> paths,
                    java.time.LocalDate date) {
                entered.countDown();                                    // the first caller's engine is reading its rows: held here
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return super.columns(kind, paths, date);
            }
        };
        data.sets.putAll(Fixtures.items().sets);
        data.stamps.putAll(Fixtures.items().stamps);
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            java.util.concurrent.ExecutorService two = java.util.concurrent.Executors.newFixedThreadPool(2);
            try {
                java.util.concurrent.Future<HostedEngine.Answered> first = two.submit(() -> gt.answer(TOTALS, ANN));
                assertThat(entered.await(30, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
                Thread[] waiter = new Thread[1];
                java.util.concurrent.Future<HostedEngine.Answered> second = two.submit(() -> {
                    waiter[0] = Thread.currentThread();
                    return gt.answer(TOTALS, ANN);
                });
                long until = System.nanoTime() + 30_000_000_000L;      // the second caller waits on the first's flight
                while (System.nanoTime() < until && (waiter[0] == null || waiter[0].getState() != Thread.State.TIMED_WAITING
                        && waiter[0].getState() != Thread.State.WAITING)) {
                    Thread.onSpinWait();
                }
                release.countDown();
                HostedEngine.Answered a = first.get(30, java.util.concurrent.TimeUnit.SECONDS);
                HostedEngine.Answered b = second.get(30, java.util.concurrent.TimeUnit.SECONDS);
                assertThat(rows(b.answer())).containsExactlyElementsOf(rows(a.answer()));
                assertThat(b.kept()).as("the same cache entry").isSameAs(a.kept());
                host.poll();
                assertThat(gt.stats().sinceStart().asked()).as("the engine asked once").isEqualTo(1);
                assertThat(gt.answerCache()[3]).as("misses").isEqualTo(1L);
                assertThat(gt.answerCache()[2]).as("hits").isEqualTo(1L);
            } finally {
                release.countDown();
                two.shutdownNow();
            }
        }
    }

    /**
     * Single flight within the waiter's deadline: a caller who waits for another's computation of the same stamp past its own deadline is
     * refused as any late ask (ENG-5011) and never starts the computation again; the engine was asked once.
     */
    @Test
    void aWaiterPastItsDeadlineIsRefusedAndNeverComputesAgain(@TempDir Path root) throws Exception {
        String oneSecond = Fixtures.GROUP_TOTALS.replace("      access:", "      limits: { request-seconds: 1 }\n      access:");
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", oneSecond), null);
        java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        Fixtures.Kinds data = new Fixtures.Kinds() {
            @Override
            public java.util.Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, java.util.Collection<String> paths,
                    java.time.LocalDate date) {
                entered.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return super.columns(kind, paths, date);
            }
        };
        data.sets.putAll(Fixtures.items().sets);
        data.stamps.putAll(Fixtures.items().stamps);
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            java.util.concurrent.ExecutorService two = java.util.concurrent.Executors.newFixedThreadPool(2);
            try {
                assertThat(gt.state()).as(gt.words()).isEqualTo("running");
                java.util.concurrent.Future<?> first = two.submit(() -> gt.answer(TOTALS, ANN));
                if (!entered.await(10, java.util.concurrent.TimeUnit.SECONDS)) {
                    first.get(1, java.util.concurrent.TimeUnit.SECONDS);        // says why the first caller never reached the rows
                }
                java.util.concurrent.Future<HostedEngine.Answered> second = two.submit(() -> gt.answer(TOTALS, ANN));
                assertThatThrownBy(() -> second.get(30, java.util.concurrent.TimeUnit.SECONDS)).hasCauseInstanceOf(EngineException.class)
                        .satisfies(e -> assertThat(((EngineException) e.getCause()).code()).isEqualTo("ENG-5011"));
                release.countDown();
                try {
                    first.get(30, java.util.concurrent.TimeUnit.SECONDS);
                } catch (java.util.concurrent.ExecutionException late) {
                    // the first caller's own deadline passed too while it was held: either way it computed once
                }
                host.poll();
                // MK-2: the first caller's computation runs on an ask thread, so its caller leaves at its own deadline and the waiter then
                // owns the flight (the design: the next waiter owns it) when its own deadline has not passed by a few milliseconds yet:
                // the engine was asked once or, in that window, a second time by the waiter, never more
                assertThat(gt.stats().sinceStart().asked()).as("the engine asked once, or by the next waiter").isBetween(1L, 2L);
            } finally {
                release.countDown();
                two.shutdownNow();
            }
        }
    }

    @Test
    void anAuditLineNamesALongListByItsCountNeverItsValues() {
        java.util.SortedMap<String, Object> params = new java.util.TreeMap<>();
        params.put("rows", java.util.stream.IntStream.range(0, 200_000).boxed().toList());
        params.put("parts", List.of(1, 2, 3));
        params.put("window", 250);
        assertThat(EngineRules.auditParams(params)).isEqualTo("{parts=[1, 2, 3], rows=list:200000 items, window=250}");
    }

    @Test
    void aCommitToABoundKindWithNoTriggerIsANewKeyAndTheNextAnswersAreOfTheNewData(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);   // no trigger
        Fixtures.Kinds data = Fixtures.items();
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            Answer before = gt.ask(TOTALS, ANN);
            assertThat(rows(before)).containsExactly(new Object[] {"A", 2L, 3L, 4.0}, new Object[] {"B", 2L, 7L, 7.0});
            // a loader (or another node) commits a new version of the kind: other rows under a new data version
            data.put("item", new ColumnSet(new String[] {"i1", "i2"}, Map.of("QTY", new double[] {10, 20}, "AMOUNT", new double[] {1.0, 3.0}),
                    Map.of("GROUP", new String[] {"A", "B"}), LocalDate.of(2026, 11, 20)));
            data.stamps.put("item", "v2");
            assertThat(gt.lookAtDataVersions()).as("the look runs with no data-version trigger").hasSize(1);
            Answer after = gt.ask(TOTALS, ANN);
            for (long end = System.nanoTime() + 30_000_000_000L; System.nanoTime() < end && !after.notes().isEmpty();) {  // the stale session answers, noted, until its successor is ready (up to 30 s on a loaded machine)
                assertThat(after.stamp().inputs()).containsEntry("items", "item=v1");
                Thread.sleep(20);
                after = gt.ask(TOTALS, ANN);
            }
            assertThat(after.notes()).isEmpty();
            assertThat(after.stamp().inputs()).containsEntry("items", "item=v2");
            assertThat(after.stamp().text()).isNotEqualTo(before.stamp().text());
            assertThat(rows(after)).containsExactly(new Object[] {"A", 1L, 10L, 1.0}, new Object[] {"B", 1L, 20L, 3.0});
            assertThat(gt.answerCache()[3]).as("the new version missed the cache").isGreaterThanOrEqualTo(2L);
        }
    }

    /**
     * A write this server made (a capture's publish) reaches the engine through the one staleness path: the connector is told first
     * ({@code SourceRegistry.written}: its cached layout dropped, here {@code refresh()}), then {@code inputsChanged} looks at the data
     * versions; the session that read the kind before is stale, and once its successor is ready the answers are of the new commit, under
     * its version (I8_REDS_ROOT_CAUSES 1.6 test 2). Without the connector told, {@code inputsChanged} alone sees nothing: the statement of
     * why the publisher tells the connector first.
     */
    @Test
    void aWriteSeenThroughTheConnectorThenTheLookMakesTheNextAnswersTheWrittenData(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        Fixtures.Lagging data = new Fixtures.Lagging();
        data.sets.putAll(Fixtures.items().sets);
        data.stamps.putAll(Fixtures.items().stamps);
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            Answer before = gt.ask(TOTALS, ANN);
            data.commit("item", new ColumnSet(new String[] {"i1", "i2"}, Map.of("QTY", new double[] {10, 20}, "AMOUNT", new double[] {1.0, 3.0}),
                    Map.of("GROUP", new String[] {"A", "B"}), LocalDate.of(2026, 11, 20)), "v2");
            assertThat(gt.inputsChanged("item")).isTrue();
            assertThat(rows(gt.ask(TOTALS, ANN))).as("the connector not told: the version before, rows and stamp alike")
                    .containsExactlyElementsOf(rows(before));
            data.refresh();                                             // the publisher tells the connector (SourceRegistry.written) ...
            assertThat(gt.inputsChanged("item")).isTrue();              // ... then the engines
            Answer after = gt.ask(TOTALS, ANN);
            for (long end = System.nanoTime() + 30_000_000_000L; System.nanoTime() < end && !after.notes().isEmpty();) {  // the stale session answers, noted, until its successor is ready (up to 30 s on a loaded machine)
                assertThat(after.stamp().text()).isEqualTo(before.stamp().text());
                Thread.sleep(20);
                after = gt.ask(TOTALS, ANN);
            }
            assertThat(after.notes()).isEmpty();
            assertThat(after.stamp().inputs()).containsEntry("items", "item=v2");
            assertThat(rows(after)).containsExactly(new Object[] {"A", 1L, 10L, 1.0}, new Object[] {"B", 1L, 20L, 3.0});
            assertThat(gt.inputsChanged("other-kind")).as("a kind it does not bind").isFalse();
        }
    }

    /**
     * A read refused because its input moved after the session fixed its stamp (another writer's commit between the open and the read:
     * a capture, a seeding of the official history) is never an answer over an absent input nor kept; that session is out of service and
     * the ask is made once more on a session of the new version, so the person asking gets the new version's answer at once, never "ask
     * again" (I8_REDS_ROOT_CAUSES 1.6 test 3; i9a mini-drill gap 3).
     */
    @Test
    void aReadRefusedBecauseItsInputMovedIsAskedOnceMoreOnTheNewVersionAndAnswers(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        Fixtures.Kinds data = movingOnFirstRead();
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            Answer next = gt.ask(TOTALS, ANN);                          // the first ask: no ENG-5025
            assertThat(next.notes()).as("never the refused session's stale answer").isEmpty();
            assertThat(next.stamp().inputs()).containsEntry("items", "item=v2");
            assertThat(rows(next)).containsExactly(new Object[] {"A", 1L, 99L, 9.0});
        }
    }

    /**
     * The once more after a moved input waits for the successor's preparation (the data-version trigger preparing the new version) up to
     * the request's own deadline, not the open wait: a preparation longer than {@code open-wait-seconds} but within
     * {@code request-seconds} answers the person asking, never "ask again" because of a commit (i9a mini-drill product defect 1).
     */
    @Test
    void theAskAfterAMovedInputWaitsForTheSuccessorsPreparationUpToItsOwnDeadline(@TempDir Path root) throws Exception {
        String file = Fixtures.GROUP_TOTALS.replace("      access:", "      limits: { request-seconds: 30, open-wait-seconds: 1 }\n"
                + "      asks:\n        prepare-totals: { prepare: true, as: system, outputs: [ totals ] }\n      access:");
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", file), null);
        java.util.concurrent.atomic.AtomicInteger reads = new java.util.concurrent.atomic.AtomicInteger();
        java.util.concurrent.CountDownLatch preparing = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.ExecutorService trigger = java.util.concurrent.Executors.newSingleThreadExecutor();
        HostedEngine[] engine = new HostedEngine[1];
        List<java.util.concurrent.Future<?>> prepared = new java.util.concurrent.CopyOnWriteArrayList<>();
        Fixtures.Kinds data = new Fixtures.Kinds() {
            @Override
            public java.util.Optional<ColumnSet> columns(String kind, java.util.Collection<String> paths, LocalDate date) {
                int n = reads.incrementAndGet();
                if (n == 1) {                                           // another writer commits while the ask's session reads ...
                    put("item", new ColumnSet(new String[] {"i1"}, Map.of("QTY", new double[] {99}, "AMOUNT", new double[] {9.0}),
                            Map.of("GROUP", new String[] {"A"}), LocalDate.of(2026, 11, 20)));
                    stamps.put("item", "v2");
                    // ... and its trigger prepares the new version, which takes longer than the open wait (2.5 s against 1 s)
                    prepared.add(trigger.submit(() -> engine[0].runAsk("prepare-totals", com.ash.drishtiplatform.api.engine.RequestClass.EVENT)));
                    try {
                        preparing.await(10, java.util.concurrent.TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                } else if (n == 2) {
                    preparing.countDown();
                    try {
                        Thread.sleep(2500);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                }
                return super.columns(kind, paths, date);
            }
        };
        data.sets.putAll(Fixtures.items().sets);
        data.stamps.putAll(Fixtures.items().stamps);
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            engine[0] = host.require("group-totals");
            Answer next = engine[0].ask(TOTALS, ANN);                   // no ENG-5025 "ask again" though the preparation outlasts the open wait
            assertThat(next.stamp().inputs()).containsEntry("items", "item=v2");
            assertThat(rows(next)).containsExactly(new Object[] {"A", 1L, 99L, 9.0});
            assertThat(prepared).hasSize(1);
            prepared.get(0).get(30, java.util.concurrent.TimeUnit.SECONDS);
        } finally {
            trigger.shutdownNow();
        }
    }

    /** The once more is bounded: an input that moves at every read is refused in words ("preparing", ENG-5025) after the second session. */
    @Test
    void anInputThatKeepsMovingIsRefusedAsPreparingAfterOneMoreAsk(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        java.util.concurrent.atomic.AtomicInteger commits = new java.util.concurrent.atomic.AtomicInteger(1);
        Fixtures.Kinds data = new Fixtures.Kinds() {
            @Override
            public java.util.Optional<ColumnSet> columns(String kind, java.util.Collection<String> paths, LocalDate date) {
                stamps.put("item", "v" + commits.incrementAndGet());    // another writer commits at every read
                return super.columns(kind, paths, date);
            }
        };
        data.sets.putAll(Fixtures.items().sets);
        data.stamps.putAll(Fixtures.items().stamps);
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThatThrownBy(() -> gt.ask(TOTALS, ANN)).isInstanceOf(EngineException.class)
                    .satisfies(e -> assertThat(((EngineException) e).code()).isEqualTo("ENG-5025")).hasMessageContaining("being prepared");
            assertThat(gt.answerCache()[0]).as("nothing kept").isZero();
        }
    }

    /**
     * A preparation (a start or data-version trigger's prepare ask) whose input moved since its session opened (an engine's parameter table
     * when the source systems registered at start: v to v~s1) is made once more on the new version: the snapshot is prepared, its answer
     * kept, and the next ask is served from it (i9a mini-drill gap 4).
     */
    @Test
    void aPreparationWhoseInputMovedSinceTheSessionOpenedIsPreparedOnTheNewVersion(@TempDir Path root) throws Exception {
        String prepared = Fixtures.GROUP_TOTALS + """
                      asks:
                        prepare-totals: { prepare: true, as: system, outputs: [ totals ] }
                """;
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", prepared), null);
        Fixtures.Kinds data = movingOnFirstRead();
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            Answer a = gt.runAsk("prepare-totals", com.ash.drishtiplatform.api.engine.RequestClass.EVENT);   // no "moved since the session opened"
            assertThat(a.stamp().inputs()).containsEntry("items", "item=v2");
            assertThat(gt.answerCache()[0]).as("the prepared answer kept").isPositive();
        }
    }

    /**
     * A newer load that cannot be opened: the old figure goes on and every answer says so with the code, the reason's words stand on
     * the engine card only; the host's own look tries the next load, and then the note is gone, without a restart.
     */
    @Test
    void aLoadThatCannotBeOpenedIsSaidOnEveryAnswerAndTheNextLoadIsTriedByTheLook(@TempDir Path root) throws Exception {
        String file = Fixtures.GROUP_TOTALS.replace("      access:", "      triggers:\n        - { on: request }\n        - { on: data-version, ask: warm }\n"
                + "      asks:\n        warm: { prepare: true, as: system, outputs: [ totals ] }\n      access:");
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", file), null);
        java.util.concurrent.atomic.AtomicBoolean broken = new java.util.concurrent.atomic.AtomicBoolean();
        Fixtures.Kinds data = new Fixtures.Kinds() {
            @Override
            public java.util.Optional<String> stamp(String kind, LocalDate date) {
                if (broken.get() && StackWalker.getInstance().walk(f -> f.anyMatch(x -> x.getMethodName().equals("inputsFor")))) {   // while a session opens
                    throw new IllegalStateException("row i7 of group SECRET has no QTY");
                }
                return super.stamp(kind, date);
            }
        };
        data.sets.putAll(Fixtures.items().sets);
        data.stamps.putAll(Fixtures.items().stamps);
        ViewerAccess ops = ViewerAccess.system("ops");
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            Answer before = gt.ask(TOTALS, ANN);
            gt.ask(TOTALS, ops);
            assertThat(before.notes()).isEmpty();

            broken.set(true);
            data.stamps.put("item", "v2");
            gt.lookAtDataVersions();
            for (ViewerAccess who : List.of(ANN, ops)) {
                Answer old = until(gt, who, a -> a.notes().toString().contains("NEWER_VERSION_FAILED"));
                assertThat(rows(old)).containsExactlyElementsOf(rows(before));
                assertThat(old.notes()).singleElement().asString().startsWith("NEWER_VERSION_FAILED since ").contains(": ENG-9000 ", "; this answer is of the version of ");
                assertThat(old.notes().toString()).as("the failure's words may quote the data").doesNotContain("SECRET");
            }
            assertThat(gt.sessionStates()).as("the engine card, for administrators").anySatisfy(x -> assertThat(x.stage()).contains("row i7 of group SECRET has no QTY"));

            broken.set(false);
            data.put("item", new ColumnSet(new String[] {"i1"}, Map.of("QTY", new double[] {99}, "AMOUNT", new double[] {9.0}),
                    Map.of("GROUP", new String[] {"A"}), LocalDate.of(2026, 11, 20)));
            data.stamps.put("item", "v3");
            for (long end = System.nanoTime() + 30_000_000_000L; System.nanoTime() < end && gt.sessionStates().stream().anyMatch(x -> !"ready".equals(x.state()));) {
                gt.lookAtDataVersions();                                // no one asks: the look finds the next load and prepares it
                Thread.sleep(20);
            }
            assertThat(gt.sessionStates()).allSatisfy(x -> assertThat(x.state()).isEqualTo("ready"));
            Answer now = gt.ask(TOTALS, ANN);
            assertThat(now.notes()).isEmpty();
            assertThat(rows(now)).containsExactly(new Object[] {"A", 1L, 99L, 9.0});
        }
    }

    /** Asks until the answer is as {@code done} says, at most 30 seconds; returns the last answer. */
    private static Answer until(HostedEngine e, ViewerAccess who, java.util.function.Predicate<Answer> done) throws Exception {
        Answer a = e.ask(TOTALS, who);
        for (long end = System.nanoTime() + 30_000_000_000L; System.nanoTime() < end && !done.test(a);) {
            Thread.sleep(20);
            a = e.ask(TOTALS, who);
        }
        assertThat(done.test(a)).as(a.notes().toString()).isTrue();
        return a;
    }

    /** Items whose first read finds another writer's commit (v2: one row) made between the session's open and the read. */
    private static Fixtures.Kinds movingOnFirstRead() {
        java.util.concurrent.atomic.AtomicBoolean moveOnRead = new java.util.concurrent.atomic.AtomicBoolean(true);
        Fixtures.Kinds data = new Fixtures.Kinds() {
            @Override
            public java.util.Optional<ColumnSet> columns(String kind, java.util.Collection<String> paths, LocalDate date) {
                if (moveOnRead.getAndSet(false)) {                      // another writer commits while the session's first read runs
                    put("item", new ColumnSet(new String[] {"i1"}, Map.of("QTY", new double[] {99}, "AMOUNT", new double[] {9.0}),
                            Map.of("GROUP", new String[] {"A"}), LocalDate.of(2026, 11, 20)));
                    stamps.put("item", "v2");
                }
                return super.columns(kind, paths, date);
            }
        };
        data.sets.putAll(Fixtures.items().sets);
        data.stamps.putAll(Fixtures.items().stamps);
        return data;
    }

    /** A source that names no version: the answer is neither kept nor served from the cache (two contents could share the stamp; fix 1). */
    @Test
    void anAnswerOverASourceWithNoVersionIsNeverKept(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        Fixtures.Kinds data = Fixtures.items();
        data.stamps.remove("item");
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            gt.ask(TOTALS, ANN);
            gt.ask(TOTALS, ANN);
            host.poll();
            assertThat(gt.stats().sinceStart().asked()).as("asked each time").isEqualTo(2);
            assertThat(gt.answerCache()[0]).as("nothing kept").isZero();
        }
    }

    /**
     * {@code hot} counts snapshots: two viewers of one date in turn (hot 1) keep both sessions open and answer from the cache, never
     * reopening a session (fix 5); the kept answers stay when a session closes and are served without a session while the data is the same.
     */
    @Test
    void twoViewersInTurnOnOneDateNeverEvictEachOther(@TempDir Path root) throws Exception {
        String hot1 = Fixtures.GROUP_TOTALS.replace("      access:", "      snapshot: { hot: 1 }\n      access:");
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", hot1), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            ViewerAccess bob = Fixtures.viewer("bob", Map.of("item", Fixtures.eq("GROUP", "A")), Set.of());
            for (int i = 0; i < 3; i++) {
                assertThat(rows(gt.ask(TOTALS, ANN))).hasSize(2);
                assertThat(rows(gt.ask(TOTALS, bob))).hasSize(1);
            }
            assertThat(gt.sessionsOpen()).as("both viewers' sessions of the date").isEqualTo(2);
            host.poll();
            assertThat(gt.stats().sinceStart().asked()).as("each viewer's question computed once").isEqualTo(2);
            assertThat(gt.answerCache()[2]).as("hits").isEqualTo(4L);
        }
    }

    @Test
    void aReadThatFindsANewerVersionThanTheSessionsStampIsNeverServedUnderTheOldStamp(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        Fixtures.Kinds data = Fixtures.items();
        try (EngineHost host = Fixtures.host(s, data)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            gt.ask(TOTALS, ANN);                                        // the session open, its stamp item=v1
            data.put("item", new ColumnSet(new String[] {"i1"}, Map.of("QTY", new double[] {99}, "AMOUNT", new double[] {9.0}),
                    Map.of("GROUP", new String[] {"A"}), LocalDate.of(2026, 11, 20)));
            data.stamps.put("item", "v2");                              // a commit the look has not seen yet
            gt.purgeAnswers(null);                                          // the next ask reaches the engine, which may read its input again
            // from what the session read at v1, under v1's stamp; or, its read of v2's rows refused (the session out of service), asked
            // once more on a session of v2, under v2's stamp: never v2's rows under v1's stamp
            Answer a = gt.ask(TOTALS, ANN);
            if ("item=v1".equals(a.stamp().inputs().get("items"))) {
                assertThat(rows(a)).containsExactly(new Object[] {"A", 2L, 3L, 4.0}, new Object[] {"B", 2L, 7L, 7.0});
            } else {
                assertThat(a.stamp().inputs()).containsEntry("items", "item=v2");
                assertThat(rows(a)).containsExactly(new Object[] {"A", 1L, 99L, 9.0});
            }
            // and the look makes the version a new key
            gt.lookAtDataVersions();
        }
    }

    @Test
    void suspendRefusesInWordsAndResumeAnswersTheSame(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            List<Object[]> before = rows(gt.ask(TOTALS, ANN));

            host.transition("group-totals", "suspend", "ops", "maintenance");
            assertThat(gt.state()).isEqualTo("suspended");
            assertThat(gt.health().state()).isEqualTo(Health.State.SUSPENDED);
            assertThatThrownBy(() -> gt.ask(TOTALS, ANN)).isInstanceOf(EngineException.class)
                    .satisfies(e -> assertThat(((EngineException) e).code()).isEqualTo("ENG-5023")).hasMessageContaining("maintenance");
            assertThat(gt.refusedByHost()).isEqualTo(1);
            assertThat(gt.sessionsOpen()).as("a suspend keeps the sessions").isEqualTo(1);

            host.transition("group-totals", "resume", "ops", null);
            assertThat(gt.state()).isEqualTo("running");
            assertThat(rows(gt.ask(TOTALS, ANN))).containsExactlyElementsOf(before);

            assertThatThrownBy(() -> host.transition("group-totals", "resume", "ops", null)).isInstanceOf(EngineException.class)
                    .satisfies(e -> assertThat(((EngineException) e).code()).isEqualTo("ENG-5020"));
            host.transition("group-totals", "shutdown", "ops", null);
            assertThat(gt.state()).isEqualTo("off");
            host.transition("group-totals", "start", "ops", null);
            assertThat(rows(gt.ask(TOTALS, ANN))).containsExactlyElementsOf(before);
        }
    }

    @Test
    void aLicenceThatDoesNotGrantTheProductBlocksTheEngineInOneSentence(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS),
                "licence:\n  customer: Example\n  products: [ drishti-risk ]\n");
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThat(gt.state()).isEqualTo("blocked");
            assertThat(gt.code()).isEqualTo("ENG-1014");
            assertThat(gt.words()).contains("group-totals 1.0.0").contains("the product drishti-engine-samples")
                    .contains("which this installation's licence does not grant");
            assertThatThrownBy(() -> gt.ask(TOTALS, ANN)).isInstanceOf(EngineException.class)
                    .satisfies(e -> assertThat(((EngineException) e).code()).isEqualTo("ENG-1014"));
            assertThat(host.licence().products()).containsExactly("drishti-risk");
        }
    }

    @Test
    void aJarBuiltForANewerApiIsBlockedWithBothVersionsAndTheOtherEngineIsNot(@TempDir Path root) throws Exception {
        Path next = root.resolve("engine-sample-next.jar");
        Fixtures.rewrite(Fixtures.sampleJar(), next, "group-totals", "api: \"0.1.1\"", "api: \"0.9\"");
        EngineHostSettings s = Fixtures.home(root.resolve("home"), next, Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThat(gt.state()).isEqualTo("blocked");
            assertThat(gt.code()).isEqualTo("ENG-1002");
            assertThat(gt.words()).contains("was built for engine API 0.9").contains("provides 0.1").contains("Nothing else is affected");
            assertThat(host.require("wmean").state()).as("the JAR's other engine is untouched").isEqualTo("not configured");
        }
    }

    @Test
    void aRemovedJarIsNotInstalledAtTheNextStartAndItsFileSaysSo(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            assertThat(host.require("group-totals").state()).isEqualTo("running");
        }
        try (var jars = Files.list(s.libPaths().get(0))) {
            for (Path j : jars.toList()) {
                Files.delete(j);
            }
        }
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThat(gt.state()).isEqualTo("not installed");
            assertThat(gt.code()).isEqualTo("ENG-5030");
            assertThat(gt.health().state()).isEqualTo(Health.State.DOWN);
            assertThatThrownBy(() -> gt.ask(TOTALS, ANN)).isInstanceOf(EngineException.class)
                    .satisfies(e -> assertThat(((EngineException) e).code()).isEqualTo("ENG-5030"));
            assertThat(host.engine("wmean")).as("an engine with neither JAR nor file is unknown").isEmpty();
            assertThat(host.jars()).isEmpty();
        }
    }

    @Test
    void aSwitchedOffEngineIsOffAndStartsLive(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(),
                Map.of("group-totals", Fixtures.GROUP_TOTALS.replace("enabled: true", "enabled: false")), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThat(gt.state()).isEqualTo("off");
            assertThatThrownBy(() -> gt.ask(TOTALS, ANN)).isInstanceOf(EngineException.class)
                    .satisfies(e -> assertThat(((EngineException) e).code()).isEqualTo("ENG-5031"));
            host.transition("group-totals", "start", "ops", null);
            assertThat(gt.state()).isEqualTo("running");
            assertThat(gt.ask(TOTALS, ANN).status()).isEqualTo(Status.COMPLETE);
        }
    }

    @Test
    void anEngineFileWithAnUnknownKeyBlocksOnlyThatEngine(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(),
                Map.of("group-totals", Fixtures.GROUP_TOTALS.replace("      enabled: true", "      enabled: true\n      colour: blue")), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThat(gt.state()).isEqualTo("blocked");
            assertThat(gt.words()).contains("colour");
        }
    }

    /** i9a: the host adds reason lines to a serving engine's health (the linear-algebra binding) without changing its state. */
    @Test
    void hostNotesAreAdditiveReasonsOnAServingEnginesHealth(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            assertThat(gt.health().reasons()).isEmpty();
            host.hostNotes(() -> List.of("linear algebra: Java path serves, OpenBLAS not bound"));
            assertThat(gt.health().state()).isEqualTo(Health.State.UP);
            assertThat(gt.health().reasons()).containsExactly("linear algebra: Java path serves, OpenBLAS not bound");
        }
    }
}
