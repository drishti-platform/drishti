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
package com.ash.drishtiplatform.framework.server.home;

import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.api.kernel.home.HomeFigures;
import com.ash.drishtiplatform.api.kernel.home.HomeData;
import com.ash.drishtiplatform.api.kernel.home.MeasureSource;
import com.ash.drishtiplatform.api.kernel.home.HomeTable;
import com.ash.drishtiplatform.api.kernel.home.HomeDefinition;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.loads.ExpectationService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The home tables (ROLE_HOME_SUTRAS.md 2): each Home's rows for one person, from the engines' own answers and the stored events and drivers.
 * Nothing is computed here beyond a difference against an earlier day (a figure minus its earlier figure); the engines own every number and
 * {@code changes} owns the comparison. Every call reads as the person, earlier days included (never the firm snapshot), so row rules and
 * masks apply; a missing engine or day gives no rows.
 */
public final class HomeTables {

    /** The tables the server itself serves (a module adds more with a {@link HomeTable} bean). */
    public static final Set<String> BUILT_IN = Set.copyOf(List.of("home_meta", "home_kpis", "home_kpi_history", "home_exceptions", "home_changes", "home_desk_limits",
                "home_exposure", "home_digest", "home_stress", "home_mnemonics", "home_calendar", "home_news", "home_loads", "home_held_changes", "home_model_runs",
                "home_margin_calls", "home_backtest", "home_indicators", "home_indicator_history", "home_positions", "home_pnl_days", "home_market_tiles",
                "home_needs", "home_pinned"));

    private final HomeStore store;
    private final HomeClock clock;
    private final Map<String, MeasureSource> sources = new LinkedHashMap<>();
    private final Map<String, HomeTable> extra = new LinkedHashMap<>();
    private final ChangeEngineHost changes;
    private final Supplier<List<ExpectationService.State>> loadStates;
    /** Whether a person may open a kind (their roles and the kind's pack): load states and feed events of other packs are not theirs to see. */
    private final java.util.function.BiPredicate<Principal, String> mayOpen;
    private final HomeProperties props;
    private final HomePersonal personal;
    /** Whether a person is offered a mnemonic in the launch bar ({@link #launchable}); a server without a module registry offers all. */
    private java.util.function.BiPredicate<Principal, String> mayLaunch = (p, mnemonic) -> true;

    public HomeTables(HomeProperties props, HomeStore store, HomeClock clock, List<MeasureSource> sources, List<HomeTable> extra, ChangeEngineHost changes,
            Supplier<List<ExpectationService.State>> loadStates, java.util.function.BiPredicate<Principal, String> mayOpen) {
        this(props, store, clock, sources, extra, changes, loadStates, mayOpen, HomePersonal.NONE);
    }

    public HomeTables(HomeProperties props, HomeStore store, HomeClock clock, List<MeasureSource> sources, List<HomeTable> extra, ChangeEngineHost changes,
            Supplier<List<ExpectationService.State>> loadStates, java.util.function.BiPredicate<Principal, String> mayOpen, HomePersonal personal) {
        this.personal = personal;
        this.props = props;
        this.store = store;
        this.clock = clock;
        sources.forEach(s -> this.sources.put(s.engine(), s));
        extra.forEach(t -> this.extra.put(t.name(), t));
        this.changes = changes;
        this.loadStates = loadStates;
        this.mayOpen = mayOpen;
    }

    /** The rule the launch bar is filtered by; set once, as the tables are made. */
    HomeTables launching(java.util.function.BiPredicate<Principal, String> rule) {
        this.mayLaunch = rule;
        return this;
    }

    /**
     * The command line's own rule, asked for a mnemonic as typed ({@code VAR BANK}; a command of two words such as {@code PLAY VAR} is asked
     * whole): the person may use the function (a function that only waits for data stays: its page says what to bind) and its module is one
     * they have switched on for themselves.
     */
    static java.util.function.BiPredicate<Principal, String> launchable(com.ash.drishtiplatform.framework.registry.AccessRegistry registry,
            java.util.function.Function<Principal, com.ash.drishtiplatform.framework.registry.Subject> subject,
            Supplier<com.ash.drishtiplatform.api.kernel.module.ActiveModules> activation) {
        return (p, mnemonic) -> {
            String[] parts = mnemonic.strip().toUpperCase(java.util.Locale.ROOT).split("\\s+");
            String two = parts.length > 1 ? parts[0] + " " + parts[1] : parts[0];
            String word = registry.moduleOfFunction(two).isPresent() ? two : parts[0];
            java.util.Optional<String> module = registry.moduleOfFunction(word);
            var who = subject.apply(p);
            boolean allowed = registry.functionAllowed(who, word)
                    || registry.dataGateReason(word).isPresent() && module.map(m -> registry.moduleAllowed(who, m)).orElse(true);
            if (!allowed || module.isEmpty()) {
                return allowed;
            }
            var act = activation.get();
            Set<String> mine = act == null ? null : act.active(p);
            return mine == null || mine.contains(module.get());
        };
    }

    /** Every table a Home may read. */
    public Set<String> names() {
        Set<String> out = new java.util.TreeSet<>(BUILT_IN);
        out.addAll(extra.keySet());
        com.ash.drishtiplatform.api.extension.Extensions.of(HomeTable.class).forEach(t -> out.add(t.name()));       // a loaded module's own tables
        return out;
    }

    public Optional<List<Map<String, Object>>> rows(String table, Principal p, HomeDefinition h) {
        return rows(table, p, h, null);
    }

    /** One table's rows; {@code since} (null: the Home's cut-off) is where a window-reading table such as {@code home_digest} starts. */
    public Optional<List<Map<String, Object>>> rows(String table, Principal p, HomeDefinition h, Instant since) {
        HomeTable.Context c = new HomeTable.Context(p, h, clock.today(), clock.previous(), since);
        HomeTable own = HomeSources.table(extra, table);
        if (own != null) {
            return own.homes().isEmpty() || own.homes().contains(h.name()) ? Optional.of(own.rows(c)) : Optional.empty();   // a module's table is its Homes' only
        }
        return switch (table) {
            case "home_digest" -> Optional.of(digest(c));
            case "home_meta" -> Optional.of(meta(c));
            case "home_kpis" -> Optional.of(kpis(c));
            case "home_kpi_history" -> Optional.of(history(c));
            case "home_exceptions" -> Optional.of(exceptions(c));
            case "home_changes" -> Optional.of(changes(c));
            case "home_stress" -> Optional.empty();            // TODO(R2): computed stress results (computed-risk-measures rule), no engine view yet: absent
            case "home_mnemonics" -> Optional.of(mnemonics(c));
            case "home_loads" -> Optional.of(loads(p));
            case "home_needs" -> Optional.of(needs(p));
            case "home_pinned" -> Optional.of(pinned(c));
            case "home_calendar", "home_news" -> Optional.empty();   // TODO(R2): the economy module's calendar and headline feeds: absent until served
            // TODO(R2): each is served by the module that owns the data (a HomeTable bean): the edit module's held changes, the model-run ledger,
            // the risk module's margin calls (the collateral engine) and backtest (the VaR history: its VarHomeBacktest, done), the economy
            // module's indicators; until then the table is absent and a templated Home leaves its panel out (a hand-written one shows its empty words)
            case "home_held_changes", "home_model_runs", "home_margin_calls", "home_backtest", "home_indicators", "home_indicator_history", "home_positions",
                "home_pnl_days", "home_market_tiles" ->
                Optional.empty();
            default -> limitTable(c, table);
        };
    }

    /** Most rows "Needs you" shows. */
    static final int NEEDS_MAX = 8;

    /**
     * "Needs you": what waits for this person and nobody else, worst first: the alerts raised for them (not resolved, not snoozed) and the
     * approvals in their inbox (never their own item while four eyes apply). SEVERITY is high, medium or low like the exceptions; COMMAND opens
     * the page that owns the item.
     */
    private List<Map<String, Object>> needs(Principal p) {
        Instant now = clock.now();
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> a : personal.alerts(p)) {
            if ("resolved".equals(a.get("stage")) || snoozed(a.get("snoozedUntil"), now)) {
                continue;
            }
            String message = String.valueOf(a.getOrDefault("message", ""));
            out.add(row("SEVERITY", alertSeverity(String.valueOf(a.get("severity"))), "MESSAGE", "Alert: " + a.get("title") + (message.isBlank() ? "" : " - " + message),
                    "SUBJECT", String.valueOf(a.get("rule")), "COMMAND", "ALERTS", "KIND", "alert"));
        }
        for (var e : personal.inbox(p)) {
            var i = e.item();
            if (!i.pending() || !i.mayDecide()) {
                continue;
            }
            out.add(row("SEVERITY", e.dueSoon() ? "high" : "medium", "MESSAGE", "Approve: " + i.title() + " (from " + i.maker() + ")",
                    "SUBJECT", i.kind() + "/" + i.id(), "COMMAND", "APPROVALS", "KIND", "approval"));
        }
        List<String> order = List.of("high", "medium", "low");
        out.sort(Comparator.comparingInt(m -> order.indexOf(m.get("SEVERITY"))));       // stable: alerts before approvals within a severity
        out.forEach(HomeTables::chip);
        return out.size() > NEEDS_MAX ? new ArrayList<>(out.subList(0, NEEDS_MAX)) : out;
    }

    private static String alertSeverity(String s) {
        return switch (s) {
            case "critical", "high", "error", "bad" -> "high";
            case "low", "info" -> "low";
            default -> "medium";
        };
    }

    private static boolean snoozed(Object until, Instant now) {
        try {
            return until != null && Instant.parse(String.valueOf(until)).isAfter(now);
        } catch (java.time.DateTimeException e) {
            return false;
        }
    }

    /**
     * "Pinned": the entities this person pinned (KIND, ID), in the order they pinned them; one the Home follows (a measure of its measures file
     * whose subjects are of the pin's kind) carries its figure as the person sees it now and its change since the previous business day:
     * MEASURE, VALUE_TEXT and CHANGE_CELL ({@code "+5.4m pos"}); a pin nothing follows has the kind and the id only.
     */
    private List<Map<String, Object>> pinned(HomeTable.Context c) {
        List<Map<String, Object>> out = new ArrayList<>();
        Map<String, Map<String, Double>> now = new LinkedHashMap<>(), was = new LinkedHashMap<>();
        for (Map<String, Object> e : personal.pinned(c.person())) {
            String kind = String.valueOf(e.get("kind")), id = String.valueOf(e.get("id"));
            Map<String, Object> r = row("KIND", kind, "ID", id);
            for (HomeDefinition.Follow f : c.home().measures().follow()) {
                MeasureSource s = HomeSources.find(sources, f.engine());
                if (s == null || !s.on() || !f.subjects().equalsIgnoreCase(kind)) {
                    continue;
                }
                String key = f.engine() + "|" + f.measure() + "|" + f.subjects();
                Map<String, Double> n = now.computeIfAbsent(key, k -> byName(s.values(c.person(), f.measure(), f.subjects(), c.today())));
                Double v = n.get(id);
                if (v == null) {
                    continue;
                }
                Map<String, Double> w = was.computeIfAbsent(key, k -> s.holds(c.previous()) ? byName(s.values(c.person(), f.measure(), f.subjects(), c.previous())) : Map.of());
                r.put("MEASURE", f.measure());
                r.put("VALUE_TEXT", HomeFigures.text(v, f.fmt()));
                r.put("CHANGE_CELL", HomeFigures.toned(w.get(id) == null ? null : v - w.get(id), f.fmt()));
                break;
            }
            out.add(r);
        }
        return out;
    }

    private static Map<String, Double> byName(List<HomeData.MeasureValue> values) {
        Map<String, Double> m = new LinkedHashMap<>();
        values.forEach(v -> m.put(v.subject(), v.value()));
        return m;
    }

    private LocalTime cutoff(HomeDefinition h) {
        return cutoff(props, h);
    }

    private String cutoffWords(HomeDefinition h) {
        return clock.words(cutoff(h));
    }

    /** The Home's reference cut-off: its measures file's, else the site's. */
    static LocalTime cutoff(HomeProperties props, HomeDefinition h) {
        return h.measures().cutoff() == null ? props.cutoffTime() : LocalTime.parse(h.measures().cutoff());
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    private List<Map<String, Object>> meta(HomeTable.Context c) {
        return List.of(row("BUSINESS_DATE", c.today().toString(), "SINCE", clock.words(cutoff(c.home()))));
    }

    /**
     * The KPI strip: each figure as the person sees it now and on the previous business day, written by the server so the console only draws
     * it (ROLE_HOME_SUTRAS.md 6): VALUE and DELTA (numbers), FMT, VALUE_TEXT, DELTA_TEXT and DELTA_TONE, HIST (the figure over its {@code history}
     * days, as a sparkline's text), NOTE (its limit and the share used, the count it is part of, or what the change is against), USE and TONE
     * (the share's tone, or {@code warn} when a count is short of its whole), CAPTION and OPEN as before.
     */
    private List<Map<String, Object>> kpis(HomeTable.Context c) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (HomeDefinition.Kpi k : c.home().measures().kpis()) {
            MeasureSource s = HomeSources.find(sources, k.engine());
            if (s == null || !s.on()) {
                continue;                                       // an engine that is off drops its figures (engine switch)
            }
            s.kpi(c.person(), k.measure(), k.args(), c.today()).ifPresent(v -> {
                OptionalDouble earlier = s.kpi(c.person(), k.measure(), k.args(), c.previous());     // as the person too: never a firm figure
                Double w = earlier.isPresent() ? earlier.getAsDouble() : null;
                Double d = w == null ? null : v - w;
                Double limit = k.limit() == null ? null : boxed(s.kpi(c.person(), k.limit(), k.args(), c.today()));
                Double whole = k.of() == null ? null : boxed(s.kpi(c.person(), k.of(), k.args(), c.today()));
                if (k.of() != null && (whole == null || whole == 0)) {
                    return;                                    // a count of nothing (no module reports, no source): the tile says nothing, so it is left out
                }
                Double use = limit == null || limit == 0 ? null : Math.abs(v) / limit;
                String note = limit != null ? "limit " + HomeFigures.text(limit, k.fmt()) + " · " + HomeFigures.text(use, "pct0")
                        : whole != null ? "of " + HomeFigures.text(whole, k.fmt())
                        : w != null ? "vs " + HomeClock.day(c.previous()).substring(0, HomeClock.day(c.previous()).length() - 5)
                        : "as of " + HomeClock.day(c.today()).substring(0, HomeClock.day(c.today()).length() - 5);
                String tone = use != null ? HomeFigures.tone(use) : whole != null ? (v >= whole ? "ok" : "warn") : "";
                List<Double> series = new ArrayList<>();
                for (int i = k.history(); i >= 1; i--) {
                    s.kpi(c.person(), k.measure(), k.args(), c.today().minusDays(i)).ifPresent(series::add);
                }
                if (!series.isEmpty()) {
                    series.add(v);
                }
                out.add(row("LABEL", k.label(), "VALUE", v, "DELTA", d, "CAPTION", w == null ? "no earlier figure" : "since " + c.previous(),
                        "OPEN", k.open(), "FMT", k.fmt(), "VALUE_TEXT", whole != null ? HomeFigures.text(v, k.fmt()) + "/" + HomeFigures.text(whole, k.fmt())
                        : HomeFigures.text(v, k.fmt()), "DELTA_TEXT", HomeFigures.delta(d, k.fmt()), "DELTA_TONE", HomeFigures.signTone(d),
                        "HIST", HomeFigures.spark(series), "NOTE", note, "USE", use, "TONE", tone));
            });
        }
        return out;
    }

    private static Double boxed(OptionalDouble o) {
        return o.isPresent() ? o.getAsDouble() : null;
    }

    /**
     * Each KPI's earlier figures, asked of its engine as the person for every day of its {@code history} (the person's row rules and masks apply
     * to every point): a figure stored for the firm would show a restricted person the firm's series (session isolation).
     */
    private List<Map<String, Object>> history(HomeTable.Context c) {
        int most = c.home().measures().kpis().stream().mapToInt(HomeDefinition.Kpi::history).max().orElse(0);
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = most; i >= 1; i--) {
            LocalDate d = c.today().minusDays(i);
            for (HomeDefinition.Kpi k : c.home().measures().kpis()) {
                MeasureSource s = HomeSources.find(sources, k.engine());
                if (i > k.history() || s == null || !s.on()) {
                    continue;
                }
                s.kpi(c.person(), k.measure(), k.args(), d).ifPresent(v -> out.add(row("LABEL", k.label(), "DATE", d.toString(), "VALUE", v)));
            }
        }
        return out;
    }

    /** A use-bar table an engine declares ({@link MeasureSource#limitTables}); a named table of an engine that is absent answers no rows. */
    private Optional<List<Map<String, Object>>> limitTable(HomeTable.Context c, String table) {
        for (MeasureSource s : HomeSources.all(sources)) {
            for (MeasureSource.LimitTable t : s.limitTables()) {
                if (t.table().equals(table)) {
                    return s.on() ? Optional.of(limits(c, s, t)) : Optional.empty();   // an engine that is off: the table is absent, its panel left out
                }
            }
        }
        return Optional.empty();                                // no engine on this server declares it: absent, its panel left out
    }

    /** Most earlier days a use table's sparkline asks (calendar days; only the days the engine holds are asked). */
    static final int ROW_HISTORY_DAYS = 30;

    /**
     * A use table: name, the measure (its own name), LIMIT, CHANGE, USE and TONE as before, and for the console to draw: HIST (the subject's measure
     * over the held days of the last {@link #ROW_HISTORY_DAYS}, as a sparkline's text), CHANGE_PCT, USE_BAR ({@code "0.94 bad"}), CHANGE_CELL
     * ({@code "+5.4m pos"}) and the table's {@code extras} as columns of their own name. The command a row opens is the panel's (its domain's words).
     */
    private List<Map<String, Object>> limits(HomeTable.Context c, MeasureSource s, MeasureSource.LimitTable t) {
        String measure = t.measure(), kind = t.subjectKind(), nameCol = t.nameColumn();
        Map<String, Double> was = new LinkedHashMap<>();                 // the earlier day as the person sees it, never the firm's figure
        s.values(c.person(), measure, kind, c.previous()).forEach(v -> was.put(v.subject(), v.value()));
        Map<String, List<Double>> hist = new LinkedHashMap<>();
        for (int i = ROW_HISTORY_DAYS; i >= 1; i--) {
            LocalDate d = c.today().minusDays(i);
            if (d.equals(c.previous())) {
                was.forEach((k, v) -> hist.computeIfAbsent(k, x -> new ArrayList<>()).add(v));
                continue;
            }
            for (HomeData.MeasureValue v : s.values(c.person(), measure, kind, d)) {
                hist.computeIfAbsent(v.subject(), x -> new ArrayList<>()).add(v.value());
            }
        }
        Map<String, Map<String, Double>> extras = new LinkedHashMap<>();
        for (String x : t.extras()) {
            Map<String, Double> m = new LinkedHashMap<>();
            s.values(c.person(), x, kind, c.today()).forEach(v -> m.put(v.subject(), v.value()));
            extras.put(x, m);
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (HomeData.LimitRow r : s.limits(c.person(), measure, kind, c.today())) {
            Double w = was.get(r.name());
            Double use = r.limit() == null || r.limit() == 0 ? null : r.value() / r.limit();
            Double change = w == null ? null : r.value() - w;
            List<Double> series = new ArrayList<>(hist.getOrDefault(r.name(), List.of()));
            series.add(r.value());
            Map<String, Object> m = row(nameCol, r.name(), measure, r.value(), "LIMIT", r.limit(), "CHANGE", change, "USE", use, "TONE", HomeFigures.tone(use),
                    "HIST", HomeFigures.spark(series), "CHANGE_PCT", w == null || w == 0 ? null : change / Math.abs(w), "USE_BAR", HomeFigures.bullet(use),
                    "CHANGE_CELL", HomeFigures.toned(change, "compact"));
            extras.forEach((x, vals) -> m.put(x, vals.get(r.name())));
            out.add(m);
        }
        out.sort(Comparator.comparingDouble((Map<String, Object> m) -> m.get("USE") instanceof Double u ? u : 0).reversed());
        return out;
    }

    /** A use-bar's tone, decided here so the console only draws it (the server computes risk): none when there is no limit (HomeFigures). */
    static String tone(Double use) {
        return HomeFigures.tone(use);
    }

    // ----------------------------------------------------------------------------------------------------------- exceptions

    private List<Map<String, Object>> exceptions(HomeTable.Context c) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (HomeDefinition.Rule r : c.home().measures().exceptions()) {
            String[] cmp = r.when().trim().split("\\s+");
            if (cmp.length == 3 && cmp[1].equals(">=")) {
                measureRule(c, r, cmp[0], Double.parseDouble(cmp[2]), out);
            } else if (r.when().equals("load-failed") || r.when().equals("feed-late")) {
                stateRule(c, r, out);
            } else if (sources.get(PlatformHome.ENGINE) instanceof PlatformHome ph) {
                platformRule(c, ph, r, out);
            }                                                   // TODO(R2): order-rejected and other trading states, from the trading module
        }
        List<String> order = List.of("high", "medium", "low");
        out.sort(Comparator.comparingInt(m -> order.indexOf(m.get("SEVERITY"))));
        out.forEach(HomeTables::chip);
        return out;
    }

    /** The severity as a chip cell's text ({@code "HIGH bad"}): the console draws it, the server says the tone. */
    static void chip(Map<String, Object> m) {
        String sev = String.valueOf(m.get("SEVERITY"));
        m.put("SEV_CHIP", switch (sev) {
            case "high" -> "HIGH bad";
            case "medium" -> "MED warn";
            case "low" -> "LOW accent";
            default -> sev.toUpperCase(java.util.Locale.ROOT) + " muted";
        });
    }

    private void measureRule(HomeTable.Context c, HomeDefinition.Rule r, String measure, double threshold, List<Map<String, Object>> out) {
        for (HomeDefinition.Follow f : c.home().measures().follow()) {
            MeasureSource s = HomeSources.find(sources, f.engine());
            if (!f.measure().equals(measure) || s == null || !s.on()) {
                continue;
            }
            for (HomeData.MeasureValue v : s.values(c.person(), measure, f.subjects(), c.today())) {
                if (v.value() >= threshold && !already(out, r, v.subject())) {
                    out.add(row("SEVERITY", r.severity(), "MESSAGE", text(r.text(), v.subject(), measure, measure.equals("LIM_USE") ? Math.round(v.value() * 100) + "%" : compact(v.value()), ""),
                            "SUBJECT", v.subject(), "COMMAND", r.open().replace("{subject}", v.subject())));
                }
            }
        }
    }

    /** A subject that already has a higher rule's row does not get the lower one (95% is high, not also medium). */
    private static boolean already(List<Map<String, Object>> out, HomeDefinition.Rule r, String subject) {
        return out.stream().anyMatch(m -> subject.equals(m.get("SUBJECT")));
    }

    private void stateRule(HomeTable.Context c, HomeDefinition.Rule r, List<Map<String, Object>> out) {
        for (ExpectationService.State s : states(c.person())) {
            boolean failed = ExpectationService.FAILED.equals(s.state());
            boolean late = ExpectationService.LATE.equals(s.state()) || ExpectationService.MISSING.equals(s.state());
            if (r.when().equals("load-failed") ? !failed : !late) {
                continue;
            }
            String subject = s.pack() + "/" + s.kind();
            long minutes = s.deadline() == null ? 0 : Math.max(0, Duration.between(s.deadline(), clock.now()).toMinutes());
            out.add(row("SEVERITY", r.severity(), "MESSAGE", text(r.text(), subject, "", "", String.valueOf(minutes)), "SUBJECT", subject, "COMMAND", r.open()));
        }
    }

    /**
     * The platform's rules: {@code source-down}, {@code source-stale} (a connector behind its stale-after), {@code kind-gap} (a business day missing
     * between a kind's held dates) and {@code kind-behind} (a kind whose newest date is before the previous business day).
     */
    private void platformRule(HomeTable.Context c, PlatformHome ph, HomeDefinition.Rule r, List<Map<String, Object>> out) {
        switch (r.when()) {
            case "source-down", "source-stale" -> ph.sources(c.person()).stream()
                    .filter(s -> r.when().equals("source-down") ? Health.State.DOWN.name().equals(s.state()) : s.stale())
                    .forEach(s -> out.add(row("SEVERITY", r.severity(), "MESSAGE", text(r.text(), s.name(), "", "", ""), "SUBJECT", s.name(),
                            "COMMAND", r.open().replace("{subject}", s.name()))));
            case "kind-gap", "kind-behind" -> ph.kinds(c.person()).stream()
                    .filter(k -> r.when().equals("kind-gap") ? k.gaps() > 0 : k.behind() > 1)
                    .forEach(k -> out.add(row("SEVERITY", r.severity(), "MESSAGE", text(r.text(), k.kind(), "", r.when().equals("kind-gap") ? String.valueOf(k.gaps())
                            : String.valueOf(k.behind()), ""), "SUBJECT", k.kind(), "COMMAND", r.open().replace("{subject}", k.kind()))));
            default -> { }
        }
    }

    private static String text(String t, String subject, String measure, String value, String minutes) {
        return t.replace("{subject}", subject).replace("{measure}", measure).replace("{value}", value).replace("{minutes}", minutes);
    }

    private static String compact(double v) {
        double a = Math.abs(v);
        return a >= 1e9 ? String.format("%.1fB", v / 1e9) : a >= 1e6 ? String.format("%.1fM", v / 1e6) : a >= 1e3 ? String.format("%.0fK", v / 1e3) : String.format("%.0f", v);
    }

    /** The loads that need a look (late, missing, failed), as the loader's expectations state them. */
    private List<Map<String, Object>> loads(Principal p) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (ExpectationService.State s : states(p)) {
            out.add(row("PACK", s.pack(), "KIND", s.kind(), "BUSINESS_DATE", String.valueOf(s.businessDate()), "STATE", s.state(), "DEADLINE",
                    s.deadline() == null ? "" : s.deadline().toString()));
        }
        return out;
    }

    /** The load states of the kinds the person may open (pre-gate S4: never another pack's loads). */
    private List<ExpectationService.State> states(Principal p) {
        return loadStates.get().stream().filter(s -> mayOpen.test(p, s.kind())).toList();
    }

    /** A feed event ({@code pack/kind}) of a kind the person may open. */
    private boolean feedSeen(Principal p, HomeData.Event e) {
        int slash = e.subject().indexOf('/');
        return mayOpen.test(p, slash < 0 ? e.subject() : e.subject().substring(slash + 1));
    }

    // ----------------------------------------------------------------------------------------------------------- changes

    private List<Map<String, Object>> changes(HomeTable.Context c) {
        if (!changes.available()) {
            return HomeChanges.moves(c, sources, cutoffWords(c.home()));   // until the changes engine is hosted (R2): the moves, with the largest beneath
        }
        Set<String> visible = new HashSet<>();
        List<HomeData.MeasureValue> now = new ArrayList<>();
        List<HomeData.MeasureValue> then = new ArrayList<>();          // the earlier day as the person sees it, never the firm's figures
        for (HomeDefinition.Follow f : c.home().measures().follow()) {
            MeasureSource s = HomeSources.find(sources, f.engine());
            if (s != null && s.on()) {
                List<HomeData.MeasureValue> v = s.values(c.person(), f.measure(), f.subjects(), c.today());
                now.addAll(v);
                v.forEach(x -> visible.add(x.subjectKind() + "|" + x.subject()));
                List<HomeData.MeasureValue> w = s.values(c.person(), f.measure(), f.subjects(), c.previous());
                then.addAll(w);
                w.forEach(x -> visible.add(x.subjectKind() + "|" + x.subject()));
            }
        }
        java.time.Instant since = clock.cutoff(c.previous(), cutoff(c.home()));
        List<HomeData.Event> events = new ArrayList<>();
        for (LocalDate d : List.of(c.previous(), c.today())) {
            for (HomeData.Event e : store.events(d, since)) {
                if (c.home().measures().events().contains(e.kind()) && (e.subjectKind().equals("feed") ? feedSeen(c.person(), e) : visible.contains(e.subjectKind() + "|" + e.subject()))) {
                    events.add(e);                              // TODO(R2): trade events by the trade's row rules, not by the measures' subjects
                }
            }
        }
        List<HomeData.Driver> drivers = store.drivers(c.today()).stream().filter(d -> visible.contains(d.subjectKind() + "|" + d.subject())).toList();
        List<Map<String, Object>> out = new ArrayList<>();
        for (HomeData.Change ch : changes.changes(c.person(), then, now, c.home().measures().follow(), events, drivers, 200)) {
            out.add(row("SUBJECT", ch.subject(), "SUBJECT_KIND", ch.subjectKind(), "MEASURE", ch.measure(), "KIND", ch.kind(), "THEN", ch.then(), "NOW", ch.now(),
                    "CHANGE", ch.change(), "CHANGE_PCT", ch.then() == null || ch.then() == 0 ? null : ch.change() / Math.abs(ch.then()),
                    "THEN_TEXT", HomeFigures.text(ch.then(), "compact"), "NOW_TEXT", HomeFigures.text(ch.now(), "compact"),
                    "CHANGE_CELL", HomeFigures.toned(ch.change(), "compact"), "WHY", ch.why(), "SINCE", cutoffWords(c.home()), "COMMAND", ch.command()));
        }
        return out;
    }

    /**
     * What the server recorded since {@code c.since()} (the Home's cut-off when none), for "since your last visit": the events of the Home's kinds
     * (loads, limit moves and the like) and each followed measure that has moved since the snapshot of that day, for the subjects the person may
     * see. Newest first; the figures are the engines' own, only compared here.
     */
    private List<Map<String, Object>> digest(HomeTable.Context c) {
        Instant since = c.since() != null ? c.since() : clock.cutoff(c.previous(), cutoff(c.home()));
        LocalDate first = since.atZone(clock.zone()).toLocalDate();
        if (first.isBefore(c.today().minusDays(30))) {
            first = c.today().minusDays(30);
        }
        LocalDate ref = first.isAfter(c.previous()) ? c.previous() : first;          // the day the window starts from
        Set<String> visible = new HashSet<>();
        List<HomeData.MeasureValue> now = new ArrayList<>();
        Map<String, Double> then = new LinkedHashMap<>();              // that day as the person sees it, never the firm's figures
        for (HomeDefinition.Follow f : c.home().measures().follow()) {
            MeasureSource s = HomeSources.find(sources, f.engine());
            if (s != null && s.on()) {
                List<HomeData.MeasureValue> v = s.values(c.person(), f.measure(), f.subjects(), c.today());
                now.addAll(v);
                v.forEach(x -> visible.add(x.subjectKind() + "|" + x.subject()));
                s.values(c.person(), f.measure(), f.subjects(), ref).forEach(x -> then.put(x.subjectKind() + "|" + x.subject() + "|" + x.measure(), x.value()));
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (LocalDate d = first; !d.isAfter(c.today()); d = d.plusDays(1)) {
            for (HomeData.Event e : store.events(d, since)) {
                if (c.home().measures().events().contains(e.kind()) && (e.subjectKind().equals("feed") ? feedSeen(c.person(), e) : visible.contains(e.subjectKind() + "|" + e.subject()))) {
                    out.add(row("AT", e.at().toString(), "KIND", e.kind(), "SUBJECT", e.subject(), "TEXT", e.text()));
                }
            }
        }
        for (HomeData.MeasureValue v : now) {
            Double was = then.get(v.subjectKind() + "|" + v.subject() + "|" + v.measure());
            HomeDefinition.Follow f = c.home().measures().follow().stream().filter(x -> x.measure().equals(v.measure())).findFirst().orElse(null);
            if (was == null || f == null) {
                continue;
            }
            double diff = v.value() - was;
            if (Math.abs(diff) > 0 && Math.abs(diff) >= f.minAbs() && (was == 0 || Math.abs(diff / was) >= f.minRel())) {
                out.add(row("AT", clock.now().toString(), "KIND", "move", "SUBJECT", v.subject(), "TEXT",
                        v.subject() + " " + v.measure() + " " + HomeFigures.text(was, f.fmt()) + " to " + HomeFigures.text(v.value(), f.fmt()) + " ("
                        + HomeFigures.delta(diff, f.fmt()) + ")"));
            }
        }
        out.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.get("AT"))).reversed());
        java.time.format.DateTimeFormatter when = java.time.format.DateTimeFormatter.ofPattern("dd MMM HH:mm", java.util.Locale.ENGLISH);
        for (Map<String, Object> m : out) {                    // the time in the site's zone, as the panel shows it
            try {
                m.put("WHEN", Instant.parse(String.valueOf(m.get("AT"))).atZone(clock.zone()).format(when));
            } catch (java.time.DateTimeException e) {
                m.put("WHEN", "");
            }
        }
        return out.size() > 50 ? new ArrayList<>(out.subList(0, 50)) : out;
    }

    /** The Home's own quick list (its measures file); TODO(R2): the person's most used mnemonics from their settings go first. */
    private List<Map<String, Object>> mnemonics(HomeTable.Context c) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, String> m : c.home().measures().mnemonics()) {
            if (!mayLaunch.test(c.person(), m.get("mnemonic"))) {
                continue;                                               // a chip the command line would refuse is not offered
            }
            out.add(row("MNEMONIC", m.get("mnemonic"), "ABOUT", m.getOrDefault("about", "")));
        }
        return out;
    }

}
