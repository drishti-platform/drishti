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

import com.ash.drishti.api.DataNode;
import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.engine.source.RowPredicate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Decision D2 (i9a): a role's exposure access levels reach the engine as the module's row rule on the paths kind. The rule built from the
 * levels passes the rows of the sets the levels show (aggregate or trades) and no other: the in-tree view's sets are the reference.
 */
@Tag("module")
@Tag("module-banking")
class ExposureAccessRowRulesTest {

    private static Map<String, Integer> levels() {
        Map<String, Integer> lv = new LinkedHashMap<>();
        lv.put("NS-A1", ExposureAccess.TRADES);
        lv.put("NS-A2", ExposureAccess.AGGREGATE);
        lv.put("NS-B1", ExposureAccess.NONE);
        return lv;
    }

    private static boolean passes(RowPredicate r, String set) {
        return r.test(DataNode.of(Map.of("NETTING_SET", set)));
    }

    @Test
    void theRulePassesExactlyTheSetsTheLevelsShow() {
        String rule = ExposureAccess.rule(levels());
        assertThat(rule).isEqualTo("NETTING_SET in ('NS-A1', 'NS-A2')");
        RowPredicate r = RowPredicate.parse(rule);
        levels().forEach((id, l) -> assertThat(passes(r, id)).as(id).isEqualTo(l >= ExposureAccess.AGGREGATE));
        assertThat(passes(r, "NS-UNKNOWN")).isFalse();
    }

    @Test
    void aViewerWhoSeesNoSetGetsARuleNoRowPasses() {
        Map<String, Integer> lv = new LinkedHashMap<>();
        lv.put("NS-A1", ExposureAccess.NONE);
        RowPredicate r = RowPredicate.parse(ExposureAccess.rule(lv));
        assertThat(passes(r, "NS-A1")).isFalse();
    }

    @Test
    void theRuleIsAFilterTheEngineHostCanHandOver() {
        assertThat(RowPredicate.parse(ExposureAccess.rule(levels())).pushdown()).hasSize(1);
    }

    @Test
    void aNettingSetIdWithAQuoteIsRefusedInWords() {
        Map<String, Integer> lv = new LinkedHashMap<>();
        lv.put("NS-'X", ExposureAccess.TRADES);
        assertThatThrownBy(() -> ExposureAccess.rule(lv)).isInstanceOf(DrishtiException.class).hasMessageContaining("NS-'X");
    }
}
