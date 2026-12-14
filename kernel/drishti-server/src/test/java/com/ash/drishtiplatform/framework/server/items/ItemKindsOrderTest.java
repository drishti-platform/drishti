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
package com.ash.drishtiplatform.framework.server.items;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.server.analytics.items.ProductItemKinds;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The kinds are listed in the order of the i10b release (it is wire output and the text of "kind is one of [...]"). */
@Tag("kernel")
class ItemKindsOrderTest {

    @Test
    void theKindsAreListedInTheI10bOrder() {
        assertThat(ProductItemKinds.all().names()).isEqualTo(List.of("dataset", "model", "report", "board", "notebook", "python", "theme", "table"));
    }

    @Test
    void aFolderWithoutKindsRefusesToStart() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new ItemFolder("target/none", java.time.Duration.ofMillis(100), "off").start()).isInstanceOf(IllegalStateException.class);
    }
}
