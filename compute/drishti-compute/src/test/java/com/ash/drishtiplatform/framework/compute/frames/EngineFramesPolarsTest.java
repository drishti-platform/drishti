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

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.FrameResult;
import com.ash.drishtiplatform.api.engine.Frames;
import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.Visibility;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.ComputeSettings;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import com.ash.drishtiplatform.math.frame.Column;
import com.ash.drishtiplatform.math.frame.Expr;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import com.ash.drishtiplatform.math.frame.polars.FrameArrow;
import com.ash.drishtiplatform.math.stats.descriptive.QuantileRule;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The engine API's frames on the Polars engine with a real worker (Polars is in DRISHTI_PYTHON: this test never skips): the engine choice, an answer chained
 * by its file, and the caller's view of a FILE source on the mapped path: a masked source refused, a row-rule subset read as an index.
 */
@Tag("kernel")
class EngineFramesPolarsTest {

    @TempDir
    Path dir;

    private ComputeSettings settings() {
        String yaml = "compute:\n  enabled: true\n  frames: { engine: auto, pool: frames, streaming-above: 1GB, timeout: 2m }\n  pools:\n    frames:\n"
                + "      engines: [" + FrameService.ENGINE + "]\n      workers: { min: 0, max: 1 }\n      mode: auto\n      isolation: standard\n      memory: 2GB\n";
        return TestCompute.settings(dir.resolve("data"), yaml);
    }

    private Path source() {
        Path file = dir.resolve("src.arrow").toAbsolutePath();
        FrameArrow.write(Frame.of(Column.strings("K", "a", "b", "a", "b", "a", "b"), Column.doubles("V", 1, 2, 3, 4, 5, 6)), file);
        return file;
    }

    private static String sums() {
        return EngineFramesTest.sums();
    }

    private static String quantile(QuantileRule rule) {
        return LazyFrame.scan("t", Frame.of(Column.strings("K", "x"), Column.doubles("V", 1))).groupBy("K").agg(Expr.col("V").quantile(0.5, rule).alias("S")).plan().toJson();
    }

    private static double sum(Table t, String key) {
        for (int i = 0; i < t.rows(); i++) {
            if (key.equals(t.texts("K")[i])) {
                return t.numbers("S")[i];
            }
        }
        throw new AssertionError("no row " + key);
    }

    @Test
    void autoRunsAnR7PlanOnPolarsAndAnR1PlanOnJavaWithEqualAnswers() throws Exception {
        try (ComputeService svc = TestCompute.service(settings(), dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            assertThat(fs.reasons()).isEmpty();
            Frames f = EngineFramesTest.frames(fs, svc, new ArrayList<>(), "r1");
            Path file = source();
            try (FrameResult p = f.plan(quantile(QuantileRule.R7)).source("t", MappedInput.arrowFile(file)).forRequest(EngineFramesTest.request("r1")).run()) {
                assertThat(p.engine()).isEqualTo("polars");
                assertThat(p.table().inPlace()).isTrue();
                assertThat(sum(p.table(), "a")).isEqualTo(3.0);
                assertThat(sum(p.table(), "b")).isEqualTo(4.0);
                Frame java = LazyFrame.scan("t", FrameArrow.open(file)).groupBy("K").agg(Expr.col("V").quantile(0.5, QuantileRule.R7).alias("S")).collect();
                assertThat(java.rows()).isEqualTo(p.table().rows());
            }
            try (FrameResult j = f.plan(quantile(QuantileRule.R1)).source("t", MappedInput.arrowFile(file)).forRequest(EngineFramesTest.request("r1")).run()) {
                assertThat(j.engine()).isEqualTo("java");
            }
        }
    }

    @Test
    void aPolarsAnswerChainsIntoASecondPlanByItsFileAndTheFolderGoesWithClose() throws Exception {
        try (ComputeService svc = TestCompute.service(settings(), dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            Frames f = EngineFramesTest.frames(fs, svc, new ArrayList<>(), "r1");
            String second = LazyFrame.scan("s", Frame.of(Column.strings("K", "x"), Column.doubles("S", 1))).filter(Expr.col("S").gt(Expr.lit(10.0))).plan().toJson();
            Path folder;
            try (FrameResult a = f.plan(sums()).source("t", MappedInput.arrowFile(source())).forRequest(EngineFramesTest.request("r1")).run()) {
                assertThat(a.engine()).isEqualTo("polars");
                folder = a.mapped().get().file().getParent();
                int before = EngineFrames.inputFiles(fs).size();
                try (FrameResult b = f.plan(second).source("s", a.mapped().get()).forRequest(EngineFramesTest.request("r1")).run()) {
                    assertThat(b.engine()).isEqualTo("polars");
                    assertThat(b.table().rows()).isEqualTo(1);
                    assertThat(b.table().texts("K")[0]).isEqualTo("b");
                }
                assertThat(EngineFrames.inputFiles(fs)).as("no new input file for the chained plan").hasSize(before);
            }
            assertThat(folder).doesNotExist();
        }
    }

    @Test
    void aMaskedFileIsRefusedAndARowRuleSubsetIsReadAsAnIndexByPolars() throws Exception {
        try (ComputeService svc = TestCompute.service(settings(), dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            Frames f = EngineFramesTest.frames(fs, svc, new ArrayList<>(), "r1");
            Path file = source();
            Visibility masked = new Visibility("sig", Map.of(), Set.of("V"));
            assertThatThrownBy(() -> f.plan(sums()).source("t", MappedInput.arrowFile(file)).forRequest(EngineFramesTest.request("r1", masked)).run())
                    .isInstanceOfSatisfying(EngineException.class, e -> assertThat(e.getMessage()).contains("columns the caller may not read"));
            assertThat(TestCompute.scratchLeft(svc.settings())).isEmpty();
            Visibility rule = new Visibility("sig", Map.of("t", new com.ash.drishtiplatform.api.engine.Filter.Eq("K", "a")), Set.of());
            MappedInput subset = MappedInput.arrowFile(file).select(IntBuffer.wrap(new int[] {0, 2, 3}));      // a=1, a=3, b=4
            try (FrameResult r = f.plan(sums()).source("t", subset).forRequest(EngineFramesTest.request("r1", rule)).run()) {
                assertThat(r.engine()).isEqualTo("polars");
                assertThat(sum(r.table(), "a")).isEqualTo(4.0);          // the whole file would give 9
                assertThat(sum(r.table(), "b")).isEqualTo(4.0);          // and 12
            }
            assertThat(Files.exists(file)).isTrue();
        }
    }
}
