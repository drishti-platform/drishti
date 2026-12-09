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
package com.ash.drishtiplatform.framework.server.modules.host;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.framework.module.runtime.HostLibraries;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The host-libraries probe against a real interpreter, through the real supervisor: the version and the installed version of each name come
 * back, a name that is not installed comes back empty, and nothing is installed. The interpreter is named by the system property
 * {@code drishti.test.python} or the environment variable {@code DRISHTI_TEST_PYTHON} (a path to a Python 3 with {@code importlib.metadata});
 * without either the test is skipped, saying so.
 */
@Tag("kernel")
class HostPythonProbeRealPythonTest {

    static final String NOT_INSTALLED = "drishti-no-such-distribution";

    @TempDir
    Path tmp;

    private static Path interpreter() {
        String named = System.getProperty("drishti.test.python", System.getenv("DRISHTI_TEST_PYTHON"));
        assumeTrue(named != null && !named.isBlank(),
                "skipped: no real interpreter named (set -Ddrishti.test.python=<path to python> or DRISHTI_TEST_PYTHON)");
        Path p = Path.of(named.strip());
        assumeTrue(Files.isExecutable(p), "skipped: the interpreter named by drishti.test.python / DRISHTI_TEST_PYTHON is not executable: " + p);
        return p;
    }

    @Test
    void theProbeReadsTheVersionAndTheInstalledLibrariesOfARealInterpreter() throws Exception {
        Path python = interpreter();
        try (Supervisor sup = new Supervisor(tmp.resolve("jobs"), Supervisor.Os.current(), python.toString())) {
            HostPythonProbe runner = new HostPythonProbe(() -> sup, tmp.resolve("probe"), Duration.ofSeconds(60));
            List<String> names = List.of("pip", NOT_INSTALLED);

            HostLibraries.Probe probe = HostLibraries.probe(python.toString(), names, runner);

            assertThat(probe.error()).as("the probe answered").isNull();
            assertThat(probe.version()).matches("\\d+\\.\\d+\\.\\d+");
            assertThat(probe.executable()).isNotBlank();
            assertThat(probe.found()).containsKeys("pip", NOT_INSTALLED);
            assertThat(probe.found().get(NOT_INSTALLED)).as("not installed is the empty text").isEmpty();
            assertThat(HostLibraries.versions(probe, names)).containsEntry(NOT_INSTALLED, "");
            assertThat(tmp.resolve("probe/host-libraries-probe.py")).as("the script ran from the work folder").exists();
        }
    }

    @Test
    void anInterpreterThatIsNotThereIsReportedInWordsNotThrown() throws Exception {
        try (Supervisor sup = new Supervisor(tmp.resolve("jobs"), Supervisor.Os.current(), tmp.resolve("no-such-python").toString())) {
            HostPythonProbe runner = new HostPythonProbe(() -> sup, tmp.resolve("probe"), Duration.ofSeconds(30));
            HostLibraries.Probe probe = HostLibraries.probe("no-such-python", List.of("pip"), runner);
            assertThat(probe.error()).isNotBlank();
            assertThat(probe.version()).isEmpty();
        }
    }
}
