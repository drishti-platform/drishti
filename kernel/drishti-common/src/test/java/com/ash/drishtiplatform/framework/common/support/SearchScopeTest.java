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
package com.ash.drishtiplatform.framework.common.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The one rule every lake connector (Delta, Iceberg, the file store) uses to decide which kinds the search index holds. */
@Tag("kernel")
class SearchScopeTest {

    @Test
    void noLayoutIndexesEveryKindButTheBulkOnes() {
        SearchScope s = new SearchScope(Map.of("root", "/x", "layout.trade.columns", "BOOK"));
        assertThat(s.indexed("trade")).isTrue();
        assertThat(s.indexed("counterparty")).isTrue();
        for (String bulk : SearchScope.BULK_KINDS) {
            assertThat(s.indexed(bulk)).as(bulk).isFalse();
        }
    }

    @Test
    void aSearchOrTypeAheadKeyMakesTheLayoutDecide() {
        SearchScope s = new SearchScope(Map.of("layout.trade.search", "true", "layout.party.type-ahead", "NAME,LEI", "layout.gone.search", "false"));
        assertThat(s.indexed("trade")).isTrue();
        assertThat(s.indexed("party")).isTrue();
        assertThat(s.typeAhead("party")).containsExactly("NAME", "LEI");
        assertThat(s.indexed("gone")).isFalse();
        assertThat(s.indexed("other")).isFalse();
        assertThat(s.indexed("pnl-vector")).isFalse();
    }

    @Test
    void anExplicitSearchTrueIndexesABulkKind() {
        assertThat(new SearchScope(Map.of("layout.pnl-vector.search", "true")).indexed("pnl-vector")).isTrue();
    }

    @Test
    void theScopeOfAConnectorFollowsItsPlugin() {
        Map<String, String> settings = Map.of("layout.party.title", "NAME", "layout.trade.search", "false");
        assertThat(SearchScope.of("files", settings).orElseThrow().indexed("party")).isTrue();          // the file store: a title is type-ahead
        assertThat(SearchScope.of("lake", settings).orElseThrow().indexed("party")).isFalse();          // the lake: the layout decides, party not named
        assertThat(SearchScope.of("delta", settings).orElseThrow().indexed("trade")).isFalse();
        assertThat(SearchScope.of("kafka", settings)).isEmpty();
    }
}
