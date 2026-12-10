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
package com.ash.drishtiplatform.framework.server.bi.runs;

import com.ash.drishtiplatform.framework.server.analytics.host.runs.RunsProperties;
import com.ash.drishtiplatform.framework.server.net.RunCluster;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The BI runs' lease loop on a Drishti*net cluster (docs/architecture/ARCHITECTURE.md §28 › BI runs, section 13): every {@code lease.renew} this node
 * renews its runs' leases and, in a cluster, adopts the runs of a dead node whose lease lapsed (a shared identity database: one conditional update decides
 * the winner). The cluster's side ({@link RunCluster}: who is alive, who owns a model) knows nothing of runs.
 */
public final class RunLeases implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(RunLeases.class);

    private final RunCluster cluster;
    private final RunService runs;
    private final RunsProperties props;
    private volatile Thread loop;

    public RunLeases(RunCluster cluster, RunService runs, RunsProperties props) {
        this.cluster = cluster;
        this.runs = runs;
        this.props = props;
    }

    /** Starts the lease loop: every {@code lease.renew} this node renews its runs' leases and, in a cluster, adopts the runs of dead nodes. */
    public RunLeases start() {
        Duration every = props.lease().renew();
        loop = Thread.ofVirtual().name("bi-runs-leases").start(() -> {
            while (!Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(every.toMillis());
                    runs.renewLeases();
                    if (cluster.on()) {
                        runs.adoptOrphans(cluster::alive, cluster::owner);
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (RuntimeException e) {
                    LOG.warn("BI runs: the lease loop failed once: {}", e.getMessage());
                }
            }
        });
        return this;
    }

    @Override
    public void close() {
        Thread t = loop;
        if (t != null) {
            t.interrupt();
        }
    }
}
