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
package com.ash.drishtiplatform.framework.compute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The answer key of the Python fold (W3): each kind of caller of the pools asks a fixed request and what comes back (rows, tables' rows, the words
 * and the code of a refusal) is compared with {@code fold-answers.json}, recorded on the code before the pools moved onto the node's supervisor
 * ({@code -Dfold.record=true} rewrites it). Whatever a caller sees (the words included) stays identical; what may change (worker ids, pids,
 * milliseconds) is not in the key.
 */
@Tag("kernel")
class FoldAnswerKeyTest {

    private static final ObjectMapper JSON = new ObjectMapper().enable(com.fasterxml.jackson.databind.SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS);

    @TempDir
    Path dir;

    private static String root = "";

    private static Object outcome(Supplier<ComputeResult> run) {
        try {
            ComputeResult r = run.get();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("rows", r.rows());
            Map<String, Object> tables = new LinkedHashMap<>();
            r.tables().forEach((k, v) -> tables.put(k, v.toRows()));
            m.put("tables", tables);
            Map<String, Object> meta = new LinkedHashMap<>(r.meta());
            meta.remove("workerMs");                         // a time, not an answer
            m.put("meta", meta);
            return m;
        } catch (ComputeException e) {
            return Map.of("code", e.code().label(), "words", String.valueOf(e.getMessage()).replace(root, "<tmp>"));
        }
    }

    @Test
    void everyKindOfCallerSeesTheAnswersItAlwaysDid() throws Exception {
        assumeTrue(TestCompute.python() != null, "no Python 3.10+ interpreter to run workers");
        assumeTrue(!TestCompute.WINDOWS, "fork mode: Linux and macOS");
        ComputeSettings settings = TestCompute.settings(dir, TestCompute.onePool("p", 0, 2, "fork", "      timeout: 20s\n"));
        root = dir.toString();
        Map<String, Object> got = new LinkedHashMap<>();
        try (ComputeService c = TestCompute.service(settings, dir)) {
            ArrowTable t = ArrowTable.builder().doubles("X", new double[] {1.5, 2.5, 4.0, 8.0}).longs("K", new long[] {1, 2, 3, 4}).build();
            got.put("sum (the admin test, a reactive entry)", outcome(() -> c.run(ComputeRequest.on("p", "sum", "asha").engine(TestCompute.VECTORS).input("values", t).build())));
            got.put("rows (a module's engine)", outcome(() -> c.run(ComputeRequest.on("p", "rows", "asha").engine(TestCompute.FAULTS).param("n", 4).build())));
            got.put("refused in words", outcome(() -> c.run(ComputeRequest.on("p", "refuse", "asha").engine(TestCompute.FAULTS).build())));
            got.put("failed (details only in the log)", outcome(() -> c.run(ComputeRequest.on("p", "boom", "asha").id("req-boom").engine(TestCompute.FAULTS).build())));
            got.put("a kind the engine does not compute", outcome(() -> c.run(ComputeRequest.on("p", "nope", "asha").engine(TestCompute.FAULTS).build())));
            got.put("an engine the pool does not load", outcome(() -> c.run(ComputeRequest.on("p", "rows", "asha").engine("no.such:Engine").build())));
            got.put("a crash", outcome(() -> c.run(ComputeRequest.on("p", "crash", "asha").engine(TestCompute.FAULTS).build())));
            got.put("a loop past its budget", outcome(() -> c.run(ComputeRequest.on("p", "loop", "asha").engine(TestCompute.FAULTS).timeout(Duration.ofMillis(1500)).build())));
            got.put("the sandbox refuses the network", outcome(() -> c.run(ComputeRequest.on("p", "socket", "asha").engine(TestCompute.FAULTS).build())));
            got.put("the sandbox refuses a write outside", outcome(() -> c.run(ComputeRequest.on("p", "write-outside", "asha").engine(TestCompute.FAULTS)
                    .param("path", dir.resolve("escaped.txt").toString()).build())));
            got.put("a fan-out gathers its chunks in order", outcome(() -> {
                ArrowTable big = ArrowTable.builder().doubles("X", new double[] {1, 2, 3, 4, 5, 6}).longs("K", new long[] {1, 2, 3, 4, 5, 6}).build();
                return c.fanOut(ComputeRequest.on("p", "sum", "asha").engine(TestCompute.VECTORS).input("values", big).build(), "values", 2, null)
                        .await(Duration.ofSeconds(30));
            }));
            List<Object> progress = new ArrayList<>();
            ComputeHandle h = c.submit(ComputeRequest.on("p", "progress", "asha").engine(TestCompute.FAULTS).build(), (id, data) -> progress.add(data.get("done")));
            h.await(Duration.ofSeconds(30));
            got.put("progress reports reach only the asker", progress.isEmpty() ? "none" : "some");
        }
        assertThat(TestCompute.scratchLeft(settings)).as("no request folder is left").isEmpty();
        Path key = Path.of(TestRoots.module(), "src", "test", "resources", "fold-answers.json");
        String now = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(got);
        if (Boolean.getBoolean("fold.record")) {
            Files.writeString(key, now + "\n");
            return;
        }
        assertThat(JSON.readTree(now)).isEqualTo(JSON.readTree(Files.readString(key)));
    }
}
