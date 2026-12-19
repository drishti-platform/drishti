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
package com.ash.drishtiplatform.framework.rachana;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.rachana.el.CheckedMode;
import com.ash.drishtiplatform.rachana.el.check.Problem;
import com.ash.drishtiplatform.rachana.el.check.Scope;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@code bi expr validate} on {@code call()}: said as a Sutra function BI does not run, not as an unknown name; a really unknown name stays unknown. */
@Tag("kernel")
class HostFunctionNotesTest {

    private static List<Problem> problems(String expr) {
        return CheckedMode.check(expr, Scope.AGGREGATE, null).problems();
    }

    @Test
    void aHostFunctionIsNamedForWhatItIs() {
        List<Problem> raw = problems("call('compute-demo/path-sum@1', {values: []})");
        assertThat(raw).anyMatch(p -> p.message().contains("unknown function 'call'"));       // the premise: BI's catalogue lacks it
        List<Problem> said = HostFunctionNotes.explain(raw, Map.of("call", "the function catalogue"));
        assertThat(said).hasSameSizeAs(raw);
        Problem p = said.stream().filter(x -> x.message().startsWith("call()")).findFirst().orElseThrow();
        assertThat(p.message()).contains("function of Sutra expressions", "the function catalogue", "BI's models");
        assertThat(p.message()).doesNotContain("unknown");
        assertThat(p.code()).isEqualTo(raw.get(0).code());
        assertThat(p.level()).isEqualTo(Problem.ERROR);
    }

    @Test
    void anUnknownNameStaysUnknown() {
        List<Problem> raw = problems("nosuchfn(1)");
        assertThat(HostFunctionNotes.explain(raw, Map.of("call", "the function catalogue"))).isEqualTo(raw);
    }

    @Test
    void theRegisteredFunctionsAreTheHosts() {
        DrishtiRachana.reset();
        Runnable off = DrishtiRachana.addFunctions("core", new com.ash.drishtiplatform.rachana.el.FunctionProvider() {
            public String source() {
                return "a test";
            }

            public List<Provided> functions() {
                return List.of(new Provided("callx", 1, 1, "a", "scalar", "d", "", (args, ctx) -> 1));
            }
        });
        try {
            assertThat(DrishtiRachana.hostFunctions()).containsEntry("callx", "a test");
        } finally {
            off.run();
            DrishtiRachana.reset();
        }
        assertThat(DrishtiRachana.hostFunctions()).isEmpty();
    }
}
