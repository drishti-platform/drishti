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
package com.ash.drishtiplatform.framework.server.sources;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.ash.drishtiplatform.framework.jobs.JobService;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * The daily retention pass of the upload space ({@link UploadsController#sweep()}): a notice to the owner first, a deletion only after the grace.
 * It is the job {@value #JOB} of the node's scheduler, on each node: ten minutes after the server is ready, then a day after the end of each run.
 */
@Component
public class UploadRetention {

    private static final Logger LOG = LoggerFactory.getLogger(UploadRetention.class);
    /** The pass's job (Drishti Jobs). */
    public static final String JOB = "host/upload-retention";

    private final UploadsController uploads;
    private final ObjectProvider<JobService> jobs;
    private AutoCloseable job;

    @Autowired
    UploadRetention(UploadsController uploads, ObjectProvider<JobService> jobs) {
        this.uploads = uploads;
        this.jobs = jobs;
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        register(jobs.getIfAvailable());
    }

    void register(JobService scheduler) {
        if (scheduler == null) {
            return;
        }
        job = scheduler.everyOnEachNode(JOB, "Uploads: retention pass", Duration.ofDays(1), Duration.ofMinutes(10), () -> {
            try {
                uploads.sweep();
            } catch (RuntimeException e) {
                LOG.warn("upload retention pass failed: {}", e.getClass().getSimpleName());
                throw e;
            }
        });
    }

    @PreDestroy
    void stop() throws Exception {
        if (job != null) {
            job.close();
        }
    }
}
