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
package com.ash.drishtiplatform.framework.server.dataload;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.framework.server.TestJobs;
import com.ash.drishtiplatform.framework.server.TestRun;
import com.ash.drishtiplatform.lake.inbox.DataInbox;
import com.ash.drishtiplatform.lake.inbox.DataLoadSettings;
import com.ash.drishtiplatform.lake.inbox.LoadRunner;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The data inbox's cycles are a job of the node's scheduler on each node, from fire to fire; off, the job goes. */
@Tag("kernel")
class InboxJobTest {

    static DataLoadSettings settings(Path dir, Duration interval) {
        return new DataLoadSettings(false, dir.toString(), interval, 30, null, null, "256m", Duration.ofMinutes(5), 0.0, false, 30, null, null, false, null,
                null, com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime());
    }

    @Test
    void theCyclesAreAJobFromFireToFireTheFirstAfterAMinuteAtMost() {
        JobDefinition ten = DataLoadConfiguration.inboxJob(settings(TestRun.temp("inbox-def"), Duration.ofMinutes(10)));
        assertThat(ten.where()).isEqualTo(JobDefinition.Where.EVERY_NODE);
        assertThat(ten.when().every()).isEqualTo(Duration.ofMinutes(10));
        assertThat(ten.when().first()).isEqualTo(Duration.ofMinutes(1));
        assertThat(ten.when().fixedRate()).as("from fire to fire, as the inbox's own clock").isTrue();
        assertThat(DataLoadConfiguration.inboxJob(settings(TestRun.temp("inbox-def2"), Duration.ofSeconds(20))).when().first()).isEqualTo(Duration.ofSeconds(20));
    }

    @Test
    void onTheJobFiresTheInboxAndOffItGoes() throws Exception {
        Instant now = Instant.parse("2027-02-01T12:00:00Z");
        Path dir = TestRun.temp("inbox-job");
        DataLoadSettings s = settings(dir.resolve("inbox"), Duration.ofMinutes(10));
        DataInbox inbox = new DataInbox(s, "node-a", java.time.Clock.systemUTC(), ZoneId.of("UTC"), name -> null,
                (config, extra, log) -> new LoadRunner.Result(0, false, ""), l -> { }, null);
        try (TestJobs t = new TestJobs(dir, now)) {
            DataLoadConfiguration.drive(inbox, s, t.jobs);
            assertThat(inbox.driven()).isTrue();
            assertThat(t.jobs.next(DataLoadConfiguration.INBOX_JOB)).contains(now.plus(Duration.ofMinutes(1)));
            t.runDueAt(now.plus(Duration.ofMinutes(1)));
            assertThat(t.states(DataLoadConfiguration.INBOX_JOB)).containsExactly("done");
            assertThat(t.jobs.next(DataLoadConfiguration.INBOX_JOB)).contains(now.plus(Duration.ofMinutes(11)));
            DataLoadConfiguration.undrive(inbox, t.jobs);
            assertThat(inbox.started()).isFalse();
            assertThat(t.jobs.list()).isEmpty();
        } finally {
            inbox.stop();
        }
    }
}
