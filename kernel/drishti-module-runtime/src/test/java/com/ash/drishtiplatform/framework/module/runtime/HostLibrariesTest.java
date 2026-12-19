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
package com.ash.drishtiplatform.framework.module.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The {@code PY} check of {@code python.host-requires}: conditions, the refusal's words with the pip command (printed, never run), the probe's reading. */
@Tag("kernel")
class HostLibrariesTest {

    private static PythonPart part(Map<String, String> host) {
        return new PythonPart("3.11", List.of("python"), "python/wheels", List.of(), List.of("a.b:C"), Map.of(), host, 1);
    }

    @Test
    void aPartWithoutEnginesIsCheckedTheSameWay() {
        PythonPart noEngines = new PythonPart("3.11", List.of("python"), "python/wheels", List.of(), List.of(), Map.of(), Map.of("numpy", ">=2.0", "scipy", ">=1.13"), 1);
        HostLibraries.Probe p = new HostLibraries.Probe("/usr/bin/python3.12", "3.12.1", Map.of("numpy", "2.1.0", "scipy", ""), null);
        assertThat(HostLibraries.refusal("m 1.0", "m", noEngines, p)).contains("lacks scipy >=1.13").contains("pip install \"scipy>=1.13\"");
        assertThat(HostLibraries.refusal("m 1.0", "m", noEngines, new HostLibraries.Probe("/usr/bin/python3.12", "3.12.1", Map.of("numpy", "2.1.0", "scipy", "1.14.0"), null))).isNull();
    }

    @Test
    void conditionsCompareByReleaseNumbers() {
        assertThat(HostLibraries.satisfies("2.2.0", ">=2.2")).isTrue();
        assertThat(HostLibraries.satisfies("2.1.4", ">=2.2")).isFalse();
        assertThat(HostLibraries.satisfies("2.0.0rc1", ">=2.0,<3")).isTrue();
        assertThat(HostLibraries.satisfies("3.0", ">=2.0,<3")).isFalse();
        assertThat(HostLibraries.satisfies("1.13", "==1.13.0")).isTrue();
        assertThat(HostLibraries.satisfies("1.13", ">1.13")).isFalse();
    }

    @Test
    void twoConditionsOnOneLibraryMustAllowOneVersion() {
        assertThat(HostLibraries.compatible(">=2.0", ">=2.2,<3")).isTrue();
        assertThat(HostLibraries.compatible(">=2.0,<3", ">=3.1")).isFalse();
        assertThat(HostLibraries.compatible("<2.0", ">=2.0")).isFalse();
        assertThat(HostLibraries.compatible("<=2.0", ">=2.0")).isTrue();
        assertThat(HostLibraries.compatible("==2.1", ">=2.2")).isFalse();
    }

    @Test
    void aNodeWithEverythingIsNotRefused() {
        HostLibraries.Probe p = new HostLibraries.Probe("/usr/bin/python3.12", "3.12.1", Map.of("numpy", "2.1.0", "pandas", "2.2.3"), null);
        assertThat(HostLibraries.refusal("m 1.0", "m", part(Map.of("numpy", ">=2.0", "pandas", ">=2.2")), p)).isNull();
    }

    @Test
    void aMissingLibraryIsRefusedWithTheExactPipCommand() {
        java.util.LinkedHashMap<String, String> need = new java.util.LinkedHashMap<>();
        need.put("scipy", ">=1.13");
        need.put("pandas", ">=2.2");
        need.put("numpy", ">=2.0");
        HostLibraries.Probe p = new HostLibraries.Probe("/usr/bin/python3.12", "3.12.1", Map.of("pandas", "2.1.4", "numpy", "2.1.0", "scipy", ""), null);
        String words = HostLibraries.refusal("energy_analytics_py 0.2.0", "energy_analytics_py", part(need), p);
        assertThat(words).isEqualTo("energy_analytics_py 0.2.0: this node's Python (/usr/bin/python3.12) lacks scipy >=1.13 and has pandas 2.1.4 (needs >=2.2)."
                + " Run: /usr/bin/python3.12 -m pip install \"scipy>=1.13\" \"pandas>=2.2\" then drishti.py module add energy_analytics_py"
                + " (The server prints this command and never runs it).");
    }

    @Test
    void anOldPythonIsRefusedWithoutAPipCommand() {
        HostLibraries.Probe p = new HostLibraries.Probe("/usr/bin/python3.10", "3.10.4", Map.of("numpy", "2.1.0"), null);
        String words = HostLibraries.refusal("m 1.0", "m", part(Map.of("numpy", ">=2.0")), p);
        assertThat(words).contains("is Python 3.10.4 (needs 3.11 or later)").doesNotContain("pip install");
    }

    @Test
    void aPythonThatDoesNotAnswerIsRefusedNamingTheSetting() {
        String words = HostLibraries.refusal("m 1.0", "m", part(Map.of("numpy", ">=2.0")), new HostLibraries.Probe("nopython", "", Map.of(), "could not be started (x)"));
        assertThat(words).contains("could not be started").contains("drishti.python");
    }

    @Test
    void theProbeOutputIsRead() {
        HostLibraries.Probe p = HostLibraries.parse("py3", "py\t3.12.1\t/usr/bin/python3.12\nlib\tnumpy\t2.1.0\nlib\tscipy\t\n", 0);
        assertThat(p.error()).isNull();
        assertThat(p.executable()).isEqualTo("/usr/bin/python3.12");
        assertThat(p.found()).containsEntry("numpy", "2.1.0").containsEntry("scipy", "");
        assertThat(HostLibraries.parse("py3", "Traceback", 1).error()).contains("did not run the check");
        assertThat(HostLibraries.versions(p, List.of("numpy", "pandas"))).containsEntry("pandas", "");
    }

    @Test
    void theProbeAsksTheRunnerOnceWithTheScriptAndTheNamesAndReadsItsAnswer() {
        java.util.List<java.util.List<String>> asked = new java.util.ArrayList<>();
        HostLibraries.Probe p = HostLibraries.probe("py3", List.of("numpy", "pandas"), (script, names) -> {
            assertThat(script).isEqualTo(HostLibraries.script());
            asked.add(names);
            return new HostLibraries.Run(0, "py\t3.12.1\t/usr/bin/python3.12\nlib\tnumpy\t2.1.0\nlib\tpandas\t\n", null);
        });
        assertThat(asked).containsExactly(List.of("numpy", "pandas"));
        assertThat(p.error()).isNull();
        assertThat(p.version()).isEqualTo("3.12.1");
        assertThat(p.found()).containsEntry("numpy", "2.1.0").containsEntry("pandas", "");
    }

    @Test
    void aRunThatCouldNotHappenIsTheProbesError() {
        HostLibraries.Probe p = HostLibraries.probe("py3", List.of("numpy"), (script, names) -> new HostLibraries.Run(-1, "", "did not answer within 30 s"));
        assertThat(p.error()).isEqualTo("did not answer within 30 s");
        assertThat(p.version()).isEmpty();
    }
}
