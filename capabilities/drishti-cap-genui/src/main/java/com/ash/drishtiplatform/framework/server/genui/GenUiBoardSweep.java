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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The expiry sweep of the board store: every few minutes the boards whose time passed are removed and each removal is recorded
 * ({@code genui.expire}). It is the job {@value #JOB} of the node's scheduler, on each node.
 */
public final class GenUiBoardSweep implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(GenUiBoardSweep.class);

    private final GenUiBoards boards;
    private final GenUiAudit audit;
    /** The sweep's job (Drishti Jobs). */
    public static final String JOB = "host/genui-board-sweep";
    private final AutoCloseable job;

    /** @param jobs the node's scheduler: the sweep runs every {@code minutes} (at least one) after the end of the last; null runs it only when asked */
    public GenUiBoardSweep(GenUiBoards boards, GenUiAudit audit, int minutes, com.ash.drishtiplatform.framework.jobs.JobService jobs) {
        this.boards = boards;
        this.audit = audit;
        java.time.Duration every = java.time.Duration.ofMinutes(Math.max(1, minutes));
        this.job = jobs == null ? null : jobs.everyOnEachNode(JOB, "GenUI: remove expired boards", every, every, this::sweep);
    }

    /** One sweep (also called by tests): how many boards it removed. */
    public int sweep() {
        try {
            var gone = boards.purgeExpired();
            gone.forEach(audit::expire);
            return gone.size();
        } catch (RuntimeException e) {
            LOG.warn("genui boards: the expiry sweep failed ({}); the next one tries again", e.toString());
            return 0;
        }
    }

    @Override
    public void close() {
        if (job != null) {
            try {
                job.close();
            } catch (Exception e) {
                LOG.debug("genui board sweep job: {}", e.toString());
            }
        }
    }
}
