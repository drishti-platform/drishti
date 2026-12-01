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
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.kernel.api.services.EngineAnswer;
import com.ash.drishti.kernel.api.services.EngineTable;
import com.ash.drishti.kernel.api.services.Engines;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;

/** Parametric figures through the engine: node-pvar by node, the position and part components, the parts matrix. */
abstract class VarEngineParametric extends VarEngineHeadline {

    VarEngineParametric(ObjectProvider<Engines> engines, Environment env, ObjectProvider<VarService> service,
            ObjectProvider<com.ash.drishti.banking.RiskLimits> limits) {
        super(engines, env, service, limits);
    }

    /**
     * A node's parametric figures from the engine's {@code node-pvar} (R2_CUT_PLAN 6.6 (4): within relative 1e-12 of in-tree, the normal
     * quantile's last bits; historical VaR and ES stay bit-exact): the figures as Drishti's {@code ParametricVar.Figures} (the block and
     * the tooltip are shaped by {@link VarParametric} as in-tree), the historical rank {@code k}, the scenario set and its newest day.
     */
    record Parametric(com.ash.drishti.banking.compute.var.ParametricVar.Figures figures, int k, String set, String lastDay) {}

    /**
     * Every node's parametric figures on a window in a currency ({@code node-pvar}, one ask), keyed by node id; the fit's weights are
     * not carried (no block reads them). {@code confidence} and {@code esConfidence} are the lens's (the engine's configured ones).
     */
    Map<String, Parametric> parametric(Principal p, LocalDate date, String currency, int window, double confidence, double esConfidence,
            com.ash.drishti.banking.compute.var.ParametricVar.Settings settings) {
        return parametricRows(ask(p, List.of("node-pvar"), params(window, currency), Map.of("date", date.toString())), confidence, esConfidence,
                settings);
    }

    /**
     * Every node's parametric figures of a {@code node-pvar} answer at the lens's confidences, keyed by node id: shaped once per answer and
     * kept with it in the host's answer cache (the same for every viewer of the answer: the figures and the configured settings only).
     */
    static Map<String, Parametric> parametricRows(EngineAnswer a, double confidence, double esConfidence,
            com.ash.drishti.banking.compute.var.ParametricVar.Settings settings) {
        return a.shaped("var.parametric|" + confidence + "|" + esConfidence + "|" + settings, x -> {
            Map<String, Parametric> out = new LinkedHashMap<>();
            EngineTable t = x.table("node-pvar");
            for (int r = 0; t != null && r < t.rows(); r++) {
                double sigma = t.number("SIGMA", r);
                double z = t.number("Z", r);
                var fit = new com.ash.drishti.banking.compute.var.ParametricVar.Fit((int) t.integer("SCENARIOS", r), t.number("MU", r), sigma,
                        t.number("SKEW", r), t.number("EXCESS_KURTOSIS", r), new double[0], settings);
                var f = new com.ash.drishti.banking.compute.var.ParametricVar.Figures(fit, confidence, esConfidence, z, t.number("Z_ES", r),
                        t.number("ES_FACTOR", r), t.number("PVAR", r), t.number("PES", r), z * sigma, (int) t.integer("BEYOND", r));
                out.put(t.text("NODE_ID", r), new Parametric(f, (int) t.integer("K", r), String.valueOf(t.value("SCENARIO_SET", r)),
                        t.isNull("LAST_DAY", r) ? null : String.valueOf(t.value("LAST_DAY", r))));
            }
            return new ByNode(java.util.Collections.unmodifiableMap(out));
        }).figures();
    }

    /** Figures by node id, shaped from an answer and kept with it (about 400 bytes a node). */
    record ByNode(Map<String, Parametric> figures) implements EngineAnswer.Sized {

        @Override
        public long bytes() {
            return 64 + 400L * figures.size();
        }
    }

    /**
     * The parametric components of a node's children on the date's window in a currency ({@code node-pvar-components}), keyed by child id:
     * what the contributions' parametric columns are made of (the in-tree route's {@code ParametricVar.component} of each child in the node).
     */
    Map<String, com.ash.drishti.banking.compute.var.ParametricVar.Component> pComponents(Principal p, LocalDate date, String currency, String node) {
        EngineAnswer a = ask(p, List.of("node-pvar-components"), params(dateWindow(), currency), Map.of("date", date.toString()));
        Map<String, com.ash.drishti.banking.compute.var.ParametricVar.Component> out = new LinkedHashMap<>();
        for (Map<String, Object> r : rows(a, "node-pvar-components")) {
            if (node.equals(String.valueOf(r.get("NODE_ID")))) {
                out.put(String.valueOf(r.get("CHILD")), new com.ash.drishti.banking.compute.var.ParametricVar.Component(num(r.get("MU")),
                        num(r.get("SIGMA")), num(r.get("COV")), num(r.get("RHO")), num(r.get("COMPONENT_PVAR")), num(r.get("COMPONENT_PES")),
                        num(r.get("STANDALONE_PVAR")), num(r.get("INCREMENTAL_PVAR"))));
            }
        }
        return out;
    }

    /** A position part's parametric component from the engine and the host's size of it (its market value, NaN without one). */
    record PositionComponent(com.ash.drishti.banking.compute.var.ParametricVar.Component component, double size) {}

    /**
     * The parametric components of a leaf node's positions (the contributions' parametric columns, R2 lane G part 6): the host's parts
     * ({@link #hostPositions}) measured by the engine's {@code scope-pcomponents} against the node's own fit, keyed by position id.
     */
    Map<String, PositionComponent> pPositionComponents(Principal p, LocalDate date, String currency, String node) {
        VarService svc = service.get();
        if (svc == null) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the VaR service is not configured here: the parts are answered nowhere");
        }
        EngineScopeBook book = index(p, date, currency);
        ScopeResolver.Resolution res = resolve(p, book, "NODE:" + node, date);
        HostPositions hp = hostPositions(p, svc, book, res, date, currency, false);   // every position uncut: the rows are kept on the host
        Map<String, PositionComponent> out = new LinkedHashMap<>();
        if (hp.parts().isEmpty()) {
            return out;
        }
        Map<String, Object> params = params(dateWindow(), currency);
        params.put("rows", ordinals(res.set()));
        params.put("node", node);
        List<Integer> all = new ArrayList<>();
        for (List<Integer> r : hp.rows()) {
            all.addAll(r);
            all.add(-1);
        }
        params.put("parts", all);
        for (Map<String, Object> r : rows(ask(p, List.of("scope-pcomponents"), params, Map.of("date", date.toString())), "scope-pcomponents")) {
            VarViews.Part pt = hp.parts().get(((Number) r.get("PART")).intValue());
            out.put(pt.key(), new PositionComponent(new com.ash.drishti.banking.compute.var.ParametricVar.Component(num(r.get("MU")),
                    num(r.get("SIGMA")), num(r.get("COV")), num(r.get("RHO")), num(r.get("COMPONENT_PVAR")), num(r.get("COMPONENT_PES")),
                    num(r.get("STANDALONE_PVAR")), num(r.get("INCREMENTAL_PVAR"))), pt.size()));
        }
        return out;
    }

    /**
     * Every node's parametric figures through a lens (a horizon or the stress set: {@code node-pvar} on the lens's vectors, the configured
     * confidences, the date's window), keyed by node id; the 1-day normal lens is {@link #parametric(Principal, LocalDate, String, int,
     * double, double, com.ash.drishti.banking.compute.var.ParametricVar.Settings)}.
     */
    Map<String, Parametric> parametric(Principal p, LocalDate date, String currency, com.ash.drishti.banking.compute.var.VarLens lens,
            com.ash.drishti.banking.compute.var.ParametricVar.Settings settings) {
        Map<String, Object> params = params(dateWindow(), currency);
        params.put("stressed", lens.stressed());
        params.put("horizon", lens.tenDay() ? "10d" : "1d");
        params.put("ten-day-method", lens.method() == com.ash.drishti.banking.compute.var.VarLens.Method.SUM ? "sum" : "sqrt10");
        lensConfidences(params, lens);
        return parametricRows(ask(p, List.of("node-pvar"), params, Map.of("date", date.toString())), lens.confidence(), lens.esConfidence(),
                settings);
    }

    /** The rows of a basket scope (ordinals of the engine's index, the viewer's), what {@code within-rows} names. */
    List<Integer> basketRows(Principal p, String scope, LocalDate date, String currency) {
        return ordinals(resolve(p, index(p, date, currency), scope, date).set());
    }

    /**
     * Every node's parametric figures of a basket's own tree ({@code node-pvar} with {@code within-rows}: the normal fit of each node's
     * part of the basket's rows, a node it is not in left out), through a lens ({@code null}: the offered one), keyed by node id.
     */
    Map<String, Parametric> parametricWithin(Principal p, LocalDate date, String currency, com.ash.drishti.banking.compute.var.VarLens lens,
            com.ash.drishti.banking.compute.var.ParametricVar.Settings settings, List<Integer> within) {
        VarService svc = service.get();
        com.ash.drishti.banking.compute.var.VarLens dl = svc.props().defaultLens();
        com.ash.drishti.banking.compute.var.VarLens l = lens == null ? dl : lens;
        Map<String, Object> params = params(dateWindow(), currency);
        if (!l.equals(dl)) {
            lensParams(params, l);
        }
        params.put("within-rows", within);
        return parametricRows(ask(p, List.of("node-pvar"), params, Map.of("date", date.toString())), l.confidence(), l.esConfidence(), settings);
    }

    /** A node's parts' matrix through the engine: the parts' keys and labels in the in-tree order, {covariance, correlation}, the algebra. */
    record PMatrix(List<String> keys, List<String> labels, double[][][] cm, boolean truncated, String engine) {}

    /**
     * The parametric matrix of a node's child nodes (the contributions' {@code matrix=true}): the first {@code max} parts in the hierarchy's
     * order, each the child's rows in the scope, from the engine's {@code scope-pmatrix}.
     */
    PMatrix pMatrix(Principal p, String scope, LocalDate date, String ccy, int max) {
        VarService svc = service.get();
        String currency = VarCurrencies.normalise(ccy);
        EngineScopeBook book = index(p, date, currency);
        ScopeResolver.Resolution res = resolve(p, book, scope, date);
        List<String> kids = res.node() == null ? List.of() : book.children.getOrDefault(res.node(), List.of());
        Map<String, Object> params = params(dateWindow(), currency);
        List<String> keys = new ArrayList<>();
        List<String> allLabels = new ArrayList<>();
        List<String> shown;
        boolean truncated;
        List<Integer> all = new ArrayList<>();
        if (kids.isEmpty() && res.node() != null) {                   // a leaf node: its parts are positions (lane G part 6), scope-pmatrix's parts
            HostPositions hp = hostPositions(p, svc, book, res, date, currency, false);
            if (hp.parts().size() < 2) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "matrix=true needs a scope with parts (" + res.canonical() + " has " + hp.parts().size() + ")");
            }
            truncated = hp.parts().size() > max;
            for (int i = 0; i < hp.parts().size(); i++) {
                keys.add(hp.parts().get(i).key());
                allLabels.add(hp.parts().get(i).label());
                if (i < max) {
                    all.addAll(hp.rows().get(i));
                    all.add(-1);
                }
            }
            shown = keys.subList(0, Math.min(max, keys.size()));
            params.put("parts", all);
            params.put("part-nodes", "");
        } else {
            if (kids.size() < 2) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "matrix=true needs a scope with parts (" + res.canonical() + " has " + kids.size() + ")");
            }
            truncated = kids.size() > max;
            shown = truncated ? kids.subList(0, max) : kids;
            com.ash.drishti.banking.compute.var.Cells.Names names = svc.loader().names(date, svc.hierarchies());
            List<String> labels = new ArrayList<>();
            for (String c : shown) {
                all.addAll(ordinals(book.members(c).and(res.set())));
                all.add(-1);
                labels.add(nodeName(book, names, c));
            }
            keys.addAll(kids);
            allLabels.addAll(labels);
            for (String c : kids.subList(shown.size(), kids.size())) {
                allLabels.add(nodeName(book, names, c));
            }
            params.put("parts", all);
            params.put("part-nodes", String.join(",", shown));
        }
        EngineAnswer a = ask(p, List.of("scope-pmatrix"), params, Map.of("date", date.toString()));
        int k = shown.size();
        double[][][] cm = new double[2][k][k];
        String engine = null;
        int n = 0;
        for (Map<String, Object> r : rows(a, "scope-pmatrix")) {
            int i = ((Number) r.get("I")).intValue();
            int j = ((Number) r.get("J")).intValue();
            cm[0][i][j] = num(r.get("COVARIANCE"));
            cm[1][i][j] = num(r.get("CORRELATION"));
            engine = String.valueOf(r.get("ENGINE"));
            n++;
        }
        if (n != k * k) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " answered " + n + " cells of the " + k + " x " + k
                    + " matrix of " + res.canonical() + missing(a));
        }
        return new PMatrix(keys, allLabels, cm, truncated, engine);
    }

}
