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

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The expiry sweep of the board store: every few minutes the boards whose time passed are removed and each removal is recorded ({@code genui.expire}). */
public final class GenUiBoardSweep implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(GenUiBoardSweep.class);

    private final GenUiBoards boards;
    private final GenUiAudit audit;
    private final ScheduledExecutorService worker = Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().name("drishti-genui-sweep").factory());

    public GenUiBoardSweep(GenUiBoards boards, GenUiAudit audit, int minutes) {
        this.boards = boards;
        this.audit = audit;
        int every = Math.max(1, minutes);
        worker.scheduleWithFixedDelay(this::sweep, every, every, TimeUnit.MINUTES);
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
        worker.shutdownNow();
    }
}
