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
package com.ash.drishtiplatform.framework.server.live;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.frames.FrameService;
import com.ash.drishtiplatform.framework.engine.source.RowPredicate;
import com.ash.drishtiplatform.rachana.data.ProtocolHost;
import com.ash.drishtiplatform.rachana.live.LiveTables;
import com.ash.drishtiplatform.rachana.live.spi.LiveStream;
import com.ash.drishtiplatform.rachana.live.spi.SnapshotSource;
import com.ash.drishtiplatform.rachana.table.LiveTableSpec;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A frame query reads a plain kind table by columns ({@link ColumnAccess}, {@link LiveColumns}) and answers exactly what the rows answer: for an
 * administrator, a viewer who sees half the rows, one whose rule has a person's attribute, and viewers with a masked column (one whose rule reads the
 * masked column), the same columns, rows and order as the forced row path. A step over a masked column is {@code rdp.forbidden} before the store is read;
 * a masked column never enters a frame; a refused viewer, a table that is not the kind's own, a store the table does not page from and a live change
 * over the store are read as rows, and counted.
 */
@Tag("kernel")
class FrameQueryColumnarTest {

    @TempDir
    Path dir;

    static final Principal ADMIN = FrameQueryTest.ADMIN;
    static final Principal HALF = new Principal("half", List.of("half"));
    static final Principal MANY = new Principal("many", List.of("many"));
    static final Principal MASKED = new Principal("mask", List.of("masked"));
    static final Principal CUT = new Principal("cut", List.of("cut"));
    static final Principal FEW = new Principal("few", List.of("few"));
    static final Principal NOBODY = new Principal("nobody", List.of("nobody"));

    static final String TRADES = """
            rachana: 1
            live-table: trade
            kind: trade
            snapshot: trade
            stream: trade
            key: TRADE_ID
            columns: [ { name: TRADE_ID }, { name: CCY }, { name: DESK }, { name: TRADER_ID }, { name: QTY, type: integer }, { name: PX, type: number } ]
            """;

    static final String[] DESKS = {"FX", "RATES", "CREDIT", "EQ"};
    static final String[] CCYS = {"EUR", "USD", "JPY"};

    static EntityDocument trade(int i, Random r) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("TRADE_ID", String.format("T%04d", i));
        d.put("CCY", CCYS[r.nextInt(CCYS.length)]);
        d.put("DESK", DESKS[r.nextInt(DESKS.length)]);
        d.put("TRADER_ID", "TRDR-" + String.format("T%04d", i));
        d.put("QTY", (long) r.nextInt(1000) - 200);
        if (r.nextInt(10) != 0) {
            d.put("PX", Math.round(r.nextDouble() * 10_000) / 100.0);
        }
        return new EntityDocument(EntityRef.of("trade", String.valueOf(d.get("TRADE_ID"))), DataNode.of(d), new Provenance("lake", 1, Instant.now(), false));
    }

    /** The store: the documents as typed arrays, in an order of its own (not the key's); every read counted. */
    static final class Store implements KindBindings.Store {
        final List<EntityDocument> docs;
        final AtomicInteger reads = new AtomicInteger();
        final List<List<String>> asked = new ArrayList<>();

        Store(List<EntityDocument> docs) {
            this.docs = docs;
        }

        public String version() {
            return "v1";
        }

        public boolean column(String f) {
            return true;
        }

        public Optional<ColumnSet> columns(List<String> fields) {
            reads.incrementAndGet();
            asked.add(List.copyOf(fields));
            int n = docs.size();
            String[] ids = new String[n];
            Map<String, double[]> numbers = new LinkedHashMap<>();
            Map<String, String[]> texts = new LinkedHashMap<>();
            for (String f : fields) {
                if (f.equals("QTY") || f.equals("PX")) {
                    numbers.put(f, new double[n]);
                } else {
                    texts.put(f, new String[n]);
                }
            }
            for (int i = 0; i < n; i++) {
                Map<?, ?> m = (Map<?, ?>) docs.get(i).data().unwrap();
                ids[i] = docs.get(i).ref().id();
                for (String f : fields) {
                    Object v = m.get(f);
                    if (numbers.containsKey(f)) {
                        numbers.get(f)[i] = v == null ? Double.NaN : ((Number) v).doubleValue();
                    } else {
                        texts.get(f)[i] = v == null ? null : String.valueOf(v);
                    }
                }
            }
            return Optional.of(new ColumnSet(ids, numbers, texts, null));
        }

        public boolean project(List<String> fields, KindBindings.Projection sink) {
            reads.incrementAndGet();
            for (EntityDocument d : docs) {
                Map<?, ?> m = (Map<?, ?>) d.data().unwrap();
                sink.row(d.ref().id(), fields.stream().map(m::get).toArray());
            }
            return true;
        }

        public Map<String, DataNode> fetch(Collection<String> ids) {
            reads.incrementAndGet();
            Map<String, DataNode> out = new LinkedHashMap<>();
            docs.stream().filter(d -> ids.contains(d.ref().id())).forEach(d -> out.put(d.ref().id(), d.data()));
            return out;
        }
    }

    static DrishtiAuthoriser.RowRule rule(String text, Map<String, List<Object>> user) {
        RowPredicate p = RowPredicate.parse(text, user);
        return new DrishtiAuthoriser.RowRule(p.text(), row -> p.test(DataNode.of(row)), p);
    }

    static DrishtiAuthoriser.Rights rights() {
        return new DrishtiAuthoriser.Rights() {
            public boolean mayOpen(Principal p, String kind) {
                return !p.user().equals("nobody");
            }

            public String signature(Principal p) {
                return p.securitySignature();
            }

            public DrishtiAuthoriser.RowRule rows(Principal p, String kind) {
                return switch (p.user()) {
                    case "half" -> rule("DESK = 'FX'", null);
                    case "few" -> rule("DESK in ('D1', 'D2', 'D3')", null);
                    case "many" -> rule("DESK in $user.desks and CCY <> 'JPY'", Map.of("desks", List.of("FX", "EQ")));
                    case "cut" -> rule("TRADER_ID = 'TRDR-T0007' or DESK = 'RATES'", null);
                    default -> null;
                };
            }

            public UnaryOperator<Map<String, Object>> redact(Principal p) {
                return masks(p) ? r -> {
                    Map<String, Object> m = new LinkedHashMap<>(r);
                    m.computeIfPresent("TRADER_ID", (k, v) -> Map.of("$masked", true));
                    return m;
                } : null;
            }

            private boolean masks(Principal p) {
                return p.user().equals("mask") || p.user().equals("cut");
            }

            public boolean masked(Principal p, String field) {
                return masks(p) && field.equals("TRADER_ID");
            }

            public boolean masksValues(Principal p) {
                return false;
            }

            public String readOnly(Principal p, LiveTableSpec spec) {
                return "read only";
            }

            public List<String> formRoles(Principal p) {
                return p.roles();
            }
        };
    }

    /** One table over a bindings (whose store may be absent), read by columns where {@code plain} says so. */
    static List<EntityDocument> documents(int n) {
        Random r = new Random(20261215L);
        List<EntityDocument> docs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            docs.add(trade(i, r));
        }
        return docs;
    }

    static List<EntityDocument> shuffled(List<EntityDocument> docs) {
        List<EntityDocument> out = new ArrayList<>(docs);
        Collections.shuffle(out, new Random(5));
        return out;
    }

    static final class Rig implements AutoCloseable {
        final LiveTablesAdapterTest.Bindings b = new LiveTablesAdapterTest.Bindings();
        final Store store;
        final LiveTables lt;
        final FrameQuery fq;
        final ProtocolHost host;
        final ComputeService svc;
        final FrameService fs;

        Rig(Path dir, int n, boolean paged, Predicate<String> plain) throws Exception {
            this(dir, documents(n), paged, plain);
        }

        Rig(Path dir, List<EntityDocument> docs, boolean paged, Predicate<String> plain) throws Exception {
            this(dir, new Store(shuffled(docs)), docs, paged, plain);
        }

        /** Over a store of its own (the load test's arrays), the documents the rows would be read from (none for a store the rows never read). */
        Rig(Path dir, KindBindings.Store held, List<EntityDocument> docs, boolean paged, Predicate<String> plain) throws Exception {
            b.docs.addAll(docs);
            store = held instanceof Store s ? s : null;
            if (paged) {
                b.store = held;
            }
            Map<String, LiveTableSpec> specs = new LinkedHashMap<>();
            lt = new LiveTables(new LiveTables.Resolver() {
                public SnapshotSource snapshot(String kind) {
                    return new KindSnapshot(kind, b, List.of("TRADE_ID"));
                }

                public LiveStream stream(String kind) {
                    return new KindStream(kind, b, List.of("TRADE_ID"));
                }
            }, LiveTables.Options.DEFAULTS.withUpkeepMs(0).withFlushMs(10), Clock.systemUTC());
            DrishtiAuthoriser auth = new DrishtiAuthoriser(specs::get, rights());
            lt.authoriser(auth);
            LiveTableSpec spec = LiveTableSpec.read(TRADES, "trade.live.yaml", DrishtiLiveTables.PROFILE_KEYS, f -> true);
            specs.put("trade", spec);
            lt.declare(spec);
            FrameQueryTest base = new FrameQueryTest();
            base.dir = dir;
            svc = base.service(base.settings());
            fs = new FrameService(svc);
            fs.start();
            fq = new FrameQuery(fs, null, FrameQuery.Limits.DEFAULTS);
            host = new ProtocolHost("/rdp", fq.over(lt, new LiveColumns(auth, specs::get, b, plain, lt)));
        }

        FrameService frames() {
            return fs;
        }

        Map<String, Object> ask(Principal p, Map<String, Object> plan) {
            return FrameQueryTest.body(host.handle(p, "POST", "/tables/trade/query", Map.of(), query(plan)));
        }

        ProtocolHost.Answer answer(Principal p, Map<String, Object> plan) {
            return host.handle(p, "POST", "/tables/trade/query", Map.of(), query(plan));
        }

        @Override
        public void close() {
            lt.close();
            svc.close();
        }
    }

    static Map<String, Object> query(Map<String, Object> plan) {
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("frame", Map.of("plan", plan, "sources", Map.of("t", "trade")));
        return q;
    }

    /** {@code group by key, sum of value}, sorted by the key. */
    static Map<String, Object> groupSum(String key, String value) {
        Map<String, Object> agg = FrameQueryTest.node("group_by", List.of(FrameQueryTest.scan("t")), List.of(FrameQueryTest.expr("alias",
                List.of(FrameQueryTest.expr("sum", List.of(FrameQueryTest.col(value)), Map.of())), Map.of("name", "S"))), Map.of("keys", List.of(key)));
        return Map.of("v", 1L, "root", FrameQueryTest.node("sort", List.of(agg), List.of(), Map.of("by", List.of(key), "descending", List.of(), "nulls_last", true)));
    }

    static Map<String, Object> scanAll() {
        return Map.of("v", 1L, "root", FrameQueryTest.scan("t"));
    }

    static Map<String, Object> sortBy(String col) {
        return Map.of("v", 1L, "root", FrameQueryTest.node("sort", List.of(FrameQueryTest.scan("t")), List.of(), Map.of("by", List.of(col), "descending", List.of(), "nulls_last", true)));
    }

    @SuppressWarnings("unchecked")
    static List<Object> names(Map<String, Object> answer) {
        return (List<Object>) answer.get("columns");
    }

    /** What the rule of each viewer keeps of the documents, by the rule's own test of the stored row. */
    static long keeps(Rig rig, Principal p) throws Exception {
        DrishtiAuthoriser.RowRule r = rights().rows(p, "trade");
        return rig.b.docs.stream().filter(d -> r == null || r.test().test((Map<String, Object>) d.data().unwrap())).count();
    }

    @Test
    void theColumnsAnswerWhatTheRowsAnswerForEveryViewerAndPlan() throws Exception {
        try (Rig rig = new Rig(dir, 300, true, s -> true)) {
            List<Map<String, Object>> plans = List.of(groupSum("DESK", "PX"), groupSum("CCY", "QTY"), scanAll(), sortBy("QTY"));
            long columnar = 0;
            for (Principal p : List.of(ADMIN, HALF, MANY, MASKED, CUT)) {
                for (Map<String, Object> plan : plans) {
                    rig.fq.rowsOnly(false);
                    Map<String, Object> byColumns = rig.ask(p, plan);
                    long after = rig.fq.counters().getOrDefault("columnar", 0L);
                    assertThat(after).as(p.user() + " read by columns").isGreaterThan(columnar);
                    columnar = after;
                    rig.fq.rowsOnly(true);
                    Map<String, Object> byRows = rig.ask(p, plan);
                    assertThat(byColumns).as(p.user() + " " + plan).isEqualTo(byRows);
                    assertThat(byColumns.get("columns")).as(String.valueOf(byColumns)).isNotNull();
                }
                Map<String, Object> all = rig.ask(p, scanAll());
                assertThat(all.get("total")).as(p.user() + " sees what its rule keeps").isEqualTo(keeps(rig, p));
                if (p.user().equals("mask") || p.user().equals("cut")) {
                    assertThat(names(all)).doesNotContain("TRADER_ID");
                } else {
                    assertThat(names(all)).contains("TRADER_ID");
                }
            }
            assertThat(keeps(rig, HALF)).isBetween(20L, 280L);
            assertThat(keeps(rig, CUT)).isBetween(20L, 280L);
            assertThat(rig.fq.counters().get("rows")).isGreaterThan(0L);
            assertThat(rig.fq.counters().keySet()).noneMatch(k -> k.startsWith("fallback."));
        }
    }

    @Test
    void theRowsComeInTheOrderOfTheKeyWhateverOrderTheStoreHoldsThem() throws Exception {
        try (Rig rig = new Rig(dir, 120, true, s -> true)) {
            Map<String, Object> all = rig.ask(ADMIN, scanAll());
            List<String> ids = new ArrayList<>();
            int at = ((List<?>) all.get("columns")).indexOf("TRADE_ID");
            ((List<?>) all.get("values")).forEach(r -> ids.add(String.valueOf(((List<?>) r).get(at))));
            assertThat(ids).hasSize(120).isSorted();
            assertThat(rig.store.docs.get(0).ref().id()).as("the store does not hold them in key order").isNotEqualTo("T0000");
        }
    }

    @Test
    void aStepOverAMaskedColumnIsForbiddenBeforeTheStoreIsReadAndAMaskedColumnNeverEntersAFrame() throws Exception {
        try (Rig rig = new Rig(dir, 200, true, s -> true)) {
            int before = rig.store.reads.get();
            ProtocolHost.Answer a = rig.answer(MASKED, sortBy("TRADER_ID"));
            assertThat(a.status()).isEqualTo(403);
            assertThat(FrameQueryTest.code(a)).isEqualTo("rdp.forbidden");
            assertThat(rig.store.reads.get()).as("no read of the store for a forbidden step").isEqualTo(before);
            assertThat(rig.fq.counters()).doesNotContainKeys("columnar", "rows");
            assertThat(rig.answer(ADMIN, sortBy("TRADER_ID")).status()).isEqualTo(200);
            // a rule that reads the masked column still cuts rows, and the column is not in the frame
            Map<String, Object> cut = rig.ask(CUT, scanAll());
            assertThat(names(cut)).doesNotContain("TRADER_ID");
            assertThat(cut.get("total")).isEqualTo(keeps(rig, CUT));
            assertThat(rig.fq.counters().get("columnar")).isGreaterThan(0L);
            assertThat(rig.store.asked).as("the rule's field is read for the rule").anyMatch(f -> f.contains("TRADER_ID"));
            assertThat(rig.answer(CUT, sortBy("TRADER_ID")).status()).isEqualTo(403);
        }
    }

    @Test
    void aRefusedViewerATableThatIsNotTheKindsOwnNoPagedStoreAndALiveChangeAreReadAsRowsAndCounted() throws Exception {
        try (Rig rig = new Rig(dir, 100, true, s -> true)) {
            int before = rig.store.reads.get();
            ProtocolHost.Answer no = rig.answer(NOBODY, groupSum("DESK", "PX"));
            assertThat(no.status()).isBetween(403, 404);
            assertThat(rig.store.reads.get()).as("a refused viewer reads nothing").isEqualTo(before);
            // a live change: the first read opens the table; the change shadows the store, so the rows answer
            rig.fq.rowsOnly(false);
            assertThat(rig.ask(ADMIN, groupSum("DESK", "PX"))).isNotNull();
            assertThat(rig.fq.counters().get("columnar")).isEqualTo(1L);
            EntityDocument changed = new EntityDocument(EntityRef.of("trade", "T0001"), DataNode.of(new LinkedHashMap<>(Map.of("TRADE_ID", "T0001", "CCY", "EUR", "DESK", "FX",
                    "TRADER_ID", "TRDR-T0001", "QTY", 5L, "PX", 99999.0))), new Provenance("lake", 2, Instant.now(), false));
            rig.b.live(changed);
            long end = System.currentTimeMillis() + 5_000;
            while (System.currentTimeMillis() < end && !String.valueOf(rig.lt.version("trade", ADMIN).get("seq")).matches("[1-9]\\d*")) {
                Thread.sleep(20);
            }
            Map<String, Object> live = rig.ask(ADMIN, groupSum("DESK", "PX"));
            assertThat(rig.fq.counters().get("fallback.live")).isEqualTo(1L);
            rig.fq.rowsOnly(true);
            assertThat(live).isEqualTo(rig.ask(ADMIN, groupSum("DESK", "PX")));
            assertThat(((List<?>) live.get("values")).stream().map(r -> (List<?>) r).filter(r -> r.get(0).equals("FX")).mapToDouble(r -> ((Number) r.get(1)).doubleValue()).sum())
                    .as("the changed row is in the answer").isGreaterThan(99_999.0);
        }
        try (Rig rig = new Rig(dir, 50, true, s -> false)) {
            rig.ask(ADMIN, groupSum("DESK", "PX"));
            assertThat(rig.fq.counters()).containsEntry("fallback.table", 1L).containsEntry("rows", 1L).doesNotContainKey("columnar");
        }
        try (Rig rig = new Rig(dir, 50, false, s -> true)) {
            Map<String, Object> got = rig.ask(ADMIN, groupSum("DESK", "PX"));
            assertThat(got.get("total")).isNotNull();
            assertThat(rig.fq.counters()).containsEntry("fallback.tier", 1L).containsEntry("rows", 1L).doesNotContainKey("columnar");
        }
    }
}
