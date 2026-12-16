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

import com.ash.drishtiplatform.api.ColumnSet;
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
import java.util.concurrent.atomic.LongAdder;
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
 *
 * <p>A source is read by columns when the provider can ({@link ColumnAccess}: a plain kind table of the live tables): the typed arrays its store holds
 * become the frame's columns without one row held as a map, and the caller's row rule is one columnar pass over them. Whatever that cannot answer
 * the same way is read as rows, as above: {@link #counters()} counts both and each reason for a fall back.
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
    private final Map<String, LongAdder> counted = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile boolean rowsOnly;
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
        return new Over(delegate, delegate instanceof com.ash.drishtiplatform.rachana.live.LiveTables lt ? DrishtiLiveTables.columns(lt) : null);
    }

    /** As {@link #over(TableProvider)}, the sources read by {@code columns} where it answers. */
    TableProvider over(TableProvider delegate, ColumnAccess columns) {
        return new Over(delegate, columns);
    }

    /**
     * What the sources were read by since the start: {@code columnar} and {@code rows} (sources read), and {@code fallback.<reason>} for each source that
     * could have been read by columns and was read as rows (refused, view, table, key, live, tier, field, store).
     */
    public Map<String, Long> counters() {
        Map<String, Long> out = new java.util.TreeMap<>();
        counted.forEach((k, v) -> out.put(k, v.sum()));
        return out;
    }

    /** Test only: every source is read as rows (the reference the columns are compared to). */
    void rowsOnly(boolean on) {
        this.rowsOnly = on;
    }

    private void count(String what) {
        counted.computeIfAbsent(what, k -> new LongAdder()).increment();
    }

    private final class Over implements TableProvider {
        private final TableProvider d;
        private final ColumnAccess columns;

        Over(TableProvider d, ColumnAccess columns) {
            this.d = d;
            this.columns = columns;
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
            return run(d, columns, name, query, caller);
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
    private Map<String, Object> run(TableProvider d, ColumnAccess columns, String table, Map<String, Object> query, Object caller) {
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
        Set<String> reads = columnsRead(planDoc.get("root"));
        Map<String, Shape> shapes = new LinkedHashMap<>();
        for (String s : used) {                                       // what each source is to the caller, from its schema: before any row is read
            String t = names.get(s);
            if (!d.has(t)) {
                throw ProtocolError.of("rdp.table.unknown", 404, "the host has no table '" + t + "'", "table", t);
            }
            Shape shape = shape(d, t, caller);
            shapes.put(s, shape);
            for (String c : reads) {
                if (shape.blocked().contains(c)) {
                    String w = shape.why().get(t + "." + c);
                    if (w == null) {
                        throw ProtocolError.of("rdp.forbidden", 403, "the column '" + c + "' is masked for this reader", "table", t, "column", c);
                    }
                    throw ProtocolError.of("rdp.query.invalid", 422, "the column '" + c + "' of " + t + " is " + w + ": frames take text, integer, number and boolean columns",
                            "table", t, "column", c);
                }
            }
        }
        Set<String> whole = scansReturningEverything(planDoc.get("root"), true, new LinkedHashSet<>());
        Map<String, Frame> sources = new LinkedHashMap<>();
        for (String s : used) {
            sources.put(s, read(d, columns, names.get(s), shapes.get(s), whole.contains(s) ? null : reads, caller));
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

    /** What one source table is to the caller: its schema, the columns that can be read, those that cannot (masked, or a type frames do not take) and why. */
    private record Shape(TableSchema schema, List<String> keep, Set<String> blocked, Map<String, String> why) {
    }

    private Shape shape(TableProvider d, String table, Object caller) {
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
        return new Shape(schema, keep, blocked, why);
    }

    /**
     * One source as a frame: by columns when the provider answers so, else as rows (the reference). By columns only the columns the plan names are read
     * when a {@code select} or a {@code group_by} sits above its scan ({@code named}, null: the plan returns the source's columns, so all of them).
     */
    private Frame read(TableProvider d, ColumnAccess columns, String table, Shape shape, Set<String> named, Object caller) {
        if (columns != null && !rowsOnly) {
            List<String> want = shape.keep();
            if (named != null) {
                want = shape.keep().stream().filter(named::contains).toList();
                want = want.isEmpty() ? shape.keep().subList(0, Math.min(1, shape.keep().size())) : want;       // a frame has the rows of at least one column
            }
            ColumnAccess.Result got = columns.columnsAs(table, want, caller);
            if (got instanceof ColumnAccess.ColumnRead cr) {
                count("columnar");
                return frame(table, shape, want, cr);
            }
            count("fallback." + ((ColumnAccess.Fallback) got).reason());
        }
        count("rows");
        return rows(d, table, shape, caller);
    }

    /** The frame of a read by columns: the typed arrays as the frame's columns, the rows the caller may read gathered when a rule cut them. */
    private Frame frame(String table, Shape shape, List<String> want, ColumnAccess.ColumnRead cr) {
        int n = cr.size();
        if (n > limits.wholeRows()) {
            throw ProtocolError.of("rdp.limit.rows", 413, table + " has more than " + limits.wholeRows() + " rows: a source of steps is read whole", "table", table);
        }
        ColumnSet cs = cr.columns();
        int[] rows = cr.rows();
        List<Column> cols = new ArrayList<>();
        for (String name : want) {
            TableSchema.Column sc = shape.schema().column(name);
            cols.add(column(name, sc == null ? "string" : sc.type(), cs, rows, n));
        }
        return Frame.of(cols);
    }

    /** A column of the set as the frame's column of the schema's type: the arrays as they are where the type is theirs, else cell by cell as rows give them. */
    private static Column column(String name, String type, ColumnSet cs, int[] rows, int n) {
        double[] num = cs.numbers().get(name);
        String[] txt = cs.texts().get(name);
        if (num != null && ("number".equals(type) || "integer".equals(type))) {
            boolean integer = "integer".equals(type);
            boolean gather = rows != null;
            boolean nulls = false;
            for (int r = 0; r < n && !nulls; r++) {
                nulls = Double.isNaN(num[gather ? rows[r] : r]);
            }
            if (!gather && !nulls && !integer) {
                return Column.doubles(name, Vec.of(num));                       // the store's array itself
            }
            boolean[] valid = nulls ? new boolean[n] : null;
            if (integer) {
                long[] v = new long[n];
                for (int r = 0; r < n; r++) {
                    double x = num[gather ? rows[r] : r];
                    if (valid != null) {
                        valid[r] = !Double.isNaN(x);
                    }
                    v[r] = Double.isNaN(x) ? 0L : (long) x;
                }
                Column c = Column.longs(name, v);
                return nulls ? c.withValidity(valid) : c;
            }
            double[] v = new double[n];
            for (int r = 0; r < n; r++) {
                double x = num[gather ? rows[r] : r];
                if (valid != null) {
                    valid[r] = !Double.isNaN(x);
                }
                v[r] = Double.isNaN(x) ? 0.0 : x;
            }
            Column c = Column.doubles(name, Vec.of(v));
            return nulls ? c.withValidity(valid) : c;
        }
        if (txt != null && "string".equals(type)) {
            if (rows == null) {
                return Column.strings(name, txt);
            }
            String[] v = new String[n];
            for (int r = 0; r < n; r++) {
                v[r] = txt[rows[r]];
            }
            return Column.strings(name, v);
        }
        return column(name, type, n, r -> cs.value(name, rows == null ? r : rows[r]));
    }

    @SuppressWarnings("unchecked")
    private Frame rows(TableProvider d, String table, Shape shape, Object caller) {
        TableSchema schema = shape.schema();
        List<String> keep = shape.keep();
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
            int at = i;
            cols.add(column(name, sc == null ? "string" : sc.type(), all.size(), r -> all.get(r).get(at)));
        }
        return Frame.of(cols);
    }

    /** A cell as the pivot and lake paths read it: an empty or blank text is a missing value, as is null. */
    private static Object cellOrNull(Object o) {
        return o instanceof CharSequence t && t.toString().isBlank() ? null : o;
    }

    private static Column column(String name, String type, int n, java.util.function.IntFunction<Object> rawCell) {
        java.util.function.IntFunction<Object> cell = r -> cellOrNull(rawCell.apply(r));
        boolean[] valid = new boolean[n];
        boolean any = false;
        Column c;
        switch (type) {
            case "number" -> {
                double[] v = new double[n];
                for (int r = 0; r < n; r++) {
                    Object o = cell.apply(r);
                    valid[r] = o != null;
                    any |= o == null;
                    v[r] = o == null ? 0.0 : o instanceof Number x ? x.doubleValue() : Double.parseDouble(String.valueOf(o).trim());
                }
                c = Column.doubles(name, Vec.of(v));
            }
            case "integer" -> {
                long[] v = new long[n];
                for (int r = 0; r < n; r++) {
                    Object o = cell.apply(r);
                    valid[r] = o != null;
                    any |= o == null;
                    v[r] = o == null ? 0L : o instanceof Number x ? x.longValue() : Long.parseLong(String.valueOf(o).trim());
                }
                c = Column.longs(name, v);
            }
            case "boolean" -> {
                boolean[] v = new boolean[n];
                for (int r = 0; r < n; r++) {
                    Object o = cell.apply(r);
                    valid[r] = o != null;
                    any |= o == null;
                    v[r] = Boolean.TRUE.equals(o);
                }
                c = Column.bools(name, v);
            }
            default -> {
                String[] v = new String[n];
                for (int r = 0; r < n; r++) {
                    Object o = cell.apply(r);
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

    /**
     * The sources whose scan the plan returns the columns of as they are: a scan with no {@code select} or {@code group_by} above it (these two name every
     * column they take: the plan's names are all a source need give). Any other node passes the columns on, and what is not known to project is taken to pass.
     */
    private static Set<String> scansReturningEverything(Object node, boolean passes, Set<String> out) {
        if (!(node instanceof Map<?, ?> m)) {
            return out;
        }
        String op = String.valueOf(m.get("op"));
        boolean here = passes && !op.equals("select") && !op.equals("group_by");
        if (op.equals("scan") && here && m.get("attrs") instanceof Map<?, ?> a && a.get("source") != null) {
            out.add(String.valueOf(a.get("source")));
        }
        if (m.get("inputs") instanceof List<?> in) {
            in.forEach(i -> scansReturningEverything(i, here, out));
        }
        return out;
    }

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
