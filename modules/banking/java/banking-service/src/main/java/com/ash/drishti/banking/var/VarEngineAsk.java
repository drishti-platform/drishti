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
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.kernel.api.services.EngineAnswer;
import com.ash.drishti.kernel.api.services.EngineTable;
import com.ash.drishti.kernel.api.services.Engines;
import com.ash.drishti.kernel.api.services.Kernel;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.env.Environment;

/** The one place a VaR route asks the market-risk engine: the collaborators, the ask, the rows read from an answer, the request parameters, the scope index and resolver, and the small value helpers. Base of the VarEngine* chain (Ask, Parametric, Headline, History, WhatIf, Path); VarEnginePath is the one bean. */
abstract class VarEngineAsk {

    /** The engine's id (config/engines/market-risk.yaml). */
    public static final String ENGINE = "market-risk";

    // the collaborators, each resolved once at first use (a bean lookup per ask or per tree row cost more than the ask itself); a
    // collaborator not made (yet) is looked up again on the next use
    final org.springframework.util.function.SingletonSupplier<Engines> engines;
    final Environment env;
    /** The saved and system baskets and captures (Drishti's, kept); the in-tree engine half is not asked for a figure. */
    final org.springframework.util.function.SingletonSupplier<VarService> service;

    /** The limit status words (within, near, breach) of a use: the banking module's configured rule. */
    final org.springframework.util.function.SingletonSupplier<com.ash.drishti.banking.RiskLimits> limits;

    VarEngineAsk(ObjectProvider<Engines> engines, Environment env, ObjectProvider<VarService> service,
            ObjectProvider<com.ash.drishti.banking.RiskLimits> limits) {
        this.engines = org.springframework.util.function.SingletonSupplier.of(engines::getIfAvailable);
        this.env = env;
        this.service = org.springframework.util.function.SingletonSupplier.of(service::getIfAvailable);
        this.limits = org.springframework.util.function.SingletonSupplier.of(limits::getIfAvailable);
    }

    /** What readiness waits for of the engine (i9a heap A1): its preparation at start or of a new date, in words; null when nothing. */
    public String preparing() {
        Engines e = engines.get();
        return e == null ? null : e.preparing(ENGINE);
    }

    /** Whether the engine runs here (what a consumer's {@code on()} says on the engine path). */
    public boolean running() {
        Engines e = engines.get();
        return e != null && e.running(ENGINE);
    }

    static double num(Object o) {
        return o instanceof Number n ? n.doubleValue() : Double.NaN;
    }

    static Long whole(double x) {
        return Double.isFinite(x) ? Math.round(x) : null;
    }

    static Map<String, Object> scenarioRow(List<String> dates, int j, int rank, double pnl) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rank", rank);
        m.put("index", j);
        m.put("date", dates.get(j));
        m.put("pnl", VarViews.round(pnl));
        return m;
    }

    static List<Integer> ordinals(com.ash.drishti.compute.vector.OrdinalSet set) {
        List<Integer> rows = new ArrayList<>(set.size());
        set.forEach(rows::add);
        return rows;
    }

    static double[] doubles(Object list) {
        if (list instanceof double[] d) {
            return d;
        }
        java.util.Collection<?> c = list instanceof java.util.Collection<?> l ? l : List.of();
        double[] out = new double[c.size()];
        int i = 0;
        for (Object o : c) {
            out[i++] = ((Number) o).doubleValue();
        }
        return out;
    }

    static int[] ints(Object list) {
        double[] d = doubles(list);
        int[] out = new int[d.length];
        for (int i = 0; i < d.length; i++) {
            out[i] = (int) d[i];
        }
        return out;
    }


    /** The window a headline's figures are on: the asked one cut to the date's, or the date's (0: the whole set). */
    int window(String window) {
        int dateWindow = dateWindow();
        int asked = window == null || window.isBlank() || window.equalsIgnoreCase("all") ? 0 : Integer.parseInt(window.trim());
        return dateWindow == 0 ? asked : asked == 0 || asked > dateWindow ? dateWindow : asked;
    }


    static Map<String, Object> params(int window, String currency) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("window", window);
        params.put("currency", currency);
        return params;
    }

    /** The date's configured window ({@code drishti.module.banking.var.window}: a number, or {@code all}, 0). */
    int dateWindow() {
        String v = env.getProperty("drishti.module.banking.var.window", "250").trim();
        return v.equalsIgnoreCase("all") ? 0 : Integer.parseInt(v);
    }


    // ------------------------------------------------------------------------------------------------------------- scopes (EN-68)

    /**
     * The engine's index of a date as the host's resolver reads it: one ask of the index outputs (the host's answer cache answers it
     * after the first), shaped once per answer into an {@link EngineScopeBook} kept with the answer in the host's cache (its key carries
     * the inputs' data versions and the caller's visibility: a new load or another viewer's rows is another book, never this one).
     */
    EngineScopeBook index(Principal p, LocalDate date, String currency) {
        // once per request: a route (and the screen's blocks it adds: the parametric figures, the node's name) reads one index of the
        // date, kept on the request (never beyond it, never another person's)
        org.springframework.web.context.request.RequestAttributes request = org.springframework.web.context.request.RequestContextHolder
                .getRequestAttributes();
        String held = "drishti.var.engine-index|" + (p == null ? "" : p.user() + "|" + p.roles()) + "|" + date + "|" + currency;
        if (request != null && request.getAttribute(held, org.springframework.web.context.request.RequestAttributes.SCOPE_REQUEST)
                instanceof EngineScopeBook b) {
            return b;
        }
        EngineScopeBook b = indexAsked(p, date, currency);
        if (request != null) {
            request.setAttribute(held, b, org.springframework.web.context.request.RequestAttributes.SCOPE_REQUEST);
        }
        return b;
    }

    EngineScopeBook indexAsked(Principal p, LocalDate date, String currency) {
        EngineAnswer a = ask(p, List.of("scope-index", "scope-positions", "scope-position-values", "scope-nodes", "scope-words",
                "scope-limits"), params(dateWindow(), currency), Map.of("date", date.toString()));
        EngineTable idx = a.table("scope-index");
        if ((idx == null || idx.rows() == 0) && !a.missing().isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + ENGINE + " has no rows on " + date + missing(a));
        }
        return a.shaped("var.scope-book", EngineScopeBook::new);
    }

    /** The scope as the in-tree route resolves it: the grammar, the system and saved baskets and captures are Drishti's. */
    ScopeResolver.Resolution resolve(Principal p, EngineScopeBook book, String scope, LocalDate date) {
        VarService svc = service.get();
        ScopeExpr parsed;
        ScopeResolver.Resolution res;
        try {
            parsed = ScopeExpr.parse(scope, book.words.keySet());
            res = new ScopeResolver(book, definitions(svc, p, date, book), book.words).resolve(scope);
        } catch (IllegalArgumentException e) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, e.getMessage());
        }
        if (parsed instanceof ScopeExpr.Ref one && one.word().equals("PORT") && res.unknown().contains(one.toString())) {
            throw new DrishtiException(ErrorCode.VAR_SYSTEM_BASKET_UNKNOWN, "no system basket " + one.arg() + " on " + date
                    + ": PORT <GO> lists the system baskets (VAR_GUIDE.md section 5.7)");
        }
        if (svc != null && parsed.refs().stream().anyMatch(r -> r.word().equals("CPTY")) && svc.access().masked(p, "COUNTERPARTY")) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "the counterparty is masked for your role: a scope may not select trades by it");
        }
        return res;
    }

    static ScopeResolver.Definitions definitions(VarService svc, Principal p, LocalDate date, EngineScopeBook book) {
        return new ScopeResolver.Definitions() {
            @Override
            public Optional<String> portfolio(String id) {
                if (svc == null) {
                    return Optional.empty();
                }
                VarDate.Portfolio pf = svc.saved().system().portfolios(date, book.basketLimits).get(id);
                return pf == null ? Optional.empty() : Optional.of(pf.scope());
            }

            @Override
            public Optional<String> basket(String name) {
                return p == null || svc == null ? Optional.empty() : svc.saved().basket(p, name).map(b -> String.valueOf(b.get("scope")));
            }

            @Override
            public Optional<String> capture(String id) {
                return p == null || svc == null ? Optional.empty() : svc.saved().capture(p, id).map(c -> {
                    List<String> members = svc.members(c);
                    return members.isEmpty() ? "TRD:NONE" : "TRD:" + String.join(",", members);
                });
            }
        };
    }

    EngineAnswer ask(Principal p, List<String> outputs, Map<String, Object> params, Map<String, String> snapshot) {
        Engines e = engines.get();
        if (e == null || !e.running(ENGINE)) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " is not running here (drishti-risk-market in "
                    + "lib/engines and config/engines/market-risk.yaml); the VaR routes answer nothing on the engine path without it");
        }
        try {
            return e.ask(p, ENGINE, outputs, params, snapshot);
        } catch (Kernel.Refused r) {
            if ("ENG-3006".equals(r.code())) {                          // the engine refuses a date whose vectors are of another scenario set
                throw new DrishtiException(ErrorCode.VAR_INCONSISTENT_DATE, r.getMessage());
            }
            throw new DrishtiException(r.status() == 403 ? ErrorCode.FORBIDDEN : ErrorCode.ENGINE_BLOCKED, r.getMessage());
        }
    }

    /**
     * A table's rows by column name, for a route that shapes a few rows of a small table (a scope's own figures, a what-if, a backtest);
     * a node or a position of a large table is read in place ({@link EngineTable#find}, the shaped values of the answer).
     */
    static List<Map<String, Object>> rows(EngineAnswer answer, String table) {
        EngineTable t = answer.table(table);
        if (t == null) {
            return new ArrayList<>();
        }
        List<String> names = t.columns();
        List<Map<String, Object>> out = new ArrayList<>(t.rows());
        for (int r = 0; r < t.rows(); r++) {
            Map<String, Object> rm = new LinkedHashMap<>();
            for (String c : names) {
                rm.put(c, t.value(c, r));
            }
            out.add(rm);
        }
        return out;
    }

    /** One row by its key, read in place (the answer's index by that column, kept with it), as a map; null when there is none. */
    static Map<String, Object> row(EngineAnswer answer, String table, String keyColumn, String key) {
        EngineTable t = answer.table(table);
        int r = t == null ? -1 : t.find(keyColumn, key);
        if (r < 0) {
            return null;
        }
        Map<String, Object> rm = new LinkedHashMap<>();
        for (String c : t.columns()) {
            rm.put(c, t.value(c, r));
        }
        return rm;
    }

    static String missing(EngineAnswer a) {
        return a.missing().isEmpty() ? "" : " (not found: " + a.missing() + ")";
    }

    /** The engine's lens words for a request: the stress set, the horizon, the 10-day method and the offered confidences (i9a V1). */
    void lensParams(Map<String, Object> params, com.ash.drishti.banking.compute.var.VarLens lens) {
        params.put("stressed", lens.stressed());
        params.put("horizon", lens.tenDay() ? "10d" : "1d");
        params.put("ten-day-method", lens.method() == com.ash.drishti.banking.compute.var.VarLens.Method.SUM ? "sum" : "sqrt10");
        lensConfidences(params, lens);
    }

    /** A lens's confidences when they are not the configured ones (an offered confidence, lane G part 6): the engine's lens-* params. */
    void lensConfidences(Map<String, Object> params, com.ash.drishti.banking.compute.var.VarLens lens) {
        VarService svc = service.get();
        com.ash.drishti.banking.compute.var.VarLens d = svc == null ? null : svc.props().defaultLens();
        if (d == null || lens.confidence() != d.confidence()) {
            params.put("lens-confidence", lens.confidence());
        }
        if (d == null || lens.esConfidence() != d.esConfidence()) {
            params.put("lens-es-confidence", lens.esConfidence());
        }
    }
}
