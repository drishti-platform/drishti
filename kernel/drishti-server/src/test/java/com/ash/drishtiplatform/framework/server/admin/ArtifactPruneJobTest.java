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
package com.ash.drishtiplatform.framework.server.admin;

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

/** The archive prune is a job of the node's scheduler on each node: a minute after the start, then every interval; none at interval zero. */
@Tag("kernel")
class ArtifactPruneJobTest {

    @Test
    void thePruneIsAJobAMinuteAfterTheStartThenEveryIntervalAndNoneAtZero() throws Exception {
        Instant now = Instant.parse("2027-02-01T12:00:00Z");
        ArtifactService service = mock(ArtifactService.class);
        try (TestJobs t = new TestJobs(TestRun.temp("artifact-prune"), now)) {
            new ArtifactConfiguration.ArtifactPruner(service, Duration.ZERO, t.jobs).close();
            assertThat(t.jobs.list()).isEmpty();
            ArtifactConfiguration.ArtifactPruner pruner = new ArtifactConfiguration.ArtifactPruner(service, Duration.ofDays(1), t.jobs);
            assertThat(t.jobs.next(ArtifactConfiguration.ArtifactPruner.JOB)).contains(now.plusSeconds(60));
            t.runDueAt(now.plusSeconds(60));
            verify(service, times(1)).prune();
            assertThat(t.jobs.next(ArtifactConfiguration.ArtifactPruner.JOB)).contains(now.plusSeconds(60).plus(Duration.ofDays(1)));
            pruner.close();
            assertThat(t.jobs.list()).isEmpty();
        }
    }
}
