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

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.identity.collab.CollabProperties;
import com.ash.drishtiplatform.framework.identity.collab.FileInboxStore;
import com.ash.drishtiplatform.framework.identity.collab.Notice;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** {@code drishti.collab.inbox.keep-days}: rows older than it are removed by the scheduled purge (and by a manual run), newer ones stay. */
@Tag("kernel")
class InboxPurgeTest {

    @Test
    void rowsOlderThanKeepDaysAreRemoved() throws Exception {
        Instant now = Instant.parse("2026-10-05T09:00:00Z");
        FileInboxStore store = new FileInboxStore(com.ash.drishtiplatform.framework.server.TestRun.temp("inbox-purge"), 1000);
        store.add(new Notice(0, "ravi", now.minus(Duration.ofDays(200)), "share", "trade", "MX-1", null, "sh_1", null, null, "ann", null));
        store.add(new Notice(0, "ravi", now.minus(Duration.ofDays(181)), "share", "trade", "MX-2", null, "sh_2", null, null, "ann", null));
        store.add(new Notice(0, "ravi", now.minus(Duration.ofDays(10)), "share", "trade", "MX-3", null, "sh_3", null, null, "ann", null));
        store.add(new Notice(0, "sam", now.minus(Duration.ofDays(300)), "mention", "trade", "MX-4", null, null, "th_1", "cm_1", "ann", null));
        CollabProperties props = new CollabProperties(true, null, null, null, null, null, null, null, null, null, null,
                new CollabProperties.Inbox(1000, 180, null, null), null, null, null, null, null, null, null);
        InboxPurge purge = new InboxPurge(store, props, Clock.fixed(now, ZoneOffset.UTC));
        assertThat(purge.run()).isEqualTo(3);
        assertThat(store.list("ravi", null, false, 10, 0)).extracting(Notice::entityId).containsExactly("MX-3");
        assertThat(store.list("sam", null, false, 10, 0)).isEmpty();
        assertThat(purge.run()).isZero();
    }

    @Test
    void theScheduleDoesNotStartWhenCollaborationIsOff() throws Exception {
        FileInboxStore store = new FileInboxStore(com.ash.drishtiplatform.framework.server.TestRun.temp("inbox-purge-off"), 1000);
        CollabProperties off = new CollabProperties(false, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null);
        try (com.ash.drishtiplatform.framework.server.TestJobs t = new com.ash.drishtiplatform.framework.server.TestJobs(
                com.ash.drishtiplatform.framework.server.TestRun.temp("inbox-purge-off-jobs"), Instant.parse("2027-02-01T12:00:00Z"));
                InboxPurge purge = new InboxPurge(store, off, Clock.systemUTC())) {
            purge.start(t.jobs);
            org.assertj.core.api.Assertions.assertThat(t.jobs.list()).isEmpty();
        }
    }

    @Test
    void thePurgeIsAJobOnEachNodeAMinuteAfterTheStartThenEveryInterval() throws Exception {
        Instant now = Instant.parse("2027-02-01T12:00:00Z");
        FileInboxStore store = new FileInboxStore(com.ash.drishtiplatform.framework.server.TestRun.temp("inbox-purge-job"), 1000);
        store.add(new Notice(0, "ravi", now.minus(Duration.ofDays(400)), "share", "trade", "MX-1", null, "sh_1", null, null, "ann", null));
        CollabProperties props = new CollabProperties(true, null, null, null, null, null, null, null, null, null, null,
                new CollabProperties.Inbox(1000, 180, null, null), null, null, null, null, null, null, null);
        try (com.ash.drishtiplatform.framework.server.TestJobs t = new com.ash.drishtiplatform.framework.server.TestJobs(
                com.ash.drishtiplatform.framework.server.TestRun.temp("inbox-purge-jobs"), now);
                InboxPurge purge = new InboxPurge(store, props, t.clock)) {
            purge.start(t.jobs);
            assertThat(t.jobs.next(InboxPurge.JOB)).contains(now.plusSeconds(60));
            t.runDueAt(now.plusSeconds(60));
            assertThat(store.list("ravi", null, false, 10, 0)).isEmpty();
            assertThat(t.states(InboxPurge.JOB)).containsExactly("done");
            assertThat(t.jobs.next(InboxPurge.JOB)).as("then every retention interval (a day)").contains(now.plusSeconds(60).plus(Duration.ofDays(1)));
            purge.close();
            assertThat(t.jobs.list()).isEmpty();
        }
    }

    /** The collaboration retention is a job on each node only when some retention is set; the first a minute after the start. */
    @Test
    void theRetentionIsAJobOnlyWhenSomeRetentionIsSet() throws Exception {
        Instant now = Instant.parse("2027-02-01T12:00:00Z");
        CollabProperties none = new CollabProperties(true, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        CollabProperties kept = new CollabProperties(true, null, null, null, null, null, null, null, null, null, null, null, null, null,
                new CollabProperties.Retention(30, null, null), null, null, null, null);
        try (com.ash.drishtiplatform.framework.server.TestJobs t = new com.ash.drishtiplatform.framework.server.TestJobs(
                com.ash.drishtiplatform.framework.server.TestRun.temp("collab-purge-jobs"), now)) {
            var off = new com.ash.drishtiplatform.framework.server.collab.compliance.CollabPurge(none, null, null, null, null, null, null, null, t.clock);
            off.start(t.jobs);
            assertThat(t.jobs.list()).as("a default install keeps everything and runs nothing").isEmpty();
            var on = new com.ash.drishtiplatform.framework.server.collab.compliance.CollabPurge(kept, null, null, null, null, null, null, null, t.clock);
            on.start(t.jobs);
            assertThat(t.jobs.next(com.ash.drishtiplatform.framework.server.collab.compliance.CollabPurge.JOB)).contains(now.plusSeconds(60));
            on.close();
            assertThat(t.jobs.list()).isEmpty();
        }
    }
}
