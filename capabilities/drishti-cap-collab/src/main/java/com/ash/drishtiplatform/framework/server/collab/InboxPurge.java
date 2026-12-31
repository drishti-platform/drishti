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
package com.ash.drishtiplatform.framework.server.collab;

import com.ash.drishtiplatform.framework.identity.collab.CollabProperties;
import com.ash.drishtiplatform.framework.identity.collab.InboxStore;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Removes inbox rows older than {@code drishti.collab.inbox.keep-days} (the per-user cap {@code inbox.keep} still applies). Runs at
 * a minute after start and then every {@code drishti.collab.retention.interval}, as the job {@value #JOB} of the node's scheduler on each node. Inbox rows are pointers, not records: removing one loses no
 * comment, share or hold-relevant content.
 */
public final class InboxPurge implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(InboxPurge.class);

    private final InboxStore store;
    private final CollabProperties props;
    private final Clock clock;
    /** The purge's job (Drishti Jobs). */
    public static final String JOB = "host/inbox-purge";
    private AutoCloseable job;

    public InboxPurge(InboxStore store, CollabProperties props, Clock clock) {
        this.store = store;
        this.props = props;
        this.clock = clock;
    }

    /** One pass now; returns how many rows were removed. */
    public int run() {
        int removed = store.purgeBefore(clock.instant().minus(Duration.ofDays(props.inbox().keepDays())));
        if (removed > 0) {
            LOG.info("inbox: removed {} rows older than {} days (drishti.collab.inbox.keep-days)", removed, props.inbox().keepDays());
        }
        return removed;
    }

    /** Registers the purge on the node's scheduler (a no-op when collaboration is off or there is no scheduler). */
    public synchronized void start(com.ash.drishtiplatform.framework.jobs.JobService jobs) {
        if (job != null || !props.enabled() || jobs == null) {
            return;
        }
        job = jobs.everyOnEachNode(JOB, "Inbox: remove rows past keep-days", Duration.ofMillis(Math.max(1000, props.retention().interval().toMillis())),
                Duration.ofMinutes(1), () -> {
                    try {
                        run();
                    } catch (RuntimeException e) {
                        LOG.warn("inbox purge failed: {}", e.toString());
                        throw e;
                    }
                });
    }

    @Override
    public synchronized void close() {
        if (job != null) {
            try {
                job.close();
            } catch (Exception e) {
                LOG.debug("inbox purge job: {}", e.toString());
            }
            job = null;
        }
    }
}
