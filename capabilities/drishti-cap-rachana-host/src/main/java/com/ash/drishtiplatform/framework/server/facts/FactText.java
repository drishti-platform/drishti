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

import com.ash.drishtiplatform.framework.rachana.JavaNodes;
import com.ash.drishtiplatform.rachana.api.Node;
import com.ash.drishtiplatform.rachana.el.Expr;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Text with {@code {expression}} and {@code {expression|format}} in it ({@code {{} and {@code }}} are braces), compiled once. The
 * expression is Rachana-EL; the word after the last {@code |} (a format of {@link FactFormats}) is how a number is put.
 */
final class FactText {

    private static final Pattern FIELD = Pattern.compile("\\{\\{|\\}\\}|\\{([^{}]+)\\}");
    private static final Pattern WORD = Pattern.compile("[a-z][a-z0-9]*");

    /** A literal or an expression with its format. */
    private record Part(String literal, Expr expr, String format, String source) {}

    private final String text;
    private final List<Part> parts = new ArrayList<>();

    FactText(String text) {
        this.text = text == null ? "" : text;
        int pos = 0;
        Matcher m = FIELD.matcher(this.text);
        while (m.find()) {
            parts.add(new Part(this.text.substring(pos, m.start()), null, null, null));
            if (m.group(1) == null) {
                parts.add(new Part(m.group().substring(0, 1), null, null, null));
            } else {
                String body = m.group(1);
                String form = "";
                int bar = body.lastIndexOf('|');
                if (bar > 0 && body.charAt(bar - 1) != '|' && WORD.matcher(body.substring(bar + 1).strip()).matches()) {
                    form = body.substring(bar + 1).strip();
                    body = body.substring(0, bar);
                    if (!FactFormats.known(form)) {
                        throw new IllegalArgumentException("'" + this.text + "': unknown format '" + form + "' (one of " + String.join(", ", FactFormats.names()) + ")");
                    }
                }
                try {
                    parts.add(new Part(null, FactScope.compile(body.strip()), form, body.strip()));
                } catch (RuntimeException e) {
                    throw new IllegalArgumentException("'" + this.text + "': cannot read {" + body.strip() + "}: " + e.getMessage());
                }
            }
            pos = m.end();
        }
        parts.add(new Part(this.text.substring(pos), null, null, null));
    }

    /** The filled text, or null when a field has nothing in it (a sentence with a hole in it is never shown). */
    String render(FactScope scope, Map<String, Node> locals) {
        StringBuilder out = new StringBuilder();
        for (Part p : parts) {
            if (p.literal() != null) {
                out.append(p.literal());
                continue;
            }
            Object v = scope.eval(p.expr(), locals);
            if (v instanceof Node n) {
                v = JavaNodes.toJava(n);
            }
            if (v == null || "".equals(v)) {
                return null;
            }
            out.append(FactFormats.format(v, p.format()));
        }
        return out.toString();
    }

    @Override
    public String toString() {
        return text;
    }
}
