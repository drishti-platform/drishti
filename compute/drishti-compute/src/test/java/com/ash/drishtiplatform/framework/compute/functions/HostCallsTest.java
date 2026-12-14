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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.framework.common.support.PackFunctions;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A Python function calling a Java function of the catalogue with ctx.call, as the person the outer call runs for. */
@Tag("kernel")
class HostCallsTest {

    private static final ComputeRequest.Viewer ME = new ComputeRequest.Viewer("me", List.of("admin"), "");
    @TempDir
    Path dir;
    private ComputeService compute;
    private final List<String> audit = Collections.synchronizedList(new ArrayList<>());

    private static final class Java implements FunctionSource {
        @Override
        public String kind() {
            return "engine";
        }

        @Override
        public List<FunctionInfo> list() {
            return List.of(new FunctionInfo("j/double@1", "j", "t", "d", Map.of(), Map.of("n", "int64"), null, "double", false, true, FunctionInfo.State.AVAILABLE, null));
        }

        @Override
        public FunctionResult call(FunctionCall c) {
            return FunctionResult.ofValue(((Number) c.params().get("n")).longValue() * 2);
        }
    }

    @AfterEach
    void down() {
        if (compute != null) {
            compute.close();
        }
    }

    private FunctionCatalogue start(String body) throws Exception {
        assumeTrue(TestCompute.python() != null, "no Python 3.10+ with pyarrow (DRISHTI_PYTHON)");
        Path pack = dir.resolve("hc");
        Files.createDirectories(pack.resolve("python/hc_fns"));
        Files.writeString(pack.resolve("python/hc_fns/__init__.py"), "");
        Files.writeString(pack.resolve("python/hc_fns/calls.py"), "import pyarrow as pa\nfrom drishti_engine_python import function\n\n\n@function(name=\"caller\", version=1)\n"
                + "def caller(ctx):\n" + body + "\n");
        Map<String, Object> manifest = Map.of("python", Map.of("functions", List.of(Map.of("name", "caller", "version", 1, "entry", "hc_fns.calls:caller", "title", "Caller",
                "kind", "table", "pool", "functions", "people", "true".equals("true"), "output", Map.of("columns", Map.of("V", "int64"))))));
        String yaml = "compute:\n  enabled: true\n  pools:\n    functions:\n      engines: [" + TestCompute.VECTORS + "]\n      workers: { min: 1, max: 1 }\n      mode: fork\n";
        compute = TestCompute.service(TestCompute.settings(dir.resolve("data"), yaml), dir.resolve("config"));
        PythonFunctions py = new PythonFunctions(compute, dir.resolve("work"));
        FunctionCatalogue c = new FunctionCatalogue(new FunctionGate() {
            @Override
            public boolean may(ComputeRequest.Viewer v, FunctionInfo f) {
                return true;
            }

            @Override
            public void audit(ComputeRequest.Viewer v, String ref, String outcome, long millis) {
                audit.add(v.user() + " " + ref + " " + outcome);
            }
        });
        py.catalogue(c);
        c.add(py);
        c.add(new Java());
        py.register("hc", pack, pack.resolve("python"), PackFunctions.of("hc", pack, manifest));
        return c;
    }

    private static FunctionCall call(String ref) {
        return new FunctionCall(ref, Map.of(), Map.of(), ME, null);
    }

    @Test
    void aPythonFunctionGetsTheJavaAnswerAsThePersonWhoCalled() throws Exception {
        FunctionCatalogue c = start("    v = ctx.call('j/double@1', n=21)\n    return pa.table({'V': pa.array([v], pa.int64())})");
        assertThat(c.list().stream().filter(f -> f.ref().equals("hc/caller@1")).findFirst().orElseThrow().state()).isEqualTo(FunctionInfo.State.AVAILABLE);
        try (FunctionResult r = c.call(call("hc/caller@1"))) {
            assertThat(((Number) r.tables().get("result").value("V", 0)).longValue()).isEqualTo(42);
        }
        assertThat(audit).anyMatch(s -> s.startsWith("me j/double@1 ok"));
        assertThat(audit).anyMatch(s -> s.startsWith("me hc/caller@1 ok"));
    }

    @Test
    void ctxCallToAPythonFunctionIsRefused() throws Exception {
        FunctionCatalogue c = start("    ctx.call('hc/caller@1')\n    return pa.table({'V': pa.array([1], pa.int64())})");
        assertThatThrownBy(() -> c.call(call("hc/caller@1"))).isInstanceOf(EngineException.class).hasMessageContaining("ctx.call reaches Java functions only");
    }
}
