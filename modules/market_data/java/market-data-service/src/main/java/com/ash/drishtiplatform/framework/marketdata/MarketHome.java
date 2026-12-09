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
package com.ash.drishtiplatform.framework.marketdata;

import com.ash.drishtiplatform.api.kernel.api.home.HomeData;
import com.ash.drishtiplatform.api.kernel.api.home.HomeFigures;
import com.ash.drishtiplatform.api.kernel.api.home.HomeTable;
import com.ash.drishtiplatform.api.kernel.api.home.MeasureSource;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.function.Function;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * What the market_data module gives the market_data Home (docs/architecture/ROLE_HOME_SUTRAS.md): four home tables served to that Home only,
 * each the person's own answer of {@link MarketLanding} (the curves, FX and prices of the Market desk, the biggest moves, and the data
 * checks that say how fresh and whole the data is). Nothing is computed here beyond turning those answers into rows; a figure the data does not hold
 * is a row with no value, never an invented one.
 */
@Configuration
public class MarketHome {

    /** The Home these tables are for. */
    public static final String HOME = "market_data";

    /** One home table of the module. */
    public record Table(String name, Function<HomeTable.Context, List<Map<String, Object>>> read) implements HomeTable {
        @Override
        public List<String> homes() {
            return List.of(HOME);
        }

        @Override
        public List<Map<String, Object>> rows(Context c) {
            return read.apply(c);
        }
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object o) {
        return o instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
    }

    /** The desk's tiles: the USD OIS 10Y, the 2s10s slope, the EUR/USD 1M ATM vol and the CDS median, with their day change. */
    static List<Map<String, Object>> tiles(Map<String, Object> desk) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> t : list(desk.get("tiles"))) {
            Object change = t.get("change");
            Object delta = change instanceof Map<?, ?> c ? c.get("delta") : null;
            String unit = String.valueOf(t.getOrDefault("unit", ""));
            out.add(row("LABEL", t.get("label") + (unit.isEmpty() ? "" : " (" + unit + ")"), "VALUE", t.get("value"), "DELTA", delta,
                    "VALUE_TEXT", t.get("value") instanceof Number v ? HomeFigures.text(v.doubleValue(), "amount2") : "",
                    "DELTA_CELL", delta instanceof Number d ? cell(d.doubleValue(), unit) : "", "CAPTION", t.get("sub"), "COMMAND", t.get("cmd")));
        }
        return out;
    }

    /** A move as a toned cell ({@code "+5.4bp pos"}): the sign, the size to two decimals (trailing zeros left off), the unit and the tone of the sign. */
    static String cell(double move, String unit) {
        if (Double.isNaN(move) || Double.isInfinite(move)) {
            return "";
        }
        String size = new java.math.BigDecimal(Math.abs(move)).setScale(2, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        return (move > 0 ? "+" : move < 0 ? "\u2212" : "") + size + (unit == null ? "" : unit) + " " + HomeFigures.signTone(move);
    }

    /** A move in standard deviations as a chip cell: bad from 3, warn from 2. */
    static String sigmaCell(Object sigma) {
        if (!(sigma instanceof Number n)) {
            return "";
        }
        double s = n.doubleValue(), a = Math.abs(s);
        return String.format(java.util.Locale.ROOT, "%+.1f\u03c3 %s", s, a >= 3 ? "bad" : a >= 2 ? "warn" : "muted").replace("-", "\u2212");
    }

    /** The USD OIS curve of the business date: tenor and zero rate. */
    static List<Map<String, Object>> curve(Map<String, Object> desk) {
        List<Map<String, Object>> out = new ArrayList<>();
        Object curve = desk.get("curve");
        Double before = null;
        for (Map<String, Object> p : curve instanceof Map<?, ?> c ? list(c.get("ois")) : List.<Map<String, Object>>of()) {
            Double rate = p.get("rate") instanceof Number n ? n.doubleValue() * 100 : null;          // the desk's rates are fractions: shown in percent
            out.add(row("TENOR", p.get("tenor"), "YEARS", p.get("years"), "RATE", p.get("rate"), "RATE_TEXT", rate == null ? "" : String.format(java.util.Locale.ROOT, "%.3f%%", rate),
                    "SLOPE_CELL", rate == null || before == null ? "" : cell((rate - before) * 100, "bp"), "COMMAND", "CRV CRV-USD-OIS"));
            before = rate;
        }
        return out;
    }

    /** The biggest moves of the last weeks (rates, spreads, FX, commodities, indices), each with the command that opens it. */
    static List<Map<String, Object>> moves(Map<String, Object> moves) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> x : list(moves.get("items"))) {
            Object mv = x.get("move");
            out.add(row("SUBJECT", x.get("id"), "KIND", x.get("kind"), "MOVE", mv, "UNIT", x.get("unit"), "SIGMA", x.get("sigma"),
                    "MOVE_CELL", mv instanceof Number n ? cell(n.doubleValue(), String.valueOf(x.getOrDefault("unit", ""))) : "", "SIGMA_CELL", sigmaCell(x.get("sigma")),
                    "DATE", x.get("date"), "COMMAND", x.get("cmd")));
        }
        return out;
    }

    /** The data checks: what is stale, has gaps or is broken, critical first; a row of the summary comes first. */
    static List<Map<String, Object>> freshness(Map<String, Object> q) {
        List<Map<String, Object>> out = new ArrayList<>();
        out.add(row("SEVERITY", "info", "SEV_CHIP", "OK ok", "SUBJECT", "Checked " + q.get("checked") + ", clean " + q.get("clean")
                + (q.get("cleanPct") == null ? "" : " (" + q.get("cleanPct") + "%)"), "MESSAGE", "as of " + q.get("businessDate"), "COMMAND", null));
        for (String sev : List.of("critical", "warnings")) {
            for (Map<String, Object> e : list(q.get(sev))) {
                out.add(row("SEVERITY", "critical".equals(sev) ? "high" : "medium", "SEV_CHIP", "critical".equals(sev) ? "HIGH bad" : "MED warn", "SUBJECT", e.get("kind") + " " + e.get("id"),
                        "MESSAGE", e.get("check") + ": " + e.get("detail"), "COMMAND", e.get("cmd")));
            }
        }
        return out;
    }

    /**
     * The moves by asset class (the kind of each move): how many items moved, how many by two or three standard deviations or more, and the one that
     * moved most, largest sigma first: GROUP, ITEMS, OVER_2S, OVER_3S, WORST, WORST_CELL, TONE, COMMAND.
     */
    static List<Map<String, Object>> groups(Map<String, Object> moves) {
        Map<String, List<Map<String, Object>>> by = new java.util.TreeMap<>();
        for (Map<String, Object> x : list(moves.get("items"))) {
            by.computeIfAbsent(String.valueOf(x.get("kind")), k -> new ArrayList<>()).add(x);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        by.forEach((kind, xs) -> {
            Map<String, Object> worst = xs.stream().filter(x -> x.get("sigma") instanceof Number)
                    .max(java.util.Comparator.comparingDouble(x -> Math.abs(((Number) x.get("sigma")).doubleValue()))).orElse(null);
            long two = xs.stream().filter(x -> x.get("sigma") instanceof Number n && Math.abs(n.doubleValue()) >= 2).count();
            long three = xs.stream().filter(x -> x.get("sigma") instanceof Number n && Math.abs(n.doubleValue()) >= 3).count();
            out.add(row("GROUP", kind, "ITEMS", xs.size(), "OVER_2S", two, "OVER_3S", three, "WORST", worst == null ? "" : worst.get("id"),
                    "WORST_CELL", worst == null ? "" : sigmaCell(worst.get("sigma")), "TONE", three > 0 ? "bad" : two > 0 ? "warn" : "ok",
                    "COMMAND", worst == null ? "" : String.valueOf(worst.get("cmd"))));
        });
        out.sort((a, b) -> Long.compare((Long) b.get("OVER_3S") * 1000 + (Long) b.get("OVER_2S"), (Long) a.get("OVER_3S") * 1000 + (Long) a.get("OVER_2S")));
        return out;
    }

    @Bean
    public HomeTable marketGroups(MarketLanding landing) {
        return new Table("market_groups", c -> groups(landing.moves(landing.caller())));
    }

    /** The module's measure source {@code marketdata}: the desk's tiles with their day change, the data checks and the moves, for the business date. */
    @Bean
    public MeasureSource marketMeasures(MarketLanding landing) {
        return new MeasureSource() {
            @Override
            public String engine() {
                return "marketdata";
            }

            @Override
            public boolean on() {
                return true;
            }

            @Override
            public boolean holds(LocalDate date) {
                return true;
            }

            /** The business weekday before {@code d} (a holiday calendar is the server's: a day it does not hold has no figure). */
            private LocalDate before(LocalDate d) {
                LocalDate x = d.minusDays(1);
                while (x.getDayOfWeek() == DayOfWeek.SATURDAY || x.getDayOfWeek() == DayOfWeek.SUNDAY) {
                    x = x.minusDays(1);
                }
                return x;
            }

            @Override
            public OptionalDouble kpi(Principal p, String measure, Map<String, Object> args, LocalDate date) {
                try {
                    var asker = landing.caller();
                    Map<String, Object> desk = landing.desk(asker);
                    Object bd = desk.get("businessDate");
                    LocalDate business = bd == null ? null : LocalDate.parse(String.valueOf(bd));
                    boolean now = business != null && date != null && date.equals(business);
                    boolean prev = business != null && date != null && date.equals(before(business));
                    if (measure.startsWith("TILE")) {
                        int i = Integer.parseInt(measure.substring(4)) - 1;
                        List<Map<String, Object>> tiles = list(desk.get("tiles"));
                        if (i < 0 || i >= tiles.size() || !(tiles.get(i).get("value") instanceof Number v) || !(now || prev)) {
                            return OptionalDouble.empty();
                        }
                        Object change = tiles.get(i).get("change");
                        Object delta = change instanceof Map<?, ?> c ? c.get("delta") : null;
                        if (now) {
                            return OptionalDouble.of(v.doubleValue());
                        }
                        return delta instanceof Number d ? OptionalDouble.of(v.doubleValue() - d.doubleValue()) : OptionalDouble.empty();
                    }
                    if (!now) {
                        return OptionalDouble.empty();
                    }
                    Map<String, Object> q = landing.quality(asker, landing.staleDays(asker));
                    return switch (measure) {
                        case "CHECKED" -> number(q.get("checked"));
                        case "CLEAN" -> number(q.get("clean"));
                        case "CRITICAL" -> OptionalDouble.of(list(q.get("critical")).size());
                        case "WARNINGS" -> OptionalDouble.of(list(q.get("warnings")).size());
                        case "MOVES" -> OptionalDouble.of(list(landing.moves(asker).get("items")).size());
                        case "MOVES_3S" -> OptionalDouble.of(list(landing.moves(asker).get("items")).stream()
                                .filter(x -> x.get("sigma") instanceof Number n && Math.abs(n.doubleValue()) >= 3).count());
                        default -> OptionalDouble.empty();
                    };
                } catch (RuntimeException e) {
                    return OptionalDouble.empty();
                }
            }

            private OptionalDouble number(Object o) {
                return o instanceof Number n ? OptionalDouble.of(n.doubleValue()) : OptionalDouble.empty();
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

    @Bean
    public HomeTable marketTiles(MarketLanding landing) {
        return new Table("market_tiles", c -> tiles(landing.desk(landing.caller())));
    }

    @Bean
    public HomeTable marketCurve(MarketLanding landing) {
        return new Table("market_curve", c -> curve(landing.desk(landing.caller())));
    }

    @Bean
    public HomeTable marketMoves(MarketLanding landing) {
        return new Table("market_moves", c -> moves(landing.moves(landing.caller())));
    }

    @Bean
    public HomeTable marketFreshness(MarketLanding landing) {
        return new Table("market_freshness", c -> {
            var asker = landing.caller();
            return freshness(landing.quality(asker, landing.staleDays(asker)));
        });
    }
}
