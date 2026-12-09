/*
 * Project Drishti · Any data. Any domain. One grammar.
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. PROPRIETARY AND CONFIDENTIAL.
 */
package com.ash.drishtiplatform.framework.server.modules;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** G-BC M5 follow-up: the rows a required module overrides are listed in words; rows of other modules and on-rows are not. */
@Tag("kernel")
class RequiredOverridesTest {

    static SwitchLedger.Entry row(String module, String grantee, boolean on) {
        return new SwitchLedger.Entry("module", module, grantee, on, "r", "root", 1, "n-1", null);
    }

    @Test
    void aDenyAnEveryoneOffAndANodeOffOfARequiredModuleAreListed() {
        List<java.util.Map<String, Object>> out = RequiredOverrides.of(List.of(
                row("risk", "role:trader", false), row("risk", "*", false), row("risk", "role:analyst", true),
                row("risk", "role:*", false), row("other", "role:trader", false), row("risk", "n-2", false)), Set.of("risk"), "Drishti Sample");
        assertThat(out).extracting(r -> r.get("grantee")).containsExactlyInAnyOrder("role:trader", "everyone", "everyone", "n-2");
        assertThat(out).allSatisfy(r -> assertThat(r.get("says")).isEqualTo("ignored: part of Drishti Sample"));
        assertThat(RequiredOverrides.of(List.of(row("risk", "role:trader", false)), Set.of(), "x")).isEmpty();
    }
}
