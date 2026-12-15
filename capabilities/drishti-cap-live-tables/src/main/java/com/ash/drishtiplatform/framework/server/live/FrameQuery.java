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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.frames.EngineFrames;
import com.ash.drishtiplatform.framework.compute.frames.FrameService;
import com.ash.drishtiplatform.math.core.MathException;
import com.ash.drishtiplatform.math.core.Vec;
import com.ash.drishtiplatform.math.frame.Column;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.Plan;
import com.ash.drishtiplatform.rachana.data.ProtocolError;
import com.ash.drishtiplatform.rachana.data.Subscription;
import com.ash.drishtiplatform.rachana.data.TableProvider;
import com.ash.drishtiplatform.rachana.parse.Json;
import com.ash.drishtiplatform.rachana.table.TableSchema;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Table steps over the Data Protocol (PROTOCOL 6.7, language level 1.8): a query document {@code { frame: { plan, sources }, limit? }} runs the plan of the frame
 * contract of the math library over the host tables its {@code sources} name, and answers with the rows of the result.
 *
 * <p>The caller's view is the delegate's own: each source is read through {@link TableProvider#rows} as the caller, so a masked cell, a column the caller
 * may not read and the rows outside the caller's row rule never reach the plan. A plan that names a masked column is {@code rdp.forbidden}; one that names a
 * column of a type frames do not take (only text, integer, number and boolean) is {@code rdp.query.invalid} naming it; a source table beyond
 * {@link Limits#wholeRows()} rows is {@code rdp.limit.rows}; a run beyond {@link Limits#queryMs()} is {@code rdp.limit.time}. The engine is the frame service's
 * (Polars when it is up and the plan fits, else the Java engine); the answer is the same rows either way. One audit line {@code frame-run} names the user, the
 * tables, the engine, the rows and the milliseconds, never a value. The decorated provider offers {@code frame} in each table's {@code can}.
 */
public final class FrameQuery {

    /** The limits of a run: rows of one source table, milliseconds of a run, nodes of a plan, rows of the answer's page. */
    public record Limits(int wholeRows, long queryMs, int steps, int pageRows) {
        /** The protocol's defaults (PROTOCOL 13). */
        public static final Limits DEFAULTS = new Limits(2_000_000, 10_000, 32, 10_000);
    }

    private static final Set<String> TYPES = Set.of("string", "integer", "number", "boolean");
    private static final long SAFE = 9_007_199_254_740_991L;

    private final FrameService frames;
    private final EngineFrames.Audit audit;
    private final Limits limits;
    private final ExecutorService runs = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "rdp-frame");
        t.setDaemon(true);
        return t;
    });

    public FrameQuery(FrameService frames, EngineFrames.Audit audit, Limits limits) {
        this.frames = frames;
        this.audit = audit;
        this.limits = limits == null ? Limits.DEFAULTS : limits;
    }

    /** The provider the protocol host reads through: the delegate, with {@code frame} in each table's {@code can} and the frame query answered here. */
    public TableProvider over(TableProvider delegate) {
        return new Over(delegate);
    }

    private final class Over implements TableProvider {
        private final TableProvider d;

        Over(TableProvider d) {
            this.d = d;
        }

        @Override
        public boolean has(String name) {
            return d.has(name);
        }

        @Override
        @SuppressWarnings("unchecked")
        public List<Map<String, Object>> tables(Object caller) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Map<String, Object> t : d.tables(caller)) {
                Map<String, Object> m = new LinkedHashMap<>(t);
                if (m.get("can") instanceof List<?> can) {
                    m.put("can", with((List<Object>) can));
                }
                out.add(m);
            }
            return out;
        }

        @Override
        public TableSchema schema(String name, Object caller) {
            TableSchema s = d.schema(name, caller);
            Set<String> can = new LinkedHashSet<>(s.can());
            can.add("frame");
            return new TableSchema(s.name(), s.columns(), s.key(), can, s.doc());
        }

        @Override
        @SuppressWarnings("unchecked")
        public Map<String, Object> schemaDoc(String name, Object caller) {
            Map<String, Object> doc = new LinkedHashMap<>(d.schemaDoc(name, caller));
            if (doc.get("can") instanceof List<?> can) {
                doc.put("can", with((List<Object>) can));
            }
            return doc;
        }

        private List<Object> with(List<Object> can) {
            List<Object> out = new ArrayList<>(can);
            if (!out.contains("frame")) {
                out.add("frame");
            }
            return out;
        }

        @Override
        public Map<String, Object> version(String name, Object caller) {
            return d.version(name, caller);
        }

        @Override
        public Map<String, Object> rows(String name, Map<String, Object> query, Object caller) {
            if (query.get("frame") == null) {
                return d.rows(name, query, caller);
            }
            return run(d, name, query, caller);
        }

        @Override
        public List<Map<String, Object>> changes(String name, String after, Object caller) {
            return d.changes(name, after, caller);
        }

        @Override
        public Subscription subscribe(String name, Subscribe request, Consumer<Map<String, Object>> sink, Object caller) {
            return d.subscribe(name, request, sink, caller);
        }

        @Override
        public Map<String, String> maskReasons() {
            return d.maskReasons();
        }

        @Override
        public List<Map<String, Object>> notices(String name, Object caller) {
            return d.notices(name, caller);
        }

        @Override
        public Map<String, Object> write(String name, Object change, Object caller) {
            return d.write(name, change, caller);
        }
    }

    // ---- one run ---------------------------------------------------------------------------------------------------------

    @SuppressWarnings("unchecked")
    private Map<String, Object> run(TableProvider d, String table, Map<String, Object> query, Object caller) {
        long start = System.nanoTime();
        Map<String, Object> f = (Map<String, Object>) query.get("frame");
        Map<String, Object> planDoc = (Map<String, Object>) f.get("plan");
        Map<String, String> names = new LinkedHashMap<>();
        ((Map<String, Object>) f.get("sources")).forEach((k, v) -> names.put(k, String.valueOf(v)));
        int nodes = nodes(planDoc.get("root"));
        if (nodes > limits.steps()) {
            throw ProtocolError.of("rdp.query.invalid", 422, "the plan has " + nodes + " nodes; a host runs at most " + limits.steps() + " (frameSteps)", "table", table);
        }
        Plan plan;
        try {
            plan = Plan.fromJson(Json.write(planDoc));
        } catch (MathException e) {
            throw ProtocolError.of("rdp.query.invalid", 422, "the plan is not a plan of the frame contract: " + e.getMessage(), "table", table);
        }
        for (String s : plan.sources()) {
            if (!names.containsKey(s)) {
                throw ProtocolError.of("rdp.query.invalid", 422, "the plan reads the source '" + s + "', which sources does not name", "table", table);
            }
        }
        Set<String> used = new LinkedHashSet<>(plan.sources());
        Map<String, Frame> sources = new LinkedHashMap<>();
        Map<String, Set<String>> blocked = new LinkedHashMap<>();
        Map<String, String> why = new LinkedHashMap<>();
        for (String s : used) {
            String t = names.get(s);
            if (!d.has(t)) {
                throw ProtocolError.of("rdp.table.unknown", 404, "the host has no table '" + t + "'", "table", t);
            }
            Source src = read(d, t, caller);
            sources.put(s, src.frame());
            blocked.put(s, src.blocked());
            why.putAll(src.why());
        }
        Set<String> reads = columnsRead(planDoc.get("root"));
        for (String s : used) {
            for (String c : reads) {
                if (blocked.get(s).contains(c)) {
                    String w = why.get(names.get(s) + "." + c);
                    if (w == null) {
                        throw ProtocolError.of("rdp.forbidden", 403, "the column '" + c + "' is masked for this reader", "table", names.get(s), "column", c);
                    }
                    throw ProtocolError.of("rdp.query.invalid", 422, "the column '" + c + "' of " + names.get(s) + " is " + w + ": frames take text, integer, number and boolean columns",
                            "table", names.get(s), "column", c);
                }
            }
        }
        Principal who = caller instanceof Principal p ? p : new Principal("anonymous", List.of(), null);
        ComputeRequest.Viewer viewer = new ComputeRequest.Viewer(who.user(), who.roles(), "");
        FrameService.Ran ran;
        try {
            plan.check(sources);
            Future<FrameService.Ran> fut = runs.submit(() -> frames.run(plan, sources, viewer, null));
            try {
                ran = fut.get(limits.queryMs(), TimeUnit.MILLISECONDS);
            } catch (TimeoutException e) {
                fut.cancel(true);
                throw ProtocolError.of("rdp.limit.time", 504, "the steps ran beyond " + limits.queryMs() + " ms", "table", table);
            } catch (ExecutionException e) {
                if (e.getCause() instanceof RuntimeException re) {
                    throw re;
                }
                throw new IllegalStateException(e.getCause());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw ProtocolError.of("rdp.unavailable", 503, "the steps were interrupted", "table", table);
            }
        } catch (MathException e) {
            throw ProtocolError.of("rdp.query.invalid", 422, e.getMessage(), "table", table);
        }
        try {
            Frame out = ran.frame();
            int total = out.rows();
            int cap = query.get("limit") instanceof Number n ? (int) Math.max(1, Math.min(n.longValue(), limits.pageRows())) : limits.pageRows();
            int rows = Math.min(total, cap);
            Map<String, Object> page = new LinkedHashMap<>();
            page.put("table", table);
            page.put("version", d.version(table, caller));
            List<String> cols = out.names();
            page.put("columns", cols);
            List<Object> values = new ArrayList<>(rows);
            for (int r = 0; r < rows; r++) {
                List<Object> row = new ArrayList<>(cols.size());
                for (Column c : out.columns()) {
                    row.add(cell(c, r));
                }
                values.add(row);
            }
            page.put("values", values);
            page.put("total", (long) total);
            if (audit != null) {
                audit.record(who.user(), "frame-run", String.join(",", names.values()),
                        "ok engine=" + ran.engine() + " rows=" + total + " " + (System.nanoTime() - start) / 1_000_000 + " ms");
            }
            return page;
        } finally {
            if (ran.release() != null) {
                ran.release().run();
            }
        }
    }

    private static Object cell(Column c, int r) {
        if (c.isNull(r)) {
            return null;
        }
        return switch (c.type()) {
            case FLOAT64 -> {
                double v = c.getDouble(r);
                yield Double.isNaN(v) || Double.isInfinite(v) ? null : (Object) v;              // PROTOCOL 3.1: NaN and infinities are null
            }
            case INT64 -> {
                long v = c.getLong(r);
                yield Math.abs(v) > SAFE ? (Object) Long.toString(v) : (Object) v;
            }
            case BOOL -> c.getBool(r);
            default -> c.getString(r);
        };
    }

    /** What reading one source table as the caller gave: its frame, the columns the plan may not name, and why each (a type word, or none for a mask). */
    private record Source(Frame frame, Set<String> blocked, Map<String, String> why) {
    }

    @SuppressWarnings("unchecked")
    private Source read(TableProvider d, String table, Object caller) {
        TableSchema schema = d.schema(table, caller);
        List<String> keep = new ArrayList<>();
        Set<String> blocked = new LinkedHashSet<>();
        Map<String, String> why = new LinkedHashMap<>();
        for (TableSchema.Column c : schema.columns()) {
            if (c.masked()) {
                blocked.add(c.name());
            } else if (!TYPES.contains(c.type())) {
                blocked.add(c.name());
                why.put(table + "." + c.name(), c.type());
            } else {
                keep.add(c.name());
            }
        }
        List<List<Object>> all = new ArrayList<>();
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("columns", keep);
        q.put("limit", limits.pageRows());
        Map<String, Object> doc = new LinkedHashMap<>(q);
        List<String> got = keep;
        while (true) {
            Map<String, Object> page = d.rows(table, doc, caller);
            if (page.get("columns") instanceof List<?> cl) {
                got = (List<String>) cl;
            }
            if (page.get("values") instanceof List<?> vl) {
                for (Object o : vl) {
                    all.add((List<Object>) o);
                }
            }
            if (all.size() > limits.wholeRows()) {
                throw ProtocolError.of("rdp.limit.rows", 413, table + " has more than " + limits.wholeRows() + " rows: a source of steps is read whole", "table", table);
            }
            if (!(page.get("next") instanceof String next)) {
                break;
            }
            doc.put("cursor", next);
        }
        List<Column> cols = new ArrayList<>();
        for (int i = 0; i < got.size(); i++) {
            String name = got.get(i);
            TableSchema.Column sc = schema.column(name);
            cols.add(column(name, sc == null ? "string" : sc.type(), all, i));
        }
        return new Source(Frame.of(cols), blocked, why);
    }

    private static Column column(String name, String type, List<List<Object>> rows, int at) {
        int n = rows.size();
        boolean[] valid = new boolean[n];
        boolean any = false;
        Column c;
        switch (type) {
            case "number" -> {
                double[] v = new double[n];
                for (int r = 0; r < n; r++) {
                    Object o = rows.get(r).get(at);
                    valid[r] = o != null;
                    any |= o == null;
                    v[r] = o == null ? 0.0 : o instanceof Number x ? x.doubleValue() : Double.parseDouble(String.valueOf(o));
                }
                c = Column.doubles(name, Vec.of(v));
            }
            case "integer" -> {
                long[] v = new long[n];
                for (int r = 0; r < n; r++) {
                    Object o = rows.get(r).get(at);
                    valid[r] = o != null;
                    any |= o == null;
                    v[r] = o == null ? 0L : o instanceof Number x ? x.longValue() : Long.parseLong(String.valueOf(o));
                }
                c = Column.longs(name, v);
            }
            case "boolean" -> {
                boolean[] v = new boolean[n];
                for (int r = 0; r < n; r++) {
                    Object o = rows.get(r).get(at);
                    valid[r] = o != null;
                    any |= o == null;
                    v[r] = Boolean.TRUE.equals(o);
                }
                c = Column.bools(name, v);
            }
            default -> {
                String[] v = new String[n];
                for (int r = 0; r < n; r++) {
                    Object o = rows.get(r).get(at);
                    v[r] = o == null ? null : String.valueOf(o);
                }
                return Column.strings(name, v);
            }
        }
        for (int r = 0; r < n; r++) {
            if (!valid[r]) {
                return c.withValidity(valid);
            }
        }
        return c;
    }

    // ---- the plan's words ------------------------------------------------------------------------------------------------

    /** The nodes of a plan document (a node and its inputs, recursively). */
    private static int nodes(Object node) {
        if (!(node instanceof Map<?, ?> m)) {
            return 0;
        }
        int n = 1;
        if (m.get("inputs") instanceof List<?> in) {
            for (Object o : in) {
                n += nodes(o);
            }
        }
        return n;
    }

    /** The column names a plan names: its {@code col} expressions and the key, sort, join and reshape attributes of its nodes. */
    private static Set<String> columnsRead(Object node) {
        Set<String> out = new LinkedHashSet<>();
        walk(node, out);
        return out;
    }

    private static void walk(Object node, Set<String> out) {
        if (!(node instanceof Map<?, ?> m)) {
            return;
        }
        if (m.get("attrs") instanceof Map<?, ?> a) {
            if ("col".equals(m.get("op")) && a.get("name") instanceof String s) {
                out.add(s);
            }
            for (String k : List.of("keys", "by", "on", "index", "values", "descending")) {
                Object v = a.get(k);
                if (v instanceof String s) {
                    out.add(s);
                } else if (v instanceof List<?> l) {
                    l.forEach(x -> {
                        if (x instanceof String s) {
                            out.add(s);
                        }
                    });
                }
            }
        }
        for (String k : List.of("inputs", "exprs", "args")) {
            if (m.get(k) instanceof List<?> l) {
                l.forEach(x -> walk(x, out));
            }
        }
    }
}
