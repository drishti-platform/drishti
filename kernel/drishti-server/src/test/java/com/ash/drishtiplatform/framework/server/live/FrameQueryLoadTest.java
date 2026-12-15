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
package com.ash.drishtiplatform.framework.server.live;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.framework.compute.frames.FrameService;
import com.ash.drishtiplatform.math.core.Vec;
import com.ash.drishtiplatform.math.frame.Column;
import com.ash.drishtiplatform.math.frame.Expr;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import com.ash.drishtiplatform.rachana.data.ProtocolHost;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What a query with steps costs beyond the plan itself, over {@code -Dframes.load.rows} trades (default 10,000; the lane runs 1,000,000) read from a store of
 * typed arrays through the real live table, the real authoriser and the real frame query. R is the store's own read of the columns the query asks, timed
 * here on the same store; {@code collect} is the same plan on frames built beforehand. Three runs each; the medians go to the build log. The bars are asserted
 * from 1,000,000 rows (below, a request's fixed cost is most of the time); at any size the sources must be read by columns and no row read.
 *
 * <ul>
 * <li>B1, an administrator (no rule): the query takes at most 2 x (R + collect).</li>
 * <li>B2, a viewer whose rule has at most 4,096 distinct tuples of values: at most 3 x (R + collect).</li>
 * <li>B3, the heap one query allocates beyond what the same plan allocates on its own is at most 2 x the bytes of the typed columns of the table, and no
 * row is held as a map: the frame query read every source by columns and the store was never asked for a record or a row. (The plan's own allocation, a
 * group-by over every row, is the engine's and is printed apart.)</li>
 * </ul>
 */
@Tag("kernel")
class FrameQueryLoadTest {

    @TempDir
    Path dir;

    /** A store holding its columns as typed arrays: every read answers them, every other kind of read is counted (there must be none). */
    static final class Arrays1M implements KindBindings.Store {
        final ColumnSet all;
        final AtomicInteger rowReads = new AtomicInteger();

        Arrays1M(int n) {
            String[] ids = new String[n];
            String[] ccy = new String[n];
            String[] desk = new String[n];
            String[] trader = new String[n];
            double[] qty = new double[n];
            double[] px = new double[n];
            for (int i = 0; i < n; i++) {
                ids[i] = String.format("T%09d", i);
                ccy[i] = "C" + (i % 3);
                desk[i] = "D" + (i % 20);
                trader[i] = "TRDR-" + ids[i];
                qty[i] = i % 1000;
                px[i] = (double) (i % 997) - 400;
            }
            Map<String, double[]> numbers = new LinkedHashMap<>();
            numbers.put("QTY", qty);
            numbers.put("PX", px);
            Map<String, String[]> texts = new LinkedHashMap<>();
            texts.put("TRADE_ID", ids);
            texts.put("CCY", ccy);
            texts.put("DESK", desk);
            texts.put("TRADER_ID", trader);
            all = new ColumnSet(ids, numbers, texts, null);
        }

        @Override
        public String version() {
            return "v1";
        }

        @Override
        public Optional<ColumnSet> columns(List<String> fields) {
            return Optional.of(all.select(fields));
        }

        @Override
        public boolean project(List<String> fields, KindBindings.Projection sink) {
            rowReads.incrementAndGet();
            return false;
        }

        @Override
        public Map<String, DataNode> fetch(Collection<String> ids) {
            rowReads.incrementAndGet();
            return Map.of();
        }
    }

    private static long median(long[] v) {
        long[] c = v.clone();
        Arrays.sort(c);
        return c[c.length / 2];
    }

    private static long allocated() {
        return ((com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean()).getTotalThreadAllocatedBytes();
    }

    @Test
    void aQueryWithStepsCostsAtMostTheReadAndThePlanAgainAndHoldsNoRows() throws Exception {
        int n = Integer.getInteger("frames.load.rows", 10_000);
        Arrays1M store = new Arrays1M(n);
        try (FrameQueryColumnarTest.Rig rig = new FrameQueryColumnarTest.Rig(dir, store, List.of(), true, s -> true)) {
            FrameService fs = rig.frames();
            Frame built = Frame.of(Column.strings("DESK", store.all.texts().get("DESK")), Column.doubles("PX", Vec.of(store.all.numbers().get("PX"))));
            LazyFrame lf = LazyFrame.scan("t", built).groupBy("DESK").agg(Expr.col("PX").sum().alias("S"));
            Map<String, Object> plan = FrameQueryColumnarTest.groupSum("DESK", "PX");
            List<String> asked = List.of("TRADE_ID", "CCY", "DESK", "TRADER_ID", "QTY", "PX");
            for (int i = 0; i < 2; i++) {                                           // warm up
                fs.collect(lf).rows();
                assertThat(rig.answer(FrameQueryColumnarTest.ADMIN, plan).status()).isEqualTo(200);
                assertThat(rig.answer(FrameQueryColumnarTest.FEW, plan).status()).isEqualTo(200);
            }
            long[] collect = new long[3];
            long[] read = new long[3];
            long[] admin = new long[3];
            long[] few = new long[3];
            long heap = 0;
            long collectHeap = 0;
            for (int i = 0; i < 3; i++) {
                System.gc();
                long h0 = allocated();
                long a = System.nanoTime();
                fs.collect(lf).rows();
                collect[i] = System.nanoTime() - a;
                collectHeap = Math.max(collectHeap, allocated() - h0);
                a = System.nanoTime();
                store.columns(asked);
                read[i] = System.nanoTime() - a;
                System.gc();
                long before = allocated();
                a = System.nanoTime();
                ProtocolHost.Answer r = rig.answer(FrameQueryColumnarTest.ADMIN, plan);
                admin[i] = System.nanoTime() - a;
                heap = Math.max(heap, allocated() - before);
                assertThat(r.status()).isEqualTo(200);
                a = System.nanoTime();
                assertThat(rig.answer(FrameQueryColumnarTest.FEW, plan).status()).isEqualTo(200);
                few[i] = System.nanoTime() - a;
            }
            double c = median(collect) / 1e6;
            double rd = median(read) / 1e6;
            double q1 = median(admin) / 1e6;
            double q2 = median(few) / 1e6;
            long typed = 8L * n * 6;                                                // six columns of eight bytes (a text column holds one reference per row)
            System.out.printf("FrameQueryLoadTest rows=%d median R=%.1f ms collect=%.1f ms query(admin)=%.1f ms query(rule viewer)=%.1f ms heap allocated=%d MB (the plan alone %d MB; typed columns %d MB) counters=%s%n",
                    n, rd, c, q1, q2, heap >> 20, collectHeap >> 20, typed >> 20, rig.fq.counters());
            assertThat(rig.fq.counters()).as("every source read by columns").containsOnlyKeys("columnar").doesNotContainKey("rows");
            assertThat(store.rowReads.get()).as("the store was never asked for a record or a row").isZero();
            if (n < 1_000_000) {
                return;                                                             // the bars are for a million rows: below, the fixed cost of a request is most of the time
            }
            assertThat(q1).as("B1: the query of an administrator, ms").isLessThanOrEqualTo(2 * (rd + c));
            assertThat(q2).as("B2: the query of a viewer with a rule of at most 4,096 tuples, ms").isLessThanOrEqualTo(3 * (rd + c));
            assertThat(heap - collectHeap).as("B3: heap one query allocated beyond the plan alone, bytes").isLessThanOrEqualTo(2 * typed);
        }
    }
}
