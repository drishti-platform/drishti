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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The fit's own words are generic: a banking column word fits only when a module's vocabulary supplies it. */
@Tag("kernel")
class GenUiFitVocabularyTest {

    private static Map<String, Object> shape() {
        return GenUiFit.shape(Map.of("rows", Map.of("type", "table", "required", true,
                "columns", Map.of("value", Map.of("type", "number")))));
    }

    private static GenUiFit.Fit fitTo(String column) {
        return GenUiFit.fit(shape(), Map.of("t", new GenUiFit.Table(List.of(new GenUiFit.Col(column, "number")), false)));
    }

    @Test
    void aGenericSynonymMatchesWithNoModule() {
        assertThat(fitTo("amount").tables().get("rows").get("mapping")).isEqualTo(Map.of("value", "amount"));
    }

    @Test
    void theKernelCarriesNoBankingWord() {
        // the kernel's test class path has no module, so no domain synonym is on offer
        assertThat(com.ash.drishtiplatform.api.kernel.api.vocabulary.DomainVocabulary.allColumnSynonyms()).isEmpty();
    }
}
