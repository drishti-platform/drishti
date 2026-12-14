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
package com.ash.drishtiplatform.framework.server.analytics.host.mq;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.model.mq.ModelQuery;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * Another Java node, as the standing queries reach it (in process in the tests; over HTTP between servers). The node that owns a model's shard is
 * chosen by {@link com.ash.drishtiplatform.framework.server.shard.ShardDirectory}.
 */
public interface ShardPeer {
    String name();

    boolean alive();

    /** Holds a subscription there under the given id (the forwarding node keeps the id, so it survives a move). */
    Map<String, Object> subscribe(Principal p, ModelQuery q, Duration throttle, String deliver, String id);

    List<StandingQueries.Event> poll(List<String> ids);

    List<StandingQueries.Event> status(List<String> ids);

    void unsubscribe(Principal p, String id);
}
