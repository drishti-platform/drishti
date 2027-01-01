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
package com.ash.drishtiplatform.framework.compute.frames;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.api.engine.FrameResult;
import com.ash.drishtiplatform.api.engine.Frames;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.TableSchema;
import com.ash.drishtiplatform.api.engine.Tables;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.ComputeSettings;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import com.ash.drishtiplatform.math.frame.Expr;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * What the engine API's frames add to {@link FrameService#collect}: 1,000 runs of one group-by over {@code -Dframes.load.rows} rows (default 10,000; the drill
 * sets more) through {@code EngineContext.frames()} and through {@code collect} on the same frame. The extra is the request check, the audit line, the one result
 * file and its map: the median of the first is at most 1 ms above the second's. Written to the build log in milliseconds, never to a file.
 */
@Tag("kernel")
class EngineFramesOverheadTest {

    @TempDir
    Path dir;

    private static Table table(int rows) {
        TableSchema s = new TableSchema("t", List.of(ColumnSchema.of("K", "string", false), ColumnSchema.of("V", "number", false)), List.of(), List.of());
        var b = Tables.of(s);
        for (int i = 0; i < rows; i++) {
            b.row("k" + (i % 20), (double) (i % 997));
        }
        return b.build();
    }

    private static double median(long[] ns) {
        long[] c = ns.clone();
        Arrays.sort(c);
        return c[c.length / 2] / 1e6;
    }

    @Test
    @Tag("timing")   // a time budget: run by the timing execution (-Ddrishti.timing.skip=false), never judged under a loaded build
    void theEngineApisFramesCostAtMostOneMillisecondMoreThanCollect() throws Exception {
        int rows = Integer.getInteger("frames.load.rows", 10_000);
        String yaml = "compute:\n  enabled: true\n  frames: { engine: java, pool: frames, streaming-above: 1GB, timeout: 2m }\n  pools:\n    frames:\n"
                + "      engines: [" + FrameService.ENGINE + "]\n      workers: { min: 0, max: 1 }\n      mode: auto\n      isolation: standard\n      memory: 2GB\n";
        ComputeSettings settings = TestCompute.settings(dir.resolve("data"), yaml);
        try (ComputeService svc = TestCompute.service(settings, dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            Table t = table(rows);
            Frame f = FrameTables.frame(t);
            LazyFrame lf = LazyFrame.scan("t", f).groupBy("K").agg(Expr.col("V").sum().alias("S"));
            String plan = lf.plan().toJson();
            List<String> audit = new ArrayList<>();
            Frames frames = new EngineFrames(fs, svc, (u, a, s, d) -> audit.add(d)).forEngine("eng", id -> java.util.Optional.of(EngineFramesTest.ALICE));
            int runs = 1000;
            long[] viaApi = new long[runs];
            long[] viaCollect = new long[runs];
            for (int i = 0; i < 50; i++) {                                         // warm up both paths
                fs.collect(lf).rows();
                try (FrameResult r = frames.plan(plan).source("t", t).forRequest(EngineFramesTest.request("r1")).run()) {
                    r.table().rows();
                }
            }
            for (int i = 0; i < runs; i++) {
                long a = System.nanoTime();
                fs.collect(lf).rows();
                viaCollect[i] = System.nanoTime() - a;
                long b = System.nanoTime();
                try (FrameResult r = frames.plan(plan).source("t", t).forRequest(EngineFramesTest.request("r1")).run()) {
                    r.table().rows();
                }
                viaApi[i] = System.nanoTime() - b;
            }
            double api = median(viaApi);
            double collect = median(viaCollect);
            System.out.printf("EngineFramesOverheadTest rows=%d runs=%d p50 api=%.3f ms collect=%.3f ms extra=%.3f ms%n", rows, runs, api, collect, api - collect);
            assertThat(api - collect).as("the p50 of frames() minus the p50 of collect, in ms").isLessThanOrEqualTo(1.0);
            assertThat(audit).hasSize(runs + 50);
        }
    }
}
