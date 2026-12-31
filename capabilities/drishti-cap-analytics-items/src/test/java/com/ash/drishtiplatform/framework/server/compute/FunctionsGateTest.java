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
package com.ash.drishtiplatform.framework.server.compute;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The decision table of the catalogue's gate, and its audit line. */
@Tag("kernel")
class FunctionsGateTest {

    private static FunctionInfo info(String ref) {
        return new FunctionInfo(ref, ref.substring(0, ref.indexOf('/')), "t", "d", Map.of(), Map.of(), null, "table", false, true, FunctionInfo.State.AVAILABLE, null);
    }

    private static ComputeRequest.Viewer who(String user) {
        return new ComputeRequest.Viewer(user, List.of(user), "");
    }

    /** admin: root; holder: holds functions:demo and functions:calc; stranger: nothing; outsider: holds but not entitled to the pack's module. */
    private static FunctionsGate gate(List<String> audit) {
        Set<String> holders = Set.of("holder");
        FunctionsGate.Rules rules = new FunctionsGate.Rules(p -> p.user().equals("admin"), (p, perm) -> p.user().equals("admin") || holders.contains(p.user()) || p.user().equals("outsider"),
                (p, pack) -> !p.user().equals("outsider"), ref -> ref.startsWith("demo/"), ref -> ref.equals("demo/open@1"));
        return new FunctionsGate(rules, (u, a, s, d) -> audit.add(u + "|" + a + "|" + s + "|" + d));
    }

    @Test
    void aPackFunctionNeedsPeopleTrueTheModuleAndThePermission() {
        FunctionsGate g = gate(new ArrayList<>());
        assertThat(g.may(who("holder"), info("demo/open@1"))).isTrue();
        assertThat(g.may(who("holder"), info("demo/internal@1"))).as("not declared people: true").isFalse();
        assertThat(g.may(who("stranger"), info("demo/open@1"))).isFalse();
        assertThat(g.may(who("outsider"), info("demo/open@1"))).as("not entitled to the pack's module").isFalse();
        assertThat(g.may(who("admin"), info("demo/internal@1"))).as("people:true still applies to an administrator").isFalse();
    }

    @Test
    void aPacksOwnCodeMayCallItsFunctions() {
        FunctionsGate g = gate(new ArrayList<>());
        assertThat(g.may(who("pack:demo"), info("demo/internal@1"))).isTrue();
        assertThat(g.may(who("pack:other"), info("demo/internal@1"))).isFalse();
    }

    @Test
    void theHostsWebGetIsForAPacksCodeNeverAPersonNotEvenAnAdministrator() {
        FunctionsGate g = gate(new ArrayList<>());
        assertThat(g.may(who("pack:news-and-markets"), info("host/web-get@1"))).isTrue();
        assertThat(g.may(who("admin"), info("host/web-get@1"))).isFalse();
        assertThat(g.may(who("holder"), info("host/web-get@1"))).isFalse();
    }

    @Test
    void anEngineFunctionIsForAnAdministratorOrAHolder() {
        FunctionsGate g = gate(new ArrayList<>());
        assertThat(g.may(who("admin"), info("calc/add@1.0"))).isTrue();
        assertThat(g.may(who("holder"), info("calc/add@1.0"))).isTrue();
        assertThat(g.may(who("stranger"), info("calc/add@1.0"))).isFalse();
    }

    @Test
    void oneAuditLineNamesWhoWhatAndHow() {
        List<String> audit = new ArrayList<>();
        gate(audit).audit(who("holder"), "demo/open@1", "ok", 12);
        assertThat(audit).containsExactly("holder|function-call|demo/open@1|ok 12 ms");
    }
}
