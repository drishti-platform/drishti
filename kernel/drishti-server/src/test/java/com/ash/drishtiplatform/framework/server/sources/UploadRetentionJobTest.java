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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ash.drishtiplatform.framework.server.TestJobs;
import com.ash.drishtiplatform.framework.server.TestRun;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The upload retention pass is a job of the node's scheduler on each node: ten minutes after the server is ready, then a day after each run. */
@Tag("kernel")
class UploadRetentionJobTest {

    @Test
    void thePassIsAJobTenMinutesAfterReadyThenDaily() throws Exception {
        Instant now = Instant.parse("2027-02-01T12:00:00Z");
        UploadsController uploads = mock(UploadsController.class);
        try (TestJobs t = new TestJobs(TestRun.temp("upload-retention"), now)) {
            UploadRetention r = new UploadRetention(uploads, null);
            r.register(t.jobs);
            assertThat(t.jobs.next(UploadRetention.JOB)).contains(now.plus(Duration.ofMinutes(10)));
            t.runDueAt(now.plus(Duration.ofMinutes(10)));
            verify(uploads, times(1)).sweep();
            assertThat(t.jobs.next(UploadRetention.JOB)).contains(now.plus(Duration.ofMinutes(10)).plus(Duration.ofDays(1)));
            r.stop();
            assertThat(t.jobs.list()).isEmpty();
        }
    }
}
