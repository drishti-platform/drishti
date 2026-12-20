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

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.lake.delta.NativeEngine;
import com.ash.drishtiplatform.lake.load.LakeLoad;
import com.ash.drishtiplatform.lake.read.DataFile;
import com.ash.drishtiplatform.lake.read.DayFiles;
import com.ash.drishtiplatform.lake.read.FileFormat;
import com.ash.drishtiplatform.lake.read.TableSnapshot;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.apache.hadoop.conf.Configuration;
import org.apache.iceberg.FileScanTask;
import org.apache.iceberg.Schema;
import org.apache.iceberg.Table;
import org.apache.iceberg.data.GenericRecord;
import org.apache.iceberg.data.Record;
import org.apache.iceberg.data.parquet.GenericParquetReaders;
import org.apache.iceberg.data.parquet.GenericParquetWriter;
import org.apache.iceberg.deletes.EqualityDeleteWriter;
import org.apache.iceberg.deletes.PositionDelete;
import org.apache.iceberg.deletes.PositionDeleteWriter;
import org.apache.iceberg.hadoop.HadoopTables;
import org.apache.iceberg.io.CloseableIterable;
import org.apache.iceberg.parquet.Parquet;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The version a figure carries for a date ({@link LakeTables#dayVersion}): the same text in every release for a date without deleted rows, another one
 * after a row of that date was deleted, updated or merged in place, whoever did it, and the other dates keep theirs.
 */
@Tag("kernel")
class LakeDayVersionTest {

    private static final LocalDate D1 = LakeSourceParityTest.D1;
    private static final LocalDate D2 = LakeSourceParityTest.D2;
    private static final String KIND = LakeSourceParityTest.KIND;
    private static final ObjectMapper JSON = new ObjectMapper();

    private static String version(LakeSourcePlugin p, LocalDate d) {
        String v = p.dataVersion(KIND, d).orElseThrow();
        assertThat(v).as("16 hex digits with or without deletes: nothing a reader of a stamp splits at").matches("[0-9a-f]{16}");
        TableSnapshot l = p.lakeTables.layout(KIND, null).orElseThrow();
        assertThat(p.lakeTables.key(KIND, l, d).dayStamp()).as("the caches and the hot file are keyed by the same name").isEqualTo(v);
        return v;
    }

    private static boolean held(LakeSourcePlugin p, String id, LocalDate d) throws Exception {
        return p.fetch(EntityRef.of(KIND, id), AsOf.of(d)).isPresent();
    }

    /** A writer outside Drishti: deletes one row of a date where it lies, and takes the last change back. */
    private interface Outside {
        void delete(String id) throws Exception;

        void restore() throws Exception;
    }

    private static Outside delta(Path table) {
        return new Outside() {
            @Override
            public void delete(String id) throws Exception {
                try (NativeEngine writer = NativeEngine.create(DrishtiLake.runtime())) {
                    DeletionVectorFixture.delete(writer, table, D1.toString(), id);
                }
            }

            /** As RESTORE TABLE does for the last delete: its add is removed, the file as it was before is added again. */
            @Override
            public void restore() throws Exception {
                List<Path> log;
                try (var files = Files.list(table.resolve("_delta_log"))) {
                    log = files.filter(f -> f.getFileName().toString().matches("[0-9]{20}[.]json")).sorted().toList();
                }
                JsonNode deleted = null;
                for (String line : Files.readAllLines(log.getLast())) {
                    deleted = JSON.readTree(line).has("add") ? JSON.readTree(line).get("add") : deleted;
                }
                JsonNode before = null;
                for (Path f : log.subList(0, log.size() - 1)) {
                    for (String line : Files.readAllLines(f)) {
                        JsonNode add = JSON.readTree(line).get("add");
                        before = add != null && add.get("path").equals(deleted.get("path")) ? add : before;
                    }
                }
                ObjectNode remove = JSON.createObjectNode();
                remove.set("path", deleted.get("path"));
                remove.put("deletionTimestamp", System.currentTimeMillis()).put("dataChange", true).put("extendedFileMetadata", true);
                remove.set("partitionValues", deleted.get("partitionValues"));
                remove.set("size", deleted.get("size"));
                remove.set("deletionVector", deleted.get("deletionVector"));
                Files.writeString(table.resolve("_delta_log/%020d.json".formatted(log.size())), String.join("\n",
                        "{\"commitInfo\":{\"timestamp\":" + System.currentTimeMillis() + ",\"operation\":\"RESTORE\"}}",
                        JSON.createObjectNode().set("remove", remove).toString(), JSON.createObjectNode().set("add", before).toString()) + "\n");
            }
        };
    }

    /** Merge-on-read by the Iceberg library, as Spark writes it; {@code equality} as Flink's upsert does, which names no data file. */
    private static Outside iceberg(String location, boolean equality) {
        return new Outside() {
            private final Table t = new HadoopTables(new Configuration()).load(location);
            private long before;

            @Override
            public void delete(String id) throws Exception {
                t.refresh();
                before = t.currentSnapshot().snapshotId();
                FileScanTask file = null;
                try (CloseableIterable<FileScanTask> tasks = t.newScan().planFiles()) {
                    for (FileScanTask x : tasks) {
                        file = x.file().location().contains(D1.toString()) ? x : file;
                    }
                }
                var out = t.io().newOutputFile(location + "/data/delete-" + System.nanoTime() + ".parquet");
                if (equality) {
                    Schema eq = new Schema(t.schema().findField("id"));
                    EqualityDeleteWriter<Record> w = Parquet.writeDeletes(out).forTable(t).withSpec(t.spec()).withPartition(file.file().partition()).rowSchema(eq)
                            .equalityFieldIds(t.schema().findField("id").fieldId()).createWriterFunc(GenericParquetWriter::create).buildEqualityWriter();
                    try (w) {
                        GenericRecord r = GenericRecord.create(eq);
                        r.setField("id", id);
                        w.write(r);
                    }
                    t.newRowDelta().addDeletes(w.toDeleteFile()).commit();
                    return;
                }
                Schema ids = new Schema(t.schema().findField("id"));
                long at = -1;
                long row = 0;
                try (CloseableIterable<Record> rows = Parquet.read(t.io().newInputFile(file.file().location())).project(ids)
                        .createReaderFunc(s -> GenericParquetReaders.buildReader(ids, s)).build()) {
                    for (Record r : rows) {
                        at = id.equals(r.getField("id")) ? row : at;
                        row++;
                    }
                }
                PositionDeleteWriter<Record> w = Parquet.writeDeletes(out).forTable(t).rowSchema(null).withSpec(t.spec()).withPartition(file.file().partition())
                        .buildPositionWriter();
                try (w) {
                    w.write(PositionDelete.<Record>create().set(file.file().location(), at));
                }
                t.newRowDelta().addDeletes(w.toDeleteFile()).commit();
            }

            @Override
            public void restore() {
                t.refresh();
                t.manageSnapshots().rollbackTo(before).commit();
            }
        };
    }

    private static void append(String format, String table, Path tmp, String id) throws Exception {
        write(format, table, tmp, id, 999, "append");
    }

    private static void write(String format, String table, Path tmp, String id, double qty, String mode) throws Exception {
        Path in = Files.createTempDirectory(tmp, "late");
        ObjectNode row = JSON.createObjectNode().put("domain", "desk").put("kind", KIND).put("id", id).put("date", D1.toString())
                .put("doc", JSON.createObjectNode().put("POS_ID", id).put("DESK", "FX").put("QTY", qty).put("NS", "NS-A").toString());
        row.putObject("columns").put("DESK", "FX").put("QTY", qty).put("NS", "NS-A");
        Files.writeString(in.resolve(KIND + "." + D1 + ".jsonl"), row + "\n");
        Path config = Files.createTempFile(tmp, "append", ".yaml");
        Files.writeString(config, "source:\n  files: '" + in + "/*.jsonl'\n  format: loader-rows\n  promote: [DESK, QTY, NS]\n  vectors: [SCEN]\ntarget:\n  format: " + format
                + "\n  path: '" + table + "'\n  domain: desk\n  kind: " + KIND + "\n  mode: " + mode + "\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThat(LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", config.toString()}, new PrintStream(out, true, StandardCharsets.UTF_8)))
                .as(out.toString(StandardCharsets.UTF_8)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"delta", "iceberg position", "iceberg equality"})
    @DisabledOnOs(value = OS.WINDOWS, disabledReason = "the Iceberg library writes its delete files through Hadoop's local file system, which needs winutils.exe")
    void rowsDeletedUpdatedAndRestoredInPlaceMoveTheDatesVersionAndNoOther(String how) throws Exception {
        String store = how.split(" ")[0];
        Path root = Files.createTempDirectory("day-version");
        LakeSourcePlugin p = LakeSourceParityTest.build(store, store, root.resolve("lake").toString());
        try {
            String table = root.resolve("lake/desk/" + KIND).toString();
            Outside outside = store.equals("delta") ? delta(Path.of(table)) : iceberg(table, how.endsWith("equality"));
            String first = version(p, D1);
            String other = version(p, D2);
            TableSnapshot l = p.lakeTables.layout(KIND, null).orElseThrow();
            assertThat(first).as("no deletes: named by its files alone, as in every release").isEqualTo(DayFiles.stamp(l.day(D1).orElseThrow().files()));
            assertThat(held(p, "POS-02", D1)).isTrue();

            outside.delete("POS-02");
            p.refreshVersions();
            String deleted = version(p, D1);
            assertThat(deleted).as("a row deleted in place").isNotEqualTo(first);
            assertThat(version(p, D2)).as("the other date").isEqualTo(other);
            assertThat(held(p, "POS-02", D1)).isFalse();
            assertThat(held(p, "POS-02", D2)).isTrue();

            outside.restore();
            p.refreshVersions();
            assertThat(version(p, D1)).as("restored: the earlier data, the earlier version").isEqualTo(first);
            assertThat(held(p, "POS-02", D1)).isTrue();

            outside.delete("POS-03");
            p.refreshVersions();
            String another = version(p, D1);
            assertThat(another).as("another row deleted").isNotIn(first, deleted);
            assertThat(held(p, "POS-02", D1)).isTrue();

            append(store, table, root, "POS-03");                           // with the delete before it: an update, or a merge that updates
            p.refreshVersions();
            assertThat(version(p, D1)).as("updated in place").isNotIn(first, deleted, another);
            assertThat(p.fetch(EntityRef.of(KIND, "POS-03"), AsOf.of(D1)).orElseThrow().data().get("QTY").asDouble()).isEqualTo(999);
            assertThat(version(p, D2)).as("the other date, after all of it").isEqualTo(other);
            assertThat(p.dataVersion(KIND, LocalDate.of(2020, 1, 1))).as("a date the table does not hold").contains("none");
        } finally {
            p.close();
        }
    }

    /** A day written again with exactly as many bytes, in the store that keeps one file a day. */
    @Test
    void aDayOfTheFilesStoreWrittenAgainWithTheSameSizeHasANewVersion() throws Exception {
        Path root = Files.createTempDirectory("day-version-files");
        LakeSourcePlugin p = LakeSourceParityTest.build("files", "files", root.resolve("lake").toString());
        try {
            String table = root.resolve("lake/desk/" + KIND).toString();
            write("files", table, root, "POS-01", 111, "replace-date");
            p.refreshVersions();
            String first = version(p, D1);
            long size = p.lakeTables.layout(KIND, null).orElseThrow().day(D1).orElseThrow().bytes();
            write("files", table, root, "POS-01", 222, "replace-date");
            p.refreshVersions();
            assertThat(p.lakeTables.layout(KIND, null).orElseThrow().day(D1).orElseThrow().bytes()).isEqualTo(size);
            assertThat(version(p, D1)).isNotEqualTo(first);
        } finally {
            p.close();
        }
    }

    private static final List<DataFile> FILES = List.of(
            new DataFile("s3://bank/lake/desk/pos/business_date=2026-10-21/part-00001.parquet", 4096, FileFormat.PARQUET, 10, false, Map.of(), Map.of()),
            new DataFile("s3://bank/lake/desk/pos/business_date=2026-10-21/part-00000.parquet", 123456, FileFormat.PARQUET, 20, false, Map.of(), Map.of()));
    /** What the lake library of release 2.9.11.i11 gives for {@link #FILES}. */
    private static final String RECORDED = "16d5b2b366f8908c";

    /** A snapshot that cannot name its deletes: a date's stamp is its files'. */
    private static TableSnapshot snapshot(long version, DayFiles day) {
        return (TableSnapshot) Proxy.newProxyInstance(TableSnapshot.class.getClassLoader(), new Class<?>[] {TableSnapshot.class}, (proxy, m, args) -> switch (m.getName()) {
            case "version" -> version;
            case "committed" -> Instant.ofEpochMilli(1_760_700_000_000L + version);
            case "day" -> Optional.of(day);
            case "dayStamp" -> day.stamp();
            default -> throw new UnsupportedOperationException(m.getName());
        });
    }

    @Test
    void aDateWithoutDeletesHasTheTextOfEarlierReleases() {
        assertThat(LakeTables.dayVersion(snapshot(7, DayFiles.of(D1, FILES)), D1)).isEqualTo(RECORDED);
        assertThat(LakeTables.dayVersion(snapshot(8, DayFiles.of(D1, FILES)), D1)).as("a commit elsewhere").isEqualTo(RECORDED);
    }

    @Test
    void whereATableCannotNameItsDeletesTheSnapshotStandsForThem() {
        DataFile f = FILES.get(0);
        DayFiles day = DayFiles.of(D1, List.of(FILES.get(1), new DataFile(f.path(), f.size(), f.format(), f.rows(), true, f.partition(), f.bounds())));
        String seven = LakeTables.dayVersion(snapshot(7, day), D1);
        assertThat(seven).matches("[0-9a-f]{16}").isNotEqualTo(RECORDED).isEqualTo(LakeTables.dayVersion(snapshot(7, day), D1));
        assertThat(LakeTables.dayVersion(snapshot(8, day), D1)).as("every commit of such a table").isNotEqualTo(seven);
    }
}
