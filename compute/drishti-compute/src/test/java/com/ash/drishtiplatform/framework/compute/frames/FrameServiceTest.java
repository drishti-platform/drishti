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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.ComputeSettings;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import com.ash.drishtiplatform.math.core.MathException;
import com.ash.drishtiplatform.math.frame.Column;
import com.ash.drishtiplatform.math.frame.Expr;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import com.ash.drishtiplatform.math.frame.polars.FrameArrow;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The frames pool end to end with a real worker (Polars is in DRISHTI_PYTHON: this test never skips): the engine choice, a plan run on Polars
 * with a mapped file source, and the caller's view enforced before any lease (a masked column is refused, a row-rule subset goes as an index).
 */
@Tag("kernel")
class FrameServiceTest {

    @TempDir
    Path dir;

    private ComputeSettings settings(String engine) {
        String yaml = "compute:\n  enabled: true\n  frames: { engine: " + engine + ", pool: frames, streaming-above: 1GB, timeout: 2m }\n  pools:\n    frames:\n"
                + "      engines: [" + FrameService.ENGINE + "]\n      workers: { min: 0, max: 1 }\n      mode: auto\n      isolation: standard\n      memory: 2GB\n";
        return TestCompute.settings(dir.resolve("data"), yaml);
    }

    private static Frame data() {
        return Frame.of(Column.strings("K", "a", "b", "a", "b", "a", "b"), Column.doubles("V", 1, 2, 3, 4, 5, 6));
    }

    private static LazyFrame sums(Frame f) {
        return LazyFrame.scan("t", f).groupBy("K").agg(Expr.col("V").sum().alias("S"));
    }

    private Frame onFile(Frame f) {
        Path file = dir.resolve("src-" + System.nanoTime() + ".arrow");
        FrameArrow.write(f, file);
        return FrameArrow.open(file);
    }

    private static double sum(Frame r, String key) {
        for (int i = 0; i < r.rows(); i++) {
            if (key.equals(r.column("K").getString(i))) {
                return r.column("S").getDouble(i);
            }
        }
        throw new AssertionError("no row " + key);
    }

    @Test
    void autoServesOnPolarsAndTheAnswerEqualsTheJavaEngine() throws Exception {
        ComputeSettings s = settings("auto");
        try (ComputeService svc = TestCompute.service(s, dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            assertThat(fs.reasons()).isEmpty();
            assertThat(fs.capabilities().get("polars")).isNotNull();
            LazyFrame lf = sums(onFile(data()));
            assertThat(fs.engineFor(lf)).isEqualTo("polars");
            Frame polars = fs.collect(lf);
            Frame java = lf.collect();
            assertThat(polars.rows()).isEqualTo(java.rows());
            assertThat(sum(polars, "a")).isEqualTo(sum(java, "a")).isEqualTo(9.0);
            assertThat(sum(polars, "b")).isEqualTo(12.0);
            assertThat(new FramesHealth(fs, svc).value().toString()).contains("serving=polars", "degraded=[]");
        }
    }

    @Test
    void javaSettingNeverStartsThePolarsRoute() throws Exception {
        try (ComputeService svc = TestCompute.service(settings("java"), dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            assertThat(fs.polars()).isEmpty();
            assertThat(fs.engineFor(sums(data()))).isEqualTo("java");
            assertThat(new FramesHealth(fs, svc).value().toString()).contains("degraded=[]");
        }
    }

    @Test
    void aMaskedColumnIsRefusedBeforeAnyLease() throws Exception {
        ComputeSettings s = settings("polars");
        try (ComputeService svc = TestCompute.service(s, dir.resolve("config"))) {
            AtomicInteger asked = new AtomicInteger();
            FrameService fs = new FrameService(svc, p -> {
                asked.incrementAndGet();
                return new SourceView(true, null);
            });
            fs.start();
            LazyFrame lf = sums(onFile(data()));
            assertThatThrownBy(() -> fs.collect(lf)).isInstanceOf(MathException.class).hasMessageContaining("has columns the caller may not read")
                    .hasMessageContaining("copy of its visible columns");
            assertThat(asked.get()).isEqualTo(1);
            assertThat(TestCompute.scratchLeft(s)).isEmpty();
            if (Files.isDirectory(svc.resultsRoot())) {
                try (var kept = Files.list(svc.resultsRoot())) {
                    assertThat(kept.toList()).isEmpty();                // nothing was run, nothing kept
                }
            }
        }
    }

    @Test
    void aRowRuleSubsetGoesAsAnIndexNeverAsTheWholeFile() throws Exception {
        ComputeSettings s = settings("polars");
        try (ComputeService svc = TestCompute.service(s, dir.resolve("config"))) {
            FrameService fs = new FrameService(svc, p -> new SourceView(false, new int[] {0, 2, 3}));      // rows a=1, a=3, b=4
            fs.start();
            Frame r = fs.collect(sums(onFile(data())));
            assertThat(sum(r, "a")).isEqualTo(4.0);                      // the whole file would give 9
            assertThat(sum(r, "b")).isEqualTo(4.0);                      // the whole file would give 12
        }
    }
}
