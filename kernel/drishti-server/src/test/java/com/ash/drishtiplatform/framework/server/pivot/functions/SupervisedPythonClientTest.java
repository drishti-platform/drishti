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
package com.ash.drishtiplatform.framework.server.pivot.functions;

import com.ash.drishtiplatform.framework.server.analytics.host.pivot.functions.SupervisedPythonClient;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.bicompute.python.PythonFunctionClient.Spec;
import com.ash.drishtiplatform.framework.compute.worker.Sdk;
import com.ash.drishtiplatform.api.analytics.Batch;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Lane W3: the {@code pivot-fn} pool's workers are the node's one supervisor's workers (no process of the client's own): a function's
 * four steps, a refused import, a call past its time limit (its worker is stopped and the next call starts one), and an interpreter
 * the supervisor cannot run (said in words, nothing starts).
 */
@Tag("kernel")
class SupervisedPythonClientTest {

    private static final String WRET = """
            from drishti_pivot import function, Mergeable

            @function(name="wavg_return", kind=Mergeable, inputs={"r": "float64", "w": "float64"})
            class WeightedReturn:
                def start(self, params):
                    return {"swr": 0.0, "sw": 0.0}
                def add(self, s, batch):
                    r, w = batch.list("r"), batch.list("w")
                    swr = sum(a * b for a, b in zip(r, w) if a is not None and b is not None)
                    sw = sum(b for a, b in zip(r, w) if a is not None and b is not None)
                    return {"swr": s["swr"] + swr, "sw": s["sw"] + sw}
                def merge(self, a, b):
                    return {"swr": a["swr"] + b["swr"], "sw": a["sw"] + b["sw"]}
                def finish(self, s):
                    return None if s["sw"] == 0 else s["swr"] / s["sw"]
            """;

    private static final String SPIN = WRET.replace("def add(self, s, batch):\n", "def add(self, s, batch):\n        while True:\n            pass\n");

    @TempDir
    Path dir;

    private static String python() {
        String p = System.getenv("DRISHTI_PYTHON");
        return p == null || p.isBlank() || !Files.isExecutable(Path.of(p)) ? null : p;
    }

    private static Spec spec(String code, String sha) {
        return new Spec("fn:alice/wavg@1", code, "WeightedReturn", List.of("r", "w"), Map.of(), sha, 1024, false);
    }

    private static Batch batch(double[] r, double[] w) {
        return new Batch(r.length, new Object[] {r, w});
    }

    private SupervisedPythonClient client(Supervisor s, int timeoutSeconds) {
        return new SupervisedPythonClient(s, Sdk.install(dir.resolve("work").resolve("sdk")), dir.resolve("work"), 2, timeoutSeconds, 1024);
    }

    @Test
    void theFourStepsRunInSupervisedWorkersAndAMergeEqualsOnePass() {
        String py = python();
        assumeTrue(py != null, "no interpreter in DRISHTI_PYTHON");
        try (Supervisor s = new Supervisor(dir.resolve("workers"), Supervisor.Os.current(), py); SupervisedPythonClient c = client(s, 30)) {
            Spec f = spec(WRET, "a".repeat(64));
            byte[] one = c.add(f, c.start(f), batch(new double[] {0.1, 0.2, 0.3}, new double[] {1, 3, 2}));
            byte[] a = c.add(f, c.start(f), batch(new double[] {0.1}, new double[] {1}));
            byte[] b = c.add(f, c.start(f), batch(new double[] {0.2, 0.3}, new double[] {3, 2}));
            org.assertj.core.data.Offset<Double> tight = org.assertj.core.data.Offset.offset(1e-12);
            assertThat(c.finish(f, c.merge(f, a, b))).isCloseTo(c.finish(f, one), tight).isCloseTo((0.1 + 0.6 + 0.6) / 6, tight);
            assertThat(s.engines()).as("the pool is the supervisor's").isNotEmpty();
        }
    }

    @Test
    void aRefusedImportIsInvalidInWords() {
        String py = python();
        assumeTrue(py != null, "no interpreter in DRISHTI_PYTHON");
        try (Supervisor s = new Supervisor(dir.resolve("workers"), Supervisor.Os.current(), py); SupervisedPythonClient c = client(s, 30)) {
            Spec f = spec("import subprocess\n" + WRET, "b".repeat(64));
            assertThatThrownBy(() -> c.start(f)).isInstanceOf(DrishtiException.class).hasMessageContaining("may import")
                    .satisfies(e -> assertThat(((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.PIVOT_FUNCTION_INVALID));
        }
    }

    @Test
    void aCallPastItsTimeLimitIsRefusedInWordsAndTheNextCallStartsAWorker() {
        String py = python();
        assumeTrue(py != null, "no interpreter in DRISHTI_PYTHON");
        try (Supervisor s = new Supervisor(dir.resolve("workers"), Supervisor.Os.current(), py); SupervisedPythonClient c = client(s, 2)) {
            Spec spin = spec(SPIN, "c".repeat(64));
            byte[] state = c.start(spin);
            assertThatThrownBy(() -> c.add(spin, state, batch(new double[] {1}, new double[] {1}))).isInstanceOf(DrishtiException.class)
                    .hasMessageContaining("time limit")
                    .satisfies(e -> assertThat(((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.PIVOT_FUNCTION_LIMIT));
            Spec ok = spec(WRET, "d".repeat(64));
            assertThat(c.finish(ok, c.add(ok, c.start(ok), batch(new double[] {2}, new double[] {1})))).isEqualTo(2.0);
        }
    }

    @Test
    void anInterpreterTheSupervisorCannotRunIsSaidInWordsAndNothingStarts() {
        try (Supervisor s = new Supervisor(dir.resolve("workers"), Supervisor.Os.current(), dir.resolve("no-such-python").toString());
                SupervisedPythonClient c = client(s, 5)) {
            Spec f = spec(WRET, "e".repeat(64));
            assertThatThrownBy(() -> c.start(f)).isInstanceOf(DrishtiException.class).hasMessageContaining("drishti.python")
                    .satisfies(e -> assertThat(((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.PIVOT_FUNCTION_OFF));
        }
    }
}
