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

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.lake.delta.NativeEngine;
import com.ash.drishtiplatform.api.BulkRead;
import com.ash.drishtiplatform.api.SourceContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Freshness per store (i12 H13): the hot entry of a date is keyed by that date's own day stamp, whatever the store holds it in. After a load changes
 * one date, the next lease of THAT date builds a new file and reads the new rows; the leases of the other dates keep their file (no rebuild, the
 * same bytes). Delta, Iceberg and the files store here; PostgreSQL and Aerospike run the same fixture in the container tests.
 */
@Tag("kernel")
class LakeHotFreshnessTest {

    static final List<LocalDate> DATES = List.of(LakeSourceParityTest.D1, LakeSourceParityTest.D2, LakeSourceParityTest.D3);

    @ParameterizedTest
    @ValueSource(strings = {"delta", "iceberg", "files"})
    void aLoadOnOneDateRebuildsOnlyThatDatesHotFile(String store) throws Exception {
        Path root = Files.createTempDirectory("hot-fresh-" + store);
        LakeSourcePlugin p = LakeSourceParityTest.build(store, store, root.resolve("lake").toString());
        SourceContext original = p.context;
        LakeHotBulkTest.TestHot hot = new LakeHotBulkTest.TestHot(Files.createDirectories(root.resolve("hot")));
        LakeHotBulkTest.useHot(p, original, hot);
        try {
            Map<LocalDate, Integer> rows = new java.util.TreeMap<>();
            Map<LocalDate, byte[]> bytes = new java.util.TreeMap<>();
            Map<LocalDate, Path> files = new java.util.TreeMap<>();
            for (LocalDate d : DATES) {
                try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(d)).orElseThrow()) {
                    rows.put(d, b.rows());
                }
                files.put(d, hot.files.entrySet().stream().filter(e -> e.getKey().endsWith(" " + d)).map(Map.Entry::getValue).findFirst().orElseThrow());
                bytes.put(d, Files.readAllBytes(files.get(d)));
            }
            assertThat(hot.builds.get()).isEqualTo(3);
            assertThat(rows.get(LakeSourceParityTest.D1)).as("the fixture's first date holds 4 positions").isEqualTo(4);

            LakeSourceParityTest.load(store, root.resolve("lake") + "/desk/" + LakeSourceParityTest.KIND, Map.of(LakeSourceParityTest.D1, List.of(1, 2, 3)));
            p.refreshVersions();

            try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1)).orElseThrow()) {
                assertThat(b.rows()).as(store + ": the loaded date reads the new rows at once").isEqualTo(3);
                assertThat(b.stamp()).as(store + ": from the lake, for its hot file is the old one").isNull();
            }
            try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1)).orElseThrow()) {
                assertThat(b.rows()).isEqualTo(3);
                assertThat(b.stamp()).as(store + ": and from its new hot file once that is made").isNotNull();
            }
            assertThat(hot.builds.get()).as(store + ": one rebuild, for the changed date").isEqualTo(4);
            for (LocalDate d : List.of(LakeSourceParityTest.D2, LakeSourceParityTest.D3)) {
                try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(d)).orElseThrow()) {
                    assertThat(b.rows()).isEqualTo(rows.get(d));
                }
                assertThat(Files.readAllBytes(files.get(d))).as(store + " " + d + ": its hot file is untouched").isEqualTo(bytes.get(d));
            }
            assertThat(hot.builds.get()).as(store + ": the unchanged dates keep their files, no rebuild").isEqualTo(4);
        } finally {
            p.context = original;
            p.close();
        }
    }

    private interface Case {
        void on(LakeSourcePlugin p, LakeHotBulkTest.TestHot hot, String table) throws Exception;
    }

    private static void withLake(String store, Case test) throws Exception {
        Path root = Files.createTempDirectory("hot-version-" + store);
        LakeSourcePlugin p = LakeSourceParityTest.build(store, store, root.resolve("lake").toString());
        SourceContext original = p.context;
        LakeHotBulkTest.TestHot hot = new LakeHotBulkTest.TestHot(Files.createDirectories(root.resolve("hot")));
        LakeHotBulkTest.useHot(p, original, hot);
        try {
            test.on(p, hot, root.resolve("lake") + "/desk/" + LakeSourceParityTest.KIND);
        } finally {
            p.context = original;
            p.close();
        }
    }

    /** What a reader of the first date gets: its ids, and whether from the hot file. */
    private record Got(List<String> ids, boolean hot) {}

    private static Got read(LakeSourcePlugin p) throws Exception {
        try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1)).orElseThrow()) {
            List<String> ids = new java.util.ArrayList<>();
            for (int i = 0; i < b.rows(); i++) {
                ids.add(b.id(i));
                assertThat(b.doubles("SCEN").length(i)).as(b.id(i) + ": the vector of its own version").isEqualTo(b.id(i).endsWith("04") ? -1 : 4);
            }
            java.util.Collections.sort(ids);
            return new Got(ids, b.stamp() != null);
        }
    }

    /** A hot file that stays behind (its rebuild fails): however many readers come at once, all get the table's rows, and one rebuild was asked for. */
    @ParameterizedTest
    @ValueSource(strings = {"delta", "iceberg", "files"})
    void manyReadersOfADateWhoseFileIsBehindGetTheLakesRowsAndAskForOneRebuild(String store) throws Exception {
        withLake(store, (p, hot, table) -> {
            assertThat(read(p)).isEqualTo(new Got(List.of("POS-01", "POS-02", "POS-03", "POS-04"), true));
            hot.renews = false;
            LakeSourceParityTest.load(store, table, Map.of(LakeSourceParityTest.D1, List.of(2, 3)));
            p.refreshVersions();
            try (java.util.concurrent.ExecutorService readers = java.util.concurrent.Executors.newFixedThreadPool(16)) {
                List<java.util.concurrent.Future<Got>> got = new java.util.ArrayList<>();
                for (int i = 0; i < 64; i++) {
                    got.add(readers.submit(() -> read(p)));
                }
                for (var g : got) {
                    assertThat(g.get()).isEqualTo(new Got(List.of("POS-02", "POS-03"), false));
                }
            }
            assertThat(hot.renewals).as("one rebuild for these inputs, and the failed one is not tried again at every read").hasValue(1);
            assertThat(hot.open).as("no lease left behind").hasValue(0);

            hot.renews = true;
            LakeSourceParityTest.load(store, table, Map.of(LakeSourceParityTest.D1, List.of(1, 2, 3)));
            p.refreshVersions();
            assertThat(read(p)).isEqualTo(new Got(List.of("POS-01", "POS-02", "POS-03"), false));
            assertThat(hot.renewals).as("other inputs: asked for at once").hasValue(2);
            assertThat(read(p)).isEqualTo(new Got(List.of("POS-01", "POS-02", "POS-03"), true));
        });
    }

    /**
     * The version the connector names and the rows it gives hot come from the one snapshot it holds: until the table is looked at again both are the
     * old ones, after it both are the new ones, never one of each.
     */
    @ParameterizedTest
    @ValueSource(strings = {"delta", "iceberg", "files"})
    void theNamedVersionAndTheHotRowsMoveTogether(String store) throws Exception {
        withLake(store, (p, hot, table) -> {
            hot.renews = false;
            Got before = read(p);
            String version = p.dataVersion(LakeSourceParityTest.KIND, LakeSourceParityTest.D1).orElseThrow();
            LakeSourceParityTest.load(store, table, Map.of(LakeSourceParityTest.D1, List.of(2, 3)));
            assertThat(p.dataVersion(LakeSourceParityTest.KIND, LakeSourceParityTest.D1)).as("refresh-seconds is an hour here: not looked at yet").contains(version);
            assertThat(read(p)).isEqualTo(before);
            p.refreshVersions();
            assertThat(p.dataVersion(LakeSourceParityTest.KIND, LakeSourceParityTest.D1).orElseThrow()).isNotEqualTo(version);
            assertThat(read(p)).isEqualTo(new Got(List.of("POS-02", "POS-03"), false));
        });
    }

    /** A worker the host launched is given no file that is behind the table. */
    @ParameterizedTest
    @ValueSource(strings = {"delta", "iceberg", "files"})
    void aWorkerIsNotHandedAFileThatIsBehind(String store) throws Exception {
        withLake(store, (p, hot, table) -> {
            com.ash.drishtiplatform.api.HotFile f = p.lakeHot.mappedFile(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1)).orElseThrow();
            assertThat(f.rows()).isEqualTo(4);
            f.release().run();
            hot.renews = false;
            LakeSourceParityTest.load(store, table, Map.of(LakeSourceParityTest.D1, List.of(2, 3)));
            p.refreshVersions();
            assertThat(p.lakeHot.mappedFile(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1))).isEmpty();
            assertThat(hot.open).hasValue(0);
        });
    }

    /** Rows deleted in place (a deletion vector: no new data file) are gone at once, under another version. */
    @org.junit.jupiter.api.Test
    void aRowDeletedInPlaceIsNotServedFromTheHotFile() throws Exception {
        withLake("delta", (p, hot, table) -> {
            assertThat(read(p).hot()).isTrue();
            String version = p.dataVersion(LakeSourceParityTest.KIND, LakeSourceParityTest.D1).orElseThrow();
            try (NativeEngine writer = NativeEngine.create(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime())) {
                DeletionVectorFixture.delete(writer, Path.of(table), LakeSourceParityTest.D1.toString(), "POS-02");
            }
            p.refreshVersions();
            assertThat(p.dataVersion(LakeSourceParityTest.KIND, LakeSourceParityTest.D1).orElseThrow()).isNotEqualTo(version);
            assertThat(p.bulk(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1))).as("a table with deletes has no bulk read: the server reads its documents").isEmpty();
            assertThat(p.fetch(com.ash.drishtiplatform.api.EntityRef.of(LakeSourceParityTest.KIND, "POS-02"), com.ash.drishtiplatform.api.AsOf.of(LakeSourceParityTest.D1))).isEmpty();
            assertThat(p.fetch(com.ash.drishtiplatform.api.EntityRef.of(LakeSourceParityTest.KIND, "POS-03"), com.ash.drishtiplatform.api.AsOf.of(LakeSourceParityTest.D1))).isPresent();
        });
    }

    /**
     * A table with a row deleted in place names no columns ({@code columnar}), so a calculation asks for every column it knows: it is refused
     * with the reason and the remedy, on every date of the table. Asked for a column the table keeps, the vectors come without the deleted row.
     */
    @org.junit.jupiter.api.Test
    void aWholeDatesVectorsOfATableWithDeletesAreRefusedInWords() throws Exception {
        withLake("delta", (p, hot, table) -> {
            String kind = LakeSourceParityTest.KIND;
            com.ash.drishtiplatform.api.AsOf d1 = com.ash.drishtiplatform.api.AsOf.of(LakeSourceParityTest.D1);
            com.ash.drishtiplatform.api.AsOf d2 = com.ash.drishtiplatform.api.AsOf.of(LakeSourceParityTest.D2);
            List<String> ids = new java.util.ArrayList<>();
            com.ash.drishtiplatform.api.VectorSink sink = (id, v, n, t) -> ids.add(id);
            List<String> blind = List.of("DESK", "A_COLUMN_THE_TABLE_DOES_NOT_KEEP");
            assertThat(p.vectors(kind, "SCEN", blind, d1, sink)).as("no deletes: another source may answer").isFalse();
            assertThat(p.vectors(kind, "SCEN", List.of("DESK"), d1, sink)).isTrue();
            assertThat(ids).contains("POS-02");
            try (NativeEngine writer = NativeEngine.create(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime())) {
                DeletionVectorFixture.delete(writer, Path.of(table), LakeSourceParityTest.D1.toString(), "POS-02");
            }
            p.refreshVersions();
            for (com.ash.drishtiplatform.api.AsOf d : List.of(d1, d2)) {
                org.assertj.core.api.Assertions.assertThatThrownBy(() -> p.vectors(kind, "SCEN", blind, d, sink)).as("on " + d)
                        .isInstanceOfSatisfying(com.ash.drishtiplatform.api.error.DrishtiException.class,
                                e -> assertThat(e.errorCode()).isEqualTo(com.ash.drishtiplatform.api.error.ErrorCode.SOURCE_FAILED))
                        .hasMessageContaining("the table of " + kind + " carries rows deleted in place").hasMessageContaining("REORG TABLE")
                        .hasMessageContaining("rewrite_data_files").hasMessageNotContaining("POS-02");
            }
            com.ash.drishtiplatform.api.AsOf none = com.ash.drishtiplatform.api.AsOf.of(LocalDate.of(2020, 1, 1));
            assertThat(p.vectors(kind, "SCEN", blind, none, sink)).as("a date this table does not hold: another source may").isFalse();
            ids.clear();
            assertThat(p.vectors(kind, "SCEN", List.of("DESK"), d1, sink)).isTrue();
            assertThat(ids).isNotEmpty().doesNotContain("POS-02");
        });
    }
}
