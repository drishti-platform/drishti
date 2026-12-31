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
package com.ash.drishtiplatform.framework.server.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;

/** The view audit: which kinds a contract audits, the line it writes, and that a plain kind costs nothing. */
@Tag("kernel")
class ViewAuditTest {

    /** The audit trail as a list (what {@link AuditLog#record} was given). */
    static final class Lines implements AuditLog {
        @Override
        public void recordAllOrThrow(java.util.List<com.ash.drishtiplatform.framework.identity.AuditLog.Event> events) {
            recordAll(events);
        }

        final List<Event> events = new CopyOnWriteArrayList<>();
        volatile CountDownLatch hold;

        @Override
        public void record(String actor, String action, String subject, String detail) {
            CountDownLatch h = hold;
            if (h != null) {
                try {
                    h.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            events.add(new Event(Instant.now(), actor, action, subject, detail));
        }

        @Override
        public List<Event> recent(int limit, String subject) {
            return List.copyOf(events);
        }
    }

    static final Principal ANA = new Principal("ana", List.of("analyst"));

    /** A pack folder whose contracts are the given files. */
    static Pack pack(Path root, String name, Map<String, String> contracts) throws Exception {
        Path dir = root.resolve(name);
        Files.createDirectories(dir.resolve("contracts"));
        for (Map.Entry<String, String> c : contracts.entrySet()) {
            Files.writeString(dir.resolve("contracts").resolve(c.getKey()), c.getValue());
        }
        return new Pack(name, "1", name, "", dir, Map.of());
    }

    static final String ALERT = "kind: aml-alert\nmnemonic: AMLAL\npack: aml\naudit: every-view\nfields: []\n";
    static final String PLAIN = "kind: aml-scenario\nmnemonic: AMLSC\npack: aml\nfields: []\n";

    @Test
    void theAuditedKindsAreTheContractsThatSayEveryViewByKindOrMnemonic(@TempDir Path root) throws Exception {
        PackRegistry packs = PackRegistry.of(List.of(pack(root, "aml", Map.of(
                "aml-alert.contract.yaml", ALERT,
                "aml-scenario.contract.yaml", PLAIN,
                "payment.contract.yaml", "kind: payment\naudit: \"every-view\"\n",
                "fraud-loss.yaml", "audit: every-view\n",                                      // no kind: the file name says it
                "aml-note.contract.yaml", "kind: aml-note\naudit: none\nnotes: [every-view is not this one's]\n"))));
        try (ViewAudit va = new ViewAudit(packs, new Lines())) {
            assertThat(va.kinds()).containsExactlyInAnyOrder("aml-alert", "payment", "fraud-loss");
            assertThat(va.auditedKind("aml-alert")).isEqualTo("aml-alert");
            assertThat(va.auditedKind("AMLAL")).as("a mnemonic, as a search's first word").isEqualTo("aml-alert");
            assertThat(va.auditedKind("amlal")).isEqualTo("aml-alert");
            assertThat(va.audited("aml-scenario")).isFalse();
            assertThat(va.audited("AMLSC")).isFalse();
            assertThat(va.audited("aml-note")).as("another audit value").isFalse();
            assertThat(va.audited(null)).isFalse();
            assertThat(va.audited("")).isFalse();
        }
    }

    @Test
    void oneReadIsOneLineWithWhoKindWhatSurfaceRowsDateAndChannel(@TempDir Path root) throws Exception {
        Lines lines = new Lines();
        try (ViewAudit va = new ViewAudit(PackRegistry.of(List.of(pack(root, "aml", Map.of("aml-alert.contract.yaml", ALERT)))), lines)) {
            assertThat(va.viewed(ANA, new ViewAudit.View("record", "aml-alert", "AAL-000004", null, 1L, "2026-11-27", "session"))).isTrue();
            assertThat(va.viewed(ANA, new ViewAudit.View("search", "AMLAL", null, "AMLAL where SEVERITY = CRITICAL", 12L, null, "token tok_1"))).isTrue();
            va.flush(5_000);
            assertThat(lines.events).hasSize(2);
            AuditLog.Event record = lines.events.get(0);
            assertThat(record.actor()).isEqualTo("ana");
            assertThat(record.action()).isEqualTo("data.view");
            assertThat(record.subject()).isEqualTo("aml-alert");
            assertThat(record.detail()).isEqualTo("surface=record; id=AAL-000004; rows=1; date=2026-11-27; through=session");
            AuditLog.Event search = lines.events.get(1);
            assertThat(search.subject()).as("the kind, not the mnemonic typed").isEqualTo("aml-alert");
            assertThat(search.detail()).isEqualTo("surface=search; query=AMLAL where SEVERITY = CRITICAL; rows=12; date=current; through=token tok_1");
        }
    }

    @Test
    void aLongOrMultiLineQueryIsCutToOneLine(@TempDir Path root) throws Exception {
        Lines lines = new Lines();
        try (ViewAudit va = new ViewAudit(PackRegistry.of(List.of(pack(root, "aml", Map.of("aml-alert.contract.yaml", ALERT)))), lines)) {
            va.viewed(ANA, new ViewAudit.View("search", "aml-alert", null, "AMLAL where\n" + "x".repeat(1000), null, null, null));
            va.flush(5_000);
            String detail = lines.events.get(0).detail();
            assertThat(detail).doesNotContain("\n").doesNotContain("rows=").doesNotContain("through=");
            assertThat(detail.substring(detail.indexOf("query=") + 6, detail.indexOf("; date="))).hasSize(ViewAudit.QUERY_CHARS).endsWith("…");
        }
    }

    @Test
    void aPlainKindWritesNothingAndReadsNoContract(@TempDir Path root) throws Exception {
        Lines lines = new Lines();
        try (ViewAudit va = new ViewAudit(PackRegistry.of(List.of(pack(root, "aml", Map.of("aml-alert.contract.yaml", ALERT, "aml-scenario.contract.yaml", PLAIN)))),
                lines)) {
            assertThat(va.scans()).isEqualTo(1);
            ViewAudit.View plain = new ViewAudit.View("record", "aml-scenario", "SC-1", null, 1L, null, "session");
            long t0 = System.nanoTime();
            for (int i = 0; i < 1_000_000; i++) {
                if (va.viewed(ANA, plain)) {
                    throw new AssertionError("a plain kind was audited");
                }
            }
            long ms = (System.nanoTime() - t0) / 1_000_000;
            va.flush(1_000);
            assertThat(lines.events).as("no line for a plain kind").isEmpty();
            assertThat(va.scans()).as("the contracts are read once, never per read").isEqualTo(1);
            assertThat(ms).as("a million plain reads cost a lookup each (" + ms + " ms)").isLessThan(5_000);
        }
    }

    @Test
    void theContractsAreReadAgainOnlyWhenTheLoadedPacksChange(@TempDir Path root) throws Exception {
        Pack aml = pack(root, "aml", Map.of("aml-alert.contract.yaml", ALERT));
        Pack other = pack(root, "other", Map.of("thing.contract.yaml", "kind: thing\n"));
        PackRegistry packs = PackRegistry.of(List.of(aml));
        try (ViewAudit va = new ViewAudit(packs, new Lines())) {
            assertThat(va.audited("aml-alert")).isTrue();
            packs.replace(List.of(other));                                   // the module that holds aml switched off
            assertThat(va.audited("aml-alert")).isFalse();
            assertThat(va.audited("aml-alert")).isFalse();
            assertThat(va.scans()).isEqualTo(2);
            packs.replace(List.of(other, aml));                              // and on again
            assertThat(va.audited("AMLAL")).isTrue();
            assertThat(va.scans()).isEqualTo(3);
        }
    }

    @Test
    void aSlowAuditStoreNeverHoldsTheReadAndNoLineIsLost(@TempDir Path root) throws Exception {
        Lines lines = new Lines();
        lines.hold = new CountDownLatch(1);
        ViewAudit va = new ViewAudit(PackRegistry.of(List.of(pack(root, "aml", Map.of("aml-alert.contract.yaml", ALERT)))), lines);
        long t0 = System.nanoTime();
        for (int i = 0; i < 50; i++) {
            va.viewed(ANA, new ViewAudit.View("record", "aml-alert", "AAL-" + i, null, 1L, null, "session"));
        }
        assertThat((System.nanoTime() - t0) / 1_000_000).as("the reads returned while the store was stuck").isLessThan(2_000);
        assertThat(lines.events).isEmpty();
        lines.hold.countDown();
        va.flush(10_000);
        assertThat(lines.events).hasSize(50);
        assertThat(lines.events).extracting(AuditLog.Event::detail).first().asString().contains("id=AAL-0;");
        va.close();
        lines.hold = null;
        va.viewed(ANA, new ViewAudit.View("record", "aml-alert", "AAL-late", null, 1L, null, "session"));
        assertThat(lines.events).as("after shutdown a line is written by the read itself").hasSize(51);
    }

    /** The audit trail over files whose every put takes 20 ms, stuck until {@code go}. */
    private static com.ash.drishtiplatform.framework.identity.ContentAuditLog slowTrail(Path root, CountDownLatch go) {
        var files = new com.ash.drishtiplatform.framework.identity.content.FileContentStore(root);
        var slow = (com.ash.drishtiplatform.framework.identity.content.ContentStore) java.lang.reflect.Proxy.newProxyInstance(ViewAuditTest.class.getClassLoader(), new Class<?>[] {com.ash.drishtiplatform.framework.identity.content.ContentStore.class}, (proxy, m, args) -> {
            if (m.getName().equals("put")) {
                go.await();
                Thread.sleep(20);
            }
            try {
                return m.invoke(files, args);
            } catch (java.lang.reflect.InvocationTargetException e) {
                throw e.getCause();
            }
        });
        return new com.ash.drishtiplatform.framework.identity.ContentAuditLog(slow, "node-a");
    }

    private static AuditLog over(com.ash.drishtiplatform.framework.identity.ContentAuditLog trail) {
        return new AuditLog() {
            @Override
            public void recordAllOrThrow(java.util.List<com.ash.drishtiplatform.framework.identity.AuditLog.Event> events) {
                recordAll(events);
            }

            @Override
            public void record(String actor, String action, String subject, String detail) {
                trail.record(actor, action, subject, detail);
            }

            @Override
            public void recordAll(List<Event> events) {
                trail.recordAll(events);
            }

            @Override
            public List<Event> recent(int limit, String subject) {
                return trail.recent(limit, subject);
            }
        };
    }

    @Test
    void aFullQueueIsWrittenWithinTheShutdownLimitOnAStoreOfTwentyMillisecondsAPutWithTheTimeOfEachRead(@TempDir Path root) throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        var trail = slowTrail(root.resolve("store"), go);
        ViewAudit va = new ViewAudit(PackRegistry.of(List.of(pack(root, "aml", Map.of("aml-alert.contract.yaml", ALERT)))), over(trail));
        for (int i = 0; i < ViewAudit.QUEUE; i++) {                          // none of these waits: the queue holds them all
            va.viewed(ANA, new ViewAudit.View("search", "aml-alert", null, "AMLAL where " + "x".repeat(250), (long) i, null, "session"));
        }
        java.time.Instant read = java.time.Instant.now();
        Thread.sleep(50);
        go.countDown();
        long t0 = System.nanoTime();
        va.close();
        long ms = (System.nanoTime() - t0) / 1_000_000;
        System.out.println("view audit: " + ViewAudit.QUEUE + " queued lines written in " + ms + " ms");
        assertThat(ms).isLessThan(ViewAudit.CLOSE_MILLIS);
        List<AuditLog.Event> all = trail.recent(2 * ViewAudit.QUEUE, "aml-alert");
        assertThat(all).hasSize(ViewAudit.QUEUE).allMatch(e -> !e.at().isAfter(read));
        assertThat(all.stream().map(AuditLog.Event::detail).distinct().count()).isEqualTo(ViewAudit.QUEUE);
        assertThat(trail.verify(10)).isEmpty();
    }

    @Test
    void aFullQueueMakesTheNextReadWaitAndAShutdownPastItsLimitSaysHowManyLinesAreLeft(@TempDir Path root) throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        var trail = slowTrail(root.resolve("store"), go);
        ViewAudit va = new ViewAudit(PackRegistry.of(List.of(pack(root, "aml", Map.of("aml-alert.contract.yaml", ALERT)))), over(trail));
        ViewAudit.View view = new ViewAudit.View("record", "aml-alert", "AAL-1", null, 1L, null, "session");
        java.util.concurrent.atomic.AtomicInteger returned = new java.util.concurrent.atomic.AtomicInteger();
        int reads = ViewAudit.QUEUE + ViewAudit.TOGETHER + 1;                // more than the queue and the group being written hold
        Thread reader = Thread.ofPlatform().start(() -> {
            for (int i = 0; i < reads; i++) {
                va.viewed(ANA, view);
                returned.incrementAndGet();
            }
        });
        reader.join(3_000);
        assertThat(reader.isAlive()).as("the read past a full queue waits for the store").isTrue();
        int queued = returned.get();
        assertThat(queued).isBetween(ViewAudit.QUEUE, ViewAudit.QUEUE + ViewAudit.TOGETHER);
        var log = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(ViewAudit.class);
        var said = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        said.start();
        log.addAppender(said);
        try {
            va.close(50);
        } finally {
            log.detachAppender(said);
        }
        assertThat(said.list).extracting(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
                .containsExactly("view audit: " + (queued + 1) + " line(s) not written at shutdown");
        go.countDown();
        reader.join();
        va.flush(10_000);
        assertThat(trail.recent(100_000, "aml-alert")).hasSize(reads);
    }

    @Test
    void theChannelSaysHowTheRequestCame() {
        MockHttpServletRequest session = new MockHttpServletRequest();
        assertThat(ViewAudit.through(session, ANA)).isEqualTo("session");
        MockHttpServletRequest token = new MockHttpServletRequest();
        token.setAttribute(TokenFilter.GRANT_ATTRIBUTE, new TokenFilter.Grant("tok_42", ANA, List.of("read"), null));
        assertThat(ViewAudit.through(token, ANA)).isEqualTo("token tok_42");
        MockHttpServletRequest net = new MockHttpServletRequest();
        net.setAttribute(TokenFilter.NET_PEER_ATTRIBUTE, "node-b");
        assertThat(ViewAudit.through(net, ANA)).isEqualTo("net from node-b");
        assertThat(ViewAudit.through(session, new Principal("ana", List.of(), "crm"))).isEqualTo("embed crm");
        assertThat(ViewAudit.through(null, ANA)).as("a kernel call a module made for the person").isEqualTo("module");
    }

    @Test
    void offAuditsNothing() {
        assertThat(ViewAudit.off().viewed(ANA, new ViewAudit.View("record", "aml-alert", "A", null, 1L, null, null))).isFalse();
        assertThat(ViewAudit.off().kinds()).isEmpty();
    }
}
