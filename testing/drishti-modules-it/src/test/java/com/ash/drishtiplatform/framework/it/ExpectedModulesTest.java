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
package com.ash.drishtiplatform.framework.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.server.ExpectedModules;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The loud check: a refused expected module fails the run with the reason; a refused module nobody expected, and a clean log, pass. */
@Tag("kernel")
class ExpectedModulesTest {

    private static final String LINE = "2026-12-05 03:00:00 WARN  c.a.d.m.r.ModuleRuntime - module refused: market_data 1.0.0: built for kernel 2.9.11.gate, this is 2.9.11.copy: install the matching module";

    @Test
    void aStampMismatchOfAnExpectedModuleFailsWithTheReason() {
        assertThatThrownBy(() -> ExpectedModules.check(List.of("ok", LINE), Set.of("market_data", "reference_data"), "server.log"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("an expected module was refused")
                .hasMessageContaining("market_data 1.0.0: built for kernel 2.9.11.gate, this is 2.9.11.copy");
    }

    @Test
    void aModuleNobodyExpectedMayBeRefusedAndACleanLogPasses() {
        ExpectedModules.check(List.of(LINE), Set.of("reference_data"), "server.log");
        ExpectedModules.check(List.of("started"), Set.of("market_data"), "server.log");
        assertThat(ExpectedModules.expected()).contains("market_data");          // a stock module's package (the install's packages folder)
    }
}
