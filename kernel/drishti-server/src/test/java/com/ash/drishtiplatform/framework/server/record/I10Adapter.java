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
package com.ash.drishtiplatform.framework.server.record;

import com.ash.drishtiplatform.api.analytics.Batch;
import com.ash.drishtiplatform.api.analytics.preview.AggregationPlan;
import com.ash.drishtiplatform.api.analytics.preview.CellKey;
import com.ash.drishtiplatform.api.analytics.preview.CellSet;
import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.api.analytics.preview.PivotView;
import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.engines.analytics.cache.StateCache;
import com.ash.drishtiplatform.engines.analytics.cluster.ClusterRoute;
import com.ash.drishtiplatform.engines.analytics.core.PivotCore;
import com.ash.drishtiplatform.engines.analytics.core.ScaleOptions;
import com.ash.drishtiplatform.engines.analytics.formula.FormulaFunction;
import com.ash.drishtiplatform.engines.analytics.sql.DuckDbExecutor;
import com.ash.drishtiplatform.engines.analytics.sql.TabularProvider;
import com.ash.drishtiplatform.engines.analytics.sql.TabularSource;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.Executors;

/**
 * The adapter of the i10 code (framework i10/develop, W5.4): the recorder's questions answered by {@code com.ash.drishtiplatform.engines.analytics} (the
 * engine-analytics jar, called in process as plain Java) and by BI on the moved host code ({@code analytics.host.query}, {@code analytics.host.mq}). Pivot:
 * {@code PivotCore} over a {@code TabularProvider} on the seeded trades table, local shards by {@code Settings.localShards},
 * cluster nodes by {@code ClusterRoute} with in-process peers; BI: {@code BiFoundationRecorder}'s cases and {@code BiParityCases}' totals through the two
 * bridges.
 */
public final class I10Adapter implements RecorderAdapter {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public Map<String, Object> describe() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("release", "i10");
        m.put("framework", "i10/develop");
        m.put("commit", System.getProperty("drishti.record.commit", ""));
        try (DuckDbExecutor e = new DuckDbExecutor(DuckDbExecutor.Settings.small())) {
            m.put("duckdb", e.query("SELECT version()", List.of(), rs -> rs.next() ? rs.getString(1) : "?"));
            m.put("duckdbThreads", e.query("SELECT current_setting('threads')", List.of(), rs -> rs.next() ? rs.getString(1) : "?"));
            m.put("duckdbMemory", e.query("SELECT current_setting('memory_limit')", List.of(), rs -> rs.next() ? rs.getString(1) : "?"));
        }
        PivotCore.Settings d = PivotCore.Settings.defaults();
        m.put("pivotDefaults", d.toString());
        m.put("localShards", d.localShards());
        m.put("services", Preflight.services());
        return m;
    }

    @Override
    public PivotHost openPivot(PivotSetup s) {
        return new Host(s);
    }

    @Override
    public Map<String, Object> biFoundation(Path scratch, int duckThreads) throws Exception {
        System.setProperty("drishti.record.duck-threads", String.valueOf(duckThreads));
        try {                                   // the BI foundation cases are report visuals: they live with the rupaka module (W6), whose test classes are on the class path only when it runs them
            Class<?> bridge = Class.forName("com.ash.drishtiplatform.rupaka.mq.BiFoundationBridge");
            @SuppressWarnings("unchecked")
            Map<String, Object> files = (Map<String, Object>) bridge.getMethod("files", Path.class).invoke(null, scratch);
            return files;
        } catch (ClassNotFoundException e) {
            throw new UnsupportedOperationException("the BI foundation cases moved to the rupaka module (W6): run the recorder from its test class path", e);
        }
    }

    @Override
    public Map<String, Object> biParity(Path scratch, int duckThreads) throws Exception {
        System.setProperty("drishti.record.duck-threads", String.valueOf(duckThreads));
        Files.createDirectories(scratch);
        return com.ash.drishtiplatform.framework.server.analytics.host.query.BiParityBridge.answers(scratch);
    }

    // ---- the pivot host -----------------------------------------------------------------------------------------------------------------

    private static final String[] REGIONS = {"AMERICAS", "APAC", "EMEA"};
    private static final String[] DESKS = {"RATES", "FX", "CREDIT", "EQUITY", "COMMOD"};
    private static final String[] CCYS = {"USD", "EUR", "GBP", "JPY"};
    private static final List<String> TEXT = List.of("REGION", "DESK", "CCY", "TRADE_DATE", "CPTY");
    private static final List<String> NUMBER = List.of("NOTIONAL", "PNL", "SALARY", "RATE_PCT", "CPTY_LIMIT");

    /** One node: its executor, provider and core. */
    private record Node(DuckDbExecutor exec, TabularProvider provider, PivotCore core) {}

    private static final class Host implements PivotHost {
        final PivotSetup setup;
        final List<Node> nodes = new ArrayList<>();
        final List<String> ids = new ArrayList<>();

        Host(PivotSetup setup) {
            this.setup = setup;
            int n = Math.max(1, setup.nodes());
            for (int i = 0; i < n; i++) {
                ids.add("node-" + (char) ('a' + i));
                nodes.add(node(setup));
            }
            if (n > 1) {
                for (int i = 0; i < n; i++) {
                    String self = ids.get(i);
                    ClusterRoute.Peers peers = new ClusterRoute.Peers() {
                        @Override
                        public String self() {
                            return self;
                        }

                        @Override
                        public List<String> nodes() {
                            return ids;
                        }

                        @Override
                        @SuppressWarnings("unchecked")
                        public Map<String, Object> ask(Viewer v, String node, Map<String, Object> request, long timeoutMs) throws Exception {
                            Map<String, Object> req = JSON.readValue(JSON.writeValueAsString(request), Map.class);
                            Map<String, Object> answer = ClusterRoute.answer(nodes.get(ids.indexOf(node)).core(), Map.of(), v, req);
                            return JSON.readValue(JSON.writeValueAsString(answer), Map.class);
                        }
                    };
                    // no hedging (a late node must not change which node answers) and no minimum: every mergeable view is scattered
                    nodes.get(i).core().hooks(new ClusterRoute(peers, new ClusterRoute.Settings(true, 3_600_000, 3_600_000, 0), Map.of(),
                            Executors.newVirtualThreadPerTaskExecutor()));
                }
            }
        }

        static Node node(PivotSetup setup) {
            DuckDbExecutor exec = new DuckDbExecutor(new DuckDbExecutor.Settings(2, setup.duckThreads(), Math.max(512, setup.rows() / 500), null));
            stage(exec, setup);
            TabularProvider provider = new TabularProvider(exec, resolver(setup));
            PivotCore.Settings settings = new PivotCore.Settings(20_000, 5_000, 2_000, 1, 200, Math.max(1, setup.localShards()), 60, 500_000_000L);
            return new Node(exec, provider, new PivotCore(List.of(provider), StateCache.none(), settings));
        }

        static void stage(DuckDbExecutor exec, PivotSetup setup) {
            List<DuckDbExecutor.Column> cols = List.of(new DuckDbExecutor.Column("REGION", "text"), new DuckDbExecutor.Column("DESK", "text"),
                    new DuckDbExecutor.Column("CCY", "text"), new DuckDbExecutor.Column("TRADE_DATE", "text"), new DuckDbExecutor.Column("NOTIONAL", "number"),
                    new DuckDbExecutor.Column("PNL", "number"), new DuckDbExecutor.Column("CPTY", "text"), new DuckDbExecutor.Column("SALARY", "number"),
                    new DuckDbExecutor.Column("RATE_PCT", "number"), new DuckDbExecutor.Column("CPTY_LIMIT", "number"));
            int rows = setup.rows();
            exec.stage("trades", cols, sink -> {
                Random r = new Random(setup.seed());
                for (int i = 0; i < rows; i++) {
                    String region = REGIONS[r.nextInt(REGIONS.length)];
                    String desk = region.equals("APAC") && r.nextBoolean() ? "FX" : DESKS[r.nextInt(DESKS.length)];
                    Object[] it = new Object[] {region, desk, CCYS[r.nextInt(CCYS.length)], "2026-" + String.format("%02d", 1 + r.nextInt(10)) + "-"
                            + String.format("%02d", 1 + r.nextInt(28)), Math.round(r.nextDouble() * 1e7) / 100.0, i % 97 == 0 ? null
                                    : Math.round((r.nextGaussian() * 5e4) * 100) / 100.0, "CP-" + r.nextInt(150), 1000.0 + r.nextInt(500),
                            Math.round(r.nextDouble() * 500) / 100.0};
                    // the counterparty's own limit, derived from CPTY with no draw of its own (as the engines' PivotFixture): no other value of a row moves
                    Object[] row = java.util.Arrays.copyOf(it, 10);
                    row[9] = 1000.0 + (Integer.parseInt(((String) row[6]).substring(3)) * 37) % 500;
                    sink.row(row);
                }
                return rows;
            });
        }

        /** The three readers by name: full; rowrule (REGION = EMEA); masked (SALARY not offered). */
        static TabularSource.Resolver resolver(PivotSetup setup) {
            boolean units = setup.units();
            return new TabularSource.Resolver() {
                @Override
                public Map<String, String> sources(Viewer v) {
                    return Map.of("trades", "Trades");
                }

                @Override
                public boolean serves(String source) {
                    return "trades".equals(source);
                }

                @Override
                public TabularSource open(Viewer v, String source, String date) {
                    String who = v.user();
                    boolean rule = who.equals("rowrule");
                    boolean masked = who.equals("masked");
                    return new TabularSource() {
                        @Override
                        public String id() {
                            return "trades";
                        }

                        @Override
                        public String title() {
                            return "Trades";
                        }

                        @Override
                        public List<PivotProvider.Field> fields() {
                            List<PivotProvider.Field> f = new ArrayList<>(List.of(new PivotProvider.Field("REGION", "string", "region", ""),
                                    new PivotProvider.Field("DESK", "string", "desk", ""),
                                    new PivotProvider.Field("CCY", "string", "currency", "", units ? "currency" : ""),
                                    new PivotProvider.Field("TRADE_DATE", "date", "trade date", ""),
                                    new PivotProvider.Field("NOTIONAL", "number", "notional", "", units ? "money" : ""),
                                    new PivotProvider.Field("PNL", "number", "P&L", "", units ? "money" : ""),
                                    new PivotProvider.Field("RATE_PCT", "number", "rate", "", units ? "pct" : "")));
                            f.add(new PivotProvider.Field("CPTY", "string", "counterparty", ""));
                            if (!masked) {
                                f.add(new PivotProvider.Field("SALARY", "number", "salary", ""));
                            }
                            f.add(new PivotProvider.Field("CPTY_LIMIT", "number", "counterparty limit", ""));
                            return f;
                        }

                        @Override
                        public int masked() {
                            return masked ? 1 : 0;
                        }

                        @Override
                        public String date() {
                            return "2026-10-30";
                        }

                        @Override
                        public List<String> dates() {
                            return List.of("2026-10-30");
                        }

                        @Override
                        public String version() {
                            return "v1|" + who + (units ? "|units" : "");
                        }

                        @Override
                        public long rows() {
                            return setup.rows();
                        }

                        @Override
                        public long bytes() {
                            return setup.rows() * 64L;
                        }

                        @Override
                        public Map<String, Object> notes() {
                            return new LinkedHashMap<>(Map.of("route", "staged"));
                        }

                        @Override
                        public Relation relation(DuckDbExecutor e) {
                            if (masked) {
                                return new Relation("(SELECT REGION, DESK, CCY, TRADE_DATE, NOTIONAL, PNL, CPTY, RATE_PCT, CPTY_LIMIT FROM \"trades\")", List.of(), null, List.of());
                            }
                            return new Relation("\"trades\"", List.of(), rule ? "\"t\".\"REGION\" = ?" : null, rule ? List.of("EMEA") : List.of());
                        }
                    };
                }
            };
        }

        PivotCore core() {
            return nodes.get(0).core();
        }

        static ScaleOptions scale(String s) {
            return switch (s == null ? "auto" : s) {
                case "exact" -> new ScaleOptions(ScaleOptions.Exactness.EXACT, 0, false);
                case "approximate" -> new ScaleOptions(ScaleOptions.Exactness.APPROXIMATE, 0, false);
                default -> ScaleOptions.AUTO;
            };
        }

        @Override
        public Map<String, Object> query(String reader, Map<String, Object> view, String scale) {
            return guard(() -> core().query(Viewer.of(reader), PivotView.parse(view), scale(scale)));
        }

        @Override
        public Map<String, Object> states(String reader, Map<String, Object> view) {
            return guard(() -> {
                Viewer v = Viewer.of(reader);
                PivotView pv = PivotView.parse(view);
                List<String> leaf = new ArrayList<>();
                pv.rows().forEach(d -> leaf.add(d.id()));
                pv.columns().forEach(d -> leaf.add(d.id()));
                Map<String, Object> out = new TreeMap<>();
                out.put("grand", setStates(core().states(v, pv, CellSet.of(List.of(), Map.of()))));
                if (!leaf.isEmpty()) {
                    out.put("leaf", setStates(core().states(v, pv, CellSet.of(leaf, Map.of()))));
                }
                return out;
            });
        }

        private static Map<String, Object> setStates(PivotCore.SetStates ss) {
            Map<String, Object> out = new TreeMap<>();
            for (Map.Entry<CellKey, Object[]> e : ss.states().entrySet()) {
                List<Object> per = new ArrayList<>();
                for (int i = 0; i < ss.functions().size(); i++) {
                    AggregationPlan.FunctionCall f = ss.functions().get(i);
                    Object st = e.getValue()[i];
                    Map<String, Object> one = new TreeMap<>();
                    one.put("fn", f.id());
                    try {
                        byte[] b = st == null ? null : f.fn().encode(st);
                        one.put("state", b == null ? null : b);
                    } catch (RuntimeException x) {
                        one.put("state", "not encodable: " + x.getClass().getSimpleName());
                    }
                    per.add(one);
                }
                Map<String, Object> cell = new TreeMap<>();
                cell.put("members", ss.members().get(e.getKey()));
                cell.put("states", per);
                out.put(e.getKey().canonical(), cell);
            }
            return out;
        }

        @Override
        @SuppressWarnings("unchecked")
        public Map<String, Object> operation(String reader, Map<String, Object> view, String op, Map<String, Object> args) {
            return guard(() -> {
                Viewer v = Viewer.of(reader);
                PivotView pv = PivotView.parse(view);
                return switch (op) {
                    case "expand" -> core().expand(v, pv, String.valueOf(args.get("axis")), (List<List<String>>) args.get("path"), (String) args.get("by"));
                    case "cell" -> core().cell(v, pv, (Map<String, String>) args.get("coords"));
                    case "compare" -> core().compare(v, pv, String.valueOf(args.get("otherDate")));
                    default -> throw new IllegalArgumentException("no operation " + op);
                };
            });
        }

        interface Work {
            Map<String, Object> run() throws Exception;
        }

        static Map<String, Object> guard(Work w) {
            try {
                return w.run();
            } catch (DrishtiException e) {
                return Map.of("refused", Map.of("code", e.errorCode().code(), "message", String.valueOf(e.getMessage())));
            } catch (Exception | StackOverflowError e) {
                return Map.of("failed", Map.of("type", e.getClass().getName(), "message", String.valueOf(e.getMessage())));
            }
        }

        @Override
        public Object javaFormula(String formula) {
            try {
                Map<String, Object[]> columns = columns();
                int rows = columns.get("REGION").length;
                FormulaFunction f = FormulaFunction.of(formula);
                Object[] in = new Object[f.fields().size()];
                for (int i = 0; i < in.length; i++) {
                    in[i] = column(columns, f.fields().get(i), rows);
                }
                return f.finish(f.add(f.start(), new Batch(rows, in)));
            } catch (RuntimeException x) {
                return "refused";
            }
        }

        /** The table's columns in the order DuckDB holds them. */
        private Map<String, Object[]> columns() {
            List<String> all = new ArrayList<>(TEXT);
            all.addAll(NUMBER);
            return nodes.get(0).exec().query("SELECT " + String.join(", ", all) + " FROM trades ORDER BY rowid", List.of(), rs -> {
                Map<String, List<Object>> cols = new LinkedHashMap<>();
                all.forEach(c -> cols.put(c, new ArrayList<>()));
                while (rs.next()) {
                    for (String c : all) {
                        cols.get(c).add(rs.getObject(c));
                    }
                }
                Map<String, Object[]> out = new LinkedHashMap<>();
                cols.forEach((k, v) -> out.put(k, v.toArray()));
                return out;
            });
        }

        /** A column as the Java path reads it: text as text, numbers as doubles with an absent value as NaN. */
        private static Object column(Map<String, Object[]> columns, String name, int rows) {
            Object[] v = columns.get(name);
            if (v == null) {
                throw new IllegalArgumentException("no column " + name + " in the fixture");
            }
            if (TEXT.contains(name)) {
                String[] s = new String[rows];
                for (int i = 0; i < rows; i++) {
                    s[i] = v[i] == null ? null : String.valueOf(v[i]);
                }
                return s;
            }
            double[] d = new double[rows];
            for (int i = 0; i < rows; i++) {
                d[i] = v[i] == null ? Double.NaN : ((Number) v[i]).doubleValue();
            }
            return d;
        }

        @Override
        public void close() {
            nodes.forEach(n -> n.exec().close());
        }
    }
}
