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
package com.ash.drishti.kernel.api.home;

import java.util.List;
import java.util.Locale;

/**
 * How a Home writes a figure the server computed, so the console only draws (ROLE_HOME_SUTRAS.md 6): a value in its format, a change with its
 * sign, a share of a limit, a series as the text a sparkline cell draws ("1.2 1.4 1.3", oldest first), and the tone of a share used. One home
 * for these rules: the KPI strip, the use tables and the changes all write through here.
 */
public final class HomeFigures {

    /** Use of a limit at or above this is {@code bad}, at or above {@link #USE_WARN} {@code warn}, below it {@code ok}. */
    public static final double USE_BAD = 0.95;
    public static final double USE_WARN = 0.8;

    /** The most points a sparkline column carries. */
    public static final int SPARK_POINTS = 30;

    private HomeFigures() {}

    /** A use-bar's tone: none when there is no limit. */
    public static String tone(Double use) {
        return use == null ? null : use >= USE_BAD ? "bad" : use >= USE_WARN ? "warn" : "ok";
    }

    /** {@code v} in a format of the measures file: {@code compact} (12.6m), {@code pct0}/{@code pct1} (a share), {@code amount0}, {@code amount2}. */
    public static String text(Double v, String fmt) {
        if (v == null || v.isNaN() || v.isInfinite()) {
            return "";
        }
        String f = fmt == null ? "compact" : fmt;
        return switch (f) {
            case "pct0" -> String.format(Locale.ROOT, "%.0f%%", v * 100);
            case "pct1" -> String.format(Locale.ROOT, "%.1f%%", v * 100);
            case "amount0", "count" -> grouped(Math.round(v));
            case "amount2" -> String.format(Locale.ROOT, "%,.2f", v).replace('-', '−');
            default -> compact(v);
        };
    }

    /** A change in the figure's format, signed ({@code +6.2m}, {@code −0.9m}); a share's change is in points ({@code +5pp}). */
    public static String delta(Double d, String fmt) {
        if (d == null || d.isNaN() || d.isInfinite()) {
            return "";
        }
        if (fmt != null && fmt.startsWith("pct")) {
            long pp = Math.round(d * 100);
            return (pp > 0 ? "+" : pp < 0 ? "−" : "") + Math.abs(pp) + "pp";
        }
        String t = text(Math.abs(d), fmt);
        return (d > 0 ? "+" : d < 0 ? "−" : "") + t;
    }

    /** The tone of a change: {@code pos} up, {@code neg} down, none when flat. */
    public static String signTone(Double d) {
        return d == null || d == 0 || d.isNaN() ? "muted" : d > 0 ? "pos" : "neg";
    }

    /** 12.6m, 1.84bn, 412k, 3: one decimal from a thousand up. */
    public static String compact(double v) {
        double a = Math.abs(v);
        String sign = v < 0 ? "−" : "";
        if (a >= 1e9) {
            return sign + String.format(Locale.ROOT, "%.2fbn", a / 1e9);
        }
        if (a >= 1e6) {
            return sign + String.format(Locale.ROOT, "%.1fm", a / 1e6);
        }
        if (a >= 1e3) {
            return sign + String.format(Locale.ROOT, "%.0fk", a / 1e3);
        }
        return sign + (a == Math.rint(a) ? String.valueOf((long) a) : String.format(Locale.ROOT, "%.2f", a));
    }

    private static String grouped(long n) {
        return String.format(Locale.ROOT, "%,d", Math.abs(n)).transform(s -> (n < 0 ? "−" : "") + s);
    }

    /** A series as a sparkline cell's text: at most {@link #SPARK_POINTS} newest points, oldest first, four significant digits; "" under two points. */
    public static String spark(List<Double> series) {
        List<Double> s = series.stream().filter(x -> x != null && !x.isNaN() && !x.isInfinite()).toList();
        if (s.size() < 2) {
            return "";
        }
        List<Double> tail = s.size() > SPARK_POINTS ? s.subList(s.size() - SPARK_POINTS, s.size()) : s;
        StringBuilder out = new StringBuilder();
        for (Double x : tail) {
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(String.format(Locale.ROOT, "%.4g", x));
        }
        return out.toString();
    }

    /** A share used as a bullet cell's text: {@code "0.94 bad"}; "" without a share. */
    public static String bullet(Double use) {
        return use == null ? "" : String.format(Locale.ROOT, "%.3f", use) + (tone(use) == null ? "" : " " + tone(use));
    }

    /** A signed change as a toned cell's text: {@code "+6.2m pos"}; "" without a change. */
    public static String toned(Double d, String fmt) {
        String t = delta(d, fmt);
        return t.isEmpty() ? "" : t + " " + signTone(d);
    }

    /** An age in words: 20m, 4h, 3d. */
    public static String age(java.time.Duration d) {
        if (d == null || d.isNegative()) {
            return "";
        }
        long m = d.toMinutes();
        return m < 60 ? m + "m" : m < 48 * 60 ? (m / 60) + "h" : (m / 1440) + "d";
    }
}
