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

import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.ComputeResult;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.ComputeSettings;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import com.ash.drishtiplatform.math.frame.Column;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import com.ash.drishtiplatform.math.frame.polars.FrameArrow;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The frame engines compared (M10 F4, docs/admin/BENCHMARK.md "Frame engines"): six queries over {@code -Dframes.bench.rows} rows (default 100,000; the
 * plan's sizes are 100,000, 1,000,000 and 10,000,000) on {@code java} (the Java engine of drishti-math), {@code polars-worker} (the frames pool, end to
 * end: the input write for heap sources, the hop, the result map), {@code polars-inproc} ({@code tools/bench/frames_inproc.py}: the collect alone, the
 * write apart) and {@code duckdb} (JDBC, the query into a table). One warm-up, then three runs of each; one JSON line per run is appended to
 * {@code -Dframes.bench.out} (default {@code ~/drishti-bench-scratch/m10/f4-<rows>.jsonl}) with the wall milliseconds, the heap this thread allocated
 * and the machine's one-minute load. Every engine's answer is compared with the reference (the Java engine's, or Polars' at sizes the Java engine
 * is not run), to 1e-9; a difference fails the test. The pool is the bench's own: 8 GB of private memory and results up to 2 GB
 * ({@code compute.limits.max-result-bytes}, the host's default is 256 MiB), the size of the largest answer at 10,000,000 rows. Runs only with {@code -Dgroups=load}, through {@code heavy.sh}, on a quiet machine.
 */
@Tag("kernel")
class FrameEnginesBench {

    private static final com.sun.management.ThreadMXBean MX = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int RUNS = 3;
    private static final long JAVA_MAX_ROWS = 1_000_000;
    private static final long STREAMING_ABOVE = 1L << 30;
    private static final double TOL = 1e-9;

    private Path out;
    private int rows;

    private static double load1() {
        try {
            return Double.parseDouble(Files.readString(Path.of("/proc/loadavg")).split(" ")[0]);
        } catch (IOException | RuntimeException e) {
            return -1;
        }
    }

    private void line(String engine, String query, int run, double ms, long heap, Map<String, Object> more) throws IOException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("engine", engine);
        m.put("query", query);
        m.put("rows", rows);
        m.put("run", run);
        m.put("ms", Math.round(ms * 1000) / 1000.0);
        m.put("heapBytes", heap);
        m.put("load1", load1());
        m.putAll(more);
        Files.writeString(out, JSON.writeValueAsString(m) + "\n", StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    /**
     * One warm-up then {@link #RUNS} measured runs; the last answer is returned. Each run's heap is what the calling thread allocated. An answer is let
     * go before the next run starts, so the heap holds one answer at a time (the fork's heap is the build's own, never raised for the bench).
     */
    private Frame measure(String engine, String query, Supplier<Frame> run) throws IOException {
        Frame last = run.get();                                      // the warm-up
        for (int i = 1; i <= RUNS; i++) {
            last = null;
            long id = Thread.currentThread().getId();
            long h0 = MX.getThreadAllocatedBytes(id);
            long t0 = System.nanoTime();
            last = run.get();
            double ms = (System.nanoTime() - t0) / 1e6;
            line(engine, query, i, ms, MX.getThreadAllocatedBytes(id) - h0, Map.of());
        }
        return last;
    }

    @Test
    @Tag("load")
    void theFourEnginesOnTheSixQueries() throws Exception {
        rows = Integer.getInteger("frames.bench.rows", 100_000);
        Path home = Path.of(System.getProperty("user.home"));
        Path scratch = home.resolve("drishti-bench-scratch");
        Path dir = Files.createDirectories(Path.of(System.getProperty("frames.bench.dir", scratch.resolve("tmp/m10/bench-" + rows).toString())));
        out = Path.of(System.getProperty("frames.bench.out", scratch.resolve("m10/f4-" + rows + ".jsonl").toString()));
        Files.createDirectories(out.getParent());
        FrameBenchData data = FrameBenchData.generate(rows);
        long w0 = System.nanoTime();
        data.write(dir);
        line("arrow-write", "all", 1, (System.nanoTime() - w0) / 1e6, 0, Map.of("bytes", Files.size(dir.resolve("trades.arrow"))));
        List<FrameBenchData.Query> queries = FrameBenchData.queries();
        Map<String, Object> manifest = new LinkedHashMap<>();
        Map<String, Object> qs = new LinkedHashMap<>();
        for (FrameBenchData.Query q : queries) {
            LazyFrame lf = q.plan().apply(data);
            Files.writeString(dir.resolve(q.name() + ".plan.json"), lf.plan().toJson(), StandardCharsets.UTF_8);
            Map<String, Object> e = new LinkedHashMap<>();
            Map<String, String> src = new LinkedHashMap<>();
            long bytes = 0;
            for (String s : lf.plan().sources()) {
                src.put(s, s + ".arrow");
                bytes += Files.size(dir.resolve(s + ".arrow"));
            }
            e.put("plan", q.name() + ".plan.json");
            e.put("sources", src);
            e.put("streaming", bytes >= STREAMING_ABOVE);
            qs.put(q.name(), e);
        }
        manifest.put("rows", rows);
        manifest.put("queries", qs);
        Files.writeString(dir.resolve("manifest.json"), JSON.writeValueAsString(manifest), StandardCharsets.UTF_8);

        String yaml = "compute:\n  enabled: true\n  frames: { engine: polars, pool: frames, streaming-above: 1GB, timeout: 30m }\n  limits: { max-result-bytes: 2GB }\n  pools:\n    frames:\n"
                + "      engines: [" + FrameService.ENGINE + "]\n      workers: { min: 0, max: 1 }\n      mode: auto\n      isolation: standard\n      memory: 8GB\n";
        Path work = Files.createTempDirectory(Files.createDirectories(scratch.resolve("tmp/m10-f4")), "bench-");
        ComputeSettings settings = TestCompute.settings(work.resolve("data"), yaml);
        List<String> mismatches = new ArrayList<>();
        try (ComputeService svc = TestCompute.service(settings, work.resolve("config")); Connection duck = DriverManager.getConnection("jdbc:duckdb:")) {
            FrameService fs = new FrameService(svc);
            fs.start();
            assertThat(fs.reasons()).as("Polars must be up for the bench").isEmpty();
            long d0 = System.nanoTime();
            data.loadInto(duck);
            line("duckdb-load", "all", 1, (System.nanoTime() - d0) / 1e6, 0, Map.of());
            ComputeFrameWorker probe = new ComputeFrameWorker(svc, "frames", p -> SourceView.OPEN);
            for (FrameBenchData.Query q : queries) {
                LazyFrame lf = q.plan().apply(data);
                Frame javaAnswer = null;
                if (rows <= JAVA_MAX_ROWS) {
                    javaAnswer = measure("java", q.name(), () -> lf.collect(fs.java()));
                } else {
                    line("java", q.name(), 0, 0, 0, Map.of("notRun", "the plan runs the Java engine to " + JAVA_MAX_ROWS + " rows (int64 and text are heap)"));
                }
                Check check = new Check(duck, q, javaAnswer);
                duckdb(duck, q);
                Frame polars = measure("polars-worker", q.name(), () -> fs.collect(lf));
                check.of("polars-worker", polars, mismatches);
                polars = null;
                for (int i = 1; i <= RUNS; i++) {
                    long w = System.nanoTime();
                    writeSources(lf, work);
                    line("polars-input-write", q.name(), i, (System.nanoTime() - w) / 1e6, 0, Map.of());
                }
                line("polars-worker-resident", q.name(), 1, 0, 0, resident(svc, probe, lf, dir));
                gcUntilEmpty(svc.resultsRoot());                         // the answer folders go with their frames: scratch stays under 2.2 GiB
                check.of("polars-inproc", inproc(dir, q.name()), mismatches);
                Files.deleteIfExists(dir.resolve("inproc-answer-" + q.name() + ".arrow"));
                if (javaAnswer != null) {
                    check.of("duckdb", null, mismatches);
                }
                javaAnswer = null;
                gcUntilEmpty(svc.resultsRoot());
            }
        } finally {
            deleteTree(work);
        }
        System.out.println("frame-engines: rows=" + rows + " lines in " + out + (mismatches.isEmpty() ? "; every answer equal" : "; DIFFERENT: " + mismatches));
        assertThat(mismatches).as("answers that differ from the reference").isEmpty();
    }

    /** Runs the in-process script for one query over the bench's files; its lines join the output, and its last answer is opened for the comparison. */
    private Frame inproc(Path dir, String query) throws Exception {
        String python = TestCompute.python();
        String engines = System.getProperty("frames.bench.engines", System.getenv().getOrDefault("DRISHTI_ENGINES_HOME", ""));
        Path script = Path.of(System.getProperty("frames.bench.script", "../../tools/bench/frames_inproc.py")).toAbsolutePath().normalize();
        ProcessBuilder pb = new ProcessBuilder(python, script.toString(), "--dir", dir.toString(), "--queries", query, "--runs", Integer.toString(RUNS), "--keep-answers");
        pb.environment().put("DRISHTI_PYTHON", python);
        pb.environment().put("DRISHTI_ENGINES_HOME", engines);
        pb.environment().put("PYTHONDONTWRITEBYTECODE", "1");
        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        Process p = pb.start();
        List<String> lines = new ArrayList<>(new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).lines().toList());
        assertThat(p.waitFor()).as("tools/bench/frames_inproc.py exit code").isZero();
        for (String l : lines) {
            Map<?, ?> m = JSON.readValue(l, Map.class);
            Map<String, Object> more = new LinkedHashMap<>();
            more.put("writeMs", m.get("write_ms"));
            more.put("answerRows", m.get("rows"));
            line("polars-inproc", (String) m.get("query"), ((Number) m.get("run")).intValue(), ((Number) m.get("collect_ms")).doubleValue(), 0, more);
        }
        return FrameArrow.open(dir.resolve("inproc-answer-" + query + ".arrow"));
    }

    /** Waits (up to 10 s) for the garbage collector to let go of the answer folders of frames nobody holds. */
    private static void gcUntilEmpty(Path root) throws Exception {
        long end = System.nanoTime() + 10_000_000_000L;
        do {
            System.gc();
            Thread.sleep(100);
        } while (Files.isDirectory(root) && System.nanoTime() < end && !isEmpty(root));
    }

    private static boolean isEmpty(Path dir) throws IOException {
        try (var s = Files.list(dir)) {
            return s.findAny().isEmpty();
        }
    }

    /**
     * Compares an engine's answer with the reference: the Java engine's answer, or, at sizes the Java engine is not run, DuckDB's rows (an independent
     * engine; an answer equal to it is equal to every other that equals it).
     */
    private final class Check {
        private final Connection duck;
        private final FrameBenchData.Query q;
        private final Frame java;

        Check(Connection duck, FrameBenchData.Query q, Frame java) {
            this.duck = duck;
            this.q = q;
            this.java = java;
        }

        /** The answer {@code f} of {@code who}, or (null) DuckDB's own answer against the Java one. */
        void of(String who, Frame f, List<String> mismatches) throws Exception {
            Frame ref = f != null ? f : java;
            String d;
            if (f != null && java != null) {
                d = diff(java, f, q.key(), q.skipColumn(), q.skipRows());
            } else {
                try (Statement st = duck.createStatement();
                        ResultSet rs = st.executeQuery("SELECT " + String.join(", ", ref.names().stream().map(n -> "\"" + n + "\"").toList()) + " FROM answer ORDER BY " + q.orderBy())) {
                    d = diffDuck(ref, rs, q.key(), q.skipColumn(), q.skipRows());
                }
            }
            note(mismatches, who + " " + q.name(), d);
        }
    }

    /** The write of the plan's sources as the frames pool does it for heap frames, (timed apart, so the hop can be read with and without it). */
    private void writeSources(LazyFrame lf, Path work) {
        for (String s : lf.plan().sources()) {
            FrameArrow.write(lf.sources().get(s), work.resolve("w-" + s + ".arrow"));
        }
    }

    /** One more run of the plan straight at the pool, for the worker's own figures: the private resident memory after the run and the worker's run time. */
    private Map<String, Object> resident(ComputeService svc, ComputeFrameWorker probe, LazyFrame lf, Path dir) throws IOException {
        long bytes = 0;
        for (String s : lf.plan().sources()) {
            bytes += Files.size(dir.resolve(s + ".arrow"));
        }
        ComputeRequest.Builder b = probe.requestFor(lf.plan().toJson(), bytes >= STREAMING_ABOVE, Duration.ofMinutes(30));
        for (String s : lf.plan().sources()) {
            b.mapped(s, MappedInput.arrowFile(dir.resolve(s + ".arrow")));
        }
        Path keep = svc.resultsRoot().resolve(ComputeRequest.newId());
        ComputeResult r = svc.run(b.keepResults(keep).build());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("anonMb", r.meta().get("anon_mb"));
        m.put("workerRunMs", r.runMs());
        deleteTree(keep);
        return m;
    }

    private void duckdb(Connection c, FrameBenchData.Query q) throws Exception {
        try (Statement st = c.createStatement()) {
            Runnable once = () -> {
                try {
                    st.execute("CREATE OR REPLACE TEMP TABLE answer AS " + q.sql());
                } catch (java.sql.SQLException e) {
                    throw new IllegalStateException(e);
                }
            };
            once.run();
            for (int i = 1; i <= RUNS; i++) {
                long id = Thread.currentThread().getId();
                long h0 = MX.getThreadAllocatedBytes(id);
                long t0 = System.nanoTime();
                once.run();
                line("duckdb", q.name(), i, (System.nanoTime() - t0) / 1e6, MX.getThreadAllocatedBytes(id) - h0, Map.of());
            }
        }
    }

    private static void note(List<String> into, String who, String diff) {
        if (diff != null) {
            into.add(who + ": " + diff);
        }
    }

    private static boolean same(double a, double b) {
        return a == b || (Double.isNaN(a) && Double.isNaN(b)) || Math.abs(a - b) <= TOL * Math.max(1.0, Math.max(Math.abs(a), Math.abs(b)));
    }

    /** The first difference between two frames (the second's rows found by {@code key} when it is given), or null. Rows below {@code skip} of {@code skipColumn} are not compared. */
    static String diff(Frame a, Frame b, String key, String skipColumn, int skip) {
        if (a.rows() != b.rows() || !List.copyOf(a.names()).equals(List.copyOf(b.names()))) {
            return "shape " + a.rows() + "x" + a.names() + " vs " + b.rows() + "x" + b.names();
        }
        int[] at = new int[a.rows()];
        if (key == null) {
            Arrays.setAll(at, i -> i);
        } else {
            Map<String, Integer> by = new HashMap<>();
            for (int i = 0; i < b.rows(); i++) {
                by.put(b.column(key).getString(i), i);
            }
            for (int i = 0; i < a.rows(); i++) {
                Integer j = by.get(a.column(key).getString(i));
                if (j == null) {
                    return "key " + a.column(key).getString(i) + " missing";
                }
                at[i] = j;
            }
        }
        for (Column x : a.columns()) {
            Column y = b.column(x.name());
            if (x.type() != y.type()) {
                return x.name() + " is " + x.type() + " vs " + y.type();
            }
            int from = x.name().equals(skipColumn) ? skip : 0;
            for (int i = from; i < a.rows(); i++) {
                int j = at[i];
                String d = cell(x, i, y, j);
                if (d != null) {
                    return x.name() + " row " + i + ": " + d;
                }
            }
        }
        return null;
    }

    private static String cell(Column x, int i, Column y, int j) {
        if (x.isNull(i) || y.isNull(j)) {
            return x.isNull(i) == y.isNull(j) ? null : "null vs value";
        }
        return switch (x.type()) {
            case FLOAT64 -> same(x.getDouble(i), y.getDouble(j)) ? null : x.getDouble(i) + " vs " + y.getDouble(j);
            case INT64 -> x.getLong(i) == y.getLong(j) ? null : x.getLong(i) + " vs " + y.getLong(j);
            case STRING -> x.getString(i).equals(y.getString(j)) ? null : x.getString(i) + " vs " + y.getString(j);
            case BOOL -> x.getBool(i) == y.getBool(j) ? null : "bool differs";
        };
    }

    /** As {@link #diff} for DuckDB's rows, read in the order asked (for a keyed result the order of the keys is looked up in the reference). */
    static String diffDuck(Frame ref, ResultSet rs, String key, String skipColumn, int skip) throws java.sql.SQLException {
        Map<String, Integer> by = new HashMap<>();
        if (key != null) {
            for (int i = 0; i < ref.rows(); i++) {
                by.put(ref.column(key).getString(i), i);
            }
        }
        List<Column> cols = ref.columns();
        int i = 0;
        while (rs.next()) {
            int j = i;
            if (key != null) {
                Integer k = by.get(rs.getString(ref.names().indexOf(key) + 1));
                if (k == null) {
                    return "key " + rs.getString(ref.names().indexOf(key) + 1) + " is not in the reference";
                }
                j = k;
            }
            if (j >= ref.rows()) {
                return "more rows than the reference's " + ref.rows();
            }
            for (int k = 0; k < cols.size(); k++) {
                Column x = cols.get(k);
                if (x.name().equals(skipColumn) && i < skip) {
                    continue;
                }
                String d = switch (x.type()) {
                    case FLOAT64 -> {
                        double v = rs.getDouble(k + 1);
                        yield rs.wasNull() ? (x.isNull(j) ? null : "null vs value") : (x.isNull(j) ? "value vs null" : same(x.getDouble(j), v) ? null : x.getDouble(j) + " vs " + v);
                    }
                    case INT64 -> {
                        long v = rs.getLong(k + 1);
                        yield rs.wasNull() ? (x.isNull(j) ? null : "null vs value") : (x.isNull(j) ? "value vs null" : x.getLong(j) == v ? null : x.getLong(j) + " vs " + v);
                    }
                    case STRING -> {
                        String v = rs.getString(k + 1);
                        yield v == null ? (x.isNull(j) ? null : "null vs value") : (x.isNull(j) ? "value vs null" : v.equals(x.getString(j)) ? null : x.getString(j) + " vs " + v);
                    }
                    case BOOL -> null;
                };
                if (d != null) {
                    return x.name() + " row " + j + ": " + d;
                }
            }
            i++;
        }
        return i == ref.rows() ? null : "rows " + i + " vs the reference's " + ref.rows();
    }

    private static void deleteTree(Path dir) {
        try (var s = Files.walk(dir)) {
            s.forEach(p -> p.toFile().setWritable(true));                   // the extracted SDK is read-only
        } catch (IOException e) {
            // reported by the delete below
        }
        try (var s = Files.walk(dir)) {
            s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException e) {
            // the folder is under the scratch temp
        }
    }
}
