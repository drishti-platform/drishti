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
package com.ash.drishtiplatform.framework.server.analytics.host.pivot;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.engines.analytics.core.PivotCore;
import com.ash.drishtiplatform.engines.analytics.core.ScaleOptions;
import com.ash.drishtiplatform.api.analytics.preview.CellKey;
import com.ash.drishtiplatform.api.analytics.preview.Dim;
import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.api.analytics.preview.PivotView;
import com.ash.drishtiplatform.api.analytics.preview.Viewer;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.data.ColumnFilters;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.api.QueryForm;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * The grid's server-side block request (Elements' {@code ServerRef}) answered by the pivot engine: {@code {source, date?, startRow,
 * endRow, sortModel, filterModel, quickFilter, rowGroupCols, groupKeys, valueCols}} gives {@code {rows, rowCount, ...}}.
 *
 * <ul>
 *   <li>A <b>group level</b> ({@code groupKeys} shorter than {@code rowGroupCols}) is one engine query of the level's column under its
 *       parents' keys: each member's row carries {@code {[groupCol]: member, childCount, [colId]: figure}} computed by the engine for
 *       that member, so a non-additive figure (a distinct count, a median, a percentile) is the engine's own, never a sum of children. Set
 *       filters and text, number and date filters on a dimension apply before aggregation (a filter that is not a set is resolved to the
 *       members that pass, one small engine query); a filter on a value column keeps the members whose figure passes; {@code totals}
 *       is the level's figure with the filters applied.</li>
 *   <li>A <b>leaf level</b> (every group key given, or no grouping) is the rows under the path: {@code drill} with offset and limit when
 *       nothing sorts or filters, else a bounded pass over the drill pages that keeps only the requested window (a heap of the first
 *       {@code endRow} rows in the sort order), so the server never holds the table.</li>
 * </ul>
 *
 * Masks and row rules are the engine's: a masked column is not a dimension, a measure input, a filter or a sort, and says so (403).
 * Every figure is computed here; the grid draws the block.
 */
@Component
public class BlockForm implements QueryForm {

    public static final String FORM = "blocks";
    /** The most rows one block holds. */
    public static final int MAX_BLOCK = 5_000;

    private static final int PAGE = 10_000;
    private static final String COUNT = "childCount";
    private static final Set<String> AGGS = Set.of("sum", "avg", "min", "max", "count", "count_distinct", "median", "first", "last");

    private final PivotCore core;
    private final Entitlements entitlements;
    private final ObjectProvider<KindSources> kinds;
    private final long maxScanRows;

    public BlockForm(PivotCore core, Entitlements entitlements, ObjectProvider<KindSources> kinds,
            @Value("${drishti.pivot.blocks.max-scan-rows:2000000}") long maxScanRows) {
        this.core = core;
        this.entitlements = entitlements;
        this.kinds = kinds;
        this.maxScanRows = maxScanRows;
    }

    @Override
    public String form() {
        return FORM;
    }

    /** A request read. */
    private record Req(String source, String date, String asOf, int start, int end, List<ColumnFilters.Sort> sorts, ColumnFilters filters,
            List<String> groups, List<String> keys, List<Measure> values, Map<String, Object> raw) {}

    /** A value column's figure: {@code by} is the order column of {@code first} and {@code last} (null for every other aggregate). */
    private record Measure(String col, String agg, String by) {
        String text() {
            return by == null ? agg + "(" + col + ")" : agg + "(" + col + " by " + by + ")";
        }
    }

    @Override
    public Map<String, Object> answer(Viewer v, Map<String, Object> request) {
        Req r = read(request);
        Map<String, Object> out = r.keys().size() < r.groups().size() ? group(v, r) : leaf(v, r);
        out.put("startRow", r.start());
        KindSources k = kinds.getIfAvailable();
        if (k != null) {
            Object notices = k.asOfNotices(r.source(), r.date());
            if (notices != null) {
                out.put("asOfNotices", notices);
            }
        }
        return out;
    }

    // ---- reading the request -------------------------------------------------------------------------------------------------------

    private static DrishtiException bad(String why) {
        return new DrishtiException(ErrorCode.PIVOT_BAD_VIEW, why);
    }

    private static String text(Object o) {
        return o == null || String.valueOf(o).isBlank() ? null : String.valueOf(o).strip();
    }

    private static int whole(Object o, int dflt, String name) {
        if (o == null) {
            return dflt;
        }
        try {
            int n = o instanceof Number x ? x.intValue() : Integer.parseInt(String.valueOf(o).strip());
            if (n < 0) {
                throw bad(name + " is not negative");
            }
            return n;
        } catch (NumberFormatException e) {
            throw bad(name + " is a whole number");
        }
    }

    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            for (Object x : l) {
                out.add(x == null ? CellKey.BLANK : String.valueOf(x));
            }
        }
        return out;
    }

    private Req read(Map<String, Object> m) {
        String source = text(m.get("source"));
        if (source == null) {
            throw bad("a block request needs a source: the table or cube the grid shows (\"source\": \"trade\")");
        }
        if (Boolean.TRUE.equals(m.get("pivotMode")) || (m.get("pivotCols") instanceof List<?> l && !l.isEmpty())) {
            throw bad("blocks answer row groups and rows: put the pivot's column axis in a pivot view (POST /api/v1/pivot/query)");
        }
        if (Boolean.TRUE.equals(m.get("treeData"))) {
            throw bad("blocks do not answer tree data: a tree is a hierarchy dimension in a pivot view");
        }
        int start = whole(m.get("startRow"), 0, "startRow");
        int end = whole(m.get("endRow"), start + 100, "endRow");
        if (end <= start) {
            throw bad("endRow is after startRow");
        }
        if (end - start > MAX_BLOCK) {
            throw bad("a block holds at most " + MAX_BLOCK + " rows (asked " + (end - start) + ")");
        }
        List<String> groups = strings(m.get("rowGroupCols"));
        List<String> keys = strings(m.get("groupKeys"));
        if (keys.size() > groups.size()) {
            throw bad("groupKeys name " + keys.size() + " levels but rowGroupCols has " + groups.size());
        }
        List<Measure> values = new ArrayList<>();
        if (m.get("valueCols") instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof Map<?, ?> vm && vm.get("colId") != null) {
                    Object fn = vm.get("agg") != null ? vm.get("agg") : vm.get("aggFunc");     // agg; else the deprecated aggFunc, which the grid sends beside it through Elements 5.x (removed at 6.0)
                    String agg = fn == null ? "sum" : String.valueOf(fn).toLowerCase(java.util.Locale.ROOT);
                    if (!AGGS.contains(agg)) {
                        throw bad("agg '" + agg + "' is not answered here: use one of " + new java.util.TreeSet<>(AGGS));
                    }
                    String by = vm.get("by") == null || String.valueOf(vm.get("by")).isBlank() ? null : String.valueOf(vm.get("by")).strip();
                    boolean ordered = "first".equals(agg) || "last".equals(agg);
                    if (ordered && by == null) {
                        throw bad(agg + " of '" + vm.get("colId") + "' needs an order, a group has none of its own: write the order column with "
                                + "\"by\", {\"colId\": \"" + vm.get("colId") + "\", \"agg\": \"" + agg + "\", \"by\": \"TRADE_DATE\"} (" + agg + "(MTM by TRADE_DATE))");
                    }
                    if (!ordered && by != null) {
                        throw bad("\"by\" belongs to first and last only: '" + agg + "' has no order");
                    }
                    values.add(new Measure(String.valueOf(vm.get("colId")), agg, by));
                }
            }
        }
        return new Req(source, text(m.get("date")), text(m.get("asOf")), start, end, ColumnFilters.sorts(m.get("sortModel")),
                ColumnFilters.of(m.get("filterModel"), m.get("quickFilter")), groups, keys, values, m);
    }

    // ---- a group level -------------------------------------------------------------------------------------------------------------

    private Map<String, Object> group(Viewer v, Req r) {
        int level = r.keys().size();
        String dim = r.groups().get(level);
        String dimId = Dim.parse(dim).id();
        Set<String> valueCols = new LinkedHashSet<>();
        r.values().forEach(x -> valueCols.add(x.col()));
        // the filters that apply before aggregation, per dimension: members kept (in) and left out (notIn)
        Map<String, Set<String>> in = new LinkedHashMap<>();
        Map<String, Set<String>> notIn = new LinkedHashMap<>();
        List<ColumnFilters.Item> having = new ArrayList<>();
        for (ColumnFilters.Item f : r.filters().items()) {
            if (valueCols.contains(f.column()) || COUNT.equals(f.column())) {
                having.add(f);
                continue;
            }
            String id = Dim.parse(f.column()).id();
            if (f.isSet()) {
                if (f.values() != null) {
                    narrow(in, id, f.values().stream().map(x -> x == null ? CellKey.BLANK : String.valueOf(x)).toList());
                }
                if (f.excluded() != null) {
                    notIn.computeIfAbsent(id, k -> new LinkedHashSet<>()).addAll(f.excluded().stream().map(x -> x == null ? CellKey.BLANK
                            : String.valueOf(x)).toList());
                }
            } else {
                narrow(in, id, passing(v, r, f));
            }
        }
        for (int i = 0; i < level; i++) {
            narrow(in, Dim.parse(r.groups().get(i)).id(), List.of(r.keys().get(i)));
        }
        for (Map.Entry<String, Set<String>> e : in.entrySet()) {
            Set<String> out = notIn.get(e.getKey());
            if (out != null) {
                e.getValue().removeAll(out);
            }
            if (e.getValue().isEmpty()) {
                return empty(r, level, dim);
            }
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("source", r.source());
        view.put("date", r.date());
        view.put("asOf", r.asOf());
        view.put("rows", List.of(dim));
        List<Map<String, Object>> measures = new ArrayList<>();
        measures.add(Map.of("measure", "count()", "as", COUNT));
        for (Measure x : r.values()) {
            if (measures.stream().noneMatch(m -> m.get("as").equals(x.col()))) {
                measures.add(Map.of("measure", x.text(), "as", x.col()));
            }
        }
        view.put("values", measures);
        Map<String, Object> filters = new LinkedHashMap<>();
        for (String id : new LinkedHashSet<>(java.util.stream.Stream.concat(in.keySet().stream(), notIn.keySet().stream()).toList())) {
            Map<String, Object> f = new LinkedHashMap<>();
            if (in.containsKey(id)) {
                f.put("in", new ArrayList<>(in.get(id)));
            }
            if (notIn.containsKey(id)) {
                f.put("notIn", new ArrayList<>(notIn.get(id)));
            }
            filters.put(id, f);
        }
        view.put("filters", filters);
        if (r.raw().get("options") instanceof Map<?, ?> o) {
            view.put("options", o);
        }
        Map<String, Object> a = core.query(v, PivotView.parse(view), ScaleOptions.parse(r.raw()));
        List<Map<String, Object>> members = members(a, dim, dimId, r);
        for (ColumnFilters.Item f : having) {
            members.removeIf(row -> !ColumnFilters.passes(row.get(f.column()), f));
        }
        if (!r.filters().words().isEmpty()) {
            Set<String> cols = Set.of(dim);
            java.util.function.Predicate<java.util.function.Function<String, Object>> quick = ColumnFilters.of(null, r.raw().get("quickFilter"))
                    .test(List.copyOf(cols));
            members.removeIf(row -> !quick.test(row::get));
        }
        for (ColumnFilters.Sort s : r.sorts()) {
            if (!s.column().equals(dim) && !s.column().equals(COUNT) && !valueCols.contains(s.column())) {
                throw bad("cannot sort a level of " + dim + " by " + s.column() + ": sort by " + dim + ", " + COUNT + " or a value column");
            }
        }
        if (!r.sorts().isEmpty()) {
            members.sort(ColumnFilters.<Map<String, Object>>rows(r.sorts(), (row, col) -> row.get(col)));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", "group");
        out.put("level", level);
        out.put("dim", dim);
        out.put("rowCount", members.size());
        out.put("rows", window(members, r));
        out.put("totals", totals(a, r));
        out.put("exactness", a.get("exactness"));
        if (a.get("notes") != null) {
            out.put("notes", a.get("notes"));
        }
        out.put("provenance", a.get("provenance"));
        return out;
    }

    private static void narrow(Map<String, Set<String>> in, String id, List<String> members) {
        Set<String> cur = in.get(id);
        if (cur == null) {
            in.put(id, new LinkedHashSet<>(members));
        } else {
            cur.retainAll(members);
        }
    }

    /** The members of a dimension that pass a filter that is not a set (one small engine query, as the person). */
    @SuppressWarnings("unchecked")
    private List<String> passing(Viewer v, Req r, ColumnFilters.Item f) {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("source", r.source());
        view.put("date", r.date());
        view.put("asOf", r.asOf());
        view.put("rows", List.of(f.column()));
        view.put("values", List.of(Map.of("measure", "count()", "as", COUNT)));
        Map<String, Object> a = core.query(v, PivotView.parse(view), ScaleOptions.AUTO);
        List<String> out = new ArrayList<>();
        for (Map<String, Object> e : (List<Map<String, Object>>) a.get("rows")) {
            if ("node".equals(e.get("kind"))) {
                String member = String.valueOf(e.get("value"));
                Object value = CellKey.BLANK.equals(member) ? null : member;
                if (ColumnFilters.passes(value, f)) {
                    out.add(member);
                }
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> members(Map<String, Object> a, String dim, String dimId, Req r) {
        String colKey = "*";
        for (Map<String, Object> c : (List<Map<String, Object>>) a.get("columns")) {
            if ("grand".equals(c.get("kind"))) {
                colKey = String.valueOf(c.get("key"));
            }
        }
        Map<String, Map<String, Object>> cells = (Map<String, Map<String, Object>>) a.get("cells");
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> e : (List<Map<String, Object>>) a.get("rows")) {
            String kind = String.valueOf(e.get("kind"));
            if (!"node".equals(kind) && !"others".equals(kind)) {
                continue;
            }
            Map<String, Object> cell = cells.get(e.get("key") + "|" + colKey);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put(dim, e.get("value"));
            row.put("__label", e.get("label"));
            if (cell != null) {
                row.putAll((Map<String, Object>) cell.get("values"));
                row.put("__members", cell.get("members"));
            }
            out.add(row);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> totals(Map<String, Object> a, Req r) {
        Map<String, Map<String, Object>> cells = (Map<String, Map<String, Object>>) a.get("cells");
        for (Map<String, Object> e : (List<Map<String, Object>>) a.get("rows")) {
            if ("grand".equals(e.get("kind"))) {
                Map<String, Object> cell = cells.get(e.get("key") + "|*");
                if (cell == null) {
                    for (Map.Entry<String, Map<String, Object>> c : cells.entrySet()) {
                        if (c.getKey().startsWith(e.get("key") + "|")) {
                            cell = c.getValue();
                        }
                    }
                }
                return cell == null ? Map.of() : new LinkedHashMap<>((Map<String, Object>) cell.get("values"));
            }
        }
        return Map.of();
    }

    private Map<String, Object> empty(Req r, int level, String dim) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", "group");
        out.put("level", level);
        out.put("dim", dim);
        out.put("rowCount", 0);
        out.put("rows", List.of());
        out.put("totals", Map.of());
        return out;
    }

    private static <T> List<T> window(List<T> all, Req r) {
        int from = Math.min(r.start(), all.size());
        int to = Math.min(r.end(), all.size());
        return new ArrayList<>(all.subList(from, to));
    }

    // ---- a leaf level --------------------------------------------------------------------------------------------------------------

    private Map<String, Object> leaf(Viewer v, Req r) {
        Map<String, String> coords = new LinkedHashMap<>();
        for (int i = 0; i < r.keys().size(); i++) {
            coords.put(r.groups().get(i), r.keys().get(i));
        }
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("source", r.source());
        view.put("date", r.date());
        view.put("asOf", r.asOf());
        view.put("values", List.of(Map.of("measure", "count()", "as", COUNT)));
        if (r.raw().get("options") instanceof Map<?, ?> o) {
            view.put("options", o);
        }
        PivotView pv = PivotView.parse(view);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("kind", "leaf");
        out.put("level", r.keys().size());
        boolean plain = r.filters().isEmpty() && r.sorts().isEmpty();
        if (plain) {
            PivotProvider.Rows page = core.drill(v, pv, new LinkedHashMap<>(coords), r.start(), r.end() - r.start());
            out.put("columns", page.columns());
            out.put("rows", objects(page.columns(), page.rows()));
            out.put("rowCount", page.total());
            out.put("note", page.note());
            return out;
        }
        List<String> columns = null;
        long matched = 0;
        long scanned = 0;
        Comparator<Map<String, Object>> order = r.sorts().isEmpty() ? null
                : ColumnFilters.<Map<String, Object>>rows(r.sorts(), (row, col) -> row.get(col));
        // the window: the first endRow rows in the sort order (a heap holding the worst on top), or the rows in arrival order
        PriorityQueue<Map<String, Object>> heap = order == null ? null : new PriorityQueue<>(order.reversed());
        List<Map<String, Object>> arrival = new ArrayList<>();
        java.util.function.Predicate<java.util.function.Function<String, Object>> test = null;
        String note = null;
        for (int offset = 0;; offset += PAGE) {
            PivotProvider.Rows page = core.drill(v, pv, new LinkedHashMap<>(coords), offset, PAGE);
            if (columns == null) {
                columns = page.columns();
                note = page.note();
                requireColumns(v, r, columns);
                test = r.filters().test(columns);
            }
            for (List<Object> raw : page.rows()) {
                if (++scanned > maxScanRows) {
                    throw new DrishtiException(ErrorCode.PIVOT_TOO_MANY_CELLS, r.source() + " has more than " + maxScanRows
                            + " rows under this path to sort or filter: group it, or narrow it with a set filter first (drishti.pivot.blocks.max-scan-rows)");
                }
                Map<String, Object> row = object(columns, raw);
                if (!test.test(row::get)) {
                    continue;
                }
                matched++;
                if (heap != null) {
                    heap.add(row);
                    if (heap.size() > r.end()) {
                        heap.poll();
                    }
                } else if (matched > r.start() && matched <= r.end()) {
                    arrival.add(row);
                }
            }
            if (page.rows().size() < PAGE || offset + PAGE >= page.total()) {
                break;
            }
        }
        List<Map<String, Object>> rows;
        if (heap != null) {
            List<Map<String, Object>> sorted = new ArrayList<>(heap);
            sorted.sort(order);
            rows = window(sorted, r);
        } else {
            rows = arrival;
        }
        out.put("columns", columns == null ? List.of() : columns);
        out.put("rows", rows);
        out.put("rowCount", matched);
        out.put("note", note);
        return out;
    }

    /** A column the request filters or sorts by must be one the person may see: masked columns are never a way to learn a value. */
    private void requireColumns(Viewer v, Req r, List<String> columns) {
        List<String> asked = new ArrayList<>(r.filters().columns());
        r.sorts().forEach(s -> asked.add(s.column()));
        for (String c : asked) {
            if (!columns.contains(c)) {
                if (v.principal() instanceof Principal p && entitlements.masked(p, c)) {
                    throw new DrishtiException(ErrorCode.PIVOT_MASKED, c + " is masked for you: it cannot be sorted or filtered on");
                }
                throw bad(c + " is not a column of " + r.source() + " (its columns: " + columns + ")");
            }
        }
    }

    private static Map<String, Object> object(List<String> columns, List<Object> row) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < columns.size() && i < row.size(); i++) {
            m.put(columns.get(i), row.get(i));
        }
        return m;
    }

    private static List<Map<String, Object>> objects(List<String> columns, List<List<Object>> rows) {
        List<Map<String, Object>> out = new ArrayList<>(rows.size());
        rows.forEach(r -> out.add(object(columns, r)));
        return out;
    }
}
