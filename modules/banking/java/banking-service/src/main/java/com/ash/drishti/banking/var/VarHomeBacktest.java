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
import com.ash.drishti.kernel.api.home.HomeTable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * {@code home_backtest} (DATE, PNL, VAR): the firm's official history rows, the day's hypothetical P&amp;L against the day's VaR, as the VaR
 * service's history view answers them for the person (backtest light's input; the light itself is the fragment's).
 */
@Component
final class VarHomeBacktest implements HomeTable {

    private final VarService svc;
    private final VarViews views;
    private final VarEnginePath engine;

    VarHomeBacktest(VarService svc, VarViews views, VarEnginePath engine) {
        this.svc = svc;
        this.views = views;
        this.engine = engine;
    }

    @Override
    public String name() {
        return "home_backtest";
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> rows(Context c) {
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Object> history = history(c);
        for (Object r : history.get("rows") instanceof List<?> l ? l : List.of()) {
            Map<String, Object> m = (Map<String, Object>) r;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("DATE", m.get("date"));
            row.put("PNL", m.get("pnl"));
            row.put("VAR", m.get("var"));
            out.add(row);
        }
        return out;
    }

    /** The firm's history as the person may read it (in-tree or the engine route); empty when the engine
     * is off or has none for the day; any other refusal propagates coded. */
    Map<String, Object> history(Context c) {
        boolean viaEngine = engine.consumers();                  // R2: the family switch var.consumers.route
        if (viaEngine ? !engine.running() : !svc.running()) {
            return Map.of();
        }
        try {
            if (viaEngine) {                                      // the scope history route proven equal to in-tree (RiskSideBySideTest)
                com.ash.drishti.banking.compute.var.VarLens l = svc.props().defaultLens();
                return engine.history(c.person(), "BANK", c.today(), null, n -> views.lensNote(l, n, null));
            }
            return views.history(c.person(), "BANK", c.today());
        } catch (DrishtiException e) {
            if (e.errorCode() == ErrorCode.ENTITY_NOT_FOUND || e.errorCode() == ErrorCode.FORBIDDEN) {
                return Map.of();                                  // no history for the date, or none the person may see: an empty panel
            }
            throw e;                                              // any other refusal (DRS-1022 engine blocked, ...) reaches the caller, coded
        } catch (RuntimeException e) {                            // an uncoded failure is carried as a coded "not available: <reason>"
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "home backtest not available: " + e.getMessage(), e);
        }
    }

    /**
     * {@code home_backtest_summary}: one row, the engine's own backtest of the firm's history as the person reads it: DAYS, EXCEPTIONS, LIGHT
     * (green, amber, red: the engine's), KUPIEC_P, TONE (the light's), STRIP (each day {@code 0}, or {@code 1} for an exception, oldest first: the
     * tick strip the console draws) and NOTE. No row when there is no history.
     */
    @Component
    static final class Summary implements HomeTable {

        private final VarHomeBacktest backtest;

        Summary(VarHomeBacktest backtest) {
            this.backtest = backtest;
        }

        @Override
        public String name() {
            return "home_backtest_summary";
        }

        @Override
        @SuppressWarnings("unchecked")
        public List<Map<String, Object>> rows(Context c) {
            Map<String, Object> h = backtest.history(c);
            List<?> days = h.get("rows") instanceof List<?> l ? l : List.of();
            if (days.isEmpty()) {
                return List.of();
            }
            StringBuilder strip = new StringBuilder();
            for (Object r : days) {
                strip.append(strip.length() == 0 ? "" : " ").append(Boolean.TRUE.equals(((Map<String, Object>) r).get("exception")) ? "1" : "0");
            }
            Map<String, Object> bt = h.get("backtest") instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
            Object light = bt.get("light");
            Object p = bt.get("kupiecPValue");
            Object x = bt.get("exceptions");
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("DAYS", bt.getOrDefault("days", days.size()));
            row.put("EXCEPTIONS", x);
            row.put("LIGHT", light);
            row.put("KUPIEC_P", p);
            row.put("TONE", "green".equals(light) ? "ok" : "amber".equals(light) ? "warn" : "red".equals(light) ? "bad" : "muted");
            row.put("STRIP", strip.toString());
            row.put("NOTE", (x == null ? "" : x + " exceptions in " + days.size() + " days") + (p instanceof Number n ? " · Kupiec p " + String.format(java.util.Locale.ROOT, "%.2f", n.doubleValue()) : "")
                    + (h.get("mode") == null ? "" : " · " + h.get("mode")));
            return List.of(row);
        }
    }
}
