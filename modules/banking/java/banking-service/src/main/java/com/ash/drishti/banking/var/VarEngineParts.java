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
package com.ash.drishti.banking.var;

import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import com.ash.drishti.banking.compute.var.ScopeResolver;
import com.ash.drishti.banking.compute.var.VarBook;
import com.ash.drishti.banking.compute.var.VarLens;
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.kernel.api.services.EngineAnswer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * R2 consumers (R2_CUT_PLAN Appendix A, {@code var.consumers.route}): the parts of any scope by trade or by position measured by the
 * market-risk engine, for the position and portfolio pages ({@link VarFigures}). The host picks and labels the parts exactly as the
 * in-tree contributions do (the same parts, the same {@code max-parts} cut by gross size, the same attributes and masking, no vector
 * read); each part is a row set of the engine's index of the date; the engine's {@code scope-contributions} measures every part against
 * the whole scope's rows. The scope's P&amp;L series is the engine's {@code scope-path} over the scope's rows. Answered in USD, as the
 * in-tree page reads them.
 *
 * <p>i9a lane H: the one parts builder of the VaR routes through a lens ({@link #contributions}, {@link #path}, {@link #scopeHeadline},
 * {@link #scopeOverride}, {@link #scopeParametric}): the engine's scope outputs with the lens words, never the host's vectors.
 */
final class VarEngineParts {

    private final VarService svc;
    private final VarEnginePath engine;
    private final VarAttributeGroups attributes;
    private final VarEngineMatured matured;

    VarEngineParts(VarService svc, VarEnginePath engine) {
        this(svc, engine, new VarAttributeGroups(svc));
    }

    /** The parts builder with the route's own trade-column groups (the valuations' joins are kept once). */
    VarEngineParts(VarService svc, VarEnginePath engine, VarAttributeGroups attributes) {
        this.svc = svc;
        this.engine = engine;
        this.attributes = attributes;
        this.matured = new VarEngineMatured(svc, engine);
    }

    /**
     * The rows of a scope's parts ({@code by}: {@code trade} or {@code position}) as the in-tree contributions answer them, largest
     * component first: {@code key}, {@code scope}, {@code label}, {@code kind}, the standalone, component and incremental figures,
     * {@code pct}, {@code marginalPer1m}, the part's attributes (masked as in-tree) and {@code level}. Refused as in-tree for a viewer who
     * sees the scope in aggregate only.
     */
    List<Map<String, Object>> rows(Principal p, String scope, LocalDate date, String by) {
        VarService.Scoped s = VarEngineHeadline.hostScoped(svc, p, scope, date, VarDate.USD);
        VarBook b = s.date().book();
        if (!s.view().seesPositions(s.set())) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "your role sees this scope in aggregate only: no positions or trades");
        }
        EngineScopeBook book = engine.index(p, date, VarDate.USD);
        ScopeResolver.Resolution res = engine.resolve(p, book, scope, date);
        int max = svc.props().maxParts();
        VarViews.Sizer z = new VarViews.Sizer(b);
        List<VarViews.Part> parts = new ArrayList<>();
        List<Integer> all = new ArrayList<>();
        if (by.equals("position")) {
            List<int[]> runs = VarPartTotals.positionRuns(b, s.set());
            for (int[] r : VarViews.largest(runs, max, x -> z.position(s.set(), x[0]))) {
                VarViews.Part pt = VarViews.position(b, s.set(), r[0], false);
                int e = book.positionIndexAnyCase(pt.key());
                if (e < 0) {
                    throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEnginePath.ENGINE + " has no position " + pt.key()
                            + " on " + date);
                }
                book.forEachPositionRun(e, (from, to) -> {
                    for (int o = from; o < to; o++) {
                        if (res.set().contains(o)) {
                            all.add(o);
                        }
                    }
                });
                all.add(-1);
                parts.add(pt);
            }
        } else if (by.equals("trade")) {
            List<Integer> os = new ArrayList<>();
            s.set().forEach(os::add);
            for (int o : VarViews.largest(os, max, z::trade)) {
                VarViews.Part pt = VarViews.trade(b, o, false);
                int e = book.tradeOrdinalAnyCase(pt.key());
                if (e < 0 || !res.set().contains(e)) {
                    throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEnginePath.ENGINE + " has no trade " + pt.key()
                            + " in " + res.canonical() + " on " + date);
                }
                all.add(e);
                all.add(-1);
                parts.add(pt);
            }
        } else {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine's parts of a page are by trade or by position, not " + by);
        }
        if (parts.isEmpty()) {
            return List.of();
        }
        Map<String, Object> params = VarEnginePath.params(engine.dateWindow(), VarDate.USD);
        params.put("rows", VarEnginePath.ordinals(res.set()));
        params.put("node", res.node() == null ? "" : res.node());
        params.put("parts", all);
        EngineAnswer a = engine.ask(p, List.of("scope-contributions"), params, Map.of("date", date.toString()));
        Map<Integer, Map<String, Object>> byPart = new LinkedHashMap<>();
        for (Map<String, Object> r : VarEnginePath.rows(a, "scope-contributions")) {
            byPart.put(((Number) r.get("PART")).intValue(), r);
        }
        if (byPart.size() != parts.size()) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEnginePath.ENGINE + " measured " + byPart.size() + " of the "
                    + parts.size() + " parts of " + res.canonical() + " on " + date + VarEnginePath.missing(a));
        }
        List<Map<String, Object>> rows = new ArrayList<>(parts.size());
        for (int i = 0; i < parts.size(); i++) {
            VarViews.Part pt = parts.get(i);
            Map<String, Object> c = byPart.get(i);
            double comp = VarEnginePath.num(c.get("COMPONENT_VAR"));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", pt.key());
            m.put("scope", pt.scope());
            m.put("label", pt.label());
            m.put("kind", pt.kind());
            m.put("standaloneVar", VarViews.round(VarEnginePath.num(c.get("STANDALONE_VAR"))));
            m.put("standaloneEs", VarViews.round(VarEnginePath.num(c.get("STANDALONE_ES"))));
            m.put("componentVar", VarViews.round(comp));
            m.put("componentEs", VarViews.round(VarEnginePath.num(c.get("COMPONENT_ES"))));
            m.put("pct", VarEnginePath.num(c.get("PCT")));
            m.put("incrementalVar", VarViews.round(VarEnginePath.num(c.get("INCREMENTAL_VAR"))));
            double marginal = Double.isNaN(pt.size()) || pt.size() == 0 ? Double.NaN : comp / Math.abs(pt.size()) * 1_000_000;
            m.put("marginalPer1m", Double.isNaN(marginal) ? null : VarViews.round(marginal));
            pt.attrs().forEach((k, v) -> m.put(k, v != null && svc.access().masked(p, k) ? com.ash.drishti.api.DataNode.MASK : v));
            if (!pt.attrs().containsKey("level")) {
                m.put("level", pt.kind());
            }
            rows.add(m);
        }
        rows.sort(Comparator.comparingDouble(r -> -((Number) r.get("componentVar")).doubleValue()));
        return rows;
    }

    /** The engine's {@code scope-path} row of a scope in a currency (null: USD): {@code PNL} (exact), {@code K}, {@code ES_COUNT}, {@code VAR}, {@code ES}. */
    Map<String, Object> path(Principal p, String scope, LocalDate date, String ccy) {
        String currency = VarCurrencies.normalise(ccy);   // none named: the reporting currency, as in-tree
        EngineScopeBook book = engine.index(p, date, currency);
        ScopeResolver.Resolution res = engine.resolve(p, book, scope, date);
        Map<String, Object> params = VarEnginePath.params(engine.dateWindow(), currency);
        params.put("rows", VarEnginePath.ordinals(res.set()));
        params.put("node", res.node() == null ? "" : res.node());
        params.put("bins", svc.props().histogramBins());
        EngineAnswer a = engine.ask(p, List.of("scope-path"), params, Map.of("date", date.toString()));
        List<Map<String, Object>> r = VarEnginePath.rows(a, "scope-path");
        if (r.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + VarEnginePath.ENGINE + " answered no path for "
                    + res.canonical() + " on " + date + VarEnginePath.missing(a));
        }
        return r.get(0);
    }

    /** The scope's P&amp;L over the date's scenarios, whole units (the in-tree path's {@code series}), from the engine's {@code scope-path}. */
    List<Long> series(Principal p, String scope, LocalDate date) {
        EngineScopeBook book = engine.index(p, date, VarDate.USD);
        ScopeResolver.Resolution res = engine.resolve(p, book, scope, date);
        Map<String, Object> params = VarEnginePath.params(engine.dateWindow(), VarDate.USD);
        params.put("rows", VarEnginePath.ordinals(res.set()));
        params.put("node", res.node() == null ? "" : res.node());
        params.put("bins", svc.props().histogramBins());
        EngineAnswer a = engine.ask(p, List.of("scope-path"), params, Map.of("date", date.toString()));
        List<Map<String, Object>> r = VarEnginePath.rows(a, "scope-path");
        if (r.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + VarEnginePath.ENGINE + " answered no path for "
                    + res.canonical() + " on " + date + VarEnginePath.missing(a));
        }
        List<Long> out = new ArrayList<>();
        for (double v : VarEnginePath.doubles(r.get(0).get("PNL"))) {
            out.add(Math.round(v));
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------------------------- i9a: lens, scopes

    /** What an answer says of its lens: the host's {@code VarViews.lensNote} over {@code scenarios} 1-day scenarios (windows: the 10-day sums' count, or null). */
    interface Note {
        /** The lens's note for an answer over these scenarios. */
        Map<String, Object> of(int scenarios, Integer windows);
    }

    /** The scenario dates a lens's vector is labelled with, and (10-day sums) the first day of each window. */
    private record Labels(List<String> scenario, List<String> label, List<String> from) {}

    private Labels labels(Principal p, LocalDate date, VarLens lens, int entries, int[] windowFrom, int[] windowTo) {
        Map<String, Object> q = new LinkedHashMap<>();
        q.put("window", engine.dateWindow());
        if (lens != null && lens.stressed()) {
            q.put("stressed", true);
        }
        List<String> d = new ArrayList<>();
        for (Map<String, Object> r : VarEnginePath.rows(engine.ask(p, List.of("scope-scenarios"), q, Map.of("date", date.toString())),
                "scope-scenarios")) {
            d.add(String.valueOf(r.get("DATE")));
        }
        List<String> label = new ArrayList<>(entries);
        List<String> from = windowFrom == null ? null : new ArrayList<>(entries);
        for (int j = 0; j < entries; j++) {
            int at = windowTo == null ? j : windowTo[j];
            if (at >= d.size()) {
                throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEnginePath.ENGINE + " answered " + entries
                        + " entries of the lens's vector over " + d.size() + " scenario dates");
            }
            label.add(d.get(at));
            if (from != null) {
                from.add(d.get(windowFrom[j]));
            }
        }
        return new Labels(d, label, from);
    }

    private static boolean plainLens(VarLens lens, VarService svc) {
        return lens == null || lens.equals(svc.props().defaultLens());
    }

    private static String currencyOf(String ccy, VarLens lens) {
        return lens != null && lens.stressed() ? VarDate.USD : VarCurrencies.normalise(ccy);   // the stress set is in USD
    }

    /** A scope's row-set parameters through a lens (null: none), on the date's window. */
    private Map<String, Object> scopeParams(ScopeResolver.Resolution res, String currency, VarLens lens) {
        Map<String, Object> params = VarEnginePath.params(engine.dateWindow(), currency);
        params.put("rows", VarEnginePath.ordinals(res.set()));
        params.put("node", res.node() == null ? "" : res.node());
        if (lens != null) {
            engine.lensParams(params, lens);
        }
        return params;
    }

    private Map<String, Object> scopeVar(Principal p, ScopeResolver.Resolution res, LocalDate date, Map<String, Object> params) {
        EngineAnswer a = engine.ask(p, List.of("scope-var"), params, Map.of("date", date.toString()));
        List<Map<String, Object>> r = VarEnginePath.rows(a, "scope-var");
        if (r.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + VarEnginePath.ENGINE + " answered no VaR for " + res.canonical()
                    + " on " + date + VarEnginePath.missing(a));
        }
        return r.get(0);
    }

    /**
     * The headline of a scope that is not a node whole through a lens (the 10-day horizon, the stress set, an offered confidence; i9a V1):
     * the date's headline with the figures of the engine's {@code scope-var} through the lens ({@code var}, {@code es}, their exact
     * doubles, {@code scenarios}, the lens's words), the limit of a portfolio compared only on the basis it is set for, as in-tree.
     */
    Map<String, Object> scopeHeadline(Principal p, String scope, LocalDate date, String ccy, VarLens lens, Note note) {
        String currency = currencyOf(ccy, lens);
        Map<String, Object> h = engine.headline(p, scope, date, currency, (String) null);
        EngineScopeBook book = engine.index(p, date, currency);
        ScopeResolver.Resolution res = engine.resolve(p, book, scope, date);
        Map<String, Object> r = scopeVar(p, res, date, scopeParams(res, currency, lens));
        double var = VarEnginePath.num(r.get("VAR"));
        double es = VarEnginePath.num(r.get("ES"));
        int entries = VarEnginePath.doubles(r.get("PNL")).length;
        Map<String, Object> out = new LinkedHashMap<>(h);
        out.put("var", VarViews.round(var));
        out.put("es", VarViews.round(es));
        out.put("varExact", var);
        out.put("esExact", es);
        out.put("scenarios", entries);
        out.put("confidence", lens.confidence());
        out.put("esConfidence", lens.esConfidence());
        out.put("horizon", lens.horizon());
        out.put("method", lens.methodName());
        out.put("set", lens.set());
        out.put("lens", note.of(entries, lens.method() == VarLens.Method.SUM ? entries : null));
        if (h.get("limit") instanceof Number limit && res.canonical().startsWith("PORT:")) {
            boolean comparable = svc.loader().limitBasis(date, res.canonical().substring("PORT:".length())).matches(lens);
            out.put("limitComparable", comparable);
            out.put("limitUse", limit.doubleValue() == 0 || !comparable ? null : var / limit.doubleValue());
            if (!comparable) {
                out.put("limitNote", "limit is for " + svc.loader().limitBasis(date, res.canonical().substring("PORT:".length())).label()
                        + (lens.stressed() ? " VaR: stressed VaR is not compared with it" : ": not comparable"));
            }
        }
        if (VarEngineHistory.reshapes(lens)) {                          // the backtest through the lens: not applicable, said in words
            Map<String, Object> bt = engine.backtestOf(p, scope, date, currency, lens);
            if (bt != null) {
                out.put("backtest", bt);
            }
        }
        if (lens.stressed()) {
            out.put("stressAverage", engine.stressAverage(res, date, ((Number) r.get("MEMBERS")).intValue(), lens));
        }
        out.put("path", "engine");
        return out;
    }

    /**
     * The headline of a scope that is not a node whole at a confidence outside the offered lists or at another ES confidence, on the
     * newest {@code window} scenarios (VAR_GUIDE 18.5; i9a V2), as the in-tree override: the date's headline with the engine's
     * {@code scope-var} figures at {@code lens-confidence} and {@code lens-es-confidence}, and the {@code override} block.
     */
    Map<String, Object> scopeOverride(Principal p, String scope, LocalDate date, String ccy, String window, Double conf, Double esConf) {
        String currency = VarCurrencies.normalise(ccy);
        Map<String, Object> h = engine.headline(p, scope, date, currency, (String) null);
        EngineScopeBook book = engine.index(p, date, currency);
        ScopeResolver.Resolution res = engine.resolve(p, book, scope, date);
        int of = engine.dateWindow();
        Labels days = labels(p, date, null, 0, null, null);
        int full = days.scenario().size();
        int w = full;
        Map<String, Object> o = new LinkedHashMap<>();
        if (window != null && !window.equals("all")) {
            int n = Integer.parseInt(window);
            if (n < full) {
                w = n;
            } else {
                o.put("warning", "window " + n + " is more than the " + full + " scenarios loaded: all of them used");
            }
        }
        double c = conf == null ? svc.props().confidence() : conf;
        double ec = esConf == null ? svc.props().esConfidence() : esConf;
        Map<String, Object> params = VarEnginePath.params(w == full ? of : w, currency);
        params.put("rows", VarEnginePath.ordinals(res.set()));
        params.put("node", res.node() == null ? "" : res.node());
        params.put("stressed", false);
        params.put("horizon", "1d");
        params.put("lens-confidence", c);
        params.put("lens-es-confidence", ec);
        Map<String, Object> r = scopeVar(p, res, date, params);
        double var = VarEnginePath.num(r.get("VAR"));
        double es = VarEnginePath.num(r.get("ES"));
        o.put("window", w);
        o.put("of", full);
        o.put("from", days.scenario().get(full - w));
        o.put("to", days.scenario().get(full - 1));
        o.put("confidence", c);
        o.put("esConfidence", ec);
        o.put("official", false);
        o.put("note", "asked for this answer: the VaR and ES of the newest " + w + " of " + full + " scenarios at " + Math.round(c * 1000) / 10.0
                + "% (ES " + Math.round(ec * 1000) / 10.0 + "%); never official; the rest of the answer is the date's");
        Map<String, Object> out = new LinkedHashMap<>(h);
        out.put("var", VarViews.round(var));
        out.put("es", VarViews.round(es));
        out.put("varExact", var);
        out.put("esExact", es);
        out.put("scenarios", VarEnginePath.doubles(r.get("PNL")).length);
        out.put("confidence", c);
        out.put("esConfidence", ec);
        out.put("override", o);
        return out;
    }

    /**
     * A scope's normal fit from the engine's {@code scope-pvar} (i9a V8): the figures as {@code ParametricVar.Figures}, the rank and the
     * scenario set, as {@code node-pvar} gives a node's (the engine applies {@code pvar-horizon-rule} at 10 days). {@code lens} null: the
     * offered one.
     */
    VarEnginePath.Parametric scopeParametric(Principal p, String scope, LocalDate date, String ccy, VarLens lens,
            com.ash.drishti.banking.compute.var.ParametricVar.Settings settings) {
        VarLens l = lens == null ? svc.props().defaultLens() : lens;
        String currency = currencyOf(ccy, l);
        EngineScopeBook book = engine.index(p, date, currency);
        ScopeResolver.Resolution res = engine.resolve(p, book, scope, date);
        EngineAnswer a = engine.ask(p, List.of("scope-pvar"), scopeParams(res, currency, plainLens(lens, svc) ? null : l),
                Map.of("date", date.toString()));
        List<Map<String, Object>> rs = VarEnginePath.rows(a, "scope-pvar");
        if (rs.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + VarEnginePath.ENGINE + " answered no parametric fit for "
                    + res.canonical() + " on " + date + VarEnginePath.missing(a));
        }
        Map<String, Object> r = rs.get(0);
        double z = VarEnginePath.num(r.get("Z"));
        double sigma = VarEnginePath.num(r.get("SIGMA"));
        var fit = new com.ash.drishti.banking.compute.var.ParametricVar.Fit(((Number) r.get("SCENARIOS")).intValue(), VarEnginePath.num(r.get("MU")),
                sigma, VarEnginePath.num(r.get("SKEW")), VarEnginePath.num(r.get("EXCESS_KURTOSIS")), new double[0], settings);
        var f = new com.ash.drishti.banking.compute.var.ParametricVar.Figures(fit, l.confidence(), l.esConfidence(), z,
                VarEnginePath.num(r.get("Z_ES")), VarEnginePath.num(r.get("ES_FACTOR")), VarEnginePath.num(r.get("PVAR")),
                VarEnginePath.num(r.get("PES")), z * sigma, ((Number) r.get("BEYOND")).intValue());
        return new VarEnginePath.Parametric(f, ((Number) r.get("K")).intValue(), String.valueOf(r.get("SCENARIO_SET")),
                r.get("LAST_DAY") == null ? null : String.valueOf(r.get("LAST_DAY")));
    }

    /**
     * A scope's P&amp;L path through a lens (i9a V1; the 10-day horizon, the stress set, an offered confidence), shaped as the in-tree
     * {@code VarViews.path}: the engine's {@code scope-path} on the lens's vector (a 10-day window is labelled with its last day and
     * names its first, {@code windowFrom}), the ranked table a page at a time. Each row's worst part ({@code from}) is not listed
     * through a lens.
     */
    Map<String, Object> path(Principal p, String scope, LocalDate date, int page, int size, String ccy, VarLens lens, Note note) {
        return path(p, scope, date, page, size, ccy, lens, note, Map.of());
    }

    /** The same with more engine params ({@code extra}: the matured-items switch's). */
    private Map<String, Object> path(Principal p, String scope, LocalDate date, int page, int size, String ccy, VarLens lens, Note note,
            Map<String, Object> extra) {
        long t0 = System.nanoTime();
        String currency = currencyOf(ccy, lens);
        EngineScopeBook book = engine.index(p, date, currency);
        ScopeResolver.Resolution res = engine.resolve(p, book, scope, date);
        Map<String, Object> params = scopeParams(res, currency, lens);
        params.putAll(extra);
        params.put("bins", svc.props().histogramBins());
        EngineAnswer a = engine.ask(p, List.of("scope-path"), params, Map.of("date", date.toString()));
        List<Map<String, Object>> rs = VarEnginePath.rows(a, "scope-path");
        if (rs.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + VarEnginePath.ENGINE + " answered no path for " + res.canonical()
                    + " on " + date + VarEnginePath.missing(a));
        }
        Map<String, Object> x = rs.get(0);
        double[] v = VarEnginePath.doubles(x.get("PNL"));
        int[] order = VarEnginePath.ints(x.get("ORDER"));
        int[] from = x.get("WINDOW_FROM") == null ? null : VarEnginePath.ints(x.get("WINDOW_FROM"));
        int[] to = x.get("WINDOW_TO") == null ? null : VarEnginePath.ints(x.get("WINDOW_TO"));
        Labels labels = labels(p, date, lens, v.length, from == null || to == null ? null : from, from == null || to == null ? null : to);
        List<String> dates = labels.label();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("canonical", res.canonical());
        out.put("currency", currency);
        out.put("intraday", null);
        out.put("var", VarViews.round(VarEnginePath.num(x.get("VAR"))));
        out.put("es", VarViews.round(VarEnginePath.num(x.get("ES"))));
        out.put("varExact", VarEnginePath.num(x.get("VAR")));
        out.put("esExact", VarEnginePath.num(x.get("ES")));
        out.put("k", ((Number) x.get("K")).intValue());
        out.put("esCount", ((Number) x.get("ES_COUNT")).intValue());
        out.put("lens", note.of(labels.scenario().size(), lens.method() == VarLens.Method.SUM ? v.length : null));
        double[] edges = VarEnginePath.doubles(x.get("EDGES"));
        long[] e = new long[edges.length];
        for (int i = 0; i < e.length; i++) {
            e[i] = VarViews.round(edges[i]);
        }
        Map<String, Object> hist = new LinkedHashMap<>();
        hist.put("edges", e);
        hist.put("counts", VarEnginePath.ints(x.get("COUNTS")));
        out.put("histogram", hist);
        out.put("edgesExact", edges);
        List<Map<String, Object>> worst = new ArrayList<>();
        for (int k = 0; k < Math.min(25, order.length); k++) {
            worst.add(row(dates, labels.from(), order[k], k + 1, v[order[k]]));
        }
        out.put("worst", worst);
        long[] series = new long[v.length];
        for (int j = 0; j < v.length; j++) {
            series[j] = Math.round(v[j]);
        }
        out.put("series", series);
        out.put("dates", List.of(dates.get(0), dates.get(dates.size() - 1)));
        out.put("scenarioDates", dates);
        int sz = size <= 0 ? svc.props().pathPage() : Math.min(size, Math.max(509, order.length));
        int first = Math.max(0, page) * sz;
        List<Map<String, Object>> table = new ArrayList<>();
        List<Object[]> parts = List.of();                                // the part that lost most on each scenario, through the lens's vectors
        if (res.node() != null || res.position() < 0 && res.trade() < 0) {
            List<String> kids = res.node() == null ? List.of() : book.children.getOrDefault(res.node(), List.of());
            try {
                VarEngineHeadline.HostPositions positions = res.node() != null && kids.isEmpty() || res.node() == null && res.position() < 0 && res.trade() < 0
                        ? engine.hostPositions(p, svc, book, res, date, currency, true) : null;
                parts = engine.pathParts(p, svc, book, res, kids, positions, date, currency, engine.dateWindow(), lens);
            } catch (DrishtiException ex) {
                if (ex.errorCode() != ErrorCode.BAD_REQUEST) {
                    throw ex;
                }
            }
        }
        for (int k = first; k < Math.min(order.length, first + sz); k++) {
            Map<String, Object> r = row(dates, labels.from(), order[k], k + 1, v[order[k]]);
            Object[] worstPart = null;
            for (Object[] pt : parts) {
                if (((double[]) pt[2]).length == v.length && (worstPart == null || ((double[]) pt[2])[order[k]] < ((double[]) worstPart[2])[order[k]])) {
                    worstPart = pt;
                }
            }
            if (worstPart != null) {
                if (worstPart[3] != null) {
                    r.put("fromCurrency", worstPart[3]);
                }
                r.put("from", worstPart[0]);
                r.put("fromScope", worstPart[1]);
                r.put("fromPnl", VarViews.round(((double[]) worstPart[2])[order[k]]));
            }
            table.add(r);
        }
        out.put("page", Math.max(0, page));
        out.put("pageSize", sz);
        out.put("total", order.length);
        out.put("rows", table);
        out.put("computeMs", (System.nanoTime() - t0) / 1_000_000);
        out.put("path", "engine");
        return out;
    }

    private static Map<String, Object> row(List<String> dates, List<String> from, int j, int rank, double pnl) {
        Map<String, Object> m = VarEnginePath.scenarioRow(dates, j, rank, pnl);
        if (from != null) {
            m.put("windowFrom", from.get(j));
        }
        return m;
    }

    /**
     * A headline with the matured-items switch on (i9a V3): {@code h}, the official answer (its own request), and its {@code matured}
     * block: the scope's VaR and ES with its matured records added (the engine's {@code scope-var} with {@code matured}), the label, the
     * official figure beside. {@code lens} null: the offered one.
     */
    Map<String, Object> headlineMatured(Principal p, Map<String, Object> h, String scope, LocalDate date, VarLens lens) {
        String currency = (String) h.get("currency");
        EngineScopeBook book = engine.index(p, date, currency);
        ScopeResolver.Resolution res = engine.resolve(p, book, scope, date);
        VarEngineMatured.Measured m = matured.measure(p, res.canonical(), res.node(), VarEnginePath.ordinals(res.set()), lens, date, currency);
        Map<String, Object> out = new LinkedHashMap<>(h);
        out.put("matured", VarEngineMatured.block(m.sw(), m.var(), m.es(), ((Number) h.get("var")).longValue(), ((Number) h.get("es")).longValue()));
        return out;
    }

    /**
     * A scope's P&amp;L path with the matured-items switch on (i9a V3), shaped as the in-tree {@code VarViews.path}: the engine's
     * {@code scope-path} with {@code matured} (the vector the scope's matured records are added to, the lens after), and the
     * {@code matured} block after {@code canonical}; {@code official} is the path without them (its own request), the answer when none
     * are added. {@code lens} null: the offered one.
     */
    Map<String, Object> pathMatured(Principal p, Map<String, Object> official, String scope, LocalDate date, int page, int size, String ccy,
            VarLens lens, Note note) {
        VarLens l = lens == null ? svc.props().defaultLens() : lens;
        String currency = currencyOf(ccy, l);
        EngineScopeBook book = engine.index(p, date, currency);
        ScopeResolver.Resolution res = engine.resolve(p, book, scope, date);
        VarEngineMatured.Switch sw = matured.of(p, res.canonical(), res.node(), lens, date, currency);
        Map<String, Object> answer = official;
        double var = Double.NaN;
        double es = Double.NaN;
        if (sw.added()) {
            try {
                answer = path(p, scope, date, page, size, ccy, l, note, sw.params());
                var = ((Number) answer.get("varExact")).doubleValue();
                es = ((Number) answer.get("esExact")).doubleValue();
            } catch (DrishtiException e) {
                if (e.errorCode() != ErrorCode.ENGINE_BLOCKED) {
                    throw e;
                }
                sw = new VarEngineMatured.Switch(new VarService.MaturedOf(0, 0, List.of(), sw.found().grain(), e.getMessage()), null, e.getMessage());
            }
        }
        Map<String, Object> block = VarEngineMatured.block(sw, var, es, ((Number) official.get("var")).longValue(),
                ((Number) official.get("es")).longValue());
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : answer.entrySet()) {
            out.put(e.getKey(), e.getValue());
            if (e.getKey().equals("canonical")) {
                out.put("matured", block);
            }
        }
        return out;
    }

    /**
     * The parts of a request: the host's labels, each part's rows in the engine's index, a node's id when the part is one; {@code trades}
     * non-null when the parts are trades cut to {@code max-parts} (the engine lists the largest: {@code part-by: trade}, {@code top}).
     */
    private record Plan(List<VarViews.Part> parts, List<List<Integer>> rows, List<String> nodes, boolean cut, TradeCut trades) {
        Plan(List<VarViews.Part> parts, List<List<Integer>> rows, List<String> nodes, boolean cut) {
            this(parts, rows, nodes, cut, null);
        }
    }

    /**
     * The trades of a scope holding more than {@code max-parts}, as the in-tree route lists them: the host labels the largest by gross size
     * (its own rule, the engine's {@code top} rule) and the engine measures them, listing its {@code top} largest and the REST row with the
     * totals over every trade. A trade the engine lists that the host did not keep (a tie at the cut ranked otherwise in the engine's book) is
     * labelled when it comes, so a row is never lost; the parts stay at about {@code max-parts}, never every trade of the scope.
     */
    static final class TradeCut {
        private final List<VarViews.Part> parts;
        private final List<List<Integer>> rows;
        private final java.util.function.IntFunction<VarViews.Part> label;
        private final Map<Integer, Integer> at = new java.util.HashMap<>();

        /** {@code parts} and {@code rows} (each one engine row) are the plan's own lists, added to in place; {@code label} labels an engine row. */
        TradeCut(List<VarViews.Part> parts, List<List<Integer>> rows, java.util.function.IntFunction<VarViews.Part> label) {
            this.parts = parts;
            this.rows = rows;
            this.label = label;
            for (int i = 0; i < rows.size(); i++) {
                at.put(rows.get(i).get(0), i);
            }
        }

        /** The plan's index of the part of an engine row ({@code TRADE} of {@code scope-contributions}), labelled and added when not kept. */
        int at(int engineRow) {
            Integer i = at.get(engineRow);
            if (i != null) {
                return i;
            }
            parts.add(label.apply(engineRow));
            rows.add(List.of(engineRow));
            at.put(engineRow, parts.size() - 1);
            return parts.size() - 1;
        }
    }

    /** The rows of one position of the engine's index inside the scope. */
    private static List<Integer> ownRows(EngineScopeBook book, ScopeResolver.Resolution res, String position) {
        List<Integer> own = new ArrayList<>();
        int e = book.positionIndexAnyCase(position);
        if (e >= 0) {
            book.forEachPositionRun(e, (from, to) -> {
                for (int o = from; o < to; o++) {
                    if (res.set().contains(o)) {
                        own.add(o);
                    }
                }
            });
        }
        return own;
    }

    private Plan plan(Principal p, EngineScopeBook book, ScopeResolver.Resolution res, LocalDate date, String currency, String by) {
        String mode = by == null || by.isBlank() ? "child" : by.trim().toLowerCase(java.util.Locale.ROOT);
        boolean child = mode.equals("child");                            // the default parts: an expression's are its terms; by=position lists positions
        String column = VarAttributeGroups.column(by);
        if (column != null || mode.equals("desk") || mode.equals("book")) {
            return groups(p, book, res, date, currency, column, mode);
        }
        List<String> kids = res.node() == null ? List.of() : book.children.getOrDefault(res.node(), List.of());
        if (mode.equals("node") && kids.isEmpty()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "by=node lists a node's child nodes; " + res.canonical()
                    + (res.node() == null ? " is not a node" : " has none") + ": use by=position or trade");
        }
        if (mode.equals("child")) {
            mode = res.node() != null ? (kids.isEmpty() ? "position" : "node") : res.position() >= 0 ? "trade" : res.trade() >= 0 ? "" : "position";
        }
        if (mode.isEmpty()) {
            return new Plan(List.of(), List.of(), null, false);
        }
        List<VarViews.Part> parts = new ArrayList<>();
        List<List<Integer>> rows = new ArrayList<>();
        switch (mode) {
            case "node" -> {
                com.ash.drishti.banking.compute.var.Cells.Names names = svc.loader().names(date, svc.hierarchies());
                List<String> ids = new ArrayList<>();
                for (String c : kids) {
                    List<Integer> own = VarEnginePath.ordinals(book.members(c).and(res.set()));
                    if (own.isEmpty()) {
                        continue;
                    }
                    Map<String, Object> attrs = new LinkedHashMap<>();
                    attrs.put("level", book.levels.get(c));
                    parts.add(new VarViews.Part(c, "NODE:" + c, VarEnginePath.nodeName(book, names, c), book.levels.get(c), null, Double.NaN, attrs));
                    rows.add(own);
                    ids.add(c);
                }
                return new Plan(parts, rows, ids, false);
            }
            case "part", "position" -> {
                VarEngineHeadline.HostPositions hp = engine.hostPositions(p, svc, book, res, date, currency, false, child || mode.equals("part"));
                return new Plan(hp.parts(), hp.rows(), null, hp.parts().size() > svc.props().maxParts() && mode.equals("position"));
            }
            case "trade" -> {
                VarService.Scoped s = VarEngineHeadline.hostScoped(svc, p, VarEngineHeadline.partScope(res), date, currency);
                if (!s.view().seesPositions(s.set())) {
                    throw new DrishtiException(ErrorCode.FORBIDDEN, "your role sees this scope in aggregate only: no positions or trades");
                }
                VarBook b = s.date().book();
                VarViews.Sizer z = new VarViews.Sizer(b);
                List<Integer> os = new ArrayList<>();
                s.set().forEach(os::add);
                for (int o : VarViews.largest(os, svc.props().maxParts(), z::trade)) {   // more than max-parts: the largest, as in-tree
                    VarViews.Part pt = tradePart(p, b, book, res, date, o);
                    parts.add(pt);
                    rows.add(List.of(book.tradeOrdinalAnyCase(pt.key())));
                }
                if (os.size() <= svc.props().maxParts()) {
                    return new Plan(parts, rows, null, false);
                }
                TradeCut cut = new TradeCut(parts, rows, e -> {          // the engine's top and REST row: the totals over every trade
                    int o = b.tradeOrdinalAnyCase(book.tradeId(e));
                    if (o < 0) {
                        throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEnginePath.ENGINE + " listed a trade of "
                                + res.canonical() + " the host does not hold on " + date);
                    }
                    return tradePart(p, b, book, res, date, o);
                });
                return new Plan(parts, rows, null, true, cut);
            }
            default -> throw new DrishtiException(ErrorCode.BAD_REQUEST, "by is child, node, part, position or trade, not " + by);
        }
    }

    /** A trade part of the scope labelled by the host (its attributes masked for the caller), its row in the engine's index checked. */
    private VarViews.Part tradePart(Principal p, VarBook b, EngineScopeBook book, ScopeResolver.Resolution res, LocalDate date, int o) {
        VarViews.Part pt = VarViews.trade(b, o, false);
        int e = book.tradeOrdinalAnyCase(pt.key());
        if (e < 0 || !res.set().contains(e)) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEnginePath.ENGINE + " has no trade " + pt.key()
                    + " in " + res.canonical() + " on " + date);
        }
        Map<String, Object> attrs = new LinkedHashMap<>(pt.attrs());
        attrs.replaceAll((k, v) -> v != null && svc.access().masked(p, k) ? com.ash.drishti.api.DataNode.MASK : v);
        return new VarViews.Part(pt.key(), pt.scope(), pt.label(), pt.kind(), null, pt.size(), attrs);
    }

    /** The trade columns the engine's book keeps, as it lists them for a refusal in words. */
    private static final String BOOK_COLUMNS = "DESK, TT_BOOK, a hierarchy's level column, any column of the book's trades";

    /**
     * The parts of a scope by desk, book or a trade column's values ({@code attribute:<COLUMN>}): each row of the scope put in the
     * group of its value, as {@code VarViews.listed} and {@link VarAttributeGroups} do in-tree. The values are the engine's
     * {@code scope-row-values} (the book's columns); a column the book does not keep is the trade valuations' (joined here by
     * {@code TRADE_ID}). Every row is in a group, never cut: the groups partition the scope.
     */
    private Plan groups(Principal p, EngineScopeBook book, ScopeResolver.Resolution res, LocalDate date, String currency, String column,
            String mode) {
        String col = column != null ? column : mode.equals("desk") ? "DESK" : "TT_BOOK";
        List<Integer> all = VarEnginePath.ordinals(res.set());
        Map<Integer, String> values = rowValues(p, date, currency, col, all, column != null);
        Map<String, String> joined = values == null ? attributes.valued(column, date, BOOK_COLUMNS) : null;
        boolean off = !attributes.tradeSourcesOff().isEmpty();
        Map<String, List<Integer>> groups = column != null ? new java.util.TreeMap<>() : new LinkedHashMap<>();
        for (int o : all) {
            String v = values != null ? values.get(o) : joined.get(book.tradeId(o));
            groups.computeIfAbsent(v == null ? column != null ? "" : "null" : v.isBlank() && column != null ? "" : v, k -> new ArrayList<>()).add(o);
        }
        if (groups.size() > VarAttributeGroups.MAX_GROUPS) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, col + " has " + groups.size() + " values in " + res.canonical() + ", more than "
                    + VarAttributeGroups.MAX_GROUPS + ": VaR by a column of so many values is VaR by trade (by=trade)");
        }
        List<VarViews.Part> parts = new ArrayList<>(groups.size());
        List<List<Integer>> rows = new ArrayList<>(groups.size());
        groups.forEach((k, g) -> {
            if (column != null) {
                parts.add(VarAttributeGroups.group(column, k, g.size(), off));
            } else {
                String node = "MGMT~" + k;
                com.ash.drishti.compute.vector.OrdinalSet members = book.members(node);
                boolean whole = members != null && sameRows(members, g);
                parts.add(new VarViews.Part(k, whole ? "NODE:" + node : mode.equals("desk") ? "DESK:" + k : "BOOK:" + k, k, mode, null, Double.NaN,
                        Map.of()));
            }
            rows.add(g);
        });
        return new Plan(parts, rows, null, false);
    }

    private static boolean sameRows(com.ash.drishti.compute.vector.OrdinalSet members, List<Integer> group) {
        return members.size() == group.size() && group.stream().allMatch(members::contains);
    }

    /**
     * The rows' values of one trade column from the engine's {@code scope-row-values} (a null value is left out); null when the book does
     * not keep the column and {@code mayBeValuation} (the trade valuations' column is joined by the caller).
     */
    private Map<Integer, String> rowValues(Principal p, LocalDate date, String currency, String col, List<Integer> rows, boolean mayBeValuation) {
        Map<String, Object> params = VarEnginePath.params(engine.dateWindow(), currency);
        params.put("rows", rows);
        params.put("columns", col);
        EngineAnswer a;
        try {
            a = engine.ask(p, List.of("scope-row-values"), params, Map.of("date", date.toString()));
        } catch (DrishtiException e) {
            if (mayBeValuation && e.errorCode() == ErrorCode.ENGINE_BLOCKED && engine.running()
                    && String.valueOf(e.getMessage()).contains("is not a column of the book's trades")) {   // only the book's own word: any other refusal is the answer
                return null;                                            // the book does not keep it: the valuations may
            }
            throw e;
        }
        Map<Integer, String> out = new java.util.HashMap<>();
        for (Map<String, Object> r : VarEnginePath.rows(a, "scope-row-values")) {
            if (r.get("TEXT") != null) {
                out.put(((Number) r.get("ORDINAL")).intValue(), String.valueOf(r.get("TEXT")));
            }
        }
        return out;
    }

    /**
     * A scope's parts measured through a lens by the engine's {@code scope-contributions} (i9a V1, V5, V6, V7), shaped as the in-tree
     * {@code VarViews.contributions}: child nodes, a leaf's or an ad-hoc scope's positions, the terms of an expression or trades
     * ({@code by}); {@code scenario} (a date of the lens's vector: a 10-day window by its last day) adds each part's P&amp;L there
     * ({@code scenarioPnl}, the rows ordered by it) and the set's ({@code scenarioPnl}, {@code scenarioRank}); more positions or trades than
     * {@code max-parts} list the engine's {@code top} largest and the totals of all of them (the REST row); {@code par} non-null adds the
     * parametric columns from {@code scope-pcomponents}, the totals and, with {@code matrix}, the matrix from {@code scope-pmatrix}.
     * By desk, book or attribute:&lt;COLUMN&gt; groups the scope's rows by the value of a trade column (the engine's {@code scope-row-values},
     * else the trade valuations' column joined by {@code TRADE_ID}), every row in a group.
     */
    Map<String, Object> contributions(Principal p, String scope, LocalDate date, String by, String scenario, String ccy, VarLens lens,
            Note note, VarParametric par, boolean matrix) {
        long t0 = System.nanoTime();
        VarLens l = lens == null ? svc.props().defaultLens() : lens;
        String currency = currencyOf(ccy, l);
        EngineScopeBook book = engine.index(p, date, currency);
        ScopeResolver.Resolution res = engine.resolve(p, book, scope, date);
        String column = VarAttributeGroups.column(by);
        VarLens through = plainLens(lens, svc) ? null : l;
        if (column != null && attributes.masked(p, column)) {           // masked for the caller: the scope's figures, no groups, said so
            Map<String, Object> sv = scopeVar(p, res, date, scopeParams(res, currency, through));
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("canonical", res.canonical());
            m.put("currency", currency);
            m.put("by", VarAttributeGroups.KIND);
            m.put("attribute", column);
            m.put("masked", true);
            m.put("var", VarViews.round(VarEnginePath.num(sv.get("VAR"))));
            m.put("es", VarViews.round(VarEnginePath.num(sv.get("ES"))));
            m.put("truncated", false);
            m.put("total", 0);
            m.put("shown", 0);
            m.put("rows", List.of());
            m.put("note", column + " is masked for your role: VaR by " + column + " needs a role that sees it");
            return m;
        }
        Plan plan = plan(p, book, res, date, currency, by);
        Map<String, Object> params = scopeParams(res, currency, through);
        int max = svc.props().maxParts();
        Map<Integer, Integer> byPosition = new LinkedHashMap<>();
        boolean cutTrades = plan.trades() != null;                       // more trades than max-parts: the engine's top and REST row
        boolean cutPositions = !cutTrades && plan.cut() && plan.parts().size() > 0 && plan.parts().get(0).kind().equals("position");
        if (cutPositions) {
            params.put("part-by", "position");
            params.put("top", max);
            for (int i = 0; i < plan.parts().size(); i++) {
                byPosition.put(book.positionIndexAnyCase(plan.parts().get(i).key()), i);
            }
        } else if (cutTrades) {
            params.put("part-by", "trade");
            params.put("top", max);
        } else if (!plan.parts().isEmpty()) {
            params.put("parts", flat(plan.rows()));
            if (plan.nodes() != null) {
                params.put("part-nodes", String.join(",", plan.nodes()));
            }
        }
        List<String> outputs = new ArrayList<>(List.of("scope-var"));
        if (!plan.parts().isEmpty()) {
            outputs.add("scope-contributions");
        }
        if (scenario != null && !scenario.isBlank()) {
            outputs.add("scope-path");
            try {
                params.put("scenario-day", LocalDate.parse(scenario.trim()).toString());
            } catch (java.time.format.DateTimeParseException e) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "scenario is a date (YYYY-MM-DD), not " + scenario);
            }
        }
        EngineAnswer a = engine.ask(p, outputs, params, Map.of("date", date.toString()));
        List<Map<String, Object>> sv = VarEnginePath.rows(a, "scope-var");
        if (sv.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + VarEnginePath.ENGINE + " answered no VaR for " + res.canonical()
                    + " on " + date + VarEnginePath.missing(a));
        }
        double var = VarEnginePath.num(sv.get(0).get("VAR"));
        double es = VarEnginePath.num(sv.get(0).get("ES"));
        List<Map<String, Object>> contributions = plan.parts().isEmpty() ? List.of() : VarEnginePath.rows(a, "scope-contributions");
        List<VarViews.Part> shown = new ArrayList<>();
        List<Map<String, Object>> engineRows = new ArrayList<>();
        double standalone = 0;
        double comp = 0;
        Map<String, Object> rest = null;
        for (Map<String, Object> c : contributions) {
            int part = ((Number) c.get("PART")).intValue();
            if (part < 0) {
                rest = c;
                continue;
            }
            Integer at = cutPositions ? byPosition.get(((Number) c.get("POSITION")).intValue())
                    : cutTrades ? (Integer) plan.trades().at(((Number) c.get("TRADE")).intValue()) : part;
            if (at == null) {
                throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEnginePath.ENGINE + " listed a position of "
                        + res.canonical() + " the host does not hold on " + date);
            }
            shown.add(plan.parts().get(at));
            engineRows.add(c);
        }
        String scopeLabel = res.node() != null ? engine.nodeName(p, date, currency, res.node()) : res.canonical();
        VarEnginePath.Parametric px = par == null || plan.parts().isEmpty() ? null
                : scopeParametric(p, scope, date, currency, lens, par.props().settings());
        Map<Integer, Map<String, Object>> pcomps = px == null ? Map.of() : parametricComponents(p, date, currency, res, through, shown, plan);
        List<Map<String, Object>> rows = new ArrayList<>();
        double pComp = 0;
        double pAlone = 0;
        for (int i = 0; i < shown.size(); i++) {
            VarViews.Part pt = shown.get(i);
            Map<String, Object> c = engineRows.get(i);
            Map<String, Object> m = new LinkedHashMap<>();
            if (px != null) {
                var pc = component(pcomps.get(i));
                m.putAll(par.row(pc, px.figures(), pt.size(), pt.label(), scopeLabel, rest == null, shown.size()));
                pComp += pc.componentVar();
                pAlone += pc.standaloneVar();
            }
            double alone = pt.attrs().get("alone") instanceof Number n ? n.doubleValue() : VarEnginePath.num(c.get("STANDALONE_VAR"));
            double compVar = VarEnginePath.num(c.get("COMPONENT_VAR"));
            m.put("key", pt.key());
            m.put("scope", pt.scope());
            m.put("label", pt.label());
            m.put("kind", pt.kind());
            m.put("standaloneVar", VarViews.round(alone));
            m.put("standaloneEs", VarViews.round(VarEnginePath.num(c.get("STANDALONE_ES"))));
            m.put("componentVar", VarViews.round(compVar));
            m.put("componentEs", VarViews.round(VarEnginePath.num(c.get("COMPONENT_ES"))));
            m.put("pct", VarEnginePath.num(c.get("PCT")));
            m.put("incrementalVar", VarViews.round(VarEnginePath.num(c.get("INCREMENTAL_VAR"))));
            double marginal = Double.isNaN(pt.size()) || pt.size() == 0 ? Double.NaN : compVar / Math.abs(pt.size()) * 1_000_000;
            m.put("marginalPer1m", Double.isNaN(marginal) ? null : VarViews.round(marginal));
            if (c.get("SCENARIO_PNL") != null) {
                m.put("scenarioPnl", VarViews.round(VarEnginePath.num(c.get("SCENARIO_PNL"))));
            }
            pt.attrs().forEach((k, v) -> m.put(k, v != null && svc.access().masked(p, k) ? com.ash.drishti.api.DataNode.MASK : v));
            if ("node".equals(pt.kind()) || !pt.attrs().containsKey("level")) {
                m.put("level", pt.attrs().getOrDefault("level", pt.kind()));
            }
            standalone += alone;
            comp += compVar;
            rows.add(m);
        }
        boolean scen = scenario != null && !scenario.isBlank();
        if (scen) {
            rows.sort(java.util.Comparator.comparingDouble(r -> ((Number) r.get("scenarioPnl")).doubleValue()));
        } else {
            rows.sort(java.util.Comparator.comparingDouble(r -> -((Number) r.get("componentVar")).doubleValue()));
        }
        int total = plan.parts().size();
        if (rest != null) {                                              // the rows are the largest max-parts; the sums are over all (2.9.7, B2)
            total = shown.size() + ((Number) rest.get("PARTS")).intValue();
            standalone = VarEnginePath.num(rest.get("SUM_STANDALONE_VAR"));
            comp = VarEnginePath.num(rest.get("SUM_COMPONENT_VAR"));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("canonical", res.canonical());
        out.put("currency", currency);
        out.put("intraday", null);
        out.put("by", plan.parts().isEmpty() ? null : plan.parts().get(0).kind());
        if (column != null) {
            out.put("attribute", column);
            out.put("masked", false);
        }
        out.put("lens", note.of(scenarioCount(p, date, l), l.method() == VarLens.Method.SUM ? entries(sv.get(0)) : null));
        out.put("var", VarViews.round(var));
        out.put("es", VarViews.round(es));
        out.put("varExact", var);
        out.put("esExact", es);
        out.put("sumStandalone", VarViews.round(standalone));
        out.put("sumComponent", VarViews.round(comp));
        out.put("diversification", VarViews.round(standalone - var));
        out.put("truncated", rest != null);
        out.put("total", total);
        out.put("shown", rows.size());
        if (scen) {
            Map<String, Object> path = VarEnginePath.rows(a, "scope-path").get(0);
            double[] v = VarEnginePath.doubles(path.get("PNL"));
            int[] order = VarEnginePath.ints(path.get("ORDER"));
            int[] to = path.get("WINDOW_TO") == null ? null : VarEnginePath.ints(path.get("WINDOW_TO"));
            Labels lb = labels(p, date, l, v.length, null, to);
            int idx = lb.label().indexOf(scenario.trim());
            if (idx < 0) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, scenario + " is not a scenario date of the set"
                        + (l.method() == VarLens.Method.SUM ? " that ends a 10-day window" : ""));
            }
            int rank = -1;
            for (int i = 0; i < order.length && rank < 0; i++) {
                rank = order[i] == idx ? i + 1 : -1;
            }
            out.put("scenario", scenario.trim());
            out.put("scenarioPnl", VarViews.round(v[idx]));
            out.put("scenarioRank", rank);
        }
        out.put("rows", rows);
        if (px != null) {
            Map<String, Object> totals = par.totals(px.figures(), pComp, pAlone, rest == null);
            if (matrix) {
                totals.put("matrix", matrix(p, date, currency, par, plan, through, px));
            }
            out.put("parametric", totals);
        }
        out.put("computeMs", (System.nanoTime() - t0) / 1_000_000);
        out.put("path", "engine");
        return out;
    }

    private static List<Integer> flat(List<List<Integer>> rows) {
        List<Integer> all = new ArrayList<>();
        for (List<Integer> r : rows) {
            all.addAll(r);
            all.add(-1);
        }
        return all;
    }

    private int scenarioCount(Principal p, LocalDate date, VarLens l) {
        return labels(p, date, l, 0, null, null).scenario().size();
    }

    private static int entries(Map<String, Object> scopeVar) {
        return VarEnginePath.doubles(scopeVar.get("PNL")).length;
    }

    private static com.ash.drishti.banking.compute.var.ParametricVar.Component component(Map<String, Object> r) {
        if (r == null) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEnginePath.ENGINE + " measured no parametric component of a part");
        }
        return new com.ash.drishti.banking.compute.var.ParametricVar.Component(VarEnginePath.num(r.get("MU")), VarEnginePath.num(r.get("SIGMA")),
                VarEnginePath.num(r.get("COV")), VarEnginePath.num(r.get("RHO")), VarEnginePath.num(r.get("COMPONENT_PVAR")),
                VarEnginePath.num(r.get("COMPONENT_PES")), VarEnginePath.num(r.get("STANDALONE_PVAR")), VarEnginePath.num(r.get("INCREMENTAL_PVAR")));
    }

    /** The parts' {@code scope-pcomponents} rows by the part's place in {@code shown}: the parts listed whole, else the positions the engine listed. */
    private Map<Integer, Map<String, Object>> parametricComponents(Principal p, LocalDate date, String currency, ScopeResolver.Resolution res,
            VarLens through, List<VarViews.Part> shown, Plan plan) {
        Map<String, Object> params = scopeParams(res, currency, through);
        List<List<Integer>> rows = new ArrayList<>();
        List<String> nodes = new ArrayList<>();
        for (VarViews.Part pt : shown) {
            int at = plan.parts().indexOf(pt);
            rows.add(plan.rows().get(at));
            if (plan.nodes() != null) {
                nodes.add(plan.nodes().get(at));
            }
        }
        params.put("parts", flat(rows));
        if (plan.nodes() != null) {
            params.put("part-nodes", String.join(",", nodes));
        }
        Map<Integer, Map<String, Object>> out = new LinkedHashMap<>();
        for (Map<String, Object> r : VarEnginePath.rows(engine.ask(p, List.of("scope-pcomponents"), params, Map.of("date", date.toString())),
                "scope-pcomponents")) {
            out.put(((Number) r.get("PART")).intValue(), r);
        }
        return out;
    }

    /** The parts' covariance and correlation through the lens ({@code scope-pmatrix}), the first {@code matrix-max-parts} of them, shaped by {@link VarParametric}. */
    private Map<String, Object> matrix(Principal p, LocalDate date, String currency, VarParametric par, Plan plan, VarLens through,
            VarEnginePath.Parametric px) {
        if (plan.parts().size() < 2) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "matrix=true needs a scope with parts (it has " + plan.parts().size() + ")");
        }
        int max = par.matrixMaxParts();
        int k = Math.min(max, plan.parts().size());
        Map<String, Object> params = VarEnginePath.params(engine.dateWindow(), currency);
        if (through != null) {
            engine.lensParams(params, through);
        }
        params.put("parts", flat(plan.rows().subList(0, k)));
        if (plan.nodes() != null) {
            params.put("part-nodes", String.join(",", plan.nodes().subList(0, k)));
        }
        EngineAnswer a = engine.ask(p, List.of("scope-pmatrix"), params, Map.of("date", date.toString()));
        double[][][] cm = new double[2][k][k];
        String name = null;
        int n = 0;
        for (Map<String, Object> r : VarEnginePath.rows(a, "scope-pmatrix")) {
            int i = ((Number) r.get("I")).intValue();
            int j = ((Number) r.get("J")).intValue();
            cm[0][i][j] = VarEnginePath.num(r.get("COVARIANCE"));
            cm[1][i][j] = VarEnginePath.num(r.get("CORRELATION"));
            name = String.valueOf(r.get("ENGINE"));
            n++;
        }
        if (n != k * k) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEnginePath.ENGINE + " answered " + n + " cells of the " + k
                    + " x " + k + " matrix" + VarEnginePath.missing(a));
        }
        return par.matrix(plan.parts().stream().map(VarViews.Part::key).toList(), plan.parts().stream().map(VarViews.Part::label).toList(), cm,
                plan.parts().size() > max, px.figures().fit().sigma(), name);
    }
}
