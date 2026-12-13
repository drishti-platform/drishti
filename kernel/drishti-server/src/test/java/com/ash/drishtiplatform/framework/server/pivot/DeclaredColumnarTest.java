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
package com.ash.drishtiplatform.framework.server.pivot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.analytics.preview.PivotView;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.kernel.data.TableScope;
import com.ash.drishtiplatform.engines.analytics.sql.DuckDbExecutor;
import com.ash.drishtiplatform.engines.analytics.sql.TabularSource;
import com.ash.drishtiplatform.framework.common.sources.SourceRoots;
import com.ash.drishtiplatform.framework.server.analytics.host.DeclaredSource;
import com.ash.drishtiplatform.framework.identity.content.FileContentStore;
import com.ash.drishtiplatform.framework.server.sources.ColumnarLayer;
import com.ash.drishtiplatform.framework.server.sources.DeclaredTables;
import com.ash.drishtiplatform.framework.server.sources.DeclaredScans;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The columnar read branch (k4): a declared table's files read in place by the query engine through the one source seam ({@link TabularSource}).
 * Parquet, CSV and JSON Lines give the same answer as reading the files whole; folders, hive partitions and globs; a Delta table's current files
 * through Drishti Lake (Delta Kernel), a removed file never read; drift refused by name at query time, words without server paths; the entry, not
 * the caller, says where the files are, and another person's scope finds nothing; the permission of the root checked at every scan.
 */
@Tag("kernel")
class DeclaredColumnarTest {

    static final SourceRoots.Access MAY = SourceRoots.access(false, "sources:declare:files"::equals);
    static final SourceRoots.Access NOT = SourceRoots.access(false, p -> false);
    static final TableScope ALICE = TableScope.personal("alice");

    @TempDir Path base;
    Path data;
    Path cache;
    DeclaredTables store;
    ColumnarLayer layer;
    DuckDbExecutor exec;

    @BeforeEach
    void layout() throws Exception {
        Path lakes = Files.createDirectories(base.resolve("lakes"));
        data = Files.createDirectories(base.resolve("data"));
        cache = base.resolve("cache");
        Files.writeString(lakes.resolve("files.yaml"), "lake: files\nmanaged: false\nroot: " + data + "\n");
        Files.writeString(data.resolve("sales.csv"), "desk,qty,price\nA,1,1.5\nB,2,2.5\nA,3,3.5\n");
        Files.writeString(data.resolve("sales.jsonl"), "{\"desk\":\"A\",\"qty\":1,\"price\":1.5}\n{\"desk\":\"B\",\"qty\":2,\"price\":2.5}\n{\"desk\":\"A\",\"qty\":3,\"price\":3.5}\n");
        duck("COPY (SELECT * FROM (VALUES ('A', 1, 1.5), ('B', 2, 2.5), ('A', 3, 3.5)) t(desk, qty, price)) TO '" + data.resolve("sales.parquet") + "' (FORMAT PARQUET)");
        Files.createDirectories(base.resolve("content"));
        SourceRoots roots = SourceRoots.read(lakes, k -> null);
        store = new DeclaredTables(new FileContentStore(base.resolve("content")), () -> roots, Clock.systemUTC(), 0, 0);
        layer = new ColumnarLayer(store, () -> roots, cache, 0);
        exec = new DuckDbExecutor(DuckDbExecutor.Settings.small());
    }

    @AfterEach
    void close() {
        exec.close();
    }

    static void duck(String sql) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:duckdb:"); Statement s = c.createStatement()) {
            s.execute(sql);
        }
    }

    /** desk to sum(qty), sum(price) over the source's relation, as the engine would group it. */
    Map<String, String> byDesk(TabularSource src) {
        TabularSource.Relation r = src.relation(exec);
        return exec.query("SELECT desk, sum(qty) AS q, round(sum(price), 6) AS p, count(*) AS n FROM " + r.from() + " AS t GROUP BY desk", r.params(), rs -> {
            Map<String, String> out = new TreeMap<>();
            while (rs.next()) {
                out.put(rs.getString(1), rs.getLong(2) + "|" + rs.getDouble(3) + "|" + rs.getLong(4));
            }
            return out;
        });
    }

    /** The same figures from the file read whole (what loading it gives). */
    static Map<String, String> loaded(String from) throws Exception {
        Map<String, String> out = new TreeMap<>();
        try (Connection c = DriverManager.getConnection("jdbc:duckdb:"); Statement s = c.createStatement();
                ResultSet rs = s.executeQuery("SELECT desk, sum(qty), round(sum(price), 6), count(*) FROM " + from + " GROUP BY desk")) {
            while (rs.next()) {
                out.put(rs.getString(1), rs.getLong(2) + "|" + rs.getDouble(3) + "|" + rs.getLong(4));
            }
        }
        return out;
    }

    DeclaredSource open(String name) {
        DeclaredScans.Scan s = layer.scan(MAY, "alice", ALICE, TableScope.personalId(name)).orElseThrow();
        return TableSources.declared("table:" + s.table(), name, s);
    }

    @Test
    void aFileUploadedToThePersonalSpaceIsDeclaredAndGroupedLikeAnyOtherAndAnotherPersonFindsNothing() throws Exception {
        com.ash.drishtiplatform.framework.common.sources.UploadSpace space = new com.ash.drishtiplatform.framework.common.sources.UploadSpace(
                base.resolve("personal"), new com.ash.drishtiplatform.framework.common.sources.UploadSpace.Limits(0, 0, 90, 30), Clock.systemUTC());
        SourceRoots roots = SourceRoots.read(base.resolve("lakes"), k -> null).withPersonal(space);
        DeclaredTables mine = new DeclaredTables(new FileContentStore(base.resolve("content2")), () -> roots, Clock.systemUTC(), 0, 0);
        ColumnarLayer scans = new ColumnarLayer(mine, () -> roots, cache, 0);
        space.store("alice", "up.csv", new java.io.ByteArrayInputStream(Files.readAllBytes(data.resolve("sales.csv"))));
        SourceRoots.Access alice = SourceRoots.access(false, p -> false, "alice");
        SourceRoots.Access bob = SourceRoots.access(false, p -> false, "bob");
        mine.declare(alice, "alice", ALICE, "up", "personal", "up.csv", Map.of(), null, false);
        DeclaredScans.Scan s = scans.scan(alice, "alice", ALICE, "personal:up").orElseThrow();
        assertThat(byDesk(TableSources.declared("table:" + s.table(), "up", s))).isEqualTo(loaded("read_csv('" + data.resolve("sales.csv") + "')"));
        assertThat(mine.usersOfUpload("alice", "up.csv")).containsExactly("personal:up");
        assertThatThrownBy(() -> scans.scan(bob, "alice", ALICE, "personal:up")).isInstanceOf(com.ash.drishtiplatform.api.error.DrishtiException.class);   // bob reads under bob's folder: no such file
    }

    @Test
    void parquetIsReadInPlaceCsvAndJsonlThroughTheLayerAndEachGivesTheLoadedAnswer() throws Exception {
        store.declare(MAY, "alice", ALICE, "pq", "files", "sales.parquet", Map.of(), null, false);
        store.declare(MAY, "alice", ALICE, "csv", "files", "sales.csv", Map.of(), null, false);
        store.declare(MAY, "alice", ALICE, "js", "files", "sales.jsonl", Map.of(), null, false);
        Map<String, String> expected = loaded("read_csv('" + data.resolve("sales.csv") + "')");
        assertThat(expected).containsEntry("A", "4|5.0|2");

        DeclaredScans.Scan pq = layer.scan(MAY, "alice", ALICE, "personal:pq").orElseThrow();
        assertThat(pq.files()).containsExactly(data.resolve("sales.parquet").toRealPath());         // in place: the file itself, no copy
        assertThat(byDesk(open("pq"))).isEqualTo(expected);
        assertThat(cache).doesNotExist();

        DeclaredScans.Scan csv = layer.scan(MAY, "alice", ALICE, "personal:csv").orElseThrow();
        assertThat(csv.files()).hasSize(1).allSatisfy(f -> assertThat(f).startsWith(cache.toAbsolutePath()).hasExtension("parquet"));
        assertThat(byDesk(open("csv"))).isEqualTo(expected);
        assertThat(byDesk(open("js"))).isEqualTo(expected);
        assertThat(pq.version()).startsWith(ALICE.key() + "|");                                     // scope-keyed: every cache key leads with it

        // the layer is keyed by the file's fingerprint: an unchanged file reuses it, a changed one is rebuilt and the old file deleted
        Path first = csv.files().get(0);
        assertThat(layer.scan(MAY, "alice", ALICE, "personal:csv").orElseThrow().files()).containsExactly(first);
        Files.writeString(data.resolve("sales.csv"), "desk,qty,price\nA,10,1.5\nB,2,2.5\n");
        Files.setLastModifiedTime(data.resolve("sales.csv"), java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 5000));
        DeclaredScans.Scan again = layer.scan(MAY, "alice", ALICE, "personal:csv").orElseThrow();
        assertThat(again.files()).doesNotContain(first);
        assertThat(first).doesNotExist();
        assertThat(again.version()).isNotEqualTo(csv.version());
        assertThat(byDesk(TableSources.declared("table:personal:csv", "csv", again))).containsEntry("A", "10|1.5|1");
    }

    @Test
    void hivePartitionsFoldersAndGlobs() throws Exception {
        Files.createDirectories(data.resolve("part/day=2026-12-01"));
        Files.createDirectories(data.resolve("part/day=2026-12-02"));
        duck("COPY (SELECT * FROM (VALUES ('A', 1, 1.5), ('B', 2, 2.5)) t(desk, qty, price)) TO '" + data.resolve("part/day=2026-12-01/a.parquet") + "' (FORMAT PARQUET)");
        duck("COPY (SELECT * FROM (VALUES ('A', 3, 3.5)) t(desk, qty, price)) TO '" + data.resolve("part/day=2026-12-02/b.parquet") + "' (FORMAT PARQUET)");
        Files.writeString(data.resolve("part/_SUCCESS"), "");
        store.declare(MAY, "alice", ALICE, "folder", "files", "part", Map.of(), null, false);
        DeclaredScans.Scan s = layer.scan(MAY, "alice", ALICE, "personal:folder").orElseThrow();
        assertThat(s.files()).hasSize(2);
        assertThat(s.hive()).isTrue();
        assertThat(s.columns()).containsKeys("desk", "qty", "price", "day").containsEntry("day", "date");
        assertThat(byDesk(open("folder"))).isEqualTo(loaded("read_csv('" + data.resolve("sales.csv") + "')"));
        TabularSource.Relation r = open("folder").relation(exec);
        assertThat(exec.<Long>query("SELECT count(*) FROM " + r.from() + " AS t WHERE day = DATE '2026-12-02'", List.of(), rs -> {
            rs.next();
            return rs.getLong(1);
        })).isEqualTo(1L);

        store.declare(MAY, "alice", ALICE, "globbed", "files", "part/*/a.parquet", Map.of(), null, false);
        assertThat(layer.scan(MAY, "alice", ALICE, "personal:globbed").orElseThrow().files()).hasSize(1);

        Files.createDirectories(data.resolve("csvs"));
        Files.writeString(data.resolve("csvs/one.csv"), "desk,qty,price\nA,1,1.5\nB,2,2.5\n");
        Files.writeString(data.resolve("csvs/two.csv"), "desk,qty,price\nA,3,3.5\n");
        Files.writeString(data.resolve("csvs/notes.txt"), "not a table");
        store.declare(MAY, "alice", ALICE, "csvglob", "files", "csvs/*.csv", Map.of(), null, false);
        DeclaredScans.Scan g = layer.scan(MAY, "alice", ALICE, "personal:csvglob").orElseThrow();
        assertThat(g.files()).hasSize(2);
        assertThat(byDesk(open("csvglob"))).isEqualTo(loaded("read_csv('" + data.resolve("sales.csv") + "')"));
    }

    @Test
    void aDeltaTableIsReadFromItsCurrentFilesThroughTheLakeReader() throws Exception {
        Path t = Files.createDirectories(data.resolve("marts/trades_delta/_delta_log")).getParent();
        duck("COPY (SELECT * FROM (VALUES ('A', 100, 9.0)) t(desk, qty, price)) TO '" + t.resolve("part-0.parquet") + "' (FORMAT PARQUET)");
        duck("COPY (SELECT * FROM (VALUES ('A', 1, 1.5), ('B', 2, 2.5)) t(desk, qty, price)) TO '" + t.resolve("part-1.parquet") + "' (FORMAT PARQUET)");
        duck("COPY (SELECT * FROM (VALUES ('A', 3, 3.5)) t(desk, qty, price)) TO '" + t.resolve("part-2.parquet") + "' (FORMAT PARQUET)");
        String schema = "{\\\"type\\\":\\\"struct\\\",\\\"fields\\\":[{\\\"name\\\":\\\"desk\\\",\\\"type\\\":\\\"string\\\",\\\"nullable\\\":true,\\\"metadata\\\":{}},"
                + "{\\\"name\\\":\\\"qty\\\",\\\"type\\\":\\\"integer\\\",\\\"nullable\\\":true,\\\"metadata\\\":{}},"
                + "{\\\"name\\\":\\\"price\\\",\\\"type\\\":\\\"decimal(2,1)\\\",\\\"nullable\\\":true,\\\"metadata\\\":{}}]}";
        Files.writeString(t.resolve("_delta_log/00000000000000000000.json"), String.join("\n",
                "{\"protocol\":{\"minReaderVersion\":1,\"minWriterVersion\":2}}",
                "{\"metaData\":{\"id\":\"6f0c1d2e-0000-4000-8000-000000000001\",\"format\":{\"provider\":\"parquet\",\"options\":{}},\"schemaString\":\"" + schema
                        + "\",\"partitionColumns\":[],\"configuration\":{},\"createdTime\":1765500000000}}",
                add(t, "part-0.parquet"), add(t, "part-1.parquet")) + "\n");
        Files.writeString(t.resolve("_delta_log/00000000000000000001.json"), String.join("\n",
                "{\"remove\":{\"path\":\"part-0.parquet\",\"deletionTimestamp\":1765500001000,\"dataChange\":true}}", add(t, "part-2.parquet")) + "\n");

        store.declare(MAY, "alice", ALICE, "delta", "files", "marts/trades_delta", Map.of(), null, false);
        assertThat(store.get("alice", ALICE, "delta").format()).isEqualTo("delta");
        DeclaredScans.Scan s = layer.scan(MAY, "alice", ALICE, "personal:delta").orElseThrow();
        assertThat(s.files()).extracting(p -> p.getFileName().toString()).containsExactly("part-1.parquet", "part-2.parquet");   // part-0 was removed
        assertThat(s.route()).contains("delta table").contains("version 1");
        assertThat(byDesk(open("delta"))).isEqualTo(loaded("read_csv('" + data.resolve("sales.csv") + "')"));
    }

    static String add(Path table, String file) throws Exception {
        return "{\"add\":{\"path\":\"" + file + "\",\"partitionValues\":{},\"size\":" + Files.size(table.resolve(file))
                + ",\"modificationTime\":1765500000000,\"dataChange\":true}}";
    }

    @Test
    void driftIsRefusedByNameAtQueryTimeAndTheRestOfTheTableStillRuns() throws Exception {
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.csv", Map.of(), null, false);
        Files.writeString(data.resolve("sales.csv"), "desk,qty\nA,1\nB,2\n");
        Files.setLastModifiedTime(data.resolve("sales.csv"), java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 5000));
        DeclaredScans.Scan s = layer.scan(MAY, "alice", ALICE, "personal:sales").orElseThrow();
        assertThat(s.refused()).containsOnlyKeys("price");
        assertThat(s.refused().get("price")).contains("column 'price' was removed from files:sales.csv").doesNotContain(base.toString());
        assertThat(s.columns()).containsOnlyKeys("desk", "qty");
        DeclaredSource src = TableSources.declared("table:personal:sales", "sales", s);
        PivotView usesPrice = PivotView.parse(Map.of("source", "table:personal:sales", "rows", List.of("desk"), "values", List.of("sum(price)")));
        assertThatThrownBy(() -> src.prepare(usesPrice)).isInstanceOf(DrishtiException.class).hasMessageContaining("column 'price' was removed from files:sales.csv");
        PivotView usesQty = PivotView.parse(Map.of("source", "table:personal:sales", "rows", List.of("desk"), "values", List.of("sum(qty)")));
        assertThat(src.prepare(usesQty)).isSameAs(usesQty);
        TabularSource.Relation r = src.relation(exec);
        assertThat(exec.<Long>query("SELECT sum(qty) FROM " + r.from() + " AS t", List.of(), rs -> {
            rs.next();
            return rs.getLong(1);
        })).isEqualTo(3L);

        // a retyped column: declared integer, the file now has text in it
        Files.writeString(data.resolve("sales.csv"), "desk,qty,price\nA,one,1.5\n");
        Files.setLastModifiedTime(data.resolve("sales.csv"), java.nio.file.attribute.FileTime.fromMillis(System.currentTimeMillis() + 9000));
        assertThat(layer.scan(MAY, "alice", ALICE, "personal:sales").orElseThrow().refused().get("qty")).contains("was declared integer").contains("files:sales.csv");
    }

    @Test
    void theEntryNotTheCallerSaysWhereAndOnlyItsOwnerFindsIt() throws Exception {
        store.declare(MAY, "alice", ALICE, "sales", "files", "sales.parquet", Map.of(), null, false);
        assertThat(layer.scan(MAY, "bob", ALICE, "personal:sales")).isEmpty();                       // not bob's scope
        assertThat(layer.scan(MAY, "bob", TableScope.personal("bob"), "personal:sales")).isEmpty();  // bob has no such entry
        assertThat(layer.scan(MAY, "alice", ALICE, "personal:nothing")).isEmpty();
        assertThatThrownBy(() -> layer.scan(NOT, "alice", ALICE, "personal:sales")).hasMessageContaining("sources:declare:files");   // the root's permission, now
        Files.delete(data.resolve("sales.parquet"));
        assertThatThrownBy(() -> layer.scan(MAY, "alice", ALICE, "personal:sales")).isInstanceOf(DrishtiException.class)
                .satisfies(e -> assertThat(e.getMessage()).doesNotContain(base.toString()));
    }

    @Test
    void aLinkPlantedUnderTheRootIsNeverAGlobHit() throws Exception {
        Path outside = Files.createDirectories(base.resolve("secret"));
        Files.writeString(outside.resolve("salaries.csv"), "desk,qty,price\nX,9,9\n");
        Files.createDirectories(data.resolve("drop"));
        Files.writeString(data.resolve("drop/ok.csv"), "desk,qty,price\nA,1,1.5\n");
        Files.createSymbolicLink(data.resolve("drop/leak.csv"), outside.resolve("salaries.csv"));
        Files.createSymbolicLink(data.resolve("drop/leakdir"), outside);
        store.declare(MAY, "alice", ALICE, "drop", "files", "drop/**", Map.of(), null, false);
        DeclaredScans.Scan s = layer.scan(MAY, "alice", ALICE, "personal:drop").orElseThrow();
        assertThat(byDesk(TableSources.declared("table:personal:drop", "drop", s))).containsOnlyKeys("A");
    }

    /** One small timing note (10K rows): the first scan of a CSV builds its layer, the next ones reuse it. */
    @Test
    void timingNoteTenThousandRows() throws Exception {
        StringBuilder sb = new StringBuilder("desk,qty,price\n");
        for (int i = 0; i < 10_000; i++) {
            sb.append((char) ('A' + i % 5)).append(',').append(i).append(',').append(i * 0.5).append('\n');
        }
        Files.writeString(data.resolve("big.csv"), sb.toString());
        duck("COPY (SELECT * FROM read_csv('" + data.resolve("big.csv") + "')) TO '" + data.resolve("big.parquet") + "' (FORMAT PARQUET)");
        store.declare(MAY, "alice", ALICE, "bigcsv", "files", "big.csv", Map.of(), null, false);
        store.declare(MAY, "alice", ALICE, "bigpq", "files", "big.parquet", Map.of(), null, false);
        long t0 = System.nanoTime();
        Map<String, String> first = byDesk(open("bigcsv"));
        long t1 = System.nanoTime();
        Map<String, String> second = byDesk(open("bigcsv"));
        long t2 = System.nanoTime();
        Map<String, String> pq = byDesk(open("bigpq"));
        long t3 = System.nanoTime();
        assertThat(second).isEqualTo(first).isEqualTo(pq).isEqualTo(loaded("read_csv('" + data.resolve("big.csv") + "')"));
        System.out.printf("k4 timing (10K rows): csv first scan+query %d ms, csv again %d ms, parquet in place %d ms%n", (t1 - t0) / 1_000_000,
                (t2 - t1) / 1_000_000, (t3 - t2) / 1_000_000);
    }
}
