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

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.framework.common.support.PackFunctions;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;

/** A test pack of functions that take mapped inputs, registered in a real compute service (shared by the mapped-input tests). */
final class MappedFixture implements AutoCloseable {

    static final ComputeRequest.Viewer ME = new ComputeRequest.Viewer("me", List.of("admin"), "");

    private static final String OPS = """
            import pyarrow as pa
            import pyarrow.compute as pc
            from drishti_engine_python import function


            @function(name="matrix-sum", version=1)
            def matrix_sum(ctx, m):
                # the sum of every column, rows added in file order, one plain loop: the host's MappedMatrix.addRangeInto adds the same way
                w = m["VALUES"].type.list_size
                flat = m["VALUES"].combine_chunks().values
                acc = [0.0] * w
                vals = flat.to_pylist()
                for r in range(len(vals) // w):
                    row = vals[r * w:(r + 1) * w]
                    for j in range(w):
                        acc[j] += row[j]
                return pa.table({"ACC": pa.array([acc], pa.list_(pa.float64(), w)), "ROWS": pa.array([len(vals) // w], pa.int64())})


            @function(name="acc-total", version=1)
            def acc_total(ctx, r):
                flat = pc.list_flatten(r["ACC"])
                return pa.table({"TOTAL": pa.array([pc.sum(flat).as_py()], pa.float64())})


            @function(name="whole-rows", version=1)
            def whole_rows(ctx, m):
                return pa.table({"ROWS": pa.array([ctx.mapped("m").num_rows], pa.int64())})


            def _rss_kb():
                total = 0
                with open("/proc/self/status") as f:
                    for line in f:
                        if line.startswith(("RssAnon:", "RssShmem:")):
                            total += int(line.split()[1])
                return total


            @function(name="hand-off-mapped", version=1)
            def hand_off_mapped(ctx, m):
                return pa.table({"ROWS": pa.array([m.num_rows], pa.int64()), "RSS": pa.array([_rss_kb()], pa.int64())})


            @function(name="hand-off-copied", version=1)
            def hand_off_copied(ctx, v):
                return pa.table({"ROWS": pa.array([v.num_rows], pa.int64()), "RSS": pa.array([_rss_kb()], pa.int64())})


            @function(name="hand-off-empty", version=1)
            def hand_off_empty(ctx):
                return pa.table({"ROWS": pa.array([0], pa.int64()), "RSS": pa.array([_rss_kb()], pa.int64())})


            @function(name="ramp", version=1)
            def ramp(ctx, n=1):
                return pa.table({"X": pa.array([float(i) for i in range(n)], pa.float64())})
            """;

    private static final String PACK = """
            python:
              functions:
                - name: matrix-sum
                  version: 1
                  entry: mapped_fns.ops:matrix_sum
                  inputs: { m: { columns: { VALUES: "list_float64[W]" }, rows: unbounded, mapped: true } }
                  output: { columns: { ACC: "list_float64[W]", ROWS: int64 } }
                  timeout: 120s
                - name: acc-total
                  version: 1
                  entry: mapped_fns.ops:acc_total
                  inputs: { r: { columns: { ACC: "list_float64[W]" }, rows: unbounded, mapped: true } }
                  output: { columns: { TOTAL: float64 } }
                - name: whole-rows
                  version: 1
                  entry: mapped_fns.ops:whole_rows
                  inputs: { m: { columns: { VALUES: "list_float64[W]" }, rows: unbounded, mapped: true } }
                  output: { columns: { ROWS: int64 } }
                - name: hand-off-mapped
                  version: 1
                  entry: mapped_fns.ops:hand_off_mapped
                  inputs: { m: { columns: { VALUES: "list_float64[W]" }, rows: unbounded, mapped: true } }
                  output: { columns: { ROWS: int64, RSS: int64 } }
                - name: hand-off-copied
                  version: 1
                  entry: mapped_fns.ops:hand_off_copied
                  inputs: { v: { columns: { VALUES: "list_float64[W]" }, rows: 20000 } }
                  output: { columns: { ROWS: int64, RSS: int64 } }
                - name: hand-off-empty
                  version: 1
                  entry: mapped_fns.ops:hand_off_empty
                  output: { columns: { ROWS: int64, RSS: int64 } }
                - name: ramp
                  version: 1
                  entry: mapped_fns.ops:ramp
                  params: { n: { type: int64, default: 1 } }
                  output: { columns: { X: float64 } }
                  timeout: 60s
            """;

    final Path dir;
    final int width;
    final ComputeService compute;
    final PythonFunctions fns;
    final FunctionCatalogue catalogue;

    MappedFixture(Path dir, int width, String isolation) throws Exception {
        this(dir, width, isolation, 2);
    }

    MappedFixture(Path dir, int width, String isolation, int workers) throws Exception {
        assumeTrue(TestCompute.python() != null, "no Python 3.10+ with pyarrow (DRISHTI_PYTHON)");
        this.dir = dir;
        this.width = width;
        Path pack = dir.resolve("mapped-pack");
        Files.createDirectories(pack.resolve("python/mapped_fns"));
        Files.writeString(pack.resolve("python/mapped_fns/__init__.py"), "");
        Files.writeString(pack.resolve("python/mapped_fns/ops.py"), OPS);
        Map<String, Object> manifest = new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory())
                .readValue(PACK.replace("[W]", "[" + width + "]"), new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
        String yaml = "compute:\n  enabled: true\n  pools:\n    functions:\n      engines: [" + TestCompute.VECTORS + "]\n      workers: { min: " + workers + ", max: " + workers + " }\n      mode: fork\n"
                + "      isolation: " + isolation + "\n";
        compute = TestCompute.service(TestCompute.settings(dir.resolve("data"), yaml), dir.resolve("config"));
        fns = new PythonFunctions(compute, dir.resolve("work"));
        catalogue = new FunctionCatalogue(new FunctionGate() {
            @Override
            public boolean may(ComputeRequest.Viewer v, FunctionInfo f) {
                return true;
            }

            @Override
            public void audit(ComputeRequest.Viewer v, String ref, String outcome, long millis) {
            }
        });
        fns.catalogue(catalogue);
        catalogue.add(fns);
        fns.register("mapped-pack", pack, pack.resolve("python"), PackFunctions.of("mapped-pack", pack, manifest));
    }

    /** A raw FLOAT64 row-major matrix file of {@code rows} rows of {@code width} values, cell (r, c) = a value that makes summation order matter. */
    static Path matrix(Path file, int rows, int width) throws IOException {
        try (FileChannel ch = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            ByteBuffer b = ByteBuffer.allocate(width * 8).order(ByteOrder.LITTLE_ENDIAN);
            java.util.SplittableRandom rnd = new java.util.SplittableRandom(42);
            for (int r = 0; r < rows; r++) {
                b.clear();
                for (int c = 0; c < width; c++) {
                    b.putDouble((rnd.nextDouble() - 0.5) * Math.pow(10, rnd.nextInt(8) - 3));
                }
                b.flip();
                while (b.hasRemaining()) {
                    ch.write(b);
                }
            }
        }
        return file;
    }

    @Override
    public void close() {
        compute.close();
    }
}
