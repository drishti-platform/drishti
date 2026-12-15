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
package com.ash.drishtiplatform.framework.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.framework.lakehost.LakeFrames;
import com.ash.drishtiplatform.framework.lakehost.LakeReads;
import com.ash.drishtiplatform.lake.load.LakeLoad;
import com.ash.drishtiplatform.lake.read.LakeReader;
import com.ash.drishtiplatform.lake.read.TableSnapshot;
import com.ash.drishtiplatform.lake.spi.AsOf;
import com.ash.drishtiplatform.math.core.MathException;
import com.ash.drishtiplatform.math.frame.Expr;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Frames from the lake on real stores (M10 F3b follow-up): the same five trades are written to a Delta table and an Iceberg table on disk and to a Delta table and an
 * Iceberg table in memory ({@code mem://}), read as frames by {@link LakeFrames}, and one plan (group by desk, sum of the profit and loss and of the quantity) gives
 * the same answer on all four, with and without the rows a person may see. The refusal for a date without rows names the table.
 */
@Tag("kernel")
class LakeFramesStoresParityTest {

    static final LocalDate DAY = LocalDate.of(2026, 12, 14);
    static final List<String> TRADES = List.of(
            "{\"TRADE_ID\":\"T1\",\"DESK\":\"RATES\",\"PNL\":10.5,\"QTY\":1}",
            "{\"TRADE_ID\":\"T2\",\"DESK\":\"FX\",\"PNL\":-2.25,\"QTY\":2}",
            "{\"TRADE_ID\":\"T3\",\"DESK\":\"RATES\",\"PNL\":4.0,\"QTY\":3}",
            "{\"TRADE_ID\":\"T4\",\"DESK\":\"FX\",\"PNL\":7.75,\"QTY\":4}",
            "{\"TRADE_ID\":\"T5\",\"DESK\":\"RATES\",\"PNL\":-1.0,\"QTY\":5}");

    @TempDir
    Path tmp;

    /** The store's table written from the trades; the root a reader opens it with. */
    private String write(String format, boolean memory) throws Exception {
        String tag = format + (memory ? "-mem" : "");
        Path drop = Files.createDirectories(tmp.resolve("drop-" + tag));
        Files.write(drop.resolve("trade." + DAY + ".jsonl"), TRADES);
        String root;
        if (memory) {
            String store = "ff" + format;
            com.ash.drishtiplatform.lake.memory.store.MemoryStores.of(DrishtiLake.runtime()).define(store, 64L << 20, 64 * 1024, "TEST");
            root = "mem://" + store;
        } else {
            root = tmp.resolve("lake-" + tag).toString();
        }
        Path cfg = tmp.resolve("load-" + tag + ".yaml");
        Files.writeString(cfg, "source:\n  files: '" + drop + "/*.jsonl'\n  id: TRADE_ID\n  promote: [TRADE_ID, DESK, PNL, QTY]\n"
                + "target:\n  format: " + format + "\n  path: '" + root + "/trading/trades'\n  domain: trading\n  kind: trade\n  table: trades\n");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        int code = LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", cfg.toString(), "-q"}, new PrintStream(said, true, StandardCharsets.UTF_8));
        assertThat(code).as(said.toString(StandardCharsets.UTF_8)).isZero();
        return root;
    }

    /** The frame of the date through {@link LakeFrames}, then the plan, as a map of desk to the two sums. */
    private static Map<String, List<Double>> sums(String root, String format, LocalDate date, int[] visible) throws Exception {
        try (LakeReader lake = LakeReads.open(format, Map.of("root", root, "domain", "trading", "table.trade", "trades"))) {
            TableSnapshot snap = lake.table("trade").snapshot(AsOf.LATEST).orElseThrow();
            Frame f = LakeFrames.of("trades", snap, date, List.of("TRADE_ID", "DESK", "PNL", "QTY"), visible);
            Frame g = LazyFrame.scan("t", f).groupBy("DESK").agg(Expr.col("PNL").sum().alias("P"), Expr.col("QTY").sum().alias("Q")).sort(com.ash.drishtiplatform.math.frame.model.SortKey.asc("DESK")).collect();
            Map<String, List<Double>> out = new LinkedHashMap<>();
            for (int r = 0; r < g.rows(); r++) {
                out.put(g.column("DESK").getString(r), List.of(g.column("P").getDouble(r), g.column("Q").getDouble(r)));
            }
            return out;
        }
    }

    @Test
    void theSameFramesAndTheSameAnswerOnDeltaAndIcebergOnDiskAndInMemory() throws Exception {
        List<Map<String, List<Double>>> all = new ArrayList<>();
        List<Map<String, List<Double>>> some = new ArrayList<>();
        for (boolean memory : new boolean[] {false, true}) {
            for (String format : List.of("delta", "iceberg")) {
                String root = write(format, memory);
                all.add(sums(root, format, DAY, null));
                some.add(sums(root, format, DAY, new int[] {0, 1}));
            }
        }
        Map<String, List<Double>> expected = new LinkedHashMap<>();
        expected.put("FX", List.of(5.5, 6.0));
        expected.put("RATES", List.of(13.5, 9.0));
        for (Map<String, List<Double>> a : all) {
            assertThat(a).isEqualTo(expected);
        }
        assertThat(some.get(0)).isNotEmpty().isNotEqualTo(expected);                          // two rows are fewer than five
        assertThat(some).allSatisfy(s -> assertThat(s).isEqualTo(some.get(0)));               // and the same two rows, whatever the store
    }

    @Test
    void aDateWithoutRowsNamesTheTable() throws Exception {
        String root = write("delta", false);
        assertThatThrownBy(() -> sums(root, "delta", DAY.plusDays(1), null)).isInstanceOf(MathException.class).hasMessageContaining("the table trades has no rows on 2026-12-15");
    }
}
