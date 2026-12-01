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
package com.ash.drishti.server.home;

import com.ash.drishti.api.SourcePlugin;
import com.ash.drishti.engine.source.SourceRegistry;
import com.ash.drishti.kernel.api.home.HomeData;
import com.ash.drishti.kernel.api.home.HomeTable;
import com.ash.drishti.kernel.api.home.MeasureSource;
import com.ash.drishti.kernel.api.security.Principal;
import com.ash.drishti.server.lifecycle.LifecycleService;
import com.ash.drishti.server.loads.ExpectationService;
import com.ash.drishti.server.loads.LoadRecord;
import com.ash.drishti.server.loads.LoadService;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

/**
 * The platform's own picture for every Home, from what the server already keeps (no module needed, any domain): the connectors and the kinds
 * they hold (their health, last update and the business dates each kind holds), the engines and modules on the health board, the loads of the
 * day and the loads the expectations flag. It is the {@code platform} engine of the measures files (counts for the KPI strip) and serves the
 * kernel's home tables:
 *
 * <table>
 * <caption>Tables</caption>
 * <tr><td>{@code home_status}</td><td>LABEL, VALUE, TONE: the status line (business date, the cut-off, sources up, loads late or failed, engines)</td></tr>
 * <tr><td>{@code home_health}</td><td>SOURCE, STATE, KINDS, UPDATED, AGE, TONE, COMMAND: one row a connector, worst first</td></tr>
 * <tr><td>{@code home_table_days}</td><td>KIND, SOURCE, DAYS, LATEST, BEHIND, TONE, COMMAND: one row a kind, its last {@link #DAYS} calendar days as a strip
 * (held {@code ok}, a gap {@code bad}, not yet {@code warn}, no business day or before the first held {@code none})</td></tr>
 * <tr><td>{@code home_load_log}</td><td>AT, WHAT, STATUS, ROWS, TOOK, TONE, COMMAND: the loads received today, newest first</td></tr>
 * <tr><td>{@code home_components}</td><td>NAME, TYPE, STATE, NOTE, TONE: the engines and modules of the health board</td></tr>
 * </table>
 * Every row is filtered for the person: a connector or kind they may not open is not theirs to see.
 */
public final class PlatformHome implements MeasureSource {

    /** The engine word of the measures files. */
    public static final String ENGINE = "platform";

    /** Calendar days a {@code home_table_days} strip covers. */
    public static final int DAYS = 14;

    /** Most rows of the kinds table (worst first). */
    static final int MOST_KINDS = 40;

    private final Supplier<SourceRegistry> registry;
    private final Supplier<LifecycleService> board;
    private final Supplier<LoadService> loads;
    private final Supplier<List<ExpectationService.State>> attention;
    private final HomeClock clock;
    private final BiPredicate<Principal, String> mayOpen;
    private final HomePersonal personal;

    public PlatformHome(Supplier<SourceRegistry> registry, Supplier<LifecycleService> board, Supplier<LoadService> loads,
            Supplier<List<ExpectationService.State>> attention, HomeClock clock, BiPredicate<Principal, String> mayOpen, HomePersonal personal) {
        this.registry = registry;
        this.board = board;
        this.loads = loads;
        this.attention = attention;
        this.clock = clock;
        this.mayOpen = mayOpen;
        this.personal = personal == null ? HomePersonal.NONE : personal;
    }

    // ---- what the platform holds -------------------------------------------------------------------------------------------------

    /** One connector as the person sees it: its kinds they may open, its health and last update. */
    record Source(String name, String state, boolean stale, List<String> kinds, Instant updated, SourcePlugin plugin) {
        String tone() {
            return "DOWN".equals(state) ? "bad" : "UP".equals(state) && !stale ? "ok" : "warn";
        }
    }

    List<Source> sources(Principal p) {
        SourceRegistry r = registry.get();
        if (r == null) {
            return List.of();
        }
        List<Source> out = new ArrayList<>();
        for (SourcePlugin s : r.plugins()) {
            var m = s.manifest();
            List<String> kinds = m.kinds().stream().filter(k -> mayOpen.test(p, k)).sorted().toList();
            if (kinds.isEmpty() && !m.kinds().isEmpty()) {
                continue;                                               // none of its kinds is the person's
            }
            String state;
            try {
                state = r.health(m.name()).state().name();
            } catch (RuntimeException e) {
                state = "DOWN";
            }
            var fresh = r.freshness(m.name());
            out.add(new Source(m.name(), state, fresh.stale(), kinds, fresh.lastUpdate(), s));
        }
        List<String> worst = List.of("DOWN", "SUSPENDED", "DEGRADED", "UP");
        out.sort(Comparator.comparingInt((Source s) -> worst.indexOf(s.state()) < 0 ? 0 : worst.indexOf(s.state()))
                .thenComparing(s -> !s.stale()).thenComparing(Source::name));
        return out;
    }

    List<LifecycleService.Component> components() {
        LifecycleService b = board.get();
        if (b == null) {
            return List.of();
        }
        return b.components().stream().filter(c -> c.type() == com.ash.drishti.api.lifecycle.Lifecycle.Type.ENGINE
                || c.type() == com.ash.drishti.api.lifecycle.Lifecycle.Type.MODULE).toList();
    }

    List<ExpectationService.State> flagged(Principal p) {
        return attention.get().stream().filter(s -> mayOpen.test(p, s.kind())).toList();
    }

    /** The loads received today (the site's zone), of the kinds the person may open, newest first. */
    List<LoadRecord> today(Principal p) {
        LoadService l = loads.get();
        if (l == null) {
            return List.of();
        }
        ZoneId zone = clock.zone();
        LocalDate day = LocalDate.ofInstant(clock.now(), zone);
        List<LoadRecord> out = new ArrayList<>();
        for (var pack : l.loadedPacks()) {
            for (LoadRecord r : l.store().list(pack.name(), null, null, null, 200)) {
                if (r.receivedAt() != null && LocalDate.ofInstant(r.receivedAt(), zone).equals(day) && mayOpen.test(p, r.kind())) {
                    out.add(r);
                }
            }
        }
        out.sort(Comparator.comparing(LoadRecord::receivedAt).reversed());
        return out;
    }

    // ---- the platform engine of the measures files -------------------------------------------------------------------------------

    @Override
    public String engine() {
        return ENGINE;
    }

    @Override
    public boolean on() {
        return true;
    }

    /** The platform answers for the business date only: its picture is now, never an earlier day. */
    @Override
    public boolean holds(LocalDate date) {
        return date == null || date.equals(clock.today());
    }

    /**
     * The counts: {@code SOURCES}, {@code SOURCES_UP}, {@code SOURCES_STALE}, {@code SOURCES_DOWN}, {@code KINDS}, {@code KINDS_BEHIND} (kinds whose
     * newest held date is before the previous business day), {@code LOADS_TODAY}, {@code LOADS_FAILED} (today), {@code LOADS_LATE} (late or
     * missing now), {@code ENGINES}, {@code ENGINES_UP}, {@code MODULES}, {@code MODULES_UP}, {@code ALERTS} (the person's open alerts).
     */
    @Override
    public OptionalDouble kpi(Principal p, String measure, Map<String, Object> args, LocalDate date) {
        if (!holds(date)) {
            return OptionalDouble.empty();
        }
        return switch (measure) {
            case "SOURCES" -> count(sources(p).size());
            case "SOURCES_UP" -> count(sources(p).stream().filter(s -> "UP".equals(s.state())).count());
            case "SOURCES_STALE" -> count(sources(p).stream().filter(Source::stale).count());
            case "SOURCES_DOWN" -> count(sources(p).stream().filter(s -> "DOWN".equals(s.state())).count());
            case "KINDS" -> count(kinds(p).size());
            case "KINDS_BEHIND" -> count(kinds(p).stream().filter(k -> k.behind() > 0).count());
            case "LOADS_TODAY" -> count(today(p).size());
            case "LOADS_FAILED" -> count(today(p).stream().filter(r -> LoadRecord.FAILED.equals(r.status())).count());
            case "LOADS_LATE" -> count(flagged(p).stream().filter(s -> !ExpectationService.FAILED.equals(s.state())).count());
            case "ENGINES" -> count(components().stream().filter(c -> c.type() == com.ash.drishti.api.lifecycle.Lifecycle.Type.ENGINE).count());
            case "ENGINES_UP" -> count(components().stream().filter(c -> c.type() == com.ash.drishti.api.lifecycle.Lifecycle.Type.ENGINE && !c.counts()).count());
            case "MODULES" -> count(components().stream().filter(c -> c.type() == com.ash.drishti.api.lifecycle.Lifecycle.Type.MODULE).count());
            case "MODULES_UP" -> count(components().stream().filter(c -> c.type() == com.ash.drishti.api.lifecycle.Lifecycle.Type.MODULE && !c.counts()).count());
            case "ALERTS" -> count(personal.alerts(p).stream().filter(a -> !"resolved".equals(a.get("stage"))).count());
            default -> OptionalDouble.empty();
        };
    }

    private static OptionalDouble count(long n) {
        return OptionalDouble.of(n);
    }

    @Override
    public List<HomeData.MeasureValue> values(Principal p, String measure, String subjectKind, LocalDate date) {
        return List.of();
    }

    @Override
    public List<HomeData.LimitRow> limits(Principal p, String measure, String subjectKind, LocalDate date) {
        return List.of();
    }

    // ---- the kinds and their days ------------------------------------------------------------------------------------------------

    /** One kind of one connector: the strip of its last days, its newest held date and how many business days that is behind. */
    record Kind(String kind, String source, String days, LocalDate latest, int behind, int gaps) {
        String tone() {
            return gaps > 0 || behind > 1 ? "bad" : behind == 1 ? "warn" : "ok";
        }
    }

    List<Kind> kinds(Principal p) {
        LocalDate today = clock.today();
        Map<String, ExpectationService.State> failed = new LinkedHashMap<>();
        for (ExpectationService.State s : flagged(p)) {
            failed.put(s.kind() + "|" + s.businessDate(), s);
        }
        List<Kind> out = new ArrayList<>();
        for (Source s : sources(p)) {
            if (!s.plugin().manifest().capabilities().dated()) {
                continue;
            }
            for (String k : s.kinds()) {
                Optional<NavigableSet<LocalDate>> held;
                try {
                    held = s.plugin().heldDates(k);
                } catch (RuntimeException e) {
                    held = Optional.empty();
                }
                if (held.isEmpty() || held.get().isEmpty()) {
                    continue;                                           // a source that cannot say: no strip rather than a wrong one
                }
                NavigableSet<LocalDate> h = held.get();
                LocalDate first = h.first(), latest = h.floor(today) == null ? h.first() : h.floor(today);
                StringBuilder days = new StringBuilder();
                int gaps = 0;
                for (int i = DAYS - 1; i >= 0; i--) {
                    LocalDate d = today.minusDays(i);
                    var flag = failed.get(k + "|" + d);
                    String t;
                    if (!clock.businessDay(d) || d.isBefore(first)) {
                        t = "none";
                    } else if (flag != null) {
                        t = ExpectationService.FAILED.equals(flag.state()) || ExpectationService.MISSING.equals(flag.state()) ? "bad" : "warn";
                        gaps += "bad".equals(t) ? 1 : 0;
                    } else if (h.contains(d)) {
                        t = "ok";
                    } else if (d.isAfter(latest)) {
                        t = "warn";
                    } else {
                        t = "bad";
                        gaps++;
                    }
                    days.append(days.length() == 0 ? "" : " ").append(t);
                }
                int behind = 0;
                for (LocalDate d = latest.plusDays(1); !d.isAfter(today); d = d.plusDays(1)) {
                    behind += clock.businessDay(d) ? 1 : 0;
                }
                out.add(new Kind(k, s.name(), days.toString(), latest, behind, gaps));
            }
        }
        out.sort(Comparator.comparingInt((Kind k) -> -(k.gaps() * 100 + k.behind())).thenComparing(Kind::kind));
        return out.size() > MOST_KINDS ? new ArrayList<>(out.subList(0, MOST_KINDS)) : out;
    }

    // ---- the tables ----------------------------------------------------------------------------------------------------------------

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    /** The status line: the business date, the cut-off, then the platform's state in three counts, each toned. */
    List<Map<String, Object>> status(HomeTable.Context c, String since) {
        List<Map<String, Object>> out = new ArrayList<>();
        out.add(row("LABEL", "Business date", "VALUE", HomeClock.day(c.today()), "TONE", ""));
        out.add(row("LABEL", "Since", "VALUE", since, "TONE", ""));
        List<Source> src = sources(c.person());
        if (!src.isEmpty()) {
            long up = src.stream().filter(s -> "UP".equals(s.state()) && !s.stale()).count();
            out.add(row("LABEL", "Sources", "VALUE", up + "/" + src.size() + " up", "TONE", up == src.size() ? "ok" : src.stream().anyMatch(s -> "DOWN".equals(s.state())) ? "bad" : "warn"));
        }
        List<ExpectationService.State> f = flagged(c.person());
        long failed = f.stream().filter(s -> ExpectationService.FAILED.equals(s.state())).count();
        out.add(row("LABEL", "Loads", "VALUE", (f.size() - failed) + " late · " + failed + " failed", "TONE", failed > 0 ? "bad" : f.isEmpty() ? "ok" : "warn"));
        List<LifecycleService.Component> comps = components();
        if (!comps.isEmpty()) {
            long well = comps.stream().filter(x -> !x.counts()).count();
            out.add(row("LABEL", "Engines and modules", "VALUE", well + "/" + comps.size() + " up", "TONE", well == comps.size() ? "ok" : "warn"));
        }
        return out;
    }

    List<Map<String, Object>> health(HomeTable.Context c) {
        List<Map<String, Object>> out = new ArrayList<>();
        Instant now = clock.now();
        for (Source s : sources(c.person())) {
            out.add(row("SOURCE", s.name(), "STATE", s.stale() && "UP".equals(s.state()) ? "STALE" : s.state(), "KINDS", s.kinds().size(),
                    "UPDATED", s.updated() == null ? null : s.updated().toString(), "AGE", s.updated() == null ? "" : HomeFigures.age(Duration.between(s.updated(), now)),
                    "TONE", s.tone(), "COMMAND", "HEALTH"));
        }
        return out;
    }

    List<Map<String, Object>> tableDays(HomeTable.Context c) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Kind k : kinds(c.person())) {
            out.add(row("KIND", k.kind(), "SOURCE", k.source(), "DAYS", k.days(), "LATEST", HomeClock.day(k.latest()).substring(4, HomeClock.day(k.latest()).length() - 5),
                    "BEHIND", k.behind(), "AGE", k.behind() == 0 ? "current" : k.behind() + "d behind", "TONE", k.tone(), "COMMAND", "LOADS " + k.kind()));
        }
        return out;
    }

    List<Map<String, Object>> loadLog(HomeTable.Context c) {
        List<Map<String, Object>> out = new ArrayList<>();
        ZoneId zone = clock.zone();
        for (LoadRecord r : today(c.person())) {
            boolean bad = LoadRecord.FAILED.equals(r.status());
            String at = r.receivedAt().atZone(zone).toLocalTime().withNano(0).toString();
            out.add(row("AT", at.length() > 5 ? at.substring(0, 5) : at, "WHAT", r.pack() + "/" + r.kind() + " " + r.businessDate(), "STATUS", r.status(),
                    "ROWS", r.rows(), "TOOK", HomeFigures.age(Duration.ofMillis(Math.max(0, r.durationMs()))).replace("0m", "<1m"),
                    "TONE", bad ? "bad" : r.done() ? "ok" : "accent", "COMMAND", "LOADS " + r.kind()));
            if (out.size() >= 60) {
                break;
            }
        }
        return out;
    }

    List<Map<String, Object>> componentRows() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (LifecycleService.Component x : components()) {
            String state = x.health().state().name();
            out.add(row("NAME", x.name(), "TYPE", x.type().word(), "STATE", state, "NOTE", String.join("; ", x.health().reasons()),
                    "TONE", "UP".equals(state) ? "ok" : "DOWN".equals(state) ? "bad" : "warn"));
        }
        return out;
    }
}
