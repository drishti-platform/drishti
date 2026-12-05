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
import com.ash.drishti.banking.compute.var.VarLens;
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.kernel.api.services.EngineAnswer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The matured-items switch on the engine path (i9a V3; modules/banking/guides/VAR_GUIDE.md, "Matured items"): which matured records a scope holds
 * (Drishti's own facts: the matured records' book, the scope grammar over it, the viewer's rows) and the scope's figures with them added
 * (the market-risk engine's {@code scope-var} and {@code scope-path} with {@code matured}, and {@code matured-rows} for a scope that is
 * not a node, the ordinals of its {@code scope-matured-index} the host resolved). The official figures are asked in their own request:
 * the engine's params apply to every output of a request. Never the official figure.
 */
final class VarEngineMatured {

    /** Said when the switch is asked on the stress set (the in-tree word). */
    static final String STRESSED = "stressed VaR revalues today's positions: matured items are not added to it";

    /**
     * What the switch adds to one scope: the matured records found ({@code found}, their counts by the grain they came in), the engine
     * params that ask for the figures with them ({@code params}; null when none are added), and why none are ({@code why}, null otherwise).
     */
    record Switch(VarService.MaturedOf found, Map<String, Object> params, String why) {
        boolean added() {
            return params != null;
        }
    }

    /** A scope's figures with its matured items: the switch, the engine's VaR and ES (NaN when none were added). */
    record Measured(Switch sw, double var, double es) {
        boolean added() {
            return sw.added() && !Double.isNaN(var);
        }
    }

    private final VarService svc;
    private final VarEngineAsk engine;

    VarEngineMatured(VarService svc, VarEngineAsk engine) {
        this.svc = svc;
        this.engine = engine;
    }

    /**
     * The matured records of {@code scope} (canonical text; {@code node} its node id when it is one whole) and the engine params that
     * add them: {@code matured}, and for a scope that is not a node the {@code matured-rows} (its records' ordinals of the engine's
     * {@code scope-matured-index}, found by trade id). None added: the date kept none, the scope holds none, or the switch cannot say yes.
     */
    Switch of(Principal p, String scope, String node, VarLens lens, LocalDate date, String currency) {
        VarService.MaturedOf f = svc.maturedOf(p, scope, date);
        if (lens != null && lens.stressed()) {
            return new Switch(new VarService.MaturedOf(0, 0, List.of(), f.grain(), STRESSED), null, STRESSED);
        }
        if (f.why() != null || f.items() == 0) {
            return new Switch(f, null, f.why());
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("matured", true);
        if (node == null) {
            Map<String, Integer> at = new HashMap<>();
            EngineAnswer a = engine.ask(p, List.of("scope-matured-index"), VarEngineAsk.params(engine.dateWindow(), currency),
                    Map.of("date", date.toString()));
            for (Map<String, Object> r : VarEngineAsk.rows(a, "scope-matured-index")) {
                at.put(String.valueOf(r.get("TRADE_ID")), ((Number) r.get("ORDINAL")).intValue());
            }
            List<Integer> rows = new ArrayList<>(f.tradeIds().size());
            for (String id : f.tradeIds()) {
                Integer o = at.get(id);
                if (o == null) {
                    throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + VarEngineAsk.ENGINE + " lists no matured record " + id
                            + " on " + date + " that the host's matured records hold");
                }
                rows.add(o);
            }
            params.put("matured-rows", rows);
        }
        return new Switch(f, params, null);
    }

    /**
     * The scope's VaR and ES with its matured items, from the engine's {@code scope-var} ({@code rows} the scope's ordinals of
     * {@code scope-index}, through {@code lens}; null: the offered one). A refusal of the engine (more than 1% of the date's records, no
     * FX for them) comes back as the switch's {@code why}, as in-tree: the figure stays the official one.
     */
    Measured measure(Principal p, String scope, String node, List<Integer> rows, VarLens lens, LocalDate date, String currency) {
        Switch sw = of(p, scope, node, lens, date, currency);
        if (!sw.added()) {
            return new Measured(sw, Double.NaN, Double.NaN);
        }
        Map<String, Object> params = VarEngineAsk.params(engine.dateWindow(), currency);
        params.put("rows", rows);
        params.put("node", node == null ? "" : node);
        if (lens != null && !lens.equals(svc.props().defaultLens())) {
            engine.lensParams(params, lens);
        }
        params.putAll(sw.params());
        try {
            List<Map<String, Object>> r = VarEngineAsk.rows(engine.ask(p, List.of("scope-var"), params, Map.of("date", date.toString())), "scope-var");
            if (r.isEmpty()) {
                return new Measured(new Switch(sw.found(), null, null), Double.NaN, Double.NaN);
            }
            return new Measured(sw, VarEngineAsk.num(r.get(0).get("VAR")), VarEngineAsk.num(r.get(0).get("ES")));
        } catch (DrishtiException e) {
            if (e.errorCode() != ErrorCode.ENGINE_BLOCKED || !engine.running()) {
                throw e;
            }
            return new Measured(new Switch(new VarService.MaturedOf(0, 0, List.of(), sw.found().grain(), e.getMessage()), null, e.getMessage()),
                    Double.NaN, Double.NaN);
        }
    }

    /** The headline's / the path's {@code matured} block: the figure with the matured items beside the official one, the label, or why none are added. */
    static Map<String, Object> block(Switch sw, double var, double es, long officialVar, long officialEs) {
        VarService.MaturedOf f = sw.found();
        boolean added = sw.added() && !Double.isNaN(var);
        long v = added ? VarViews.round(var) : officialVar;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("included", true);
        m.put("grain", f.grain());
        m.put("positions", f.positions());
        m.put("trades", f.trades());
        m.put("items", f.items());
        m.put("label", VarMaturedSwitch.label(f.positions(), f.trades()));
        m.put("var", v);
        m.put("es", added ? VarViews.round(es) : officialEs);
        m.put("officialVar", officialVar);
        m.put("officialEs", officialEs);
        m.put("difference", v - officialVar);
        if (sw.why() != null) {
            m.put("why", sw.why());
        }
        m.put("note", VarMaturedSwitch.NOT_OFFICIAL);
        return m;
    }

    /** A tree row's cell: the node's VaR and ES with its matured items and what they add; null when none are in the node. */
    static Map<String, Object> cell(Measured m, long officialVar) {
        if (!m.added()) {
            return null;
        }
        VarService.MaturedOf f = m.sw().found();
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("var", VarViews.round(m.var()));
        c.put("es", VarViews.round(m.es()));
        c.put("add", VarViews.round(m.var()) - officialVar);
        c.put("positions", f.positions());
        c.put("trades", f.trades());
        c.put("label", VarMaturedSwitch.label(f.positions(), f.trades()));
        return c;
    }
}
