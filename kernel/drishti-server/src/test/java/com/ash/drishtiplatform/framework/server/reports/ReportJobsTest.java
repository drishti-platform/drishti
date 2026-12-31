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
package com.ash.drishtiplatform.framework.server.reports;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.api.kernel.preview.JobView;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.FilePreferenceStore;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.jobs.run.JobSettings;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunJournal;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The sweep for due reports is a job of the node's scheduler: every tick, on each node; a sweep starts the due reports; it goes with the service. */
@Tag("kernel")
class ReportJobsTest {

    @TempDir Path dir;

    static final AuditLog QUIET = new AuditLog() {
        @Override
        public void recordAllOrThrow(java.util.List<com.ash.drishtiplatform.framework.identity.AuditLog.Event> events) {
            recordAll(events);
        }

        @Override
        public void record(String actor, String action, String subject, String detail) {
        }

        @Override
        public List<Event> recent(int limit, String subject) {
            return List.of();
        }
    };

    @Test
    void theSweepIsAJobEveryTickAndStartsADueReport() throws Exception {
        Clock clock = Clock.fixed(Instant.parse("2027-02-01T12:00:00Z"), ZoneOffset.UTC);
        RunExecutor executor = new RunExecutor(new RunJournal(dir.resolve("jobs"), "n1", clock, Duration.ofDays(7)), JobSettings.DEFAULTS, clock).recover();
        JobService jobs = new JobService(new JobService.Ports(() -> "n1", job -> false, JobService.PauseLedger.inMemory(clock), (a, j, b, n, r) -> { }, null,
                d -> Optional.empty()), executor, JobService.Budgets.DEFAULTS, clock).startWithoutThread();
        FilePreferenceStore store = new FilePreferenceStore(dir.resolve("prefs"), 65_536, 50);
        ReportProperties props = new ReportProperties(true, dir.resolve("out").toString(), null, null, Duration.ofSeconds(45), null);
        ReportService reports = new ReportService(store, null, new com.ash.drishtiplatform.framework.engine.time.BusinessDates(
                new com.ash.drishtiplatform.framework.engine.time.BusinessDateProperties("USNY", "America/New_York", null, null), clock), null, QUIET, props, false);
        try {
            JobDefinition d = ReportService.definition(props, false);
            assertThat(d.where()).as("a store of each node's own: each node looks at its own").isEqualTo(JobDefinition.Where.EVERY_NODE);
            assertThat(ReportService.definition(props, true).where()).as("a shared store: one node looks").isEqualTo(JobDefinition.Where.CLUSTER_ONCE);
            assertThat(d.when().every()).isEqualTo(Duration.ofSeconds(45));
            reports.scheduleOn(jobs, false);
            assertThat(jobs.list()).extracting(JobView::id).containsExactly(ReportService.JOB);
            assertThat(jobs.next(ReportService.JOB)).contains(Instant.parse("2027-02-01T12:00:45Z"));

            store.put("alice", ReportService.NS, "eod", new ObjectMapper().readTree("{\"query\":\"TRD\",\"schedule\":\"daily 18:00\",\"enabled\":true,"
                    + "\"nextRun\":\"2020-01-01T00:00:00Z\"}"));
            assertThat(reports.tick()).as("the due report is started").isEqualTo(1);
            for (int i = 0; i < 200 && store.get("alice", ReportService.NS, "eod").orElseThrow().path("runs").isEmpty(); i++) {
                Thread.sleep(25);
            }
            assertThat(store.get("alice", ReportService.NS, "eod").orElseThrow().path("runs").get(0).path("trigger").asText()).isEqualTo("schedule");
        } finally {
            reports.close();
            assertThat(jobs.list()).as("the sweep goes with the service").isEmpty();
            jobs.close();
            executor.close();
        }
    }

    @Test
    void reportsOffOrNoSchedulerRegisterNothing() {
        Clock clock = Clock.fixed(Instant.parse("2027-02-01T12:00:00Z"), ZoneOffset.UTC);
        ReportService off = new ReportService(null, null, null, null, QUIET, new ReportProperties(false, dir.toString(), null, null, null, null), false);
        RunExecutor executor = new RunExecutor(new RunJournal(dir.resolve("jobs"), "n1", clock, Duration.ofDays(7)), JobSettings.DEFAULTS, clock).recover();
        JobService jobs = new JobService(new JobService.Ports(() -> "n1", job -> false, JobService.PauseLedger.inMemory(clock), (a, j, b, n, r) -> { }, null,
                d -> Optional.empty()), executor, JobService.Budgets.DEFAULTS, clock).startWithoutThread();
        try {
            off.scheduleOn(jobs, true);
            new ReportService(null, null, null, null, QUIET, new ReportProperties(true, dir.toString(), null, null, null, null), false).scheduleOn(null, true);
            assertThat(jobs.list()).isEmpty();
        } finally {
            jobs.close();
            executor.close();
        }
    }
}
