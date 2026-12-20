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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.RoleStore;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/**
 * The gate in front of every way that does not apply row rules itself (KERNEL_AND_MODULES.md section 19.10): who has a limited view of a
 * kind, and that {@code mayOpen} is closed for them while {@code mayOpenKind} is not.
 */
@Tag("kernel")
class LimitedViewTest {

    private static SecurityProperties.Role role(List<String> kinds, boolean admin, Map<String, String> rows) {
        return new SecurityProperties.Role(kinds, true, false, admin, false, false, true, true, false, List.of(), true, List.of(), rows, List.of());
    }

    private static final SecurityProperties PROPS = new SecurityProperties(true, null, null, Map.of(
            "usd", role(List.of("trade", "vendor"), false, Map.of("trade", "CURRENCY = 'USD'")),
            "eur", role(List.of("*"), false, Map.of("trade", "CURRENCY = 'EUR'")),
            "viewer", role(List.of("trade"), false, Map.of()),
            "vendors", role(List.of("vendor"), false, Map.of()),
            "boss", role(List.of("*"), true, Map.of("trade", "CURRENCY = 'USD'"))), null, null, null, null, null, null, null, null, null);

    private final RoleCatalog roles = new RoleCatalog(PROPS, mock(RoleStore.class));
    private final Entitlements entitlements = entitlements(PROPS, roles);

    private static Entitlements entitlements(SecurityProperties props, RoleCatalog roles) {
        PackAccess packs = mock(PackAccess.class);
        when(packs.kindAllowed(anyString(), anyString())).thenReturn(true);
        when(packs.kindAssigned(anyString(), anyString())).thenReturn(true);
        return new Entitlements(props, packs, roles);
    }

    private static Principal holding(String... roles) {
        return new Principal("ann", List.of(roles));
    }

    @Test
    void aRuleInEveryRoleThatOpensTheKindLimitsThePerson() {
        for (Principal p : List.of(holding("usd"), holding("usd", "eur"), holding("usd", "vendors"), holding("usd", "unknown"))) {
            assertThat(entitlements.limited(p, "trade")).as(p.roles().toString()).isTrue();
            assertThat(entitlements.mayOpenKind(p, "trade")).as(p.roles().toString()).isTrue();
            assertThat(entitlements.mayOpen(p, "trade")).as(p.roles().toString()).isFalse();
            assertThat(entitlements.mayReach(p, "trade")).as(p.roles().toString()).isFalse();
            assertThat(entitlements.rowRule(p, "trade")).as("the gate and the rule agree: " + p.roles()).isPresent();
            assertThat(entitlements.mayOpen(p, "vendor")).as("another kind: " + p.roles()).isTrue();
        }
    }

    @Test
    void aRoleWithoutARuleAnAdministratorAndTheAllRolesGrantSeeEveryRecord() {
        for (Principal p : List.of(holding("viewer"), holding("usd", "viewer"), holding("boss"), holding("usd", "boss"), holding("usd", "*"))) {
            assertThat(entitlements.limited(p, "trade")).as(p.roles().toString()).isFalse();
            assertThat(entitlements.mayOpen(p, "trade")).as(p.roles().toString()).isTrue();
            assertThat(entitlements.rowRule(p, "trade")).as("the gate and the rule agree: " + p.roles()).isEmpty();
        }
        assertThat(entitlements.limited(holding("vendors"), "trade")).as("a kind no role of theirs opens is closed, not limited").isFalse();
        assertThat(entitlements.mayOpen(holding("vendors"), "trade")).isFalse();
    }

    @Test
    void theRefusalSaysWhatToDoAndNamesNoRecord() {
        assertThatThrownBy(() -> entitlements.requireOpen(holding("usd"), "trade")).hasMessageContaining(Entitlements.limitedWords("trade"));
        entitlements.requireOpenKind(holding("usd"), "trade");
        assertThatThrownBy(() -> entitlements.requireOpen(holding("vendors"), "trade")).message().doesNotContain("limited");
    }

    @Test
    void aRecordWithoutTheRulesFieldIsHidden() {
        assertThat(entitlements.mayView(holding("usd"), "trade", DataNode.of(Map.of("CURRENCY", "USD")))).isTrue();
        assertThat(entitlements.mayView(holding("usd"), "trade", DataNode.of(Map.of("TRADE_ID", "T-1")))).as("the field did not exist yet on that date").isFalse();
    }

    /** A pack switched on, or a changed setting, brings new roles while the server runs: their rules hold from the same moment as their kinds. */
    @Test
    void aRuleThatArrivesWhileTheServerRunsHolds() {
        MockEnvironment env = new MockEnvironment().withProperty("drishti.security.roles.late.kinds[0]", "trade")
                .withProperty("drishti.security.roles.late.rows.trade", "CURRENCY = 'USD'");
        roles.prepare(env).run();
        assertThat(entitlements.mayOpenKind(holding("late"), "trade")).isTrue();
        assertThat(entitlements.limited(holding("late"), "trade")).isTrue();
        assertThat(entitlements.mayOpen(holding("late"), "trade")).isFalse();
        assertThat(entitlements.mayView(holding("late"), "trade", DataNode.of(Map.of("CURRENCY", "EUR")))).isFalse();
    }
}
