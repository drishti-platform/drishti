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
package com.ash.drishtiplatform.framework.server.bi.engine;

import com.ash.drishtiplatform.framework.server.bi.Tables;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.framework.common.support.ColumnScans;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.ArrowScan;
import com.ash.drishtiplatform.api.ScanRequest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import com.ash.drishtiplatform.framework.server.analytics.host.query.SourceGateway;

/**
 * A small generated lake for the engine's tests: two business days of trades (a dated connector that promotes columns), a desks table (an undated
 * connector), and trades with nested legs for the array table. Sizes are tiny on purpose. Implements {@link SourceGateway} the way the server does,
 * over in-memory data, so the engine runs unchanged.
 */
public class TestLake implements SourceGateway {

    public static final LocalDate DAY1 = LocalDate.of(2026, 10, 8);
    public static final LocalDate DAY2 = LocalDate.of(2026, 10, 9);
    public static final List<String> DESKS = List.of("DESK-A", "DESK-B", "DESK-C");

    public record Trade(String id, String desk, String ccy, String cpty, double notional, double mtm, String tradeDate, List<Map<String, Object>> legs) {}

    public final Map<LocalDate, List<Trade>> trades = new LinkedHashMap<>();
    public final AtomicInteger scans = new AtomicInteger();
    /** Column scans running now, and the most at once (QA3A-01: one rebuild per table, however many signals). */
    public final AtomicInteger scanning = new AtomicInteger();
    public final AtomicInteger scanPeak = new AtomicInteger();
    /** The trades' data version per business date (a Delta date's files); empty: the connector cannot tell, as before. */
    public final Map<LocalDate, String> versions = new java.util.concurrent.ConcurrentHashMap<>();
    public final AtomicInteger recordReads = new AtomicInteger();
    /** The trades' rows per business date as the connector's metadata says (BI runs' rowEstimate); empty: it cannot say, as before. */
    public final Map<LocalDate, Long> rowCounts = new java.util.concurrent.ConcurrentHashMap<>();
    volatile long scanDelayMillis;
    final boolean promoted;
    final LocalDate current = DAY2;

    /** @param promoted false makes the trades connector unable to scan, so the engine reads documents */
    public TestLake(boolean promoted) {
        this(promoted, 40);
    }

    /** @param rowsPerDay trades on each of the two days (the measurements use 10,000, the most a local test may hold) */
    public TestLake(boolean promoted, int rowsPerDay) {
        this.promoted = promoted;
        for (LocalDate day : List.of(DAY1, DAY2)) {
            List<Trade> list = new ArrayList<>();
            for (int i = 0; i < rowsPerDay; i++) {
                int shift = day.equals(DAY2) ? 1 : 0;
                List<Map<String, Object>> legs = List.of(Map.of("leg", 1, "payReceive", "Pay", "notional", 1000.0 * (i + 1), "currency", "USD"),
                        Map.of("leg", 2, "payReceive", "Receive", "notional", 1000.0 * (i + 1), "currency", i % 2 == 0 ? "EUR" : "GBP"));
                list.add(new Trade(String.format("T-%s-%03d", day.getDayOfMonth(), i), DESKS.get(i % 3), i % 2 == 0 ? "USD" : "EUR", "CP-" + (i % 4),
                        100.0 * (i + 1) + shift, ((i % 7) - 3) * 1000.0 + shift, day.toString(), legs));
            }
            trades.put(day, list);
        }
    }

    /** The tags of trade number {@code i}, as a promoted list column holds them (JSON text): fx+rates, hedge, fx+hedge+emea, none. */
    public static String tagsOf(int i) {
        return switch (i % 4) {
            case 0 -> "[\"fx\",\"rates\"]";
            case 1 -> "[\"hedge\"]";
            case 2 -> "[\"fx\",\"hedge\",\"emea\"]";
            default -> "[]";
        };
    }

    /** The model of the fixture (a model of the table layer: the two tables below, the relationship, the measures, the rollup). */
    public static String model() {
        return """
                rachana: 3
                model: lake-test
                version: 1.0.0
                tables:
                  trades: { table: bi.lake_test_trades, role: fact }
                  desks:  { table: bi.lake_test_desks, role: fact }
                relationships:
                  - { from: trades.desk, to: desks.desk }
                measures:
                  Notional:  { expr: sum(trades.notional) }
                  MTM:       { expr: sum(trades.mtm) }
                  Trades:    { expr: count(trades) }
                  AvgMTM:    { expr: avg(trades.mtm) }
                  MTMperM:   { expr: "ratio(sum(trades.mtm), sum(trades.notional)) * 1000000" }
                  Names:     { expr: distinct(trades.cpty) }
                  P50:       { expr: "percentile(trades.mtm, 0.5)" }
                  EurMTM:    { expr: "calc(sum(trades.mtm), where = trades.currency == 'EUR')" }
                  Biggest:   { expr: max(trades.notional) }
                  Share:     { expr: "measure('MTM') / measure('Notional')" }
                  NotionalM: { expr: "round(sum(trades.notional) / 1000000, 1)" }
                rollups: [{ name: byDesk, table: trades, by: [desk, currency], measures: [Notional, MTM, Trades, AvgMTM, MTMperM, Biggest, Share] }]
                """;
    }

    /** The fixture's fact table, as the table layer reads it ({@code bi.lake_test_trades}). */
    public static String trades() {
        return """
                rachana: 3
                table: bi.lake_test_trades
                version: 1.0.0
                title: lake-test.trades
                from: { kind: trade, connector: trading-lake }
                columns:
                  desk:      { path: "$.desk", type: string }
                  currency:  { path: "$.ccy", type: string }
                  cpty:      { path: "$.counterparty.id", type: string, masked: true }
                  notional:  { path: "$.notional", type: decimal }
                  mtm:       { path: "$.mtm", type: decimal, masked: true }
                  tradeDate: { path: "$.tradeDate", type: date }
                  mtmK:      { expr: "$.mtm / 1000", type: decimal }
                rules:
                  - { role: desk-head, where: "$.desk in user.desks" }
                  - { role: risk, where: "true" }
                  - { role: auditor, where: "$.desk == 'DESK-B' || $.desk == 'DESK-C'" }
                materialize: on-load
                """;
    }

    /** The fixture's desk table ({@code bi.lake_test_desks}). */
    public static String desks() {
        return """
                rachana: 3
                table: bi.lake_test_desks
                version: 1.0.0
                title: lake-test.desks
                from: { kind: desk, connector: desk-lake }
                keys: [desk]
                columns:
                  desk:   { path: "$.desk", type: string, key: true }
                  region: { path: "$.region", type: string }
                rules:
                  - { role: desk-head, where: "related_rows('trades')" }
                  - { role: risk, where: "true" }
                  - { role: auditor, where: "related_rows('trades')" }
                materialize: on-load
                """;
    }

    /** The fixture flattened over its tables: what BI's compiler plans over. */
    public static com.ash.drishtiplatform.framework.server.bi.dataset.DatasetParser.Result dataset() {
        return Tables.flatten(model(), java.util.List.of(trades(), desks()));
    }

    /** The fixture's model and tables, flattened over these tables (the fact table and desks first, then any more the model uses). */
    public static com.ash.drishtiplatform.framework.server.bi.dataset.DatasetParser.Result dataset(String model, String trades, String... more) {
        java.util.List<String> all = new java.util.ArrayList<>(java.util.List.of(trades, desks()));
        all.addAll(java.util.List.of(more));
        return Tables.flatten(model, all);
    }

    /** A model of the fixture (the base one, edited) flattened over the fixture's two tables. */
    public static com.ash.drishtiplatform.framework.server.bi.dataset.DatasetParser.Result dataset(String model) {
        return Tables.flatten(model, java.util.List.of(trades(), desks()));
    }

    /** One more table of the fixture ({@code bi.lake_test_<name>}), with the fixture's row rules; {@code columns} are the lines under {@code columns:}. */
    public static String table(String name, String kind, String connector, String columns) {
        return "rachana: 3\ntable: bi.lake_test_" + name + "\nversion: 1.0.0\ntitle: lake-test." + name + "\nfrom: { kind: " + kind + ", connector: " + connector + " }\ncolumns:\n"
                + columns + "rules:\n  - { role: desk-head, where: \"related_rows('trades')\" }\n  - { role: risk, where: \"true\" }\n"
                + "  - { role: auditor, where: \"related_rows('trades')\" }\nmaterialize: on-load\n";
    }

    /** The model with one more table of the fixture used under its name. */
    public static String withTable(String model, String name) {
        return model.replace("  desks:  { table: bi.lake_test_desks, role: fact }\n", "  desks:  { table: bi.lake_test_desks, role: fact }\n  " + name + ": { table: bi.lake_test_" + name + ", role: fact }\n");
    }

    /** The fact table kept live ({@code live} is the settings inside the braces, e.g. {@code rows: 5}); a live table is keyed by {@code id}. */
    public static String liveTrades(String live) {
        return trades().replace("from: { kind: trade, connector: trading-lake }\n", "from: { kind: trade, connector: trading-lake }\nkeys: [id]\n").replace("materialize: on-load", "materialize: { live: { " + live + " } }");
    }

    // ---- the connectors ----------------------------------------------------------------------------------------------

    private abstract static class Base implements SourcePlugin {
        @Override
        public void start(SourceContext context) {}

        @Override
        public Optional<EntityDocument> fetch(EntityRef ref) {
            return Optional.empty();
        }
    }

    final SourcePlugin tradingLake = new Base() {
        @Override
        public PluginManifest manifest() {
            return new PluginManifest("trading-lake", "1", Set.of("trade"), new SourceCapabilities(false, false, false, true));
        }

        @Override
        public Set<String> columnar(String kind) {
            return promoted ? Set.of("desk", "ccy", "counterparty.id", "notional", "mtm", "tradeDate", "tags") : Set.of();
        }

        @Override
        public Optional<String> dataVersion(String kind, LocalDate date) {
            if (versions.isEmpty()) {
                return Optional.empty();
            }
            return Optional.of(date == null ? new java.util.TreeMap<>(versions).toString() : versions.getOrDefault(date, "none"));
        }

        @Override
        public Optional<com.ash.drishtiplatform.api.RowEstimate> rowEstimate(String kind, LocalDate date) {
            if (rowCounts.isEmpty() || date == null) {
                return Optional.empty();
            }
            return Optional.of(new com.ash.drishtiplatform.api.RowEstimate(rowCounts.getOrDefault(date, 0L), com.ash.drishtiplatform.api.RowEstimate.DELTA_STATS));
        }

        @Override
        public Optional<ColumnSet> columns(String kind, Collection<String> paths, AsOf asOf) {
            LocalDate d = asOf.businessDate() == null ? current : asOf.businessDate();
            List<Trade> list = trades.get(d);
            if (list == null || !promoted) {
                return Optional.empty();
            }
            scans.incrementAndGet();
            scanPeak.accumulateAndGet(scanning.incrementAndGet(), Math::max);
            try {
                if (scanDelayMillis > 0) {
                    Thread.sleep(scanDelayMillis);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                scanning.decrementAndGet();
            }
            int n = list.size();
            String[] ids = list.stream().map(Trade::id).toArray(String[]::new);
            Map<String, double[]> nums = new LinkedHashMap<>();
            Map<String, String[]> texts = new LinkedHashMap<>();
            nums.put("notional", list.stream().mapToDouble(Trade::notional).toArray());
            nums.put("mtm", list.stream().mapToDouble(Trade::mtm).toArray());
            texts.put("desk", list.stream().map(Trade::desk).toArray(String[]::new));
            texts.put("ccy", list.stream().map(Trade::ccy).toArray(String[]::new));
            texts.put("counterparty.id", list.stream().map(Trade::cpty).toArray(String[]::new));
            texts.put("tradeDate", list.stream().map(Trade::tradeDate).toArray(String[]::new));
            texts.put("tags", list.stream().map(t -> tagsOf(Integer.parseInt(t.id().substring(t.id().lastIndexOf('-') + 1)))).toArray(String[]::new));   // a promoted list column: its JSON text
            return Optional.of(new ColumnSet(ids, nums, texts, d));
        }

        @Override
        public Optional<ArrowScan> scan(ScanRequest request) {
            return ColumnScans.over(this, request);
        }
    };

    final SourcePlugin deskLake = new Base() {
        @Override
        public PluginManifest manifest() {
            return new PluginManifest("desk-lake", "1", Set.of("desk"), new SourceCapabilities(false, false, false, false));
        }

        @Override
        public Set<String> columnar(String kind) {
            return Set.of("desk", "region");
        }

        @Override
        public Optional<ColumnSet> columns(String kind, Collection<String> paths, AsOf asOf) {
            return Optional.of(new ColumnSet(DESKS.toArray(String[]::new), Map.of(),
                    Map.of("desk", DESKS.toArray(String[]::new), "region", new String[] {"EMEA", "AMER", "AMER"}), null));
        }

        @Override
        public Optional<ArrowScan> scan(ScanRequest request) {
            return ColumnScans.over(this, request);
        }
    };

    /** A second fact table, undated: seven limits over the three desks (four, two and one), so a join to the trades would repeat rows. */
    public static final String[] LIMIT_DESKS = {"DESK-A", "DESK-A", "DESK-A", "DESK-A", "DESK-B", "DESK-B", "DESK-C"};
    public static final double[] LIMIT_AMOUNTS = {10, 20, 30, 40, 5, 6, 7};

    final SourcePlugin limitLake = new Base() {
        @Override
        public PluginManifest manifest() {
            return new PluginManifest("limit-lake", "1", Set.of("limit"), new SourceCapabilities(false, false, false, false));
        }

        @Override
        public Set<String> columnar(String kind) {
            return Set.of("desk", "amount");
        }

        @Override
        public Optional<ColumnSet> columns(String kind, Collection<String> paths, AsOf asOf) {
            return Optional.of(new ColumnSet(new String[] {"L1", "L2", "L3", "L4", "L5", "L6", "L7"}, Map.of("amount", LIMIT_AMOUNTS), Map.of("desk", LIMIT_DESKS), null));
        }

        @Override
        public Optional<ArrowScan> scan(ScanRequest request) {
            return ColumnScans.over(this, request);
        }
    };

    // ---- the gateway -------------------------------------------------------------------------------------------------

    @Override
    public Optional<SourcePlugin> plugin(String connector, String kind) {
        return switch (connector.isBlank() ? kind : connector) {
            case "trading-lake", "trade" -> Optional.of(tradingLake);
            case "desk-lake", "desk" -> Optional.of(deskLake);
            case "limit-lake", "limit" -> Optional.of(limitLake);
            default -> Optional.empty();
        };
    }

    @Override
    public List<EntityRef> ids(String kind, LocalDate date, int limit) {
        return trades.getOrDefault(date == null ? current : date, List.of()).stream().limit(limit).map(t -> EntityRef.of(kind, t.id())).toList();
    }

    @Override
    public Map<EntityRef, EntityDocument> read(Collection<EntityRef> refs, LocalDate date) {
        Map<EntityRef, EntityDocument> out = new LinkedHashMap<>();
        Map<String, Trade> byId = new LinkedHashMap<>();
        trades.getOrDefault(date == null ? current : date, List.of()).forEach(t -> byId.put(t.id(), t));
        for (EntityRef r : refs) {
            Trade t = byId.get(r.id());
            if (t != null) {
                recordReads.incrementAndGet();
                Map<String, Object> doc = new LinkedHashMap<>();
                doc.put("tradeId", t.id());
                doc.put("desk", t.desk());
                doc.put("ccy", t.ccy());
                doc.put("counterparty", Map.of("id", t.cpty()));
                doc.put("notional", t.notional());
                doc.put("mtm", t.mtm());
                doc.put("tradeDate", t.tradeDate());
                doc.put("legs", t.legs());
                out.put(r, new EntityDocument(r, DataNode.of(doc), new Provenance("test", 1, java.time.Instant.now(), false)));
            }
        }
        return out;
    }

    @Override
    public LocalDate currentDate() {
        return current;
    }
}
