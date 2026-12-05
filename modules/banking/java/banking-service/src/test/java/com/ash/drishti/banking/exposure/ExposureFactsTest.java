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
package com.ash.drishti.banking.exposure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.ash.drishti.api.AsOf;
import com.ash.drishti.kernel.api.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The exposure engine's source for the Home facts (F12) asks the API's own methods as the person on the date, and refuses what facts do not use. */
@Tag("module")
@Tag("module-banking")
class ExposureFactsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 9, 30);
    private final Principal rita = new Principal("rita", List.of("risk"));
    private final ExposureController api = mock(ExposureController.class);
    private final ExposureFacts facts = new ExposureFacts(api);

    @Test
    void theTreeAndAScopeAreTheApisAsThePersonOnTheDate() {
        Map<String, Object> tree = Map.of("groups", List.of());
        Map<String, Object> scope = Map.of("peakPfe", 1);
        when(api.tree(null, AsOf.of(DAY), null, rita)).thenReturn(tree);
        when(api.scope("NSET:NS-1", null, null, null, null, AsOf.of(DAY), null, rita)).thenReturn(scope);
        assertThat(facts.engine()).isEqualTo("exposure");
        assertThat(facts.get(rita, DAY, "/tree", Map.of())).isSameAs(tree);
        assertThat(facts.get(rita, DAY, "/scope", Map.of("scope", "NSET:NS-1"))).isSameAs(scope);
        verify(api).tree(null, AsOf.of(DAY), null, rita);
    }

    @Test
    void anythingElseIsRefusedInWords() {
        assertThatThrownBy(() -> facts.get(rita, DAY, "/status", Map.of())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("/tree, /scope");
        assertThatThrownBy(() -> facts.get(rita, DAY, "/scope", Map.of())).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("scope is needed");
    }
}
