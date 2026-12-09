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
package com.ash.drishtiplatform.framework.module.conformance;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A worked line of a module's command catalogue: {@code name(arguments) = result}, such as {@code am_weight(25, 200) = 12.5}. Arguments and
 * result are literals: a number, a quoted string, true, false or null. C11 runs the line against the module's functions.
 *
 * @param name     the function's name, lower case
 * @param args     the argument values
 * @param expected the expected result
 */
record WorkedLine(String name, List<Object> args, Object expected) {

    private static final double TOLERANCE = 1e-9;

    /** Reads a line; throws {@link IllegalArgumentException} with what is wrong in words. */
    static WorkedLine parse(String line) {
        String s = line == null ? "" : line.strip();
        int open = s.indexOf('(');
        if (open <= 0) {
            throw new IllegalArgumentException("is not name(arguments) = result");
        }
        String name = s.substring(0, open).strip().toLowerCase(Locale.ROOT);
        int close = -1;
        char quote = 0;
        for (int i = open + 1; i < s.length() && close < 0; i++) {
            char c = s.charAt(i);
            if (quote != 0) {
                quote = c == quote ? 0 : quote;
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == '(') {
                throw new IllegalArgumentException("has a call inside its arguments (literals only)");
            } else if (c == ')') {
                close = i;
            }
        }
        if (close < 0) {
            throw new IllegalArgumentException("has no closing bracket");
        }
        String rest = s.substring(close + 1).strip();
        if (!rest.startsWith("=")) {
            throw new IllegalArgumentException("has no `= result` after the arguments");
        }
        List<Object> args = new ArrayList<>();
        for (String a : split(s.substring(open + 1, close))) {
            args.add(literal(a));
        }
        return new WorkedLine(name, args, literal(rest.substring(1).strip()));
    }

    private static List<String> split(String s) {
        List<String> out = new ArrayList<>();
        if (s.isBlank()) {
            return out;
        }
        StringBuilder cur = new StringBuilder();
        char quote = 0;
        for (char c : s.toCharArray()) {
            if (quote != 0) {
                quote = c == quote ? 0 : quote;
            } else if (c == '\'' || c == '"') {
                quote = c;
            } else if (c == ',') {
                out.add(cur.toString());
                cur.setLength(0);
                continue;
            }
            cur.append(c);
        }
        out.add(cur.toString());
        return out;
    }

    private static Object literal(String text) {
        String t = text.strip();
        if (t.equalsIgnoreCase("null")) {
            return null;
        }
        if (t.equalsIgnoreCase("true") || t.equalsIgnoreCase("false")) {
            return Boolean.parseBoolean(t);
        }
        if (t.length() >= 2 && (t.charAt(0) == '\'' || t.charAt(0) == '"') && t.charAt(t.length() - 1) == t.charAt(0)) {
            return t.substring(1, t.length() - 1);
        }
        try {
            return Double.valueOf(t);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("has `" + t + "`, which is not a number, a quoted string, true, false or null");
        }
    }

    /** True when {@code actual} is what the line says (numbers within a relative 1e-9). */
    boolean matches(Object actual) {
        if (expected == null || actual == null) {
            return expected == actual;
        }
        if (expected instanceof Double e && actual instanceof Number a) {
            return Math.abs(e - a.doubleValue()) <= TOLERANCE * Math.max(1.0, Math.abs(e));
        }
        return expected.equals(actual) || expected.toString().equals(actual.toString());
    }
}
