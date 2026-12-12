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
package com.ash.drishtiplatform.framework.server.live.api;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.server.data.ColumnFilters;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * The level-of-detail computations of {@link DetailForm}, one way for every module that answers: M4 (per pixel column the first, last,
 * lowest and highest point, so a line drawn from them is the line drawn from every row) and bins (equal-width counts). A module supplies
 * only the rows ({@link Scan}); the request reading, the filters, the two passes (the range first when the request leaves it out) and the
 * answer's shape are here. Every number is computed on the server; the chart draws.
 *
 * <p>Request: {@code {form, x, y (m4), from, to, buckets (m4: pixel columns, default 800, at most 5000), bins (bins: default 20, at most
 * 1000), filterModel, quickFilter, date}}. {@code x} is a number column or a date or date-time column (read as epoch milliseconds,
 * {@code xType: "time"}).
 */
public final class Detail {

    public static final int DEFAULT_BUCKETS = 800;
    public static final int MAX_BUCKETS = 5000;
    public static final int DEFAULT_BINS = 20;
    public static final int MAX_BINS = 1000;
    /** Rows one answer reads before it is refused in words (never cut short). */
    public static final long DEFAULT_MAX_ROWS = 5_000_000L;

    private Detail() {}

    /** The rows of a table as the person may see them: the named columns of each row, in that order, to the sink. */
    @FunctionalInterface
    public interface Scan {
        void rows(List<String> columns, Consumer<Object[]> sink) throws IOException;
    }

    /** A request read. */
    public record Request(String form, String x, String y, Double from, Double to, int buckets, ColumnFilters filters, String date, long maxRows) {

        public static Request of(String form, Map<String, Object> m, long maxRows) {
            String x = text(m.get("x"));
            if (x == null) {
                throw bad("a level-of-detail request needs x: the column on the horizontal axis");
            }
            String y = text(m.get("y"));
            if ("m4".equals(form) && y == null) {
                throw bad("m4 needs y: the column drawn as a line");
            }
            int n = "m4".equals(form) ? integer(m.get("buckets"), DEFAULT_BUCKETS, 1, MAX_BUCKETS, "buckets")
                    : integer(m.get("bins"), DEFAULT_BINS, 1, MAX_BINS, "bins");
            Double from = m.get("from") == null ? null : ColumnFilters.axis(m.get("from"));
            Double to = m.get("to") == null ? null : ColumnFilters.axis(m.get("to"));
            if ((from != null && from.isNaN()) || (to != null && to.isNaN())) {
                throw bad("from and to are numbers or ISO dates");
            }
            if (from != null && to != null && to < from) {
                throw bad("to is before from");
            }
            return new Request(form, x, "m4".equals(form) ? y : null, from, to, n, ColumnFilters.of(m.get("filterModel"), m.get("quickFilter")),
                    text(m.get("date")), maxRows);
        }

        /** The columns the scan reads: x, y, then the filters'. */
        public List<String> columns() {
            List<String> c = new ArrayList<>();
            c.add(x);
            if (y != null) {
                c.add(y);
            }
            for (String f : filters.columns()) {
                if (!c.contains(f)) {
                    c.add(f);
                }
            }
            return c;
        }
    }

    private static DrishtiException bad(String why) {
        return new DrishtiException(ErrorCode.PIVOT_BAD_VIEW, why);
    }

    private static String text(Object o) {
        return o == null || String.valueOf(o).isBlank() ? null : String.valueOf(o).strip();
    }

    private static int integer(Object o, int dflt, int min, int max, String name) {
        if (o == null) {
            return dflt;
        }
        int n;
        try {
            n = o instanceof Number x ? x.intValue() : Integer.parseInt(String.valueOf(o).strip());
        } catch (NumberFormatException e) {
            throw bad(name + " is a whole number");
        }
        if (n < min || n > max) {
            throw bad(name + " runs from " + min + " to " + max);
        }
        return n;
    }

    /** The answer of a request over the rows a module supplies. */
    public static Map<String, Object> answer(String table, Request r, Scan scan) throws IOException {
        List<String> cols = r.columns();
        int yi = r.y() == null ? -1 : 1;
        List<String> quick = List.of(r.x());
        java.util.function.Predicate<java.util.function.Function<String, Object>> keep = r.filters().test(cols);
        boolean filtered = !r.filters().isEmpty();
        long[] seen = {0};
        double[] range = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        boolean[] time = {false};
        boolean needRange = r.from() == null || r.to() == null;
        if (needRange) {
            scan.rows(cols, row -> {
                if (++seen[0] > r.maxRows()) {
                    throw tooMany(table, r.maxRows());
                }
                if (filtered && !keep.test(c -> row[cols.indexOf(c)])) {
                    return;
                }
                double x = ColumnFilters.axis(row[0]);
                if (Double.isNaN(x) || (yi >= 0 && Double.isNaN(ColumnFilters.axis(row[yi])))) {
                    return;
                }
                time[0] |= ColumnFilters.isTime(row[0]);
                range[0] = Math.min(range[0], x);
                range[1] = Math.max(range[1], x);
            });
        }
        double from = r.from() != null ? r.from() : range[0];
        double to = r.to() != null ? r.to() : range[1];
        boolean empty = from > to;                       // nothing to draw: no row had a usable x
        if (empty) {
            from = 0;
            to = 0;
        }
        M4 m4 = "m4".equals(r.form()) ? new M4(from, to, r.buckets()) : null;
        Bins bins = "bins".equals(r.form()) ? new Bins(from, to, r.buckets()) : null;
        long[] used = {0};
        long[] outside = {0};
        long[] nulls = {0};
        seen[0] = 0;
        double lo = from;
        double hi = to;
        scan.rows(cols, row -> {
            if (++seen[0] > r.maxRows()) {
                throw tooMany(table, r.maxRows());
            }
            if (filtered && !keep.test(c -> row[cols.indexOf(c)])) {
                return;
            }
            double x = ColumnFilters.axis(row[0]);
            double y = yi >= 0 ? ColumnFilters.axis(row[yi]) : 0;
            if (Double.isNaN(x) || Double.isNaN(y)) {
                nulls[0]++;
                return;
            }
            time[0] |= ColumnFilters.isTime(row[0]);
            if (x < lo || x > hi) {
                outside[0]++;
                return;
            }
            used[0]++;
            if (m4 != null) {
                m4.add(x, y);
            } else {
                bins.add(x);
            }
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("form", r.form());
        out.put("table", table);
        out.put("x", r.x());
        if (r.y() != null) {
            out.put("y", r.y());
        }
        out.put("xType", time[0] ? "time" : "number");
        out.put("from", empty ? null : from);
        out.put("to", empty ? null : to);
        out.put("rows", used[0]);
        out.put("outside", outside[0]);
        out.put("nulls", nulls[0]);
        out.put("exact", true);
        if (m4 != null) {
            out.put("buckets", r.buckets());
            List<double[]> pts = m4.points();
            out.put("points", pts);
            out.put("pointCount", pts.size());
            // the same marks as every chart ask (ChartAsk): thinned, how many rows in and points out, the method and the rule in words
            out.put("marks", com.ash.drishtiplatform.engines.analytics.scale.ScaleMarks.of().series(new com.ash.drishtiplatform.engines.analytics.scale.ChartThinning.Thinned(
                    used[0], pts.size(), "m4", com.ash.drishtiplatform.engines.analytics.scale.ChartThinning.rule("m4", used[0], pts.size())))
                    .asOf(r.date()).count(used[0]).toMap());
        } else {
            out.put("bins", r.buckets());
            out.put("edges", bins.edges());
            out.put("counts", bins.counts());
            out.put("marks", com.ash.drishtiplatform.engines.analytics.scale.ScaleMarks.of().asOf(r.date()).count(used[0]).toMap());
        }
        return out;
    }

    private static DrishtiException tooMany(String table, long max) {
        return new DrishtiException(ErrorCode.PIVOT_TOO_MANY_CELLS, table + " has more than " + max + " rows for this chart: narrow it with a filter or a date range, or raise "
                + "drishti.live.detail.max-rows");
    }

    /** M4: per pixel column its first, last, lowest and highest points, in x order. */
    public static final class M4 {
        private final double from;
        private final double width;
        private final int n;
        private final double[][] first;
        private final double[][] last;
        private final double[][] min;
        private final double[][] max;

        public M4(double from, double to, int buckets) {
            this.from = from;
            this.width = to - from;
            this.n = buckets;
            this.first = new double[buckets][];
            this.last = new double[buckets][];
            this.min = new double[buckets][];
            this.max = new double[buckets][];
        }

        public void add(double x, double y) {
            int i = width <= 0 ? 0 : Math.min(n - 1, (int) ((x - from) / width * n));
            double[] p = {x, y};
            if (first[i] == null) {
                first[i] = p;
                last[i] = p;
                min[i] = p;
                max[i] = p;
                return;
            }
            if (x < first[i][0]) {
                first[i] = p;
            }
            if (x >= last[i][0]) {
                last[i] = p;
            }
            if (y < min[i][1]) {
                min[i] = p;
            }
            if (y > max[i][1]) {
                max[i] = p;
            }
        }

        /** The kept points ({@code [x, y]}), at most four per column, in x order, each point once. */
        public List<double[]> points() {
            List<double[]> out = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                if (first[i] == null) {
                    continue;
                }
                List<double[]> c = new ArrayList<>(List.of(first[i], min[i], max[i], last[i]));
                c.sort((a, b) -> Double.compare(a[0], b[0]));
                double[] prev = null;
                for (double[] p : c) {
                    if (prev == null || prev[0] != p[0] || prev[1] != p[1]) {
                        out.add(p);
                    }
                    prev = p;
                }
            }
            return out;
        }
    }

    /** Bins: equal-width counts over {@code [from, to]}, the last bin closed at {@code to}. */
    public static final class Bins {
        private final double from;
        private final double to;
        private final int n;
        private final long[] counts;

        public Bins(double from, double to, int n) {
            this.from = from;
            this.to = to;
            this.n = n;
            this.counts = new long[n];
        }

        public void add(double x) {
            int i = to <= from ? 0 : Math.min(n - 1, (int) ((x - from) / (to - from) * n));
            counts[i]++;
        }

        public List<Double> edges() {
            List<Double> e = new ArrayList<>(n + 1);
            for (int i = 0; i <= n; i++) {
                e.add(to <= from ? from : from + (to - from) * i / n);
            }
            return e;
        }

        public List<Long> counts() {
            return Arrays.stream(counts).boxed().toList();
        }
    }
}
