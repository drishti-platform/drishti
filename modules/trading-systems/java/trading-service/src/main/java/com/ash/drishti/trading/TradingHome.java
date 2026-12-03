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
package com.ash.drishti.trading;

import static com.ash.drishti.kernel.api.module.Answers.get;
import static com.ash.drishti.kernel.api.module.Answers.list;
import static com.ash.drishti.kernel.api.module.Answers.map;
import static com.ash.drishti.kernel.api.module.Answers.num;
import static com.ash.drishti.kernel.api.module.Answers.str;

import com.ash.drishti.kernel.api.home.HomeData;
import com.ash.drishti.kernel.api.home.HomeFigures;
import com.ash.drishti.kernel.api.home.HomeTable;
import com.ash.drishti.kernel.api.home.MeasureSource;
import com.ash.drishti.kernel.api.security.Principal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.BiFunction;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * What the trading module gives the trader's and the desk head's Homes (docs/architecture/ROLE_HOME_SUTRAS.md): five home tables and the figures
 * of a measure source named {@code trading}, each the person's own answer of {@link TradingLanding} (their books or their desk, read as them),
 * so row rules and masks apply. P&amp;L, market value and DV01 are the figures the person's sources supply: nothing here prices or estimates,
 * and a figure the valuations do not give is a row or a tile that is absent, never an invented one.
 *
 * <table>
 * <caption>Tables (served to the Homes {@code trader} and {@code desk-head} only; the desk head's scope is the desk)</caption>
 * <tr><td>{@code home_positions}</td><td>POSITION, BOOK, PRODUCT, MV, CVAR, SHARE, SHARE_BAR: the largest positions by VaR contribution</td></tr>
 * <tr><td>{@code home_book_pnl}</td><td>BOOK, TRADES, MTM, PNL, PNL_CELL: the books' valuations and their change since the day before</td></tr>
 * <tr><td>{@code home_movers}</td><td>TRADE, BOOK, PRODUCT, COUNTERPARTY, CHANGE_CELL, MTM: the largest overnight valuation moves</td></tr>
 * <tr><td>{@code home_blotter}</td><td>TIME, EVENT (a chip), TRADE, BOOK, COUNTERPARTY, PRODUCT, NOTIONAL: the day's new, amended and cancelled trades</td></tr>
 * <tr><td>{@code home_traders}</td><td>TRADER, TRADES, PNL_CELL, VAR: the desk by trader (the desk head's)</td></tr>
 * </table>
 * Measures ({@code trading} engine, the business date only): {@code DAY_PNL}, {@code MTM}, {@code DV01}, {@code TRADES} (live), {@code BOOKS},
 * {@code NEW_TODAY}, {@code AMENDED_TODAY}, {@code CANCELLED_TODAY}.
 */
@Configuration
public class TradingHome {

    /** The Homes these tables are for. */
    public static final List<String> HOMES = List.of("trader", "desk-head");
    /** The Home whose scope is the desk, not the trader's books. */
    public static final String DESK_HEAD = "desk-head";

    private final TradingLanding landing;

    public TradingHome(TradingLanding landing) {
        this.landing = landing;
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    /** One home table of the module, asked as the person of the request. */
    record Table(String name, List<String> homes, BiFunction<TradingHome, HomeTable.Context, List<Map<String, Object>>> read, TradingHome home) implements HomeTable {
        @Override
        public List<String> homes() {
            return homes;
        }

        @Override
        public List<Map<String, Object>> rows(Context c) {
            try {
                return read.apply(home, c);
            } catch (RuntimeException e) {                                     // a refusal (a kind closed to the person): the table has no rows
                return List.of();
            }
        }
    }

    /** The scope of the Home: the person's books, or their desk for the desk head; null when nobody is resolved for them. */
    private TradingLanding.Scope scope(TradingAsker c, Map<String, Object> cfg, HomeTable.Context ctx) {
        TradingLanding.Scope s = landing.resolve(c, cfg);
        if (s.kind.isEmpty()) {
            return null;
        }
        return DESK_HEAD.equals(ctx.home().name()) && !"desk".equals(s.kind) ? landing.deskOf(c, s) : s;
    }

    private static String sign(Object v) {
        Double d = num(v);
        return d == null ? "" : HomeFigures.toned(d, "compact");
    }

    private static String money(Object v) {
        Double d = num(v);
        return d == null ? "" : HomeFigures.compact(d);
    }

    // ---- the tables ---------------------------------------------------------------------------------------------------------------

    List<Map<String, Object>> positions(HomeTable.Context ctx) {
        TradingAsker c = landing.caller();
        TradingLanding.Scope s = scope(c, landing.config(c), ctx);
        List<Map<String, Object>> out = new ArrayList<>();
        if (s == null) {
            return out;
        }
        Map<String, Object> r = landing.risk(c, s);
        for (Object p : list(r, "positions")) {
            Double share = num(get(p, "pct"));
            out.add(row("POSITION", str(get(p, "label")), "BOOK", str(get(p, "book")), "PRODUCT", str(get(p, "productType")), "MV", money(get(p, "marketValue")),
                    "CVAR", money(get(p, "componentVar")), "SHARE", share == null ? "" : HomeFigures.text(share, "pct0"),
                    "SHARE_BAR", share == null ? "" : String.format(java.util.Locale.ROOT, "%.3f", Math.max(0, Math.min(1, share))) + " accent",
                    "COMMAND", "VAR " + varScope(s)));
        }
        return out;
    }

    private static String varScope(TradingLanding.Scope s) {
        return "desk".equals(s.kind) ? "DESK " + s.id : s.books.isEmpty() ? "BANK" : "BOOK " + s.books.get(0);
    }

    List<Map<String, Object>> bookPnl(HomeTable.Context ctx) {
        TradingAsker c = landing.caller();
        Map<String, Object> cfg = landing.config(c);
        TradingLanding.Scope s = scope(c, cfg, ctx);
        List<Map<String, Object>> out = new ArrayList<>();
        if (s == null) {
            return out;
        }
        Map<String, Object> v = landing.valuations(c, s, cfg).answer();
        List<Object> books = new ArrayList<>(list(v, "byBook"));
        books.sort((a, b) -> Double.compare(Math.abs(num(get(b, "pnl")) == null ? 0 : num(get(b, "pnl"))), Math.abs(num(get(a, "pnl")) == null ? 0 : num(get(a, "pnl")))));
        for (Object b : books) {
            out.add(row("BOOK", str(get(b, "book")), "TRADES", get(b, "trades"), "MTM", money(get(b, "mtm")), "PNL", money(get(b, "pnl")),
                    "PNL_CELL", sign(get(b, "pnl")), "COMMAND", "VAR BOOK " + str(get(b, "book"))));
        }
        return out;
    }

    List<Map<String, Object>> movers(HomeTable.Context ctx) {
        TradingAsker c = landing.caller();
        Map<String, Object> cfg = landing.config(c);
        TradingLanding.Scope s = scope(c, cfg, ctx);
        List<Map<String, Object>> out = new ArrayList<>();
        if (s == null) {
            return out;
        }
        for (Object m : list(landing.valuations(c, s, cfg).answer(), "movers")) {
            out.add(row("TRADE", str(get(m, "trade")), "BOOK", str(get(m, "book")), "PRODUCT", str(get(m, "product")), "COUNTERPARTY", str(get(m, "counterparty")),
                    "CHANGE_CELL", sign(get(m, "change")), "MTM", money(get(m, "mtm")), "COMMAND", "TRD " + str(get(m, "trade"))));
        }
        return out;
    }

    List<Map<String, Object>> blotter(HomeTable.Context ctx) {
        TradingAsker c = landing.caller();
        Map<String, Object> cfg = landing.config(c);
        TradingLanding.Scope s = scope(c, cfg, ctx);
        List<Map<String, Object>> out = new ArrayList<>();
        if (s == null) {
            return out;
        }
        for (Object e : list(landing.blotter(c, s, cfg), "rows")) {
            String what = str(get(e, "event"));
            String tone = "cancelled".equals(what) ? "bad" : "amended".equals(what) ? "warn" : "ok";
            out.add(row("TIME", str(get(e, "time")), "EVENT", what.toUpperCase(java.util.Locale.ROOT) + " " + tone, "TRADE", str(get(e, "trade")), "BOOK", str(get(e, "book")),
                    "COUNTERPARTY", str(get(e, "counterparty")), "PRODUCT", str(get(e, "product")), "NOTIONAL", money(get(e, "notional")),
                    "COMMAND", "TRD " + str(get(e, "trade"))));
        }
        return out;
    }

    List<Map<String, Object>> traders(HomeTable.Context ctx) {
        TradingAsker c = landing.caller();
        Map<String, Object> cfg = landing.config(c);
        TradingLanding.Scope s = scope(c, cfg, ctx);
        List<Map<String, Object>> out = new ArrayList<>();
        if (s == null || !"desk".equals(s.kind)) {
            return out;
        }
        for (Object t : list(landing.traders(c, s, cfg), "rows")) {
            out.add(row("TRADER", str(get(t, "name")), "TRADES", get(t, "trades"), "PNL_CELL", sign(get(t, "pnl")), "VAR", money(get(t, "var")),
                    "COMMAND", "TRDR " + str(get(t, "trader"))));
        }
        return out;
    }

    @Bean
    public HomeTable tradingPositions() {
        return new Table("home_positions", HOMES, TradingHome::positions, this);
    }

    @Bean
    public HomeTable tradingBookPnl() {
        return new Table("home_book_pnl", HOMES, TradingHome::bookPnl, this);
    }

    @Bean
    public HomeTable tradingMovers() {
        return new Table("home_movers", HOMES, TradingHome::movers, this);
    }

    @Bean
    public HomeTable tradingBlotter() {
        return new Table("home_blotter", HOMES, TradingHome::blotter, this);
    }

    @Bean
    public HomeTable tradingTraders() {
        return new Table("home_traders", List.of(DESK_HEAD), TradingHome::traders, this);
    }

    // ---- the figures -----------------------------------------------------------------------------------------------------------------

    /** The module's measure source {@code trading}: today's counts and the valuations' totals of the person's scope; the business date only. */
    @Bean
    public MeasureSource tradingMeasures() {
        return new MeasureSource() {
            @Override
            public String engine() {
                return "trading";
            }

            @Override
            public boolean on() {
                return true;
            }

            @Override
            public boolean holds(LocalDate date) {
                return date != null && date.equals(TradingLanding.dates(landing.caller()).business());
            }

            @Override
            public OptionalDouble kpi(Principal p, String measure, Map<String, Object> args, LocalDate date) {
                try {
                    TradingAsker c = landing.caller();
                    if (date == null || !date.equals(TradingLanding.dates(c).business())) {
                        return OptionalDouble.empty();
                    }
                    Map<String, Object> cfg = landing.config(c);
                    TradingLanding.Scope s = landing.resolve(c, cfg);
                    if (s.kind.isEmpty()) {
                        return OptionalDouble.empty();
                    }
                    if (Boolean.TRUE.equals(args.get("desk")) && !"desk".equals(s.kind)) {
                        s = landing.deskOf(c, s);
                    }
                    if (measure.endsWith("_TODAY")) {
                        Map<String, Object> counts = map(landing.blotter(c, s, cfg), "counts");
                        Double n = num(counts.get(measure.substring(0, measure.length() - "_TODAY".length()).toLowerCase(java.util.Locale.ROOT)));
                        return n == null ? OptionalDouble.empty() : OptionalDouble.of(n);
                    }
                    Map<String, Object> v = landing.valuations(c, s, cfg).answer();
                    if (!Boolean.TRUE.equals(v.get("available"))) {
                        return OptionalDouble.empty();
                    }
                    Double x = switch (measure) {
                        case "DAY_PNL" -> num(v.get("pnl"));
                        case "MTM" -> num(v.get("mtm"));
                        case "DV01" -> num(v.get("dv01"));
                        case "TRADES" -> num(v.get("liveTrades"));
                        case "BOOKS" -> (double) list(v, "byBook").size();
                        default -> null;
                    };
                    return x == null ? OptionalDouble.empty() : OptionalDouble.of(x);
                } catch (RuntimeException e) {
                    return OptionalDouble.empty();                              // a refusal or a read outside a request: no figure, no tile
                }
            }

            @Override
            public List<HomeData.MeasureValue> values(Principal p, String measure, String subjectKind, LocalDate date) {
                return List.of();
            }

            @Override
            public List<HomeData.LimitRow> limits(Principal p, String measure, String subjectKind, LocalDate date) {
                return List.of();
            }
        };
    }
}
