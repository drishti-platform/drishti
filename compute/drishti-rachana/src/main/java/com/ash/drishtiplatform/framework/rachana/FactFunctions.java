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
package com.ash.drishtiplatform.framework.rachana;

import com.ash.drishtiplatform.rachana.api.Node;
import com.ash.drishtiplatform.rachana.el.FunctionProvider;
import com.ash.drishtiplatform.rachana.el.Values;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a Home fact needs of Rachana-EL beyond Core's own functions (ONE_WAY_AUDIT F12): {@code pairs},
 * {@code common} and {@code overlap}, found by {@link java.util.ServiceLoader}. Everything else a fact reads is Core's: a filter
 * {@code xs[?id == v]}, {@code map}, {@code flatten}, {@code first}, {@code sort} with {@code take}, {@code upper}, {@code ratio}
 * and {@code sum} (Core owns those names; a provider may not give one again). Lists in, values out; a list that is not one, or has nothing
 * to weigh, gives null, so a fact whose data is missing does not hold.
 */
public final class FactFunctions implements FunctionProvider {

    /** Who provides, as the catalogue names it. */
    public static final String SOURCE = "the Home facts (drishti-rachana)";

    /** The most pairs {@code pairs} makes. */
    static final int MAX_PAIRS = 5000;

    @Override
    public String source() {
        return SOURCE;
    }

    @Override
    public List<Provided> functions() {
        return List.of(
                new Provided("pairs", 1, 1, "list", "list", "every unordered pair of a list's elements, as [a, b] (at most 5,000 pairs)",
                        "pairs(['A', 'B', 'C'])", (a, c) -> pairs(a.get(0))),
                new Provided("common", 3, 3, "a, b, key", "list", "how many distinct values of key the two lists share",
                        "common($.FUND_A.HOLDINGS, $.FUND_B.HOLDINGS, 'COMPANY')", (a, c) -> common(a.get(0), a.get(1), Values.text(a.get(2)))),
                new Provided("overlap", 4, 4, "a, b, key, weight", "list",
                        "for each key both lists hold, the smaller of its two weights, added up (the overlap of two funds' holdings)",
                        "overlap($.FUND_A.HOLDINGS, $.FUND_B.HOLDINGS, 'COMPANY', 'PCT')",
                        (a, c) -> overlap(a.get(0), a.get(1), Values.text(a.get(2)), Values.text(a.get(3)))));
    }

    private static List<? extends Node> items(Object v) {
        return v instanceof Node n && n.kind() == Node.Kind.ARRAY ? n.elements() : List.of();
    }

    static Object pairs(Object xs) {
        List<? extends Node> items = items(xs);
        List<Node> out = new ArrayList<>();
        for (int i = 0; i < items.size() && out.size() < MAX_PAIRS; i++) {
            for (int j = i + 1; j < items.size() && out.size() < MAX_PAIRS; j++) {
                out.add(Node.list(List.of(items.get(i), items.get(j))));
            }
        }
        return Node.list(out);
    }

    private static Object keyOf(Node line, String key) {
        Object k = Values.simplify(line.get(key));
        return k == null || (k instanceof String s && s.isEmpty()) ? null : k;
    }

    private static Set<Object> keys(Object xs, String key) {
        Set<Object> out = new LinkedHashSet<>();
        for (Node n : items(xs)) {
            Object k = keyOf(n, key);
            if (k != null) {
                out.add(k);
            }
        }
        return out;
    }

    static Object common(Object a, Object b, String key) {
        Set<Object> both = keys(a, key);
        both.retainAll(keys(b, key));
        return (long) both.size();
    }

    /** The weighted lines of a list: key to the sum of its weights; lines without a key or a numeric weight are left out. */
    private static Map<Object, Double> weights(Object xs, String key, String weight) {
        Map<Object, Double> out = new LinkedHashMap<>();
        for (Node n : items(xs)) {
            Object k = keyOf(n, key);
            Object w = Values.simplify(n.get(weight));
            if (k != null && w instanceof Number x) {
                out.merge(k, x.doubleValue(), Double::sum);
            }
        }
        return out;
    }

    static Object overlap(Object a, Object b, String key, String weight) {
        Map<Object, Double> wa = weights(a, key, weight);
        Map<Object, Double> wb = weights(b, key, weight);
        if (wa.isEmpty() || wb.isEmpty()) {
            return null;
        }
        double total = 0;
        for (Map.Entry<Object, Double> e : wa.entrySet()) {
            Double other = wb.get(e.getKey());
            if (other != null) {
                total += Math.min(e.getValue(), other);
            }
        }
        return Values.normalise(total);
    }
}
