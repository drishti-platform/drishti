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
import java.util.Set;
import java.util.TreeSet;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

/**
 * What a generated Sutra may not write, whatever level it declares (Rachana SPEC 2.12; the Rachana kit's RGK-131..134, one behaviour for both
 * backends): RGK-131 a {@code page:} block (the page is the host's), RGK-132 a chrome mode ({@code page.chrome}), RGK-133 {@code overlays:}
 * or an {@code open} or {@code close} effect (what opens over the host is the host page's), RGK-134 a panel kind that is not Core's (a host kind
 * such as {@code bi.report}, or a profile kind such as {@code links} and {@code provenance}). A fragment ({@code use:}) is judged by its own rules.
 */
final class GenUiHostRules {

    /** Core's panel kinds (the kit's CORE_KINDS, Rachana spec/1/rachana.lang.json panelKinds of profile core). */
    static final Set<String> CORE_KINDS = Set.copyOf(List.of(("alert area board bullet candlestick chart form gauge graph grid group hbar histogram "
            + "image kv ladder line live map markdown metric pivot prose scatter sequence spans status surface table tabs thread timeline tree treemap "
            + "waterfall").split(" ")));
    private static final List<String> EXPECTED = List.copyOf(new TreeSet<>(CORE_KINDS));
    private static final String OPENS = "a generated Sutra opens nothing over its host: overlays: and the open and close effects are the host's page's";

    private GenUiHostRules() {}

    /** Says every RGK-131..134 problem of {@code root} (a Sutra's mapping) into {@code out}. */
    static void check(MappingNode root, GenUiProblems out) {
        Node page = GenUiRules.get(root, "page");
        if (has(root, "page")) {
            out.error("RGK-131", "a generated Sutra asks for no page: the page belongs to the host that shows the answer", "/page", null);
            if (page instanceof MappingNode pm && has(pm, "chrome")) {
                out.error("RGK-132", "a generated Sutra asks for no chrome mode: the host decides its own chrome", "/page/chrome", null);
            }
        }
        if (has(root, "overlays")) {
            out.error("RGK-133", OPENS, "/overlays", null);
        }
        List<Object[]> scopes = new ArrayList<>();
        if (page instanceof MappingNode pm) {
            scopes.add(new Object[] {pm, "/page"});
        }
        if (GenUiRules.get(root, "controls") instanceof SequenceNode cs) {
            for (int i = 0; i < cs.getValue().size(); i++) {
                if (cs.getValue().get(i) instanceof MappingNode c) {
                    scopes.add(new Object[] {c, "/controls/" + i});
                }
            }
        }
        walk(GenUiRules.get(root, "panels"), "/panels", scopes, out);
        for (Object[] s : scopes) {
            effects((MappingNode) s[0], (String) s[1], out);
        }
    }

    private static void walk(Node panels, String path, List<Object[]> scopes, GenUiProblems out) {
        if (!(panels instanceof SequenceNode s)) {
            return;
        }
        for (int i = 0; i < s.getValue().size(); i++) {
            if (!(s.getValue().get(i) instanceof MappingNode p)) {
                continue;
            }
            String here = path + "/" + i;
            scopes.add(new Object[] {p, here});
            if (!has(p, "use") && GenUiRules.get(p, "kind") instanceof ScalarNode k && !CORE_KINDS.contains(k.getValue())) {
                out.error("RGK-134", "panel kind '" + k.getValue() + "' is the host's own component (a host kind): a generated Sutra uses Core's kinds",
                        here + "/kind", EXPECTED);
            }
            walk(GenUiRules.get(p, "panels"), here + "/panels", scopes, out);
            walk(GenUiRules.get(p, "children"), here + "/children", scopes, out);
            if (GenUiRules.get(p, "slots") instanceof MappingNode slots) {
                for (NodeTuple t : slots.getValue()) {
                    walk(t.getValueNode(), here + "/slots/" + key(t), scopes, out);
                }
            }
        }
    }

    /** Every effect list under one panel, control, action or tool ({@code on.<event>}, {@code do}, and its actions, row actions, tools and menu). */
    private static void effects(MappingNode node, String path, GenUiProblems out) {
        Node on = GenUiRules.get(node, "on");
        if (on instanceof MappingNode events) {
            for (NodeTuple t : events.getValue()) {
                opens(t.getValueNode(), path + "/on/" + key(t), out);
            }
        }
        opens(GenUiRules.get(node, "do"), path + "/do", out);
        for (String k : List.of("actions", "row-actions", "tools", "menu")) {
            if (GenUiRules.get(node, k) instanceof SequenceNode items) {
                for (int i = 0; i < items.getValue().size(); i++) {
                    if (items.getValue().get(i) instanceof MappingNode a) {
                        effects(a, path + "/" + k + "/" + i, out);
                    }
                }
            }
        }
    }

    private static void opens(Node list, String path, GenUiProblems out) {
        if (!(list instanceof SequenceNode s)) {
            return;
        }
        for (int j = 0; j < s.getValue().size(); j++) {
            if (s.getValue().get(j) instanceof MappingNode e && (has(e, "open") || has(e, "close"))) {
                out.error("RGK-133", OPENS, path + "/" + j, null);
            }
        }
    }

    private static boolean has(MappingNode m, String key) {
        return m.getValue().stream().anyMatch(t -> t.getKeyNode() instanceof ScalarNode k && k.getValue().equals(key));
    }

    private static String key(NodeTuple t) {
        return t.getKeyNode() instanceof ScalarNode k ? k.getValue() : "";
    }
}
