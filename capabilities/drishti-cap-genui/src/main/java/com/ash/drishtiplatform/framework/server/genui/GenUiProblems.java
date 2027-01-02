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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.NodeTuple;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;

/** The problems of one check, each placed at the line and column of the node a JSON pointer names (the nearest one that exists). */
final class GenUiProblems {

    private final Map<String, Node> where = new LinkedHashMap<>();
    private final List<Map<String, Object>> items = new ArrayList<>();

    GenUiProblems(Node root) {
        if (root != null) {
            index(root, "");
        }
    }

    private void index(Node n, String path) {
        where.put(path, n);
        if (n instanceof MappingNode m) {
            for (NodeTuple t : m.getValue()) {
                if (t.getKeyNode() instanceof ScalarNode k) {
                    index(t.getValueNode(), path + "/" + k.getValue().replace("~", "~0").replace("/", "~1"));
                }
            }
        } else if (n instanceof SequenceNode s) {
            for (int i = 0; i < s.getValue().size(); i++) {
                index(s.getValue().get(i), path + "/" + i);
            }
        }
    }

    /** A problem at {@code path} ({@code expected}: the names the caller does have, or null). */
    void add(String code, String severity, String message, String path, List<String> expected) {
        String at = path;
        Node n = where.get(at);
        while (n == null && !at.isEmpty()) {
            at = at.substring(0, at.lastIndexOf('/'));
            n = where.get(at);
        }
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("code", code);
        p.put("severity", severity);
        p.put("message", message);
        p.put("path", path);
        p.put("range", range(n == null ? null : n.getStartMark(), n == null ? null : n.getEndMark(), 1, 1));
        if (expected != null && !expected.isEmpty()) {
            p.put("expected", expected);
        }
        items.add(p);
    }

    void error(String code, String message, String path, List<String> expected) {
        add(code, "error", message, path, expected);
    }

    /** A problem the compiler placed itself (line and column, 1-based; 0 for unknown). */
    Map<String, Object> placed(String code, String severity, String message, int line, int column, int endLine, int endColumn) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("code", code);
        p.put("severity", severity);
        p.put("message", message);
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("line", Math.max(1, line));
        start.put("column", Math.max(1, column));
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("start", start);
        if (endLine > 0) {
            Map<String, Object> end = new LinkedHashMap<>();
            end.put("line", endLine);
            end.put("column", Math.max(1, endColumn));
            r.put("end", end);
        }
        p.put("range", r);
        items.add(p);
        return p;
    }

    private static Map<String, Object> range(org.yaml.snakeyaml.error.Mark a, org.yaml.snakeyaml.error.Mark b, int defLine, int defColumn) {
        Map<String, Object> start = new LinkedHashMap<>();
        start.put("line", a == null ? defLine : a.getLine() + 1);
        start.put("column", a == null ? defColumn : a.getColumn() + 1);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("start", start);
        if (b != null) {
            Map<String, Object> end = new LinkedHashMap<>();
            end.put("line", b.getLine() + 1);
            end.put("column", b.getColumn() + 1);
            r.put("end", end);
        }
        return r;
    }

    /** Whether a problem with {@code code} was added. */
    boolean has(String code) {
        return items.stream().anyMatch(p -> code.equals(p.get("code")));
    }

    boolean hasErrors() {
        return items.stream().anyMatch(p -> "error".equals(p.get("severity")));
    }

    int errors() {
        return (int) items.stream().filter(p -> "error".equals(p.get("severity"))).count();
    }

    /** Sorted by position then code, as the kit sorts them. */
    List<Map<String, Object>> sorted() {
        return items.stream().sorted(Comparator.comparingInt((Map<String, Object> p) -> line(p, "line")).thenComparingInt(p -> line(p, "column"))
                .thenComparing(p -> String.valueOf(p.get("code")))).toList();
    }

    @SuppressWarnings("unchecked")
    private static int line(Map<String, Object> p, String key) {
        return (Integer) ((Map<String, Object>) ((Map<String, Object>) p.get("range")).get("start")).get(key);
    }
}
