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

import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.api.engine.Columns;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.FrameResult;
import com.ash.drishtiplatform.api.engine.Frames;
import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.api.engine.Request;
import com.ash.drishtiplatform.api.engine.RequestClass;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.TableSchema;
import com.ash.drishtiplatform.api.engine.Tables;
import com.ash.drishtiplatform.api.engine.Visibility;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.ComputeSettings;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import com.ash.drishtiplatform.math.frame.Column;
import com.ash.drishtiplatform.math.frame.Expr;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import com.ash.drishtiplatform.math.frame.polars.FrameArrow;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The frames an engine sees (engine API 0.1.11) on the Java engine: the plan is read by the host and refused in words before any data moves, a
 * table or an Arrow file is a source, the answer is read in place and handed on by its file, and one audit line holds no value.
 */
@Tag("kernel")
class EngineFramesTest {

    static final ComputeRequest.Viewer ALICE = new ComputeRequest.Viewer("alice", List.of("risk"), "sig");

    @TempDir
    Path dir;

    private ComputeSettings settings(String engine) {
        String yaml = "compute:\n  enabled: true\n  frames: { engine: " + engine + ", pool: frames, streaming-above: 1GB, timeout: 2m }\n  pools:\n    frames:\n"
                + "      engines: [" + FrameService.ENGINE + "]\n      workers: { min: 0, max: 1 }\n      mode: auto\n      isolation: standard\n      memory: 2GB\n";
        return TestCompute.settings(dir.resolve("data"), yaml);
    }

    static Request request(String id, Visibility v) {
        return new Request(id, List.of("out"), new TreeMap<>(), v, "alice", 1L, RequestClass.INTERACTIVE);
    }

    static Request request(String id) {
        return request(id, new Visibility("sig", Map.of(), java.util.Set.of()));
    }

    static Table desk() {
        TableSchema s = new TableSchema("t", List.of(ColumnSchema.of("K", "string", false), ColumnSchema.of("V", "number", true), ColumnSchema.of("N", "integer", false),
                ColumnSchema.of("F", "boolean", false)), List.of(), List.of());
        return Tables.of(s).row("a", 1.0, 1L, true).row("b", 2.0, 2L, false).row("a", 3.0, 3L, true).row("b", null, 4L, false).row("a", 5.0, 5L, true).build();
    }

    static String sums() {
        return LazyFrame.scan("t", Frame.of(Column.strings("K", "x"), Column.doubles("V", 1))).groupBy("K").agg(Expr.col("V").sum().alias("S")).plan().toJson();
    }

    static Frames frames(FrameService fs, ComputeService svc, List<String> audit, String inFlight) {
        return new EngineFrames(fs, svc, (u, a, s, d) -> audit.add(u + "|" + a + "|" + s + "|" + d)).forEngine("eng", id -> id.equals(inFlight) ? Optional.of(ALICE) : Optional.empty());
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
    void aTableSourceRunsAGroupByAndTheAnswerIsReadInPlace() throws Exception {
        try (ComputeService svc = TestCompute.service(settings("java"), dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            List<String> audit = new ArrayList<>();
            try (FrameResult r = frames(fs, svc, audit, "r1").plan(sums()).source("t", desk()).forRequest(request("r1")).run()) {
                assertThat(r.engine()).isEqualTo("java");
                Table t = r.table();
                assertThat(t.inPlace()).isTrue();
                assertThat(t.rows()).isEqualTo(2);
                assertThat(sum(t, "a")).isEqualTo(9.0);
                assertThat(sum(t, "b")).isEqualTo(2.0);
                Columns c = t.columns();
                assertThat(c.rows()).isEqualTo(2);
                assertThat(c.numbers("S").remaining()).isEqualTo(2);
                assertThat(r.mapped()).isPresent();
                assertThat(r.mapped().get().kind()).isEqualTo(MappedInput.Kind.ARROW_FILE);
                // the same answer as the Java engine on the same frame
                Frame direct = LazyFrame.scan("t", FrameTables.frame(desk())).groupBy("K").agg(Expr.col("V").sum().alias("S")).collect();
                assertThat(direct.rows()).isEqualTo(2);
            }
            assertThat(audit).hasSize(1);
            assertThat(audit.get(0)).startsWith("alice|frame-run|t|ok engine=java rows=2 ").doesNotContain("9.0").doesNotContain("1.0");
        }
    }

    @Test
    void refusalsAreEng3009InTheContractsWordsAndNoFileIsWritten() throws Exception {
        try (ComputeService svc = TestCompute.service(settings("java"), dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            Frames f = frames(fs, svc, new ArrayList<>(), "r1");
            assertThatThrownBy(() -> f.plan("{not json")).isInstanceOfSatisfying(EngineException.class, e -> {
                assertThat(e.code()).isEqualTo("ENG-3009");
                assertThat(e.kind()).isEqualTo(EngineException.Kind.REFUSED);
            });
            assertThatThrownBy(() -> f.plan("{\"v\":1,\"root\":{\"op\":\"frobnicate\"}}")).isInstanceOfSatisfying(EngineException.class, e -> assertThat(e.code()).isEqualTo("ENG-3009"));
            // a missing source at run(): the words of the Java engine, before any data moves
            assertThatThrownBy(() -> f.plan(sums()).forRequest(request("r1")).run()).isInstanceOfSatisfying(EngineException.class, e -> {
                assertThat(e.code()).isEqualTo("ENG-3009");
                assertThat(e.getMessage()).contains("source 't'").contains("not given");
            });
            // a type error: V is text here
            TableSchema s = new TableSchema("t", List.of(ColumnSchema.of("K", "string", false), ColumnSchema.of("V", "string", false)), List.of(), List.of());
            Table bad = Tables.of(s).row("a", "x").build();
            assertThatThrownBy(() -> f.plan(sums()).source("t", bad).forRequest(request("r1")).run()).isInstanceOfSatisfying(EngineException.class, e -> assertThat(e.code()).isEqualTo("ENG-3009"));
            // a date column is refused naming it
            TableSchema d = new TableSchema("t", List.of(ColumnSchema.of("K", "string", false), ColumnSchema.of("D", "date", false)), List.of(), List.of());
            Table date = Tables.of(d).row("a", "2026-01-01").build();
            assertThatThrownBy(() -> f.plan(sums()).source("t", date)).isInstanceOfSatisfying(EngineException.class, e -> {
                assertThat(e.code()).isEqualTo("ENG-3009");
                assertThat(e.getMessage()).contains("D is date");
            });
            // a matrix is not a frame source
            assertThatThrownBy(() -> f.plan(sums()).source("t", MappedInput.matrix(dir.resolve("m.bin").toAbsolutePath(), 0, 4, 2))).isInstanceOfSatisfying(EngineException.class,
                    e -> assertThat(e.getMessage()).contains("an Arrow file or a table"));
            // a request that is not in flight
            assertThatThrownBy(() -> f.plan(sums()).source("t", desk()).forRequest(request("gone")).run()).isInstanceOfSatisfying(EngineException.class, e -> assertThat(e.code()).isEqualTo("ENG-3008"));
            assertThatThrownBy(() -> f.plan(sums()).source("t", desk()).run()).isInstanceOfSatisfying(EngineException.class, e -> assertThat(e.code()).isEqualTo("ENG-3008"));
            if (Files.isDirectory(svc.resultsRoot())) {
                try (var kept = Files.list(svc.resultsRoot())) {
                    assertThat(kept.toList()).as("no result folder after refusals").isEmpty();
                }
            }
        }
    }

    @Test
    void theAnswerFileChainsIntoASecondPlanWithoutANewInputFileAndCloseRemovesTheFolder() throws Exception {
        try (ComputeService svc = TestCompute.service(settings("java"), dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            Frames f = frames(fs, svc, new ArrayList<>(), "r1");
            String second = LazyFrame.scan("s", Frame.of(Column.strings("K", "x"), Column.doubles("S", 1))).filter(Expr.col("S").gt(Expr.lit(3.0))).plan().toJson();
            Path folder;
            try (FrameResult a = f.plan(sums()).source("t", desk()).forRequest(request("r1")).run()) {
                folder = a.mapped().get().file().getParent();
                assertThat(folder).isDirectory();
                try (FrameResult b = f.plan(second).source("s", a.mapped().get()).forRequest(request("r1")).run()) {
                    assertThat(b.table().rows()).isEqualTo(1);
                    assertThat(b.table().texts("K")[0]).isEqualTo("a");
                    assertThat(EngineFrames.inputFiles(fs)).isEmpty();
                }
            }
            assertThat(folder).doesNotExist();
        }
    }

    @Test
    void closingAResultTwiceIsSafeAndItsViewsAreRefusedAfterwards() throws Exception {
        try (ComputeService svc = TestCompute.service(settings("java"), dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            FrameResult r = frames(fs, svc, new ArrayList<>(), "r1").plan(sums()).source("t", desk()).forRequest(request("r1")).run();
            Table t = r.table();
            r.close();
            r.close();
            assertThat(r.mapped()).isEmpty();
            assertThatThrownBy(t::columns).isInstanceOf(IllegalStateException.class).hasMessageContaining("ENG-5024");
        }
    }

    @Test
    void aFileSourceIsReadAndAMaskedFileIsRefusedOnTheMappedPath() throws Exception {
        try (ComputeService svc = TestCompute.service(settings("java"), dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            Frames f = frames(fs, svc, new ArrayList<>(), "r1");
            Path file = dir.resolve("src.arrow").toAbsolutePath();
            FrameArrow.write(Frame.of(Column.strings("K", "a", "b", "a", "b", "a", "b"), Column.doubles("V", 1, 2, 3, 4, 5, 6)), file);
            try (FrameResult r = f.plan(sums()).source("t", MappedInput.arrowFile(file)).forRequest(request("r1")).run()) {
                assertThat(sum(r.table(), "a")).isEqualTo(9.0);
            }
            Visibility masked = new Visibility("sig", Map.of(), java.util.Set.of("V"));
            assertThatThrownBy(() -> f.plan(sums()).source("t", MappedInput.arrowFile(file)).forRequest(request("r1", masked)).run())
                    .isInstanceOfSatisfying(EngineException.class, e -> {
                        assertThat(e.code()).isEqualTo("ENG-3009");
                        assertThat(e.getMessage()).contains("columns the caller may not read").contains("copy of its visible columns");
                    });
            // a mask on a column the file does not hold does not matter
            Visibility other = new Visibility("sig", Map.of(), java.util.Set.of("SECRET"));
            try (FrameResult r = f.plan(sums()).source("t", MappedInput.arrowFile(file)).forRequest(request("r1", other)).run()) {
                assertThat(r.table().rows()).isEqualTo(2);
            }
        }
    }

    @Test
    void aRowRuleNeedsTheSubsetAsAnIndexAndTheAnswerIsOverThoseRowsOnly() throws Exception {
        try (ComputeService svc = TestCompute.service(settings("java"), dir.resolve("config"))) {
            FrameService fs = new FrameService(svc);
            fs.start();
            Frames f = frames(fs, svc, new ArrayList<>(), "r1");
            Path file = dir.resolve("src.arrow").toAbsolutePath();
            FrameArrow.write(Frame.of(Column.strings("K", "a", "b", "a", "b", "a", "b"), Column.doubles("V", 1, 2, 3, 4, 5, 6)), file);
            Visibility rule = new Visibility("sig", Map.of("t", new com.ash.drishtiplatform.api.engine.Filter.Eq("K", "a")), java.util.Set.of());
            assertThatThrownBy(() -> f.plan(sums()).source("t", MappedInput.arrowFile(file)).forRequest(request("r1", rule)).run())
                    .isInstanceOfSatisfying(EngineException.class, e -> assertThat(e.getMessage()).contains("row subset").contains("MappedInput.select"));
            MappedInput subset = MappedInput.arrowFile(file).select(java.nio.IntBuffer.wrap(new int[] {0, 2, 3}));   // a=1, a=3, b=4
            try (FrameResult r = f.plan(sums()).source("t", subset).forRequest(request("r1", rule)).run()) {
                assertThat(sum(r.table(), "a")).isEqualTo(4.0);          // the whole file would give 9
                assertThat(sum(r.table(), "b")).isEqualTo(4.0);          // and 12
            }
        }
    }
}
