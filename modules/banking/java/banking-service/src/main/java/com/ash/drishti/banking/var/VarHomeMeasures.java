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

import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.kernel.api.home.HomeData;
import com.ash.drishti.kernel.api.home.MeasureSource;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import org.springframework.stereotype.Component;

/**
 * What the VaR engine gives a role Home (docs/architecture/ROLE_HOME_SUTRAS.md 2 and 4): the measure codes of the Homes' measures files
 * answered from the engine's own views, as the person (the views apply the person's scope and masks, so a subject they may not see is
 * not in the answer).
 *
 * <table>
 * <caption>Measure codes</caption>
 * <tr><td>VAR, ES</td><td>the headline's figures ({@code var}, {@code es}) of a scope; by subject: the hierarchy's nodes of that level</td></tr>
 * <tr><td>LIM_USE</td><td>the headline's {@code limitUse}; by subject: the nodes' {@code limitUse}</td></tr>
 * <tr><td>LIMIT</td><td>the headline's {@code limit} (a KPI's {@code limit:}: the tile says it and the share used)</td></tr>
 * <tr><td>PNL_DAY</td><td>the newest day of the scope's history ({@code rows[].pnl})</td></tr>
 * <tr><td>BREACHES</td><td>the days flagged {@code exception} in the scope's history</td></tr>
 * </table>
 * <p>TODO(R2): {@code PNL_MTD}, {@code DV01}, {@code POSITION}, {@code STRESS} have no view in the VaR service; they answer nothing (the
 * Home shows the panel's empty words) until the engines are hosted behind engine-api, then these calls become the hosted engines' outputs.
 * {@link #drivers} is likewise TODO(R2): it needs the engine's what-if overlays by input group.
 */
@Component
final class VarHomeMeasures implements MeasureSource {

    private final VarService svc;
    private final VarViews views;
    private final VarEnginePath engine;

    VarHomeMeasures(VarService svc, VarViews views, VarEnginePath engine) {
        this.svc = svc;
        this.views = views;
        this.engine = engine;
    }

    @Override
    public String engine() {
        return "var";
    }

    @Override
    public List<LimitTable> limitTables() {
        return List.of(new LimitTable("home_desk_limits", "VAR", "desk", "DESK", List.of("ES")),
                new LimitTable("home_book_limits", "VAR", "book", "BOOK", List.of("ES")));
    }

    @Override
    public boolean on() {
        return engine.consumers() ? engine.running() : svc.running();     // R2: the family switch var.consumers.route
    }

    /** The firm's scope word; a KPI's {@code scope} arg names another ({@code own-desk} and {@code own-books} are the person's rows: the firm scope as they see it). */
    private static String scope(Map<String, Object> args) {
        Object s = args.get("scope");
        return s == null || "firm".equals(s) || String.valueOf(s).startsWith("own-") ? "BANK" : String.valueOf(s);
    }

    @Override
    public OptionalDouble kpi(Principal p, String measure, Map<String, Object> args, LocalDate date) {
        if (measure.startsWith("DESKS") || measure.startsWith("BOOKS")) {
            return counted(p, measure, date);
        }
        try {
            String scope = scope(args);
            if (engine.consumers()) {
                return engineKpi(p, measure, scope, date);
            }
            return switch (measure) {
                case "VAR" -> number(views.headline(p, scope, date).get("var"));
                case "ES" -> number(views.headline(p, scope, date).get("es"));
                case "LIM_USE" -> number(views.headline(p, scope, date).get("limitUse"));
                case "LIMIT" -> number(views.headline(p, scope, date).get("limit"));
                case "PNL_DAY" -> lastPnl(views.history(p, scope, date));
                case "BREACHES" -> breaches(views.history(p, scope, date));
                default -> OptionalDouble.empty();                  // TODO(R2): PNL_MTD, DV01
            };
        } catch (RuntimeException e) {
            fault(e);
            return OptionalDouble.empty();                          // no data for the date, or the person may see none: said by the Home
        }
    }

    /**
     * The engine path: the same scope word answered by the engine's routes that are proven equal to in-tree (RiskSideBySideTest): the
     * headline ({@link VarEnginePath#headline}) for VAR, ES and LIM_USE, the scope's history on the offered lens
     * ({@link VarEnginePath#history}) for PNL_DAY and BREACHES. The firm word {@code BANK} is resolved by Drishti's scope resolver to
     * the first hierarchy's root, as in-tree (asking the engine's node list for an id {@code BANK} found none: the Home panels were empty).
     */
    private OptionalDouble engineKpi(Principal p, String measure, String scope, LocalDate date) {
        return switch (measure) {
            case "VAR" -> number(engineHeadline(p, scope, date).get("var"));
            case "ES" -> number(engineHeadline(p, scope, date).get("es"));
            case "LIM_USE" -> number(engineHeadline(p, scope, date).get("limitUse"));
            case "LIMIT" -> number(engineHeadline(p, scope, date).get("limit"));
            case "PNL_DAY" -> lastPnl(once("history", p, scope, date, () -> engineHistory(p, scope, date)));
            case "BREACHES" -> breaches(once("history", p, scope, date, () -> engineHistory(p, scope, date)));
            default -> OptionalDouble.empty();
        };
    }

    /** A scope's headline on the engine path, asked once per request for VAR, ES and LIM_USE alike. */
    private Map<String, Object> engineHeadline(Principal p, String scope, LocalDate date) {
        return once("headline", p, scope, date, () -> engine.headline(p, scope, date, null, (String) null));
    }

    /** What a refused ask threw, kept for the request so the next measure of the same answer is refused without asking again. */
    private record Refused(RuntimeException e) {}

    /**
     * One answer of the engine path per request, person, scope and date (i9a: a Home asked the same BANK headline for VAR, ES and LIM_USE
     * and the same backtest for PNL_DAY and BREACHES, five engine asks of one day where two answer it, and the node tree for every followed
     * measure and limit table: /homes/view took over 15 s while the engine was busy). Kept on the request only, never beyond it and never
     * another person's (session isolation); a refusal is kept too. Without a request (a scheduled job) every call asks.
     */
    @SuppressWarnings("unchecked")
    private static <T> T once(String what, Principal p, String scope, LocalDate date, java.util.function.Supplier<T> ask) {
        org.springframework.web.context.request.RequestAttributes request = org.springframework.web.context.request.RequestContextHolder
                .getRequestAttributes();
        if (request == null) {
            return ask.get();
        }
        String key = "drishti.var.home|" + what + "|" + (p == null ? "" : p.user() + "|" + p.roles()) + "|" + scope + "|" + date;
        Object held = request.getAttribute(key, org.springframework.web.context.request.RequestAttributes.SCOPE_REQUEST);
        if (held instanceof Refused r) {
            throw r.e();
        }
        if (held != null) {
            return (T) held;
        }
        T v;
        try {
            v = ask.get();
        } catch (RuntimeException e) {
            request.setAttribute(key, new Refused(e), org.springframework.web.context.request.RequestAttributes.SCOPE_REQUEST);
            throw e;
        }
        if (v != null) {
            request.setAttribute(key, v, org.springframework.web.context.request.RequestAttributes.SCOPE_REQUEST);
        }
        return v;
    }

    /** A scope's history on the engine path, on the offered lens (what the in-tree {@code views.history(p, scope, date)} reads). */
    Map<String, Object> engineHistory(Principal p, String scope, LocalDate date) {
        com.ash.drishti.banking.compute.var.VarLens l = svc.props().defaultLens();
        return engine.history(p, scope, date, null, n -> views.lensNote(l, n, null));
    }

    @Override
    public List<HomeData.MeasureValue> values(Principal p, String measure, String subjectKind, LocalDate date) {
        List<HomeData.MeasureValue> out = new ArrayList<>();
        String key = switch (measure) {
            case "VAR" -> "var";
            case "ES" -> "es";
            case "LIM_USE" -> "limitUse";
            default -> null;                                        // TODO(R2): PNL_DAY by book, POSITION by instrument
        };
        if (key == null) {
            return out;
        }
        for (Map<String, Object> n : nodes(p, date)) {
            if (subjectKind.equalsIgnoreCase(String.valueOf(n.get("level"))) && n.get(key) instanceof Number v) {
                out.add(new HomeData.MeasureValue(subjectKind, String.valueOf(n.get("id")), measure, v.doubleValue()));
            }
        }
        return out;
    }

    /**
     * A node's children in the hierarchy (a desk's books), each with its own figure as the person sees it: what "Changed since" names as the
     * largest moves beneath a subject. The children are the nodes whose {@code parent} is the subject's node.
     */
    @Override
    public List<HomeData.MeasureValue> beneath(Principal p, String measure, String subjectKind, String subject, LocalDate date) {
        String key = switch (measure) {
            case "VAR" -> "var";
            case "ES" -> "es";
            default -> null;
        };
        List<HomeData.MeasureValue> out = new ArrayList<>();
        if (key == null) {
            return out;
        }
        List<Map<String, Object>> all = nodes(p, date);
        String parentId = null;
        for (Map<String, Object> n : all) {
            if (subjectKind.equalsIgnoreCase(String.valueOf(n.get("level"))) && subject.equals(String.valueOf(n.get("id")))) {
                parentId = String.valueOf(n.get("id"));
            }
        }
        for (Map<String, Object> n : all) {
            if (parentId != null && parentId.equals(String.valueOf(n.get("parent"))) && n.get(key) instanceof Number v) {
                out.add(new HomeData.MeasureValue(String.valueOf(n.get("level")), String.valueOf(n.get("id")), measure, v.doubleValue()));
            }
        }
        return out;
    }

    /**
     * The count of desks (or books) the person sees: {@code DESKS}, {@code DESKS_NEAR} (a limit, used 80% or more) and {@code DESKS_AT} (95% or
     * more), likewise {@code BOOKS...}; a subject without a limit counts only in the whole. Empty when the engine has no node of the level.
     */
    private OptionalDouble counted(Principal p, String measure, LocalDate date) {
        if (!holds(date)) {
            return OptionalDouble.empty();                    // an empty day never opens an engine session
        }
        String level = measure.startsWith("DESKS") ? "desk" : "book";
        List<HomeData.LimitRow> rows = limits(p, "VAR", level, date);
        if (rows.isEmpty()) {
            return OptionalDouble.empty();
        }
        double near = com.ash.drishti.kernel.api.home.HomeFigures.USE_WARN, at = com.ash.drishti.kernel.api.home.HomeFigures.USE_BAD;
        return switch (measure.endsWith("_NEAR") ? "near" : measure.endsWith("_AT") ? "at" : "all") {
            case "near" -> OptionalDouble.of(rows.stream().filter(r -> r.limit() != null && r.limit() > 0 && r.value() / r.limit() >= near).count());
            case "at" -> OptionalDouble.of(rows.stream().filter(r -> r.limit() != null && r.limit() > 0 && r.value() / r.limit() >= at).count());
            default -> OptionalDouble.of(rows.size());
        };
    }

    @Override
    public List<HomeData.LimitRow> limits(Principal p, String measure, String subjectKind, LocalDate date) {
        List<HomeData.LimitRow> out = new ArrayList<>();
        if (!"VAR".equals(measure)) {
            return out;
        }
        for (Map<String, Object> n : nodes(p, date)) {
            if (subjectKind.equalsIgnoreCase(String.valueOf(n.get("level"))) && n.get("var") instanceof Number v) {
                out.add(new HomeData.LimitRow(String.valueOf(n.get("id")), v.doubleValue(), n.get("limit") instanceof Number l ? l.doubleValue() : null));
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> nodes(Principal p, LocalDate date) {
        try {
            if (engine.consumers()) {
                return once("nodes", p, "", date, () -> engine.nodes(p, date));
            }
            Object rows = views.tree(p, null, date).get("nodes");
            return rows instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
        } catch (RuntimeException e) {
            fault(e);
            return List.of();
        }
    }

    /**
     * True when the loader holds {@code date}'s vectors or scenario PVs (the dates the engine can answer; one it does not hold is refused,
     * DRS-1001): a Home asks only these ({@code HomeSources}), its panels saying "no data" for the others.
     */
    @Override
    public boolean holds(LocalDate date) {
        return svc.loader().holds(date);
    }

    private void fault(RuntimeException e) {
        if (engine.consumers()) {                                   // the engine path says why a Home panel is empty
            org.slf4j.LoggerFactory.getLogger(VarHomeMeasures.class).warn("role Home measure from the market-risk engine: {}", e.toString());
        }
    }

    private static OptionalDouble number(Object o) {
        return o instanceof Number n ? OptionalDouble.of(n.doubleValue()) : OptionalDouble.empty();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(Map<String, Object> history) {
        return history.get("rows") instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
    }

    private static OptionalDouble lastPnl(Map<String, Object> history) {
        List<Map<String, Object>> r = rows(history);
        return r.isEmpty() ? OptionalDouble.empty() : number(r.get(r.size() - 1).get("pnl"));
    }

    private static OptionalDouble breaches(Map<String, Object> history) {
        List<Map<String, Object>> r = rows(history);
        return r.isEmpty() ? OptionalDouble.empty() : OptionalDouble.of(r.stream().filter(x -> Boolean.TRUE.equals(x.get("exception"))).count());
    }
}
