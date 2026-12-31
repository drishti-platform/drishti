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
package com.ash.drishtiplatform.framework.identity.design;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Deletes expired Designs now and then ({@code drishti.builder.designs.sweep-interval}), as the job {@value #JOB} of the node's scheduler on
 * each node; a failed sweep is logged, fails its run, and is tried again next time.
 */
public final class DesignSweeper implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(DesignSweeper.class);
    /** The sweep's job (Drishti Jobs). */
    public static final String JOB = "host/design-sweep";
    private final AutoCloseable job;

    /** @param jobs the node's scheduler: a sweep every {@code every} (at least a second) after the end of the last; null sweeps never */
    public DesignSweeper(DesignService designs, Duration every, com.ash.drishtiplatform.framework.jobs.JobService jobs) {
        Duration period = Duration.ofMillis(Math.max(1_000L, every.toMillis()));
        this.job = jobs == null ? null : jobs.everyOnEachNode(JOB, "Designs: delete the expired ones", period, period, () -> {
            try {
                designs.sweep();
            } catch (RuntimeException e) {
                LOG.warn("design sweep failed: {}", e.toString());
                throw e;
            }
        });
    }

    @Override
    public void close() {
        if (job != null) {
            try {
                job.close();
            } catch (Exception e) {
                LOG.debug("design sweep job: {}", e.toString());
            }
        }
    }
}
