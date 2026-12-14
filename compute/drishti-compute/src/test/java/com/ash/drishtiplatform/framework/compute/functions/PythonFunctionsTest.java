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
import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The Python source of the function catalogue over the demo pack, with real workers (needs an interpreter with pyarrow). */
@Tag("kernel")
class PythonFunctionsTest {

    private static final ComputeRequest.Viewer ME = new ComputeRequest.Viewer("me", List.of("admin"), "");
    @TempDir
    Path dir;
    private ComputeService compute;
    private PythonFunctions fns;
    private FunctionCatalogue catalogue;
    private Path pack;
    private Map<String, Object> manifest;

    @BeforeEach
    void up() throws Exception {
        assumeTrue(TestCompute.python() != null, "no Python 3.10+ with pyarrow (DRISHTI_PYTHON)");
        Path repo = Path.of(TestRoots.module()).toAbsolutePath().getParent().getParent();
        pack = dir.resolve("compute-demo");
        copy(repo.resolve("examples/packs/compute-demo/python"), pack.resolve("python"));
        manifest = new ObjectMapper(new YAMLFactory()).readValue(repo.resolve("examples/packs/compute-demo/pack.yaml").toFile(), new TypeReference<Map<String, Object>>() {});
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

    private void start(boolean enabled) {
        String yaml = "compute:\n  enabled: " + enabled + "\n  pools:\n    functions:\n      engines: [" + TestCompute.VECTORS + "]\n      workers: { min: 1, max: 2 }\n      mode: fork\n";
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
        fns.register("compute-demo", pack, pack.resolve("python"), PackFunctions.of("compute-demo", pack, manifest));
    }

    @AfterEach
    void down() {
        if (compute != null) {
            compute.close();
        }
    }

    private static ArrowTable pnl(int n) {
        double[] v = new double[n];
        for (int i = 0; i < n; i++) {
            v[i] = (i % 97 - 40) * 0.25;
        }
        return ArrowTable.builder().doubles("PNL", v).build();
    }

    private FunctionCall call(String ref, ArrowTable t) {
        return new FunctionCall(ref, Map.of("values", t), Map.of(), ME, null);
    }

    @Test
    void computeOffListsEveryFunctionOffInWords() {
        start(false);
        FunctionInfo f = catalogue.list().get(0);
        assertThat(f.ref()).isEqualTo("compute-demo/path-sum@1");
        assertThat(f.state()).isEqualTo(FunctionInfo.State.OFF);
        assertThat(f.reason()).contains("compute is off");
        assertThatThrownBy(() -> catalogue.call(call(f.ref(), pnl(3)))).isInstanceOf(EngineException.class).hasMessageContaining("compute is off");
    }

    @Test
    void theDemoFunctionRunsAndEqualsTheSumOfTheSameRows() throws Exception {
        start(true);
        FunctionInfo f = catalogue.list().get(0);
        assertThat(f.state()).as(String.valueOf(f.reason())).isEqualTo(FunctionInfo.State.AVAILABLE);
        assertThat(compute.hasPool("fn-compute-demo-functions")).isTrue();
        double sum = 0;
        double worst = Double.MAX_VALUE;
        ArrowTable in = pnl(10_000);
        for (double d : in.doubles("PNL")) {
            sum += d;
            worst = Math.min(worst, d);
        }
        try (FunctionResult r = catalogue.call(call(f.ref(), in))) {
            var t = r.tables().get("result");
            assertThat(t.rows()).isEqualTo(1);
            assertThat(((Number) t.value("SUM", 0)).doubleValue()).isEqualTo(sum);       // quarter steps: exact in float64, so the order of the sum cannot matter
            assertThat(((Number) t.value("WORST", 0)).doubleValue()).isEqualTo(worst);
        }
    }

    @Test
    void moreRowsThanTheInputTakesIsALimit() {
        start(true);
        assertThatThrownBy(() -> catalogue.call(call("compute-demo/path-sum@1", pnl(50_001)))).isInstanceOf(EngineException.class)
                .extracting(e -> ((EngineException) e).code()).isEqualTo("ENG-7008");
    }

    @Test
    void aWrongColumnTypeIsRefusedWithTheColumnNamed() {
        start(true);
        ArrowTable bad = ArrowTable.builder().strings("PNL", "a", "b").build();
        assertThatThrownBy(() -> catalogue.call(call("compute-demo/path-sum@1", bad))).isInstanceOf(EngineException.class).hasMessageContaining("PNL")
                .extracting(e -> ((EngineException) e).code()).isEqualTo("PYT-4003");
    }

    @Test
    void aMissingPackageIsOffWithThePipCommand() {
        start(true);
        Map<String, Object> m = new java.util.LinkedHashMap<>(manifest);
        @SuppressWarnings("unchecked")
        Map<String, Object> py = new java.util.LinkedHashMap<>((Map<String, Object>) manifest.get("python"));
        List<Object> req = new ArrayList<>();
        req.add(Map.of("name", "nonexistent-dist", "range", ">=1"));
        py.put("requires", req);
        m.put("python", py);
        fns.register("compute-demo", pack, pack.resolve("python"), PackFunctions.of("compute-demo", pack, m));
        FunctionInfo f = catalogue.list().get(0);
        assertThat(f.state()).isEqualTo(FunctionInfo.State.OFF);
        assertThat(f.reason()).contains("nonexistent-dist").contains("--no-index --find-links");
    }

    @Test
    void unregisterRemovesThePool() {
        start(true);
        assertThat(compute.hasPool("fn-compute-demo-functions")).isTrue();
        fns.unregister("compute-demo");
        assertThat(compute.hasPool("fn-compute-demo-functions")).isFalse();
        assertThat(catalogue.list()).isEmpty();
    }
}
