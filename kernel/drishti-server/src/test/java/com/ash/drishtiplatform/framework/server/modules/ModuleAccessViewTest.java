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
package com.ash.drishtiplatform.framework.server.modules;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The Access tab's answer over the ledger's role rows, and the {@code modules} event that tells the consoles. */
@Tag("kernel")
class ModuleAccessViewTest {

    private static SwitchLedger.Entry row(String module, String grantee, boolean on) {
        return new SwitchLedger.Entry(SwitchLedger.MODULE, module, grantee, on, "r", "admin", 1, "n1", Instant.EPOCH);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> mod(Map<String, Object> view, String id) {
        return ((List<Map<String, Object>>) view.get("modules")).stream().filter(m -> id.equals(m.get("id"))).findFirst().orElseThrow();
    }

    private static Map<String, Object> view(List<SwitchLedger.Entry> rows) {
        return ModuleAccessView.build(rows, List.of("aml", "sample"), List.of("analyst", "trader"), id -> "on",
                id -> "sample".equals(id) ? List.of("aml") : List.of());
    }

    @Test
    void grantsDeniesEveryoneAndDependentsAreRead() {
        Map<String, Object> v = view(List.of(row("aml", "role:analyst", true), row("aml", "role:trader", false), row("sample", "role:*", true),
                row("aml", "*", true), new SwitchLedger.Entry(SwitchLedger.COMMAND, "aml", "role:analyst", true, "", "", 1, "", Instant.EPOCH)));
        assertThat(mod(v, "aml")).containsEntry("entitled", List.of("analyst")).containsEntry("denied", List.of("trader"))
                .containsEntry("everyone", false).containsEntry("rows", true).containsEntry("policy", "on");
        assertThat(mod(v, "sample")).containsEntry("everyone", true).containsEntry("rows", true).containsEntry("dependents", List.of("aml"));
        assertThat(v.get("roles")).isEqualTo(List.of("analyst", "trader"));
    }

    @Test
    void aModuleWithoutRoleRowsSaysSoAndEveryoneOffIsNotADeny() {
        Map<String, Object> v = view(List.of(row("sample", "role:*", false)));
        assertThat(mod(v, "aml")).containsEntry("rows", false).containsEntry("everyone", false);
        assertThat(mod(v, "sample")).containsEntry("rows", true).containsEntry("everyone", false).containsEntry("denied", List.of());
    }

    @Test
    void aRoleWithARowThatTheCatalogueLostStaysVisible() {
        Map<String, Object> v = view(List.of(row("aml", "role:ghost", true)));
        assertThat(v.get("roles")).isEqualTo(List.of("analyst", "trader", "ghost"));
    }

    @Test
    void theModulesEventIsForTheOnePersonOrForEveryone() {
        ModuleEvents ev = new ModuleEvents();
        List<Object> got = new ArrayList<>();
        ev.listen(got::add);
        ev.activation(new ModuleActivation.ActivationChanged("ann"));
        ev.rows(List.of(row("aml", "*", true)));                    // the module's own switch: not an access change
        assertThat(got).hasSize(1);
        ev.rows(List.of(row("aml", "role:analyst", true), row("sample", "role:*", false)));
        assertThat(got).hasSize(2);
        ModuleEvents.Changed one = (ModuleEvents.Changed) got.get(0), all = (ModuleEvents.Changed) got.get(1);
        assertThat(ModuleEvents.concerns(one, "ann")).isTrue();
        assertThat(ModuleEvents.concerns(one, "bob")).isFalse();
        assertThat(ModuleEvents.concerns(all, "bob")).isTrue();
        assertThat(all.modules()).containsExactly("aml", "sample");
    }
}
