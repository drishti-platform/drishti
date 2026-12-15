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

import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.frames.FrameService;
import com.ash.drishtiplatform.math.frame.Column;
import com.ash.drishtiplatform.math.frame.Expr;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import com.ash.drishtiplatform.math.core.Vec;
import com.ash.drishtiplatform.rachana.data.ProtocolHost;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What a query with steps costs beyond the plan itself: a group-by over {@code -Dframes.load.rows} trades (default 10,000; the drill sets 1,000,000) through
 * {@code POST .../query} with {@code frame}, three runs, against the same plan on frames built beforehand through {@code FrameService.collect}. The gap is the
 * whole-table read and the row conversion; it is at most the plan's own time again. The medians
 * and the heap the runs allocated go to the build log.
 */
@Tag("load")
class FrameQueryLoadTest {

    @TempDir
    Path dir;

    /** A provider whose table has {@code n} generated rows and no rights to apply. */
    static final class Big extends FrameQueryTest.Fixture {
        Big(int n) {
            rows.clear();
            for (int i = 0; i < n; i++) {
                Map<String, Object> m = new java.util.LinkedHashMap<>();
                m.put("id", "t" + i);
                m.put("desk", "D" + (i % 20));
                m.put("pnl", (double) (i % 997) - 400);
                m.put("qty", (long) i);
                m.put("px", "1.25");
                m.put("secret", 1.0);
                rows.add(m);
            }
        }
    }

    private static long median(long[] v) {
        long[] c = v.clone();
        Arrays.sort(c);
        return c[c.length / 2];
    }

    @Test
    void aQueryWithStepsCostsAtMostTheSamePlanAgainPlusTheRead() throws Exception {
        int n = Integer.getInteger("frames.load.rows", 10_000);
        FrameQueryTest base = new FrameQueryTest();
        base.dir = dir;
        try (ComputeService svc = base.service(base.settings())) {
            FrameService fs = new FrameService(svc);
            fs.start();
            ProtocolHost host = new ProtocolHost("/rdp", new FrameQuery(fs, null, FrameQuery.Limits.DEFAULTS).over(new Big(n)));
            double[] pnl = new double[n];
            String[] desk = new String[n];
            for (int i = 0; i < n; i++) {
                pnl[i] = (double) (i % 997) - 400;
                desk[i] = "D" + (i % 20);
            }
            Frame built = Frame.of(Column.strings("desk", desk), Column.doubles("pnl", Vec.of(pnl)));
            LazyFrame lf = LazyFrame.scan("t", built).groupBy("desk").agg(Expr.col("pnl").sum().alias("S"));
            Map<String, Object> q = FrameQueryTest.query(FrameQueryTest.sumBy("pnl"));
            Runtime rt = Runtime.getRuntime();
            for (int i = 0; i < 2; i++) {                                           // warm up
                fs.collect(lf).rows();
                host.handle(FrameQueryTest.ADMIN, "POST", "/tables/trades/query", Map.of(), q);
            }
            long[] viaHost = new long[3];
            long[] viaCollect = new long[3];
            long heap = 0;
            for (int i = 0; i < 3; i++) {
                long a = System.nanoTime();
                fs.collect(lf).rows();
                viaCollect[i] = System.nanoTime() - a;
                System.gc();
                long before = rt.totalMemory() - rt.freeMemory();
                long b = System.nanoTime();
                ProtocolHost.Answer r = host.handle(FrameQueryTest.ADMIN, "POST", "/tables/trades/query", Map.of(), q);
                viaHost[i] = System.nanoTime() - b;
                assertThat(r.status()).isEqualTo(200);
                heap = Math.max(heap, rt.totalMemory() - rt.freeMemory() - before);
            }
            double host1 = median(viaHost) / 1e6;
            double collect = median(viaCollect) / 1e6;
            System.out.printf("FrameQueryLoadTest rows=%d median query=%.1f ms collect=%.1f ms heap-growth~%d MB%n", n, host1, collect, heap >> 20);
            assertThat(host1).as("the query's median in ms").isLessThanOrEqualTo(2 * collect);
        }
    }
}
