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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.framework.common.support.PackFunctions;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The catalogue's own cost (gate, audit, typed parameters, input checks) against the same pool called directly: 2,000 calls of
 * {@code compute-demo/path-sum@1} over 1,000 rows on 8 workers. The default is a smoke of 200 calls; the limits are asked for with {@code -Ddrishti.compute.load.calls=2000}: the catalogue's throughput is at
 * least 90% of the direct calls' and its median at most 3 ms above theirs.
 */
@Tag("kernel")
class FunctionCallLoadTest {

    private static final ComputeRequest.Viewer ME = new ComputeRequest.Viewer("me", List.of("admin"), "");
    @TempDir
    Path dir;

    private static void copy(Path from, Path to) throws Exception {
        try (var s = Files.walk(from)) {
            for (Path p : s.toList()) {
                Path t = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) {
                    Files.createDirectories(t);
                } else if (!p.toString().contains("__pycache__")) {
                    Files.copy(p, t);
                }
            }
        }
    }

    private static double[] run(List<Callable<Long>> jobs, int threads) throws Exception {
        ExecutorService ex = Executors.newFixedThreadPool(threads);
        long t0 = System.nanoTime();
        List<Future<Long>> fs = new ArrayList<>();
        for (Callable<Long> j : jobs) {
            fs.add(ex.submit(j));
        }
        long[] lat = new long[jobs.size()];
        for (int i = 0; i < lat.length; i++) {
            lat[i] = fs.get(i).get(300, TimeUnit.SECONDS);
        }
        double secs = (System.nanoTime() - t0) / 1e9;
        ex.shutdown();
        Arrays.sort(lat);
        return new double[] {jobs.size() / secs, lat[lat.length / 2] / 1e6};
    }

    @Test
    void theCatalogueCostsLittleOverTheDirectCall() throws Exception {
        assumeTrue(TestCompute.python() != null, "no Python 3.10+ with pyarrow (DRISHTI_PYTHON)");
        int calls = Integer.getInteger("drishti.compute.load.calls", 200);
        int workers = Integer.getInteger("drishti.compute.load.workers", 8);
        Path repo = Path.of(TestRoots.module()).toAbsolutePath().getParent().getParent();
        Path pack = dir.resolve("compute-demo");
        copy(repo.resolve("examples/packs/compute-demo/python"), pack.resolve("python"));
        Map<String, Object> manifest = new ObjectMapper(new YAMLFactory()).readValue(repo.resolve("examples/packs/compute-demo/pack.yaml").toFile(),
                new TypeReference<Map<String, Object>>() {});
        String yaml = "compute:\n  enabled: true\n  scheduling:\n    max-inflight-per-user: " + workers + "\n    queue: { interactive: " + (calls + 10) + " }\n  pools:\n    functions:\n      engines: ["
                + TestCompute.VECTORS + "]\n      workers: { min: " + workers + ", max: " + workers + " }\n      mode: fork\n";
        try (ComputeService compute = TestCompute.service(TestCompute.settings(dir.resolve("data"), yaml), dir.resolve("config"))) {
            PythonFunctions py = new PythonFunctions(compute, dir.resolve("work"));
            FunctionCatalogue catalogue = new FunctionCatalogue(new FunctionGate() {
                @Override
                public boolean may(ComputeRequest.Viewer v, FunctionInfo f) {
                    return v.user().equals("me");
                }

                @Override
                public void audit(ComputeRequest.Viewer v, String ref, String outcome, long millis) {
                }
            });
            py.catalogue(catalogue);
            catalogue.add(py);
            py.register("compute-demo", pack, pack.resolve("python"), PackFunctions.of("compute-demo", pack, manifest));
            assertThat(catalogue.list().get(0).state()).as(String.valueOf(catalogue.list().get(0).reason())).isEqualTo(FunctionInfo.State.AVAILABLE);
            double[] v = new double[1000];
            for (int i = 0; i < v.length; i++) {
                v[i] = (i % 97 - 40) * 0.25;
            }
            ArrowTable in = ArrowTable.builder().doubles("PNL", v).build();
            Callable<Long> viaCatalogue = () -> {
                long t = System.nanoTime();
                try (FunctionResult r = catalogue.call(new FunctionCall("compute-demo/path-sum@1", Map.of("values", in), Map.of(), ME, null))) {
                    assertThat(r.tables().get("result").rows()).isEqualTo(1);
                }
                return System.nanoTime() - t;
            };
            Callable<Long> direct = () -> {
                long t = System.nanoTime();
                compute.run(ComputeRequest.on("fn-compute-demo-functions", "function", "me").engine(PythonFunctions.ENGINE).param("function", "compute-demo/path-sum@1")
                        .param("args", Map.of()).input("values", in).build());
                return System.nanoTime() - t;
            };
            run(java.util.Collections.nCopies(workers * 4, viaCatalogue), workers);          // warm-up: every worker has served
            double[] d = run(java.util.Collections.nCopies(calls, direct), workers);
            double[] c = run(java.util.Collections.nCopies(calls, viaCatalogue), workers);
            System.out.printf("function-call-load: direct %.0f calls/s p50 %.2f ms; catalogue %.0f calls/s p50 %.2f ms%n", d[0], d[1], c[0], c[1]);
            if (calls < 2000) {
                return;                                                          // the default is a smoke of the path; the limits are asked for with -Ddrishti.compute.load.calls=2000
            }
            assertThat(c[0]).as("catalogue throughput against direct").isGreaterThanOrEqualTo(d[0] * 0.9);
            assertThat(c[1]).as("catalogue p50 against direct").isLessThanOrEqualTo(d[1] + 3.0);
        }
    }
}
