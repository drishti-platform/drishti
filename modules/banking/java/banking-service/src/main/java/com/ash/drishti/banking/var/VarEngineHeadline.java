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
import com.ash.drishti.banking.compute.var.ScopeExpr;
import com.ash.drishti.banking.compute.var.ScopeResolver;
import com.ash.drishti.compute.vector.OrdinalSet;
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.kernel.api.services.EngineAnswer;
import com.ash.drishti.kernel.api.services.EngineTable;
import com.ash.drishti.kernel.api.services.Engines;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;

/** Headlines, path, tree, contributions and the scope parts through the engine. */
abstract class VarEngineHeadline extends VarEngineAsk {

    VarEngineHeadline(ObjectProvider<Engines> engines, Environment env, ObjectProvider<VarService> service,
            ObjectProvider<com.ash.drishti.banking.RiskLimits> limits) {
        super(engines, env, service, limits);
    }

    /**
     * The nodes of the first hierarchy ({@code MGMT} when present) as the tree view's rows are shaped for a consumer: {@code id},
     * {@code level}, {@code parent}, {@code var}, {@code es} (whole units), {@code limit} (whole units or null), {@code limitUse}. The window is the
     * configured {@code var.window}, the currency USD, as the in-tree tree. Read as the person: a node they may not see is not a row.
     */
    public List<Map<String, Object>> nodes(Principal p, LocalDate date) {
        EngineAnswer a = ask(p, List.of("node-var"), windowParams(), Map.of("date", date.toString()));
        List<Map<String, Object>> all = rows(a, "node-var");
        String h = all.stream().anyMatch(r -> "MGMT".equals(r.get("HIERARCHY"))) ? "MGMT"
                : all.isEmpty() ? "" : String.valueOf(all.get(0).get("HIERARCHY"));
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (Map<String, Object> r : all) {
            if (!h.equals(String.valueOf(r.get("HIERARCHY")))) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.get("NODE_ID"));
            m.put("level", r.get("LEVEL"));
            m.put("parent", r.get("PARENT") != null ? r.get("PARENT") : r.get("PARENT_ID"));                    // the node above it (what a Home names as the largest moves beneath a subject)
            m.put("var", VarViews.round(((Number) r.get("VAR")).doubleValue()));
            m.put("es", VarViews.round(((Number) r.get("ES")).doubleValue()));
            m.put("limit", r.get("LIMIT") == null ? null : VarViews.round(((Number) r.get("LIMIT")).doubleValue()));
            m.put("limitUse", r.get("LIMIT_USE"));
            out.add(m);
        }
        return out;
    }

    /** The history route's answer (its {@code backtest} block is the headline's); implemented by the history part of the chain. */
    public abstract Map<String, Object> history(Principal p, String scope, LocalDate date, String ccy,
            java.util.function.IntFunction<Map<String, Object>> lens);

    /** The same through a lens (the 10-day horizon or the stress set replay, no backtest); implemented by the history part of the chain. */
    public abstract Map<String, Object> history(Principal p, String scope, LocalDate date, String ccy,
            com.ash.drishti.banking.compute.var.VarLens through, java.util.function.IntFunction<Map<String, Object>> lens);

    /** The one shaper of the engine path's words (VarEngineShape); null when the VaR service is not configured here. */
    VarEngineShape shaper() {
        VarService svc = service.get();
        return svc == null ? null : new VarEngineShape(svc, limits.get());
    }

    /** The engine's {@code scope-path} row of the rows (its {@code K}, {@code ES_COUNT} and P&amp;L), null when the engine has none. */
    private Map<String, Object> pathRow(Principal p, ScopeResolver.Resolution res, LocalDate date, String currency, int window) {
        VarService svc = service.get();
        Map<String, Object> params = params(window, currency);
        params.put("rows", ordinals(res.set()));
        params.put("node", res.node() == null ? "" : res.node());
        params.put("bins", svc.props().histogramBins());
        List<Map<String, Object>> r = rows(ask(p, List.of("scope-path"), params, Map.of("date", date.toString())), "scope-path");
        return r.isEmpty() ? null : r.get(0);
    }

    /**
     * The scope's path row through a lens or an override ({@code params}: the window, the currency and the lens words of the
     * {@code node-var-horizon} request): the engine's {@code scope-path} reads {@code K} and {@code ES_COUNT} on the lens's vector at the
     * lens's confidences, as the in-tree headline counts them ({@code node-var-horizon} answers the figures only); null when it answers none.
     */
    private Map<String, Object> lensPathRow(Principal p, ScopeResolver.Resolution res, LocalDate date, Map<String, Object> params) {
        Map<String, Object> q = new LinkedHashMap<>(params);
        q.put("rows", ordinals(res.set()));
        q.put("node", res.node() == null ? "" : res.node());
        q.put("bins", service.get().props().histogramBins());
        List<Map<String, Object>> r = rows(ask(p, List.of("scope-path"), q, Map.of("date", date.toString())), "scope-path");
        return r.isEmpty() ? null : r.get(0);
    }

    /** The dates of the window's scenarios, as strings. */
    List<String> scenarioDates(Principal p, LocalDate date, int window) {
        List<String> dates = new ArrayList<>();
        for (Map<String, Object> d : rows(ask(p, List.of("scope-scenarios"), Map.of("window", window), Map.of("date", date.toString())),
                "scope-scenarios")) {
            dates.add(String.valueOf(d.get("DATE")));
        }
        return dates;
    }

    /** The scope's backtest block through the history route (the replay or the official records), null when the engine cannot answer it. */
    Map<String, Object> backtestOf(Principal p, String scope, LocalDate date, String currency, com.ash.drishti.banking.compute.var.VarLens through) {
        try {
            return history(p, scope, date, currency, through, n -> Map.of()).get("backtest") instanceof Map<?, ?> m ? castMap(m) : null;
        } catch (DrishtiException e) {
            if (e.errorCode() == ErrorCode.ENGINE_PREPARING) {
                throw e;        // the engine prepares the history's inputs (a capture just published): the answer is asked again, never sent without it
            }
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> castMap(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    Map<String, Object> windowParams() {
        String w = env.getProperty("drishti.module.banking.var.window", "250").trim();
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("window", w.equalsIgnoreCase("all") ? 0 : Integer.parseInt(w));
        params.put("currency", "USD");
        return params;
    }

    /**
     * A scope's headline through the engine (R2_CUT_PLAN 4c; ENGINE_INTEGRATION_DESIGN 18.1): {@code scope}, {@code asOf}, {@code currency},
     * {@code window}, {@code var}, {@code es} (whole units), {@code varExact}, {@code esExact} (the engine's doubles), {@code trades} (the
     * rows of the scope the caller sees), {@code limit}, {@code limitUse}, {@code path: engine}. Every scope kind (a node, a system or saved
     * basket, a capture, a scope expression, an ad-hoc list) is resolved here, by Drishti's resolver over the engine's index of the date,
     * to a row set; the engine sums the rows and never learns the kind. A node whole is the engine's node figure.
     *
     * <p>The window is the in-tree route's: the date's VaR is on the configured window ({@code drishti.module.banking.var.window}); a
     * {@code window} asked recomputes VaR and ES on the newest N of those scenarios (more than the date's: all of them, with a warning),
     * and the rest of the answer, limit use included, stays the date's (VAR_GUIDE.md section 18.5: a limit is set against the configured
     * VaR, never against a figure asked for comparison).
     */
    public Map<String, Object> headline(Principal p, String scope, LocalDate date, String ccy, String window) {
        if (date == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path needs the business date: give asOf");
        }
        long t0 = System.nanoTime();
        String currency = VarCurrencies.normalise(ccy);   // none named: the installation's reporting currency
        int dateWindow = dateWindow();
        int asked = window == null || window.isBlank() || window.equalsIgnoreCase("all") ? 0 : Integer.parseInt(window.trim());
        int w = dateWindow == 0 ? asked : asked == 0 || asked > dateWindow ? dateWindow : asked;
        String warning = dateWindow > 0 && asked > dateWindow ? "window " + asked + " is more than the " + dateWindow
                + " scenarios of the date: all of them used" : null;
        String s = scope == null ? "" : scope.trim();
        Figures f;
        Figures official;
        String resolvedNode = null;
        if (s.regionMatches(true, 0, "NODE:", 0, 5) && s.indexOf(' ') < 0) {
            String node = s.substring(5);
            resolvedNode = node;
            f = nodeFigures(p, node, date, currency, w);
            official = w == dateWindow ? f : nodeFigures(p, node, date, currency, dateWindow);
        } else {
            EngineScopeBook book = index(p, date, currency);
            ScopeResolver.Resolution res = resolve(p, book, s, date);
            if (res.node() != null) {
                resolvedNode = res.node();
                f = nodeFigures(p, res.node(), date, currency, w);
                official = w == dateWindow ? f : nodeFigures(p, res.node(), date, currency, dateWindow);
            } else {
                double limit = res.canonical().startsWith("PORT:")              // the index's limits are in the answer's currency
                        ? book.basketLimits.getOrDefault(res.canonical().substring(5), Double.NaN) : Double.NaN;
                f = rowFigures(p, res, date, currency, w, limit);
                official = w == dateWindow ? f : rowFigures(p, res, date, currency, dateWindow, limit);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scope", scope);
        out.put("asOf", date.toString());
        out.put("currency", currency);
        out.put("window", asked == 0 ? "all" : Integer.toString(asked));
        out.put("node", resolvedNode);                                  // the node the scope is whole (its figures are the node's)
        out.put("var", VarViews.round(f.var()));
        out.put("es", VarViews.round(f.es()));
        out.put("varExact", f.var());
        out.put("esExact", f.es());
        out.put("trades", f.members());
        out.put("limit", Double.isNaN(official.limit()) ? null : VarViews.round(official.limit()));
        out.put("limitUse", Double.isNaN(official.limit()) || official.limit() == 0 ? null : official.var() / official.limit());
        if (resolvedNode != null) {                                     // the parts (child nodes): standalone sum and diversification
            EngineScopeBook book = index(p, date, currency);
            VarService svc = service.get();
            boolean leaf = book.children.getOrDefault(resolvedNode, List.of()).isEmpty();
            if (!leaf || svc != null) {                                 // a leaf node's parts are its positions, every one (never cut)
                ScopeResolver.Resolution nr = resolve(p, book, "NODE:" + resolvedNode, date);
                Parts parts = leaf ? positionParts(p, svc, book, nr, date, currency, false) : nodeParts(p, book, nr, date, currency);
                double alone = 0;
                for (Map<String, Object> r : parts.rows()) {
                    alone += (Double) r.get("_alone");
                }
                int n = parts.rows().size();
                out.put("children", n);
                out.put("childKind", n == 0 ? null : parts.rows().get(0).get("kind"));
                out.put("sumStandalone", n == 0 ? null : VarViews.round(alone));
                out.put("diversification", n < 2 ? null : VarViews.round(alone - parts.var()));
            }
        }
        VarEngineShape shape = shaper();
        if (shape != null) {                                            // the one shaper: every other key of the in-tree headline
            EngineScopeBook book = index(p, date, currency);
            ScopeResolver.Resolution res = resolve(p, book, s, date);
            com.ash.drishti.banking.compute.var.VarLens lens = service.get().props().defaultLens();
            Map<String, Object> x = pathRow(p, res, date, currency, w);
            List<String> dates = scenarioDates(p, date, w);
            shape.headline(out, new VarEngineShape.Facts(p, s, res, book, date, currency, lens, x == null ? null : ((Number) x.get("K")).intValue(),
                    x == null ? null : ((Number) x.get("ES_COUNT")).intValue(), x == null ? dates.size() : doubles(x.get("PNL")).length, f.var(),
                    official.limit(), dates, backtestOf(p, s, date, currency, null), (System.nanoTime() - t0) / 1_000_000,
                    x == null || !(x.get("HIDDEN") instanceof Number hn) ? 0 : hn.intValue()));
        }
        if (warning != null) {
            out.put("warning", warning);
        }
        out.put("path", "engine");
        return out;
    }

    /**
     * A node's headline recomputed at a confidence outside the offered lists or at another ES confidence ({@code confidence},
     * {@code es-confidence}), on the newest {@code window} scenarios or all of the date's (VAR_GUIDE.md section 18.5), as the in-tree
     * route's override: the date's headline with {@code var}, {@code es} (and their exact doubles), {@code scenarios}, {@code confidence},
     * {@code esConfidence} replaced by the engine's {@code node-var-horizon} at {@code lens-confidence}/{@code lens-es-confidence}, and the
     * {@code override} block (window used, of, from, to, the confidences, never official). A scope that is not a node whole is answered
     * in-tree for now (R2 VaR leftovers).
     */
    public Map<String, Object> override(Principal p, String scope, LocalDate date, String ccy, String window, Double conf, Double esConf) {
        if (date == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path needs the business date: give asOf");
        }
        VarService svc = service.get();
        if (svc == null) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the VaR service is not configured here: the override is answered nowhere");
        }
        Map<String, Object> h = headline(p, scope, date, ccy, (String) null);
        if (!(h.get("node") instanceof String node)) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path answers a confidence outside the offered lists (an override) for a "
                    + "node; " + scope + " is not a node (a scope that is not a node is the scope parts' override)");
        }
        String currency = (String) h.get("currency");
        int of = dateWindow();
        List<LocalDate> days = new ArrayList<>();
        for (Map<String, Object> d : rows(ask(p, List.of("scope-scenarios"), Map.of("window", of), Map.of("date", date.toString())), "scope-scenarios")) {
            days.add(LocalDate.parse(String.valueOf(d.get("DATE"))));
        }
        int full = days.size();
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
        Map<String, Object> params = params(w == full ? of : w, currency);
        params.put("stressed", false);
        params.put("horizon", "1d");
        params.put("lens-confidence", c);
        params.put("lens-es-confidence", ec);
        EngineAnswer a = ask(p, List.of("node-var-horizon"), params, Map.of("date", date.toString()));
        Map<String, Object> r = row(a, "node-var-horizon", "NODE_ID", node);
        if (r == null) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + ENGINE + " answered no VaR at " + c + " for NODE:" + node + " on "
                    + date + missing(a));
        }
        double var = num(r.get("VAR"));
        double es = num(r.get("ES"));
        o.put("window", w);
        o.put("of", full);
        o.put("from", days.get(full - w).toString());
        o.put("to", days.get(full - 1).toString());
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
        out.put("scenarios", ((Number) r.get("SCENARIOS")).intValue());
        // the VaR rank and the ES count of the recomputed figures (in-tree: the measures of the newest window at these confidences)
        Map<String, Object> x = lensPathRow(p, resolve(p, index(p, date, currency), "NODE:" + node, date), date, params);
        out.put("k", x == null ? null : ((Number) x.get("K")).intValue());
        out.put("esCount", x == null ? null : ((Number) x.get("ES_COUNT")).intValue());
        out.put("confidence", c);
        out.put("esConfidence", ec);
        out.put("override", o);
        return out;
    }

    /**
     * A node's headline through a lens other than the offered one ({@code horizon} 10d by the square root of 10 or overlapping sums,
     * {@code set=stressed}), from the engine's {@code node-var-horizon}: {@code var}, {@code es} (and their exact doubles), {@code trades},
     * {@code limit}, and {@code limitUse} only when the limit is set for that lens (a 1-day limit is not compared with a 10-day VaR, a
     * stressed VaR never with a limit), as the in-tree headline. A scope that is not a node whole is answered in-tree for now.
     */
    public Map<String, Object> headline(Principal p, String scope, LocalDate date, String ccy, com.ash.drishti.banking.compute.var.VarLens lens) {
        if (date == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path needs the business date: give asOf");
        }
        long t0 = System.nanoTime();
        VarService svc = service.get();
        String currency = VarCurrencies.normalise(ccy);
        EngineScopeBook book = index(p, date, currency);
        ScopeResolver.Resolution res = resolve(p, book, scope == null ? "" : scope.trim(), date);
        if (res.node() == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "this answers a horizon or the stress set for a node; "
                    + res.canonical() + " is not a node (a scope that is not a node is the scope parts' headline)");
        }
        Map<String, Object> params = params(dateWindow(), currency);
        params.put("stressed", lens.stressed());
        params.put("horizon", lens.tenDay() ? "10d" : "1d");
        params.put("ten-day-method", lens.method() == com.ash.drishti.banking.compute.var.VarLens.Method.SUM ? "sum" : "sqrt10");
        lensConfidences(params, lens);
        EngineAnswer a = ask(p, List.of("node-var-horizon"), params, Map.of("date", date.toString()));
        Map<String, Object> r = row(a, "node-var-horizon", "NODE_ID", res.node());
        if (r == null) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + ENGINE + " answered no " + lens.label() + " VaR for "
                    + res.canonical() + " on " + date + missing(a));
        }
        double var = num(r.get("VAR"));
        double es = num(r.get("ES"));
        double limit = nodeFigures(p, res.node(), date, currency, dateWindow()).limit();   // the node's limit in the answer's currency
        boolean comparable = svc != null && svc.loader().limitBasis(date, res.node()).matches(lens);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scope", scope);
        out.put("asOf", date.toString());
        out.put("currency", currency);
        out.put("node", res.node());
        out.put("var", VarViews.round(var));
        out.put("es", VarViews.round(es));
        out.put("varExact", var);
        out.put("esExact", es);
        out.put("scenarios", ((Number) r.get("SCENARIOS")).intValue());
        out.put("confidence", lens.confidence());
        out.put("esConfidence", lens.esConfidence());
        out.put("horizon", lens.horizon());
        out.put("method", lens.methodName());
        out.put("set", lens.set());
        out.put("trades", res.set().size());
        out.put("limit", Double.isNaN(limit) ? null : VarViews.round(limit));
        out.put("limitComparable", Double.isNaN(limit) ? null : comparable);
        out.put("limitUse", Double.isNaN(limit) || limit == 0 || !comparable ? null : var / limit);
        VarEngineShape shape = shaper();
        if (shape != null) {                                            // the one shaper: every other key of the in-tree headline
            List<String> dates = scenarioDates(p, date, dateWindow());
            Map<String, Object> x = lensPathRow(p, res, date, params);   // the lens's VaR rank and ES count (node-var-horizon has the figures only)
            VarEngineShape.Facts facts = new VarEngineShape.Facts(p, scope == null ? "" : scope.trim(), res, book, date, currency, lens,
                    x == null ? null : ((Number) x.get("K")).intValue(), x == null ? null : ((Number) x.get("ES_COUNT")).intValue(),
                    ((Number) r.get("SCENARIOS")).intValue(), var, limit, dates, backtestOf(p, scope == null ? "" : scope.trim(), date, currency, lens),
                    (System.nanoTime() - t0) / 1_000_000, 0);
            shape.headline(out, facts);
            out.put("lens", shape.lensThrough(lens, facts.scenarios(), lens.method() == com.ash.drishti.banking.compute.var.VarLens.Method.SUM
                    ? facts.scenarios() : null, date));
            if (lens.stressed()) {
                out.put("stressAverage", shape.stressAverage(facts));
            }
        }
        out.put("path", "engine");
        return out;
    }

    /**
     * The parts a path's worst part is read from: what the engine is sent ({@code parts} and {@code part-nodes}, or {@code part-by} with
     * {@code top}) and the host's words for each, in the engine's part order ({@code info}: label, scope, trade currency); {@code byKey}
     * maps a {@code PART_KEYS} entry (the engine's position index, or a trade's row) to its part when the engine chose the parts.
     */
    static final class PathParts {
        final List<Object[]> info = new ArrayList<>();
        final Map<Integer, Integer> byKey = new java.util.HashMap<>();
        List<Integer> sets;
        String nodes;
        String by;

        void send(Map<String, Object> params, int max) {
            if (sets != null) {
                params.put("parts", sets);
            }
            if (nodes != null) {
                params.put("part-nodes", nodes);
            }
            if (by != null) {
                params.put("part-by", by);
                params.put("top", max);
            }
        }

        Object[] part(int at, int[] keys) {
            Integer i = keys == null ? Integer.valueOf(at) : byKey.get(keys[at]);
            return i == null || i < 0 || i >= info.size() ? null : info.get(i);
        }
    }

    /**
     * The parts of a path as the in-tree route lists them: a node's child nodes (each its rows in the scope, named), a leaf node's or an
     * ad-hoc scope's positions (the engine keeps the largest max-parts: {@code part-by: position}), an expression's terms (each term's
     * rows not in an earlier term), a position's trades ({@code part-by: trade}); a trade has none, nor a viewer who sees aggregates only.
     */
    PathParts pathPartsOf(Principal p, VarService svc, EngineScopeBook book, ScopeResolver.Resolution res, List<String> kids, LocalDate date,
            String currency) {
        PathParts out = new PathParts();
        if (!kids.isEmpty()) {
            com.ash.drishti.banking.compute.var.Cells.Names names = svc.loader().names(date, svc.hierarchies());
            List<Integer> all = new ArrayList<>();
            List<String> ids = new ArrayList<>();
            for (String c : kids) {
                List<Integer> own = ordinals(book.members(c).and(res.set()));
                if (own.isEmpty()) {
                    continue;
                }
                all.addAll(own);
                all.add(-1);
                ids.add(c);
                out.info.add(new Object[] {nodeName(book, names, c), "NODE:" + c, null});
            }
            if (!ids.isEmpty()) {
                out.sets = all;
                out.nodes = String.join(",", ids);
            }
            return out;
        }
        if (res.node() == null && res.trade() >= 0) {
            return out;
        }
        HostPositions hp = res.position() >= 0 ? hostTrades(p, svc, book, res, date, currency) : hostPositions(p, svc, book, res, date, currency, false);
        boolean terms = res.position() < 0 && !hp.parts().isEmpty() && "part".equals(hp.parts().get(0).kind());
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < hp.parts().size(); i++) {
            VarViews.Part pt = hp.parts().get(i);
            out.info.add(new Object[] {pt.label(), pt.scope(), pt.attrs().get("tradeCurrency")});
            if (terms) {
                all.addAll(hp.rows().get(i));
                all.add(-1);
            } else {
                int key = res.position() >= 0 ? hp.rows().get(i).get(0) : book.positionIndexAnyCase(pt.key());
                out.byKey.put(key, i);
            }
        }
        if (terms) {
            out.sets = all;
        } else if (!hp.parts().isEmpty()) {
            out.by = res.position() >= 0 ? "trade" : "position";
        }
        return out;
    }

    /**
     * The parts of a path as the in-tree route lists them for the worst part of each scenario ({@code from}): each child node whole (the
     * engine's {@code scope-var} of it, through {@code lens} when given) or each position of a leaf node; per part its label, scope, scenario
     * P&amp;L (the lens's vector) and trade currency.
     */
    List<Object[]> pathParts(Principal p, VarService svc, EngineScopeBook book, ScopeResolver.Resolution res, List<String> kids, HostPositions positions,
            LocalDate date, String currency, int window, com.ash.drishti.banking.compute.var.VarLens lens) {
        List<Object[]> parts = new ArrayList<>();
        com.ash.drishti.banking.compute.var.Cells.Names names = svc.loader().names(date, svc.hierarchies());
        for (String c : kids) {
            OrdinalSet m = book.members(c).and(res.set());
            if (m.isEmpty()) {
                continue;
            }
            Map<String, Object> cp = params(window, currency);
            cp.put("rows", ordinals(m));
            cp.put("node", c);
            if (lens != null) {
                lensParams(cp, lens);
            }
            List<Map<String, Object>> cr = rows(ask(p, List.of("scope-var"), cp, Map.of("date", date.toString())), "scope-var");
            if (!cr.isEmpty()) {
                String value = c.substring(Math.max(c.lastIndexOf('/'), c.lastIndexOf('~')) + 1);
                String named = book.levels.get(c) == null ? null : names.of(book.levels.get(c), value);   // the reference entity's name (VAR_GUIDE 15.14)
                parts.add(new Object[] {named != null ? named : book.names.getOrDefault(c, c), "NODE:" + c, doubles(cr.get(0).get("PNL")), null});
            }
        }
        for (int i = 0; positions != null && i < positions.parts().size(); i++) {   // a leaf node's positions, the host's labels (lane G part 6)
            VarViews.Part pt = positions.parts().get(i);
            Map<String, Object> cp = params(window, currency);
            cp.put("rows", positions.rows().get(i));
            cp.put("node", "");
            if (lens != null) {
                lensParams(cp, lens);
            }
            List<Map<String, Object>> cr = rows(ask(p, List.of("scope-var"), cp, Map.of("date", date.toString())), "scope-var");
            if (cr.isEmpty()) {
                throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " answered no P&L for " + pt.scope() + " on " + date);
            }
            parts.add(new Object[] {pt.label(), pt.scope(), doubles(cr.get(0).get("PNL")), pt.attrs().get("tradeCurrency")});
        }
        return parts;
    }

    /**
     * A scope's P&amp;L path through the engine ({@code GET /scope/path}, VAR_GUIDE.md section 15): the engine's {@code scope-path} (the
     * summed scenario P&amp;L ranked in the measures' own order, the VaR rank, the ES count, the histogram) and {@code scope-scenarios} (the
     * window's dates), shaped as the in-tree route shapes them: {@code canonical}, {@code currency}, {@code var}, {@code es}, {@code k},
     * {@code esCount}, {@code lens}, {@code histogram}, {@code worst} (25), {@code series}, {@code dates}, {@code scenarioDates}, and the
     * ranked table a page at a time with the part that lost most on each scenario ({@code from}, {@code fromScope}, {@code fromPnl}).
     * The parts are a node's child nodes (each the engine's figure of the child whole) or a leaf node's positions (the host's labels, each
     * position's rows summed by the engine's {@code scope-var}), an expression's terms or a list's positions, a position's trades; a trade
     * has none. The engine reads the part that lost most on each scenario ({@code FROM}, a tie the first part).
     */
    public Map<String, Object> path(Principal p, String scope, LocalDate date, int page, int size, String ccy) {
        if (date == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path needs the business date: give asOf");
        }
        VarService svc = service.get();
        if (svc == null) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the VaR service is not configured here: the path is answered nowhere");
        }
        long t0 = System.nanoTime();
        String currency = VarCurrencies.normalise(ccy);   // none named: the installation's reporting currency
        int window = dateWindow();
        EngineScopeBook book = index(p, date, currency);
        ScopeResolver.Resolution res = resolve(p, book, scope, date);
        List<String> kids = res.node() == null ? List.of() : book.children.getOrDefault(res.node(), List.of());
        PathParts spec = pathPartsOf(p, svc, book, res, kids, date, currency);
        Map<String, Object> params = params(window, currency);
        params.put("rows", ordinals(res.set()));
        params.put("node", res.node() == null ? "" : res.node());
        params.put("bins", svc.props().histogramBins());
        spec.send(params, svc.props().maxParts());
        EngineAnswer a = ask(p, List.of("scope-path"), params, Map.of("date", date.toString()));
        List<Map<String, Object>> r = rows(a, "scope-path");
        if (r.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + ENGINE + " answered no path for " + res.canonical() + " on "
                    + date + missing(a));
        }
        Map<String, Object> x = r.get(0);
        double[] v = doubles(x.get("PNL"));
        int[] order = ints(x.get("ORDER"));
        List<String> dates = new ArrayList<>();
        for (Map<String, Object> d : rows(ask(p, List.of("scope-scenarios"), Map.of("window", window), Map.of("date", date.toString())),
                "scope-scenarios")) {
            dates.add(String.valueOf(d.get("DATE")));
        }
        if (dates.size() != v.length) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " answered " + v.length + " scenario P&Ls over "
                    + dates.size() + " scenario dates for " + res.canonical());
        }
        int[] worstOf = x.get("FROM") == null ? null : ints(x.get("FROM"));        // the part that lost most on each scenario, the engine's
        double[] fromPnl = x.get("FROM_PNL") == null ? null : doubles(x.get("FROM_PNL"));
        int[] keys = x.get("PART_KEYS") == null ? null : ints(x.get("PART_KEYS"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("canonical", res.canonical());
        out.put("currency", currency);
        out.put("intraday", null);
        out.put("var", VarViews.round(((Number) x.get("VAR")).doubleValue()));
        out.put("es", VarViews.round(((Number) x.get("ES")).doubleValue()));
        out.put("varExact", ((Number) x.get("VAR")).doubleValue());
        out.put("esExact", ((Number) x.get("ES")).doubleValue());
        out.put("k", ((Number) x.get("K")).intValue());
        out.put("esCount", ((Number) x.get("ES_COUNT")).intValue());
        out.put("lens", new VarEngineShape(svc, limits.get()).lensNote(svc.props().defaultLens(), v.length, null));
        double[] edges = doubles(x.get("EDGES"));
        long[] e = new long[edges.length];
        for (int i = 0; i < e.length; i++) {
            e[i] = VarViews.round(edges[i]);
        }
        Map<String, Object> hist = new LinkedHashMap<>();
        hist.put("edges", e);
        hist.put("counts", ints(x.get("COUNTS")));
        out.put("histogram", hist);
        out.put("edgesExact", edges);                               // the host's parametric curve reads the raw edges (removed before answering)
        List<Map<String, Object>> worst = new ArrayList<>();
        for (int k = 0; k < Math.min(25, order.length); k++) {
            worst.add(scenarioRow(dates, order[k], k + 1, v[order[k]]));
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
        int from = Math.max(0, page) * sz;
        List<Map<String, Object>> table = new ArrayList<>();
        for (int k = from; k < Math.min(order.length, from + sz); k++) {
            int j = order[k];
            Map<String, Object> row = scenarioRow(dates, j, k + 1, v[j]);
            Object[] worstPart = worstOf == null || fromPnl == null || spec.info.isEmpty() ? null : spec.part(worstOf[j], keys);
            if (worstPart != null) {
                if (worstPart[2] != null) {
                    row.put("fromCurrency", worstPart[2]);
                }
                row.put("from", worstPart[0]);
                row.put("fromScope", worstPart[1]);
                row.put("fromPnl", VarViews.round(fromPnl[j]));
            }
            table.add(row);
        }
        out.put("page", Math.max(0, page));
        out.put("pageSize", sz);
        out.put("total", order.length);
        out.put("rows", table);
        out.put("computeMs", (System.nanoTime() - t0) / 1_000_000);
        out.put("path", "engine");
        return out;
    }

    /**
     * A hierarchy's tree through the engine ({@code GET /tree}, the explorer's left pane): every node of {@code node-var} the person sees,
     * walked from the root in the engine's node order (each node's children in order, depth first, as the in-tree walk), each row the
     * in-tree row's fields ({@code id}, {@code scope}, {@code name}, {@code level}, {@code parent}, {@code depth}, {@code var}, {@code es},
     * {@code limit}, {@code limitUse}, {@code limitStatus}, {@code limitComparable}, {@code trades}, {@code hidden}, {@code expandable},
     * the (Blank) note) plus {@code varExact} and {@code esExact}. The hierarchies' titles and the system baskets are Drishti's. A lens,
     * the matured-items switch and a basket's own tree ({@code within}) are the longer form below; the parametric cells are the route's.
     */
    public Map<String, Object> tree(Principal p, String hierarchy, LocalDate date, String ccy) {
        return tree(p, hierarchy, date, ccy, null);
    }

    /**
     * The same through a lens ({@code horizon} 10d by the square root of 10 or overlapping sums, {@code set=stressed}, an offered
     * confidence): each node's VaR and ES from the engine's {@code node-var-horizon} on that lens (the headline's source, R2 proven), its
     * level, parent and limit from {@code node-var}; limit use only where the node's limit is set for that lens, as in-tree. A null lens
     * or the offered one is the tree above.
     */
    public Map<String, Object> tree(Principal p, String hierarchy, LocalDate date, String ccy, com.ash.drishti.banking.compute.var.VarLens lens) {
        return tree(p, hierarchy, date, ccy, lens, null, false);
    }

    /**
     * The same as a basket's own tree and with the matured-items switch (i9a V3, V4). {@code within} (any scope; null: none): the basket
     * is the root row and under it the nodes that hold any of its rows, each node's figures those of the basket's part in it (the
     * engine's {@code within-rows} on {@code node-var} or {@code node-var-horizon}), a node none of it is in left out with its subtree,
     * no limits. {@code matured}: each row carries its {@code matured} cell, the figures with the node's matured records added (the
     * engine's {@code scope-var} with {@code matured}; limit use stays official), and the tree its {@code maturedSwitch}.
     */
    public Map<String, Object> tree(Principal p, String hierarchy, LocalDate date, String ccy, com.ash.drishti.banking.compute.var.VarLens lens,
            String within, boolean matured) {
        if (date == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path needs the business date: give asOf");
        }
        VarService svc = service.get();
        if (svc == null) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the VaR service is not configured here: the tree is answered nowhere");
        }
        String currency = VarCurrencies.normalise(ccy);   // none named: the installation's reporting currency
        EngineScopeBook book = index(p, date, currency);
        List<String> present = book.hierarchies();
        String h = hierarchy == null || hierarchy.isBlank() ? (present.contains("MGMT") || present.isEmpty() ? "MGMT" : present.get(0))
                : hierarchy.toUpperCase(Locale.ROOT);
        String root = book.rootId(h);
        if (root == null) {
            throw new DrishtiException(ErrorCode.VAR_HIERARCHY_UNKNOWN, "no hierarchy " + h + " on " + date + " (it has "
                    + (present.isEmpty() ? "none: configure hierarchies: in the pack or drishti.var.hierarchies" : String.join(", ", present)) + ")");
        }
        com.ash.drishti.banking.compute.var.VarLens dl = svc.props().defaultLens();
        com.ash.drishti.banking.compute.var.VarLens l = lens == null ? dl : lens;
        ScopeResolver.Resolution basket = within == null ? null : resolve(p, book, within, date);   // refused or unknown: said, as the headline says it
        List<Integer> basketRows = basket == null ? null : ordinals(basket.set());
        boolean none = basketRows != null && basketRows.isEmpty();       // an empty basket has no rows at all
        Map<String, Object> nodeParams = params(dateWindow(), currency);
        if (basketRows != null) {
            nodeParams.put("within-rows", basketRows);
        }
        EngineTable nv = none ? null : ask(p, List.of("node-var"), nodeParams, Map.of("date", date.toString())).table("node-var");
        EngineTable lv = null;                                          // the lens's figures: node-var-horizon, every node
        if (!l.equals(dl) && !none) {
            Map<String, Object> params = params(dateWindow(), currency);
            lensParams(params, l);
            if (basketRows != null) {
                params.put("within-rows", basketRows);
            }
            lv = ask(p, List.of("node-var-horizon"), params, Map.of("date", date.toString())).table("node-var-horizon");
        }
        VarEngineMatured mat = matured ? new VarEngineMatured(svc, this) : null;
        com.ash.drishti.banking.compute.var.VarLens through = l.equals(dl) ? null : l;
        com.ash.drishti.banking.compute.var.Cells.Names names = svc.loader().names(date, svc.hierarchies());
        Hierarchies hs = svc.hierarchies();                             // read once for the tree, never per row
        com.ash.drishti.banking.RiskLimits rl = limits.get();
        List<Map<String, Object>> out = new ArrayList<>();
        java.util.ArrayDeque<Object[]> stack = new java.util.ArrayDeque<>();
        stack.push(new Object[] {root, 0});
        while (!stack.isEmpty()) {
            Object[] top = stack.pop();
            String id = (String) top[0];
            int depth = (Integer) top[1];
            int r = nv == null ? -1 : nv.find("NODE_ID", id);
            int lr = lv == null ? r : lv.find("NODE_ID", id);
            if (r < 0 || lr < 0) {
                continue;                                                // a node the person does not see: not a row, nor its subtree
            }
            OrdinalSet members = book.members(id);
            List<String> kids = book.children.getOrDefault(id, List.of());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("scope", "NODE:" + id);
            m.put("name", nodeName(book, names, id));
            m.put("level", nv.value("LEVEL", r));
            m.put("parent", nv.value("PARENT", r));
            m.put("depth", depth);
            double var = lv == null ? nv.number("VAR", r) : lv.number("VAR", lr);   // the lens's figures over the node's own row
            double es = lv == null ? nv.number("ES", r) : lv.number("ES", lr);
            boolean basketRoot = basket != null && depth == 0;
            if (basketRoot) {                                           // the basket stands for the hierarchy's root: its own figures
                Map<String, Object> bp = params(dateWindow(), currency);
                bp.put("rows", basketRows);
                bp.put("node", basket.node() == null ? "" : basket.node());
                if (through != null) {
                    lensParams(bp, through);
                }
                List<Map<String, Object>> bv = rows(ask(p, List.of("scope-var"), bp, Map.of("date", date.toString())), "scope-var");
                if (bv.isEmpty()) {
                    throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + ENGINE + " answered no VaR for " + basket.canonical()
                            + " on " + date);
                }
                var = num(bv.get(0).get("VAR"));
                es = num(bv.get(0).get("ES"));
                m.put("scope", basket.canonical());
                m.put("name", withinLabel(p, book, basket, within, date));
                m.put("level", "basket");
            } else if (basket != null) {
                m.put("scope", "(" + basket.canonical() + ") & NODE:" + id);
            }
            m.put("var", VarViews.round(var));
            m.put("es", VarViews.round(es));
            m.put("varExact", var);
            m.put("esExact", es);
            double limit = basket != null || nv.isNull("LIMIT", r) ? Double.NaN : nv.number("LIMIT", r);   // a basket's parts have no limits
            boolean noLimit = Double.isNaN(limit);
            boolean comparable = svc.loader().limitBasis(date, id).matches(l);
            m.put("limit", noLimit ? null : VarViews.round(limit));
            m.put("limitUse", noLimit || limit == 0 || !comparable ? null : var / limit);
            m.put("limitStatus", rl == null ? null : rl.status((Double) m.get("limitUse")));
            m.put("limitComparable", noLimit ? null : comparable);
            int trades = members == null ? 0 : members.size();
            int part = basket == null ? trades : basketRoot ? basketRows.size() : (int) nv.integer("MEMBERS", r);   // the basket's part in the node
            m.put("trades", part);
            m.put("hidden", 0);
            m.put("expandable", !kids.isEmpty() || part > 0);
            String blank = basketRoot ? null : hs.blankNote(h, id, String.valueOf(nv.value("LEVEL", r)), trades);
            if (blank != null) {
                m.put("blank", true);
                m.put("blankNote", blank);
            }
            if (mat != null) {                                          // the node with its matured items: limit use stays official
                List<Integer> rows = basketRoot ? basketRows : basket == null ? ordinals(members) : ordinals(members.and(basket.set()));
                String scopeText = (String) m.get("scope");
                String node = basket == null ? id : basketRoot ? basket.node() : null;
                Map<String, Object> cell = VarEngineMatured.cell(mat.measure(p, basket == null ? "NODE:" + id : scopeText, node, rows, through, date,
                        currency), VarViews.round(var));
                if (cell != null) {
                    m.put("matured", cell);
                }
            }
            out.add(m);
            for (int i = kids.size() - 1; i >= 0; i--) {
                stack.push(new Object[] {kids.get(i), depth + 1});
            }
        }
        Map<String, Object> t = new LinkedHashMap<>();
        if (basket != null) {
            t.put("within", basket.canonical());
            t.put("withinLabel", withinLabel(p, book, basket, within, date));
            t.put("withinKind", withinKind(book, basket, within));
        }
        t.put("hierarchy", h);
        t.put("currency", currency);
        t.put("intraday", null);
        List<Map<String, Object>> info = hs.describe(present);
        t.put("hierarchies", info.stream().map(x -> String.valueOf(x.get("id"))).toList());
        t.put("hierarchyInfo", info);
        t.put("title", hs.title(h));
        t.put("businessDate", date.toString());
        t.put("nodes", out);
        VarEngineShape shape = new VarEngineShape(svc, rl);
        t.put("lens", shape.treeLens(l));                               // the lens block, as the in-tree tree writes it
        t.put("asOfNotice", null);
        if (matured) {                                                  // the switch as the in-tree tree words it, on the date's record
            t.put("maturedSwitch", VarViews.maturedSwitch(svc.date(date, VarDate.USD), true));
        } else {                                                        // off: the grain from the engine's index, no in-tree date opened
            t.put("maturedSwitch", VarViews.maturedSwitch(book.grainWord(), false, 0, null));
        }
        t.put("limitsNoPositions", shape.limitsNoPositions(date, h));
        List<Map<String, Object>> ports = new ArrayList<>();
        svc.saved().system().portfolios(date, book.basketLimits).values().forEach(pf -> {
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("id", pf.id());
            x.put("scope", "PORT:" + pf.id());
            x.put("name", pf.name());
            x.put("type", pf.type());
            x.put("owner", pf.owner());
            svc.saved().system().get(pf.id()).ifPresent(sb -> x.put("description", sb.description()));
            ports.add(x);
        });
        t.put("portfolios", ports);
        t.put("path", "engine");
        return t;
    }

    /** What a basket scope is, as the in-tree answer names it (VarService.kindOf): node, position, trade, or the word's kind, else adhoc. */
    private static String withinKind(EngineScopeBook book, ScopeResolver.Resolution res, String within) {
        if (res.node() != null) {
            return "node";
        }
        if (res.position() >= 0) {
            return "position";
        }
        if (res.trade() >= 0) {
            return "trade";
        }
        if (ScopeExpr.parse(within, book.words.keySet()) instanceof ScopeExpr.Ref r) {
            return switch (r.word()) {
                case "LE" -> "legal-entity";
                case "PORT" -> "portfolio";
                case "BASKET" -> "basket";
                case "CAPTURE" -> "capture";
                case "WHERE" -> "rule";
                case "CPTY" -> "counterparty";
                default -> "adhoc";
            };
        }
        return "adhoc";
    }

    /** A basket scope's label as the in-tree answer gives it: the node's, system basket's or saved basket's name, else the scope text. */
    private String withinLabel(Principal p, EngineScopeBook book, ScopeResolver.Resolution res, String within, LocalDate date) {
        VarService svc = service.get();
        String kind = withinKind(book, res, within);
        ScopeExpr e = ScopeExpr.parse(within, book.words.keySet());
        return switch (kind) {
            case "node" -> book.names.getOrDefault(res.node(), res.node());
            case "portfolio" -> {
                String id = ((ScopeExpr.Ref) e).arg();
                VarDate.Portfolio pf = svc == null ? null : svc.saved().system().portfolios(date, book.basketLimits).get(id);
                yield pf == null || pf.name() == null ? id : pf.name();
            }
            case "basket" -> {
                String id = ((ScopeExpr.Ref) e).arg();
                yield p == null || svc == null ? id : svc.saved().basket(p, id).map(b -> String.valueOf(b.get("name"))).orElse(id);
            }
            case "counterparty" -> svc != null && svc.access().masked(p, "COUNTERPARTY") ? com.ash.drishti.api.DataNode.MASK : ((ScopeExpr.Ref) e).arg();
            default -> res.canonical();
        };
    }

    /**
     * A node's parts through the engine ({@code GET /scope/contributions}, {@code by} child or node): each child node the scope holds, measured
     * by the engine's {@code scope-contributions} in the scope (standalone VaR and ES, component VaR and ES, share, incremental VaR), shaped
     * as the in-tree route ({@code canonical}, {@code currency}, {@code by}, {@code var}, {@code es}, {@code sumStandalone},
     * {@code sumComponent}, {@code diversification}, {@code truncated}, {@code total}, {@code shown}, the rows largest component first).
     * A leaf node's parts are its positions ({@link #hostPositions}: the host's labels, sizes and attributes, the engine's figures). A
     * scope that is not a node, other parts (trades, terms, desks, books, attribute groups) and a scenario's column are answered in-tree
     * for now, said in one sentence.
     */
    public Map<String, Object> contributions(Principal p, String scope, LocalDate date, String ccy) {
        if (date == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path needs the business date: give asOf");
        }
        long t0 = System.nanoTime();
        String currency = VarCurrencies.normalise(ccy);   // none named: the installation's reporting currency
        EngineScopeBook book = index(p, date, currency);
        ScopeResolver.Resolution res = resolve(p, book, scope, date);
        Parts parts = nodeParts(p, book, res, date, currency);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("canonical", res.canonical());
        out.put("currency", currency);
        out.put("intraday", null);
        out.put("by", parts.rows().isEmpty() ? null : parts.rows().get(0).get("kind"));   // the in-tree route names the parts' level
        out.put("var", VarViews.round(parts.var()));
        out.put("es", VarViews.round(parts.es()));
        out.put("varExact", parts.var());
        out.put("esExact", parts.es());
        VarEngineShape shape = shaper();
        if (shape != null) {
            out.put("lens", shape.lensNote(service.get().props().defaultLens(), dateWindowScenarios(p, date), null));
        }
        double standalone = 0;
        double comp = 0;
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> r : parts.rows()) {
            standalone += (Double) r.remove("_alone");
            comp += (Double) r.remove("_comp");
            rows.add(r);
        }
        int total = parts.cut() ? parts.total() : rows.size();
        if (parts.cut()) {                                              // the engine kept the largest max-parts and measured the totals over all
            standalone = parts.sumAlone();
            comp = parts.sumComp();
        }
        java.util.Set<String> kept = parts.cut() ? null : largestPositions(p, res, date, currency, total);
        if (kept != null) {                                             // the rows are the largest max-parts; the sums are over all (as in-tree)
            rows.removeIf(r -> !kept.contains(String.valueOf(r.get("key"))));
            comp = parts.var();                                         // in-tree: the scope's own component (the parts partition it), its VaR
        }
        rows.sort(java.util.Comparator.comparingDouble(r -> -((Number) r.get("componentVar")).doubleValue()));
        out.put("sumStandalone", VarViews.round(standalone));
        out.put("sumComponent", VarViews.round(comp));
        out.put("diversification", VarViews.round(standalone - parts.var()));
        out.put("truncated", kept != null || parts.cut());
        out.put("total", total);
        out.put("shown", rows.size());
        out.put("rows", rows);
        out.put("computeMs", (System.nanoTime() - t0) / 1_000_000);
        out.put("path", "engine");
        return out;
    }

    /** The number of scenarios of the date's window. */
    private int dateWindowScenarios(Principal p, LocalDate date) {
        return scenarioDates(p, date, dateWindow()).size();
    }

    /**
     * The keys of a leaf node's positions the in-tree route keeps when it holds more than {@code max-parts} (the largest by gross size:
     * market value, else PV, else quantity; the host's data, {@code VarViews.largest} over {@code VarViews.Sizer}); null when every
     * position is shown (not a leaf, or no more than max-parts).
     */
    java.util.Set<String> largestPositions(Principal p, ScopeResolver.Resolution res, LocalDate date, String currency, int total) {
        VarService svc = service.get();
        if (svc == null || total <= svc.props().maxParts()) {
            return null;
        }
        VarService.Scoped s = hostScoped(svc, p, partScope(res), date, currency);
        com.ash.drishti.banking.compute.var.VarBook b = s.date().book();
        List<int[]> runs = VarPartTotals.positionRuns(b, s.set());
        if (runs.size() != total) {
            return null;                                                // not a leaf's positions (child nodes): nothing cut
        }
        VarViews.Sizer z = new VarViews.Sizer(b);
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (int[] r : VarViews.largest(runs, svc.props().maxParts(), x -> z.position(s.set(), x[0]))) {
            keys.add(VarViews.position(b, s.set(), r[0], false).key());
        }
        return keys;
    }


    /** The node a scope names (a node the caller may ask whole: its parametric figures are node-pvar's), or null for any other scope. */
    String node(Principal p, String scope, LocalDate date, String ccy) {
        if (date == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path needs the business date: give asOf");
        }
        return resolve(p, index(p, date, VarCurrencies.normalise(ccy)), scope, date).node();
    }

    /** The canonical form of a scope as Drishti's resolver writes it over the engine's index of the date (the reporting currency's). */
    String canonical(Principal p, String scope, LocalDate date) {
        if (date == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path needs the business date: give asOf");
        }
        return resolve(p, index(p, date, VarCurrencies.normalise(null)), scope, date).canonical();
    }

    /** A node's name as the tree and the headline's label show it (the reference entity's name when the level has one). */
    String nodeName(Principal p, LocalDate date, String currency, String node) {
        VarService svc = service.get();
        EngineScopeBook book = index(p, date, currency);
        return svc == null ? book.names.getOrDefault(node, node)
                : nodeName(book, svc.loader().names(date, svc.hierarchies()), node);
    }

    static String nodeName(EngineScopeBook book, com.ash.drishti.banking.compute.var.Cells.Names names, String c) {
        String value = c.substring(Math.max(c.lastIndexOf('/'), c.lastIndexOf('~')) + 1);
        String named = book.levels.get(c) == null ? null : names.of(book.levels.get(c), value);
        return named != null ? named : book.names.getOrDefault(c, c);
    }

    /** A scope's VaR and ES and its parts' rows (with the raw standalone and component VaR under {@code _alone}, {@code _comp}); {@code total} and the sums over all parts when the engine cut them. */
    record Parts(double var, double es, List<Map<String, Object>> rows, double sumAlone, double sumComp, int total) {
        Parts(double var, double es, List<Map<String, Object>> rows) {
            this(var, es, rows, Double.NaN, Double.NaN, rows.size());
        }

        /** True when the engine cut the parts (a REST row stood for the others): the sums and the count are over all of them. */
        boolean cut() {
            return total > rows.size();
        }
    }

    Parts nodeParts(Principal p, EngineScopeBook book, ScopeResolver.Resolution res, LocalDate date, String currency) {
        VarService svc = service.get();
        if (svc == null) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the VaR service is not configured here: the parts are answered nowhere");
        }
        List<String> kids = res.node() == null ? List.of() : book.children.getOrDefault(res.node(), List.of());
        if (kids.isEmpty()) {                                           // every position measured; contributions keeps the largest max-parts
            return positionParts(p, svc, book, res, date, currency, false);
        }
        Map<String, Object> params = params(dateWindow(), currency);
        params.put("rows", ordinals(res.set()));
        params.put("node", res.node());
        List<Integer> all = new ArrayList<>();
        List<String> named = new ArrayList<>();
        com.ash.drishti.banking.compute.var.Cells.Names names = svc.loader().names(date, svc.hierarchies());
        for (String c : kids) {
            all.addAll(ordinals(book.members(c).and(res.set())));
            all.add(-1);
            named.add(c);
        }
        params.put("parts", all);
        params.put("part-nodes", String.join(",", named));
        EngineAnswer a = ask(p, List.of("scope-var", "scope-contributions"), params, Map.of("date", date.toString()));
        List<Map<String, Object>> sv = rows(a, "scope-var");
        if (sv.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + ENGINE + " answered no VaR for " + res.canonical() + " on "
                    + date + missing(a));
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> r : rows(a, "scope-contributions")) {
            String c = named.get(((Number) r.get("PART")).intValue());
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", c);
            m.put("scope", "NODE:" + c);
            m.put("label", nodeName(book, names, c));
            m.put("kind", book.levels.get(c));
            double alone = num(r.get("STANDALONE_VAR"));
            double comp = num(r.get("COMPONENT_VAR"));
            m.put("standaloneVar", VarViews.round(alone));
            m.put("standaloneEs", VarViews.round(num(r.get("STANDALONE_ES"))));
            m.put("componentVar", VarViews.round(comp));
            m.put("componentEs", VarViews.round(num(r.get("COMPONENT_ES"))));
            m.put("pct", num(r.get("PCT")));
            m.put("incrementalVar", VarViews.round(num(r.get("INCREMENTAL_VAR"))));
            m.put("marginalPer1m", null);
            m.put("level", book.levels.get(c));
            m.put("_alone", alone);
            m.put("_comp", comp);
            rows.add(m);
        }
        return new Parts(num(sv.get(0).get("VAR")), num(sv.get(0).get("ES")), rows);
    }

    /** The host's position parts of a scope: each in-tree part without its vector (labels, size, attributes) and its rows in the engine's index. */
    record HostPositions(List<VarViews.Part> parts, List<List<Integer>> rows) {}

    /**
     * The positions of a leaf node as the in-tree route lists them (R2 lane G part 6): the host's own data gives each part's key, label,
     * size and attributes ({@link VarViews#position(com.ash.drishti.banking.compute.var.VarBook, OrdinalSet, int, boolean)} without the
     * vector), in the in-tree order ({@link VarPartTotals#positionRuns}), masked as in-tree; each part's rows are its position's rows of the
     * engine's index the scope holds. Empty for a viewer who sees the node in aggregate only (as in-tree: no parts). More positions than
     * {@code max-parts} are cut to the largest when {@code cut} (the caller asks the engine for the totals over all parts uncut); a position's parts are its trades, a trade has none.
     */
    HostPositions hostPositions(Principal p, VarService svc, EngineScopeBook book, ScopeResolver.Resolution res, LocalDate date, String currency,
            boolean cut) {
        return hostPositions(p, svc, book, res, date, currency, cut, true);
    }

    /**
     * The same; {@code terms} false lists the positions of an expression of two or more terms (asked {@code by=position}), where the default
     * parts of such an expression are its terms.
     */
    HostPositions hostPositions(Principal p, VarService svc, EngineScopeBook book, ScopeResolver.Resolution res, LocalDate date, String currency,
            boolean cut, boolean terms) {
        if (res.node() == null && res.position() >= 0) {                // the parts of a position are its trades
            return hostTrades(p, svc, book, res, date, currency);
        }
        if (res.node() == null && res.trade() >= 0) {                   // a trade has no parts
            return new HostPositions(List.of(), List.of());
        }
        VarService.Scoped s = hostScoped(svc, p, partScope(res), date, currency);
        if (terms && res.node() == null && new VarSelection(svc).byTerms(p, s)) {   // an expression of two or more terms: its parts are the terms
            return termParts(p, svc, book, res, s, date, currency);
        }
        com.ash.drishti.banking.compute.var.VarBook b = s.date().book();
        if (!s.view().seesPositions(s.set())) {
            return new HostPositions(List.of(), List.of());          // an aggregate-only viewer: no position level below this node
        }
        List<int[]> runs = VarPartTotals.positionRuns(b, s.set());
        if (cut && runs.size() > svc.props().maxParts()) {              // the host's cut: the largest max-parts by gross size, as in-tree
            VarViews.Sizer z = new VarViews.Sizer(b);
            runs = VarViews.largest(runs, svc.props().maxParts(), x -> z.position(s.set(), x[0]));
        }
        List<VarViews.Part> parts = new ArrayList<>(runs.size());
        List<List<Integer>> rows = new ArrayList<>(runs.size());
        for (int[] r : runs) {
            VarViews.Part pt = VarViews.position(b, s.set(), r[0], false);
            int e = book.positionIndexAnyCase(pt.key());
            if (e < 0) {
                throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " has no position " + pt.key() + " on " + date);
            }
            List<Integer> own = new ArrayList<>();
            book.forEachPositionRun(e, (from, to) -> {
                for (int o = from; o < to; o++) {
                    if (res.set().contains(o)) {
                        own.add(o);
                    }
                }
            });
            Map<String, Object> attrs = new LinkedHashMap<>();
            pt.attrs().forEach((k, v) -> attrs.put(k, v != null && svc.access().masked(p, k) ? com.ash.drishti.api.DataNode.MASK : v));
            parts.add(new VarViews.Part(pt.key(), pt.scope(), pt.label(), pt.kind(), null, pt.size(), attrs));
            rows.add(own);
        }
        return new HostPositions(parts, rows);
    }

    /**
     * The trades of a position as the in-tree route lists its parts (each trade's key, label, size and attributes, masked as in-tree), with
     * each one's row in the engine's index; empty for a viewer who sees the position in aggregate only.
     */
    HostPositions hostTrades(Principal p, VarService svc, EngineScopeBook book, ScopeResolver.Resolution res, LocalDate date, String currency) {
        VarService.Scoped s = hostScoped(svc, p, partScope(res), date, currency);
        if (!s.view().seesPositions(s.set())) {
            return new HostPositions(List.of(), List.of());
        }
        com.ash.drishti.banking.compute.var.VarBook b = s.date().book();
        List<VarViews.Part> parts = new ArrayList<>();
        List<List<Integer>> rows = new ArrayList<>();
        s.set().forEach(o -> {
            VarViews.Part pt = VarViews.trade(b, o, false);
            int e = book.tradeOrdinalAnyCase(pt.key());
            if (e < 0 || !res.set().contains(e)) {
                throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " has no trade " + pt.key() + " in " + res.canonical()
                        + " on " + date);
            }
            Map<String, Object> attrs = new LinkedHashMap<>();
            pt.attrs().forEach((k, v) -> attrs.put(k, v != null && svc.access().masked(p, k) ? com.ash.drishti.api.DataNode.MASK : v));
            parts.add(new VarViews.Part(pt.key(), pt.scope(), pt.label(), pt.kind(), null, pt.size(), attrs));
            rows.add(List.of(e));
        });
        return new HostPositions(parts, rows);
    }

    /**
     * The parts of an expression of two or more terms to add (R2 lane A2), as the in-tree route lists them ({@code VarSelection.parts}):
     * each positive term's rows inside the scope, the rows not in an earlier term its part (the components add up), its words the host's
     * (the term, its word, its trades and those allocated to it, its label); the term alone ({@code alone}, {@code aloneEs}) is the engine's
     * {@code scope-var} over the term's rows in the scope, the part's figures the engine's {@code scope-contributions} over the allocated rows.
     */
    HostPositions termParts(Principal p, VarService svc, EngineScopeBook book, ScopeResolver.Resolution res, VarService.Scoped s, LocalDate date,
            String currency) {
        VarSelection sel = new VarSelection(svc);
        OrdinalSet taken = OrdinalSet.empty();
        List<VarViews.Part> parts = new ArrayList<>();
        List<List<Integer>> rows = new ArrayList<>();
        for (VarSelection.Term t : sel.terms(p, s.res().canonical())) {
            if (!t.op().equals("+")) {
                continue;
            }
            String text = t.expr().toString();
            OrdinalSet full;
            try {
                full = resolve(p, book, text, date).set().and(res.set());
            } catch (DrishtiException | IllegalArgumentException e) {
                full = OrdinalSet.empty();
            }
            OrdinalSet mine = full.andNot(taken);
            taken = taken.or(full);
            Map<String, Object> params = params(dateWindow(), currency);
            params.put("rows", ordinals(full));
            params.put("node", "");
            List<Map<String, Object>> sv = rows(ask(p, List.of("scope-var"), params, Map.of("date", date.toString())), "scope-var");
            if (sv.isEmpty()) {
                throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " answered no VaR for the term " + text + " of "
                        + res.canonical() + " on " + date);
            }
            Map<String, Object> a = new LinkedHashMap<>();
            a.put("term", text);
            a.put("word", t.expr() instanceof com.ash.drishti.banking.compute.var.ScopeExpr.Ref r ? r.word() : "SCOPE");
            a.put("trades", full.size());
            a.put("allocated", mine.size());
            a.put("alone", VarViews.round(num(sv.get(0).get("VAR"))));
            a.put("aloneEs", VarViews.round(num(sv.get(0).get("ES"))));
            parts.add(new VarViews.Part(text, text, sel.label(p, s.date(), t.expr()), "part", null, Double.NaN, a));
            rows.add(ordinals(mine));
        }
        return new HostPositions(parts, rows);
    }

    /**
     * The host's scoped data of {@code date} for listing the engine's parts (positions, trades, terms) by the host's keys. The host answers a
     * date whose inputs it refuses (DRS-5203: vectors of a scenario set beside the date's set, two runs on one date) from the date before,
     * with a warning; the engine's index is the asked date's. Keys of one date are never looked up in the other's index (a position of the
     * day before is "not in the engine" though nothing is missing): refused here with the host's own reason (VAR_INCONSISTENT_DATE).
     */
    static VarService.Scoped hostScoped(VarService svc, Principal p, String scope, LocalDate date, String currency) {
        VarService.Scoped s = svc.scoped(p, scope, date, currency);
        if (date != null && !date.equals(s.date().date())) {
            throw new DrishtiException(ErrorCode.VAR_INCONSISTENT_DATE, "the parts of " + scope + " on " + date + " are not listed: the host "
                    + "answers " + date + " from " + s.date().date() + " (" + String.join("; ", s.date().warnings()) + "), the engine "
                    + ENGINE + " from " + date + ": the date's inputs need fixing first");
        }
        return s;
    }

    /** The in-tree scope text of a resolution whose parts are positions: a node's id, else its canonical form (an ad-hoc scope). */
    static String partScope(ScopeResolver.Resolution res) {
        return res.node() != null ? "NODE:" + res.node() : res.canonical();
    }

    /** A leaf node's position parts measured by the engine's {@code scope-contributions}, the rows shaped as the in-tree route's. */
    Parts positionParts(Principal p, VarService svc, EngineScopeBook book, ScopeResolver.Resolution res, LocalDate date, String currency,
            boolean cut) {
        HostPositions hp = hostPositions(p, svc, book, res, date, currency, cut);
        Map<String, Object> params = params(dateWindow(), currency);
        params.put("rows", ordinals(res.set()));
        params.put("node", res.node() == null ? "" : res.node());
        boolean trades = res.node() == null && res.position() >= 0;      // a position's parts are its trades: the engine lists and cuts them
        List<Integer> all = new ArrayList<>();
        Map<Integer, Integer> byTrade = new java.util.HashMap<>();
        for (int i = 0; i < hp.rows().size(); i++) {
            all.addAll(hp.rows().get(i));
            all.add(-1);
            if (!hp.rows().get(i).isEmpty()) {                         // a term with no trade allocated (all in an earlier term): a part of none, as in-tree
                byTrade.put(hp.rows().get(i).get(0), i);
            }
        }
        List<String> outputs;
        if (hp.parts().isEmpty()) {                                      // a supplied position or a trade: no parts; scope-var alone takes none
            outputs = List.of("scope-var");
        } else {
            if (trades) {
                params.put("part-by", "trade");
                params.put("top", svc.props().maxParts());
            } else {
                params.put("parts", all);
            }
            outputs = List.of("scope-var", "scope-contributions");
        }
        EngineAnswer a = ask(p, outputs, params, Map.of("date", date.toString()));
        List<Map<String, Object>> sv = rows(a, "scope-var");
        if (sv.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + ENGINE + " answered no VaR for " + res.canonical() + " on "
                    + date + missing(a));
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, Object> rest = null;
        for (Map<String, Object> r : hp.parts().isEmpty() ? List.<Map<String, Object>>of() : rows(a, "scope-contributions")) {
            int at = ((Number) r.get("PART")).intValue();
            if (at < 0) {                                                // the REST row: the parts the engine cut, the totals over all
                rest = r;
                continue;
            }
            VarViews.Part pt = hp.parts().get(trades ? byTrade.get(((Number) r.get("TRADE")).intValue()) : at);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", pt.key());
            m.put("scope", pt.scope());
            m.put("label", pt.label());
            m.put("kind", pt.kind());
            // a term's standalone is the term alone (the host's attrs, as in-tree: VarViews.standalone), a position's the engine's
            double alone = pt.attrs().get("alone") instanceof Number termAlone ? termAlone.doubleValue() : num(r.get("STANDALONE_VAR"));
            double comp = num(r.get("COMPONENT_VAR"));
            m.put("standaloneVar", VarViews.round(alone));
            m.put("standaloneEs", VarViews.round(num(r.get("STANDALONE_ES"))));
            m.put("componentVar", VarViews.round(comp));
            m.put("componentEs", VarViews.round(num(r.get("COMPONENT_ES"))));
            m.put("pct", num(r.get("PCT")));
            m.put("incrementalVar", VarViews.round(num(r.get("INCREMENTAL_VAR"))));
            // the in-tree calculator's marginal: component VaR per million of the part's size (VarCalc.contributions), the host's size
            double marginal = Double.isNaN(pt.size()) || pt.size() == 0 ? Double.NaN : comp / Math.abs(pt.size()) * 1_000_000;
            m.put("marginalPer1m", Double.isNaN(marginal) ? null : VarViews.round(marginal));
            m.putAll(pt.attrs());
            if (!pt.attrs().containsKey("level")) {
                m.put("level", pt.kind());
            }
            m.put("_alone", alone);
            m.put("_comp", comp);
            rows.add(m);
        }
        if (rest != null) {
            return new Parts(num(sv.get(0).get("VAR")), num(sv.get(0).get("ES")), rows, num(rest.get("SUM_STANDALONE_VAR")),
                    num(rest.get("SUM_COMPONENT_VAR")), rows.size() + ((Number) rest.get("PARTS")).intValue());
        }
        return new Parts(num(sv.get(0).get("VAR")), num(sv.get(0).get("ES")), rows);
    }


    /** One scope's figures on one window: VaR, ES, the rows counted and the limit (NaN when none) in the answer's currency. */
    record Figures(double var, double es, long members, double limit) {}

    Figures nodeFigures(Principal p, String node, LocalDate date, String currency, int window) {
        EngineAnswer a = ask(p, List.of("node-var"), params(window, currency), Map.of("date", date.toString()));
        Map<String, Object> row = row(a, "node-var", "NODE_ID", node);
        if (row == null) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + ENGINE + " has no node " + node + " on " + date + missing(a));
        }
        return new Figures(((Number) row.get("VAR")).doubleValue(), ((Number) row.get("ES")).doubleValue(), ((Number) row.get("MEMBERS")).longValue(),
                row.get("LIMIT") == null ? Double.NaN : ((Number) row.get("LIMIT")).doubleValue());
    }

    Figures rowFigures(Principal p, ScopeResolver.Resolution res, LocalDate date, String currency, int window, double limit) {
        Map<String, Object> params = params(window, currency);
        List<Integer> rows = new ArrayList<>(res.set().size());
        res.set().forEach(rows::add);
        params.put("rows", rows);
        params.put("node", "");
        EngineAnswer a = ask(p, List.of("scope-var"), params, Map.of("date", date.toString()));
        List<Map<String, Object>> r = rows(a, "scope-var");
        if (r.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + ENGINE + " answered no VaR for " + res.canonical() + " on " + date
                    + missing(a));
        }
        Map<String, Object> x = r.get(0);
        return new Figures(((Number) x.get("VAR")).doubleValue(), ((Number) x.get("ES")).doubleValue(), ((Number) x.get("MEMBERS")).longValue(),
                limit);
    }

}
