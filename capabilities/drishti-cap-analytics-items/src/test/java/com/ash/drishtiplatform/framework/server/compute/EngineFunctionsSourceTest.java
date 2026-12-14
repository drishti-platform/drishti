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
package com.ash.drishtiplatform.framework.server.compute;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** How the catalogue reads a declared function's JVM descriptor into its parameters (the call itself is the engine host's, M3's fixture). */
@Tag("kernel")
class EngineFunctionsSourceTest {

    @Test
    void scalarAndViewParametersAreRead() {
        EngineFunctionsSource.Sig s = EngineFunctionsSource.signature("(DD)D");
        assertThat(s.params()).isEqualTo(List.of("double", "double"));
        assertThat(s.result()).isEqualTo("double");
        EngineFunctionsSource.Sig v = EngineFunctionsSource.signature("(Lcom/ash/drishtiplatform/api/engine/RowSet;ILjava/lang/String;Z)Lcom/ash/drishtiplatform/api/engine/Table;");
        assertThat(v.params()).isEqualTo(List.of("RowSet", "int", "String", "boolean"));
        assertThat(v.result()).isEqualTo("Table");
    }

    @Test
    void noParametersIsAnEmptyList() {
        assertThat(EngineFunctionsSource.signature("()J").params()).isEmpty();
    }
}
