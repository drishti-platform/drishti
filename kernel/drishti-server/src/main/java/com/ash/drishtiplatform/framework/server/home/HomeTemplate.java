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

import com.ash.drishtiplatform.api.kernel.home.HomeDefinition;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;

/**
 * The generic Home template {@code home@1} (docs/architecture/ROLE_HOME_SUTRAS.md 6): one skeleton for every Home of every module, made into a
 * Sutra when the Home is opened. Top to bottom: the status line ({@code status}), the KPI strip ({@code kpis}), the areas of the Home's chosen
 * layout, each a column of panels, then the launch bar ({@code launch}). A panel is a fragment of the panel library (the {@code *.panels.yaml}
 * files beside the Homes: a Sutra panel, the home tables it reads, the mnemonic it needs and how the painter shows it). A module supplies only
 * its measures, its tables and its panels; nothing here names a domain.
 *
 * <p>A panel whose table is absent (no engine or module serves it to the person) or whose mnemonic is not active is left out, and an area left
 * with no panel gives its cells to its neighbour (the grid re-flows); a table that is served but has no rows keeps its panel, drawn as one line.
 * The painter hints go into the ViewModel's layout after the Sutra is compiled ({@link Built#hints}): the dense preset, the picture for a wide
 * screen ({@code large}, 16 columns) and each panel's presentation ({@code place.<id>}: tiles, a line, chips; drawn cells; most rows).
 */
public final class HomeTemplate {

    /** The template's name in a Home file ({@code template: home@1}). */
    public static final String NAME = "home@1";

    /** The skeleton's own panels, in their rows: the status line, the KPI strip, the launch bar. */
    public static final String STATUS = "status", KPIS = "kpis", LAUNCH = "launch";
    /** The rows the page draws itself above and below a Home's areas: no layout may name an area so (HomeFiles refuses it). */
    public static final java.util.Set<String> RESERVED = new java.util.LinkedHashSet<>(List.of(STATUS, KPIS, LAUNCH));

    private HomeTemplate() {}

    /** One fragment of the panel library: the Sutra panel (without id and area), its tables, the mnemonic it needs, the painter's place hints. */
    public record Panel(String name, List<String> tables, String requires, Map<String, Object> sutra, Map<String, Object> place, String origin) {
        public Panel {
            tables = tables == null ? List.of() : List.copyOf(tables);
            place = place == null ? Map.of() : place;
        }
    }

    /** The Sutra text made for a person, the painter hints to lay over the compiled layout, and the panels kept (in order). */
    public record Built(String sutraText, Map<String, Object> hints, List<String> panels) {}

    // ---- the panel library ---------------------------------------------------------------------------------------------------------

    /** Reads one {@code *.panels.yaml}: {@code panels: {name: {tables, requires, place, sutra}}}. Every fault names the file and the panel. */
    @SuppressWarnings("unchecked")
    static Map<String, Panel> read(Path f) throws IOException {
        Object root;
        try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            root = new Yaml().load(r);
        }
        if (!(root instanceof Map<?, ?> m) || !(m.get("panels") instanceof Map<?, ?> panels)) {
            throw new IOException(f + ": a panel library is a map with panels: {name: {tables, sutra, ...}}");
        }
        panels = (Map<?, ?>) keys(panels);
        Map<String, Panel> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : panels.entrySet()) {
            String name = String.valueOf(e.getKey());
            if (!name.matches("[a-z][a-z0-9-]{0,62}")) {
                throw new IOException(f + ": panel " + name + " is not a name of a-z, 0-9 and -");
            }
            if (!(e.getValue() instanceof Map<?, ?> p) || !(p.get("sutra") instanceof Map<?, ?> sutra) || sutra.get("kind") == null) {
                throw new IOException(f + ": panel " + name + " needs sutra: {kind, ...}");
            }
            if (sutra.containsKey("id") || sutra.containsKey("area")) {
                throw new IOException(f + ": panel " + name + ": the template sets id and area, not the panel");
            }
            List<String> tables = new ArrayList<>();
            for (Object t : p.get("tables") instanceof List<?> l ? l : List.of()) {
                tables.add(String.valueOf(t));
            }
            out.put(name, new Panel(name, tables, p.get("requires") == null ? null : String.valueOf(p.get("requires")),
                    new LinkedHashMap<>((Map<String, Object>) sutra), p.get("place") instanceof Map<?, ?> pl ? new LinkedHashMap<>((Map<String, Object>) pl) : Map.of(),
                    f.getFileName().toString()));
        }
        return out;
    }

    /** The YAML 1.1 reader takes the key {@code on:} for {@code true}: a Sutra's {@code on:} (its effects) is put back, at every depth. */
    static Object keys(Object o) {
        if (o instanceof Map<?, ?> m) {
            Map<String, Object> out = new LinkedHashMap<>();
            m.forEach((k, v) -> out.put(Boolean.TRUE.equals(k) ? "on" : Boolean.FALSE.equals(k) ? "off" : String.valueOf(k), keys(v)));
            return out;
        }
        if (o instanceof List<?> l) {
            return l.stream().map(HomeTemplate::keys).toList();
        }
        return o;
    }

    // ---- making the Sutra -------------------------------------------------------------------------------------------------------------

    /**
     * The Home's screen for one person: {@code layout} of the Home's layouts (its first when null or unknown), the panels whose tables are present
     * ({@code present}) and whose mnemonic is active, the areas re-flowed around the ones left empty.
     */
    @SuppressWarnings("unchecked")
    public static Built build(HomeDefinition d, String layout, Map<String, Panel> library, Predicate<String> present, Predicate<String> mnemonicActive) {
        Map<String, Object> lay = d.layouts().getOrDefault(layout == null ? d.layout() : layout, d.layouts().get(d.layout()));
        if (lay == null) {
            throw new IllegalStateException("the Home " + d.name() + " has no layout");
        }
        Map<String, Object> byArea = (Map<String, Object>) lay.get("panels");
        List<String> picture = strings(lay.get("areas"));
        List<Number> columns = numbers(lay.get("columns"), width(picture));
        Predicate<Panel> keep = p -> p.tables().stream().allMatch(present) && (p.requires() == null || mnemonicActive.test(p.requires()));

        // the panels kept, area by area, in the picture's order
        Map<String, List<Panel>> areas = new LinkedHashMap<>();
        Set<String> used = new LinkedHashSet<>();
        for (String row : picture) {
            for (String a : row.trim().split("\\s+")) {
                if (areas.containsKey(a)) {
                    continue;
                }
                List<Panel> kept = new ArrayList<>();
                for (String name : strings(byArea.get(a))) {
                    Panel p = library.get(name);
                    if (p == null) {
                        throw new IllegalStateException("the Home " + d.name() + " names panel " + name + " that no panel library defines");
                    }
                    if (!used.add(name)) {
                        throw new IllegalStateException("the Home " + d.name() + " places panel " + name + " twice");
                    }
                    if (keep.test(p)) {
                        kept.add(p);
                    }
                }
                areas.put(a, kept);
            }
        }
        List<String> dropped = areas.entrySet().stream().filter(e -> e.getValue().isEmpty()).map(Map.Entry::getKey).toList();
        List<String> alive = areas.entrySet().stream().filter(e -> !e.getValue().isEmpty()).map(Map.Entry::getKey).toList();

        // the skeleton's own rows
        Panel status = library.get(STATUS), kpis = library.get(KPIS), launch = library.get(LAUNCH);
        boolean hasStatus = status != null && keep.test(status);
        boolean hasKpis = kpis != null && keep.test(kpis) && !d.measures().kpis().isEmpty();
        boolean hasLaunch = launch != null && keep.test(launch) && !d.measures().mnemonics().isEmpty();
        List<String> rows = fullRows(picture, dropped, alive, hasStatus, hasKpis, hasLaunch);

        Map<String, Object> sutra = new LinkedHashMap<>();
        sutra.put("rachana", Double.valueOf(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.level()));      // the newest level the pinned Rachana reads, never a literal
        sutra.put("sutra", d.sutraName());
        sutra.put("version", 1);
        sutra.put("title", Map.of("id", "'" + d.title().replace("'", "''") + "'"));
        sutra.put("match", Map.of("kind", "home"));
        Map<String, Object> data = new LinkedHashMap<>();
        List<Map<String, Object>> panels = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        Map<String, Object> place = new LinkedHashMap<>();
        java.util.function.BiConsumer<Panel, String> add = (p, area) -> {
            Map<String, Object> panel = new LinkedHashMap<>();
            panel.put("id", p.name());
            panel.put("area", area);
            panel.putAll(p.sutra());
            panels.add(panel);
            ids.add(p.name());
            p.tables().forEach(t -> data.put(t, Map.of("table", t)));
            if (!p.place().isEmpty()) {
                place.put(p.name(), p.place());
            }
        };
        if (hasStatus) {
            add.accept(status, STATUS);
        }
        if (hasKpis) {
            add.accept(kpis, KPIS);
        }
        areas.forEach((a, ps) -> ps.forEach(p -> add.accept(p, a)));
        if (hasLaunch) {
            add.accept(launch, LAUNCH);
        }
        sutra.put("data", data);
        Map<String, Object> layoutOut = new LinkedHashMap<>();
        layoutOut.put("user-can-arrange", d.arrange());
        layoutOut.put("areas", rows);
        layoutOut.put("columns", columns);
        layoutOut.put("phone", ids);
        sutra.put("layout", layoutOut);
        sutra.put("panels", panels);

        Map<String, Object> hints = new LinkedHashMap<>();
        hints.put("density", "compact");
        if (lay.get("large") instanceof Map<?, ?> large) {
            List<String> big = strings(large.get("areas"));
            Set<String> named = new LinkedHashSet<>();
            big.forEach(r -> named.addAll(List.of(r.trim().split("\\s+"))));
            if (!big.isEmpty() && named.equals(areas.keySet())) {            // the same areas, arranged for a wide screen; anything else is ignored
                Map<String, Object> l = new LinkedHashMap<>();
                l.put("areas", fullRows(big, dropped, alive, hasStatus, hasKpis, hasLaunch));
                l.put("columns", numbers(large.get("columns"), width(big)));
                hints.put("large", l);
            }
        }
        hints.put("place", place);
        hints.put("variant", layout == null ? d.layout() : layout);
        hints.put("variants", new ArrayList<>(d.layouts().keySet()));
        DumperOptions o = new DumperOptions();
        o.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        o.setIndent(2);
        o.setIndicatorIndent(2);
        o.setIndentWithIndicator(true);
        o.setWidth(4000);
        // the dumper quotes the key on ('on':, YAML 1.1 would read a plain on as true); Rachana's reader takes a Sutra's on: plain, as authors write it
        String text = new Yaml(o).dump(sutra).replaceAll("(?m)^(\\s*)'on':", "$1on:");
        return new Built(text, hints, ids);
    }

    /** The picture without its emptied areas, with the skeleton's rows above and below, each as wide as the picture. */
    static List<String> fullRows(List<String> picture, List<String> dropped, List<String> alive, boolean status, boolean kpis, boolean launch) {
        int w = width(picture);
        List<String> out = new ArrayList<>();
        if (status) {
            out.add(String.join(" ", java.util.Collections.nCopies(w, STATUS)));
        }
        if (kpis) {
            out.add(String.join(" ", java.util.Collections.nCopies(w, KPIS)));
        }
        for (String row : picture) {
            String fixed = HomeComposer.fixRow(row, dropped, alive);
            if (!fixed.isEmpty()) {
                out.add(fixed);
            }
        }
        if (launch) {
            out.add(String.join(" ", java.util.Collections.nCopies(w, LAUNCH)));
        }
        return out;
    }

    private static int width(List<String> picture) {
        return picture.isEmpty() ? 1 : picture.get(0).trim().split("\\s+").length;
    }

    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        for (Object x : o instanceof List<?> l ? l : List.of()) {
            out.add(String.valueOf(x));
        }
        return out;
    }

    /** The columns as numbers, one an area column; equal weights when the file gives none or the wrong count. */
    private static List<Number> numbers(Object o, int width) {
        List<Number> out = new ArrayList<>();
        for (Object x : o instanceof List<?> l ? l : List.of()) {
            if (x instanceof Number n) {
                out.add(n);
            }
        }
        if (out.size() != width) {
            out = new ArrayList<>(java.util.Collections.nCopies(width, (Number) 1));
        }
        return out;
    }
}
