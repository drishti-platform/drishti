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
package com.ash.drishtiplatform.framework.server.dist;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.time.BusinessDateProperties;
import com.ash.drishtiplatform.framework.engine.time.BusinessDates;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.identity.FilePreferenceStore;
import com.ash.drishtiplatform.framework.identity.PreferenceStore;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.jobs.run.JobSettings;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunJournal;
import com.ash.drishtiplatform.framework.server.collab.mail.MailRenderer;
import com.ash.drishtiplatform.framework.server.collab.mail.MailTemplates;
import com.ash.drishtiplatform.framework.server.collab.mail.RenderedMail;
import com.ash.drishtiplatform.framework.server.net.StateSync;
import com.ash.drishtiplatform.tools.concurrent.RetryPolicy;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Scheduled subscriptions on two nodes, each node with its own scheduler (Drishti Jobs) and its own subscription service. Two set-ups: each
 * node with its own store (SQLite, the default), where Drishti*net copies a user's settings, layouts and workspaces but not what acts
 * (subscriptions, reports), so a subscription lives on the node it was saved on and only that node sends it; and one store that both nodes
 * read (a cluster on one PostgreSQL), where the look runs on the owner of its job only, so each mail is sent once, and a failover moves it.
 * The last test shows what that prevents: two nodes that both look at one store both send a due subscription.
 */
@Tag("kernel")
class SchedulesOnTwoNodesTest {

    static final ObjectMapper JSON = new ObjectMapper();

    static final class FixedClock extends Clock {
        volatile Instant now = Instant.parse("2026-11-25T22:00:00Z");           // Wednesday 17:00 New York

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

    final FixedClock clock = new FixedClock();
    /** Every mail either node sent: one outbox for the test. */
    final List<RenderedMail> sent = new CopyOnWriteArrayList<>();
    final SubscriptionService.Person alice = new SubscriptionService.Person("alice", "Alice", "alice@example.org", true,
            new Principal("alice", List.of("risk")));

    /** A node's subscription service over {@code store}; its render waits for {@code renderGate} (a run that takes a while). */
    SubscriptionService node(PreferenceStore store, CountDownLatch renderGate) {
        SubscriptionService.Directory directory = new SubscriptionService.Directory() {
            @Override
            public Optional<SubscriptionService.Person> person(String username) {
                return username.equals("alice") ? Optional.of(alice) : Optional.empty();
            }

            @Override
            public List<SubscriptionService.Person> members(String role) {
                return List.of(alice);
            }

            @Override
            public boolean mayAddOthers(String username) {
                return true;
            }
        };
        SubscriptionService.Renderer renderer = (target, format, p) -> {
            try {
                renderGate.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            ExportDoc doc = new ExportDoc("Daily risk", "Data as of 2026-11-25", List.of(), List.of());
            return new ContentExporter.Output("x".getBytes(), format.contentType(), "Daily risk." + format.extension(), 1, doc);
        };
        AuditLog log = new AuditLog() {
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
        return new SubscriptionService(store, renderer, (t, p) -> { }, directory, log, new MailRenderer(new MailTemplates(null), "Drishti", "example.org"),
                (mail, from) -> sent.add(mail), "drishti@example.org", "http://console",
                new DistProperties.Subscriptions(true, 3, 10, Duration.ofSeconds(30), 5, 3, 5, Duration.ofSeconds(1)), RetryPolicy.defaults(),
                new BusinessDates(new BusinessDateProperties("USNY", "America/New_York", null, null), clock), clock);
    }

    static final String BODY = "{\"target\":{\"type\":\"report\",\"id\":\"daily-risk\"},\"schedule\":\"business-days 07:30\",\"format\":\"html\","
            + "\"recipients\":[\"alice\"]}";

    private void awaitSent(int n) throws InterruptedException {
        for (int i = 0; i < 200 && sent.size() < n; i++) {
            Thread.sleep(25);
        }
    }

    /** A node's scheduler on the test clock; {@code owner} says which node owns cluster-once jobs now. */
    JobService scheduler(Path dir, String node, AtomicReference<String> owner) {
        RunExecutor executor = new RunExecutor(new RunJournal(dir.resolve("jobs-" + node), node, clock, Duration.ofDays(7)), JobSettings.DEFAULTS, clock).recover();
        executors.add(executor);
        JobService jobs = new JobService(new JobService.Ports(() -> node, job -> node.equals(owner.get()), JobService.PauseLedger.inMemory(clock),
                (a, j, b, n, r) -> { }, null, d -> Optional.empty()), executor, JobService.Budgets.DEFAULTS, clock).startWithoutThread();
        schedulers.add(jobs);
        return jobs;
    }

    final List<RunExecutor> executors = new java.util.ArrayList<>();
    final List<JobService> schedulers = new java.util.ArrayList<>();

    @org.junit.jupiter.api.AfterEach
    void stop() throws InterruptedException {
        for (JobService j : schedulers) {
            j.awaitIdle(null, Duration.ofSeconds(10));
            j.close();
        }
        executors.forEach(RunExecutor::close);
    }

    /** One look of each node's clock, the second {@code apart} later, then until both nodes' runs have ended. */
    private void bothLook(JobService one, JobService two, Instant at, Duration apart) throws InterruptedException {
        clock.now = at;
        one.tick();
        Thread.sleep(200);
        clock.now = at.plus(apart);
        two.tick();
    }

    @Test
    void withAStoreForEachNodeTheSubscriptionIsNotCopiedAndOnlyItsNodeSendsIt(@TempDir Path a, @TempDir Path b) throws Exception {
        assertThat(StateSync.NAMESPACES).as("what Drishti*net copies between nodes").doesNotContain(SubscriptionService.NS, "reports");
        AtomicReference<String> owner = new AtomicReference<>("n1");
        CountDownLatch open = new CountDownLatch(0);
        SubscriptionService one = node(new FilePreferenceStore(a, 65_536, 50), open);
        SubscriptionService two = node(new FilePreferenceStore(b, 65_536, 50), open);
        JobService jobsOne = scheduler(a, "n1", owner);
        JobService jobsTwo = scheduler(b, "n2", owner);
        one.scheduleOn(jobsOne, false);
        two.scheduleOn(jobsTwo, false);
        two.save("alice", "morning", JSON.readTree(BODY));                         // saved on the node that does not own cluster-once jobs
        bothLook(jobsOne, jobsTwo, Instant.parse("2026-11-27T12:31:00Z"), Duration.ofSeconds(20));   // Friday 07:31 New York (Thursday 26th is Thanksgiving)
        awaitSent(1);
        Thread.sleep(200);
        assertThat(sent).as("one mail, from the node that has the subscription").hasSize(1);
        assertThat(one.get("alice", "morning")).isEmpty();
    }

    @Test
    void withOneStoreForBothNodesOnlyTheOwnerSendsADueSubscriptionAndAFailoverMovesIt(@TempDir Path shared) throws Exception {
        AtomicReference<String> owner = new AtomicReference<>("n1");
        CountDownLatch gate = new CountDownLatch(1);
        FilePreferenceStore store = new FilePreferenceStore(shared, 65_536, 50);
        SubscriptionService one = node(store, gate);
        SubscriptionService two = node(store, gate);
        JobService jobsOne = scheduler(shared, "n1", owner);
        JobService jobsTwo = scheduler(shared, "n2", owner);
        one.scheduleOn(jobsOne, true);
        two.scheduleOn(jobsTwo, true);
        one.save("alice", "morning", JSON.readTree(BODY));
        bothLook(jobsOne, jobsTwo, Instant.parse("2026-11-27T12:31:00Z"), Duration.ofSeconds(20));   // node two looks while node one's run still renders
        Thread.sleep(200);
        gate.countDown();
        awaitSent(1);
        Thread.sleep(300);
        assertThat(sent).as("the owner's mail only").hasSize(1);

        jobsOne.awaitIdle(null, Duration.ofSeconds(10));
        jobsOne.tick();                                                            // node one's run has ended: its next look is set
        owner.set("n2");                                                           // node one is gone: node two owns the look now
        bothLook(jobsOne, jobsTwo, Instant.parse("2026-11-30T12:31:00Z"), Duration.ofSeconds(20));   // Monday 07:31 New York
        awaitSent(2);
        Thread.sleep(300);
        assertThat(sent).as("one mail a day, Monday's from the new owner").hasSize(2);
        assertThat(sent).extracting(RenderedMail::to).containsExactly("alice@example.org", "alice@example.org");
    }

    @Test
    void twoNodesThatBothLookAtOneStoreWouldBothSendIt(@TempDir Path shared) throws Exception {
        AtomicReference<String> owner = new AtomicReference<>("n1");
        CountDownLatch gate = new CountDownLatch(1);
        FilePreferenceStore store = new FilePreferenceStore(shared, 65_536, 50);
        SubscriptionService one = node(store, gate);
        SubscriptionService two = node(store, gate);
        JobService jobsOne = scheduler(shared, "n1", owner);
        JobService jobsTwo = scheduler(shared, "n2", owner);
        one.scheduleOn(jobsOne, false);                                            // as every node looked before: the store taken as each node's own
        two.scheduleOn(jobsTwo, false);
        one.save("alice", "morning", JSON.readTree(BODY));
        bothLook(jobsOne, jobsTwo, Instant.parse("2026-11-27T12:31:00Z"), Duration.ofSeconds(20));
        Thread.sleep(200);
        gate.countDown();
        awaitSent(2);
        Thread.sleep(200);
        assertThat(sent).as("the same subscription mailed by both nodes").hasSize(2);
    }
}
