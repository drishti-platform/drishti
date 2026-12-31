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
package com.ash.drishtiplatform.framework.server.genui;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;

/**
 * The generated path's rules on a page of an application and its application document (the kit's {@code app_page_check} and
 * {@code card.generated_check}, one verdict for both backends): RGK-130 text that looks like markup or script, RGK-134 a panel kind that is not
 * Core's, an Elements kind or {@code code} (a host kind), RGK-135 a link written by hand (an application's {@code link: {page, args}} route is
 * allowed), RGK-211 an Elements kind this server does not offer, and RGK-210 the ladder of LEVEL-1.11 2.19.10: an element panel whose every
 * option, column and data place a Core kind says is refused, naming that kind; its seven control rows (a control of {@code controls:}) and
 * its button row (a header action of {@code actions:}) are refused the same way. A page may hold {@code page:} and overlays (level 1.10), so
 * RGK-131..133 are not asked. Stateless.
 */
final class GenUiAppPageRules {

    /** One row of the ladder: the Core kind, and what the element may write while Core still covers it. */
    private record Rung(String core, Set<String> options, Set<String> columnKeys, Set<String> data) {}

    private static final Map<String, Rung> LADDER = Map.of(
            "el.grid", new Rung("grid", Set.of("columns", "title", "subtitle", "label", "density", "layout", "rowNumbers", "filterRow", "pinRows",
                    "statusItems", "sidePanel", "groupFooters", "grandTotalAt", "pivot"), Set.of("field", "header", "type", "format", "width", "pinned",
                    "hidden", "agg"), Set.of("rows")),
            "el.chart", new Rung("chart", Set.of("spec", "height"), Set.of(), Set.of("spec.data")),
            "el.graph", new Rung("graph", Set.of("title", "layout", "height"), Set.of(), Set.of("data")),
            "el.form", new Rung("form", Set.of("schema", "value", "submitLabel", "cancelLabel", "label", "layout", "readOnly", "steps"), Set.of(), Set.of()));
    /**
     * The seven control rows of the same table: the element is refused when it writes only the input options, and at most one bind or one
     * {@code on.change} whose effects only set a state; el.button-group's buttons and el.tree-picker's nodes stand for options when flat.
     */
    private static final Map<String, String> INPUT_LADDER = Map.of("el.select", "control dropdown (controls:)", "el.multiselect",
            "control multi-select (controls:)", "el.switch", "control toggle (controls:)", "el.button-group", "control segmented (controls:)",
            "el.date", "control date (controls:)", "el.date-range", "control date-range (controls:)", "el.tree-picker", "control cascading (controls:)");
    private static final Set<String> INPUT_OPTIONS = Set.of("label", "value", "options", "default", "disabled", "required", "min", "max");
    private static final Set<String> SPEC_KINDS = Set.of("bar", "line", "area", "scatter", "pie", "donut", "heatmap", "histogram", "waterfall",
            "candlestick", "gauge", "treemap", "map", "calendar");
    private static final Set<String> SPEC_KEYS = Set.of("kind", "title", "x", "y", "series", "stack", "orient", "legend", "data");
    private static final Set<String> NAMED = Set.of("line", "area", "scatter", "histogram", "waterfall", "candlestick", "gauge", "treemap", "map");
    private static final List<String> NESTED = List.of("panels", "overlays", "steps", "tabs", "children");

    private GenUiAppPageRules() {}

    /**
     * The problems of one file of a folder.
     *
     * @param offered   the Elements kinds this server offers ({@link GenUiElementsSource#offered}); null: not judged here (RGK-211 not asked)
     * @param elements  whether the elements layer is usable here (when not, {@code RGK-214} already says so and no element rule is asked)
     * @param hostKinds the host kinds this server knows: an application may place them (its lock pins each), so they are not RGK-134
     */
    static List<GenUiAppFolder.Problem> check(String file, String text, List<String> offered, boolean elements, Set<String> hostKinds) {
        Node node;
        Object plain;
        try {
            node = GenUiYaml.compose(text);
            plain = GenUiYaml.load(text);
        } catch (RuntimeException e) {
            return List.of();                                       // the folder's own reading says why it does not read
        }
        if (!(node instanceof MappingNode root) || !(plain instanceof Map<?, ?> doc)) {
            return List.of();
        }
        GenUiProblems out = new GenUiProblems(root);
        GenUiRules.strings(root, "", (v, p) -> {
            if (GenUiRules.MARKUP.matcher(v).find()) {
                out.error("RGK-130", "text that looks like markup or script; a Sutra holds words and expressions only", p, null);
            }
        });
        GenUiLinkRules.check(root, out, true);
        List<GenUiAppFolder.Problem> problems = new ArrayList<>();
        for (Map<String, Object> p : out.sorted()) {
            problems.add(new GenUiAppFolder.Problem(String.valueOf(p.get("code")), String.valueOf(p.get("message")), file, String.valueOf(p.get("path"))));
        }
        for (String key : List.of("panels", "overlays")) {
            panels(doc.get(key), "/" + key, file, offered, elements, hostKinds, problems);
        }
        return problems;
    }

    private static void panels(Object list, String path, String file, List<String> offered, boolean elements, Set<String> hostKinds,
            List<GenUiAppFolder.Problem> out) {
        if (!(list instanceof List<?> l)) {
            return;
        }
        for (int i = 0; i < l.size(); i++) {
            if (!(l.get(i) instanceof Map<?, ?> p)) {
                continue;
            }
            String at = path + "/" + i;
            if (!p.containsKey("use") && p.get("kind") instanceof String kind) {
                if (kind.startsWith("el.")) {
                    if (elements && offered != null && !offered.contains(kind)) {
                        out.add(new GenUiAppFolder.Problem("RGK-211", "'" + kind + "' is not offered here: search_elements lists the kinds offered", file, at + "/kind"));
                    } else if (elements) {
                        String core = covered(kind, p);
                        if (core != null) {
                            String write = core.contains(" ") ? core : "kind: " + core;     // a control or a header action is written in its own list
                            out.add(new GenUiAppFolder.Problem("RGK-210", "'" + kind + "' writes only what Core's " + core + " says: write " + write
                                    + " (an element is for what Core cannot say)", file, at + "/kind"));
                        }
                    }
                } else if (!"code".equals(kind) && !GenUiHostRules.CORE_KINDS.contains(kind) && !hostKinds.contains(kind)) {
                    out.add(new GenUiAppFolder.Problem("RGK-134", "panel kind '" + kind + "' is the host's own component (a host kind): a generated Sutra uses Core's kinds",
                            file, at + "/kind"));
                }
            }
            for (String k : NESTED) {
                panels(p.get(k), at + "/" + k, file, offered, elements, hostKinds, out);
            }
            if (p.get("form") instanceof Map<?, ?> f) {
                panels(f.get("steps"), at + "/form/steps", file, offered, elements, hostKinds, out);
            }
        }
    }

    /** The Core kind to write when the ladder covers this element panel, else null (it climbs). */
    static String covered(String kind, Map<?, ?> p) {
        if (INPUT_LADDER.containsKey(kind)) {
            return coveredInput(kind, p);
        }
        if ("el.button".equals(kind)) {
            return coveredButton(p);
        }
        Rung rung = LADDER.get(kind);
        if (rung == null || truthy(p.get("bind")) || truthy(on(p))) {
            return null;
        }
        Object propsRaw = p.get("props") == null ? Map.of() : p.get("props");
        Object dataRaw = p.get("data") == null ? Map.of() : p.get("data");
        if (!(propsRaw instanceof Map<?, ?> props) || !rung.options().containsAll(keys(props)) || !(dataRaw instanceof Map<?, ?> data)) {
            return null;
        }
        switch (kind) {
            case "el.grid" -> {
                if (!rung.data().containsAll(keys(data))) {
                    return null;
                }
                if (props.get("columns") instanceof List<?> cols) {
                    for (Object c : cols) {
                        if (!(c instanceof Map<?, ?> cm) || !rung.columnKeys().containsAll(keys(cm))) {
                            return null;
                        }
                    }
                }
                return rung.core();
            }
            case "el.chart" -> {
                Object specRaw = props.get("spec") == null ? Map.of() : props.get("spec");
                if (!(specRaw instanceof Map<?, ?> spec) || !(spec.get("kind") instanceof String sk) || !SPEC_KINDS.contains(sk)
                        || !SPEC_KEYS.containsAll(keys(spec)) || !rung.data().containsAll(keys(data))) {
                    return null;
                }
                return NAMED.contains(sk) ? sk : "chart";
            }
            case "el.graph" -> {
                if (!rung.data().containsAll(keys(data))) {
                    return null;
                }
                Object d = data.get("data");
                if (d != null && (!(d instanceof Map<?, ?> dm) || !Set.of("nodes", "edges").containsAll(keys(dm)))) {
                    return null;
                }
                return rung.core();
            }
            case "el.form" -> {
                return data.isEmpty() ? (props.containsKey("steps") ? "flow" : "form") : null;
            }
            default -> {
                return null;
            }
        }
    }

    /** A control row: only the input options, and at most one bind or one {@code on.change} that only sets states. */
    private static String coveredInput(String kind, Map<?, ?> p) {
        Object propsRaw = p.get("props") == null ? Map.of() : p.get("props");
        if (!(propsRaw instanceof Map<?, ?> props) || truthy(p.get("data"))) {
            return null;
        }
        Set<String> extra = keys(props);
        extra.removeAll(INPUT_OPTIONS);
        if ("el.button-group".equals(kind) && extra.contains("buttons")) {
            if (!flatItems(props.get("buttons"), Set.of("value", "label"))) {
                return null;
            }
            extra.remove("buttons");
        }
        if ("el.tree-picker".equals(kind) && extra.contains("nodes")) {
            if (!flatItems(props.get("nodes"), null)) {
                return null;
            }
            extra.remove("nodes");
        }
        if (!extra.isEmpty()) {
            return null;
        }
        Object bind = p.get("bind");
        Object on = on(p);
        if (truthy(bind) && truthy(on)) {
            return null;
        }
        if (truthy(bind) && (!(bind instanceof Map<?, ?> b) || b.size() > 1)) {
            return null;
        }
        if (truthy(on)) {
            if (!(on instanceof Map<?, ?> o) || !keys(o).equals(Set.of("change")) || !(o.get("change") instanceof List<?> effects)) {
                return null;
            }
            for (Object e : effects) {
                if (!setsAState(e)) {
                    return null;
                }
            }
        }
        return INPUT_LADDER.get(kind);
    }

    /** el.button with a label, a variant and no disabled expression, whose clicks set states only: a header action. */
    private static String coveredButton(Map<?, ?> p) {
        Object propsRaw = p.get("props") == null ? Map.of() : p.get("props");
        if (!(propsRaw instanceof Map<?, ?> props) || !Set.of("label", "variant", "disabled").containsAll(keys(props)) || truthy(p.get("data"))
                || truthy(p.get("bind"))) {
            return null;
        }
        if (props.containsKey("disabled") && !Boolean.FALSE.equals(props.get("disabled"))) {
            return null;
        }
        Object onRaw = on(p) == null ? Map.of() : on(p);
        if (!(onRaw instanceof Map<?, ?> on) || !Set.of("click").containsAll(keys(on))) {
            return null;
        }
        Object clicks = on.get("click") == null ? List.of() : on.get("click");
        if (!(clicks instanceof List<?> effects)) {
            return null;
        }
        for (Object e : effects) {
            if (!(e instanceof Map<?, ?> em) || em.containsKey("set") && !setsAState(e)) {      // set: <control> is not a header action's
                return null;
            }
        }
        return "a header action (actions:)";
    }

    /** A panel's {@code on:}; the YAML 1.1 reader takes the bare key {@code on} for the boolean true. */
    private static Object on(Map<?, ?> p) {
        return p.containsKey("on") ? p.get("on") : p.get(Boolean.TRUE);
    }

    private static boolean setsAState(Object effect) {
        if (!(effect instanceof Map<?, ?> e)) {
            return false;
        }
        Set<String> k = keys(e);
        k.remove("when");
        return k.equals(Set.of("set")) && e.get("set") instanceof Map<?, ?> set && set.containsKey("state");
    }

    /** A literal list of objects with the same keys (within {@code allowed} when given) and no children. */
    private static boolean flatItems(Object items, Set<String> allowed) {
        if (!(items instanceof List<?> l)) {
            return false;
        }
        Set<Set<String>> shapes = new java.util.HashSet<>();
        for (Object i : l) {
            if (!(i instanceof Map<?, ?> m) || m.containsKey("children")) {
                return false;
            }
            shapes.add(keys(m));
        }
        if (shapes.size() > 1) {
            return false;
        }
        return allowed == null || shapes.stream().allMatch(allowed::containsAll);
    }

    private static boolean truthy(Object o) {
        return o != null && !Boolean.FALSE.equals(o) && !(o instanceof Map<?, ?> m && m.isEmpty()) && !(o instanceof List<?> l && l.isEmpty())
                && !"".equals(o);
    }

    private static Set<String> keys(Map<?, ?> m) {
        Set<String> out = new java.util.HashSet<>();
        m.keySet().forEach(k -> out.add(String.valueOf(k)));
        return out;
    }
}
