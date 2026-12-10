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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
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
    /** A quoted literal (single or double): prose, not a reference. */
    private static final Pattern QUOTED = Pattern.compile("'(?:[^'\\\\]|\\\\.)*'|\"(?:[^\"\\\\]|\\\\.)*\"", Pattern.DOTALL);
    private static final Pattern ROW_REF = Pattern.compile("@\\.([A-Za-z_][A-Za-z0-9_]*)");
    /** Any call, {@code name(}: which of them combine rows is decided by {@link #combines}. */
    private static final Pattern CALL = Pattern.compile("\\b([A-Za-z_][A-Za-z0-9_]*)\\s*\\(");
    /**
     * Design D7 is an allow-list: over a table with a figure no contract calls additive, only these aggregates are allowed (they pick or count
     * rows and add nothing up); any other aggregate, whatever Rachana knows by that name now or later, is refused.
     */
    static final Set<String> ADDITIVE_SAFE = Set.of("count", "count_distinct", "distinct", "nmiss", "min", "max", "first", "last", "mode");
    /** Combining names the engine knows beyond what {@code Catalogue} resolves: the measure-level functions and the grouping call. */
    private static final Set<String> COMBINING = Set.of("group", "sum_once", "count_once", "avg_once", "measure", "cell", "ratio", "convert", "related", "related_rows", "fx",
            "avg_by", "sum_by", "min_by", "max_by", "avg_over", "calc", "share_of", "parent_of", "as_of", "ytd", "mtd", "qtd", "prior_period", "same_period_last_year", "running",
            "fiscal_ytd", "lag", "lead", "rank", "dense_rank", "percent_rank", "moving_avg", "moving_sum", "moving_min", "moving_max", "latest", "earliest", "opening", "closing");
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
    private final Function<String, List<Map<String, Object>>> aggregatesOf;
    private final GenUiProblems out;
    private final Plan plan = new Plan();
    private final Map<String, String> alias = new LinkedHashMap<>();
    private final Map<String, String> pendingWhere = new LinkedHashMap<>();

    /**
     * @param offered      the caller's tables by name
     * @param fragmentSeen whether the caller sees the fragment a {@code use:} names
     */
    GenUiRules(Node root, Map<String, GenUiData.Table> offered, Predicate<String> fragmentSeen, GenUiProblems out) {
        this(root, offered, fragmentSeen, ref -> List.of(), out);
    }

    /**
     * @param aggregatesOf a fragment's doc {@code aggregates:} (Rachana 1.4.0 doc schema) by the {@code use:} that names it: the figures the fragment adds up,
     *                     averages or otherwise combines itself (design D7)
     */
    GenUiRules(Node root, Map<String, GenUiData.Table> offered, Predicate<String> fragmentSeen, Function<String, List<Map<String, Object>>> aggregatesOf,
            GenUiProblems out) {
        this.root = root;
        this.offered = offered;
        this.fragmentSeen = fragmentSeen;
        this.aggregatesOf = aggregatesOf;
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
        GenUiHostRules.check(m, out);                       // RGK-131..134: no page, chrome, overlay or host kind in a generated Sutra
        GenUiLinkRules.check(m, out);                       // RGK-135: no hand-written link, link kind or entity address
        if (get(m, "libraries") instanceof SequenceNode libs) {
            for (Node l : libs.getValue()) {
                if (l instanceof ScalarNode s) {
                    plan.libraries().add(s.getValue().split("@")[0]);
                }
            }
        }
        data(get(m, "data"));
        pendingWhere.forEach((p, w) -> masked(w, p));
        Node panels = get(m, "panels");
        int[] count = {0};
        walkPanels(panels, "/panels", count);
        for (NodeTuple t : m.getValue()) {                  // L2: a `use:` anywhere else under the root is judged as well (a panel keyed under another name)
            String k = text(t.getKeyNode());
            if (!NOT_UNITS.contains(k)) {
                judgeUses(t.getValueNode(), "/" + k);
            }
        }
        if (count[0] > MAX_PANELS) {
            out.error("RGK-103", count[0] + " panels; at most " + MAX_PANELS + ": split the board or use fewer fragments", "/panels", null);
        }
        strings(panels, "/panels", (v, p) -> {
            Matcher n = TABLE_REF.matcher(unquoted(v));        // a $.word inside quoted prose names no data entry (as the kit's checker)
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
            if (v.contains("$.") && v.contains("@.")) {            // a source expression over a table (filter, sort, group): a display bind has no $. in it
                masked(v, p);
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
                    out.error("RGK-110", "data entry '" + name + "' writes rows; rows written by a model are refused on " + com.ash.drishtiplatform.framework.common.Branding.name("the server") + ": every figure on a "
                            + com.ash.drishtiplatform.framework.common.Branding.name("the server") + " board comes from " + com.ash.drishtiplatform.framework.common.Branding.name("the server") + ", so name an offered table ({ table: <name> })", here, null);
                } else if (get(sm, "table") instanceof ScalarNode tn) {
                    alias.put(name, tn.getValue());
                    if (get(sm, "where") instanceof ScalarNode w) {
                        pendingWhere.put(here + "/where", w.getValue());
                    }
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

    /** Rule 6 of the Ask card: a column masked for the caller may be shown, never filtered, sorted or grouped on (RCH-9161, as the kit words a filter on one). */
    private void masked(String expr, String path) {
        TreeSet<String> done = new TreeSet<>();
        Matcher r = ROW_REF.matcher(expr);
        while (r.find()) {
            String col = r.group(1);
            for (String name : alias.values()) {
                GenUiData.Table t = offered.get(name);
                if (t != null && t.columns().stream().anyMatch(c -> c.name().equals(col) && c.masked()) && done.add(t.name() + "." + col)) {
                    out.error("RCH-9161", "'" + col + "' of table '" + t.name() + "' is masked for you: it can be shown, but not filtered, sorted or grouped on", path, null);
                }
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

    private final java.util.IdentityHashMap<Node, Boolean> judged = new java.util.IdentityHashMap<>();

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
            if (get(p, "use") instanceof ScalarNode use && judged.put(p, true) == null) {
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

    /** Every mapping with a scalar {@code use:} key under {@code n}, judged as a panel is; one the panel walk reached is never judged twice. */
    private void judgeUses(Node n, String path) {
        if (n instanceof MappingNode mm) {
            if (get(mm, "use") instanceof ScalarNode use && judged.put(mm, true) == null) {
                use(mm, use.getValue(), path);
            }
            for (NodeTuple t : mm.getValue()) {
                judgeUses(t.getValueNode(), path + "/" + text(t.getKeyNode()).replace("~", "~0").replace("/", "~1"));
            }
        } else if (n instanceof SequenceNode sq) {
            for (int i = 0; i < sq.getValue().size(); i++) {
                judgeUses(sq.getValue().get(i), path + "/" + i);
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
        docAggregates(ref, with, here);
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
        for (String name : sourceTables(top)) {                // a panel's own source: { table } is read like an alias (key: the table's name with a mark)
            GenUiData.Table t = offered.get(name);
            if (t != null && t.columns().stream().anyMatch(t::nonAdditive)) {
                risky.put(SOURCE + name, t);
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

    private static final String SOURCE = "source:";

    /** The tables named by {@code source: { table: x }} anywhere under the top-level keys that are not data or metadata. */
    private static Set<String> sourceTables(MappingNode top) {
        Set<String> out = new TreeSet<>();
        for (NodeTuple t : top.getValue()) {
            if (!NOT_UNITS.contains(text(t.getKeyNode()))) {
                collectSources(t.getValueNode(), out);
            }
        }
        return out;
    }

    private static void collectSources(Node n, Set<String> out) {
        if (n instanceof MappingNode m) {
            for (NodeTuple t : m.getValue()) {
                if (text(t.getKeyNode()).equals("source") && t.getValueNode() instanceof MappingNode s && get(s, "table") instanceof ScalarNode tn) {
                    out.add(tn.getValue());
                } else {
                    collectSources(t.getValueNode(), out);
                }
            }
        } else if (n instanceof SequenceNode s) {
            s.getValue().forEach(x -> collectSources(x, out));
        }
    }

    /** Whether an expression with an aggregate call names a column no contract calls additive (or names no column at all: then it is judged by the table). */
    private static boolean aggregatesAFigure(String expr, List<String> read, Map<String, GenUiData.Table> risky) {
        Matcher r = ROW_REF.matcher(expr);
        boolean named = false;
        while (r.find()) {
            named = true;
            String col = r.group(1);
            for (String a : read) {
                GenUiData.Table t = risky.get(a);
                if (t.columns().stream().anyMatch(c -> c.name().equals(col) && t.nonAdditive(c))) {
                    return true;
                }
            }
        }
        return !named;
    }

    /** Whether {@code name(} combines rows into a figure and is not on the allow-list: a name Rachana's aggregate catalogue resolves, or a measure-level function. */
    static boolean combines(String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        if (ADDITIVE_SAFE.contains(n)) {
            return false;
        }
        if (COMBINING.contains(n)) {
            return true;
        }
        try {
            return com.ash.drishtiplatform.rachana.agg.Catalogue.of(n, List.of(), List.of(), List.of()).isPresent();
        } catch (RuntimeException e) {
            return true;                                       // it resolves but wants arguments: it is an aggregate
        }
    }

    /** The first refused combining call of an expression, or null. */
    private static String refusedCall(String expr) {
        Matcher m = CALL.matcher(expr);
        while (m.find()) {
            if (combines(m.group(1))) {
                return m.group(1);
            }
        }
        return null;
    }

    private void unit(Node n, String path, Map<String, GenUiData.Table> risky) {
        List<String> read = new ArrayList<>();
        strings(n, path, (v, p) -> risky.keySet().forEach(a -> {
            if (!a.startsWith(SOURCE) && Pattern.compile("\\$\\." + Pattern.quote(a) + "(?![A-Za-z0-9_])").matcher(v).find() && !read.contains(a)) {
                read.add(a);
            }
        }));
        Set<String> own = new TreeSet<>();
        collectSources(n, own);
        own.stream().filter(t -> risky.containsKey(SOURCE + t)).forEach(t -> read.add(SOURCE + t));
        if (read.isEmpty()) {
            return;
        }
        String of = String.join(", ", read.stream().map(a -> risky.get(a).name()).distinct().toList());
        String why = "no contract says its figures are additive: adds and averages across nodes give wrong risk numbers (use the figure as it is, or a count, minimum or maximum)";
        strings(n, path, (v, p) -> {
            String call = refusedCall(v);
            if (call != null && aggregatesAFigure(v, read, risky)) {
                out.error("RGK-114", call + "(...) over " + of + ": " + why, p, null);
            }
        });
        keyed(n, path, "agg", (v, p) -> {
            if (!ADDITIVE_SAFE.contains(v.toLowerCase(java.util.Locale.ROOT))) {
                out.error("RGK-114", "agg: " + v + " over " + of + ": " + why, p, null);
            }
        });
    }

    // ---- D7 again: a fragment that adds up a figure itself (its doc's aggregates:) ----------------------------------------------

    /**
     * A fragment's doc says which figures it sums, averages or otherwise combines itself ({@code aggregates: [{function, of, in-words}]}, Rachana 1.4.0):
     * {@code of: rows.value} is the column the Sutra maps onto the fragment's {@code value}, {@code of: columns} the measure columns marked {@code total: true},
     * {@code of: measure} the column a plain parameter names. A {@code sum}, an {@code average} and a {@code choice} (the parameter {@code agg}, sum unless it says
     * min, max or count) over a figure no contract calls additive is refused as an expression's {@code sum(...)} is (RGK-114); counts, minima and maxima are allowed.
     */
    private void docAggregates(String ref, MappingNode with, String here) {
        for (Map<String, Object> a : aggregatesOf.apply(ref)) {
            String fn = String.valueOf(a.get("function")).toLowerCase(java.util.Locale.ROOT);
            String of = String.valueOf(a.get("of"));
            if (!combines(fn, with)) {
                continue;
            }
            int dot = of.indexOf('.');
            String param = dot < 0 ? of : of.substring(0, dot);
            Node n = get(with, param);
            List<String[]> hits = new ArrayList<>();                  // column name, path
            GenUiData.Table tab;
            if (dot >= 0) {
                tab = n == null ? null : tableOf(n);
                if (n instanceof MappingNode nm && get(nm, "columns") instanceof MappingNode cols && get(cols, of.substring(dot + 1)) instanceof ScalarNode c) {
                    hits.add(new String[] {c.getValue(), here + "/with/" + param + "/columns/" + of.substring(dot + 1)});
                }
            } else {
                tab = tableOf(get(with, "rows"));
                if (tab == null) {
                    tab = soleTable(with);
                }
                if (n instanceof ScalarNode c) {
                    hits.add(new String[] {c.getValue(), here + "/with/" + param});
                } else if (n instanceof SequenceNode items) {
                    for (int i = 0; i < items.getValue().size(); i++) {
                        if (items.getValue().get(i) instanceof MappingNode im && get(im, "bind") instanceof ScalarNode b && get(im, "total") instanceof ScalarNode tot
                                && tot.getValue().equals("true") && b.getValue().startsWith("@.")) {
                            hits.add(new String[] {b.getValue().substring(2), here + "/with/" + param + "/" + i + "/bind"});
                        }
                    }
                } else if (n == null) {                                  // a concept ("measure"), not a parameter: the plain values that name a column
                    for (NodeTuple t : with.getValue()) {
                        if (t.getValueNode() instanceof ScalarNode c) {
                            hits.add(new String[] {c.getValue(), here + "/with/" + text(t.getKeyNode())});
                        }
                    }
                }
            }
            if (tab == null) {
                continue;
            }
            for (String[] h : hits) {
                for (GenUiData.Col col : tab.columns()) {
                    if (col.name().equals(h[0]) && tab.nonAdditive(col)) {
                        out.error("RGK-114", ref + " " + fn + "s " + col.name() + " of " + tab.name() + " itself (" + a.get("in-words") + "): no contract says its figures"
                                + " are additive, so a total or an average would be wrong risk (show the rows as supplied with a fragment that does not add them up)",
                                h[1], null);
                    }
                }
            }
        }
    }

    private static boolean combines(String function, MappingNode with) {
        return switch (function) {
            case "sum", "average", "avg" -> true;
            case "choice" -> !(get(with, "agg") instanceof ScalarNode agg) || !Set.of("min", "max", "count").contains(agg.getValue().toLowerCase(java.util.Locale.ROOT));
            default -> false;                                  // count, min, max: allowed
        };
    }

    /** The one offered table a table parameter reads ({@code $.t}, a filter or a sort of it): a source that builds its own rows has no table to judge. */
    private GenUiData.Table tableOf(Node n) {
        String src = n instanceof ScalarNode s ? s.getValue() : n instanceof MappingNode m && get(m, "from") instanceof ScalarNode f ? f.getValue() : "";
        TreeSet<String> refs = new TreeSet<>();
        Matcher m = TABLE_REF.matcher(src);
        while (m.find()) {
            refs.add(m.group(1));
        }
        if (refs.size() != 1 || !keepsRows(src)) {
            return null;
        }
        return offered.get(alias.getOrDefault(refs.first(), refs.first()));
    }

    private GenUiData.Table soleTable(MappingNode with) {
        GenUiData.Table found = null;
        for (NodeTuple t : with.getValue()) {
            GenUiData.Table x = t.getValueNode() instanceof MappingNode || t.getValueNode() instanceof ScalarNode ? tableOf(t.getValueNode()) : null;
            if (x != null && (found == null || found == x)) {
                found = x;
            } else if (x != null) {
                return null;
            }
        }
        return found;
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
    /** The expression without its quoted literals, each replaced by an empty one. */
    static String unquoted(String v) {
        return QUOTED.matcher(v).replaceAll("''");
    }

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
