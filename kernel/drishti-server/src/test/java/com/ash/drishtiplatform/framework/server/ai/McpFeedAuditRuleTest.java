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
package com.ash.drishtiplatform.framework.server.ai;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.ai.api.McpGateway.AuditRecord;
import com.ash.drishtiplatform.framework.server.live.mcp.McpFeeds;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The access log keeps the MCP calls of people and the feeds' opens, closes and failures, not every successful read of a live feed (A6 fix 10). */
@Tag("kernel")
class McpFeedAuditRuleTest {

    private static AuditRecord record(String user, String tool, String outcome) {
        return new AuditRecord(user, user, "sajha", tool, 10, 10, outcome, 5);
    }

    @Test
    void aFeedsSuccessfulReadIsNotRecordedButItsOpensClosesAndFailuresAre() {
        assertThat(AiConfiguration.recorded(record("mcp-feeds", "sajha_stream_read", "ok"))).isFalse();
        assertThat(AiConfiguration.recorded(record("mcp-feeds", "sajha_stream_read", "timeout"))).isTrue();
        assertThat(AiConfiguration.recorded(record("mcp-feeds", "sajha_stream_close", "ok"))).isTrue();
        assertThat(AiConfiguration.recorded(record("mcp-feeds", "fx_quotes_stream", "ok"))).isTrue();
        assertThat(AiConfiguration.recorded(record("ann", "sajha_stream_read", "ok"))).as("a person's own call").isTrue();
    }

    @Test
    void theHostIdentityIsOneWordOnBothSides() {
        assertThat(AiConfiguration.MCP_FEEDS_HOST).isEqualTo(McpFeeds.HOST_USER);
    }
}
