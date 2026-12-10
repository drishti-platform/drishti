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
package com.ash.drishtiplatform.framework.server.calc;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The small risk statistics Calc asks the server for (the server computes every risk number; the browser only displays):
 * maximum drawdown, the Sharpe ratio, the Herfindahl-Hirschman index and the two
 * FRTB sensitivities-based aggregation formulas. Pure functions over the request's numbers, refused in words when they are not
 * numbers. Kupiec's test is not here: it moves with the VaR functions to the module's risk engine (one Kupiec, its Backtest).
 */
public final class RiskStats {

    private RiskStats() {
    }

    /** The longest list a statistic takes: one constant (no setting yet). A bucket of FRTB is a few dozen tenors; 10,000 is far past any use. */
    static final int MAX_VECTOR = 10_000;

    private static final String NAMES = "max-drawdown, sharpe, hhi, frtb-bucket-charge, frtb-across-buckets";

    /** Runs one statistic by name over a JSON body of its arguments. */
    public static Map<String, Object> run(String fn, JsonNode a) {
        Map<String, Object> out = new LinkedHashMap<>();
        switch (fn) {
            case "max-drawdown" -> out.putAll(maxDrawdown(vec(a, "values")));
            case "sharpe" -> out.put("value", sharpe(vec(a, "pnl"), periods(a)));
            case "hhi" -> out.put("value", hhi(vec(a, "amounts")));
            case "frtb-bucket-charge" -> {
                double[] ws = vec(a, "ws");
                out.put("value", frtbBucket(ws, correlation(a, "rho", ws.length)));
            }
            case "frtb-across-buckets" -> {
                double[] kb = vec(a, "kb");
                double[] sb = vec(a, "sb");
                if (kb.length != sb.length) {
                    throw bad("'kb' and 'sb' are the same length (one per bucket): " + kb.length + " and " + sb.length);
                }
                out.put("value", frtbAcross(kb, sb, correlation(a, "gamma", kb.length)));
            }
            default -> throw bad("no statistic '" + fn + "': " + NAMES);
        }
        return out;
    }

    private static DrishtiException bad(String words) {
        return new DrishtiException(ErrorCode.BAD_REQUEST, words);
    }

    private static int periods(JsonNode a) {
        JsonNode p = a.path("periods");
        if (p.isMissingNode()) {
            return 252;
        }
        if (!p.isIntegralNumber() || p.asInt() <= 0) {
            throw bad("'periods' is a whole number above 0 (252 for daily returns), not " + p);
        }
        return p.asInt();
    }

    public static Map<String, Object> maxDrawdown(double[] v) {
        if (v.length == 0) {
            throw new DrishtiException(ErrorCode.BAD_REQUEST, "max-drawdown needs a series of values");
        }
        double[] dd = new double[v.length];
        double peak = Double.NEGATIVE_INFINITY;
        int trough = 0;
        for (int i = 0; i < v.length; i++) {
            peak = Math.max(peak, v[i]);
            dd[i] = v[i] - peak;
            if (dd[i] < dd[trough]) {
                trough = i;
            }
        }
        int start = 0;
        for (int i = 1; i <= trough; i++) {
            if (v[i] > v[start]) {
                start = i;
            }
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("drawdown", dd[trough]);
        m.put("peak", start);
        m.put("trough", trough);
        List<Double> series = new ArrayList<>(dd.length);
        for (double d : dd) {
            series.add(d);
        }
        m.put("series", series);
        return m;
    }

    public static double sharpe(double[] x, int periods) {
        if (x.length < 2) {
            return Double.NaN;
        }
        double mean = 0;
        for (double d : x) {
            mean += d;
        }
        mean /= x.length;
        double ss = 0;
        for (double d : x) {
            ss += (d - mean) * (d - mean);
        }
        double s = Math.sqrt(ss / (x.length - 1));
        return s > 0 ? mean / s * Math.sqrt(periods) : Double.NaN;
    }

    public static double hhi(double[] amounts) {
        double sum = 0;
        for (double d : amounts) {
            sum += Math.abs(d);
        }
        if (sum <= 0) {
            return Double.NaN;
        }
        double h = 0;
        for (double d : amounts) {
            double s = Math.abs(d) / sum;
            h += s * s;
        }
        return h;
    }

    /** Correlation between items i and j: one number for every pair (never held as a matrix) or a square matrix. */
    interface Corr {
        double at(int i, int j);
    }

    static double frtbBucket(double[] w, Corr rho) {
        double t = 0;
        for (int i = 0; i < w.length; i++) {
            for (int j = 0; j < w.length; j++) {
                t += (i == j ? 1.0 : rho.at(i, j)) * w[i] * w[j];
            }
        }
        return Math.sqrt(Math.max(0.0, t));
    }

    static double frtbAcross(double[] k, double[] s, Corr g) {
        double total = across(k, s, g);
        if (total < 0) {                                 // the alternative: each S_b capped at +-K_b
            double[] c = new double[s.length];
            for (int i = 0; i < s.length; i++) {
                c[i] = Math.max(-k[i], Math.min(k[i], s[i]));
            }
            total = across(k, c, g);
        }
        return Math.sqrt(Math.max(total, 0.0));
    }

    private static double across(double[] k, double[] s, Corr g) {
        double t = 0;
        for (int i = 0; i < k.length; i++) {
            t += k[i] * k[i];
            for (int j = 0; j < k.length; j++) {
                if (i != j) {
                    t += g.at(i, j) * s[i] * s[j];
                }
            }
        }
        return t;
    }

    private static double number(JsonNode e, String name, int index) {
        if (e == null || !e.isNumber()) {
            throw bad("'" + name + "'" + (index < 0 ? "" : "[" + index + "]") + " is not a number: "
                    + (e == null || e.isMissingNode() ? "missing" : e.toString())
                    + " (a missing value, text or a nested list: send plain numbers, leave gaps out)");
        }
        return e.asDouble();
    }

    private static double[] vec(JsonNode a, String name) {
        JsonNode n = a.path(name);
        if (!n.isArray()) {
            throw bad("'" + name + "' is a list of numbers" + (n.isMissingNode() ? " (it is missing)" : ""));
        }
        if (n.size() > MAX_VECTOR) {
            throw bad("'" + name + "' has " + n.size() + " numbers; a statistic takes at most " + MAX_VECTOR);
        }
        double[] v = new double[n.size()];
        for (int i = 0; i < v.length; i++) {
            v[i] = number(n.get(i), name, i);
        }
        return v;
    }

    /** A correlation given as one number (every pair, no matrix is built) or a square matrix of the given size. */
    private static Corr correlation(JsonNode a, String name, int size) {
        JsonNode n = a.path(name);
        if (n.isNumber()) {
            double r = n.asDouble();
            return (i, j) -> r;
        }
        String shape = "'" + name + "' is a number or a " + size + " x " + size + " matrix of numbers";
        if (!n.isArray() || n.size() != size) {
            throw bad(shape + (n.isMissingNode() ? " (it is missing)" : ""));
        }
        double[][] m = new double[size][size];
        for (int i = 0; i < size; i++) {
            JsonNode row = n.get(i);
            if (!row.isArray() || row.size() != size) {
                throw bad(shape);
            }
            for (int j = 0; j < size; j++) {
                m[i][j] = number(row.get(j), name + "[" + i + "]", j);
            }
        }
        return (i, j) -> m[i][j];
    }
}
