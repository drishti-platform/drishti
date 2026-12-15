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

import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.ComputeSettings;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import com.ash.drishtiplatform.math.core.Vec;
import com.ash.drishtiplatform.math.frame.Column;
import com.ash.drishtiplatform.math.frame.Expr;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import com.ash.drishtiplatform.math.frame.polars.FrameArrow;
import com.ash.drishtiplatform.math.stats.descriptive.Moments;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The columns of a Polars answer are views over the result file (no heap copy), and a maths result goes into a frame column as the same view. */
@Tag("kernel")
class FrameViewsTest {

    @TempDir
    Path dir;

    @Test
    void aPolarsResultColumnIsAViewOverTheMappedFileAndTheMathsReadsItInPlace() throws Exception {
        String yaml = "compute:\n  enabled: true\n  frames: { engine: polars, pool: frames, streaming-above: 1GB, timeout: 2m }\n  pools:\n    frames:\n"
                + "      engines: [" + FrameService.ENGINE + "]\n      workers: { min: 0, max: 1 }\n      mode: auto\n      isolation: standard\n      memory: 2GB\n";
        ComputeSettings s = TestCompute.settings(dir.resolve("data"), yaml);
        try (ComputeService svc = TestCompute.service(s, dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            int n = 5000;
            double[] v = new double[n];
            String[] k = new String[n];
            for (int i = 0; i < n; i++) {
                v[i] = Math.sin(i) * 100;
                k[i] = "k" + (i % 50);
            }
            Path file = dir.resolve("src.arrow");
            FrameArrow.write(Frame.of(Column.strings("K", k), Column.doubles("V", v)), file);
            LazyFrame lf = LazyFrame.scan("t", FrameArrow.open(file)).filter(Expr.col("V").gt(Expr.lit(-1e9))).select(Expr.col("V").mul(Expr.lit(2.0)).alias("W"));
            assertThat(fs.engineFor(lf)).isEqualTo("polars");
            Frame r = fs.collect(lf);
            Vec w = r.column("W").vec();
            var direct = w.direct();
            assertThat(direct).as("a float64 result column without nulls is a view over the mapped result").isPresent();
            assertThat(direct.get().buffer().isDirect()).isTrue();
            double[] heap = w.toArray();
            assertThat(Moments.mean(w)).isEqualTo(Moments.mean(Vec.of(heap.clone())));
            assertThat(w.length()).isEqualTo(n);
            for (int i = 0; i < n; i += 997) {
                assertThat(w.get(i)).isEqualTo(v[i] * 2);
            }
            Vec made = Vec.of(heap);                                         // a maths result becomes a column as the same view
            assertThat(Column.doubles("M", made).vec()).isSameAs(made);
            assertThat(Frame.of(Column.doubles("M", made)).column("M").vec()).isSameAs(made);
        }
    }
}
