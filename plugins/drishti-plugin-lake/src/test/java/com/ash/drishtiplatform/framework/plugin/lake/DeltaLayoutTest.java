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
package com.ash.drishtiplatform.framework.plugin.lake;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A table laid out as a pack declares (src/test/resources/lake-layout, written by tools/samplegen/layout.py: 40
 * trades a day over two days, sorted by id into files of 15 rows, row groups of 4, with mtm, book, nettingSet and
 * counterparty.id promoted beside the document). The fast paths (one file and row group per read, ids from the id
 * column, columns for searches and reverse lookups) answer exactly what the documents say. Native engine here,
 * Hadoop's in {@link DeltaLayoutHadoopTest}.
 */
@Tag("kernel")
class DeltaLayoutTest {

    static Path root;
    static final List<String> PROMOTED = List.of("mtm", "book", "nettingSet", "counterparty.id");

    @BeforeAll
    static void copy() throws Exception {
        root = copyOfLayout();
    }

    /** A copy of the laid-out lake of src/test/resources/lake-layout, in a new temporary folder. */
    static Path copyOfLayout() throws Exception {
        Path root = Files.createTempDirectory("drishti-lake-layout");
        Path src = Path.of(TestRoots.module(), "src", "test", "resources", "lake-layout");
        try (Stream<Path> files = Files.walk(src)) {
            for (Path f : files.toList()) {
                Path to = root.resolve(src.relativize(f).toString());
                if (Files.isDirectory(f)) {
                    Files.createDirectories(to);
                } else {
                    Files.copy(f, to);
                }
            }
        }
        return root;
    }

    /** The Delta engine these tests read with. */
    protected String engine() {
        return "native";
    }

    private LakeSourcePlugin plugin(boolean laidOut, String... extra) throws Exception {
        Map<String, String> s = new HashMap<>(Map.of("layout.trade.search", "true", "layout.counterparty.search", "true", "root", root.toString(), "domain", "desk", "source-name", "lake", "engine", engine()));
        if (laidOut) {
            s.put("layout.trade.columns", String.join(",", PROMOTED) + (extra.length > 0 ? "," + String.join(",", extra) : ""));
        }
        LakeSourcePlugin p = LakeSourcePlugin.of("delta");
        p.start(DatedSourceContract.context(s));
        return p;
    }

    /** BI runs' planner (ARCHITECTURE.md §28 4.1): a date's rows from the add actions' numRecords, equal to the true count; a date without files is 0. */
    @Test
    void rowEstimateSumsTheAddActionsRecordCounts() throws Exception {
        LakeSourcePlugin p = plugin(true);
        for (LocalDate d : List.of(LocalDate.of(2026, 9, 29), LocalDate.of(2026, 9, 30))) {
            com.ash.drishtiplatform.api.RowEstimate e = p.rowEstimate("trade", d).orElseThrow();
            assertThat(e.basis()).isEqualTo("delta-stats");
            assertThat(e.rows()).isEqualTo(p.columns("trade", List.of("mtm"), AsOf.of(d)).orElseThrow().size());
        }
        assertThat(p.rowEstimate("trade", LocalDate.of(2026, 9, 27)).orElseThrow().rows()).isZero();
        assertThat(p.rowEstimate("no-such-kind", LocalDate.of(2026, 9, 29))).isEmpty();
    }

    @Test
    void oneEntityIsReadFromItsFileOnEachDate() throws Exception {
        LakeSourcePlugin p = plugin(true);
        assertThat(p.fetch(EntityRef.of("trade", "T-033")).orElseThrow().data().get("mtm").asDouble()).isEqualTo(13_100);
        assertThat(p.fetch(EntityRef.of("trade", "T-033"), AsOf.of(LocalDate.of(2026, 9, 29))).orElseThrow().data().get("mtm").asDouble())
                .isEqualTo(13_000);
        assertThat(p.fetch(EntityRef.of("trade", "T-001")).orElseThrow().data().get("counterparty").get("name").asText()).isEqualTo("Party 1");
        assertThat(p.fetch(EntityRef.of("trade", "T-999"))).isEmpty();
        assertThat(p.search("trade", "T-03", 50)).hasSize(10);                 // ids from the id column alone
        assertThat(p.cacheStats()).containsEntry("partitions", 0L);           // no whole day was loaded
    }

    /**
     * {@code layout.<kind>.type-ahead}: the values of the named promoted columns join each hit's subtitle, so the type-ahead finds an
     * entity by them (a company by its name, not only its ticker); undeclared, only ids match.
     */
    @Test
    void typeAheadColumnsFindAnEntityByTheirValues() throws Exception {
        Map<String, String> s = new HashMap<>(Map.of("layout.trade.search", "true", "layout.counterparty.search", "true", "root", root.toString(), "domain", "desk", "source-name", "lake", "engine", engine(),
                "layout.trade.columns", String.join(",", PROMOTED), "layout.trade.type-ahead", "book, counterparty.id"));
        LakeSourcePlugin p = LakeSourcePlugin.of("delta");
        p.start(DatedSourceContract.context(s));
        var hits = p.search("trade", "CP-1", 100);
        assertThat(hits).isNotEmpty().allSatisfy(h -> assertThat(h.subtitle()).contains("CP-1").endsWith("trade · lake"));
        ColumnSet c = p.columns("trade", List.of("counterparty.id"), AsOf.LATEST).orElseThrow();
        long withCp1 = java.util.stream.IntStream.range(0, c.size()).filter(i -> String.valueOf(c.value("counterparty.id", i)).startsWith("CP-1"))
                .count();
        assertThat(hits).hasSize((int) withCp1);
        var t001 = p.search("trade", "T-001", 5).get(0);
        assertThat(t001.subtitle()).startsWith(p.fetch(EntityRef.of("trade", "T-001")).orElseThrow().data().get("book").asText() + " · ");
        assertThat(plugin(true).search("trade", "CP-1", 100)).isEmpty();               // undeclared: ids alone
    }

    /**
     * A type-ahead words read that fails (a busy machine, a file being rewritten) never empties the search silently: a kind listed before
     * keeps its earlier ids and words, a first listing is found by id only, and in both cases the search says why until the words read.
     */
    @Test
    void aTypeAheadWordsReadThatFailsKeepsTheEarlierWordsAndTheSearchSaysWhy() throws Exception {
        Map<String, String> s = new HashMap<>(Map.of("layout.trade.search", "true", "root", root.toString(), "domain", "desk", "source-name", "lake", "engine", engine(),
                "layout.trade.columns", String.join(",", PROMOTED), "layout.trade.type-ahead", "book, counterparty.id", "columns-cache-mb", "16"));
        LakeSourcePlugin p = LakeSourcePlugin.of("delta");
        p.start(DatedSourceContract.context(s));
        int byWord = p.search("trade", "CP-1", 100).size();
        assertThat(byWord).isPositive();
        java.util.concurrent.atomic.AtomicBoolean failing = new java.util.concurrent.atomic.AtomicBoolean(true);
        p.columnSets = failingWhile(p.columnSets, failing);
        p.purgeCaches();
        int warned = p.lakeSearch.wordsWarnings.get();
        p.reindex();                                                                 // listed before: the earlier words stay
        assertThat(p.search("trade", "CP-1", 100)).hasSize(byWord);
        assertThat(p.listingProblem("trade")).isPresent();
        p.reindex();                                                                 // the same listing fails again: said once
        assertThat(p.lakeSearch.wordsWarnings.get() - warned).as("warnings for one kind and listing").isEqualTo(1);
        p.lakeTables.listed.remove("trade");                                         // as on a first listing
        p.reindex();
        assertThat(p.search("trade", "CP-1", 100)).isEmpty();
        assertThat(p.search("trade", "T-001", 5)).isNotEmpty();                      // found by id
        assertThat(p.listingProblem("trade")).hasValueSatisfying(why -> assertThat(why).contains("found by id only").doesNotContain("it lists none"));
        String stamp = p.lakeTables.versions.get("trade");
        failing.set(false);
        p.reindex();                                                                 // the same table version: the words read now, and index again
        assertThat(p.lakeTables.versions.get("trade")).isEqualTo(stamp);
        assertThat(p.search("trade", "CP-1", 100)).hasSize(byWord);
        assertThat(p.listingProblem("trade")).isEmpty();
    }

    /** The earlier day of the laid-out table (a weekend or holiday date reads it): its listing is built once per table version and day. */
    private static final LocalDate EARLIER = LocalDate.parse("2026-09-29");

    private static Map<String, String> wordsSettings(Path lake) {
        return new HashMap<>(Map.of("layout.trade.search", "true", "root", lake.toString(), "domain", "desk", "source-name", "lake", "engine", "native",
                "layout.trade.columns", String.join(",", PROMOTED), "layout.trade.type-ahead", "book, counterparty.id", "columns-cache-mb", "16"));
    }

    @Test
    void anEarlierDaysListingIsBuiltOncePerTableVersionAndDay() throws Exception {
        Map<String, String> s = wordsSettings(root);
        s.put("engine", engine());
        LakeSourcePlugin p = LakeSourcePlugin.of("delta");
        p.start(DatedSourceContract.context(s));
        int byWord = p.search("trade", "CP-1", 100, AsOf.of(EARLIER)).size();
        assertThat(byWord).isPositive();
        int built = p.lakeSearch.earlierDayBuilds.get();
        for (String text : List.of("C", "CP", "CP-1", "T-0", "T-001")) {               // keystrokes
            assertThat(p.search("trade", text, 100, AsOf.of(EARLIER))).isNotEmpty();
        }
        assertThat(p.lakeSearch.earlierDayBuilds.get()).as("built again for the same version and day").isEqualTo(built);
        assertThat(p.search("trade", "CP-1", 100, AsOf.of(EARLIER))).hasSize(byWord);
    }

    /**
     * An earlier day whose words cannot be read is listed by id only, logged once, and the listing says partial; it is not kept, so once
     * the words read the next search finds the entities by them again and the listing is whole.
     */
    @Test
    void anEarlierDayWhoseWordsFailIsFoundByIdSaysPartialAndRecovers() throws Exception {
        Map<String, String> s = wordsSettings(root);
        s.put("engine", engine());
        LakeSourcePlugin p = LakeSourcePlugin.of("delta");
        p.start(DatedSourceContract.context(s));
        java.util.concurrent.atomic.AtomicBoolean failing = new java.util.concurrent.atomic.AtomicBoolean(true);
        p.columnSets = failingWhile(p.columnSets, failing);
        int warned = p.lakeSearch.wordsWarnings.get();
        assertThat(p.search("trade", "CP-1", 100, AsOf.of(EARLIER))).isEmpty();
        assertThat(p.search("trade", "T-001", 5, AsOf.of(EARLIER))).isNotEmpty();      // found by id
        assertThat(p.listingProblem("trade")).hasValueSatisfying(why -> assertThat(why).contains("found by id only"));
        assertThat(p.lakeSearch.wordsWarnings.get() - warned).as("warnings for one kind and listing").isEqualTo(1);
        failing.set(false);
        assertThat(p.search("trade", "CP-1", 100, AsOf.of(EARLIER))).isNotEmpty();     // read now: not kept while it failed
        assertThat(p.listingProblem("trade")).isEmpty();
    }

    /** A new table version while the words still fail is a new listing: said again, and the earlier day is built again for it. */
    @Test
    void aNewTableVersionWhileTheWordsFailIsSaidAgain() throws Exception {
        Path lake = copyOfLayout();
        Map<String, String> s = wordsSettings(lake);
        s.put("engine", engine());
        LakeSourcePlugin p = LakeSourcePlugin.of("delta");
        p.start(DatedSourceContract.context(s));
        java.util.concurrent.atomic.AtomicBoolean failing = new java.util.concurrent.atomic.AtomicBoolean(true);
        p.columnSets = failingWhile(p.columnSets, failing);
        int warned = p.lakeSearch.wordsWarnings.get();
        p.search("trade", "CP-1", 100, AsOf.of(EARLIER));
        p.search("trade", "CP", 100, AsOf.of(EARLIER));
        assertThat(p.lakeSearch.wordsWarnings.get() - warned).isEqualTo(1);
        String before = p.lakeTables.versions.get("trade");
        Path log = lake.resolve("desk").resolve("trade").resolve("_delta_log");
        Files.writeString(log.resolve("00000000000000000006.json"), "{\"commitInfo\":{\"timestamp\":" + (System.currentTimeMillis())
                + ",\"operation\":\"WRITE\",\"operationParameters\":{\"mode\":\"Append\"}}}\n");
        p.refreshVersions();
        p.search("trade", "CP-1", 100, AsOf.of(EARLIER));
        assertThat(p.lakeSearch.wordsWarnings.get() - warned).as("the new version's listing is said too").isEqualTo(2);
        assertThat(p.listingProblem("trade")).isPresent();
        failing.set(false);
        assertThat(p.search("trade", "CP-1", 100, AsOf.of(EARLIER))).isNotEmpty();
        p.reindex();                                                                 // the newest day's listing of the new version reads too
        assertThat(p.lakeTables.versions.get("trade")).isNotEqualTo(before);
        assertThat(p.listingProblem("trade")).isEmpty();
    }

    /** The column-set cache, whose reads fail while {@code failing} holds. */
    @SuppressWarnings("unchecked")
    private static com.github.benmanes.caffeine.cache.AsyncCache<LakeSourcePlugin.PartKey, ColumnSet> failingWhile(
            com.github.benmanes.caffeine.cache.AsyncCache<LakeSourcePlugin.PartKey, ColumnSet> real, java.util.concurrent.atomic.AtomicBoolean failing) {
        return (com.github.benmanes.caffeine.cache.AsyncCache<LakeSourcePlugin.PartKey, ColumnSet>) java.lang.reflect.Proxy.newProxyInstance(
                DeltaLayoutTest.class.getClassLoader(), new Class<?>[] {com.github.benmanes.caffeine.cache.AsyncCache.class}, (proxy, m, args) -> {
                    if (failing.get() && m.getName().equals("get") && args != null && args.length == 2) {
                        return java.util.concurrent.CompletableFuture.failedFuture(new java.io.UncheckedIOException(new java.io.IOException("the read failed")));
                    }
                    try {
                        return m.invoke(real, args);
                    } catch (java.lang.reflect.InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    @Test
    void columnsAnswerWhatTheDocumentsSay() throws Exception {
        LakeSourcePlugin p = plugin(true);
        assertThat(p.columnar("trade")).containsExactlyInAnyOrderElementsOf(PROMOTED);
        ColumnSet c = p.columns("trade", List.of("mtm", "book", "counterparty.id"), AsOf.LATEST).orElseThrow();
        assertThat(c.size()).isEqualTo(40);
        assertThat(c.businessDate()).isEqualTo(LocalDate.of(2026, 9, 30));
        for (int i = 0; i < c.size(); i++) {
            var doc = p.fetch(EntityRef.of("trade", c.ids()[i])).orElseThrow().data();
            Object mtm = c.value("mtm", i);
            if (doc.get("mtm").isMissing()) {
                assertThat(mtm).isNull();                                        // T-007 has none
            } else {
                assertThat((Double) mtm).isEqualTo(doc.get("mtm").asDouble());
            }
            assertThat(c.value("book", i)).isEqualTo(doc.get("book").asText());
            assertThat(c.value("counterparty.id", i)).isEqualTo(doc.get("counterparty").get("id").asText());
        }
        ColumnSet before = p.columns("trade", List.of("mtm"), AsOf.of(LocalDate.of(2026, 9, 29))).orElseThrow();
        int first = java.util.Arrays.asList(before.ids()).indexOf("T-001");            // rows come in file order
        assertThat(before.value("mtm", first)).isEqualTo(-19_000.0);
        assertThat(p.columns("trade", List.of("notional"), AsOf.LATEST)).isEmpty();      // not a column: documents are read
    }

    @Test
    void reverseLookupsFromColumnsMatchTheDocuments() throws Exception {
        LakeSourcePlugin laidOut = plugin(true);
        LakeSourcePlugin documents = plugin(false);
        for (String target : List.of("NS-2", "BOOK-A", "CP-1")) {
            List<EntityRef> fast = laidOut.reverse(EntityRef.of("x", target), "trade", AsOf.LATEST);
            assertThat(fast).isNotEmpty().containsExactlyInAnyOrderElementsOf(documents.reverse(EntityRef.of("x", target), "trade", AsOf.LATEST));
        }
        assertThat(laidOut.reverse(EntityRef.of("netting-set", "NS-2"), "trade", AsOf.LATEST)).hasSize(15);
        assertThat(documents.columnar("trade")).isEmpty();
    }

    @Test
    void healthSaysWhenATableIsNotLaidOutAsDeclared() throws Exception {
        assertThat(com.ash.drishtiplatform.api.lifecycle.HealthView.line(plugin(true).health())).isEqualTo("UP (engine: " + engine() + ")");
        assertThat(com.ash.drishtiplatform.api.lifecycle.HealthView.line(plugin(true, "notional").health())).contains("not laid out as the pack declares: trade (4 of 5 columns)")
                .startsWith("UP (engine: " + engine() + "; ");
    }
}
