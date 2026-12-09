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
package com.ash.drishtiplatform.framework.compute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A module pool is named from the module id (the "m-" prefix, then the module id: letters, digits and _), so the name accepts the underscore. */
@Tag("kernel")
class PoolSettingsNameTest {

    @Test
    void aPoolNamedFromAModuleIdWithAnUnderscoreIsAccepted() {
        PoolSettings p = PoolSettings.forModule("m-energy_analytics_py", Map.of(), List.of("energy:Engine"), List.of());
        assertThat(p.name()).isEqualTo("m-energy_analytics_py");
    }

    @Test
    void aBadNameIsStillRefused() {
        assertThatThrownBy(() -> PoolSettings.forModule("Bad Name", Map.of(), List.of("energy:Engine"), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PoolSettings.forModule("_lead", Map.of(), List.of("energy:Engine"), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
