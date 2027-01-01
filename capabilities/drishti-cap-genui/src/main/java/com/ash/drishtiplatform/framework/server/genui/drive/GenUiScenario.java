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
package com.ash.drishtiplatform.framework.server.genui.drive;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/**
 * A scenario of an application ({@code tests/<name>.scenario.yaml}): the one format, the one of the application tasks of the Rachana evaluation
 * ({@code eval/apps}, its {@code scenario} steps): steps a runner takes over synthetic rows and assertions over the ViewModel, every write a
 * dry run. A file is {@code {scenario: <name>, steps: [..]}}; each step is one map with one verb and, beside it or alone, an {@code expect}:
 *
 * <table>
 *   <caption>verbs</caption>
 *   <tr><td>{@code open: <page>}</td><td>open a page of the application</td></tr>
 *   <tr><td>{@code follow | click: {panel, row}}</td><td>follow a row's link, click a row</td></tr>
 *   <tr><td>{@code edit: {panel, row, field, value}}</td><td>edit a cell of an editable grid</td></tr>
 *   <tr><td>{@code set: {control, value}}</td><td>set a control (a what-if input, a filter)</td></tr>
 *   <tr><td>{@code submit | next | complete: {panel, values}}</td><td>a form's submit, a wizard's next step, its last step</td></tr>
 *   <tr><td>{@code action: <label>}</td><td>press an action's button</td></tr>
 *   <tr><td>{@code leave: true | <page>}, {@code close: <overlay>}</td><td>leave the page (with a draft open: the leave question), close an overlay</td></tr>
 *   <tr><td>{@code as: <reader>}</td><td>the steps after it run as the reader described (a role held or not held)</td></tr>
 *   <tr><td>{@code expect: {..}}</td><td>assertions: page, panel, state, rows, cell, outcome, dryRun, args, overlay, navigation, open, step,
 *   draft, status, confirmation, scenario, file</td></tr>
 * </table>
 *
 * A scenario holds no rows ({@link com.ash.drishtiplatform.framework.server.genui.GenUiAppFolder} refuses {@code rows} and {@code data}): its
 * data is made by the server from the contracts' samples.
 */
public final class GenUiScenario {

    /** The verbs of a step, each with the keys its map may hold (an empty set: the verb takes a word, not a map). */
    static final Map<String, Set<String>> VERBS = Map.ofEntries(
            Map.entry("open", Set.of()),
            Map.entry("follow", Set.of("panel", "row")),
            Map.entry("click", Set.of("panel", "row")),
            Map.entry("edit", Set.of("panel", "row", "field", "value")),
            Map.entry("set", Set.of("control", "value")),
            Map.entry("submit", Set.of("panel", "values")),
            Map.entry("next", Set.of("panel", "values")),
            Map.entry("complete", Set.of("panel", "values")),
            Map.entry("action", Set.of()),
            Map.entry("leave", Set.of()),
            Map.entry("close", Set.of()),
            Map.entry("as", Set.of()));

    /** The assertions an {@code expect} may hold. */
    static final Set<String> EXPECT = Set.of("page", "panel", "state", "rows", "cell", "outcome", "dryRun", "args", "overlay", "navigation", "open", "step",
            "draft", "status", "confirmation", "scenario", "file");

    /** The outcomes a write may have in a driven session (never a stored change). */
    static final Set<String> OUTCOMES = Set.of("sent", "refused", "confirm", "cancelled");

    static final int MAX_STEPS = 200;

    /** A read scenario: its file, its name, its steps (as written) and its problems (none: it can run). */
    public record Scenario(String file, String name, List<Map<String, Object>> steps, List<String> problems) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("file", file);
            m.put("name", name);
            m.put("steps", steps);
            m.put("ok", problems.isEmpty());
            m.put("problems", problems);
            return m;
        }
    }

    private GenUiScenario() {
    }

    /** Reads one scenario file; every problem is named with its step (counted from 1). */
    @SuppressWarnings("unchecked")
    public static Scenario read(String file, String text) {
        List<String> problems = new ArrayList<>();
        Object root;
        try {
            root = new Yaml(new SafeConstructor(new LoaderOptions())).load(text);
        } catch (RuntimeException e) {
            return new Scenario(file, "", List.of(), List.of("it does not read as YAML: " + firstLine(e.getMessage())));
        }
        if (!(root instanceof Map<?, ?> m)) {
            return new Scenario(file, "", List.of(), List.of("a scenario is a map {scenario, steps}"));
        }
        for (Object k : m.keySet()) {
            if (!"scenario".equals(k) && !"steps".equals(k) && !"about".equals(k) && !"covers".equals(k)) {
                problems.add("'" + k + "' is not part of a scenario (scenario, about, covers, steps)");
            }
        }
        if (m.containsKey("covers") && !(m.get("covers") instanceof List<?> c && c.stream().allMatch(x -> x instanceof String))) {
            problems.add("covers: is a list of ids");
        }
        String name = m.get("scenario") == null ? "" : String.valueOf(m.get("scenario")).strip();
        if (name.isEmpty()) {
            problems.add("the scenario has no name (scenario:)");
        }
        List<Map<String, Object>> steps = new ArrayList<>();
        if (!(m.get("steps") instanceof List<?> list) || list.isEmpty()) {
            problems.add("the scenario has no steps (steps: [..])");
        } else if (list.size() > MAX_STEPS) {
            problems.add("at most " + MAX_STEPS + " steps");
        } else {
            for (int i = 0; i < list.size(); i++) {
                Object s = list.get(i);
                if (s instanceof Map<?, ?> sm) {
                    steps.add((Map<String, Object>) sm);
                    step(i + 1, (Map<String, Object>) sm, problems);
                } else {
                    problems.add("step " + (i + 1) + ": a step is a map with one verb or an expect");
                }
            }
        }
        if (!steps.isEmpty() && !steps.get(0).containsKey("open") && !steps.get(0).containsKey("as")) {
            problems.add("step 1: a scenario starts by opening a page (open: <page>), or with as: <role> then open");
        }
        return new Scenario(file, name, List.copyOf(steps), List.copyOf(problems));
    }

    private static void step(int n, Map<String, Object> s, List<String> problems) {
        List<String> verbs = new ArrayList<>();
        for (Map.Entry<String, Object> e : s.entrySet()) {
            String k = e.getKey();
            if ("expect".equals(k)) {
                expect(n, e.getValue(), problems);
            } else if (VERBS.containsKey(k)) {
                verbs.add(k);
                Set<String> keys = VERBS.get(k);
                if (keys.isEmpty()) {
                    if ("leave".equals(k) && Boolean.TRUE.equals(e.getValue())) {
                        continue;                                // leave: true (the page that is open)
                    }
                    if (!(e.getValue() instanceof String w) || w.isBlank()) {
                        problems.add("step " + n + ": " + k + " takes a name");
                    }
                } else if (e.getValue() instanceof Map<?, ?> vm) {
                    for (Object vk : vm.keySet()) {
                        if (!keys.contains(String.valueOf(vk))) {
                            problems.add("step " + n + ": '" + vk + "' is not part of " + k + " (" + String.join(", ", keys.stream().sorted().toList()) + ")");
                        }
                    }
                    if (vm.containsKey("panel") && !(vm.get("panel") instanceof String)) {
                        problems.add("step " + n + ": " + k + ".panel names a panel");
                    }
                    if (vm.containsKey("row") && !(vm.get("row") instanceof Integer r && r >= 1)) {
                        problems.add("step " + n + ": " + k + ".row is a row number from 1 (of the synthetic rows)");
                    }
                    if (vm.containsKey("values") && !(vm.get("values") instanceof Map<?, ?>)) {
                        problems.add("step " + n + ": " + k + ".values is a map of field to value");
                    }
                } else {
                    problems.add("step " + n + ": " + k + " takes a map (" + String.join(", ", keys.stream().sorted().toList()) + ")");
                }
            } else {
                problems.add("step " + n + ": '" + k + "' is not a step (" + String.join(", ", VERBS.keySet().stream().sorted().toList()) + ", expect)");
            }
        }
        if (verbs.size() > 1) {
            problems.add("step " + n + ": one verb a step (" + String.join(", ", verbs) + ")");
        }
        if (verbs.isEmpty() && !s.containsKey("expect") && s.keySet().stream().map(String::valueOf).allMatch(VERBS::containsKey)) {   // an unknown key is said once
            problems.add("step " + n + ": an empty step");
        }
    }

    private static void expect(int n, Object v, List<String> problems) {
        if (!(v instanceof Map<?, ?> m) || m.isEmpty()) {
            problems.add("step " + n + ": expect is a map of assertions (" + String.join(", ", EXPECT.stream().sorted().toList()) + ")");
            return;
        }
        for (Map.Entry<?, ?> e : m.entrySet()) {
            String k = String.valueOf(e.getKey());
            if (!EXPECT.contains(k)) {
                problems.add("step " + n + ": '" + k + "' is not an assertion (" + String.join(", ", EXPECT.stream().sorted().toList()) + ")");
            } else if ("outcome".equals(k) && !OUTCOMES.contains(String.valueOf(e.getValue()))) {
                problems.add("step " + n + ": outcome is one of " + String.join(", ", OUTCOMES.stream().sorted().toList()));
            } else if ("dryRun".equals(k) && !Boolean.TRUE.equals(e.getValue())) {
                problems.add("step " + n + ": dryRun is always true in a driven session (no write is ever made)");
            }
        }
    }

    private static String firstLine(String s) {
        if (s == null) {
            return "";
        }
        int i = s.indexOf('\n');
        return i < 0 ? s : s.substring(0, i);
    }
}
