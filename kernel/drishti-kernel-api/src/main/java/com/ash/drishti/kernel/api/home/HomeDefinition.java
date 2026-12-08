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
package com.ash.drishti.kernel.api.home;

import java.util.List;
import java.util.Map;

/**
 * One Home: the file {@code <home>.home.yaml} and the {@code <home>.measures.yaml} it names (ROLE_HOME_SUTRAS.md 1 and 4). The screen
 * is a Sutra of library fragments only.
 *
 * @param name the Home's name (also the Sutra's name, {@code home-<name>})
 * @param modules the modules that must be on for the Home to be offered
 * @param sutra the Sutra file beside the Home file
 * @param arrange {@code allow} or {@code locked}: whether a person may arrange their own Home (a locked Home ignores a stored arrangement)
 * @param requires mnemonics a Home needs at least one of to be offered (empty: always); panels carry their own {@code requires:}
 * @param measures what the Home follows
 * @param template the generic Home template the screen is made from ({@code home@1}, docs/architecture/ROLE_HOME_SUTRAS.md 6), or null
 *     for a hand-written {@code sutra}
 * @param layouts the template's layout variants by name (the cockpit, the wall, ...): each {@code columns}, {@code areas}, an optional
 *     {@code large} picture and the panels of each area; empty for a hand-written Sutra
 * @param layout the variant a person sees first (the first of {@code layouts} when none is named)
 */
public record HomeDefinition(String name, String title, String description, List<String> modules, String sutra, boolean arrange,
        List<String> requires, Measures measures, String sutraText, String template, Map<String, Map<String, Object>> layouts, String layout) {

    public HomeDefinition {
        modules = modules == null ? List.of() : List.copyOf(modules);
        requires = requires == null ? List.of() : List.copyOf(requires);
        layouts = layouts == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(layouts));
        if (layout == null && !layouts.isEmpty()) {
            layout = layouts.keySet().iterator().next();
        }
    }

    /** A hand-written Home: its own Sutra, no template. */
    public HomeDefinition(String name, String title, String description, List<String> modules, String sutra, boolean arrange,
            List<String> requires, Measures measures, String sutraText) {
        this(name, title, description, modules, sutra, arrange, requires, measures, sutraText, null, null, null);
    }

    /** Whether the screen is made from the generic Home template rather than a hand-written Sutra. */
    public boolean templated() {
        return template != null;
    }

    /** The Sutra's name: what the person's arrangement is kept under. A Home is named like its module (market_data); a Sutra's name is kebab-case. */
    public String sutraName() {
        return "home-" + name.replace('_', '-');
    }

    /**
     * One KPI of the strip: answered by {@code engine} now, its history kept {@code history} days; {@code open} is the command a click on the
     * figure runs; {@code limit} (optional) the measure of the same engine and arguments that is this figure's limit (the tile says the limit
     * and the share used, toned by the server); {@code of} (optional) the measure this figure is a count of ("11 of 12").
     */
    public record Kpi(String label, String engine, String measure, Map<String, Object> args, String fmt, int history, String open, String limit,
            String of) {
        public Kpi(String label, String engine, String measure, Map<String, Object> args, String fmt, int history, String open) {
            this(label, engine, measure, args, fmt, history, open, null, null);
        }
    }

    /**
     * One measure the change detection compares by subject; {@code open} (optional) is the command a change opens, {@code {subject}} replaced
     * ({@code VAR DESK {subject}}), and {@code fmt} how its figures are written ({@code compact} by default).
     */
    public record Follow(String measure, String engine, String subjects, double minAbs, double minRel, List<String> drivers, String open, String fmt) {
        public Follow {
            drivers = drivers == null ? List.of() : List.copyOf(drivers);
            open = open == null ? "" : open;
            fmt = fmt == null || fmt.isBlank() ? "compact" : fmt;
        }

        public Follow(String measure, String engine, String subjects, double minAbs, double minRel, List<String> drivers) {
            this(measure, engine, subjects, minAbs, minRel, drivers, null, null);
        }
    }

    /** A rule of "Exceptions first". {@code when} is {@code MEASURE >= number} or a state word ({@code load-failed}, {@code feed-late}). */
    public record Rule(String when, String severity, String text, String open) {}

    /** What the Home follows: KPIs, measures, event kinds, exception rules, the quick mnemonics; the reference cut-off ({@code HH:mm}, null: the site's). */
    public record Measures(String cutoff, List<Kpi> kpis, List<Follow> follow, List<String> events, List<Rule> exceptions,
            List<Map<String, String>> mnemonics) {
        public Measures {
            kpis = kpis == null ? List.of() : List.copyOf(kpis);
            follow = follow == null ? List.of() : List.copyOf(follow);
            events = events == null ? List.of() : List.copyOf(events);
            exceptions = exceptions == null ? List.of() : List.copyOf(exceptions);
            mnemonics = mnemonics == null ? List.of() : List.copyOf(mnemonics);
        }
    }
}
