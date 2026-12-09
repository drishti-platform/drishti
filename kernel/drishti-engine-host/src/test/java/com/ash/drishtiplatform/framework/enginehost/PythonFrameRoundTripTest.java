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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.testkit.ChildJvm;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * G-D1, the proof (i9c gate, cross-release finding): a 20-column frame makes the whole round trip on the HOSTED python engine at -Xmx1024m.
 * The child JVM ({@link PythonFrameChild}, heap fixed at 1024 MB here, never more) hosts the packaged {@code engines-python} JAR on the
 * real worker supervisor with table files on a 256 MB direct-memory budget, and asks a transform over a 20-column frame twice at once: each
 * call reserves 65,536 x 20 x 64 = 80 MB of direct memory (a heap slice of the engines pool at 1024 MB could never hold it), the frame goes to
 * the worker as an Arrow file, the transform comes back as a table file and is read, the instance's heap slice holds none of it and
 * the budget and the allocator are empty after. Needs the built drishti-platform-engines ({@code engines.python.jar}) and an interpreter with pyarrow and
 * pandas ({@code DRISHTI_PYTHON}); without either the test fails in words (a lane that proved nothing is never green).
 */
@Tag("kernel")
class PythonFrameRoundTripTest {

    static final int ROWS = 5_000;

    @Test
    void aTwentyColumnFrameRoundTripsOnTheHostedPythonEngineAt1024m(@TempDir Path root) throws Exception {
        Path jar = Path.of(System.getProperty("engines.python.jar", ""));
        assertThat(jar).as("the packaged python engine JAR (build drishti-platform-engines; -Dengines.python.jar)").isRegularFile();
        String python = System.getenv("DRISHTI_PYTHON");
        assertThat(python).as("DRISHTI_PYTHON: an absolute interpreter with pyarrow and pandas").isNotBlank();
        Path site = Path.of(System.getProperty("python.engine.file", ""));
        assertThat(site).as("config/engines/python.yaml of this checkout").isRegularFile();
        ProcessBuilder pb = ChildJvm.of(List.of("-Xmx1024m", "--add-opens=java.base/java.nio=ALL-UNNAMED", "-XX:+ExitOnOutOfMemoryError"), PythonFrameChild.class.getName(),
                jar.toString(), python, root.toString(), site.toString(), Integer.toString(ROWS));
        pb.redirectErrorStream(true);
        Process p = pb.start();
        Map<String, String> r = new LinkedHashMap<>();
        StringBuilder all = new StringBuilder();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                all.append(line).append('\n');
                if (line.startsWith("RESULT ")) {
                    String[] f = line.substring(7).split(" ", 2);
                    r.put(f[0], f.length > 1 ? f[1] : "");
                }
            }
        }
        assertThat(p.waitFor(300, TimeUnit.SECONDS)).as("the child ended").isTrue();
        String log = all.toString();
        assertThat(r.get("heapMb")).as(log).isEqualTo("1024");
        assertThat(r.get("state")).as(log).isEqualTo("RUNNING");
        for (int i = 0; i < 2; i++) {
            assertThat(r.get("status" + i)).as("ask " + i + ": " + log).isEqualTo("COMPLETE");
            assertThat(r.get("words" + i)).as("what the engine answered: " + log).contains("tables [transform]");
            assertThat(r.get("rows" + i)).as("the transform's rows, read back from the worker's table file").isEqualTo(Integer.toString(ROWS));
            // the last row: c_k = (ROWS-1) + k, total = sum over 20 columns = 20 x (ROWS-1) + 190
            long total = 20L * (ROWS - 1) + 190;
            assertThat(r.get("last" + i)).as(log).contains("\"total\":" + total + ".0");
        }
        assertThat(r.get("tableFilesHeld")).as("the direct budget is empty after").isEqualTo("0");
        assertThat(Long.parseLong(r.get("heapSliceUsed"))).as("the instance's heap slice holds its own small session state, nothing of the 80 MB calls").isLessThan(1L << 20);
        assertThat(r.get("arrowHeld")).as("no Arrow buffer left under the parent").isEqualTo("0");
        assertThat(p.exitValue()).as(log).isZero();
    }
}
