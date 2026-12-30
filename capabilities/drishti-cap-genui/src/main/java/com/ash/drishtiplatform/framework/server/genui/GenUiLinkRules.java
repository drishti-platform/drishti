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

import java.util.Set;
import java.util.regex.Pattern;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

/**
 * RGK-135 (Rachana SPEC 2.12, the kit's {@code link_check}; one behaviour for both backends): a generated Sutra never writes where a record opens.
 * A link to a trade, a counterparty or any entity comes from the {@code ref} of a column (the data host's statement) and the host's link map; the
 * model writes no kind and no address. Refused: a {@code link(...)} call, a link written as a mapping with a {@code kind} (or an {@code href}), an
 * {@code href:} that is not a literal absolute http(s), mailto or #anchor address, and an address built from a column. A literal https link in
 * prose is left alone; {@code link: URL} (a fragment's own parameter naming a column) is not a link written by hand. Its cases are the kit's
 * ({@code check_cases.json}, the {@code links} cases).
 */
final class GenUiLinkRules {

    private static final Pattern LINK_CALL = Pattern.compile("(?<![A-Za-z0-9_.$@])link\\(");
    private static final Pattern ADDRESS = Pattern.compile("https?://", Pattern.CASE_INSENSITIVE);
    private static final Pattern EXPR = Pattern.compile("[@$]\\.|\\$\\{");
    private static final Pattern LITERAL_HREF = Pattern.compile("^(?:https?://|mailto:|#)", Pattern.CASE_INSENSITIVE);
    private static final Set<String> LINK_KEYS = Set.of("kind", "id", "label", "from");
    private static final String FIX = "links to records come from the host: use a column that has a `ref` in describe_data and write no link, kind or address";

    private GenUiLinkRules() {}

    /** Says every RGK-135 problem of {@code root} into {@code out}. */
    static void check(Node root, GenUiProblems out) {
        check(root, out, false);
    }

    /**
     * As {@link #check(Node, GenUiProblems)}; {@code appRoutes}: a page of an application, where {@code link: {page, args}} is a route the host
     * addresses (level 1.10), never an address; any other key in it is still refused (the kit's {@code link_check(app_routes=True)}).
     */
    static void check(Node root, GenUiProblems out, boolean appRoutes) {
        walk(root, "", false, out, appRoutes);
    }

    private static boolean route(MappingNode m) {
        boolean page = false;
        for (NodeTuple t : m.getValue()) {
            if (!(t.getKeyNode() instanceof ScalarNode k) || !Set.of("page", "args").contains(k.getValue())) {
                return false;
            }
            page |= k.getValue().equals("page");
        }
        return page;
    }

    private static void walk(Node node, String path, boolean panel, GenUiProblems out, boolean appRoutes) {
        if (node instanceof MappingNode m) {
            if (!panel && GenUiRules.get(m, "kind") instanceof ScalarNode k && isText(k) && GenUiRules.get(m, "id") != null && onlyLinkKeys(m)) {
                out.error("RGK-135", "a mapping with kind and id writes a link by hand; " + FIX, path.isEmpty() ? "/" : path, null);
            }
            for (NodeTuple t : m.getValue()) {
                if (!(t.getKeyNode() instanceof ScalarNode key)) {
                    continue;
                }
                String here = path + "/" + key.getValue().replace("~", "~0").replace("/", "~1");
                Node v = t.getValueNode();
                if (key.getValue().equals("link") && v instanceof MappingNode lm && appRoutes && route(lm)) {
                    // an application's route to one of its pages: allowed
                } else if (key.getValue().equals("link") && v instanceof MappingNode) {
                    out.error("RGK-135", "'link:' as a mapping writes a link and its kind by hand; " + FIX, here, null);
                } else if (key.getValue().equals("href") && v instanceof ScalarNode s && isText(s) && !(LITERAL_HREF.matcher(s.getValue().strip()).find()
                        && !EXPR.matcher(s.getValue()).find())) {
                    String text = s.getValue();
                    out.error("RGK-135", "'href:' writes an entity address ('" + (text.length() > 40 ? text.substring(0, 40) : text) + "'); " + FIX, here, null);
                }
                walk(v, here, false, out, appRoutes);
            }
        } else if (node instanceof SequenceNode s) {
            for (int i = 0; i < s.getValue().size(); i++) {
                walk(s.getValue().get(i), path + "/" + i, path.endsWith("/panels"), out, appRoutes);
            }
        } else if (node instanceof ScalarNode s && isText(s)) {
            String v = s.getValue();
            if (LINK_CALL.matcher(v).find()) {
                out.error("RGK-135", "link(...) writes a link and its kind by hand; " + FIX, path, null);
            } else if (ADDRESS.matcher(v).find() && EXPR.matcher(v).find()) {
                out.error("RGK-135", "an address built from a column; " + FIX, path, null);
            }
        }
    }

    /** A YAML string (a number, boolean or null is not text to the rule). */
    private static boolean isText(ScalarNode s) {
        return s.getTag().equals(org.yaml.snakeyaml.nodes.Tag.STR);
    }

    private static boolean onlyLinkKeys(MappingNode m) {
        return m.getValue().stream().allMatch(t -> t.getKeyNode() instanceof ScalarNode k && LINK_KEYS.contains(k.getValue()));
    }
}
