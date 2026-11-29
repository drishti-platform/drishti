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

import com.ash.drishti.engine.source.RowPredicate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * Decision D2 (i9a): a role's exposure access levels reach the engine as its row rules on the paths kind. The check that the rule and the
 * levels agree, set by set, and its words.
 */
class ExposureAccessRowRulesTest {

    private static final Map<String, ExposureDate.Known> KNOWN = new LinkedHashMap<>();
    private static final Map<String, Integer> LEVELS = new LinkedHashMap<>();

    static {
        KNOWN.put("NS-A1", new ExposureDate.Known("NS-A1", "CP-A", "LE-1", null, 1));
        KNOWN.put("NS-A2", new ExposureDate.Known("NS-A2", "CP-A", "LE-2", null, 1));
        KNOWN.put("NS-B1", new ExposureDate.Known("NS-B1", "CP-B", "LE-1", null, 1));
        LEVELS.put("NS-A1", ExposureAccess.TRADES);
        LEVELS.put("NS-A2", ExposureAccess.AGGREGATE);
        LEVELS.put("NS-B1", ExposureAccess.NONE);
    }

    private static String gap(String rule) {
        return ExposureAccess.gap("exposure-path", LEVELS, rule == null ? Optional.empty() : Optional.of(RowPredicate.parse(rule)), KNOWN);
    }

    @Test
    void aRuleThatPassesExactlyTheSetsTheLevelsShowIsAccepted() {
        assertThat(gap("COUNTERPARTY = 'CP-A'")).isEmpty();
        assertThat(gap("NETTING_SET in ('NS-A1', 'NS-A2')")).isEmpty();
    }

    @Test
    void noRuleIsRefusedWithTheRuleToWrite() {
        assertThat(gap(null)).contains("no row rule").contains("NETTING_SET in ('NS-A1', 'NS-A2')").contains("exposure-path");
    }

    @Test
    void aRuleThatShowsMoreOrLessIsRefusedNamingTheSets() {
        assertThat(gap("LEGAL_ENTITY = 'LE-1'")).contains("differs from the levels on 2 netting sets").contains("NS-A2").contains("NS-B1");
        assertThat(gap("COUNTERPARTY = 'CP-A' and LEGAL_ENTITY = 'LE-1'")).contains("NS-A2");
    }

    @Test
    void aRuleOnAnotherFieldCannotBeCheckedPerSetAndIsRefused() {
        assertThat(gap("DESK = 'DESK-SFT'")).contains("only on NETTING_SET, COUNTERPARTY and LEGAL_ENTITY");
    }
}
