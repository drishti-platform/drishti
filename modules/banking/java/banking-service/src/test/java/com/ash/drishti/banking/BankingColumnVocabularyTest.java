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
package com.ash.drishti.banking;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishti.kernel.api.vocabulary.DomainVocabulary;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Banking's column words reach the GenUI fit through the module's vocabulary (ServiceLoader), not through the kernel. */
@Tag("module")
@Tag("module-banking")
class BankingColumnVocabularyTest {

    @Test
    void theModuleSuppliesItsSynonymsAndAbbreviations() {
        assertThat(DomainVocabulary.allColumnSynonyms().get("value")).contains("pnl", "exposure", "var", "mtm", "notional", "usd");
        assertThat(DomainVocabulary.allColumnSynonyms().get("var")).contains("valueatrisk", "var99");
        assertThat(DomainVocabulary.allColumnAbbreviations()).containsEntry("counterparty", "cpty").containsEntry("exposure", "exp");
    }
}
