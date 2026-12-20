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
package com.ash.drishtiplatform.framework.server.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.framework.engine.source.RowPredicate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Row rules on the canonical trade kind by role and person attributes (KERNEL_AND_MODULES.md section 19.10): a rates trader sees rates trades of their
 * desks, Alpha support sees Alpha's trades, a person with both sees either, a role without a rule sees every record it may open; edit rights
 * per {@code SOURCE_SYSTEM}.
 */
@Tag("kernel")
class RowRulesTest {

    private static SecurityProperties.Role role(Map<String, String> rows, List<String> editSystems) {
        return new SecurityProperties.Role(List.of("trade", "position"), false, false, false, false, false, true, true, false, List.of(), true,
                List.of(), rows, editSystems);
    }

    private static final Map<String, SecurityProperties.Role> ROLES = Map.of(
            "rates-trader", role(Map.of("trade", "ASSET_CLASS = 'RATES' and DESK in $user.desks"), List.of()),
            "alpha-support", role(Map.of("trade", "SOURCE_SYSTEM = 'ALPHA'"), List.of("ALPHA")),
            "viewer", role(Map.of(), List.of()));

    private static DataNode trade(String system, String assetClass, String desk) {
        return DataNode.of(Map.of("SOURCE_SYSTEM", system, "ASSET_CLASS", assetClass, "DESK", desk));
    }

    private static final DataNode RATES_NY_ALPHA = trade("ALPHA", "RATES", "RATES-NY");
    private static final DataNode RATES_LDN_BETA = trade("BETA", "RATES", "RATES-LDN");
    private static final DataNode FX_ALPHA = trade("ALPHA", "FX", "FX-LDN");

    @Test
    void twoPeopleSeeTheirOwnRowsOfOneCanonicalKind() {
        RowPredicate ann = Entitlements.rowRule(ROLES, List.of("rates-trader"), "trade", Map.of("desks", List.of("RATES-NY"))).orElseThrow();
        assertThat(ann.test(RATES_NY_ALPHA)).isTrue();
        assertThat(ann.test(RATES_LDN_BETA)).as("another desk").isFalse();
        assertThat(ann.test(FX_ALPHA)).as("another asset class").isFalse();

        RowPredicate bob = Entitlements.rowRule(ROLES, List.of("alpha-support"), "trade", Map.of()).orElseThrow();
        assertThat(bob.test(RATES_NY_ALPHA)).isTrue();
        assertThat(bob.test(FX_ALPHA)).isTrue();
        assertThat(bob.test(RATES_LDN_BETA)).isFalse();
        assertThat(bob.el()).as("a search's condition").isEqualTo("( SOURCE_SYSTEM == 'ALPHA' )");

        RowPredicate both = Entitlements.rowRule(ROLES, List.of("rates-trader", "alpha-support"), "trade", Map.of("desks", List.of("RATES-LDN")))
                .orElseThrow();
        assertThat(both.test(RATES_LDN_BETA)).isTrue();
        assertThat(both.test(FX_ALPHA)).isTrue();
        assertThat(both.test(trade("BETA", "FX", "FX-LDN"))).isFalse();
    }

    @Test
    void aRoleWithoutARuleOnTheKindSeesEveryRecordAndAnotherKindIsUnrestricted() {
        assertThat(Entitlements.rowRule(ROLES, List.of("rates-trader", "viewer"), "trade", Map.of())).isEmpty();
        assertThat(Entitlements.rowRule(ROLES, List.of("rates-trader"), "position", Map.of())).isEmpty();
        assertThat(Entitlements.rowRule(ROLES, List.of("unknown"), "trade", Map.of())).isEmpty();
        assertThat(Entitlements.rowRule(ROLES, List.of("rates-trader"), "trade", Map.of()).orElseThrow().test(RATES_NY_ALPHA))
                .as("a person without desks sees none of the desk-scoped rows").isFalse();
    }

    @Test
    void editRightsPerSourceSystem() {
        assertThat(Entitlements.mayEditSystem(ROLES, List.of("alpha-support"), "ALPHA")).isTrue();
        assertThat(Entitlements.mayEditSystem(ROLES, List.of("alpha-support"), "BETA")).isFalse();
        assertThat(Entitlements.mayEditSystem(ROLES, List.of("rates-trader"), "BETA")).as("no edit-systems listed: any system").isTrue();
        assertThat(Entitlements.mayEditSystem(ROLES, List.of("rates-trader", "alpha-support"), "BETA")).isFalse();
    }

    @Test
    void aRuleThatCannotBeReadShowsNoRecordAndTellsThePersonNothing() {
        Map<String, SecurityProperties.Role> bad = Map.of("x", role(Map.of("trade", "DESK = = 'A'"), List.of()),
                "folder", role(Map.of("trade", "/opt/drishti/DESK = 'A'"), List.of()), "y", role(Map.of("trade", "DESK = 'B'"), List.of()));
        DataNode a = DataNode.of(Map.of("DESK", "A"));
        DataNode b = DataNode.of(Map.of("DESK", "B"));
        for (String role : List.of("x", "folder")) {
            assertThat(Entitlements.rowRule(bad, List.of(role), "trade", Map.of()).orElseThrow().test(a)).as(role).isFalse();
            assertThat(Entitlements.rowRule(bad, List.of(role, "y"), "trade", Map.of()).orElseThrow().test(b)).as("their other role's rule still shows its records").isTrue();
            assertThat(Entitlements.rowRule(bad, List.of(role, "y"), "trade", Map.of()).orElseThrow().test(a)).isFalse();
        }
    }
}
