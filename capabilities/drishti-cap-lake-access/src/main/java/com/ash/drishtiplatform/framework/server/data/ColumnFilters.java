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
package com.ash.drishtiplatform.framework.server.data;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Elements' sort model and filter model, read by the server (the one contract of {@code drishti-values}: {@code drishti_filters.js}),
 * so a grid's server rows and a chart's level of detail ask the server for exactly what the browser would have computed over the rows.
 * Filters per column: text (contains, notContains, equals, notEquals, startsWith, endsWith), number and date (equals, notEquals, lt, lte,
 * gt, gte, between), set (members kept, or members left out), blank. A quick filter keeps a row holding every word in some column. Sorts
 * put blanks last in either direction, numbers as numbers, text by natural case-insensitive order (T2 before T10), dates as ISO text.
 * Nothing here reads data: the caller hands in values, already as the person may see them (masks and row rules apply before this).
 */
public final class ColumnFilters {

    /** One column's filter; the parts of the Elements model that apply to its type. */
    public record Item(String column, String type, String op, Object value, Object valueTo, List<Object> values, List<Object> excluded) {

        /** True for a {@code set} filter: members kept or left out, which the pivot engine applies before aggregation. */
        public boolean isSet() {
            return "set".equals(type);
        }
    }

    private final List<Item> items;
    private final List<String> words;

    private ColumnFilters(List<Item> items, List<String> words) {
        this.items = List.copyOf(items);
        this.words = List.copyOf(words);
    }

    /** No filter at all. */
    public static final ColumnFilters NONE = new ColumnFilters(List.of(), List.of());

    /** The filter model of a request ({@code {column: {type, op, value, ...}}}) and its quick filter text (either may be null). */
    @SuppressWarnings("unchecked")
    public static ColumnFilters of(Object model, Object quick) {
        List<Item> items = new ArrayList<>();
        if (model instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (!(e.getValue() instanceof Map<?, ?> f)) {
                    continue;
                }
                String type = f.get("type") == null ? "text" : String.valueOf(f.get("type"));
                if (!List.of("text", "number", "date", "set", "blank", "list").contains(type)) {
                    throw new DrishtiException(ErrorCode.PIVOT_BAD_VIEW, "the filter on " + e.getKey() + " has type '" + type
                            + "': use text, number, date, set, list or blank");
                }
                items.add(new Item(String.valueOf(e.getKey()), type, f.get("op") == null ? null : String.valueOf(f.get("op")), f.get("value"),
                        f.get("valueTo"), f.get("values") instanceof List<?> l ? (List<Object>) l : null,
                        f.get("excluded") instanceof List<?> l ? (List<Object>) l : null));
            }
        }
        return new ColumnFilters(items, words(quick == null ? "" : String.valueOf(quick)));
    }

    public List<Item> items() {
        return items;
    }

    public List<String> words() {
        return words;
    }

    public boolean isEmpty() {
        return items.isEmpty() && words.isEmpty();
    }

    /** The columns the model names. */
    public List<String> columns() {
        return items.stream().map(Item::column).toList();
    }

    /** A test of a row (column to value) by every column filter and the quick filter over {@code quickColumns}. */
    public Predicate<Function<String, Object>> test(List<String> quickColumns) {
        return row -> {
            for (Item f : items) {
                if (!passes(row.apply(f.column()), f)) {
                    return false;
                }
            }
            if (!words.isEmpty()) {
                StringBuilder hay = new StringBuilder();
                for (String c : quickColumns) {
                    Object v = row.apply(c);
                    hay.append(blank(v) ? "" : String.valueOf(v).toLowerCase(Locale.ROOT)).append('\u0001');
                }
                for (String w : words) {
                    if (hay.indexOf(w) < 0) {
                        return false;
                    }
                }
            }
            return true;
        };
    }

    /** The words of a quick search: lower-cased, split at spaces, a "quoted phrase" kept as one word. */
    public static List<String> words(String q) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (char c : q.toCharArray()) {
            if (c == '"') {
                quoted = !quoted;
                if (!quoted && cur.length() > 0) {
                    out.add(cur.toString().toLowerCase(Locale.ROOT));
                    cur.setLength(0);
                }
            } else if (c == ' ' && !quoted) {
                if (cur.length() > 0) {
                    out.add(cur.toString().toLowerCase(Locale.ROOT));
                    cur.setLength(0);
                }
            } else {
                cur.append(c);
            }
        }
        if (cur.length() > 0) {
            out.add(cur.toString().toLowerCase(Locale.ROOT));
        }
        return out;
    }

    public static boolean blank(Object v) {
        return v == null || (v instanceof CharSequence s && s.length() == 0) || (v instanceof Double d && d.isNaN());
    }

    private static double number(Object v) {
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        if (blank(v)) {
            return Double.NaN;
        }
        try {
            return Double.parseDouble(String.valueOf(v).strip());
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** The items of a list cell (a list, or text holding a JSON array, or one value), as text: blank items left out (as {@code listValues} in Elements). */
    private static List<String> listValues(Object v) {
        List<?> items;
        if (v == null) {
            return List.of();
        } else if (v instanceof java.util.Collection<?> c) {
            items = List.copyOf(c);
        } else if (v instanceof String s && s.strip().startsWith("[")) {
            try {
                items = new com.fasterxml.jackson.databind.ObjectMapper().readValue(s, List.class);
            } catch (java.io.IOException e) {
                items = List.of(s);
            }
        } else {
            items = List.of(v);
        }
        List<String> out = new ArrayList<>();
        for (Object x : items) {
            if (x != null && !String.valueOf(x).isBlank()) {
                out.add(x instanceof Map<?, ?> || x instanceof List<?> ? new com.fasterxml.jackson.databind.ObjectMapper().valueToTree(x).toString() : String.valueOf(x));
            }
        }
        return out;
    }

    private static String dateText(Object v) {
        if (v == null) {
            return "";
        }
        String s = String.valueOf(v);
        return s.length() > 10 ? s.substring(0, 10) : s;
    }

    /** Whether a value passes one column's filter (the same answers as {@code passes} in {@code drishti_filters.js}). */
    public static boolean passes(Object v, Item f) {
        String op = f.op();
        switch (f.type()) {
            case "blank":
                return "notBlank".equals(op) ? !blank(v) : blank(v);
            case "set": {
                String key = blank(v) ? null : v instanceof Number n && n.doubleValue() == Math.rint(n.doubleValue()) && !(v instanceof Double d && Math.abs(d) > 1e15)
                        ? String.valueOf(n.longValue()) : String.valueOf(v);
                if (f.values() != null) {
                    return f.values().stream().anyMatch(x -> x == null ? key == null : key != null && String.valueOf(x).equals(key));
                }
                if (f.excluded() != null) {
                    return f.excluded().stream().noneMatch(x -> x == null ? key == null : key != null && String.valueOf(x).equals(key));
                }
                return true;
            }
            case "list": {
                List<String> want = f.values() != null ? f.values().stream().map(String::valueOf).toList()
                        : f.value() == null || String.valueOf(f.value()).isEmpty() ? List.of() : List.of(String.valueOf(f.value()));
                if (want.isEmpty()) {
                    return true;
                }
                List<String> have = listValues(v);
                switch (op == null ? "has" : op) {
                    case "allOf": return have.containsAll(want);
                    case "anyOf": return want.stream().anyMatch(have::contains);
                    case "has": return have.contains(want.get(0));
                    default: throw new DrishtiException(ErrorCode.PIVOT_BAD_VIEW, "no list filter '" + op + "' on " + f.column());
                }
            }
            case "number":
            case "date": {
                if ("blank".equals(op)) {
                    return blank(v);
                }
                if ("notBlank".equals(op)) {
                    return !blank(v);
                }
                if (blank(v)) {
                    return "notEquals".equals(op);
                }
                int c;
                int cTo = 0;
                if ("number".equals(f.type())) {
                    c = Double.compare(number(v), number(f.value()));
                    cTo = Double.compare(number(v), number(f.valueTo()));
                    if (Double.isNaN(number(v))) {
                        return "notEquals".equals(op);
                    }
                } else {
                    c = dateText(v).compareTo(dateText(f.value()));
                    cTo = dateText(v).compareTo(dateText(f.valueTo()));
                }
                switch (op == null ? "equals" : op) {
                    case "equals": return c == 0;
                    case "notEquals": return c != 0;
                    case "lt": return c < 0;
                    case "lte": return c <= 0;
                    case "gt": return c > 0;
                    case "gte": return c >= 0;
                    case "between": return c >= 0 && cTo <= 0;
                    default: throw new DrishtiException(ErrorCode.PIVOT_BAD_VIEW, "no number or date filter '" + op + "' on " + f.column());
                }
            }
            default: {
                if ("blank".equals(op)) {
                    return blank(v);
                }
                if ("notBlank".equals(op)) {
                    return !blank(v);
                }
                String t = blank(v) ? "" : String.valueOf(v).toLowerCase(Locale.ROOT);
                String q = f.value() == null ? "" : String.valueOf(f.value()).toLowerCase(Locale.ROOT);
                switch (op == null ? "contains" : op) {
                    case "contains": return t.contains(q);
                    case "notContains": return !t.contains(q);
                    case "equals": return t.equals(q);
                    case "notEquals": return !t.equals(q);
                    case "startsWith": return t.startsWith(q);
                    case "endsWith": return t.endsWith(q);
                    default: throw new DrishtiException(ErrorCode.PIVOT_BAD_VIEW, "no text filter '" + op + "' on " + f.column());
                }
            }
        }
    }

    // ---- sorting -------------------------------------------------------------------------------------------------------------------

    /** One item of a sort model: column and direction. */
    public record Sort(String column, boolean desc) {}

    /** The sort model of a request ({@code [{colId, sort: asc|desc}]}). */
    public static List<Sort> sorts(Object model) {
        List<Sort> out = new ArrayList<>();
        if (model instanceof List<?> l) {
            for (Object o : l) {
                if (o instanceof Map<?, ?> m && m.get("colId") != null) {
                    out.add(new Sort(String.valueOf(m.get("colId")), "desc".equals(String.valueOf(m.get("sort")))));
                }
            }
        }
        return out;
    }

    /** A comparator of values: blanks last whatever the direction, numbers as numbers, text in natural case-insensitive order. */
    public static Comparator<Object> values(boolean desc) {
        return (a, b) -> {
            boolean ba = blank(a);
            boolean bb = blank(b);
            if (ba || bb) {
                return ba && bb ? 0 : ba ? 1 : -1;
            }
            int c;
            if (a instanceof Number x && b instanceof Number y) {
                c = Double.compare(x.doubleValue(), y.doubleValue());
            } else if (a instanceof Boolean x && b instanceof Boolean y) {
                c = Boolean.compare(x, y);
            } else {
                c = natural(String.valueOf(a), String.valueOf(b));
            }
            return desc ? -c : c;
        };
    }

    /** A comparator of rows by a sort model; rows are read through {@code value} (row, column). */
    public static <R> Comparator<R> rows(List<Sort> model, java.util.function.BiFunction<R, String, Object> value) {
        Comparator<R> out = (a, b) -> 0;
        for (Sort s : model) {
            Comparator<Object> c = values(s.desc());
            out = out.thenComparing((a, b) -> c.compare(value.apply(a, s.column()), value.apply(b, s.column())));
        }
        return out;
    }

    private static int natural(String a, String b) {
        int i = 0;
        int j = 0;
        while (i < a.length() && j < b.length()) {
            char x = a.charAt(i);
            char y = b.charAt(j);
            if (Character.isDigit(x) && Character.isDigit(y)) {
                int i2 = i;
                int j2 = j;
                while (i2 < a.length() && Character.isDigit(a.charAt(i2))) {
                    i2++;
                }
                while (j2 < b.length() && Character.isDigit(b.charAt(j2))) {
                    j2++;
                }
                java.math.BigInteger p = new java.math.BigInteger(a.substring(i, i2));
                java.math.BigInteger q = new java.math.BigInteger(b.substring(j, j2));
                int c = p.compareTo(q);
                if (c != 0) {
                    return c;
                }
                i = i2;
                j = j2;
            } else {
                int c = Character.compare(Character.toLowerCase(x), Character.toLowerCase(y));
                if (c != 0) {
                    return c;
                }
                i++;
                j++;
            }
        }
        return Integer.compare(a.length() - i, b.length() - j);
    }

    /** A value as a point on a number line: a number as it is, an ISO date or date-time as epoch milliseconds; NaN for anything else. */
    public static double axis(Object v) {
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        if (blank(v)) {
            return Double.NaN;
        }
        String s = String.valueOf(v).strip();
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            // not a plain number
        }
        try {
            return Instant.parse(s).toEpochMilli();
        } catch (java.time.DateTimeException e) {
            // not an instant
        }
        try {
            return OffsetDateTime.parse(s).toInstant().toEpochMilli();
        } catch (java.time.DateTimeException e) {
            // not an offset date-time
        }
        try {
            return LocalDateTime.parse(s).toInstant(java.time.ZoneOffset.UTC).toEpochMilli();
        } catch (java.time.DateTimeException e) {
            // not a local date-time
        }
        try {
            return LocalDate.parse(s.length() > 10 ? s.substring(0, 10) : s).atStartOfDay().toInstant(java.time.ZoneOffset.UTC).toEpochMilli();
        } catch (java.time.DateTimeException e) {
            return Double.NaN;
        }
    }

    /** Whether the values of {@code samples} read as dates (so a time axis says so). */
    public static boolean isTime(Object v) {
        return !(v instanceof Number) && !blank(v) && Double.isNaN(parseOnlyNumber(String.valueOf(v))) && !Double.isNaN(axis(v));
    }

    private static double parseOnlyNumber(String s) {
        try {
            return Double.parseDouble(s.strip());
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    /** A map of one column's values by name, for tests of rows held as maps. */
    public static Function<String, Object> of(Map<String, Object> row) {
        return row::get;
    }

}
