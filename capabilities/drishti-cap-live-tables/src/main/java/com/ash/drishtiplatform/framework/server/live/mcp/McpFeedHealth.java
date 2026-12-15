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
package com.ash.drishtiplatform.framework.server.live.mcp;

import com.ash.drishtiplatform.api.engine.Health;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The health of the MCP feeds of this host (the owner's rule: every engine, pack and connector has {@code health()}): up when every feed that is
 * on is live or nothing is on; degraded, with one reason per feed, when a feed is waiting or stale; a feed that is off by configuration is not a
 * fault and is listed by {@link #describe} only. Words only: no tool, cursor or address.
 */
public final class McpFeedHealth {

    private final McpFeeds feeds;

    public McpFeedHealth(McpFeeds feeds) {
        this.feeds = feeds;
    }

    public Health health() {
        Instant now = Instant.now();
        List<String> why = new ArrayList<>();
        feeds.feeds().forEach((name, f) -> {
            if ("waiting".equals(f.state()) || "stale".equals(f.state())) {
                why.add(name + " is " + f.state() + (f.reason() == null ? "" : ": " + f.reason()));
            }
        });
        return why.isEmpty() ? Health.up(now) : Health.degraded(now, String.join("; ", why));
    }

    /** Each feed this host has opened: {@code {state, since?, reason?}} by its source name. */
    public Map<String, Object> describe() {
        Map<String, Object> out = new LinkedHashMap<>();
        feeds.feeds().forEach((name, f) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("state", f.state());
            if (f.reason() != null) {
                m.put("reason", f.reason());
            }
            out.put(name, m);
        });
        return out;
    }
}
