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

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.Tables;
import com.ash.drishtiplatform.api.engine.host.AnswerSpill;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * E-D: an answer over the spill threshold is written once to a file under {@code <data>/engines/<id>/answers} and kept read in place from
 * its mapping, off the heap; the file goes with its cache entry, the folder is emptied at the host's start and close, and nothing is written
 * when the cache or the spill is off or the ask is published.
 */
@Tag("kernel")
class SpilledAnswersTest {

    private static final HostedEngine.Ask TOTALS = new HostedEngine.Ask(List.of("totals"), Map.of(), Map.of(), null, false);
    private static final HostedEngine.Ask PUBLISHED = new HostedEngine.Ask(List.of("totals"), Map.of(), Map.of(), null, true);
    private static final ViewerAccess ANN = Fixtures.viewer("ann", Map.of(), Set.of());

    /** Six hundred items in three hundred groups: a "totals" answer of three hundred rows, well over one KB. */
    private static Fixtures.Kinds manyGroups() {
        int n = 600;
        String[] ids = new String[n];
        String[] groups = new String[n];
        double[] qty = new double[n];
        double[] amount = new double[n];
        for (int i = 0; i < n; i++) {
            ids[i] = "i" + i;
            groups[i] = "G" + (i % 300);
            qty[i] = i % 7 + 1;
            amount[i] = 1.25 * (i % 11);
        }
        Fixtures.Kinds k = new Fixtures.Kinds();
        k.put("item", new ColumnSet(ids, Map.of("QTY", qty, "AMOUNT", amount), Map.of("GROUP", groups), LocalDate.of(2026, 11, 20)));
        return k;
    }

    private static EngineHost host(Path root, Map<String, String> site) throws IOException {
        Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        EngineHostSettings s = EngineHostSettings.of(site::get, root, root.resolve("config"), root.resolve("data"));
        return Fixtures.host(s, manyGroups());
    }

    private static Path answers(Path root) {
        return root.resolve("data/engines/group-totals/answers");
    }

    static List<Path> files(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(Files::isRegularFile).toList();
        }
    }

    private static final Map<String, String> SPILL = Map.of("drishti.engine-lib.answers-spill-kb", "1");

    @Test
    void anAnswerOverTheThresholdIsKeptSpilledAndServedAgainFromItsMappingAndAPurgeDeletesTheFile(@TempDir Path root) throws Exception {
        try (EngineHost host = host(root, SPILL)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            Answer first = gt.ask(TOTALS, ANN);
            assertThat(AnswerSpill.spilled(first)).as("the answer served and kept is read in place").isTrue();
            assertThat(files(answers(root))).hasSize(1);
            Answer again = gt.ask(TOTALS, ANN);
            assertThat(AnswerSpill.spilled(again)).isTrue();
            assertThat(Tables.rows(again.table("totals"))).hasSize(300).containsExactlyElementsOf(Tables.rows(first.table("totals")));
            assertThat(gt.answerCache()[2]).as("the second ask is a hit").isEqualTo(1L);
            assertThat(host.answerCaches().get("group-totals").mappedBytes()).isPositive();
            assertThat(host.answerCaches().get("group-totals").mappedEntries()).isEqualTo(1);
            assertThat(host.spillFailures("group-totals")).isZero();
            gt.purgeAnswers(null);
            assertThat(files(answers(root))).as("a purge deletes the file").isEmpty();
            assertThat(host.answerCaches().get("group-totals").mappedEntries()).isZero();
        }
    }

    @Test
    void filesLeftInTheFolderAreRemovedAtTheStartAndTheFolderIsEmptyAtTheClose(@TempDir Path root) throws Exception {
        Files.createDirectories(answers(root).resolve("ab"));
        Files.writeString(answers(root).resolve("ab/" + "0".repeat(40) + ".ans"), "left by a run that is gone");
        try (EngineHost host = host(root, SPILL)) {
            host.start();
            assertThat(files(answers(root))).as("the start emptied it").isEmpty();
            host.require("group-totals").ask(TOTALS, ANN);
            assertThat(files(answers(root))).hasSize(1);
        }
        assertThat(files(answers(root))).as("the close emptied it").isEmpty();
    }

    @Test
    void withTheCacheOffOrTheSpillOffOrAPublishedAskNothingIsWritten(@TempDir Path root) throws Exception {
        try (EngineHost host = host(root.resolve("a"), Map.of("drishti.engine-lib.answers-spill-kb", "1", "drishti.engine-lib.answers-mb", "0"))) {
            host.start();
            assertThat(AnswerSpill.spilled(host.require("group-totals").ask(TOTALS, ANN))).isFalse();
            assertThat(files(answers(root.resolve("a")))).isEmpty();
        }
        try (EngineHost host = host(root.resolve("b"), Map.of("drishti.engine-lib.answers-spill-kb", "0"))) {
            host.start();
            Answer a = host.require("group-totals").ask(TOTALS, ANN);
            assertThat(AnswerSpill.spilled(a)).as("spill 0: never").isFalse();
            assertThat(Tables.rows(a.table("totals"))).hasSize(300);
            assertThat(files(answers(root.resolve("b")))).isEmpty();
        }
        try (EngineHost host = host(root.resolve("c"), SPILL)) {
            host.start();
            assertThat(AnswerSpill.spilled(host.require("group-totals").ask(PUBLISHED, ANN))).as("a published ask is never kept").isFalse();
            assertThat(files(answers(root.resolve("c")))).isEmpty();
        }
    }

    @Test
    void twoCallersOfOneStampAtOnceLeaveOneFile(@TempDir Path root) throws Exception {
        try (EngineHost host = host(root, SPILL)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            ExecutorService pool = FaultHome.daemons();
            try {
                Callable<Answer> ask = () -> gt.ask(TOTALS, ANN);
                Future<Answer> a = pool.submit(ask);
                Future<Answer> b = pool.submit(ask);
                assertThat(Tables.rows(a.get().table("totals"))).containsExactlyElementsOf(Tables.rows(b.get().table("totals")));
            } finally {
                pool.shutdownNow();
            }
            assertThat(files(answers(root))).hasSize(1);
            assertThat(host.answerCaches().get("group-totals").mappedEntries()).isEqualTo(1);
        }
    }

    /** What a module does with an answer: the list it makes of it, {@code bytes} heavy, kept with the answer; counts how often it is made. */
    private static void askAndList(HostedEngine gt, long bytes, java.util.concurrent.atomic.AtomicInteger made) throws Exception {
        HostedEngine.Answered a = gt.answer(TOTALS, ANN);
        assertThat(Tables.rows(a.answer().table("totals"))).hasSize(300);
        if (a.kept("list") == null) {
            made.incrementAndGet();
            a.keep("list", "a list of " + bytes, bytes);
        }
    }

    private static EngineHost hostOn(Path root, Map<String, String> site, long heapMb) throws IOException {
        Fixtures.home(root, Fixtures.sampleJar(), Map.of("group-totals", Fixtures.GROUP_TOTALS), null);
        return Fixtures.host(EngineHostSettings.of(site::get, root, root.resolve("config"), root.resolve("data"), heapMb << 20, 1L << 40), manyGroups());
    }

    @Test
    void anAnswerWithAListThatFitsIsComputedOnceForTwoAsksAndOneThatDoesNotIsNamed(@TempDir Path root) throws Exception {
        long list = 50L << 20;                                          // the index a module makes of a date of a million positions
        try (EngineHost host = hostOn(root.resolve("fits"), Map.of(), 16 * 1024)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            var made = new java.util.concurrent.atomic.AtomicInteger();
            askAndList(gt, list, made);
            askAndList(gt, list, made);
            assertThat(gt.answerCache()[3]).as("computed once").isEqualTo(1L);
            assertThat(gt.answerCache()[2]).as("the second ask is a hit").isEqualTo(1L);
            assertThat(made).as("the list is made once").hasValue(1);
            assertThat(host.answerCaches().get("group-totals").oversized()).isZero();
        }
        List<String> said = new java.util.concurrent.CopyOnWriteArrayList<>();
        java.util.logging.Logger log = java.util.logging.Logger.getLogger(com.ash.drishtiplatform.api.engine.host.AnswerCache.class.getName());
        java.util.logging.Handler h = new java.util.logging.Handler() {
            @Override public void publish(java.util.logging.LogRecord r) { said.add(r.getMessage()); }
            @Override public void flush() { }
            @Override public void close() { }
        };
        log.addHandler(h);
        try (EngineHost host = hostOn(root.resolve("heavy"), Map.of("drishti.engine-lib.answers-mb", "40"), 16 * 1024)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            var made = new java.util.concurrent.atomic.AtomicInteger();
            askAndList(gt, list, made);
            askAndList(gt, list, made);
            assertThat(gt.answerCache()[3]).as("a list heavier than the share is not kept, and the answer goes with it").isEqualTo(2L);
            assertThat(made).hasValue(2);
            assertThat(files(answers(root.resolve("heavy")))).isEmpty();
            assertThat(host.answerCaches().get("group-totals").oversized()).as("counted for Admin, Caches").isEqualTo(2L);
            assertThat(gt.unmet()).isGreaterThanOrEqualTo(list);
            assertThat(said).anyMatch(m -> m.contains("engine group-totals: an answer of 50 MB is heavier than the host's answer cache") && m.contains("is not kept"));
        } finally {
            log.removeHandler(h);
        }
    }

    @Test
    void theFilesOfTwoLargeIndexesBothStay(@TempDir Path root) {
        var schema = new com.ash.drishtiplatform.api.engine.TableSchema("t", List.of(com.ash.drishtiplatform.api.engine.ColumnSchema.of("v", "number", false)), List.of(), List.of());
        var rows = Tables.of(schema);
        for (int i = 0; i < 20_000; i++) {
            rows.row(i * 0.5);
        }
        var table = rows.build();
        AnswerSpill spill = new AnswerSpill(root, com.ash.drishtiplatform.api.engine.host.KeptImages.Mapper.JDK, 1);
        java.util.function.Function<String, Answer> index = date -> spill.keep(new Answer(com.ash.drishtiplatform.api.engine.Status.COMPLETE, List.of(table), List.of(),
                new com.ash.drishtiplatform.api.engine.Stamp("e", "1", "d", "o", new java.util.TreeMap<>(), date, 0), List.of()));
        long file = AnswerSpill.mappedBytes(index.apply("size"));
        double mb = file / 653.0;                                       // scaled down: this file stands for an index file of 653 MB
        long[] floors = {1638, 768, 32, 16};                            // the engines of a server with a heap of 16 GB
        for (long total : new long[] {1024, EngineHostSettings.automaticMapped(819L << 20, 1L << 40) >> 20}) {
            var cache = new com.ash.drishtiplatform.api.engine.host.AnswerCache(1L << 20);
            cache.maximumMapped(EngineHost.answerShares((long) (total * mb), floors, new long[4], new long[4])[0]);
            cache.put(index.apply(total + " day 1"), "e", "date=1");
            cache.put(index.apply(total + " day 2"), "e", "date=2");
            assertThat(cache.mappedEntries()).as("files of two dates within " + total + " MB").isEqualTo(total == 1024 ? 1 : 2);
        }
    }

    @Test
    void anAnswerWhoseFileCannotBeWrittenIsServedAndLeavesNoFile(@TempDir Path root) throws Exception {
        try (EngineHost host = host(root, SPILL)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            Files.createDirectories(answers(root).getParent());
            Files.deleteIfExists(answers(root));
            Files.writeString(answers(root), "a file where the folder should be: every write fails, as on a full disk");
            host.answerCaches().get("group-totals").maximum(1_000);          // heavier than its heap share, as a large index is
            Answer a = gt.ask(TOTALS, ANN);
            assertThat(Tables.rows(a.table("totals"))).hasSize(300);
            assertThat(AnswerSpill.spilled(a)).isFalse();
            assertThat(host.spillFailures("group-totals")).as("counted for Admin, Caches").isEqualTo(1L);
            assertThat(files(answers(root))).isEmpty();
            assertThat(host.answerCaches().get("group-totals").size()).as("nothing kept").isZero();
        }
    }

    @Test
    void anAnswerTheCacheCannotKeepLeavesNoFile(@TempDir Path root) throws Exception {
        try (EngineHost host = host(root, SPILL)) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            host.answerCaches().get("group-totals").maximumMapped(1);       // no room for any mapping: the answer is served, not kept
            Answer a = gt.ask(TOTALS, ANN);
            assertThat(Tables.rows(a.table("totals"))).hasSize(300);
            assertThat(files(answers(root))).as("its file went with the refusal").isEmpty();
            assertThat(host.answerCaches().get("group-totals").size()).isZero();
        }
    }

    @Test
    void theHeapTierNeverPassesItsCapWhileTheMappedSecondTierGrows(@TempDir Path root) throws Exception {
        try (EngineHost host = host(root, Map.of("drishti.engine-lib.answers-spill-kb", "1", "drishti.engine-lib.answers-mb", "1"))) {
            host.start();
            HostedEngine gt = host.require("group-totals");
            host.answersMaximum(200L << 20);                              // the memory budget lends far more than the cap
            assertThat(host.answersMaximum()).as("a loan never lifts the heap tier over its cap").isEqualTo(1L << 20);
            long mapped = 0;
            for (int i = 0; i < 40; i++) {
                gt.ask(new HostedEngine.Ask(List.of("totals"), Map.of(), Map.of(), null, false), Fixtures.viewer("u" + i, Map.of(), Set.of()));
                assertThat(host.answersBytes()).isLessThanOrEqualTo(1L << 20);
                assertThat(host.answerCaches().get("group-totals").maximum()).isLessThanOrEqualTo(1L << 20);
                mapped = Math.max(mapped, host.answersMappedBytes());
            }
            assertThat(mapped).as("the answers sit in the mapped tier").isPositive();
            assertThat(host.spillFailures("group-totals")).isZero();
        }
    }
}
