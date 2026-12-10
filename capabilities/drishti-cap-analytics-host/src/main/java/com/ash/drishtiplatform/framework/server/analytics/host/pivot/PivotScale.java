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
package com.ash.drishtiplatform.framework.server.analytics.host.pivot;

import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.bicompute.cluster.ClusterRoute;
import com.ash.drishtiplatform.framework.bicompute.rollup.AggregateAwareness;
import com.ash.drishtiplatform.framework.bicompute.rollup.RollupSource;
import com.ash.drishtiplatform.framework.bicompute.rollup.Rollups;
import com.ash.drishtiplatform.framework.bicompute.scale.Progressive;
import com.ash.drishtiplatform.framework.bicompute.scale.ScanRates;
import com.ash.drishtiplatform.framework.server.net.PeerCalls;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;

/** The pivot engine's scale hooks as the controllers need them (rollups, aggregate awareness, progressive answers, scan rates, the cluster route, the timer), with the cluster as the route sees it. Moved out of the scale configuration (W5.3 step 9); the configuration builds it. */
/** The scale hooks, as the controllers need them. */
public record PivotScale(Rollups rollups, AggregateAwareness awareness, Progressive progressive, ScanRates rates, ClusterRoute cluster,
        Map<String, RollupSource> parted, ScheduledExecutorService timer) implements AutoCloseable {
    @Override
    public void close() {
        timer.shutdownNow();
        rollups.close();
    }

/** The identity rollups read as: every row (a rollup answers only a person who reads every row and field). */
    public static final Principal SYSTEM = new Principal("system:pivot-rollups", List.of("admin"));

    /** The cluster as the route sees it: the live members (this one included, sorted), asked over {@code POST /api/v1/net/pivot/partials}. */
    public static ClusterRoute.Peers peers(PeerCalls calls, ObjectMapper json) {
        return new ClusterRoute.Peers() {
            @Override
            public String self() {
                return calls == null ? "" : calls.self();
            }

            @Override
            public List<String> nodes() {
                if (calls == null || !calls.clustered()) {
                    return List.of();
                }
                List<String> all = new ArrayList<>(calls.peers());
                all.add(calls.self());
                all.sort(String::compareTo);
                return all;
            }

            @Override
            @SuppressWarnings("unchecked")
            public Map<String, Object> ask(Viewer v, String node, Map<String, Object> request, long timeoutMs) throws Exception {
                if (!(v.principal() instanceof Principal p)) {
                    throw new IllegalStateException("no person to ask node " + node + " for");
                }
                byte[] body = json.writeValueAsBytes(request);
                PeerCalls.Answer a = calls.call(node, "POST", "/api/v1/net/pivot/partials", body, p, Duration.ofMillis(timeoutMs));
                if (a.status() != 200) {
                    throw new IllegalStateException("node " + node + " answered " + a.status() + ": " + (a.body().length() > 300
                            ? a.body().substring(0, 300) : a.body()));
                }
                return json.readValue(a.body().getBytes(StandardCharsets.UTF_8), Map.class);
            }
        };
    }
}
