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
import com.ash.drishti.kernel.api.services.Kernel;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** The pre-deal what-if through the engine. */
abstract class VarEngineWhatIf extends VarEngineHistory {

    VarEngineWhatIf(ObjectProvider<Engines> engines, Environment env, ObjectProvider<VarService> service,
            ObjectProvider<com.ash.drishti.banking.RiskLimits> limits) {
        super(engines, env, service, limits);
    }

    /**
     * A pre-deal what-if through the engine ({@code POST /what-if}): the engine's {@code what-if} on a node's stored aggregate, each item's
     * vector supplied by the host (a copy of a booked trade's or any scope's summed P&amp;L, {@code scope-var}, or a P&amp;L priced
     * elsewhere), its factor applied by the engine; shaped as the in-tree route ({@code before}, {@code after}, {@code change},
     * {@code items}, {@code limit}). A scope that is not a node is its row set ({@code rows}, summed as scope-var sums it; a system
     * basket's own limit); a currency other than USD (the engine's vectors are USD) is answered in-tree for now, said in one sentence.
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> whatIf(Principal p, Map<String, Object> body, LocalDate date) {
        if (date == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path needs the business date: give asOf");
        }
        VarService svc = service.get();
        if (svc == null) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the VaR service is not configured here: the what-if is answered nowhere");
        }
        String scope = body.get("scope") == null ? "" : String.valueOf(body.get("scope")).trim();
        if (scope.isEmpty()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a what-if names its scope: {\"scope\": \"DESK:RATES\", \"items\": [{\"copyOf\": \"MX-30000121\", \"factor\": -1}]}");
        }
        String currency = VarCurrencies.normalise(body.get("ccy") == null ? null : String.valueOf(body.get("ccy")));
        if (!currency.equals("USD")) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path answers a what-if in USD for now: ask " + currency + " in-tree (path=in-tree)");
        }
        List<Map<String, Object>> asked = body.get("items") instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
        if (asked.isEmpty() || asked.size() > 50) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "a what-if has 1 to 50 items: [{\"copyOf\": <a booked trade>, \"factor\": 1}]");
        }
        int window = dateWindow();
        EngineScopeBook book = index(p, date, currency);
        ScopeResolver.Resolution res = resolve(p, book, scope, date);
        if (res.node() == null && res.set().isEmpty()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, res.canonical() + " holds no trades on " + date + ": nothing to add the items to");
        }
        List<Map<String, Object>> trades = new ArrayList<>();
        for (Map<String, Object> it : asked) {
            String from = it.get("copyOf") == null ? "" : String.valueOf(it.get("copyOf")).trim();
            boolean priced = it.get("pnl") instanceof List<?>;
            if (from.isEmpty() && !priced) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "a what-if item is a copy of a booked trade, {\"copyOf\": \"MX-30000121\", \"factor\": 1}, "
                        + "or a P&L priced elsewhere, {\"label\": \"new swap\", \"pnl\": [one per scenario day], \"factor\": 1}");
            }
            double f;
            try {
                f = it.get("factor") instanceof Number n ? n.doubleValue() : it.get("factor") == null ? 1.0 : Double.parseDouble(String.valueOf(it.get("factor")));
            } catch (NumberFormatException e) {
                f = Double.NaN;
            }
            if (!Double.isFinite(f)) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "a what-if factor is a finite number (-1: the unwind), not " + it.get("factor"));
            }
            List<Double> v = new ArrayList<>();
            if (priced) {
                for (Object x : (List<?>) it.get("pnl")) {
                    if (!(x instanceof Number n) || !Double.isFinite(n.doubleValue())) {
                        throw new DrishtiException(ErrorCode.BAD_REQUEST, "what-if item " + (it.get("label") == null ? "" : it.get("label") + " ")
                                + "has a P&L that is not a number on scenario day " + (v.size() + 1));
                    }
                    v.add(n.doubleValue());
                }
                from = it.get("label") == null ? "a trade priced elsewhere" : String.valueOf(it.get("label"));
            } else {
                String text = from.contains(":") ? from : "TRD:" + from;
                ScopeResolver.Resolution t = resolve(p, book, text, date);
                if (t.set().isEmpty()) {
                    throw new DrishtiException(ErrorCode.BAD_REQUEST, text + " has no P&L vector on " + date);
                }
                Map<String, Object> cp = params(window, currency);
                cp.put("rows", ordinals(t.set()));
                cp.put("node", t.node() == null ? "" : t.node());
                List<Map<String, Object>> cr = rows(ask(p, List.of("scope-var"), cp, Map.of("date", date.toString())), "scope-var");
                if (cr.isEmpty()) {
                    throw new DrishtiException(ErrorCode.BAD_REQUEST, text + " has no P&L vector on " + date);
                }
                for (double x : doubles(cr.get(0).get("PNL"))) {
                    v.add(x);
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("LABEL", it.get("label") == null ? (f == Math.rint(f) ? String.valueOf((long) f) : String.valueOf(f)) + " × " + from
                    : String.valueOf(it.get("label")));
            row.put("FACTOR", f);
            row.put("PNL", v);
            trades.add(row);
        }
        Map<String, Object> params = params(window, currency);
        if (res.node() != null) {
            params.put("node", res.node());
        } else {
            params.put("rows", ordinals(res.set()));                       // any other scope: its row set, summed as scope-var sums it
        }
        params.put("trades", trades);
        EngineAnswer a = ask(p, List.of("what-if"), params, Map.of("date", date.toString()));
        Map<String, Object> b = row(a, "what-if", "ROW", "BEFORE");
        Map<String, Object> af = row(a, "what-if", "ROW", "AFTER");
        if (b == null || af == null) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + ENGINE + " answered no what-if for " + res.canonical() + " on "
                    + date + missing(a));
        }
        double bv = num(b.get("VAR"));
        double av = num(af.get("VAR"));
        Map<String, Object> before = new LinkedHashMap<>();
        Map<String, Object> after = new LinkedHashMap<>();
        Map<String, Object> change = new LinkedHashMap<>();
        before.put("var", whole(bv));
        after.put("var", whole(av));
        change.put("var", whole(num(af.get("INCREMENTAL_VAR"))));
        before.put("es", whole(num(b.get("ES"))));
        after.put("es", whole(num(af.get("ES"))));
        change.put("es", whole(num(af.get("ES")) - num(b.get("ES"))));
        before.put("stressedVar", whole(num(b.get("STRESSED_VAR"))));
        after.put("stressedVar", whole(num(af.get("STRESSED_VAR"))));
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> r : rows(a, "what-if")) {
            String id = String.valueOf(r.get("ROW"));
            if (!id.startsWith("TRADE:")) {
                continue;
            }
            Map<String, Object> x = new LinkedHashMap<>();
            x.put("label", id.substring("TRADE:".length()));
            x.put("factor", num(r.get("FACTOR")));
            x.put("standaloneVar", whole(num(r.get("VAR"))));
            x.put("incrementalVar", whole(num(r.get("INCREMENTAL_VAR"))));
            x.put("incrementalAlone", whole(num(r.get("INCREMENTAL_ALONE"))));
            x.put("componentVar", whole(num(r.get("COMPONENT_VAR"))));
            items.add(x);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("scope", scope);
        out.put("canonical", res.canonical());
        out.put("businessDate", date.toString());
        out.put("currency", currency);
        out.put("confidence", svc.calc().confidence());
        out.put("esConfidence", svc.calc().esConfidence());
        out.put("before", before);
        out.put("after", after);
        out.put("change", change);
        out.put("items", items);
        String port = res.node() == null && res.canonical().startsWith("PORT:") ? res.canonical().substring(5) : null;   // a system basket's own limit
        double limit = res.node() != null ? book.nodeLimit(res.node()) : port != null ? book.basketLimits.getOrDefault(port, Double.NaN) : Double.NaN;
        if (Double.isNaN(limit) || limit == 0 || !svc.loader().limitBasis(date, res.node() != null ? res.node() : port).matches(svc.props().defaultLens())) {
            out.put("limit", null);
        } else {
            com.ash.drishti.banking.RiskLimits lim = java.util.Objects.requireNonNullElseGet(limits.get(), com.ash.drishti.banking.RiskLimits::defaults);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("limit", VarViews.round(limit));
            m.put("useBefore", bv / limit);
            m.put("useAfter", av / limit);
            m.put("statusBefore", lim.status(bv / limit));
            m.put("status", lim.status(av / limit));
            m.put("near", lim.limitNear());
            out.put("limit", m);
        }
        out.put("engine", ENGINE);
        out.put("varExact", av);
        out.put("path", "engine");
        return out;
    }

}
