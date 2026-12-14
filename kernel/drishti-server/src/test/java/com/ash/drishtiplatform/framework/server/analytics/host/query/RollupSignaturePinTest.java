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
package com.ash.drishtiplatform.framework.server.analytics.host.query;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.model.dataset.Dataset;
import com.ash.drishtiplatform.framework.server.model.dataset.Rollups;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Pins the parts of a stored rollup's signature (Layers: table signature + "/" + by + measures + the simple name of {@code Rollups}). The signature is written
 * into each rollup partition's {@code meta.json}; a change to any part orphans stored rollups silently (they are rebuilt, never read). Only packages move
 * in a rename; a change to the class name {@code Rollups} or to the table signature must be a deliberate one, with this test changed beside it.
 */
@Tag("kernel")
class RollupSignaturePinTest {

    @Test
    void theSimpleNameOfRollupsIsPartOfTheStoredSignature() {
        assertThat(Rollups.class.getSimpleName()).isEqualTo("Rollups");
    }

    @Test
    void theTableSignatureIsTheShortHashOfConnectorKindEachAndColumns() {
        Dataset.Table t = new Dataset.Table("t", "conn", "kind", "each", "batch", false, null, null, Map.of());
        assertThat(Layers.signature(t)).isEqualTo("f74b6163f69f6b6e");
    }

    @Test
    void byAndMeasuresEnterTheSignatureAsListText() {
        assertThat(List.of("a", "b").toString()).isEqualTo("[a, b]");
        assertThat(new Dataset.Rollup("r", "t", List.of("x"), List.of("m")).by() + "" + new Dataset.Rollup("r", "t", List.of("x"), List.of("m")).measures())
                .isEqualTo("[x][m]");
    }
}
