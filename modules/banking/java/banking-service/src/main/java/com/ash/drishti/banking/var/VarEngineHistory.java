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

/** History, statistics and backtesting through the engine (official records and the replay). */
abstract class VarEngineHistory extends VarEngineParametric {

    VarEngineHistory(ObjectProvider<Engines> engines, Environment env, ObjectProvider<VarService> service,
            ObjectProvider<com.ash.drishti.banking.RiskLimits> limits) {
        super(engines, env, service, limits);
    }

    /** A node's name as the in-tree book names it: the reference entity's name of its value (VAR_GUIDE 15.14), else the engine's name. */
    /**
     * A scope's history through the engine ({@code GET /scope/history}, offered lens), the replay a scope without official records gets
     * in-tree: the engine's {@code scope-backtest} (the newest {@code history-days} scenario P&amp;Ls of the scope's rows against its VaR
     * of the date, each day tested against the VaR before it; in-sample) and {@code scope-scenarios} (the days' dates), shaped as the
     * in-tree route shapes them: {@code currency}, {@code lens}, {@code mode: replay}, {@code note}, {@code backtest}, {@code rows}. A node
     * with official records (two days or more) that the caller sees whole is answered from them ({@code mode: official}): the engine's
     * {@code official-history} and {@code official-backtest} over {@code var-history}, the published records (USD); a node with official
     * records in another currency is answered in-tree, said in one sentence.
     */
    public Map<String, Object> history(Principal p, String scope, LocalDate date, String ccy,
            java.util.function.IntFunction<Map<String, Object>> lens) {
        return history(p, scope, date, ccy, null, lens);
    }

    /** The engine's lens words for a request: the stress set, the horizon, the 10-day method and the offered confidences (i9a V1). */
    void lensParams(Map<String, Object> params, com.ash.drishti.banking.compute.var.VarLens lens) {
        params.put("stressed", lens.stressed());
        params.put("horizon", lens.tenDay() ? "10d" : "1d");
        params.put("ten-day-method", lens.method() == com.ash.drishti.banking.compute.var.VarLens.Method.SUM ? "sum" : "sqrt10");
        lensConfidences(params, lens);
    }

    /** True when the lens changes the vector the answer is read from: the 10-day horizon or the stress set (another confidence does not). */
    static boolean reshapes(com.ash.drishti.banking.compute.var.VarLens lens) {
        return lens != null && (lens.stressed() || lens.tenDay());
    }

    /**
     * {@link #history(Principal, String, LocalDate, String, java.util.function.IntFunction)} through a lens (i9a V1, the in-tree
     * {@code VarViews.history} of a lens): at the 10-day horizon or on the stress set the engine's {@code scope-backtest} replays the
     * newest {@code history-days} entries of the lens's vector (a 10-day window labelled with its last day) against the lens's VaR and ES
     * and counts no exception ({@code backtest.applicable} false, the reason in words); the stress set's answer carries the
     * {@code stressAverage} of the node's official records. Another confidence on the 1-day normal set is answered by the default
     * backtest (the Basel light is defined at the configured confidence), as in-tree.
     */
    public Map<String, Object> history(Principal p, String scope, LocalDate date, String ccy, com.ash.drishti.banking.compute.var.VarLens through,
            java.util.function.IntFunction<Map<String, Object>> lens) {
        boolean lensed = reshapes(through);
        if (date == null) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path needs the business date: give asOf");
        }
        VarService svc = service.get();
        if (svc == null) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the VaR service is not configured here: the history is answered nowhere");
        }
        String currency = VarCurrencies.normalise(ccy);
        int window = dateWindow();
        EngineScopeBook book = index(p, date, currency);
        ScopeResolver.Resolution res = resolve(p, book, scope, date);
        // a node's official records (two days or more) are its history, in-tree from its store, here from the engine's var-history (the
        // published records: USD, the one currency published); the replay otherwise, and when the caller does not see the whole node
        int stored = 0;
        if (res.node() != null && !lensed) {
            VarOfficialStore.NodeHistory h = svc.official().history(res.node(), date, svc.props().historyDays(), currency);
            stored = h == null ? 0 : h.dates().length;
            if (stored > 1 && !VarDate.USD.equals(currency)) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "the engine path reads the published official records (USD): " + res.canonical()
                        + " has official records in " + currency + " (" + stored + " days): ask it in-tree (path=in-tree)");
            }
        }
        boolean officialToo = stored > 1;
        Map<String, Object> params = params(window, currency);
        params.put("rows", ordinals(res.set()));
        params.put("node", res.node() == null ? "" : res.node());
        params.put("days", svc.props().historyDays());
        if (lensed) {
            lensParams(params, through);
        }
        EngineAnswer a = ask(p, officialToo ? List.of("scope-backtest", "official-history", "official-backtest") : List.of("scope-backtest"),
                params, Map.of("date", date.toString()));
        List<Map<String, Object>> r = rows(a, "scope-backtest");
        if (r.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + ENGINE + " answered no history for " + res.canonical() + " on "
                    + date + missing(a));
        }
        Map<String, Object> x = r.get(0);
        double[] pnl = doubles(x.get("PNL"));
        double[] flags = doubles(x.get("FLAGS"));
        int first = ((Number) x.get("FIRST")).intValue();
        List<String> dates = new ArrayList<>();
        Map<String, Object> scenarioParams = new LinkedHashMap<>();
        scenarioParams.put("window", window);
        if (lensed && through.stressed()) {
            scenarioParams.put("stressed", true);
        }
        for (Map<String, Object> d : rows(ask(p, List.of("scope-scenarios"), scenarioParams, Map.of("date", date.toString())),
                "scope-scenarios")) {
            dates.add(String.valueOf(d.get("DATE")));
        }
        if (lensed) {
            return lensedReplay(res, date, currency, through, lens, x, dates, pnl);
        }
        if (officialToo && res.set().size() == ((Number) x.get("MEMBERS")).intValue()) {
            List<Map<String, Object>> days = rows(a, "official-history");
            List<Map<String, Object>> b = rows(a, "official-backtest");
            if (days.size() != stored || b.isEmpty()) {
                throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " reads " + days.size() + " official records of "
                        + res.canonical() + " to " + date + ", the official store holds " + stored + " (published: drishti.var.official.publish)"
                        + missing(a) + ": ask it in-tree (path=in-tree)");
            }
            return official(currency, lens.apply(dates.size()), days, b.get(0));
        }
        if (first + pnl.length != dates.size()) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " replayed " + pnl.length + " days from scenario "
                    + first + " over " + dates.size() + " scenario dates for " + res.canonical());
        }
        double var = num(x.get("VAR"));
        double es = num(x.get("ES"));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < pnl.length; i++) {
            rows.add(VarViews.historyRow(LocalDate.parse(dates.get(first + i)), var, es, pnl[i], flags[i] != 0));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currency", currency);
        out.put("lens", lens.apply(dates.size()));                 // the lens over the date's scenarios, as in-tree
        out.put("mode", "replay");
        int hidden = res.set().size() - ((Number) x.get("MEMBERS")).intValue();
        out.put("note", "today's members over the last " + pnl.length + " scenario days against today's VaR: in-sample, not a regulatory "
                + "backtest" + (res.node() != null && hidden > 0 ? " (the official history covers trades outside your entitlement)" : ""));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("days", ((Number) x.get("DAYS")).intValue());
        m.put("exceptions", ((Number) x.get("EXCEPTIONS")).intValue());
        m.put("light", x.get("ZONE"));
        m.put("kupiecLr", num(x.get("KUPIEC_LR")));
        m.put("kupiecPValue", num(x.get("KUPIEC_P")));
        m.put("christoffersenLr", num(x.get("CHRISTOFFERSEN_LR")));
        m.put("christoffersenPValue", num(x.get("CHRISTOFFERSEN_P")));
        out.put("backtest", m);
        out.put("rows", rows);
        out.put("path", "engine");
        return out;
    }

    /**
     * The replay through the 10-day horizon or the stress set, shaped as the in-tree {@code replayHistory}: the newest entries of the lens's
     * vector (a 10-day window under its last day, the stress set's own days), today's VaR and ES beside each, no exception counted.
     */
    private Map<String, Object> lensedReplay(ScopeResolver.Resolution res, LocalDate date, String currency,
            com.ash.drishti.banking.compute.var.VarLens through, java.util.function.IntFunction<Map<String, Object>> lens,
            Map<String, Object> x, List<String> scenarioDates, double[] pnl) {
        boolean sum = through.method() == com.ash.drishti.banking.compute.var.VarLens.Method.SUM;
        int offset = sum ? scenarioDates.size() - pnl.length : 0;       // a window is labelled with its last day
        int first = ((Number) x.get("FIRST")).intValue();
        if (sum && offset < 0 || first + pnl.length + offset > scenarioDates.size()) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " replayed " + pnl.length + " " + through.label()
                    + " entries from " + first + " over " + scenarioDates.size() + " scenario dates for " + res.canonical());
        }
        double var = num(x.get("VAR"));
        double es = num(x.get("ES"));
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < pnl.length; i++) {
            rows.add(VarViews.historyRow(LocalDate.parse(scenarioDates.get(first + i + offset)), var, es, pnl[i], false));
        }
        Map<String, Object> note = new LinkedHashMap<>(lens.apply(scenarioDates.size()));
        if (sum) {
            note.put("windows", pnl.length);
        }
        if (through.stressed()) {
            Map<String, Object> set = new LinkedHashMap<>();
            set.put("from", scenarioDates.get(0));
            set.put("to", scenarioDates.get(scenarioDates.size() - 1));
            set.put("scenarios", scenarioDates.size());
            note.put("stressSet", set);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currency", currency);
        out.put("lens", note);
        if (through.stressed()) {
            out.put("stressAverage", stressAverage(res, date, ((Number) x.get("MEMBERS")).intValue(), through));
        }
        String what = through.stressed()
                ? " stress days" + (sum ? " (10-day windows)" : through.tenDay() ? " \u00d7 \u221a10" : "") + " of the stress set against today's stressed VaR"
                : (sum ? " 10-day windows" : " scenario days \u00d7 \u221a10") + " against today's 10-day VaR; backtesting is 1-day: no exceptions are counted at 10 days";
        out.put("mode", "replay");
        out.put("note", "today's members over the newest " + pnl.length + what);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("applicable", false);
        m.put("days", 0);
        m.put("exceptions", null);
        m.put("light", null);
        m.put("note", through.stressed() ? "stressed VaR is not backtested: choose the normal set to see exceptions"
                : "backtesting is 1-day: choose the 1-day horizon to see exceptions");
        out.put("backtest", m);
        out.put("rows", rows);
        out.put("path", "engine");
        return out;
    }

    /**
     * The 12-week average of stressed VaR over a node's official records ({@code drishti.var.stress.average-weeks}), as the in-tree
     * {@code VarViews.stressAverage}: kept for the hierarchies' nodes the caller sees whole; any other scope says so.
     */
    Map<String, Object> stressAverage(ScopeResolver.Resolution res, LocalDate date, int seen, com.ash.drishti.banking.compute.var.VarLens through) {
        VarService svc = service.get();
        int weeks = svc.props().stress().averageWeeks();
        String node = res.node();
        boolean whole = node != null && seen == res.set().size();
        if (!whole) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("weeks", weeks);
            m.put("average", null);
            m.put("note", node == null ? "the " + weeks + "-week average is kept for the hierarchies' nodes (their official records)"
                    : "the official records cover trades outside your entitlement");
            return m;
        }
        Map<String, Object> m = svc.official().stressAverage(node, date, weeks);
        if (!through.equals(svc.props().defaultLens().withStressed(true))) {
            m.put("lens", "the official records' stressed VaR is " + svc.props().defaultLens().withStressed(true).label() + " at "
                    + com.ash.drishti.banking.compute.var.VarLens.pct(svc.props().confidence()));
        }
        return m;
    }

    /** The history of a node with official records, shaped as the in-tree route shapes it ({@code mode: official}). */
    static Map<String, Object> official(String currency, Map<String, Object> lens, List<Map<String, Object>> days, Map<String, Object> b) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> d : days) {
            rows.add(VarViews.historyRow(LocalDate.parse(String.valueOf(d.get("DATE")).substring(0, 10)), num(d.get("VAR")), num(d.get("ES")),
                    num(d.get("HYPO_PNL")), Boolean.TRUE.equals(d.get("EXCEPTION"))));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currency", currency);
        out.put("lens", lens);
        out.put("mode", "official");
        out.put("note", "the node's official end-of-day captures, one a business day (" + rows.size() + " days)");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("days", ((Number) b.get("DAYS")).intValue());
        m.put("exceptions", ((Number) b.get("EXCEPTIONS")).intValue());
        m.put("light", b.get("ZONE"));
        m.put("kupiecLr", num(b.get("KUPIEC_LR")));
        m.put("kupiecPValue", num(b.get("KUPIEC_P")));
        m.put("christoffersenLr", num(b.get("CHRISTOFFERSEN_LR")));
        m.put("christoffersenPValue", num(b.get("CHRISTOFFERSEN_P")));
        out.put("backtest", m);
        out.put("rows", rows);
        out.put("path", "engine");
        return out;
    }

    /** True when the demo synthetic history is on: the engine then reads {@code var-official-synthetic} as a second kind of var-history. */
    private boolean syntheticBound() {
        return Boolean.parseBoolean(env.getProperty("drishti.regulatory.synthetic-history", "false").trim());
    }

    /**
     * A node's period statistics through the engine ({@code GET /statistics}, {@code path=engine}): the engine's {@code official-statistics}
     * over {@code var-history} (the published records) on the newest official date, shaped as {@link VarPeriodStats#stats} shapes them.
     * Refused in words when the engine's records are not the store's (publish off, a session opened before a capture, or a synthetic demo
     * history, which is never published) or when its period, average days or stress weeks are configured otherwise than here.
     */
    public Map<String, Object> statistics(Principal p, String node, String measure, VarPeriodStats.Period period, int averageDays, int stressWeeks) {
        VarService svc = service.get();
        if (svc == null) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the VaR service is not configured here: the statistics are answered nowhere");
        }
        VarOfficialStore store = svc.official();
        if (store.dates().isEmpty()) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "no official VaR record yet: the engine path opens the newest official date; ask it "
                    + "in-tree (path=in-tree)");
        }
        LocalDate newest = store.dates().last();
        int stored = 0;
        long syntheticSeen = 0;
        for (LocalDate d : store.dates().subSet(period.from(), true, period.to(), true)) {
            Map<String, Object> rec = store.index(d).orElse(null);
            if (rec != null && Boolean.TRUE.equals(rec.get("synthetic"))) {
                if (!syntheticBound()) {
                    throw new DrishtiException(ErrorCode.BAD_REQUEST, "the official records of " + period.name() + " hold a synthetic demo history, "
                        + "which is never published: the engine reads the published records; ask it in-tree (path=in-tree)");
                }
                syntheticSeen++;
            }
            if (rec != null && rec.get("nodes") instanceof Map<?, ?> nodes && nodes.get(node) instanceof Map<?, ?> f
                    && Double.isFinite(VarOfficialStore.num(f.get(measure)))) {
                stored++;
            }
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("node", node);
        params.put("period", period.name());
        params.put("measure", measure);
        EngineAnswer a = ask(p, List.of("official-statistics"), params, Map.of("date", newest.toString()));
        List<Map<String, Object>> r = rows(a, "official-statistics");
        if (r.isEmpty()) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "the engine " + ENGINE + " answered no statistics of " + node + missing(a));
        }
        Map<String, Object> x = r.get(0);
        String engineNewest = x.get("NEWEST") == null ? null : String.valueOf(x.get("NEWEST"));
        String engineOldest = x.get("OLDEST") == null ? null : String.valueOf(x.get("OLDEST"));
        int records = ((Number) x.get("RECORDS")).intValue();
        if (!newest.toString().equals(engineNewest) || !store.dates().first().toString().equals(engineOldest) || records != stored) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " reads " + records + " official records of " + node
                    + " in " + period.name() + " (" + engineOldest + " to " + engineNewest + "), the official store " + stored + " ("
                    + store.dates().first() + " to " + newest + "; published: drishti.var.official.publish): ask it in-tree (path=in-tree)");
        }
        if (!period.from().toString().equals(String.valueOf(x.get("FIRST_DAY"))) || !period.to().toString().equals(String.valueOf(x.get("LAST_DAY")))
                || ((Number) x.get("AVERAGE_N_DAYS")).intValue() != averageDays || ((Number) x.get("STRESS_WEEKS")).intValue() != stressWeeks) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " reads " + period.name() + " as " + x.get("FIRST_DAY")
                    + " to " + x.get("LAST_DAY") + " with " + x.get("AVERAGE_N_DAYS") + " days and " + x.get("STRESS_WEEKS") + " weeks, here "
                    + period.from() + " to " + period.to() + " with " + averageDays + " and " + stressWeeks + " (its regulatory options differ): "
                    + "ask it in-tree (path=in-tree)");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("node", node);
        out.put("measure", measure);
        out.put("period", period.name());
        out.put("from", period.from().toString());
        out.put("to", period.to().toString());
        boolean preview = newest.isBefore(period.to());
        out.put("preview", preview);
        if (preview) {
            out.put("previewNote", period.name() + " closes " + period.to() + ": the figures run to the newest official record, " + newest
                    + "; the run of record is made on the period end");
        }
        out.put("records", records);
        out.put("synthetic", syntheticSeen);                            // counted when the engine is bound to var-official-synthetic; else refused above
        if (records == 0) {
            out.put("note", "no official " + measure + " of " + node + " in " + period.name());
            out.put("path", "engine");
            return out;
        }
        out.put("periodEnd", point(x, "END_DATE", "PERIOD_END", "END_VERSION", "END_CAPTURE"));
        out.put("average", num(x.get("AVERAGE")));
        out.put("high", point(x, "HIGH_DATE", "HIGH", "HIGH_VERSION", "HIGH_CAPTURE"));
        out.put("low", point(x, "LOW_DATE", "LOW", "LOW_VERSION", "LOW_CAPTURE"));
        List<String> missing = new ArrayList<>(dates(x.get("MISSING")));
        LocalDate first = store.dates().first();
        if (first.isAfter(period.from())) {
            missing.add(0, "before " + first + ": no official record at all (the records start " + first + ")");
        }
        out.put("missing", missing);
        if ("var".equals(measure)) {
            String upTo = String.valueOf(x.get("END_DATE"));
            int took = ((Number) x.get("AVERAGE_N_RECORDS")).intValue();
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("days", averageDays);
            m.put("records", took);
            m.put("from", x.get("AVERAGE_N_FROM") == null ? null : String.valueOf(x.get("AVERAGE_N_FROM")));
            m.put("to", upTo);
            m.put("average", x.get("AVERAGE_N") == null ? null : num(x.get("AVERAGE_N")));
            if (took < averageDays) {
                m.put("note", "only " + took + " official records to " + upTo + ", of the " + averageDays + " the average takes");
            }
            out.put("average" + averageDays, m);
            List<String> used = dates(x.get("STRESSED_DATES"));
            List<String> without = dates(x.get("WITHOUT_STRESSED"));
            Map<String, Object> st = new LinkedHashMap<>();
            st.put("weeks", stressWeeks);
            st.put("from", String.valueOf(x.get("STRESS_FROM")));
            st.put("to", upTo);
            st.put("records", used.size());
            st.put("average", x.get("STRESSED_AVERAGE") == null ? null : num(x.get("STRESSED_AVERAGE")));
            st.put("dates", used);
            st.put("withoutStressedVar", without);
            st.put("note", used.isEmpty() ? "no official stressed VaR of this node in the " + stressWeeks + " weeks to " + upTo
                    : "the mean of the official stressed VaR of " + used.size() + " business date" + (used.size() == 1 ? "" : "s") + " in the "
                    + stressWeeks + " weeks to " + upTo + (without.isEmpty() ? "" : "; " + without.size() + " official date"
                    + (without.size() == 1 ? "" : "s") + " without one left out"));
            out.put("stressedAverage", st);
        }
        out.put("path", "engine");
        return out;
    }

    /**
     * The regulatory backtest's figures through the engine ({@code GET /backtesting}, {@code path=engine}, decision 6.6 (5)): the engine's
     * {@code backtest} and {@code backtest-days} over {@code var-history} (the published records, which carry the VaR at the backtest's
     * other confidence since contract 1.6) on the newest official date to the one asked, every node, for {@link VarBacktesting} to shape
     * as in-tree. Refused in words when the engine's records are not the store's (publish off, a session opened before a capture), when
     * the period holds a synthetic demo history (never published), or when a tested day's record was published without the VaR at a
     * backtest confidence (before contract 1.6): those dates are named.
     */
    VarBacktesting.Engine backtesting(Principal p, LocalDate last, VarBacktesting held, List<Double> confidences, int window) {
        VarService svc = service.get();
        if (svc == null) {
            throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the VaR service is not configured here: the backtest is answered nowhere");
        }
        VarOfficialStore store = svc.official();
        List<LocalDate> span = new ArrayList<>(store.dates().headSet(last, true));
        for (LocalDate d : span.subList(Math.max(0, span.size() - (window + 31)), span.size())) {
            Map<String, Object> rec = store.index(d).orElse(null);
            if (rec != null && Boolean.TRUE.equals(rec.get("synthetic")) && !syntheticBound()) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "the official records to " + last + " hold a synthetic demo history (" + d
                        + "), which is never published: the engine reads the published records; ask it in-tree (path=in-tree)");
            }
        }
        EngineAnswer a = ask(p, List.of("backtest", "backtest-days"), new LinkedHashMap<>(Map.of("node", "")),
                Map.of("date", last.toString()));
        Map<String, Map<Double, Map<String, Object>>> tests = new LinkedHashMap<>();
        for (Map<String, Object> r : rows(a, "backtest")) {
            tests.computeIfAbsent(String.valueOf(r.get("NODE_ID")), k -> new java.util.TreeMap<>()).put(num(r.get("CONFIDENCE")), r);
        }
        // node -> confidence index -> date -> the tested day's row
        Map<String, List<Map<LocalDate, Map<String, Object>>>> days = new LinkedHashMap<>();
        for (Map<String, Object> r : rows(a, "backtest-days")) {
            int k = -1;
            for (int i = 0; i < confidences.size(); i++) {
                k = Math.abs(confidences.get(i) - num(r.get("CONFIDENCE"))) < 1e-9 ? i : k;
            }
            if (k < 0) {
                continue;                                                   // a confidence not configured here
            }
            List<Map<LocalDate, Map<String, Object>>> byQ = days.computeIfAbsent(String.valueOf(r.get("NODE_ID")), x -> {
                List<Map<LocalDate, Map<String, Object>>> l = new ArrayList<>();
                confidences.forEach(q -> l.add(new LinkedHashMap<>()));
                return l;
            });
            byQ.get(k).put(LocalDate.parse(String.valueOf(r.get("DATE")).substring(0, 10)), r);
        }
        Map<String, List<VarBacktesting.DayRow>> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<Map<LocalDate, Map<String, Object>>>> e : days.entrySet()) {
            String node = e.getKey();
            List<VarBacktesting.DayRow> list = new ArrayList<>();
            List<String> without = new ArrayList<>();
            for (Map.Entry<LocalDate, Map<String, Object>> d : e.getValue().get(0).entrySet()) {
                Map<String, Object> r0 = d.getValue();
                LocalDate prior = LocalDate.parse(String.valueOf(r0.get("PRIOR")).substring(0, 10));
                Map<?, ?> stored = store.index(prior).orElse(null) instanceof Map<?, ?> rec && rec.get("nodes") instanceof Map<?, ?> n
                        && n.get(node) instanceof Map<?, ?> f ? f : null;
                double[] var = new double[confidences.size()];
                for (int k = 0; k < confidences.size(); k++) {
                    Map<String, Object> rk = e.getValue().get(k).get(d.getKey());
                    var[k] = rk == null ? Double.NaN : num(rk.get("VAR"));
                    double kept = stored == null ? Double.NaN : held.varAt(stored, confidences.get(k));
                    if (Double.isFinite(kept) && rk == null) {
                        without.add(prior.toString());                      // the store keeps it, the published record does not
                    } else if (Double.isFinite(kept) && Double.doubleToLongBits(kept) != Double.doubleToLongBits(var[k])
                            || stored == null && k == 0) {
                        throw new DrishtiException(ErrorCode.ENGINE_BLOCKED, "the engine " + ENGINE + " reads the official VaR of " + node + " on "
                                + prior + " as " + var[k] + ", the official store " + kept + " (published: drishti.var.official.publish; a "
                                + "session opened before a capture keeps the records it read): ask it in-tree (path=in-tree)");
                    }
                }
                Object rtpl = r0.get("RTPL");
                list.add(new VarBacktesting.DayRow(d.getKey(), prior, var, num(r0.get("ACTUAL")), num(r0.get("HYPOTHETICAL")),
                        rtpl == null ? Double.NaN : num(rtpl), false));
            }
            if (!without.isEmpty()) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "the published official records of " + node + " on " + String.join(", ",
                        new java.util.TreeSet<>(without)) + " carry no VaR at every backtest confidence " + confidences + " (published "
                        + "before contract 1.6 added BACKTEST_VAR): the engine path does not test those dates; ask it in-tree (path=in-tree)");
            }
            out.put(node, list);
        }
        return new VarBacktesting.Engine(out, tests);
    }

    static Map<String, Object> point(Map<String, Object> x, String date, String value, String version, String capture) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("date", String.valueOf(x.get(date)));
        m.put("value", num(x.get(value)));
        m.put("resultVersion", x.get(version) == null ? null : ((Number) x.get(version)).longValue());
        m.put("captureId", x.get(capture));
        return m;
    }

    /** A comma-separated list of dates (empty: none). */
    static List<String> dates(Object text) {
        String t = text == null ? "" : String.valueOf(text);
        return t.isEmpty() ? List.of() : List.of(t.split(","));
    }

}
