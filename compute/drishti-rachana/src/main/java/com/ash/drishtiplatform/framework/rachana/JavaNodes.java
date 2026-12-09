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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plain Java data (maps, lists, numbers, text, booleans, null) to Rachana {@link Node}s and back: what a host hands the expression language
 * as the document, and takes from its answers. A number stays the Java number it was (a {@code Long} or a {@code Double}), so the
 * language does the arithmetic the host's own would.
 */
public final class JavaNodes {

    private JavaNodes() {}

    /** The node of a Java value; a node stays as it is. */
    public static Node of(Object v) {
        if (v == null) {
            return Node.of(null);
        }
        if (v instanceof Node n) {
            return n;
        }
        if (v instanceof Map<?, ?> m) {
            Map<String, Node> fields = new LinkedHashMap<>();
            m.forEach((k, x) -> fields.put(String.valueOf(k), of(x)));
            return Node.of(fields);
        }
        if (v instanceof Iterable<?> xs) {
            List<Node> out = new ArrayList<>();
            xs.forEach(x -> out.add(of(x)));
            return Node.list(out);
        }
        if (v instanceof Integer || v instanceof Short || v instanceof Byte) {
            return Node.of(((Number) v).longValue());
        }
        if (v instanceof Float f) {
            return Node.of(f.doubleValue());
        }
        return Node.of(v);
    }

    /** The Java value of an answer: scalars unwrapped, a list as a {@code List}, a record as a {@code LinkedHashMap}, absent as null. */
    public static Object toJava(Object v) {
        if (!(v instanceof Node n)) {
            return v;
        }
        return switch (n.kind()) {
            case MISSING, NULL -> null;
            case ARRAY -> {
                List<Object> out = new ArrayList<>();
                n.elements().forEach(x -> out.add(toJava(x)));
                yield out;
            }
            case OBJECT -> {
                Map<String, Object> out = new LinkedHashMap<>();
                n.fields().forEach((k, x) -> out.put(k, toJava(x)));
                yield out;
            }
            default -> com.ash.drishtiplatform.rachana.el.Values.simplify(n);
        };
    }
}
