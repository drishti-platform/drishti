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
package com.ash.drishtiplatform.framework.common.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("kernel")
class PythonSettingTest {

    private static String r(String own, Map<String, String> props, Map<String, String> env) {
        return PythonSetting.resolve(own, props::get, env::get);
    }

    @Test
    void theEnvironmentVariableBeatsTheOwnSettingWhichBeatsTheSharedOne() {
        Map<String, String> props = Map.of("drishti.python", "/shared/python");
        assertThat(r("/own/python", props, Map.of("DRISHTI_PYTHON", "/env/python"))).isEqualTo("/env/python");
        assertThat(r("/own/python", props, Map.of())).isEqualTo("/own/python");
        assertThat(r("  ", props, Map.of())).isEqualTo("/shared/python");
        assertThat(r(null, props, Map.of("DRISHTI_PYTHON", " "))).isEqualTo("/shared/python");
    }

    @Test
    void nothingConfiguredIsEmptyForTheCallersOwnLastResort() {
        assertThat(r("", Map.of(), Map.of())).isEmpty();
        assertThat(PythonSetting.resolve(null, null, null)).isEmpty();
    }

    @Test
    void theLastResortIsThePathsPythonByItsNameOnThisOperatingSystem() throws Exception {
        assertThat(PythonSetting.orDefault(" /opt/py/bin/python3 ")).isEqualTo("/opt/py/bin/python3");
        boolean windows = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows");
        String fallback = PythonSetting.orDefault(null);
        assertThat(fallback).isEqualTo(windows ? "python" : "python3").isEqualTo(PythonSetting.orDefault(" "));
        // the name is one this machine starts (CI and every developer machine has the PATH's Python)
        Process p = new ProcessBuilder(fallback, "-c", "print(1)").redirectErrorStream(true).start();
        assertThat(new String(p.getInputStream().readAllBytes()).strip()).isEqualTo("1");
        assertThat(p.waitFor()).isZero();
    }

    @Test
    void theFloorIsOneConstantAndAScriptsOrWindowsAppsPathIsRefusedInWords() {
        assertThat(PythonSetting.FLOOR).isEqualTo("3.10");
        assertThat(PythonSetting.refusal("C:\\Users\\ann\\AppData\\Local\\Microsoft\\WindowsApps\\python.exe")).contains("WindowsApps", "Store",
                PythonSetting.FLOOR);
        assertThat(PythonSetting.refusal("C:\\Python313\\Scripts\\python.exe")).contains("Scripts", "not a Python", PythonSetting.FLOOR);
        assertThat(PythonSetting.refusal("/home/a/venv/scripts/python")).as("any case").contains("Scripts");
        assertThat(PythonSetting.refusal("/opt/py/bin/python3")).isNull();
        assertThat(PythonSetting.refusal("python3")).as("a bare name is the PATH's").isNull();
        assertThat(PythonSetting.refusal("/opt/Scripts")).as("the file's own name is not a folder").isNull();
        assertThat(PythonSetting.refusal(" ")).isNull();
        assertThat(PythonSetting.refusal(null)).isNull();
    }

    @Test
    void theNodesInterpreterFallsBackToThePathsPythonWhenNothingIsSet() {
        boolean windows = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).startsWith("windows");
        assertThat(PythonSetting.interpreter(k -> null, k -> null)).isEqualTo(windows ? "python" : "python3");
        assertThat(PythonSetting.interpreter(k -> " ", k -> "")).isEqualTo(windows ? "python" : "python3");
        assertThat(PythonSetting.interpreter(k -> "/set/python3", k -> null)).isEqualTo("/set/python3");
        assertThat(PythonSetting.interpreter(k -> "/set/python3", k -> "/env/python3")).isEqualTo("/env/python3");
    }
}
