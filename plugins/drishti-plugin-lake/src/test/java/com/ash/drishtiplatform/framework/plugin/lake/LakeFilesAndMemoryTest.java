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
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The one plugin over the {@code files} store and over a lake held in memory ({@code mem://}), the two stores that had no connector of their
 * own (i12 S5): the connector starts, answers a read by id and the promoted columns, refuses a Parquet file list where the store has none,
 * and a memory lake leaves no id-map folder and no disk document cache behind.
 */
@Tag("kernel")
class LakeFilesAndMemoryTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 29);
    private static final List<String> TRADES = List.of(
            "{\"id\":\"T1\",\"desk\":\"RATES\",\"pnl\":1.5}",
            "{\"id\":\"T2\",\"desk\":\"FX\",\"pnl\":-2.25}",
            "{\"id\":\"T3\",\"desk\":\"RATES\",\"pnl\":4.0}");

    /** Loads the three trades with the Lake's one loader into a table of {@code format} at {@code root}/desk/trade. */
    private static void load(Path tmp, String format, String root) throws Exception {
        Path drop = Files.createDirectories(tmp.resolve("drop-" + format));
        Files.write(drop.resolve("trade." + DAY + ".jsonl"), TRADES);
        Path cfg = tmp.resolve("load-" + format + ".yaml");
        Files.writeString(cfg, "source:\n  files: '" + drop + "/*.jsonl'\n  id: id\n  promote: [desk, pnl]\n"
                + "target:\n  format: " + format + "\n  path: '" + root + "/desk/trade'\n  domain: desk\n  kind: trade\n  table: trade\n");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        int code = com.ash.drishtiplatform.lake.load.LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", cfg.toString(), "-q"},
                new PrintStream(said, true, StandardCharsets.UTF_8));
        assertThat(code).as(said.toString(StandardCharsets.UTF_8)).isZero();
    }

    private static LakeSourcePlugin start(String format, String root) throws Exception {
        LakeSourcePlugin p = LakeSourcePlugin.of(format);
        p.start(DatedSourceContract.context(new HashMap<>(Map.of("root", root, "domain", "desk", "source-name", "desk-" + format,
                "table.trade", "trade", "layout.trade.columns", "desk,pnl"))));
        return p;
    }

    private static void answers(LakeSourcePlugin p) throws Exception {
        assertThat(p.manifest().kinds()).contains("trade");
        var doc = p.fetch(EntityRef.of("trade", "T2")).orElseThrow().data();
        assertThat(doc.get("desk").asText()).isEqualTo("FX");
        assertThat(doc.get("pnl").asDouble()).isEqualTo(-2.25);
        assertThat(p.fetch(EntityRef.of("trade", "T9"))).isEmpty();
        ColumnSet c = p.columns("trade", List.of("desk", "pnl"), AsOf.LATEST).orElseThrow();
        assertThat(c.size()).isEqualTo(3);
        double sum = 0;
        for (int i = 0; i < c.size(); i++) {
            sum += (Double) c.value("pnl", i);
        }
        assertThat(sum).isEqualTo(3.25);
    }

    @Test
    void aFilesLakeStartsAnswersAndHasNoParquetFileList() throws Exception {
        Path tmp = Files.createTempDirectory("drishti-lake-files");
        load(tmp, "files", tmp.resolve("lake").toString());
        LakeSourcePlugin p = start("files", tmp.resolve("lake").toString());
        try {
            answers(p);
            assertThat(p.lakeFiles("trade", AsOf.LATEST)).as("a JSONL store has no Parquet files to hand over").isEmpty();
            assertThat(p.memoryOnly()).isFalse();
        } finally {
            p.close();
        }
    }

    @Test
    void aMemoryLakeStartsAnswersAndWritesNothingToDisk() throws Exception {
        Path tmp = Files.createTempDirectory("drishti-lake-memory");
        String store = "s5mem" + System.nanoTime();
        com.ash.drishtiplatform.lake.memory.store.MemoryStores.of(DrishtiLake.runtime()).define(store, 64L << 20, 64 * 1024, "TEST");
        String root = "mem://" + store;
        load(tmp, "delta", root);
        LakeSourcePlugin p = start("delta", root);
        try {
            answers(p);
            assertThat(p.memoryOnly()).isTrue();
            assertThat(p.idMapDir).as("no id-map folder").isNull();
            assertThat(p.diskDocs).as("no disk document cache").isNull();
        } finally {
            p.close();
        }
    }
}
