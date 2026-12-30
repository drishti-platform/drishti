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
package com.ash.drishtiplatform.framework.module.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The one Home and lens name rule holds both families: role names (hyphen) and module names (underscore, named like the module). */
@Tag("kernel")
class HomeIdsTest {

    @Test
    void roleAndModuleNamesAreHomeNames() {
        for (String ok : new String[] {"trader", "risk-manager", "market_data", "sa_cva_py", "large_exposures_py", "a_b-c9", "ab", "a".repeat(64)}) {
            assertThat(HomeIds.isValid(ok)).as(ok).isTrue();
        }
    }

    @Test
    void whatIsNotAHomeNameIsRefused() {
        for (String bad : new String[] {"", "a", "_x", "-x", "1ab", "Trader", "a b", "a.b", "a/b", "a".repeat(65)}) {
            assertThat(HomeIds.isValid(bad)).as(bad).isFalse();
        }
        assertThat(HomeIds.isValid(null)).isFalse();
    }

    @Test
    void everyModuleIdThatStartsWithALetterIsAHomeName() {
        for (String id : new String[] {"market_data", "sa_ccr_py", "energy_markets", "a1", "x".repeat(64)}) {
            assertThat(ModuleIds.isValid(id)).as(id).isTrue();
            assertThat(HomeIds.isValid(id)).as("a module's Home is named like the module: " + id).isTrue();
        }
    }
}
