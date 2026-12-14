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

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The title of a body is read and written the same way the item's is: one source of truth. */
@Tag("kernel")
class ItemTitlesTest {

    @Test
    void readsPlainAndQuotedTitlesAtTheTopLevelOnly() {
        assertThat(ItemTitles.of("notebook: a\ntitle: Desk P&L\ncells: []\n")).isEqualTo("Desk P&L");
        assertThat(ItemTitles.of("title: \"Say \\\"hi\\\"\"\n")).isEqualTo("Say \"hi\"");
        assertThat(ItemTitles.of("title: 'it''s'\n")).isEqualTo("it's");
        assertThat(ItemTitles.of("pages:\n  - title: Page 1\n")).isNull();
        assertThat(ItemTitles.of("title: Plain # a comment\n")).isEqualTo("Plain");
        assertThat(ItemTitles.of(null)).isNull();
    }

    @Test
    void writesTheTitleBackOnlyWhereThereIsOne() {
        assertThat(ItemTitles.with("notebook: a\ntitle: Old\ncells: []\n", "New \"one\"")).isEqualTo("notebook: a\ntitle: \"New \\\"one\\\"\"\ncells: []\n");
        assertThat(ItemTitles.with("notebook: a\n", "New")).isEqualTo("notebook: a\n");
        assertThat(ItemTitles.of(ItemTitles.with("title: Old\n", "A \\ B"))).isEqualTo("A \\ B");
    }
}
