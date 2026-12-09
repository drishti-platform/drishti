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
package com.ash.drishtiplatform.framework.server.enginehost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Lane H0: the node's one worker supervisor bean: made over {@code <data>/engines/workers} with the interpreter {@code PythonSetting}
 * resolves, offering Python when there is one and saying why when there is not, closed by the container, and shown in the health's
 * {@code workers} row.
 */
@Tag("kernel")
class WorkerSupervisorBeanTest {

    private static StandardEnvironment env(Path data, String python) {
        StandardEnvironment e = new StandardEnvironment();
        e.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);      // the machine's DRISHTI_PYTHON is no setting of the test
        Map<String, Object> m = new java.util.HashMap<>();
        m.put("drishti.data.dir", data.toString());
        if (python != null) {
            m.put("drishti.python", python);
        }
        e.getPropertySources().addFirst(new MapPropertySource("test", m));
        return e;
    }

    @Test
    void theBeanIsClosedByTheContainerAndTheHostIsGivenIt() throws Exception {
        Method m = EngineHostConfiguration.class.getMethod("workerSupervisor", org.springframework.core.env.ConfigurableEnvironment.class);
        assertThat(m.getAnnotation(Bean.class).destroyMethod()).isEqualTo("close");
        assertThat(m.getReturnType()).isEqualTo(Supervisor.class);
    }

    @Test
    void withAnInterpreterItOffersPythonAndWithNoneItSaysWhy(@TempDir Path data) throws Exception {
        String py = System.getenv("DRISHTI_PYTHON");
        assumeTrue(py != null && Files.isExecutable(Path.of(py)), "no interpreter in DRISHTI_PYTHON");
        try (Supervisor with = EngineHostConfiguration.supervisor(env(data, null), k -> k.equals("DRISHTI_PYTHON") ? py : null)) {
            assertThat(with.offers()).contains("python");
            assertThat(EngineHostConfiguration.workersRow(with)).containsEntry("python", py).containsKeys("offers", "ramBytes", "engines");
        }
    }

    @Test
    void anInterpreterThatIsMissingOrUnderWindowsAppsOffersNoPythonAndStartsAllTheSame(@TempDir Path data) {
        String missing = data.resolve("no-such-python").toString();
        try (Supervisor s = EngineHostConfiguration.supervisor(env(data, missing), k -> null)) {
            assertThat(s.offers()).doesNotContain("python");
            assertThat(s.pythonVerdict()).isNotBlank();
            assertThat(s.sweep()).as("nothing recorded: nothing swept").isZero();
        }
        String store = "C:\\Users\\a\\AppData\\Local\\Microsoft\\WindowsApps\\python.exe";
        try (Supervisor s = EngineHostConfiguration.supervisor(env(data, store), k -> null)) {
            assertThat(s.pythonVerdict()).isNotBlank();       // the supervisor refuses it in its words (PythonSetting says the Store words in the log)
            assertThat(s.offers()).doesNotContain("python");
        }
        try (Supervisor s = EngineHostConfiguration.supervisor(env(data, null), k -> null)) {
            boolean windows = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows");
            assertThat(s.python()).as("none configured: the PATH's Python").isEqualTo(windows ? "python" : "python3");
            assertThat(s.offers()).contains("python");
        }
    }
}
