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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.framework.engine.source.RowPredicate;
import com.ash.drishtiplatform.framework.enginehost.RowRule;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.engine.Filter;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A module-supplied row rule (the exposure access levels, i9a D2): the role's rule and the module's both pass, through the one access model. */
@Tag("kernel")
class PrincipalAccessModuleRowsTest {

    private static final Principal P = new Principal("rita", List.of("risk"));

    private static PrincipalAccess access(String roleRule, Map<String, String> module) {
        Entitlements e = mock(Entitlements.class);
        when(e.rowRule(P, "exposure-path")).thenReturn(roleRule == null ? Optional.empty() : Optional.of(RowPredicate.parse(roleRule)));
        return new PrincipalAccess(P, e, null, module);
    }

    @Test
    void aModuleRuleAloneIsTheViewersRuleOnItsKind() {
        PrincipalAccess a = access(null, Map.of("exposure-path", "NETTING_SET in ('NS-1', 'NS-2')"));
        RowRule r = a.rows("exposure-path");
        assertThat(r.all()).isFalse();
        assertThat(r.test(Map.of("NETTING_SET", "NS-1")::get)).isTrue();
        assertThat(r.test(Map.of("NETTING_SET", "NS-3")::get)).isFalse();
        assertThat(r.asFilter()).hasValueSatisfying(f -> assertThat(f).isEqualTo(new Filter.In("NETTING_SET", Set.of("NS-1", "NS-2"))));
        assertThat(a.rows("other-kind").all()).isTrue();                  // another kind is untouched
    }

    @Test
    void theRolesRuleAndTheModulesBothMustPass() {
        PrincipalAccess a = access("COUNTERPARTY = 'CP-A'", Map.of("exposure-path", "NETTING_SET in ('NS-1', 'NS-2')"));
        RowRule r = a.rows("exposure-path");
        assertThat(r.test(Map.of("NETTING_SET", "NS-1", "COUNTERPARTY", "CP-A")::get)).isTrue();
        assertThat(r.test(Map.of("NETTING_SET", "NS-1", "COUNTERPARTY", "CP-B")::get)).isFalse();   // the role's rule narrows
        assertThat(r.test(Map.of("NETTING_SET", "NS-3", "COUNTERPARTY", "CP-A")::get)).isFalse();   // the module's rule narrows
        assertThat(r.fields()).containsExactlyInAnyOrder("NETTING_SET", "COUNTERPARTY");
        assertThat(r.text()).contains("COUNTERPARTY = 'CP-A'").contains("NETTING_SET in");
        assertThat(r.asFilter()).hasValueSatisfying(f -> assertThat(f).isInstanceOf(Filter.And.class));
    }

    @Test
    void noModuleRuleLeavesTheRolesRuleAsItIs() {
        assertThat(access("COUNTERPARTY = 'CP-A'", Map.of()).rows("exposure-path")).isInstanceOf(PrincipalAccess.Predicate.class);
        assertThat(access(null, Map.of()).rows("exposure-path").all()).isTrue();
    }

    @Test
    void aModuleRuleThatIsNotAPredicateIsRefusedAtOnce() {
        assertThatThrownBy(() -> access(null, Map.of("exposure-path", "NETTING_SET in ('x"))).isInstanceOf(IllegalArgumentException.class);
    }
}
