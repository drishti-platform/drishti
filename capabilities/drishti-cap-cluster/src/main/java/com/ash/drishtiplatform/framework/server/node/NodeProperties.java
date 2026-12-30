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
package com.ash.drishtiplatform.framework.server.node;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * This server as one node of a cluster (CLUSTER_GUIDE.md sections 9.1 and 4.6, CD1 and CD2, 2.9.7), {@code drishti.node.*}: what its
 * readiness waits for, and how the drain before a stop decides that the node is safe to stop.
 *
 * @param readiness what {@code /actuator/health/readiness} waits for
 * @param drain the drain before a stop
 */
@ConfigurationProperties("drishti.node")
public record NodeProperties(Readiness readiness, Drain drain) {

    public NodeProperties {
        readiness = readiness == null ? new Readiness(null, null, null, null, null, null) : readiness;
        drain = drain == null ? new Drain(null, null, null) : drain;
    }

    /** The defaults (tests). */
    public static NodeProperties defaults() {
        return new NodeProperties(null, null);
    }

    /**
     * What readiness waits for (each true by default). Liveness never waits for any of it.
     *
     * @param enabled false: readiness is Spring's alone (up once the server has started)
     * @param joining DOWN while this node joins Drishti*net (it has not had its peers' digests yet; at most routing.yaml's join-grace)
     * @param engines DOWN while an enabled engine's (VaR, exposure) newest business date is not open here; the check starts opening it.
     *     A date that cannot be opened (refused, or its load failed) is not waited for: the engine answers from the date before or says why
     * @param shards DOWN while a shard this member owns of a date in use is not ready here (VaR sharding)
     * @param connectors DOWN while a connector is still starting: one that waits for a module's class, or one being started or restarted
     *     right now; a read of its kinds in that window would find no source. Failed connectors are not waited for (the retry board has them)
     * @param connectorsWaitSeconds the most readiness waits for starting connectors after the server's start (120 s); then it stops waiting
     *     for them and logs which were still starting
     */
    public record Readiness(Boolean enabled, Boolean joining, Boolean engines, Boolean shards, Boolean connectors, Integer connectorsWaitSeconds) {
        public Readiness {
            enabled = enabled == null || enabled;
            joining = joining == null || joining;
            engines = engines == null || engines;
            shards = shards == null || shards;
            connectors = connectors == null || connectors;
            connectorsWaitSeconds = connectorsWaitSeconds == null || connectorsWaitSeconds < 0 ? 120 : connectorsWaitSeconds;
        }
    }

    /**
     * The drain before a stop.
     *
     * @param settleSeconds after its drain, how long Drishti*net needs before no peer forwards work here any more (the drained flag reaches
     *     every peer within a few gossip rounds; 5 s): only then is the forwarding part safe to stop
     * @param onStop the server drains itself when it is stopped (SIGTERM: a service stop, docker stop, Ctrl+C), before its graceful shutdown
     * @param onStopWaitSeconds how long that drain waits for safeToStop before the stop goes on anyway (90 s)
     */
    public record Drain(Integer settleSeconds, Boolean onStop, Integer onStopWaitSeconds) {
        public Drain {
            settleSeconds = settleSeconds == null || settleSeconds < 0 ? 5 : settleSeconds;
            onStop = onStop == null || onStop;
            onStopWaitSeconds = onStopWaitSeconds == null || onStopWaitSeconds < 0 ? 90 : onStopWaitSeconds;
        }
    }
}
