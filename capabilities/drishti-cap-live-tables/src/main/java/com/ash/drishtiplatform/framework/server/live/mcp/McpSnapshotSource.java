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

import com.ash.drishtiplatform.rachana.live.spi.SnapshotSource;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The state view of an MCP feed as a live table's snapshot (the whole tier): the rows the follower holds, read from the stream's own state view
 * ({@code mode: state}) when it opens. A state view over SAJHA's row or byte cap is refused in words ("the feed has N keys; M can be read"), never
 * shown partial. A feed that is off or unreachable gives the rows it holds, none at first; {@link McpLiveStream#feed()} says why. The engine tests
 * every row read again, so the pushed-down filter is not used.
 */
public final class McpSnapshotSource implements SnapshotSource {

    private final McpLiveStream stream;

    McpSnapshotSource(McpLiveStream stream) {
        this.stream = stream;
    }

    @Override
    public Tier tier() {
        return Tier.WHOLE;
    }

    @Override
    public void read(Object filter, Consumer<Map<String, Object>> sink) throws Exception {
        for (Map<String, Object> row : stream.snapshot()) {
            sink.accept(row);
        }
    }
}
