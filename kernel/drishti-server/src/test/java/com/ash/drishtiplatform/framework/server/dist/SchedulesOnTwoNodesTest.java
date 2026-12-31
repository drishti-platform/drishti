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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Scheduled subscriptions on two nodes, as they run before Drishti Jobs (each node's own tick over the preference store, no owner check).
 * Two set-ups: each node with its own store (SQLite, the default), where Drishti*net copies a user's settings, layouts and workspaces but
 * not what acts (subscriptions, reports), so a subscription lives on the node it was saved on and only that node sends it; and one store
 * that both nodes read (a cluster on one Postgres), where both nodes see it due.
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
                new BusinessDates(new BusinessDateProperties("USNY", "America/New_York", null, null), clock), clock, false);
    }

    static final String BODY = "{\"target\":{\"type\":\"report\",\"id\":\"daily-risk\"},\"schedule\":\"business-days 07:30\",\"format\":\"html\","
            + "\"recipients\":[\"alice\"]}";

    private void awaitSent(int n) throws InterruptedException {
        for (int i = 0; i < 200 && sent.size() < n; i++) {
            Thread.sleep(25);
        }
    }

    @Test
    void withAStoreForEachNodeTheSubscriptionIsNotCopiedAndOnlyItsNodeSendsIt(@TempDir Path a, @TempDir Path b) throws Exception {
        assertThat(StateSync.NAMESPACES).as("what Drishti*net copies between nodes").doesNotContain(SubscriptionService.NS, "reports");
        CountDownLatch open = new CountDownLatch(0);
        SubscriptionService one = node(new FilePreferenceStore(a, 65_536, 50), open);
        SubscriptionService two = node(new FilePreferenceStore(b, 65_536, 50), open);
        one.save("alice", "morning", JSON.readTree(BODY));
        clock.now = Instant.parse("2026-11-27T12:31:00Z");                         // Friday 07:31 New York: due (Thursday 26th is Thanksgiving)
        one.tick();
        two.tick();
        awaitSent(1);
        Thread.sleep(200);
        assertThat(sent).as("one mail: the other node has no such subscription").hasSize(1);
        assertThat(two.get("alice", "morning")).isEmpty();
    }

    @Test
    void withOneStoreForBothNodesEachNodeSendsADueSubscription(@TempDir Path shared) throws Exception {
        CountDownLatch gate = new CountDownLatch(1);
        FilePreferenceStore store = new FilePreferenceStore(shared, 65_536, 50);
        SubscriptionService one = node(store, gate);
        SubscriptionService two = node(store, gate);
        one.save("alice", "morning", JSON.readTree(BODY));
        clock.now = Instant.parse("2026-11-27T12:31:00Z");
        one.tick();                                                                // node one's run starts and renders
        Thread.sleep(200);
        clock.now = Instant.parse("2026-11-27T12:31:20Z");                         // node two's tick, 20 s later, while node one's run still renders
        two.tick();
        Thread.sleep(200);
        gate.countDown();
        awaitSent(2);
        Thread.sleep(200);
        assertThat(sent).as("the same subscription mailed by both nodes").hasSize(2);
        assertThat(sent).extracting(RenderedMail::to).containsExactly("alice@example.org", "alice@example.org");
    }
}
