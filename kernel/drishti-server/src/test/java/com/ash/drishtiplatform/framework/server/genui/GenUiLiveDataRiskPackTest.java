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

import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** GenUI's table list on the demo lake (i9c QA): a table whose kind has no dataset has no pack, and the immutable risk-pack set must never be asked about null. */
@Tag("kernel")
class GenUiLiveDataRiskPackTest {

    @Test
    void aKindWithNoDatasetHasNoPackAndIsNotARiskTable() {
        Set<String> risk = Set.of("market-risk", "counterparty-risk");                 // as GenUiConfiguration builds it: Set.copyOf, null-hostile
        assertThat(GenUiLiveData.inRiskPack(risk, null)).isFalse();
    }

    @Test
    void aRiskPackIsRiskAndAnotherPackIsNot() {
        Set<String> risk = Set.of("market-risk");
        assertThat(GenUiLiveData.inRiskPack(risk, "market-risk")).isTrue();
        assertThat(GenUiLiveData.inRiskPack(risk, "funds")).isFalse();
        assertThat(GenUiLiveData.inRiskPack(Set.of(), null)).isFalse();
    }
}
