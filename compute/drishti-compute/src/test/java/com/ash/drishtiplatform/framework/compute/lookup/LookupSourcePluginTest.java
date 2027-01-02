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
package com.ash.drishtiplatform.framework.compute.lookup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityReader;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginNotConfigured;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.compute.Viewer;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.framework.compute.functions.WebGet;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The lookup connector with a stand-in host and pack function (no compute, no lake, no network): reads never fetch and never throw, memory
 * then the lake cache, fresh and stale, unknown kept, one fetch for many askers, the permission, offline, the person's limit, the write
 * behind, the not-held lines, health, and that no person's name reaches any key, row or document.
 */
@Tag("kernel")
class LookupSourcePluginTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    static final Viewer ADMIN = new Viewer("ada", List.of("admin"), "vs-a");
    static final Viewer READER = new Viewer("bob", List.of("market-analyst"), "vs-b");

    static final class MovingClock extends Clock {
        volatile Instant now = Instant.parse("2026-12-30T15:00:00Z");

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** The server stand-in: who may look up, the pack function's answers, the rows written, the audit lines. */
    static final class Host implements LookupHost {
        volatile boolean offline;
        volatile String functionOff;
        volatile Viewer current;
        final AtomicInteger calls = new AtomicInteger();
        final List<Map<String, Object>> params = new CopyOnWriteArrayList<>();
        final Map<String, Map<String, String>> answers = new ConcurrentHashMap<>();
        volatile CountDownLatch gate;
        final List<String> written = new CopyOnWriteArrayList<>();
        final List<String> audit = new CopyOnWriteArrayList<>();
        volatile boolean lakeDown;
        volatile LocalDate today = LocalDate.parse("2026-12-30");
        final List<java.util.Set<String>> reachable = new CopyOnWriteArrayList<>();
        final WebGet web = new WebGet(() -> false);

        @Override
        public Optional<Viewer> viewer() {
            return Optional.ofNullable(current);
        }

        @Override
        public boolean mayLookup(Viewer v) {
            return v != null && v.roles().contains("admin");
        }

        @Override
        public boolean offline() {
            return offline;
        }

        @Override
        public Optional<String> functionOff(String ref) {
            return Optional.ofNullable(functionOff);
        }

        @Override
        public Map<String, String> call(String ref, String pack, Map<String, Object> p, Duration budget) throws Exception {
            calls.incrementAndGet();
            reachable.add(web.hosts(pack));
            params.add(new LinkedHashMap<>(p));
            CountDownLatch g = gate;
            if (g != null) {
                g.await(5, TimeUnit.SECONDS);
            }
            Map<String, String> a = answers.get(String.valueOf(p.get("id")));
            if (a == null) {
                throw new IllegalStateException("no answer recorded for " + p.get("id"));
            }
            return a;
        }

        @Override
        public LocalDate businessToday() {
            return today;
        }

        @Override
        public void write(String lake, String domain, String kind, LocalDate date, List<Row> rows, List<String> promote) throws IOException {
            if (lakeDown) {
                throw new IOException("the lake is away");
            }
            rows.forEach(r -> written.add(lake + " " + domain + "." + kind + " " + date + " " + r.id() + " " + r.doc() + " " + r.columns()));
        }

        @Override
        public Optional<String> tableProblem(String lake, String domain, String kind) {
            return Optional.empty();
        }

        @Override
        public WebGet web() {
            return web;
        }

        @Override
        public void audit(String user, String action, String subject, String detail) {
            audit.add(user + " " + action + " " + subject + " " + detail);
        }
    }

    static Map<String, String> ok(String symbol, double price) {
        return Map.of("STATUS", "ok", "DOC", "{\"QUOTE_ID\":\"QUOTE-" + symbol + "\",\"SYMBOL\":\"" + symbol + "\",\"PRICE\":" + price
                + ",\"PROVENANCE\":{\"FEED\":\"made-up\"}}", "WHY", "", "SOURCE", "quotes");
    }

    private final MovingClock clock = new MovingClock();
    private final Host host = new Host();
    private final LookupHub hub = new LookupHub();
    private final Map<EntityRef, EntityDocument> lake = new ConcurrentHashMap<>();
    private final AtomicInteger lakeReads = new AtomicInteger();
    private ScheduledExecutorService scheduler;
    private LookupSourcePlugin plugin;

    Map<String, String> settings() {
        Map<String, String> s = new HashMap<>();
        s.put("source-name", "news-lookup");
        s.put("internal-ok", "true");
        s.put("function", "news-and-markets/lookup@1");
        s.put("cache-lake", "newslake");
        s.put("cache-kind.quote", "lookup-quote");
        s.put("cache-table.quote", "news.lookup-quote");
        s.put("cache-kind.news", "lookup-news");
        s.put("cache-table.news", "news.lookup-news");
        s.put("source.quote", "quotes");
        s.put("source.news", "news");
        s.put("fresh.quote", "60s");
        s.put("stale-max.quote", "1d");
        s.put("fresh.news", "10m");
        s.put("stale-max.news", "7d");
        s.put("write.every", "1h");
        s.put("write.rows", "3");
        s.put("rate.per-user-minute", "5");
        s.put("quotes.base-url", "https://query1.finance.yahoo.com/v8/finance/chart");
        s.put("news.base-url", "https://news.google.com/rss/search");
        return s;
    }

    SourceContext context(Map<String, String> s) {
        EntityReader reader = new EntityReader() {
            @Override
            public List<EntityRef> list(String kind, AsOf asOf, int limit) {
                return List.of();
            }

            @Override
            public Map<EntityRef, EntityDocument> read(Collection<EntityRef> refs, AsOf asOf) {
                lakeReads.incrementAndGet();
                Map<EntityRef, EntityDocument> out = new HashMap<>();
                refs.forEach(r -> Optional.ofNullable(lake.get(r)).ifPresent(d -> out.put(r, d)));
                return out;
            }
        };
        return new SourceContext() {
            @Override
            public Map<String, String> settings() {
                return s;
            }

            @Override
            public DataNode parseJson(InputStream in) {
                throw new UnsupportedOperationException();
            }

            @Override
            public ScheduledExecutorService scheduler() {
                return scheduler;
            }

            @Override
            public EntityReader reader() {
                return reader;
            }
        };
    }

    @BeforeEach
    void start() {
        scheduler = Executors.newSingleThreadScheduledExecutor();
        hub.install(host);
        plugin = new LookupSourcePlugin(hub, clock);
        plugin.start(context(settings()));
    }

    @AfterEach
    void stop() {
        plugin.close();
        scheduler.shutdownNow();
    }

    @Test
    void aConnectorStartedBeforeTheServersHostStillReachesItsSources() {
        plugin.close();
        LookupHub late = new LookupHub();
        plugin = new LookupSourcePlugin(late, clock);
        plugin.start(context(settings()));          // as on a server: the connector starts first, the host is installed after
        late.install(host);
        plugin.health();
        assertThat(host.web.hosts("news-and-markets")).contains("query1.finance.yahoo.com", "news.google.com");
        host.web.withdraw("news-and-markets");      // gone again (a restarted connector's close): a lookup must not depend on the start
        host.answers.put("QUOTE-ACME", ok("ACME", 191.5));
        assertThat(plugin.lookup(q("ACME"), ADMIN).status()).isEqualTo("ok");
        assertThat(host.reachable.get(0)).contains("query1.finance.yahoo.com");
    }

    @Test
    void healthAndTheDoctorAfterTheStopDoNotGiveThePackItsHostsBack() {
        plugin.close();
        assertThat(plugin.health().state()).isEqualTo(Health.State.DOWN);
        plugin.checks();
        assertThat(host.web.hosts("news-and-markets")).isEmpty();
    }

    @Test
    void rowsAreKeptUnderTheBusinessTodayNotTheUtcDate() throws IOException {
        clock.now = Instant.parse("2027-01-02T01:00:00Z");      // Friday evening in New York: Saturday in UTC
        host.today = LocalDate.parse("2027-01-01");
        host.answers.put("QUOTE-ACME", ok("ACME", 191.5));
        assertThat(plugin.lookup(q("ACME"), ADMIN).status()).isEqualTo("ok");
        plugin.flush();
        assertThat(host.written).singleElement().asString().startsWith("newslake news.lookup-quote 2027-01-01 QUOTE-ACME");
    }

    private static EntityRef q(String symbol) {
        return new EntityRef("quote", "QUOTE-" + symbol);
    }

    private Optional<Map<String, Object>> read(EntityRef ref) {
        return plugin.fetch(ref).map(d -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) d.data().unwrap();
            return m;
        });
    }

    @Test
    void withoutTheAcknowledgementItDoesNotStartAndSaysWhy() {
        Map<String, String> s = settings();
        s.put("internal-ok", "false");
        LookupSourcePlugin other = new LookupSourcePlugin(hub, clock);
        assertThatThrownBy(() -> other.start(context(s))).isInstanceOf(PluginNotConfigured.class)
                .hasMessageContaining("DRISHTI_NEWS_LOOKUP_INTERNAL_OK=true").hasMessageContaining("terms");
    }

    @Test
    void itRegistersTheSourcesAllowListWithTheBroker() {
        assertThat(host.web.hosts("news-and-markets")).containsExactly("news.google.com", "query1.finance.yahoo.com");
        assertThat(hub.forKind("quote")).contains(plugin);
        assertThat(plugin.manifest().kinds()).containsExactlyInAnyOrder("quote", "news");
    }

    @Test
    void aReadNeverFetchesAndAMissIsEmpty() {
        host.answers.put("QUOTE-ACME", ok("ACME", 10));
        assertThat(read(q("ACME"))).isEmpty();
        assertThat(plugin.fetch(new EntityRef("news", "NEWS-Acme"))).isEmpty();
        assertThat(host.calls.get()).isZero();
    }

    @Test
    void aReadNeverThrows() {
        LookupSourcePlugin broken = new LookupSourcePlugin(hub, clock);
        Map<String, String> s = settings();
        broken.start(new SourceContext() {
            @Override
            public Map<String, String> settings() {
                return s;
            }

            @Override
            public DataNode parseJson(InputStream in) {
                throw new UnsupportedOperationException();
            }

            @Override
            public ScheduledExecutorService scheduler() {
                return scheduler;
            }
        });                                                      // reader() throws UnsupportedOperationException
        try {
            assertThat(broken.fetch(q("ACME"))).isEmpty();
        } finally {
            broken.close();
        }
    }

    @Test
    void aLookupFetchesOnceThenMemoryAnswersReadsAndTheSecondLookup() {
        host.answers.put("QUOTE-ACME", ok("ACME", 10));
        LookupSourcePlugin.Outcome o = plugin.lookup(q("ACME"), ADMIN);
        assertThat(o.ok()).isTrue();
        assertThat(o.fetched()).isTrue();
        @SuppressWarnings("unchecked")
        Map<String, Object> prov = (Map<String, Object>) o.doc().get("PROVENANCE");
        assertThat(prov).containsEntry("VIA", "lookup").containsEntry("SOURCE", "quotes").containsEntry("FETCHED_AT", clock.now.toString())
                .containsEntry("FEED", "made-up");
        assertThat(read(q("ACME"))).hasValueSatisfying(d -> assertThat(d).containsEntry("PRICE", 10.0).doesNotContainKey("STALE"));
        assertThat(plugin.lookup(q("ACME"), ADMIN).fetched()).isFalse();
        assertThat(host.calls.get()).isEqualTo(1);
        assertThat(host.params.get(0)).containsEntry("kind", "quote").containsEntry("id", "QUOTE-ACME").containsKey("settings");
        assertThat(String.valueOf(host.params.get(0).get("settings"))).contains("query1.finance.yahoo.com").contains("\"quotes\"");
    }

    @Test
    void pastFreshTheAnswerIsMarkedStaleAndPastStaleMaxNotServed() {
        host.answers.put("QUOTE-ACME", ok("ACME", 10));
        plugin.lookup(q("ACME"), ADMIN);
        clock.now = clock.now.plus(Duration.ofHours(3));
        assertThat(read(q("ACME"))).hasValueSatisfying(d -> assertThat(d).containsEntry("STALE", true).containsEntry("STALE_AGE", "3 h 0 min"));
        clock.now = clock.now.plus(Duration.ofDays(1));
        assertThat(read(q("ACME"))).isEmpty();                     // a quote over a day old: never
        assertThat(plugin.lookup(q("ACME"), ADMIN).fetched()).isTrue();
    }

    @Test
    void theLakeCacheAnswersWhatMemoryDoesNotHold() {
        Instant at = clock.now.minus(Duration.ofSeconds(30));
        lake.put(new EntityRef("lookup-quote", "QUOTE-OLD"), new EntityDocument(new EntityRef("lookup-quote", "QUOTE-OLD"),
                DataNode.of(Map.of("SYMBOL", "OLD", "PROVENANCE", Map.of("FETCHED_AT", at.toString(), "VIA", "lookup"))), new Provenance("news-lookup-cache", 1, at, false)));
        assertThat(read(q("OLD"))).hasValueSatisfying(d -> assertThat(d).containsEntry("SYMBOL", "OLD").doesNotContainKey("STALE"));
        int reads = lakeReads.get();
        assertThat(read(q("OLD"))).isPresent();
        assertThat(lakeReads.get()).as("the second read is a memory hit").isEqualTo(reads);
        assertThat(plugin.cacheStats()).containsEntry("lakeHits", 1L).containsEntry("memoryHits", 1L);
    }

    @Test
    void aPastDateOrKnownAtIsNotAnswered() {
        host.answers.put("QUOTE-ACME", ok("ACME", 10));
        plugin.lookup(q("ACME"), ADMIN);
        assertThat(plugin.fetch(q("ACME"), AsOf.of(LocalDate.of(2026, 1, 2)))).isEmpty();
    }

    @Test
    void anUnknownSymbolIsRememberedAndSaidInTheNotHeldLine() {
        host.answers.put("QUOTE-NOPE", Map.of("STATUS", "unknown", "DOC", "", "WHY", "the quote service knows no NOPE", "SOURCE", "quotes"));
        LookupSourcePlugin.Outcome o = plugin.lookup(q("NOPE"), ADMIN);
        assertThat(o.status()).isEqualTo("unknown");
        assertThat(plugin.lookup(q("NOPE"), ADMIN).status()).isEqualTo("unknown");
        assertThat(host.calls.get()).isEqualTo(1);
        assertThat(plugin.whyNotHeld("quote", "QUOTE-NOPE")).contains("Live lookup: the quote service knows no NOPE.");
        clock.now = clock.now.plus(Duration.ofMinutes(11));
        plugin.lookup(q("NOPE"), ADMIN);
        assertThat(host.calls.get()).isEqualTo(2);
    }

    @Test
    void twentyAskersOfOneIdShareOneFetch() throws Exception {
        host.answers.put("QUOTE-ACME", ok("ACME", 10));
        host.gate = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(20);
        try {
            List<Future<LookupSourcePlugin.Outcome>> all = new ArrayList<>();
            for (int i = 0; i < 20; i++) {
                int n = i;
                all.add(pool.submit(() -> plugin.lookup(q("ACME"), new Viewer("admin-" + n, List.of("admin"), "x"))));
            }
            Thread.sleep(300);
            host.gate.countDown();
            for (Future<LookupSourcePlugin.Outcome> f : all) {
                assertThat(f.get(10, TimeUnit.SECONDS).ok()).isTrue();
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(host.calls.get()).isEqualTo(1);
    }

    @Test
    void withoutThePermissionNothingIsFetchedButCachedRowsStillRead() {
        host.answers.put("QUOTE-ACME", ok("ACME", 10));
        LookupSourcePlugin.Outcome o = plugin.lookup(q("ACME"), READER);
        assertThat(o.status()).isEqualTo("refused");
        assertThat(o.words()).contains("data:lookup");
        assertThat(host.calls.get()).isZero();
        plugin.lookup(q("ACME"), ADMIN);
        assertThat(read(q("ACME"))).isPresent();                    // public data another person's lookup cached
        host.current = READER;
        assertThat(plugin.whyNotHeld("quote", "QUOTE-XYZ")).contains("Live lookup needs the permission data:lookup.");
        host.current = ADMIN;
        assertThat(plugin.whyNotHeld("quote", "QUOTE-XYZ")).hasValueSatisfying(w -> assertThat(w).contains("POST /api/v1/lookup/quote/QUOTE-XYZ"));
    }

    @Test
    void offlineAndAFunctionThatIsOffFetchNothingAndSaySo() {
        host.answers.put("QUOTE-ACME", ok("ACME", 10));
        host.offline = true;
        assertThat(plugin.lookup(q("ACME"), ADMIN).words()).contains("offline");
        host.offline = false;
        host.functionOff = "compute is off (DRISHTI_COMPUTE_ENABLED)";
        assertThat(plugin.lookup(q("ACME"), ADMIN).words()).contains("compute is off");
        assertThat(plugin.health().state()).isEqualTo(Health.State.DOWN);
        assertThat(host.calls.get()).isZero();
    }

    @Test
    void aFailureIsAnAnswerInWordsAndTheNotHeldLineCarriesIt() {
        host.answers.put("QUOTE-BUSY", Map.of("STATUS", "failed", "DOC", "", "WHY", "HTTP 503 from query1.finance.yahoo.com", "SOURCE", "quotes"));
        LookupSourcePlugin.Outcome o = plugin.lookup(q("BUSY"), ADMIN);
        assertThat(o.status()).isEqualTo("failed");
        assertThat(plugin.whyNotHeld("quote", "QUOTE-BUSY")).contains("Live lookup did not answer (HTTP 503 from query1.finance.yahoo.com).");
        assertThat(plugin.lookup(q("GHOST"), ADMIN).status()).isEqualTo("failed");          // the call itself threw: still words
        assertThat(host.audit).anySatisfy(a -> assertThat(a).startsWith("ada data.lookup quote QUOTE-BUSY").contains("status=failed"));
    }

    @Test
    void fetchesAreBoundedOnANodeAndOneMoreIsRefusedInWords() throws Exception {
        Map<String, String> st = settings();
        st.put("max-inflight", "1");
        LookupSourcePlugin bounded = new LookupSourcePlugin(hub, clock);
        bounded.start(context(st));
        try {
            host.answers.put("QUOTE-SLOW", ok("SLOW", 1));
            host.answers.put("QUOTE-NEXT", ok("NEXT", 2));
            host.gate = new CountDownLatch(1);
            ExecutorService pool = Executors.newSingleThreadExecutor();
            try {
                Future<LookupSourcePlugin.Outcome> slow = pool.submit(() -> bounded.lookup(q("SLOW"), ADMIN));
                long until = System.currentTimeMillis() + 5000;
                while (host.calls.get() == 0 && System.currentTimeMillis() < until) {
                    Thread.sleep(10);
                }
                LookupSourcePlugin.Outcome next = bounded.lookup(q("NEXT"), new Viewer("eve", List.of("admin"), "vs-e"));
                assertThat(next.status()).isEqualTo("refused");
                assertThat(next.words()).contains("1 lookups are running on this node (max-inflight)");
                assertThat(bounded.cacheStats()).containsEntry("running", 1).containsEntry("maxInflight", 1);
                host.gate.countDown();
                assertThat(slow.get(5, TimeUnit.SECONDS).ok()).isTrue();
            } finally {
                pool.shutdownNow();
            }
            host.gate = null;
            assertThat(bounded.lookup(q("NEXT"), ADMIN).ok()).isTrue();          // the permit came back
        } finally {
            bounded.close();
        }
        Map<String, String> bad = settings();
        bad.put("max-inflight", "0");
        assertThatThrownBy(() -> new LookupSourcePlugin(hub, clock).start(context(bad))).isInstanceOf(PluginNotConfigured.class).hasMessageContaining("at least 1");
    }

    @Test
    void theOfferSaysWhereTheNameGoesAndWhyNotInWordsAndAsksNothing() {
        LookupSourcePlugin.Offer o = plugin.offer(q("TSLA"), ADMIN);
        assertThat(o.offered()).isTrue();
        assertThat(o.notice()).isEqualTo("Looking QUOTE-TSLA up sends \"TSLA\" to query1.finance.yahoo.com (the quotes source).");
        assertThat(plugin.offer(new EntityRef("news", "NEWS-Federal_Reserve"), ADMIN).notice()).contains("sends \"Federal Reserve\" to news.google.com");
        assertThat(plugin.offer(q("TSLA"), READER)).satisfies(r -> {
            assertThat(r.offered()).isFalse();
            assertThat(r.why()).isEqualTo("Live lookup needs the permission data:lookup.");
        });
        host.offline = true;
        assertThat(plugin.offer(q("TSLA"), ADMIN).why()).contains("runs offline");
        host.offline = false;
        host.functionOff = "there is no compute pool 'lookup'";
        assertThat(plugin.offer(q("TSLA"), ADMIN).why()).isEqualTo("Live lookup cannot run: there is no compute pool 'lookup'.");
        assertThat(plugin.offer(new EntityRef("trade", "T-1"), ADMIN).offered()).isFalse();
        assertThat(host.calls.get()).isZero();
        Map<String, String> st = settings();
        st.put("notice.quotes", "Yahoo's terms forbid redistribution: the answer is for internal use only.");
        LookupSourcePlugin worded = new LookupSourcePlugin(hub, clock);
        worded.start(context(st));
        try {
            assertThat(worded.offer(q("TSLA"), ADMIN).notice()).endsWith("(the quotes source). Yahoo's terms forbid redistribution: the answer is for internal use only.");
        } finally {
            worded.close();
        }
    }

    @Test
    void aBadIdIsRefusedBeforeItIsCountedAuditedOrKeyed() {
        String longId = "QUOTE-" + "A".repeat(LookupSourcePlugin.MAX_ID);
        for (String id : new String[] {longId, "QUOTE-AC\nME", "QUOTE-AC\u0000ME", "QUOTE-\u2028X"}) {
            LookupSourcePlugin.Outcome o = plugin.lookup(new EntityRef("quote", id), ADMIN);
            assertThat(o.status()).as(id).isEqualTo("refused");
            assertThat(o.words()).as(id).startsWith("an id");
        }
        assertThat(host.calls.get()).isZero();
        assertThat(host.audit).isEmpty();
        assertThat(plugin.cacheStats()).containsEntry("lookups", 0L);
        assertThat(plugin.offer(new EntityRef("quote", longId), ADMIN).why()).isEqualTo("Live lookup cannot take it: an id is at most 96 characters long.");
        host.answers.put("QUOTE-" + "A".repeat(LookupSourcePlugin.MAX_ID - 6), ok("A".repeat(LookupSourcePlugin.MAX_ID - 6), 1));
        assertThat(plugin.lookup(new EntityRef("quote", "QUOTE-" + "A".repeat(LookupSourcePlugin.MAX_ID - 6)), ADMIN).ok()).as("96 characters").isTrue();
    }

    @Test
    void aPersonHasALimitPerMinute() {
        host.answers.put("QUOTE-ACME", ok("ACME", 10));
        for (int i = 0; i < 5; i++) {
            LookupSourcePlugin.Outcome o = plugin.lookup(q("ACME"), ADMIN);
            assertThat(o.status()).as(o.words()).isEqualTo("ok");
        }
        assertThat(plugin.lookup(q("ACME"), ADMIN).words()).contains("at most 5 lookups a minute");
        assertThat(plugin.lookup(q("ACME"), new Viewer("eve", List.of("admin"), "vs-e")).ok()).isTrue();
    }

    @Test
    void theRowsAreWrittenBehindInBatchesAndWaitWhenTheLakeIsAway() throws Exception {
        for (String s : List.of("A", "B")) {
            host.answers.put("QUOTE-" + s, ok(s, 1));
            plugin.lookup(q(s), ADMIN);
        }
        assertThat(host.written).isEmpty();                          // two rows: under write.rows (3), before write.every
        host.lakeDown = true;
        assertThatThrownBy(plugin::flush).isInstanceOf(IOException.class);
        host.lakeDown = false;
        assertThat(plugin.flush()).isEqualTo(2);
        assertThat(host.written).allSatisfy(w -> assertThat(w).startsWith("newslake news.lookup-quote 2026-12-30 QUOTE-").contains("FETCHED_AT"));
        host.answers.put("QUOTE-C", ok("C", 1));
        host.answers.put("QUOTE-D", ok("D", 1));
        host.answers.put("QUOTE-E", ok("E", 1));
        for (String s : List.of("C", "D", "E")) {
            plugin.lookup(q(s), ADMIN);
        }
        long until = System.currentTimeMillis() + 5000;
        while (host.written.size() < 5 && System.currentTimeMillis() < until) {
            Thread.sleep(20);
        }
        assertThat(host.written).hasSize(5);                         // the third waiting row starts a write
    }

    @Test
    void twoPeopleNoPersonInAnyKeyRowOrDocument() throws Exception {
        host.answers.put("QUOTE-ACME", ok("ACME", 10));
        plugin.lookup(q("ACME"), ADMIN);
        clock.now = clock.now.plus(Duration.ofMinutes(2));
        plugin.lookup(q("ACME"), new Viewer("eve", List.of("admin"), "vs-e"));
        plugin.flush();
        String everything = host.written + " " + host.params + " " + read(q("ACME")).orElseThrow() + " " + JSON.writeValueAsString(plugin.cacheStats());
        assertThat(everything).doesNotContain("ada").doesNotContain("eve").doesNotContain("vs-");
        assertThat(host.audit).anySatisfy(a -> assertThat(a).startsWith("ada ")).anySatisfy(a -> assertThat(a).startsWith("eve "));
    }

    @Test
    void healthIsUpAndTheDoctorsChecksFetchNothing() {
        assertThat(plugin.health().state()).isEqualTo(Health.State.UP);
        assertThat(plugin.checks()).extracting(m -> m.get("level")).containsOnly("ok");
        assertThat(plugin.checks()).extracting(m -> m.get("name")).contains("lookup allow-list quotes", "lookup function", "lookup cache quote");
        assertThat(host.calls.get()).isZero();
    }
}
