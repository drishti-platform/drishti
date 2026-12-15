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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.engine.EngineException;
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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Retry of a pure function after a crash, and the switch-off after three failures in a row, with real workers (DRISHTI_PYTHON). */
@Tag("kernel")
class PythonFunctionsRunRulesTest {

    private static final ComputeRequest.Viewer ME = new ComputeRequest.Viewer("me", List.of("admin"), "");
    private static final String FAULTS = """
            import os
            import time

            import pyarrow as pa

            from drishti_engine_python import function


            def _answer():
                return pa.table({"SUM": pa.array([1.0], pa.float64()), "WORST": pa.array([0.0], pa.float64())})


            def _once(ctx, key):
                # the sandbox lets a function write only its own scratch folder, so the first-attempt flag is the host's: a counter it answers
                if key and ctx.call("probe/attempt@1", key=key) == 0:
                    os._exit(3)


            @function(name="crash-pure", version=1, pure=True)
            def crash_pure(ctx, values, key=""):
                _once(ctx, key)
                return _answer()


            @function(name="crash-impure", version=1)
            def crash_impure(ctx, values, key=""):
                _once(ctx, key)
                return _answer()


            @function(name="hog-small", version=1)
            def hog_small(ctx, values):
                b = bytearray(300 << 20)
                for i in range(0, len(b), 4096):
                    b[i] = 1
                time.sleep(3)                      # the worker's parent reads the resident memory every 250 ms: it holds long enough to be seen
                return _answer()


            @function(name="hog", version=1)
            def hog(ctx, values):
                b = bytearray(3 << 30)
                for i in range(0, len(b), 4096):
                    b[i] = 1
                return _answer()
            """;

    @TempDir
    Path dir;
    private ComputeService compute;
    private PythonFunctions fns;
    private FunctionCatalogue catalogue;
    private final List<String> audit = Collections.synchronizedList(new ArrayList<>());

    @BeforeEach
    void up() throws Exception {
        assertThat(TestCompute.python()).as("DRISHTI_PYTHON names a Python 3.10+ with pyarrow").isNotNull();
        Path repo = Path.of(TestRoots.module()).toAbsolutePath().getParent().getParent();
        Path pack = dir.resolve("compute-demo");
        copy(repo.resolve("examples/packs/compute-demo/python"), pack.resolve("python"));
        Files.writeString(pack.resolve("python/compute_demo_fns/faults.py"), FAULTS);
        Map<String, Object> manifest = new ObjectMapper(new YAMLFactory()).readValue(repo.resolve("examples/packs/compute-demo/pack.yaml").toFile(),
                new TypeReference<Map<String, Object>>() {});
        @SuppressWarnings("unchecked")
        Map<String, Object> py = new LinkedHashMap<>((Map<String, Object>) manifest.get("python"));
        @SuppressWarnings("unchecked")
        List<Object> functions = new ArrayList<>((List<Object>) py.get("functions"));
        functions.add(fault("crash-pure", true, "128MB"));
        functions.add(fault("crash-impure", false, "128MB"));
        functions.add(fault("hog", false, "1GB"));
        functions.add(fault("hog-small", false, "128MB"));
        py.put("functions", functions);
        manifest.put("python", py);
        String yaml = "compute:\n  enabled: true\n  pools:\n    functions:\n      engines: [" + TestCompute.VECTORS + "]\n      workers: { min: 1, max: 2 }\n      memory: 1GB\n      mode: fork\n";
        compute = TestCompute.service(TestCompute.settings(dir.resolve("data"), yaml), dir.resolve("config"));
        fns = new PythonFunctions(compute, dir.resolve("work"));
        catalogue = new FunctionCatalogue(new FunctionGate() {
            @Override
            public boolean may(ComputeRequest.Viewer v, FunctionInfo f) {
                return true;
            }

            @Override
            public void audit(ComputeRequest.Viewer v, String ref, String outcome, long millis) {
                audit.add(ref + " " + outcome);
            }
        });
        fns.catalogue(catalogue);
        catalogue.add(fns);
        catalogue.add(new Probe());
        fns.register("compute-demo", pack, pack.resolve("python"), PackFunctions.of("compute-demo", pack, manifest));
    }

    /** The host's side of the first-attempt flag: answers 0 the first time it is asked a key, 1 the second, and so on. */
    private static final class Probe implements FunctionSource {
        private final Map<String, Integer> asked = new java.util.concurrent.ConcurrentHashMap<>();

        @Override
        public String kind() {
            return "engine";
        }

        @Override
        public List<FunctionInfo> list() {
            return List.of(new FunctionInfo("probe/attempt@1", "probe", "attempt", "attempt", Map.of(), Map.of(), null, "scalar", false, false,
                    FunctionInfo.State.AVAILABLE, null));
        }

        @Override
        public FunctionResult call(FunctionCall c) {
            return FunctionResult.ofValue(asked.merge(String.valueOf(c.params().get("key")), 1, Integer::sum) - 1);
        }
    }

    private static Map<String, Object> fault(String name, boolean pure, String memory) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("name", name);
        f.put("version", 1);
        f.put("entry", "compute_demo_fns.faults:" + name.replace('-', '_'));
        f.put("title", name);
        f.put("kind", "table");
        f.put("pure", pure);
        f.put("pool", "functions");
        f.put("timeout", "30s");
        f.put("memory", memory);
        f.put("inputs", Map.of("values", Map.of("columns", Map.of("PNL", "float64"), "rows", 100)));
        f.put("params", name.startsWith("crash") ? Map.of("key", Map.of("type", "utf8", "default", "")) : Map.of());
        f.put("output", Map.of("columns", Map.of("SUM", "float64", "WORST", "float64")));
        return f;
    }

    @AfterEach
    void down() {
        if (compute != null) {
            compute.close();
        }
    }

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

    private FunctionResult call(String ref, String key) throws EngineException {
        Map<String, Object> params = key == null ? Map.of() : Map.of("key", key);
        return catalogue.call(new FunctionCall(ref, Map.of("values", ArrowTable.builder().doubles("PNL", 1, 2, 3).build()), params, ME, null));
    }

    @Test
    void aPureFunctionThatCrashedIsRunOnceMoreAndAnswers() throws Exception {
        String marker = "pure";
        try (FunctionResult r = call("compute-demo/crash-pure@1", marker)) {
            assertThat(r.tables().get("result").rows()).isEqualTo(1);
        }
        assertThat(audit).contains("compute-demo/crash-pure@1 ok retried");
        FunctionStats.Row row = catalogue.stats().row("compute-demo/crash-pure@1");
        assertThat(row.calls()).isEqualTo(1);
        assertThat(row.retries()).isEqualTo(1);
        assertThat(row.failures()).isZero();
    }

    @Test
    void aFunctionThatIsNotPureIsNotRetried() throws Exception {
        String marker = "impure";
        assertThatThrownBy(() -> call("compute-demo/crash-impure@1", marker)).isInstanceOf(EngineException.class)
                .extracting(e -> ((EngineException) e).code()).isEqualTo("ENG-7001");
        assertThat(audit).contains("compute-demo/crash-impure@1 failed ENG-7001");
        assertThat(catalogue.stats().row("compute-demo/crash-impure@1").retries()).isZero();
        try (FunctionResult r = call("compute-demo/crash-impure@1", marker)) {            // the host's counter has moved on: the same call answers
            assertThat(r.tables().get("result").rows()).isEqualTo(1);
        }
    }

    @Test
    void threeLimitFailuresInARowSwitchTheFunctionOffUntilClearedAndAFourthStartsNoWorker() throws Exception {
        String ref = "compute-demo/hog@1";
        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> call(ref, null)).isInstanceOf(EngineException.class).extracting(e -> ((EngineException) e).code()).isEqualTo("PYT-2072");
        }
        FunctionInfo info = catalogue.info(ref).orElseThrow();
        assertThat(info.state()).isEqualTo(FunctionInfo.State.OFF);
        assertThat(info.reason()).startsWith("switched off after 3 failures in a row (last: limit ").contains("an administrator switches it on again (Admin → Compute → Functions)");
        long served = served();
        assertThatThrownBy(() -> call(ref, null)).isInstanceOf(EngineException.class).hasMessageContaining(ref + " is off: switched off after 3")
                .extracting(e -> ((EngineException) e).code()).isEqualTo("ENG-3006");
        assertThat(served()).as("no worker was asked").isEqualTo(served);
        assertThat(catalogue.clear(ref)).isTrue();
        assertThat(catalogue.clear(ref)).isFalse();
        assertThat(catalogue.info(ref).orElseThrow().state()).isEqualTo(FunctionInfo.State.AVAILABLE);
    }

    @Test
    void aFunctionsOwnMemoryIsTheLimitOfItsCallBelowThePoolsGigabyte() throws Exception {
        assertThatThrownBy(() -> call("compute-demo/hog-small@1", null)).isInstanceOf(EngineException.class)
                .hasMessageContaining("limit of 128 MB").extracting(e -> ((EngineException) e).code()).isEqualTo("PYT-2072");
    }

    private long served() {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> pools = (List<Map<String, Object>>) compute.overview().get("pools");
        return pools.stream().filter(p -> "fn-compute-demo-functions".equals(p.get("name"))).mapToLong(p -> ((Number) p.get("served")).longValue()).sum();
    }
}
