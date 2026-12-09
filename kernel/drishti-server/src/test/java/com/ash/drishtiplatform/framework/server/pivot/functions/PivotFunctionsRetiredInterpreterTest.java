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
package com.ash.drishtiplatform.framework.server.pivot.functions;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The pivot functions have no interpreter setting of their own: a site file that still sets it stops the start, naming the key to use. */
@Tag("kernel")
class PivotFunctionsRetiredInterpreterTest {

    @Test
    void aSiteFileThatStillSetsTheOwnInterpreterStopsTheStartNamingDrishtiPython() {
        assertThatThrownBy(() -> PivotFunctionsConfiguration.retired("/usr/bin/python3")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("drishti.pivot.functions.python.interpreter").hasMessageContaining("retired")
                .hasMessageContaining("use drishti.python");
    }

    @Test
    void blankOrAbsentIsFine() {
        assertThatCode(() -> PivotFunctionsConfiguration.retired(null)).doesNotThrowAnyException();
        assertThatCode(() -> PivotFunctionsConfiguration.retired("  ")).doesNotThrowAnyException();
    }
}
