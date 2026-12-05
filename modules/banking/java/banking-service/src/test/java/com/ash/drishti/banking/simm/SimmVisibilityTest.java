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
package com.ash.drishti.banking.simm;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.banking.frtb.FrtbData;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The one visibility rule of a netting set (the list and a set's run): its trades, or its sensitivity records by position or trade. */
@Tag("module")
@Tag("module-banking")
class SimmVisibilityTest {

    private static final SimmData.NettingSet NS = new SimmData.NettingSet("NS-1", "CP-1", null, null, List.of("1000001"));

    private static SimmData.Day day() {
        FrtbData.Record r = new FrtbData.Record("R-1", "position", "POS-BOOK-A~1000001", "1000001", List.of("1000001"), Map.of(), List.of());
        return new SimmData.Day(LocalDate.of(2026, 11, 6), null, Map.of(), Map.of("NS-1", NS), Map.of(), Map.of("NS-1", List.of(r)), Map.of(), 0,
                List.of(), Map.of(), Map.of(), Map.of(), Map.of(), true, false);
    }

    @Test
    void aViewerWhoSeesOnlyThePositionSeesTheSet() {
        assertThat(SimmService.sees(Set.of("POS-BOOK-A~1000001"), day(), NS)).isTrue();
    }

    @Test
    void aViewerWhoSeesTheTradeSeesTheSet() {
        assertThat(SimmService.sees(Set.of("1000001"), day(), NS)).isTrue();
    }

    @Test
    void aViewerWhoSeesNeitherDoesNotAndNoRulesSeesAll() {
        assertThat(SimmService.sees(Set.of("POS-OTHER~9"), day(), NS)).isFalse();
        assertThat(SimmService.sees(null, day(), NS)).isTrue();
    }
}
