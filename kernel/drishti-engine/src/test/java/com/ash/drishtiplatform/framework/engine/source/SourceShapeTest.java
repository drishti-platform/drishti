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
package com.ash.drishtiplatform.framework.engine.source;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.ScanRequest;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.Subscription;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Several source systems feeding one canonical kind (DATA_LAKE_GUIDE.md, "Several source systems: shared or separate tables"): a shared
 * table split by {@code where}, separate tables, {@code set} stamping, {@code map} renames with Raw JSON's native record, two live
 * connectors, a system switched off and on, and the refusals ({@code DRS-5034}). The shape is applied where every connector meets the router,
 * whatever its plugin; {@code SourceShapeParityTest} (drishti-it) reads the same rows from Delta, Iceberg and files.
 */
@Tag("kernel")
class SourceShapeTest {

    /** The tables of the stand-in store, by name: rows by id. */
    static final Map<String, Map<String, Map<String, Object>>> TABLES = new ConcurrentHashMap<>();
    /** The live feeds of the stand-in store, by table. */
    static final Map<String, List<Consumer<EntityDocument>>> FEEDS = new ConcurrentHashMap<>();

    @TempDir
    Path tmp;

    /** A store that reads one table ({@code table} setting) as documents, columns, hits and a live feed: any plugin's stand-in. */
    public static final class Store implements SourcePlugin {
        private String table;
        private String name = "store";
        private String refuse = "";
        private String crash = "";

        @Override
        public PluginManifest manifest() {
            return new PluginManifest("store", "t", Set.of("trade"), new SourceCapabilities(true, false, true));
        }

        @Override
        public void start(SourceContext c) {
            table = c.setting("table", "trades");
            name = c.setting("source-name", "store");
            refuse = c.setting("refuse", "");
            crash = c.setting("crash", "");
        }

        private Map<String, Map<String, Object>> rows() {
            return TABLES.getOrDefault(table, Map.of());
        }

        private EntityDocument doc(String id, Map<String, Object> row) {
            return new EntityDocument(EntityRef.of("trade", id), DataNode.of(row), new Provenance(name, 1, Instant.now(), false));
        }

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            Map<String, Object> r = rows().get(ref.id());
            return r == null ? Optional.empty() : Optional.of(doc(ref.id(), r));
        }

        @Override
        public boolean documents(String kind, AsOf asOf, Consumer<EntityDocument> sink) {
            if (!refuse.isEmpty()) {
                throw new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.ENTITY_NOT_FOUND, refuse);
            }
            if (!crash.isEmpty()) {
                throw new IllegalStateException(crash);
            }
            rows().forEach((id, r) -> sink.accept(doc(id, r)));
            return true;
        }

        @Override
        public List<EntityHit> search(String kind, String text, int limit) {
            return rows().keySet().stream().filter(id -> id.contains(text)).map(id -> new EntityHit(EntityRef.of("trade", id), id, "")).toList();
        }

        @Override
        public Set<String> columnar(String kind) {
            Set<String> out = new TreeSet<>();
            rows().values().forEach(r -> out.addAll(r.keySet()));
            return out;
        }

        @Override
        public Optional<ColumnSet> columns(String kind, Collection<String> paths, AsOf asOf) {
            List<String> ids = new ArrayList<>(rows().keySet());
            Map<String, String[]> texts = new LinkedHashMap<>();
            Map<String, double[]> numbers = new LinkedHashMap<>();
            for (String p : paths) {
                boolean num = rows().values().stream().anyMatch(r -> r.get(p) instanceof Number);
                if (num) {
                    double[] v = new double[ids.size()];
                    for (int i = 0; i < v.length; i++) {
                        Object x = rows().get(ids.get(i)).get(p);
                        v[i] = x instanceof Number n ? n.doubleValue() : Double.NaN;
                    }
                    numbers.put(p, v);
                } else {
                    String[] v = new String[ids.size()];
                    for (int i = 0; i < v.length; i++) {
                        Object x = rows().get(ids.get(i)).get(p);
                        v[i] = x == null ? null : String.valueOf(x);
                    }
                    texts.put(p, v);
                }
            }
            return Optional.of(new ColumnSet(ids.toArray(String[]::new), numbers, texts, null));
        }

        /** The where each read was given (the connector's pushdown). */
        static final List<List<ScanRequest.Filter>> WHERES = new CopyOnWriteArrayList<>();

        @Override
        public Optional<ColumnSet> columns(String kind, Collection<String> paths, AsOf asOf, List<ScanRequest.Filter> where) {
            WHERES.add(where);
            return columns(kind, paths, asOf);                    // a store that leaves nothing out: the connector's own test decides
        }

        @Override
        public boolean documents(String kind, AsOf asOf, List<ScanRequest.Filter> where, Consumer<EntityDocument> sink) {
            WHERES.add(where);
            return documents(kind, asOf, sink);
        }

        @Override
        public Optional<com.ash.drishtiplatform.api.ArrowScan> scan(ScanRequest request) {
            throw new AssertionError("a shaped connector never scans its plugin directly");
        }

        @Override
        public Subscription subscribe(EntityRef ref, Consumer<EntityDocument> listener) {
            return subscribeKind(ref.kind(), listener);
        }

        @Override
        public Subscription subscribeKind(String kind, Consumer<EntityDocument> listener) {
            FEEDS.computeIfAbsent(table, t -> new CopyOnWriteArrayList<>()).add(listener);
            return () -> FEEDS.get(table).remove(listener);
        }

        @Override
        public boolean pushes(EntityRef ref) {
            return true;
        }

        @Override
        public Optional<String> dataVersion(String kind) {
            return Optional.of("v1");
        }
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    @BeforeEach
    void tables() {
        TABLES.clear();
        FEEDS.clear();
        Map<String, Map<String, Object>> shared = new ConcurrentHashMap<>();
        shared.put("E1", row("TRADE_ID", "E1", "SOURCE_SYSTEM", "ALPHA", "DESK", "RATES-NY", "NOTIONAL", 100.0));
        shared.put("E2", row("TRADE_ID", "E2", "SOURCE_SYSTEM", "ALPHA", "DESK", "FX-LDN", "NOTIONAL", 200.0));
        shared.put("C1", row("TRADE_ID", "C1", "SOURCE_SYSTEM", "BETA", "DESK", "RATES-NY", "NOTIONAL", 300.0));
        TABLES.put("trades", shared);
        Map<String, Map<String, Object>> alpha = new ConcurrentHashMap<>();
        alpha.put("E9", row("TRAN_NUM", "E9", "PORTFOLIO", "RATES-NY", "NOTIONAL_AMT", "1,500")); // native names, no SOURCE_SYSTEM
        TABLES.put("trade_alpha", alpha);
        Map<String, Map<String, Object>> swap = new ConcurrentHashMap<>();
        swap.put("S1", row("TRADE_ID", "S1", "DESK", "FX-LDN", "NOTIONAL", 50.0));
        TABLES.put("trade_delta", swap);
    }

    private SourceRouter router(Map<String, Map<String, String>> connectors) {
        var cfg = new LinkedHashMap<String, SourcesProperties.ConnectorSettings>();
        connectors.forEach((n, s) -> cfg.put(n, new SourcesProperties.ConnectorSettings("store", true, List.of("trade"), s)));
        var props = new SourcesProperties(Map.of(), null, Map.of(), Duration.ofSeconds(2), null, cfg, tmp.toString(), null, null, null);
        SourceRegistry registry = new SourceRegistry(List.of(new Store()), props, new JsonCodec());
        registry.shapeBases(List.of(tmp));
        SourceRouter r = new SourceRouter(registry, props, Executors.newVirtualThreadPerTaskExecutor());
        r.bind(Map.of("trade", List.copyOf(connectors.keySet())));
        return r;
    }

    private static Map<String, String> settings(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(kv[i], kv[i + 1]);
        }
        return m;
    }

    private static Map<String, Map<String, Object>> all(SourceRouter r) {
        Map<String, Map<String, Object>> out = new java.util.TreeMap<>();
        r.documents("trade", AsOf.LATEST, d -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) d.data().unwrap();
            assertThat(out.put(d.ref().id(), m)).as("each record once: " + d.ref().id()).isNull();
        });
        return out;
    }

    private SourceRouter sharedSplit() {
        Map<String, Map<String, String>> c = new LinkedHashMap<>();
        c.put("trade-alpha", settings("table", "trades", "union", "true", "where", "SOURCE_SYSTEM = 'ALPHA'"));
        c.put("trade-beta", settings("table", "trades", "union", "true", "where", "SOURCE_SYSTEM = 'BETA'"));
        return router(c);
    }

    @Test
    void aCallerThatStopsReadingGetsItsOwnExceptionBackNotASourceFailure() {
        final class Enough extends RuntimeException {
        }
        SourceRouter r = sharedSplit();
        // a download whose client went away, or a page that has its rows: the source did not fail (it was DRS-1003 "failed reading every trade")
        assertThatThrownBy(() -> r.documents("trade", AsOf.LATEST, d -> {
            throw new Enough();
        })).isInstanceOf(Enough.class);
        assertThat(all(r).keySet()).containsExactly("C1", "E1", "E2");
    }

    @Test
    void aSourceThatRefusesInWordsIsPassedOnAsItIsAndACrashIsASourceFailure() {
        // a computed kind with no inputs yet refuses in words: the caller gets that refusal, its code and its reason, not DRS-1003 with the
        // reason lost (drill of 2026-11-15: bare POS and PORT answered 502 "failed reading every position")
        SourceRouter refusing = router(Map.of("var-positions", settings("table", "none", "refuse", "no P&L vectors in any connector")));
        assertThatThrownBy(() -> refusing.documents("trade", AsOf.LATEST, d -> { }))
                .isExactlyInstanceOf(com.ash.drishtiplatform.api.error.DrishtiException.class).hasMessageContaining("no P&L vectors in any connector")
                .satisfies(e -> assertThat(((com.ash.drishtiplatform.api.error.DrishtiException) e).errorCode()).isEqualTo(com.ash.drishtiplatform.api.error.ErrorCode.ENTITY_NOT_FOUND));
        SourceRouter crashing = router(Map.of("broken", settings("table", "none", "crash", "a driver's message with a host in it")));
        assertThatThrownBy(() -> crashing.documents("trade", AsOf.LATEST, d -> { }))
                .isInstanceOf(SourceFailure.class).hasMessageContaining("broken failed reading every trade").hasMessageNotContaining("host");
    }

    @Test
    void aSharedTableIsSplitBetweenTwoSystemsByWhere() throws Exception {
        SourceRouter r = sharedSplit();
        assertThat(all(r).keySet()).containsExactly("C1", "E1", "E2");
        EntityDocument c1 = r.fetch(EntityRef.of("trade", "C1")).get();
        assertThat(c1.provenance().source()).as("the record came from the Beta connector").isEqualTo("trade-beta");
        assertThat(r.fetch(EntityRef.of("trade", "E1")).get().provenance().source()).isEqualTo("trade-alpha");
        assertThat(r.search("trade", "1", 10, Duration.ofSeconds(2)).stream().map(h -> h.ref().id()).toList())
                .as("each hit once, from its own system's connector").containsExactlyInAnyOrder("E1", "C1");
        ColumnSet cs = r.columns("trade", List.of("TRADE_ID", "SOURCE_SYSTEM", "NOTIONAL"), AsOf.LATEST, Duration.ofSeconds(2)).orElseThrow();
        Map<String, Object> bySystem = new java.util.TreeMap<>();
        for (int i = 0; i < cs.size(); i++) {
            bySystem.merge(String.valueOf(cs.value("SOURCE_SYSTEM", i)), cs.value("NOTIONAL", i), (a, b) -> (Double) a + (Double) b);
        }
        assertThat(bySystem).containsEntry("ALPHA", 300.0).containsEntry("BETA", 300.0).hasSize(2);
        assertThat(r.registry().shape("trade-alpha").orElseThrow().where().pushdown())
                .as("pushed down for partition and file pruning").containsExactly(new ScanRequest.Filter("SOURCE_SYSTEM", ScanRequest.Op.EQ, List.of("ALPHA")));
    }

    @Test
    void theWhereReachesTheStoreOnEveryBulkRead() throws Exception {
        Store.WHERES.clear();
        SourceRouter r = sharedSplit();
        assertThat(all(r).keySet()).containsExactly("C1", "E1", "E2");
        assertThat(r.columns("trade", List.of("TRADE_ID", "SOURCE_SYSTEM", "NOTIONAL"), AsOf.LATEST, Duration.ofSeconds(2)).orElseThrow().size()).isEqualTo(3);
        ScanRequest.Filter alpha = new ScanRequest.Filter("SOURCE_SYSTEM", ScanRequest.Op.EQ, List.of("ALPHA"));
        ScanRequest.Filter beta = new ScanRequest.Filter("SOURCE_SYSTEM", ScanRequest.Op.EQ, List.of("BETA"));
        assertThat(Store.WHERES).as("documents and columns, each connector its own where").contains(List.of(alpha), List.of(beta));
        assertThat(Store.WHERES).allSatisfy(w -> assertThat(w).hasSize(1));
    }

    @Test
    void separateTablesWithSetStampingAndMapRenames() throws Exception {
        Files.createDirectories(tmp.resolve("mappings"));
        Files.writeString(tmp.resolve("mappings/alpha-trade.yaml"), "format: 1\nfields:\n  TRAN_NUM: TRADE_ID\n  PORTFOLIO: DESK\n"
                + "  NOTIONAL_AMT: { to: NOTIONAL, cast: number }\n");
        Map<String, Map<String, String>> c = new LinkedHashMap<>();
        c.put("trade-alpha", settings("table", "trade_alpha", "union", "true", "set.SOURCE_SYSTEM", "ALPHA", "map", "mappings/alpha-trade.yaml"));
        c.put("trade-delta", settings("table", "trade_delta", "union", "true", "set.SOURCE_SYSTEM", "DELTA"));
        SourceRouter r = router(c);
        Map<String, Map<String, Object>> rows = all(r);
        assertThat(rows.get("E9")).containsEntry("TRADE_ID", "E9").containsEntry("DESK", "RATES-NY").containsEntry("NOTIONAL", 1500.0)
                .containsEntry("SOURCE_SYSTEM", "ALPHA").doesNotContainKeys("TRAN_NUM", "PORTFOLIO", "NOTIONAL_AMT");
        assertThat(rows.get("S1")).containsEntry("SOURCE_SYSTEM", "DELTA");
        assertThat(r.registry().fetchNative("trade-alpha", EntityRef.of("trade", "E9"), null).orElseThrow().data().unwrap())
                .as("Raw JSON: the source's native record, before map").isEqualTo(TABLES.get("trade_alpha").get("E9"));
        assertThat(r.registry().systems().allowed()).isEmpty();
        assertThat(r.registry().connectorsBySystem()).containsEntry("ALPHA", List.of("trade-alpha")).containsEntry("DELTA", List.of("trade-delta"));
        ColumnSet cs = r.columns("trade", List.of("TRADE_ID", "SOURCE_SYSTEM", "DESK"), AsOf.LATEST, Duration.ofSeconds(2)).orElseThrow();
        assertThat(cs.size()).isEqualTo(2);
        assertThat(r.columnar("trade")).contains("TRADE_ID", "DESK", "SOURCE_SYSTEM");
    }

    @Test
    void theSourceDesignersMapFormReadsTheSame() throws Exception {
        // canonical: {from: native, cast, values: {native value: canonical value}} or canonical: {value: constant}; set: and keep: of the file
        Files.writeString(tmp.resolve("alpha-designer.yaml"), "fields:\n  TRADE_ID: { from: TRAN_NUM }\n  DESK: { from: PORTFOLIO, values: { RATES-NY: "
                + "RATES-NEW-YORK } }\n  NOTIONAL: { from: NOTIONAL_AMT, cast: number }\n  ASSET_CLASS: { value: RATES }\nset:\n  SOURCE_SYSTEM: ALPHA\n"
                + "keep: false\n");
        Map<String, Map<String, String>> c = new LinkedHashMap<>();
        c.put("trade-alpha", settings("table", "trade_alpha", "map", "alpha-designer.yaml"));
        SourceRouter r = router(c);
        assertThat(r.registry().failures()).isEmpty();
        assertThat(all(r).get("E9")).containsExactlyInAnyOrderEntriesOf(Map.of("TRADE_ID", "E9", "DESK", "RATES-NEW-YORK", "NOTIONAL", 1500.0,
                "ASSET_CLASS", "RATES", "SOURCE_SYSTEM", "ALPHA"));
        assertThat(r.registry().shape("trade-alpha").orElseThrow().system()).contains("ALPHA");
        ColumnSet cs = r.columns("trade", List.of("TRADE_ID", "DESK", "ASSET_CLASS", "SOURCE_SYSTEM"), AsOf.LATEST, Duration.ofSeconds(2)).orElseThrow();
        assertThat(List.of(cs.value("TRADE_ID", 0), cs.value("DESK", 0), cs.value("ASSET_CLASS", 0), cs.value("SOURCE_SYSTEM", 0)))
                .containsExactly("E9", "RATES-NEW-YORK", "RATES", "ALPHA");
    }

    @Test
    void twoLiveConnectorsMergeIntoOneFeedEachPassingItsOwnSystem() {
        SourceRouter r = sharedSplit();
        List<String> got = new CopyOnWriteArrayList<>();
        Subscription s = r.subscribeKind("trade", d -> got.add(d.ref().id() + "@" + d.provenance().source()));
        assertThat(FEEDS.get("trades")).hasSize(2);
        for (Consumer<EntityDocument> feed : FEEDS.get("trades")) {   // one message of each system on the shared topic, seen by both
            feed.accept(new EntityDocument(EntityRef.of("trade", "E7"), DataNode.of(row("TRADE_ID", "E7", "SOURCE_SYSTEM", "ALPHA")),
                    new Provenance("k", 2, Instant.now(), true)));
            feed.accept(new EntityDocument(EntityRef.of("trade", "C7"), DataNode.of(row("TRADE_ID", "C7", "SOURCE_SYSTEM", "BETA")),
                    new Provenance("k", 2, Instant.now(), true)));
        }
        assertThat(got).as("each message once, through its own system's connector").containsExactlyInAnyOrder("E7@k", "C7@k");
        s.close();
    }

    @Test
    void aSystemSwitchedOffLeavesEveryReadAndComesBackWhenOn() throws Exception {
        SourceRouter r = sharedSplit();
        SourceSystems systems = r.registry().systems();
        String fresh = r.dataVersion("trade", AsOf.LATEST).orElse("");
        systems.installed(List.of(new SourceSystems.System("ALPHA", "source-alpha", Set.of("trade"), true),
                new SourceSystems.System("BETA", "source-beta", Set.of("trade"), true)));
        assertThat(systems.allowed()).containsExactly("ALPHA", "BETA");   // in name order
        assertThat(r.dataVersion("trade", AsOf.LATEST).orElse("")).as("the systems registered at start, every one on: no version moved "
                + "(an engine's session opened before is not stale)").isEqualTo(fresh);
        List<String> got = new CopyOnWriteArrayList<>();
        r.subscribeKind("trade", d -> got.add(d.ref().id()));
        String before = r.dataVersion("trade", AsOf.LATEST).orElse("");

        assertThat(systems.switchTo("ALPHA", false)).isTrue();
        assertThat(all(r).keySet()).containsExactly("C1");
        assertThat(r.fetch(EntityRef.of("trade", "E1")).handle((d, e) -> d).join()).isNull();
        assertThat(r.search("trade", "1", 10, Duration.ofSeconds(2)).stream().map(h -> h.ref().id()).toList()).containsExactly("C1");
        assertThat(r.columns("trade", List.of("TRADE_ID"), AsOf.LATEST, Duration.ofSeconds(2)).orElseThrow().size()).isEqualTo(1);
        assertThat(r.excluded("trade")).containsExactly("ALPHA");
        assertThat(r.excluded("scenario-pv")).as("a kind no source system feeds (VaR's scenario PVs) excludes nothing").isEmpty();
        assertThat(r.dataVersion("trade", AsOf.LATEST).orElse("")).as("a set paged from the store reads again").isNotEqualTo(before);
        FEEDS.get("trades").forEach(f -> f.accept(new EntityDocument(EntityRef.of("trade", "E8"), DataNode.of(row("SOURCE_SYSTEM", "ALPHA")),
                new Provenance("k", 3, Instant.now(), true))));
        assertThat(got).as("its live feed stops").isEmpty();

        systems.switchTo("BETA", false);
        assertThat(all(r)).as("every system off: the kind is empty, with no error").isEmpty();

        systems.switchTo("ALPHA", true);
        systems.switchTo("BETA", true);
        assertThat(all(r).keySet()).containsExactly("C1", "E1", "E2");
        assertThat(r.dataVersion("trade", AsOf.LATEST).orElse("")).as("every system on again: the version of the same rows").isEqualTo(before);
        assertThat(r.excluded("trade")).isEmpty();
    }

    @Test
    void aSharedTableReadWithoutWhereStillDropsTheRowsOfASystemOff() {
        Map<String, Map<String, String>> c = new LinkedHashMap<>();
        c.put("trade-all", settings("table", "trades"));
        SourceRouter r = router(c);
        r.registry().systems().installed(List.of(new SourceSystems.System("ALPHA", "source-alpha", Set.of("trade"), false)));
        assertThat(all(r).keySet()).containsExactly("C1");
    }

    /**
     * A relative {@code map:} is anchored to the connector's own module folder (a template's {@code module-dir}), else the site's connectors
     * folder, both absolute; never the working folder. A map in neither refuses the connector naming the absolute paths tried, so a source
     * system never reads zero trades in silence (the relative-path audit).
     */
    @Test
    void aMapIsReadFromTheModuleOrTheConnectorsFolderNeverTheWorkingFolder() throws Exception {
        Path module = Files.createDirectories(tmp.resolve("modules/source-x/mappings"));
        Files.writeString(module.resolve("x-trade.yaml"), "fields:\n  DEAL: TRADE_ID\n");
        Path site = Files.createDirectories(tmp.resolve("site-connectors/mappings"));
        Files.writeString(site.resolve("y-trade.yaml"), "fields:\n  DEAL: TRADE_ID\n");
        List<Path> bases = List.of(tmp.resolve("site-connectors"));
        assertThat(SourceShape.of("trade-x", settings("map", "mappings/x-trade.yaml", "module-dir", tmp.resolve("modules/source-x").toString()), bases)
                .none()).isFalse();
        assertThat(SourceShape.of("trade-y", settings("map", "mappings/y-trade.yaml"), bases).none()).as("a site file's map: the connectors folder")
                .isFalse();
        // a map that is only relative to the working folder (the test's: the module's folder) is not found, and the paths tried are named
        Files.createDirectories(Path.of("mappings"));
        Path cwd = Path.of("mappings/cwd-only-trade.yaml");
        try {
            Files.writeString(cwd, "fields:\n  DEAL: TRADE_ID\n");
            assertThatThrownBy(() -> SourceShape.of("trade-z", settings("map", "mappings/cwd-only-trade.yaml"), List.of()))
                    .hasMessageContaining("DRS-5034").hasMessageContaining("is not found; looked for nowhere");
            assertThatThrownBy(() -> SourceShape.of("trade-z", settings("map", "mappings/cwd-only-trade.yaml", "module-dir",
                    tmp.resolve("modules/source-x").toString()), bases))
                    .hasMessageContaining(tmp.resolve("modules/source-x/mappings/cwd-only-trade.yaml").toString())
                    .hasMessageContaining(tmp.resolve("site-connectors/mappings/cwd-only-trade.yaml").toString());
        } finally {
            Files.deleteIfExists(cwd);
            try (var left = Files.list(Path.of("mappings"))) {
                if (left.findAny().isEmpty()) {
                    Files.delete(Path.of("mappings"));
                }
            }
        }
    }

    @Test
    void aPredicateOrAMapThatCannotBeUsedRefusesTheConnectorWithItsCode() throws Exception {
        Files.writeString(tmp.resolve("bad-cast.yaml"), "fields:\n  A: { to: B, cast: money }\n");
        Map<String, Map<String, String>> c = new LinkedHashMap<>();
        c.put("trade-bad-where", settings("table", "trades", "where", "SOURCE_SYSTEM = = 'X'"));
        c.put("trade-bad-map", settings("table", "trades", "map", "bad-cast.yaml"));
        c.put("trade-no-map", settings("table", "trades", "map", "nowhere.yaml"));
        c.put("trade-user", settings("table", "trades", "where", "DESK in $user.desks"));
        SourceRouter r = router(c);
        Map<String, String> failed = r.registry().failures();
        assertThat(failed.get("trade-bad-where")).startsWith("DRS-5034 connector trade-bad-where: where:");
        assertThat(failed.get("trade-bad-map")).contains("DRS-5034").contains("money");
        assertThat(failed.get("trade-no-map")).contains("DRS-5034").contains("nowhere.yaml is not found");
        assertThat(failed.get("trade-user")).contains("DRS-5034").contains("role's row rule");
    }

    @Test
    void rowPredicatesReadTheWayAFilterIsWritten() {
        Map<String, List<Object>> user = Map.of("desks", List.of("RATES-NY", "RATES-LDN"), "desk", List.of("RATES-NY"));
        RowPredicate p = RowPredicate.parse("ASSET_CLASS = 'RATES' and DESK in $user.desks", user);
        assertThat(p.test(DataNode.of(row("ASSET_CLASS", "RATES", "DESK", "RATES-LDN")))).isTrue();
        assertThat(p.test(DataNode.of(row("ASSET_CLASS", "RATES", "DESK", "FX-LDN")))).isFalse();
        assertThat(p.test(DataNode.of(row("ASSET_CLASS", "FX", "DESK", "RATES-NY")))).isFalse();
        assertThat(p.pushdown()).containsExactly(new ScanRequest.Filter("ASSET_CLASS", ScanRequest.Op.EQ, List.of("RATES")),
                new ScanRequest.Filter("DESK", ScanRequest.Op.IN, List.of("RATES-NY", "RATES-LDN")));
        assertThat(RowPredicate.parse("DESK = $user.desk", user).test(DataNode.of(row("DESK", "RATES-NY")))).isTrue();
        assertThat(RowPredicate.parse("DESK in $user.books", user).test(DataNode.of(row("DESK", "RATES-NY"))))
                .as("an attribute the person lacks matches nothing").isFalse();
        RowPredicate q = RowPredicate.parse("(BOOK in ('B1', 'B2') or NOTIONAL >= 1000000) and MATURITY is not null and not FLAG = true");
        assertThat(q.test(DataNode.of(row("BOOK", "B2", "MATURITY", "2030-01-01", "FLAG", false)))).isTrue();
        assertThat(q.test(DataNode.of(row("BOOK", "B9", "NOTIONAL", 2_000_000, "MATURITY", "2030-01-01")))).isTrue();
        assertThat(q.test(DataNode.of(row("BOOK", "B2")))).isFalse();
        assertThat(RowPredicate.parse("SOURCE_SYSTEM <> 'ALPHA'").test(DataNode.of(row("SOURCE_SYSTEM", "BETA")))).isTrue();
        assertThat(RowPredicate.parse("SOURCE_SYSTEM = 'ALPHA'").fixes("SOURCE_SYSTEM")).contains("ALPHA");
        assertThat(RowPredicate.parse("SOURCE_SYSTEM = 'ALPHA'").fields()).containsExactly("SOURCE_SYSTEM");
        assertThat(RowPredicate.parse("SOURCE_SYSTEM = 'ALPHA'").test(DataNode.of(new LinkedHashMap<>(Map.of("SOURCE_SYSTEM", "ALPHA"))))).isTrue();
        assertThatThrownBy(() -> RowPredicate.parse("SOURCE_SYSTEM = 'ALPHA")).hasMessageContaining("quote");
    }

    @Test
    void theRicherMapReadsDottedPathsFirstOfScaleAndAs() throws Exception {
        Path f = Files.writeString(tmp.resolve("rich.yaml"), String.join("\n", "format: 1", "map:", "  TRADE_ID: SWAP_ID", "  QUANTITY: PAY_LEG.NOTIONAL",
                "  PRICE:", "    first-of: [PAY_LEG.RATE, REC_LEG.RATE]", "    scale: 0.01", "  CURRENCY:", "    from: [PAY_LEG.CCY, CCY]", "  TRADE_DATE:",
                "    from: TRADE_DT", "    as: yyyymmdd", "  SOURCE_UPDATE_TIME:", "    from: UPD", "    as: epoch-millis", "  TRADE_STATUS:", "    from: STATE",
                "    values: {LIVE: NEW}", ""));
        SourceShape shape = SourceShape.of("c", Map.of("map", f.toString()), List.of());
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("SWAP_ID", "S1");
        raw.put("PAY_LEG", new LinkedHashMap<>(Map.of("NOTIONAL", 5000L, "CCY", "")));
        raw.put("REC_LEG", new LinkedHashMap<>(Map.of("RATE", 4.0)));
        raw.put("CCY", "CAD");
        raw.put("TRADE_DT", "20261103");
        raw.put("UPD", 1793664000000L);
        raw.put("STATE", "LIVE");
        raw.put("EXTRA", "kept");
        @SuppressWarnings("unchecked")
        Map<String, Object> out = (Map<String, Object>) shape.canonical(DataNode.of(raw)).unwrap();
        assertThat(out).containsEntry("TRADE_ID", "S1").containsEntry("QUANTITY", 5000L).containsEntry("PRICE", 0.04).containsEntry("CURRENCY", "CAD")
                .containsEntry("TRADE_DATE", "2026-11-03").containsEntry("SOURCE_UPDATE_TIME", "2026-11-03T00:00:00Z").containsEntry("TRADE_STATUS", "NEW")
                .containsEntry("EXTRA", "kept").doesNotContainKey("SWAP_ID");
        assertThat(shape.needsDocuments("PRICE")).isTrue();
        assertThat(shape.needsDocuments("QUANTITY")).as("one nested path, no scale: a column answers").isFalse();
        assertThat(shape.needsDocuments("TRADE_ID")).isFalse();
        assertThatThrownBy(() -> SourceShape.of("c", Map.of("map", Files.writeString(tmp.resolve("bad.yaml"), "map:\n  A:\n    from: a\n    scale: x\n").toString()),
                List.of())).hasMessageContaining("DRS-5034").hasMessageContaining("scale");
    }

    @Test
    void aNestedPromotedColumnReadAsADateIsOneUnionColumnWithTheDocumentsValue() throws Exception {
        Path ici = Files.writeString(tmp.resolve("ici-maturity.yaml"), "format: 1\nmap:\n  TRADE_ID: TICKET\n  MATURITY_DATE:\n    from: DATES.END\n    as: yyyymmdd\n");
        Map<String, Map<String, Object>> t = new ConcurrentHashMap<>();
        t.put("I1", row("TICKET", "I1", "DATES.END", "20271231"));
        t.put("I2", row("TICKET", "I2", "DATES.END", "20260101"));
        TABLES.put("trade_ici", t);
        Map<String, Map<String, Object>> w = new ConcurrentHashMap<>();
        w.put("W1", row("TRADE_ID", "W1", "MATURITY_DATE", "2029-06-30"));
        TABLES.put("trade_wss", w);
        Map<String, Map<String, String>> c = new LinkedHashMap<>();
        c.put("trade-ici", settings("table", "trade_ici", "union", "true", "map", ici.toString()));
        c.put("trade-wss", settings("table", "trade_wss", "union", "true"));
        SourceRouter r = router(c);
        assertThat(r.registry().shape("trade-ici").orElseThrow().canonicalName("DATES.END")).isEqualTo("MATURITY_DATE");
        ColumnSet cs = r.columns("trade", List.of("MATURITY_DATE"), AsOf.LATEST, Duration.ofSeconds(2)).orElseThrow();
        Map<String, Object> viaColumns = new java.util.TreeMap<>();
        for (int i = 0; i < cs.size(); i++) {
            viaColumns.put(cs.ids()[i], cs.value("MATURITY_DATE", i));
        }
        Map<String, Object> viaDocuments = new java.util.TreeMap<>();
        all(r).forEach((id, m) -> viaDocuments.put(id, m.get("MATURITY_DATE")));
        assertThat(viaColumns).containsEntry("I1", "2027-12-31").containsEntry("I2", "2026-01-01").containsEntry("W1", "2029-06-30");
        assertThat(viaColumns).as("the column path and the documents give the same dates").isEqualTo(viaDocuments);
    }

    @Test
    void aNestedPathNotKeptAsAColumnIsLeftToTheDocuments() throws Exception {
        Path ici = Files.writeString(tmp.resolve("ici-nocol.yaml"), "format: 1\nmap:\n  TRADE_ID: TICKET\n  MATURITY_DATE:\n    from: DATES.END\n    as: yyyymmdd\n");
        Map<String, Map<String, Object>> t = new ConcurrentHashMap<>();
        t.put("I1", row("TICKET", "I1", "OTHER", "x"));
        TABLES.put("trade_ici", t);
        SourceRouter r = router(Map.of("trade-ici", settings("table", "trade_ici", "union", "true", "map", ici.toString())));
        assertThat(r.registry().shape("trade-ici").orElseThrow().convertedColumn("MATURITY_DATE")).isTrue();
        assertThat(r.columns("trade", List.of("MATURITY_DATE"), AsOf.LATEST, Duration.ofSeconds(2))).isEmpty();
    }
}
