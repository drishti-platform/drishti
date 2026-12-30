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
package com.ash.drishtiplatform.framework.registry;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The registry refuses a module's {@code reads:} rather than ignore it (KG-P fix 9): both manifest forms. */
@Tag("kernel")
class ModuleManifestReadsTest {

    @Test
    void readsAreRefusedInEitherForm() {
        Map<String, Object> m = Map.of("id", "m", "reads", List.of(Map.of("name", "limits")));
        assertThatThrownBy(() -> ModuleManifest.of(m, true, "src.yaml")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("`reads` of a module come with level 1.13");
        assertThatThrownBy(() -> ModuleManifest.ofDmod(m, true, "module.yaml")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("`reads` of a module come with level 1.13");
    }
}
