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
package com.ash.drishtiplatform.framework.server.facts;

import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import com.ash.drishtiplatform.framework.rachana.JavaNodes;
import com.ash.drishtiplatform.rachana.api.Node;
import com.ash.drishtiplatform.rachana.el.EvalContext;
import com.ash.drishtiplatform.rachana.el.Expr;
import com.ash.drishtiplatform.rachana.el.Values;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The names a fact's expressions read: the business date ({@code asOf}) and each step's result, as the fields of the one record the
 * expressions run on, with Rachana-EL, the one expression language. Reading is forgiving as the language is: a missing key is nothing, a
 * division by zero is nothing, a comparison with nothing is false; an expression the language refuses at run time is nothing too, so a fact
 * whose data is missing does not hold.
 */
final class FactScope {

    private final Map<String, Node> names = new LinkedHashMap<>();
    private Node root;

    FactScope(String asOf) {
        names.put("asOf", Node.of(asOf));
    }

    /** A step's result, from here on a name the expressions read. */
    void bind(String name, Object value) {
        names.put(name, JavaNodes.of(value));
        root = null;
    }

    static Expr compile(String source) {
        return DrishtiRachana.compiler().compile(source);
    }

    /**
     * The expression's value: scalars as Java values, a list or record as the node, nothing as null. {@code locals} (a pick's row, an
     * {@code each}'s {@code it}) are names beside the steps' results for this one reading; inside a filter {@code xs[?...]}, where a bare name
     * is a field of the element, they are read as {@code $.name}.
     */
    Object eval(Expr e, Map<String, Node> locals) {
        Node r = root;
        if (!locals.isEmpty()) {
            Map<String, Node> all = new LinkedHashMap<>(names);
            all.putAll(locals);
            r = Node.of(all);
        } else if (r == null) {
            r = root = Node.of(new LinkedHashMap<>(names));
        }
        try {
            return Values.simplify(e.eval(EvalContext.of(r, null).withRow(r, 0)));
        } catch (RuntimeException x) {
            return null;
        }
    }

    static boolean truthy(Object v) {
        return v != null && Values.truthy(v);
    }
}
