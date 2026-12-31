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

import com.ash.drishtiplatform.framework.engine.time.BusinessDateProperties;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.identity.FileAuditLog;
import com.ash.drishtiplatform.framework.identity.FilePreferenceStore;
import com.ash.drishtiplatform.framework.identity.FileUserStore;
import com.ash.drishtiplatform.framework.identity.IdentityProperties;
import com.ash.drishtiplatform.framework.identity.PasswordHasher;
import com.ash.drishtiplatform.framework.identity.UserService;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.jobs.run.JobSettings;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunJournal;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Scheduled reports on two nodes that read one store (a cluster on one PostgreSQL): the look for due reports runs on the owner of its job
 * only, so a due report is delivered once, even when the other node looks while the owner's run is still going; a failover moves the look.
 * The last test shows what that prevents: two nodes that both look at one store both deliver it.
 */
@Tag("kernel")
class ReportsOnTwoNodesTest {

    @TempDir Path dir;

    static final class HandClock extends Clock {
        volatile Instant now = Instant.parse("2027-02-01T12:00:00Z");

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    final HandClock clock = new HandClock();
    final AtomicReference<String> owner = new AtomicReference<>("n1");
    final AtomicInteger searches = new AtomicInteger();
    final List<RunExecutor> executors = new ArrayList<>();
    final List<JobService> schedulers = new ArrayList<>();

    @AfterEach
    void stop() throws InterruptedException {
        for (JobService j : schedulers) {
            j.awaitIdle(null, Duration.ofSeconds(10));
            j.close();
        }
        executors.forEach(RunExecutor::close);
    }

    JobService scheduler(String node) {
        RunExecutor executor = new RunExecutor(new RunJournal(dir.resolve("jobs-" + node), node, clock, Duration.ofDays(7)), JobSettings.DEFAULTS, clock).recover();
        executors.add(executor);
        JobService jobs = new JobService(new JobService.Ports(() -> node, job -> node.equals(owner.get()), JobService.PauseLedger.inMemory(clock),
                (a, j, b, n, r) -> { }, null, d -> Optional.empty()), executor, JobService.Budgets.DEFAULTS, clock).startWithoutThread();
        schedulers.add(jobs);
        return jobs;
    }

    /** A node's report service over the shared store; its search waits for {@code gate} (a report that takes a while). */
    ReportService node(FilePreferenceStore store, CountDownLatch gate) {
        SearchExport search = new SearchExport() {
            @Override
            public String csv(String q, com.ash.drishtiplatform.api.AsOf asOf, com.ash.drishtiplatform.api.kernel.security.Principal person) {
                try {
                    gate.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                searches.incrementAndGet();
                return "ID\r\nT1\r\n";
            }

            @Override
            public String jsonl(String q, com.ash.drishtiplatform.api.AsOf asOf, com.ash.drishtiplatform.api.kernel.security.Principal person) {
                return csv(q, asOf, person);
            }
        };
        IdentityProperties p = new IdentityProperties(dir.resolve("users.json").toString(), dir.resolve("audit.jsonl").toString(), 1000, 10, 3,
                Duration.ofMinutes(15), false, null, null, null, false, false, dir.resolve("prefs").toString(), null, null, null, null, null);
        UserService users = new UserService(new FileUserStore(Path.of(p.usersFile())), new PasswordHasher(1000), new FileAuditLog(Path.of(p.auditFile())), p,
                Set.of("admin"));
        return new ReportService(store, search, new BusinessDates(new BusinessDateProperties("USNY", "America/New_York", null, null), clock), users,
                ReportJobsTest.QUIET, new ReportProperties(true, dir.resolve("out").toString(), null, null, Duration.ofSeconds(30), null), false);
    }

    private void due(FilePreferenceStore store) throws Exception {
        store.put("alice", ReportService.NS, "eod", new ObjectMapper().readTree("{\"query\":\"TRD\",\"schedule\":\"daily 18:00\",\"deliver\":\"folder\","
                + "\"enabled\":true,\"nextRun\":\"2020-01-01T00:00:00Z\"}"));
    }

    private int runs(FilePreferenceStore store) {
        return store.get("alice", ReportService.NS, "eod").orElseThrow().path("runs").size();
    }

    private long files() throws Exception {
        Path out = dir.resolve("out");
        if (!Files.isDirectory(out)) {
            return 0;
        }
        try (Stream<Path> s = Files.walk(out)) {
            return s.filter(f -> f.toString().endsWith(".csv")).count();
        }
    }

    /** One look of each node's clock, the second 20 s after the first, while the first node's run may still be going. */
    private void bothLook(JobService one, JobService two, Instant at) throws InterruptedException {
        clock.now = at;
        one.tick();
        Thread.sleep(200);
        clock.now = at.plusSeconds(20);
        two.tick();
        Thread.sleep(200);
    }

    private void awaitRuns(FilePreferenceStore store, int n) throws InterruptedException {
        for (int i = 0; i < 200 && runs(store) < n; i++) {
            Thread.sleep(25);
        }
    }

    @Test
    void onlyTheOwnerDeliversADueReportAndAFailoverMovesIt() throws Exception {
        FilePreferenceStore store = new FilePreferenceStore(dir.resolve("shared"), 65_536, 50);
        CountDownLatch gate = new CountDownLatch(1);
        ReportService one = node(store, gate);
        ReportService two = node(store, gate);
        JobService jobsOne = scheduler("n1");
        JobService jobsTwo = scheduler("n2");
        one.scheduleOn(jobsOne, true);
        two.scheduleOn(jobsTwo, true);
        due(store);
        bothLook(jobsOne, jobsTwo, Instant.parse("2027-02-01T12:01:00Z"));
        gate.countDown();
        awaitRuns(store, 1);
        Thread.sleep(300);
        assertThat(runs(store)).as("one run of the report").isEqualTo(1);
        assertThat(searches).hasValue(1);
        assertThat(files()).isEqualTo(1);

        jobsOne.awaitIdle(null, Duration.ofSeconds(10));
        jobsOne.tick();
        owner.set("n2");                                                           // node one is gone: node two owns the look now
        due(store);                                                                // due again (as the next day)
        bothLook(jobsOne, jobsTwo, Instant.parse("2027-02-02T12:01:00Z"));
        awaitRuns(store, 1);
        Thread.sleep(300);
        assertThat(searches).as("the new owner delivered it, once").hasValue(2);
    }

    @Test
    void twoNodesThatBothLookAtOneStoreWouldBothDeliverIt() throws Exception {
        FilePreferenceStore store = new FilePreferenceStore(dir.resolve("shared"), 65_536, 50);
        CountDownLatch gate = new CountDownLatch(1);
        ReportService one = node(store, gate);
        ReportService two = node(store, gate);
        JobService jobsOne = scheduler("n1");
        JobService jobsTwo = scheduler("n2");
        one.scheduleOn(jobsOne, false);                                            // as every node looked before
        two.scheduleOn(jobsTwo, false);
        due(store);
        bothLook(jobsOne, jobsTwo, Instant.parse("2027-02-01T12:01:00Z"));
        gate.countDown();
        awaitRuns(store, 2);
        Thread.sleep(300);
        assertThat(searches).as("the same report run by both nodes").hasValue(2);
    }
}
