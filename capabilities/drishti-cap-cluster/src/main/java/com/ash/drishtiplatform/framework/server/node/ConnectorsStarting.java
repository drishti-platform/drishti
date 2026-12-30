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

import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The readiness gate of the connectors still starting ({@code drishti.node.readiness.connectors}): a connector that waits for a module's
 * class, or one being started or restarted, is out of routing, and a page read of its kinds in that window finds no source (DRS-1001). So
 * readiness is DOWN while any is starting, for at most {@code connectors-wait-seconds} after the server's start; past it, readiness stops
 * waiting for them and the log names those still starting (a connector that never finishes its start must not keep a node out of service).
 */
public final class ConnectorsStarting implements ReadinessGate {

    private static final Logger LOG = LoggerFactory.getLogger(ConnectorsStarting.class);

    private final Supplier<List<String>> starting;
    private final Supplier<Integer> boundSeconds;
    private final LongSupplier nanos;
    private final long since;
    private volatile boolean gaveUp;

    public ConnectorsStarting(Supplier<List<String>> starting, Supplier<Integer> boundSeconds, LongSupplier nanos) {
        this.starting = starting;
        this.boundSeconds = boundSeconds;
        this.nanos = nanos;
        this.since = nanos.getAsLong();
    }

    @Override
    public String name() {
        return "connectors";
    }

    @Override
    public String kind() {
        return "connectors";
    }

    @Override
    public List<String> waitingFor() {
        if (gaveUp) {
            return List.of();
        }
        List<String> now = starting.get();
        if (now.isEmpty()) {
            return List.of();
        }
        if (nanos.getAsLong() - since > boundSeconds.get() * 1_000_000_000L) {
            gaveUp = true;
            LOG.warn("readiness stopped waiting for connectors still starting after {} s (drishti.node.readiness.connectors-wait-seconds): {}",
                    boundSeconds.get(), now);
            return List.of();
        }
        return List.of("connectors: still starting " + String.join(", ", now));
    }
}
