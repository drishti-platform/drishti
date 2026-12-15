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
package com.ash.drishtiplatform.framework.compute.functions;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The hand-off of a 10,000 x 509 FLOAT64 matrix (41 MB) to a pack function on 4 workers: as a lease (the worker maps the host's file) against the
 * same rows as a copied input. Mapped p50 is no slower than copied, the host heap allocated per mapped call (all JVM threads) is at most 1 MB (copied: about 41 MB), and a
 * worker's resident private memory after a mapped call is at most 32 MB above an empty call's. Run with the load tests; the figures are printed.
 */
@Tag("kernel")
class MappedHandOffTest {

    private static final int ROWS = 10_000;
    private static final int WIDTH = 509;
    private static final int CALLS = Integer.getInteger("drishti.compute.load.calls", 50);
    private static final int WORKERS = 4;
    @TempDir
    Path dir;

    private record Sample(long nanos, long heap, long rssKb) {
    }

    private static final com.sun.management.ThreadMXBean MX = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();

    private static Sample call(MappedFixture fx, FunctionCall c) throws Exception {
        long id = Thread.currentThread().getId();
        long h0 = MX.getThreadAllocatedBytes(id);
        long t0 = System.nanoTime();
        try (FunctionResult r = fx.catalogue.call(c)) {
            long nanos = System.nanoTime() - t0;
            var cols = r.columns("result").get(0);
            long rss = cols.integers("RSS").get(0);
            assertThat(cols.integers("ROWS").get(0)).isIn((long) ROWS, 0L);
            return new Sample(nanos, MX.getThreadAllocatedBytes(id) - h0, rss);
        }
    }

    private static List<Sample> run(List<Callable<Sample>> work) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(WORKERS);
        try {
            List<Future<Sample>> fs = new ArrayList<>();
            for (Callable<Sample> w : work) {
                fs.add(pool.submit(w));
            }
            List<Sample> out = new ArrayList<>();
            for (Future<Sample> f : fs) {
                out.add(f.get());
            }
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    private static double heapPerCall(MappedFixture fx, FunctionCall c) throws Exception {
        int n = 20;
        long before = MX.getTotalThreadAllocatedBytes();
        for (int i = 0; i < n; i++) {
            call(fx, c);
        }
        return (MX.getTotalThreadAllocatedBytes() - before) / (double) n;
    }

    private static double p50(List<Sample> s, java.util.function.ToLongFunction<Sample> f) {
        long[] v = s.stream().mapToLong(f).sorted().toArray();
        return v[v.length / 2];
    }

    @Test
    void aMappedMatrixCostsNoMoreThanACopyAndNoHeapOrWorkerMemory() throws Exception {
        try (MappedFixture fx = new MappedFixture(dir, WIDTH, "standard", WORKERS)) {
            Path file = MappedFixture.matrix(dir.resolve("pnl.bin"), ROWS, WIDTH);
            double[] flat = new double[ROWS * WIDTH];
            try (var in = java.nio.channels.FileChannel.open(file)) {
                java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocate(flat.length * 8).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                while (bb.hasRemaining() && in.read(bb) > 0) {
                    // read the whole file
                }
                bb.flip().asDoubleBuffer().get(flat);
            }
            ArrowTable copy = ArrowTable.builder().vectors("VALUES", WIDTH, flat).build();
            FunctionCall mapped = new FunctionCall("mapped-pack/hand-off-mapped@1", Map.of(), Map.of(), MappedFixture.ME, null, null,
                    Map.of("m", MappedInput.matrix(file, 0, ROWS, WIDTH)), false, false);
            FunctionCall copied = new FunctionCall("mapped-pack/hand-off-copied@1", Map.of("v", copy), Map.of(), MappedFixture.ME, null);
            FunctionCall empty = new FunctionCall("mapped-pack/hand-off-empty@1", Map.of(), Map.of(), MappedFixture.ME, null);
            run(java.util.Collections.nCopies(WORKERS * 3, () -> call(fx, mapped)));                       // warm: every worker has served
            List<Sample> m = run(java.util.Collections.nCopies(CALLS, () -> call(fx, mapped)));
            List<Sample> c = run(java.util.Collections.nCopies(CALLS, () -> call(fx, copied)));
            List<Sample> e = run(java.util.Collections.nCopies(CALLS, () -> call(fx, empty)));
            double mp = p50(m, Sample::nanos) / 1e6;
            double cp = p50(c, Sample::nanos) / 1e6;
            double mh = heapPerCall(fx, mapped) / 1e6;                     // every thread of the JVM, calls one after another: the copy is written on the pool's thread
            double ch = heapPerCall(fx, copied) / 1e6;
            double over = (p50(m, Sample::rssKb) - p50(e, Sample::rssKb)) / 1024.0;
            System.out.printf("mapped-hand-off: mapped p50 %.2f ms, copied p50 %.2f ms; host heap per call mapped %.3f MB, copied %.1f MB; worker resident above an empty call %.1f MB%n",
                    mp, cp, mh, ch, over);
            assertThat(mp).as("mapped p50 against copied p50 (ms)").isLessThanOrEqualTo(cp);
            assertThat(mh).as("host heap allocated per mapped call (MB)").isLessThanOrEqualTo(1.0);
            assertThat(over).as("worker resident private memory above an empty call (MB)").isLessThanOrEqualTo(32.0);
        }
    }
}
