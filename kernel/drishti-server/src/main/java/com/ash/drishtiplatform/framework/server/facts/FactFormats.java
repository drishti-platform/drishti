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

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.function.DoubleFunction;

/**
 * The words a fact puts to a figure ({@code {value|money}}): compact money ({@code 3.5m}, {@code 1,043.7bn}), integers, decimals, a ratio as
 * a percent ({@code 2.23} is 223%), a value already in percent, a signed percent and a multiple ({@code 17.8×}). Rounding is the correctly
 * rounded value of the double, half to even, as the console's formats were.
 */
public final class FactFormats {

    private FactFormats() {}

    private static final Map<String, DoubleFunction<String>> FORMATS = Map.ofEntries(
            Map.entry("money", FactFormats::compact),
            Map.entry("int", x -> fixed(x, 0, false)),
            Map.entry("num1", x -> fixed(x, 1, false)),
            Map.entry("num2", x -> fixed(x, 2, false)),
            Map.entry("pct", x -> fixed(x * 100, 0, false) + "%"),
            Map.entry("pct1", x -> fixed(x * 100, 1, false) + "%"),
            Map.entry("pct2", x -> fixed(x * 100, 2, false) + "%"),
            Map.entry("pctv", x -> fixed(x, 0, false) + "%"),
            Map.entry("pctv1", x -> fixed(x, 1, false) + "%"),
            Map.entry("pctv2", x -> fixed(x, 2, false) + "%"),
            Map.entry("signpct", x -> fixed(x * 100, 0, true) + "%"),
            Map.entry("times", x -> fixed(x, 1, false) + "×"));

    /** Whether {@code form} is one of the formats. */
    public static boolean known(String form) {
        return FORMATS.containsKey(form);
    }

    /** The format names, sorted. */
    public static java.util.List<String> names() {
        return FORMATS.keySet().stream().sorted().toList();
    }

    /** True for a number that is not a boolean and not NaN. */
    public static boolean isNumber(Object v) {
        return v instanceof Number n && !(v instanceof Boolean) && !(n instanceof Double d && d.isNaN()) && !(n instanceof Float f && f.isNaN());
    }

    /** One value as text: with a format, a number in that format; without one, a decimal as {@code 1,234.50}, anything else as it reads. */
    public static String format(Object value, String form) {
        if (form == null || form.isEmpty() || !isNumber(value)) {
            if (value instanceof Double || value instanceof Float || value instanceof BigDecimal && ((BigDecimal) value).scale() > 0) {
                return fixed(((Number) value).doubleValue(), 2, false);
            }
            return String.valueOf(value);
        }
        return FORMATS.get(form).apply(((Number) value).doubleValue());
    }

    private static String compact(double x) {
        double a = Math.abs(x);
        if (a >= 1e9) {
            return fixed(x / 1e9, 1, false) + "bn";
        }
        if (a >= 1e6) {
            return fixed(x / 1e6, 1, false) + "m";
        }
        if (a >= 1e3) {
            return fixed(x / 1e3, 1, false) + "k";
        }
        return fixed(x, 0, false);
    }

    /** {@code x} to {@code decimals} places with thousands separators; {@code sign}: a plus before a number that is not negative. */
    static String fixed(double x, int decimals, boolean sign) {
        BigDecimal bd = new BigDecimal(x).setScale(decimals, RoundingMode.HALF_EVEN).abs();
        String plain = bd.toPlainString();
        int dot = plain.indexOf('.');
        String whole = dot < 0 ? plain : plain.substring(0, dot);
        StringBuilder g = new StringBuilder();
        for (int i = 0; i < whole.length(); i++) {
            if (i > 0 && (whole.length() - i) % 3 == 0) {
                g.append(',');
            }
            g.append(whole.charAt(i));
        }
        boolean negative = x < 0 || (x == 0 && 1 / x < 0);
        return (negative ? "-" : sign ? "+" : "") + g + (dot < 0 ? "" : plain.substring(dot));
    }

    /** {@code x} rounded to {@code digits} places, half to even on the double's exact value. */
    static double round(double x, int digits) {
        return new BigDecimal(x).setScale(digits, RoundingMode.HALF_EVEN).doubleValue();
    }
}
