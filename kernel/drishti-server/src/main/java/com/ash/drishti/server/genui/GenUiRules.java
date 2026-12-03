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
package com.ash.drishti.server.genui;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

/**
 * The GenUI rules a posted Sutra is held to, over its YAML, as the caller (the Rachana kit's RGK rules, one behaviour for both backends):
 * RGK-102 not a Sutra, RGK-103 too many panels, RGK-110 a data source an agent may not write (an address; and, design D6, rows or a record:
 * every figure on a Drishti board comes from Drishti), RGK-111 a table the caller was not offered, RGK-112 a column the offered table does not
 * have (in a mapped column, a {@code $.t.COL} or a source expression: {@code sort(...)}, a filter; a {@code map(...)} source builds its own rows and is
 * not judged), RGK-113 a {@code $.name} no {@code data:} entry declares, RGK-114 (design D7) an aggregate of a risk figure no contract says is additive, RGK-121 a fragment the caller may not see, RGK-130 text
 * that looks like markup or script. The tables and fragments are the caller's: a table or fragment they may not see is simply not there.
 */
final class GenUiRules {

    static final int MAX_PANELS = 60;
    private static final Pattern MARKUP = Pattern.compile("(?i)<\\s*(script|iframe|object|embed|style|link|meta|svg)\\b|javascript:|\\bon[a-z]+\\s*=|data:text/html");
    private static final Pattern FIELD_REF = Pattern.compile("\\$\\.([A-Za-z_][A-Za-z0-9_]*)\\.([A-Za-z_][A-Za-z0-9_]*)");
    private static final Pattern TABLE_REF = Pattern.compile("\\$\\.([A-Za-z_][A-Za-z0-9_]*)");
    private static final Pattern ROW_REF = Pattern.compile("@\\.([A-Za-z_][A-Za-z0-9_]*)");
    /** Calls that add up or average what they are given ({@code group} sums by default). */
    private static final Pattern AGG_CALL = Pattern.compile("\\b(sum|avg|wavg|sum_once|avg_once|median|percentile|variance|stddev|variance_pop|stddev_pop|"
            + "moving_sum|moving_avg|sum_by|avg_by|avg_over|group)\\s*\\(");
    private static final Set<String> AGG_NAMES = Set.of("sum", "avg", "wavg", "sum_once", "avg_once", "median", "percentile", "variance", "stddev",
            "variance_pop", "stddev_pop");
    private static final Set<String> NOT_UNITS = Set.of("data", "libraries", "doc", "rachana", "sutra", "version");

    /** What the Sutra reads: the tables, fragments and libraries it names. */
    record Plan(Set<String> tables, List<String> fragments, Set<String> libraries) {
        Plan() {
            this(new TreeSet<>(), new ArrayList<>(), new TreeSet<>());
        }
    }

    private final Node root;
    private final Map<String, GenUiData.Table> offered;
    private final Predicate<String> fragmentSeen;
    private final GenUiProblems out;
    private final Plan plan = new Plan();
    private final Map<String, String> alias = new LinkedHashMap<>();

    /**
     * @param offered      the caller's tables by name
     * @param fragmentSeen whether the caller sees the fragment a {@code use:} names
     */
    GenUiRules(Node root, Map<String, GenUiData.Table> offered, Predicate<String> fragmentSeen, GenUiProblems out) {
        this.root = root;
        this.offered = offered;
        this.fragmentSeen = fragmentSeen;
        this.out = out;
    }

    Plan run() {
        if (!(root instanceof MappingNode m) || !(get(m, "sutra") instanceof ScalarNode)) {
            out.error("RGK-102", "a Sutra is a YAML mapping with rachana:, sutra: <name>, version: and panels:", "", null);
            return plan;
        }
        strings(root, "", (v, p) -> {
            if (MARKUP.matcher(v).find()) {
                out.error("RGK-130", "text that looks like markup or script; a Sutra holds words and expressions only", p, null);
            }
        });
        if (get(m, "libraries") instanceof SequenceNode libs) {
            for (Node l : libs.getValue()) {
                if (l instanceof ScalarNode s) {
                    plan.libraries().add(s.getValue().split("@")[0]);
                }
            }
        }
        data(get(m, "data"));
        Node panels = get(m, "panels");
        int[] count = {0};
        walkPanels(panels, "/panels", count);
        if (count[0] > MAX_PANELS) {
            out.error("RGK-103", count[0] + " panels; at most " + MAX_PANELS + ": split the board or use fewer fragments", "/panels", null);
        }
        strings(panels, "/panels", (v, p) -> {
            Matcher n = TABLE_REF.matcher(v);
            TreeSet<String> named = new TreeSet<>();
            while (n.find()) {
                named.add(n.group(1));
            }
            for (String name : named) {
                if (!alias.containsKey(name)) {
                    out.error("RGK-113", "'$." + name + "' names no data entry; data: declares " + (alias.isEmpty() ? "nothing" : alias.keySet())
                            + ": add '" + name + ": { table: <offered table> }' to data: or read one of them", p, List.copyOf(alias.keySet()));
                }
            }
            Matcher f = FIELD_REF.matcher(v);
            while (f.find()) {
                GenUiData.Table t = offered.get(alias.getOrDefault(f.group(1), f.group(1)));
                if (t != null && !t.columns().isEmpty() && t.columns().stream().noneMatch(c -> c.name().equals(f.group(2)))) {
                    out.error("RGK-112", "table '" + t.name() + "' has no column '" + f.group(2) + "'", p, names(t));
                }
            }
        });
        sources(m);
        aggregates(m);
        return plan;
    }

    // ---- data -------------------------------------------------------------------------------------------------------------------

    private void data(Node data) {
        if (!(data instanceof MappingNode d)) {
            return;
        }
        for (NodeTuple t : d.getValue()) {
            String name = text(t.getKeyNode());
            String here = "/data/" + name;
            Node src = t.getValueNode();
            if (src instanceof ScalarNode) {
                out.error("RGK-110", "data entry '" + name + "' reads an address; a Sutra reads the tables it was offered only ({ table: <name> })", here, null);
            } else if (src instanceof MappingNode sm) {
                if (get(sm, "url") != null) {
                    out.error("RGK-110", "data entry '" + name + "' reads an address; a Sutra reads the tables it was offered only ({ table: <name> })", here, null);
                } else if (get(sm, "rows") != null || get(sm, "record") != null) {
                    out.error("RGK-110", "data entry '" + name + "' writes rows; rows written by a model are refused on Drishti: every figure on a Drishti"
                            + " board comes from Drishti, so name an offered table ({ table: <name> })", here, null);
                } else if (get(sm, "table") instanceof ScalarNode tn) {
                    alias.put(name, tn.getValue());
                    table(tn.getValue(), here + "/table");
                }
            }
        }
    }

    /** A table a panel names as its source ({@code source: { table: x }}), anywhere under the panels, the title and the strip. */
    private void sources(MappingNode top) {
        for (NodeTuple t : top.getValue()) {
            String k = text(t.getKeyNode());
            if (!NOT_UNITS.contains(k)) {
                findSources(t.getValueNode(), "/" + k);
            }
        }
    }

    private void findSources(Node n, String path) {
        if (n instanceof MappingNode m) {
            for (NodeTuple t : m.getValue()) {
                String k = text(t.getKeyNode());
                if (k.equals("source") && t.getValueNode() instanceof MappingNode s && get(s, "table") instanceof ScalarNode tn) {
                    table(tn.getValue(), path + "/source/table");
                } else {
                    findSources(t.getValueNode(), path + "/" + k.replace("~", "~0").replace("/", "~1"));
                }
            }
        } else if (n instanceof SequenceNode s) {
            for (int i = 0; i < s.getValue().size(); i++) {
                findSources(s.getValue().get(i), path + "/" + i);
            }
        }
    }

    private void table(String name, String path) {
        plan.tables().add(name);
        if (!offered.containsKey(name)) {
            out.error("RGK-111", "table '" + name + "' was not offered", path, new TreeSet<>(offered.keySet()).stream().toList());
        }
    }

    // ---- panels and fragments --------------------------------------------------------------------------------------------------

    private void walkPanels(Node panels, String path, int[] count) {
        if (!(panels instanceof SequenceNode s)) {
            return;
        }
        for (int i = 0; i < s.getValue().size(); i++) {
            if (!(s.getValue().get(i) instanceof MappingNode p)) {
                continue;
            }
            String here = path + "/" + i;
            count[0]++;
            if (get(p, "use") instanceof ScalarNode use) {
                use(p, use.getValue(), here);
            }
            walkPanels(get(p, "panels"), here + "/panels", count);
            walkPanels(get(p, "children"), here + "/children", count);
            if (get(p, "slots") instanceof MappingNode slots) {
                for (NodeTuple t : slots.getValue()) {
                    walkPanels(t.getValueNode(), here + "/slots/" + text(t.getKeyNode()), count);
                }
            }
        }
    }

    private void use(MappingNode panel, String ref, String here) {
        if (!fragmentSeen.test(ref)) {
            out.error("RGK-121", "fragment '" + ref + "' is not in the catalogue (search_fragments finds one)", here + "/use", null);
            return;
        }
        plan.fragments().add(ref);
        if (!(get(panel, "with") instanceof MappingNode with)) {
            return;
        }
        for (NodeTuple t : with.getValue()) {
            if (!(t.getValueNode() instanceof MappingNode val) || !(get(val, "columns") instanceof MappingNode cols)) {
                continue;
            }
            // the source is a path ($.t) or an expression over tables (sort($.t, @.X, true), $.t[?@.x > 1]): when it names one table and
            // builds no new rows (map), its columns are that table's
            String src = get(val, "from") instanceof ScalarNode f ? f.getValue() : "";
            TreeSet<String> refs = new TreeSet<>();
            Matcher m = TABLE_REF.matcher(src);
            while (m.find()) {
                refs.add(m.group(1));
            }
            if (refs.size() != 1 || !keepsRows(src)) {
                continue;
            }
            String only = refs.first();
            GenUiData.Table tab = offered.get(alias.getOrDefault(only, only));
            if (tab == null || tab.columns().isEmpty()) {
                continue;
            }
            if (!src.equals("$." + only)) {
                Matcher r = ROW_REF.matcher(outerLevel(src));
                TreeSet<String> seen = new TreeSet<>();
                while (r.find()) {
                    String col = r.group(1);
                    if (seen.add(col) && tab.columns().stream().noneMatch(x -> x.name().equals(col))) {
                        out.error("RGK-112", "table '" + tab.name() + "' has no column '" + col + "' (read by the source expression)",
                                here + "/with/" + text(t.getKeyNode()) + "/from", names(tab));
                    }
                }
            }
            for (NodeTuple c : cols.getValue()) {
                String caller = text(c.getValueNode());
                if (tab.columns().stream().noneMatch(x -> x.name().equals(caller))) {
                    out.error("RGK-112", "table '" + tab.name() + "' has no column '" + caller + "' (for " + text(c.getKeyNode()) + ")",
                            here + "/with/" + text(t.getKeyNode()) + "/columns/" + text(c.getKeyNode()), names(tab));
                }
            }
        }
    }

    // ---- D7: no sums of figures a contract does not call additive ----------------------------------------------------------------

    /**
     * Design D7, as (b) while the contracts carry no machine-readable mark: a panel (or the title, strip, controls) that reads a table of risk
     * figures through {@code $.<alias>} and adds up or averages (a {@code sum(...)}, {@code avg(...)}, {@code group(...)} call, or an
     * {@code agg: sum|avg} option) is refused when the table has a figure no contract says is additive. Counts, minima and maxima are allowed.
     */
    private void aggregates(MappingNode top) {
        Map<String, GenUiData.Table> risky = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : alias.entrySet()) {
            GenUiData.Table t = offered.get(e.getValue());
            if (t != null && t.columns().stream().anyMatch(t::nonAdditive)) {
                risky.put(e.getKey(), t);
            }
        }
        if (risky.isEmpty()) {
            return;
        }
        for (NodeTuple t : top.getValue()) {
            String k = text(t.getKeyNode());
            if (NOT_UNITS.contains(k)) {
                continue;
            }
            if (k.equals("panels") && t.getValueNode() instanceof SequenceNode s) {
                for (int i = 0; i < s.getValue().size(); i++) {
                    unit(s.getValue().get(i), "/panels/" + i, risky);
                }
            } else {
                unit(t.getValueNode(), "/" + k, risky);
            }
        }
    }

    private void unit(Node n, String path, Map<String, GenUiData.Table> risky) {
        List<String> read = new ArrayList<>();
        strings(n, path, (v, p) -> risky.keySet().forEach(a -> {
            if (Pattern.compile("\\$\\." + Pattern.quote(a) + "(?![A-Za-z0-9_])").matcher(v).find() && !read.contains(a)) {
                read.add(a);
            }
        }));
        if (read.isEmpty()) {
            return;
        }
        String of = String.join(", ", read.stream().map(a -> risky.get(a).name()).distinct().toList());
        String why = "no contract says its figures are additive: adds and averages across nodes give wrong risk numbers (use the figure as it is, or a count, minimum or maximum)";
        strings(n, path, (v, p) -> {
            Matcher m = AGG_CALL.matcher(v);
            if (m.find()) {
                out.error("RGK-114", m.group(1) + "(...) over " + of + ": " + why, p, null);
            }
        });
        keyed(n, path, "agg", (v, p) -> {
            if (AGG_NAMES.contains(v.toLowerCase(java.util.Locale.ROOT))) {
                out.error("RGK-114", "agg: " + v + " over " + of + ": " + why, p, null);
            }
        });
    }

    // ---- the YAML, walked ------------------------------------------------------------------------------------------------------

    static Node get(MappingNode m, String key) {
        for (NodeTuple t : m.getValue()) {
            if (t.getKeyNode() instanceof ScalarNode k && k.getValue().equals(key)) {
                return t.getValueNode();
            }
        }
        return null;
    }

    private static String text(Node n) {
        return n instanceof ScalarNode s ? s.getValue() : "";
    }

    private static List<String> names(GenUiData.Table t) {
        return t.columns().stream().map(GenUiData.Col::name).sorted().toList();
    }

    private static final Pattern ROW_KEEPING = Pattern.compile("^(sort|take|drop)\\((.*)\\)$", Pattern.DOTALL);
    private static final Pattern BASE = Pattern.compile("^\\$\\.[A-Za-z_][A-Za-z0-9_]*(\\[\\?.*\\])?$", Pattern.DOTALL);

    /** The first argument of a call's argument text (up to the first comma outside brackets and quotes). */
    private static String firstArg(String args) {
        int depth = 0;
        char quote = 0;
        for (int i = 0; i < args.length(); i++) {
            char ch = args.charAt(i);
            if (quote != 0) {
                quote = ch == quote ? 0 : quote;
            } else if (ch == '\'' || ch == '"') {
                quote = ch;
            } else if (ch == '(' || ch == '[' || ch == '{') {
                depth++;
            } else if (ch == ')' || ch == ']' || ch == '}') {
                depth--;
            } else if (ch == ',' && depth == 0) {
                return args.substring(0, i);
            }
        }
        return args;
    }

    /**
     * True when a source is the table's own rows: {@code $.t}, a filter over it, or sort/take/drop around one of those. Any other call
     * (group, map, ...) builds its own rows and its columns are not guessed (the kit's keeps_rows).
     */
    static boolean keepsRows(String source) {
        String src = source.strip();
        while (true) {
            Matcher m = ROW_KEEPING.matcher(src);
            if (!m.matches()) {
                break;
            }
            src = firstArg(m.group(2)).strip();
        }
        return BASE.matcher(src).matches();
    }

    /** The expression without the bodies of nested filters: {@code @.x} inside a filter within a filter reads a nested list, not the row (the kit's outer_level). */
    static String outerLevel(String src) {
        StringBuilder out = new StringBuilder();
        java.util.ArrayDeque<Boolean> stack = new java.util.ArrayDeque<>();   // true for a filter bracket "[?", false for any other bracket
        int filters = 0;
        int i = 0;
        while (i < src.length()) {
            if (src.startsWith("[?", i)) {
                stack.push(true);
                filters++;
                i += 2;
                if (filters == 1) {
                    out.append("[?");
                }
                continue;
            }
            char ch = src.charAt(i);
            if (ch == '[') {
                stack.push(false);
            } else if (ch == ']' && !stack.isEmpty()) {
                boolean wasFilter = stack.pop();
                if (wasFilter) {
                    filters--;
                    if (filters == 0) {
                        out.append(']');
                    }
                }
                i++;
                continue;
            }
            if (filters <= 1) {
                out.append(ch);
            }
            i++;
        }
        return out.toString();
    }

    interface Visit {
        void at(String value, String path);
    }

    /** Every text value (and every key's text is not visited) under a node, with its JSON pointer. */
    static void strings(Node n, String path, Visit v) {
        if (n instanceof ScalarNode s) {
            v.at(s.getValue(), path);
        } else if (n instanceof MappingNode m) {
            for (NodeTuple t : m.getValue()) {
                strings(t.getValueNode(), path + "/" + text(t.getKeyNode()).replace("~", "~0").replace("/", "~1"), v);
            }
        } else if (n instanceof SequenceNode s) {
            for (int i = 0; i < s.getValue().size(); i++) {
                strings(s.getValue().get(i), path + "/" + i, v);
            }
        }
    }

    /** Every value of a key of this name under a node. */
    private static void keyed(Node n, String path, String key, Visit v) {
        if (n instanceof MappingNode m) {
            for (NodeTuple t : m.getValue()) {
                String k = text(t.getKeyNode());
                String p = path + "/" + k.replace("~", "~0").replace("/", "~1");
                if (k.equals(key) && t.getValueNode() instanceof ScalarNode s) {
                    v.at(s.getValue(), p);
                } else {
                    keyed(t.getValueNode(), p, key, v);
                }
            }
        } else if (n instanceof SequenceNode s) {
            for (int i = 0; i < s.getValue().size(); i++) {
                keyed(s.getValue().get(i), path + "/" + i, key, v);
            }
        }
    }
}
