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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.ai.api.McpClient;
import com.ash.drishtiplatform.ai.api.McpGateway;
import com.ash.drishtiplatform.ai.api.McpRegistry;
import com.ash.drishtiplatform.ai.api.McpServerConfig;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.live.mcp.McpFeeds;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * {@code describe_data} says the state of the feed behind a live table (A6 D7): {@code feed: {state, since?}} for a table named after an MCP feed that a
 * server file declares; nothing for any other table; never an event, a row or a reason that names a tool.
 */
@Tag("kernel")
class GenUiFeedStateTest {

    private static final List<GenUiData.Col> COLS = List.of(new GenUiData.Col("symbol", "text", null, null, false, null), new GenUiData.Col("last", "number", null, null, false, null));

    @SuppressWarnings("unchecked")
    private static Map<String, Object> first(GenUiData data) {
        Map<String, Object> out = new GenUiTables(data, true).list(new Principal("ann", List.of("trader")), null, null, null);
        return (Map<String, Object>) ((List<?>) out.get("tables")).get(0);
    }

    @Test
    void aTableWithAFeedStateSaysItAndOneWithoutSaysNothing() {
        assertThat(first(who -> List.of(new GenUiData.Table("fx_quotes", "FX quotes", null, null, true, false, null, false, COLS,
                new GenUiData.Feed("stale", "2026-12-14T10:00:00Z"))))).containsEntry("feed", Map.of("state", "stale", "since", "2026-12-14T10:00:00Z"));
        assertThat(first(who -> List.of(new GenUiData.Table("fx_quotes", "FX quotes", null, null, true, false, null, false, COLS,
                new GenUiData.Feed("off", null))))).containsEntry("feed", Map.of("state", "off"));
        assertThat(first(who -> List.of(new GenUiData.Table("trade", "Trades", null, null, true, true, "trading", false, COLS)))).doesNotContainKey("feed");
    }

    @Test
    void theFeedOfATableNamedAfterAnMcpFeedComesFromTheHostsFeeds() {
        McpGateway gateway = Mockito.mock(McpGateway.class);
        McpRegistry registry = Mockito.mock(McpRegistry.class);
        Mockito.when(gateway.registry()).thenReturn(registry);
        McpServerConfig c = new McpServerConfig("sajha", "streamable-http", true, "https://sajha.example", Map.of(), null, List.of(),
                Map.of("streams.enabled", "false", "streams.tables.fx-quotes.tool", "fx_quotes_stream"));
        Mockito.when(registry.entries()).thenReturn(List.of(new McpRegistry.Entry(c, Mockito.mock(McpClient.class), null, null)));
        McpFeeds on = new McpFeeds(() -> gateway, true);
        GenUiData.Feed f = GenUiConfiguration.feedOf(on, "fx-quotes");
        assertThat(f).isNotNull();
        assertThat(f.state()).isEqualTo("off");                       // streams.enabled is false: the table says off, in words, and nothing was called
        assertThat(f.since()).isNull();
        assertThat(GenUiConfiguration.feedOf(on, "trade")).as("a table no file declares has no feed state").isNull();
        assertThat(GenUiConfiguration.feedOf(new McpFeeds(() -> gateway, false), "fx-quotes")).as("MCP off: no file is read, no state known").isNull();
        assertThat(GenUiConfiguration.feedOf(null, "fx-quotes")).isNull();
        Mockito.verify(gateway, Mockito.never()).callTool(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any());
        on.close();
    }

    @Test
    void aPlainTableThatSharesAFeedsNameSaysNothing() {
        java.util.function.Function<String, GenUiData.Feed> feeds = name -> new GenUiData.Feed("live", null);
        assertThat(GenUiLiveData.feedOf(feeds, true, "fx-quotes")).isNotNull();
        assertThat(GenUiLiveData.feedOf(feeds, false, "fx-quotes")).as("a table that is not live").isNull();
        assertThat(GenUiLiveData.feedOf(null, true, "fx-quotes")).isNull();
    }
}
