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
import com.ash.drishtiplatform.math.frame.Expr;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import com.ash.drishtiplatform.math.frame.polars.FrameArrow;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A file larger than the pool's memory: 100,000,000 rows of two float64 columns (1.6 GB), one record batch, grouped by the first column in a pool
 * of 512 MB. The source is a mapped file (the Java side holds no copy), the input passes {@code streaming-above}, so Polars' streaming engine
 * runs, and the 1,000 sums equal one Java pass over the same mapped views. Run with the load tests; the figures are printed.
 */
@Tag("kernel")
class FrameStreamingTest {

    private static final long ROWS = 100_000_000L;
    private static final com.sun.management.ThreadMXBean MX = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
    private static final String MAKE = String.join("\n",
            "import sys, numpy as np, pyarrow as pa",
            "path, n = sys.argv[1], int(sys.argv[2])",
            "k = (np.arange(n, dtype=np.int64) % 1000).astype('<f8')",
            "v = np.random.default_rng(42).random(n)",
            "b = pa.RecordBatch.from_arrays([pa.array(k), pa.array(v)], names=['K', 'V'])",
            "with pa.OSFile(path, 'wb') as s, pa.ipc.new_file(s, b.schema) as w:",
            "    w.write_batch(b)");

    private static long kept(Path root) throws IOException {
        if (!Files.isDirectory(root)) {
            return 0;
        }
        try (Stream<Path> s = Files.list(root)) {
            return s.count();
        }
    }

    @Test
    void aGroupByOverAFileFarLargerThanThePoolRunsStreamedAndIsExact() throws Exception {
        Path scratch = Path.of(System.getProperty("user.home"), "drishti-bench-scratch", "tmp", "m10");
        Path work = Files.createTempDirectory(Files.createDirectories(scratch), "streaming-");
        try {
            Path file = work.resolve("big.arrow");
            Process p = new ProcessBuilder(TestCompute.python(), "-I", "-c", MAKE, file.toString(), Long.toString(ROWS)).inheritIO().start();
            assertThat(p.waitFor(10, TimeUnit.MINUTES)).as("the data generator finished").isTrue();
            assertThat(p.exitValue()).isZero();
            String yaml = "compute:\n  enabled: true\n  frames: { engine: polars, pool: frames, streaming-above: 256MB, timeout: 10m }\n  pools:\n    frames:\n"
                    + "      engines: [" + FrameService.ENGINE + "]\n      workers: { min: 0, max: 1 }\n      mode: auto\n      isolation: standard\n      memory: 512MB\n";
            ComputeSettings s = TestCompute.settings(work.resolve("data"), yaml);
            try (ComputeService svc = TestCompute.service(s, work.resolve("config"))) {
                FrameService fs = new FrameService(svc);
                fs.start();
                assertThat(fs.reasons()).isEmpty();
                Frame src = FrameArrow.open(file);
                assertThat(src.rows()).isEqualTo((int) ROWS);
                LazyFrame lf = LazyFrame.scan("t", src).groupBy("K").agg(Expr.col("V").sum().alias("S"));
                assertThat(fs.engineFor(lf)).isEqualTo("polars");
                long id = Thread.currentThread().getId();
                long h0 = MX.getThreadAllocatedBytes(id);
                long t0 = System.nanoTime();
                Frame r = fs.collect(lf);
                double ms = (System.nanoTime() - t0) / 1e6;
                long heap = MX.getThreadAllocatedBytes(id) - h0;
                assertThat(r.rows()).isEqualTo(1000);
                double[] want = new double[1000];                              // one Java pass over the mapped views, in row order
                Vec k = src.column("K").vec();
                Vec v = src.column("V").vec();
                for (int i = 0; i < ROWS; i++) {
                    want[(int) k.get(i)] += v.get(i);
                }
                for (int i = 0; i < r.rows(); i++) {
                    int key = (int) r.column("K").getDouble(i);
                    double got = r.column("S").getDouble(i);
                    assertThat(Math.abs(got - want[key]) / Math.abs(want[key])).as("sum of key " + key).isLessThan(1e-9);
                }
                System.out.printf("frame-streaming: %,d rows (%.1f GB) grouped in %.0f ms in a 512 MB pool; test-thread heap allocated %.1f MB%n", ROWS, ROWS * 16 / 1e9, ms, heap / 1e6);
                assertThat(heap).as("JVM heap allocated by the test thread (bytes)").isLessThan(64L << 20);
                r = null;
                long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (kept(svc.resultsRoot()) > 0 && System.nanoTime() < end) {
                    System.gc();
                    Thread.sleep(50);
                }
                assertThat(kept(svc.resultsRoot())).as("result folders left once the result is unreachable").isZero();
            }
        } finally {
            try (Stream<Path> s = Files.walk(work)) {
                s.forEach(x -> x.toFile().setWritable(true));          // the extracted SDK is read-only
            } catch (IOException e) {
                // reported by the delete below
            }
            try (Stream<Path> s = Files.walk(work)) {
                s.sorted(Comparator.reverseOrder()).forEach(x -> x.toFile().delete());
            } catch (IOException e) {
                // a leftover under the bench scratch is the operator's to remove
            }
        }
    }
}
