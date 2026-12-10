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
package com.ash.drishtiplatform.framework.server.record;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The canonical text of an answer: JSON with the keys of every object sorted, lists in their order, whole numbers as they are, and every
 * floating figure as {@code {"$d":"<16 hex digits of doubleToLongBits>","v":"<text>"}} (NaN made canonical; {@code -0.0} and {@code 0.0}
 * differ). Two answers are bit-identical exactly when their canonical texts are equal. Keys of {@link #VOLATILE} (timings and the random
 * provenance id) are left out wherever they stand: they are not part of an answer.
 */
public final class Canon {

    /** Keys that hold timings or per-run ids, not figures: dropped at any depth. */
    public static final Set<String> VOLATILE = Set.of("ms", "providerMs", "provenance", "provenanceShared", "millis", "elapsedMs", "tookMs");

    private Canon() {}

    public static String of(Object o) {
        StringBuilder b = new StringBuilder(256);
        write(b, o);
        return b.toString();
    }

    /** The bits of a double as the answer records them. */
    public static long bits(double d) {
        return Double.isNaN(d) ? 0x7ff8000000000000L : Double.doubleToLongBits(d);
    }

    private static void number(StringBuilder b, double d) {
        b.append("{\"$d\":\"").append(String.format("%016x", bits(d))).append("\",\"v\":\"").append(Double.isNaN(d) ? "NaN" : Double.toString(d)).append("\"}");
    }

    @SuppressWarnings("unchecked")
    static void write(StringBuilder b, Object o) {
        switch (o) {
            case null -> b.append("null");
            case Boolean x -> b.append(x);
            case Double x -> number(b, x);
            case Float x -> number(b, x.doubleValue());
            case BigDecimal x -> b.append("{\"$dec\":\"").append(x.stripTrailingZeros().toPlainString()).append("\"}");
            case Long x -> b.append(x.longValue());
            case Integer x -> b.append(x.intValue());
            case Short x -> b.append(x.intValue());
            case Byte x -> b.append(x.intValue());
            case Number x -> b.append("{\"$n\":\"").append(x.getClass().getSimpleName()).append(':').append(x).append("\"}");
            case CharSequence x -> string(b, x.toString());
            case Map<?, ?> m -> {
                TreeMap<String, Object> sorted = new TreeMap<>();
                m.forEach((k, v) -> {
                    if (!VOLATILE.contains(String.valueOf(k))) {
                        sorted.put(String.valueOf(k), v);
                    }
                });
                b.append('{');
                boolean first = true;
                for (Map.Entry<String, Object> e : sorted.entrySet()) {
                    if (!first) {
                        b.append(',');
                    }
                    first = false;
                    string(b, e.getKey());
                    b.append(':');
                    write(b, e.getValue());
                }
                b.append('}');
            }
            case Collection<?> c -> {
                b.append('[');
                boolean first = true;
                for (Object x : c) {
                    if (!first) {
                        b.append(',');
                    }
                    first = false;
                    write(b, x);
                }
                b.append(']');
            }
            case double[] a -> {
                b.append('[');
                for (int i = 0; i < a.length; i++) {
                    if (i > 0) {
                        b.append(',');
                    }
                    number(b, a[i]);
                }
                b.append(']');
            }
            case long[] a -> write(b, java.util.Arrays.stream(a).boxed().toList());
            case int[] a -> write(b, java.util.Arrays.stream(a).boxed().toList());
            case Object[] a -> write(b, List.of(a));
            case byte[] a -> b.append("{\"$sha256\":\"").append(com.ash.drishtiplatform.tools.codec.Hashes.sha256Hex(a)).append("\",\"bytes\":").append(a.length).append('}');
            default -> string(b, String.valueOf(o));
        }
    }

    static void string(StringBuilder b, String s) {
        b.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) {
                        b.append(String.format("\\u%04x", (int) c));
                    } else {
                        b.append(c);
                    }
                }
            }
        }
        b.append('"');
    }
}
