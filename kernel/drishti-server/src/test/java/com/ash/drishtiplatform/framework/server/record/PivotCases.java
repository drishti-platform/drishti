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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The pivot cases of the recorder, as plain maps (no class of the code they are asked of): the built-in function set (every function of
 * the catalogue, each as one view), the structural views (levels, subtotals, top and sort, filters, date groups, show-as and windows,
 * slicers, currency, expansion), and the operations on a view (expand, cell, compare). The 99-formula corpus is read from its file by the
 * recorder. Every case is asked as the three visibilities; the sets are asked again on every sharding.
 */
final class PivotCases {

    /** One case: a view (and an operation on it), asked of a fixture. */
    record Case(String id, Map<String, Object> view, String op, Map<String, Object> args, String scale, boolean units) {
        Case(String id, Map<String, Object> view) {
            this(id, view, null, null, "auto", false);
        }
    }

    /** The visibilities, in the order they are recorded. */
    static final List<String> READERS = List.of("full", "rowrule", "masked");

    private PivotCases() {}

    static Map<String, Object> view(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("source", "trades");
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    static Map<String, Object> measure(String text, String as) {
        return as == null ? Map.of("measure", text) : Map.of("measure", text, "as", as);
    }

    /** Every built-in of the catalogue as a measure text over the fixture's columns. */
    static final List<String> BUILT_INS = List.of("sum(PNL)", "sum(NOTIONAL)", "count()", "count(PNL)", "avg(PNL)", "min(PNL)", "max(PNL)",
            "wavg(PNL, NOTIONAL)", "var_samp(PNL)", "var_pop(PNL)", "stddev_samp(PNL)", "stddev_pop(PNL)", "median(PNL)", "percentile(PNL, 0.9)",
            "count_distinct(CPTY)", "sum_once(NOTIONAL, CPTY)", "count_once(NOTIONAL, CPTY)", "avg_once(NOTIONAL, CPTY)", "nmiss(PNL)",
            "range(PNL)", "stderr(PNL)", "cv(PNL)", "skewness(PNL)", "kurtosis(PNL)", "geomean(NOTIONAL)", "harmean(NOTIONAL)", "corr(PNL, NOTIONAL)",
            "covar(PNL, NOTIONAL)", "slope(PNL, NOTIONAL)", "intercept(PNL, NOTIONAL)", "rsq(PNL, NOTIONAL)", "mode(CCY)", "iqr(PNL)",
            "trimmean(PNL, 0.2)", "kth_largest(PNL, 2)", "kth_smallest(PNL, 2)", "string_agg(CCY, ', ', true)", "skewness_pop(PNL)", "devsq(PNL)",
            "covar_pop(PNL, NOTIONAL)", "steyx(PNL, NOTIONAL)", "sumproduct(NOTIONAL, PNL)", "sumsq(PNL)", "product(RATE_PCT)", "avedev(PNL)",
            "percentile_exc(PNL, 0.25)", "rank_avg(PNL, 4)", "percent_rank_of(PNL, 4)", "mode_multi(CCY)");

    /** Each built-in by region and desk, and on its own (the grand total). */
    static List<Case> builtIns() {
        List<Case> out = new ArrayList<>();
        int i = 0;
        for (String m : BUILT_INS) {
            String n = String.format("%02d-%s", ++i, m.replaceAll("[^A-Za-z0-9_]+", "_"));
            out.add(new Case("builtin/" + n + "/grid", view("rows", List.of("REGION"), "columns", List.of("DESK"), "values", List.of(measure(m, "F")))));
            out.add(new Case("builtin/" + n + "/total", view("values", List.of(measure(m, "F")))));
        }
        // the sketches: the exact and the approximate answer of the functions that have one
        for (String m : List.of("count_distinct(CPTY)", "median(PNL)", "percentile(PNL, 0.99)", "percentile(NOTIONAL, 0.5)")) {
            for (String scale : List.of("exact", "approximate")) {
                out.add(new Case("sketch/" + m.replaceAll("[^A-Za-z0-9_]+", "_") + "/" + scale, view("rows", List.of("REGION", "DESK"), "values",
                        List.of(measure(m, "F"), measure("count()", "C"))), null, null, scale, false));
            }
        }
        return out;
    }

    private static final List<Object> MEASURES = List.of(measure("sum(NOTIONAL)", "S"), measure("count()", "C"), measure("avg(PNL)", "A"),
            measure("var_samp(PNL)", "V"), measure("min(PNL)", "Mn"), measure("count_distinct(CPTY)", "D"));

    /** Structural views and operations. */
    static List<Case> structure() {
        List<Case> out = new ArrayList<>();
        List<Object> s = List.of(measure("sum(NOTIONAL)", "S"));
        out.add(new Case("view/grand", view("values", MEASURES)));
        out.add(new Case("view/one-level", view("rows", List.of("REGION"), "values", MEASURES)));
        out.add(new Case("view/two-levels-and-columns", view("rows", List.of("REGION", "DESK"), "columns", List.of("CCY"), "expandTo", Map.of("rows", 2),
                "values", MEASURES)));
        out.add(new Case("view/three-levels", view("rows", List.of("REGION", "DESK", "CCY"), "expandTo", Map.of("rows", 3), "values", MEASURES)));
        out.add(new Case("view/subtotals-above", view("rows", List.of("REGION", "DESK"), "expandTo", Map.of("rows", 2), "subtotals", "above", "values", MEASURES)));
        out.add(new Case("view/columns-two-levels", view("rows", List.of("REGION"), "columns", List.of("DESK", "CCY"), "expandTo", Map.of("rows", 1, "columns", 2),
                "values", s)));
        out.add(new Case("view/top3-by-sum", view("rows", List.of("DESK"), "top", Map.of("DESK", Map.of("n", 3, "by", "S")), "values", s)));
        out.add(new Case("view/top2-two-levels", view("rows", List.of("REGION", "DESK"), "expandTo", Map.of("rows", 2), "top", Map.of("DESK", Map.of("n", 2, "by", "S")),
                "values", s)));
        out.add(new Case("view/sort-desc", view("rows", List.of("DESK"), "sort", Map.of("DESK", Map.of("by", "S", "desc", true)), "values", s)));
        out.add(new Case("view/sort-label", view("rows", List.of("CCY"), "sort", Map.of("CCY", Map.of("by", "label", "desc", true)), "values", s)));
        out.add(new Case("view/filter-in", view("rows", List.of("DESK"), "filters", Map.of("REGION", Map.of("in", List.of("EMEA", "APAC"))), "values", s)));
        out.add(new Case("view/filter-not-in", view("rows", List.of("DESK"), "filters", Map.of("CCY", Map.of("notIn", List.of("JPY"))), "values", s)));
        out.add(new Case("view/month", view("rows", List.of("TRADE_DATE:month"), "values", s)));
        out.add(new Case("view/quarter-by-year", view("rows", List.of("TRADE_DATE:quarter"), "columns", List.of("REGION"), "values", s)));
        out.add(new Case("view/week", view("rows", List.of("TRADE_DATE:week"), "values", List.of(measure("count()", "C")))));
        out.add(new Case("view/date-and-as-of", view("rows", List.of("REGION"), "date", "2026-10-30", "asOf", "2026-10-30", "values", s)));
        out.add(new Case("view/slicers", view("rows", List.of("REGION"), "slicers", List.of("DESK"), "values", s)));
        out.add(new Case("view/formats", view("rows", List.of("REGION"), "formats", Map.of("S", Map.of("style", "scale")), "values", s)));
        out.add(new Case("view/expanded-node", view("rows", List.of("REGION", "DESK"), "expanded", List.of(Map.of("axis", "rows", "path",
                List.of(List.of("REGION", "EMEA")), "by", "DESK")), "values", s)));
        for (String how : List.of("pct-grand", "pct-row", "pct-column", "pct-parent-row", "rank", "ntile:3")) {
            out.add(new Case("view/show-as-" + how.replace(':', '-'), view("rows", List.of("REGION", "DESK"), "columns", List.of("CCY"), "expandTo", Map.of("rows", 2),
                    "values", List.of(Map.of("measure", "sum(NOTIONAL)", "as", "S", "showAs", how)))));
        }
        out.add(new Case("view/show-as-diff", view("rows", List.of("TRADE_DATE:month"), "values", List.of(Map.of("measure", "sum(NOTIONAL)", "as", "S", "showAs",
                "diff:1:TRADE_DATE")))));
        out.add(new Case("view/show-as-pct-change", view("rows", List.of("TRADE_DATE:month"), "values", List.of(Map.of("measure", "sum(NOTIONAL)", "as", "S", "showAs",
                "pct-change:1:TRADE_DATE")))));
        for (String w : List.of("pct_of_total(sum(NOTIONAL))", "pct_of_row(sum(NOTIONAL))", "pct_of_column(sum(NOTIONAL))", "pct_of_parent(sum(NOTIONAL))",
                "ntile(sum(NOTIONAL), 4)", "diff(sum(NOTIONAL), 1, DESK)", "pct_change(sum(NOTIONAL), 2, DESK)", "diff(sum(NOTIONAL), 1, REGION)")) {
            out.add(new Case("window/" + w.replaceAll("[^A-Za-z0-9_]+", "_"), view("rows", List.of("REGION", "DESK"), "columns", List.of("CCY"),
                    "expandTo", Map.of("rows", 2), "values", List.of(measure(w, null)))));
        }
        for (String w : List.of("diff(sum(PNL), 1, TRADE_DATE:month)", "pct_change(sum(NOTIONAL), 1, TRADE_DATE:month)")) {
            out.add(new Case("window/" + w.replaceAll("[^A-Za-z0-9_]+", "_"), view("rows", List.of("TRADE_DATE:month"), "values", List.of(measure(w, null)))));
        }
        out.add(new Case("view/many-measures", view("rows", List.of("REGION", "DESK"), "expandTo", Map.of("rows", 2), "values", List.of(measure("sum(NOTIONAL)", "S"),
                measure("sum(PNL) / sum(NOTIONAL)", "R"), measure("median(PNL)", "M"), measure("percentile(PNL, 0.95)", "P"), measure("wavg(PNL, NOTIONAL)", "W"),
                measure("corr(PNL, NOTIONAL)", "K")))));
        out.add(new Case("view/masked-column-asked", view("rows", List.of("DESK"), "values", List.of(measure("sum(SALARY)", "Pay")))));
        out.add(new Case("view/masked-dimension", view("rows", List.of("SALARY:width=100"), "values", List.of(measure("count()", "C")))));
        out.add(new Case("view/unknown-source", Map.of("source", "nope", "values", List.of(measure("count()", "C")))));
        out.add(new Case("view/unknown-function", view("values", List.of(measure("nosuchfn(PNL)", "X")))));
        // units: money converted at the rates given, and refused without them
        Map<String, Object> ccy = Map.of("report", "USD", "field", "CCY", "rates", Map.of("EUR", 1.08, "GBP", 1.27, "JPY", 0.0067), "source", "recorder rates");
        out.add(new Case("currency/converted", view("rows", List.of("REGION"), "currency", ccy, "values", List.of(measure("sum(NOTIONAL)", "S"), measure("sum(PNL)", "P"),
                measure("avg(NOTIONAL)", "A"))), null, null, "auto", true));
        out.add(new Case("currency/not-converted", view("rows", List.of("REGION"), "values", List.of(measure("sum(NOTIONAL)", "S"))), null, null, "auto", true));
        out.add(new Case("currency/by-currency", view("rows", List.of("CCY"), "values", List.of(measure("sum(NOTIONAL)", "S"), measure("avg(RATE_PCT)", "R"))), null, null,
                "auto", true));
        // operations on a view
        Map<String, Object> grid = view("rows", List.of("REGION", "DESK"), "columns", List.of("CCY"), "expandTo", Map.of("rows", 1), "values", MEASURES);
        out.add(new Case("op/expand-region", grid, "expand", Map.of("axis", "rows", "path", List.of(List.of("REGION", "EMEA")), "by", "DESK"), "auto", false));
        out.add(new Case("op/cell", grid, "cell", Map.of("coords", Map.of("REGION", "EMEA", "DESK", "FX")), "auto", false));
        out.add(new Case("op/cell-absent", grid, "cell", Map.of("coords", Map.of("REGION", "NOWHERE")), "auto", false));
        out.add(new Case("op/compare", grid, "compare", Map.of("otherDate", "2026-10-30"), "auto", false));
        return out;
    }

    /** The views asked at scale (the table of bigRows rows): enough rows for DuckDB to use several threads. */
    static List<Case> big() {
        List<Case> out = new ArrayList<>();
        List<Object> m = List.of(measure("sum(NOTIONAL)", "S"), measure("sum(PNL)", "P"), measure("avg(PNL)", "A"), measure("var_samp(PNL)", "V"),
                measure("stddev_pop(NOTIONAL)", "SD"), measure("count()", "C"), measure("wavg(PNL, NOTIONAL)", "W"), measure("corr(PNL, NOTIONAL)", "K"));
        out.add(new Case("big/grand", view("values", m)));
        out.add(new Case("big/by-region", view("rows", List.of("REGION"), "values", m)));
        out.add(new Case("big/by-desk-ccy", view("rows", List.of("DESK"), "columns", List.of("CCY"), "values", m)));
        out.add(new Case("big/by-cpty", view("rows", List.of("CPTY"), "top", Map.of("CPTY", Map.of("n", 20, "by", "S")), "values", m)));
        out.add(new Case("big/skew-kurt", view("rows", List.of("REGION"), "values", List.of(measure("skewness(PNL)", "SK"), measure("kurtosis(PNL)", "KU"),
                measure("geomean(NOTIONAL)", "G"), measure("harmean(NOTIONAL)", "H"), measure("slope(PNL, NOTIONAL)", "SL"), measure("rsq(PNL, NOTIONAL)", "R")))));
        out.add(new Case("big/formula", view("rows", List.of("DESK"), "values", List.of(measure("sum(PNL) / sum(abs(PNL))", "F1"),
                measure("sum(RATE_PCT * NOTIONAL) / sum(NOTIONAL)", "F2"), measure("stddev(PNL) / avg(NOTIONAL)", "F3")))));
        out.add(new Case("big/median", view("rows", List.of("REGION"), "values", List.of(measure("median(PNL)", "M"), measure("percentile(PNL, 0.99)", "P99")))));
        out.add(new Case("big/sketch", view("rows", List.of("REGION"), "values", List.of(measure("count_distinct(CPTY)", "D"), measure("median(PNL)", "M"))), null, null,
                "approximate", false));
        out.add(new Case("big/month", view("rows", List.of("TRADE_DATE:month"), "values", m)));
        return out;
    }
}
