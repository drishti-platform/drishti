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
package com.ash.drishtiplatform.framework.common.support;

import java.time.Duration;
import java.util.Locale;

/** The one reader of the durations and sizes that settings and manifests write ({@code 250ms}, {@code 30s}, {@code 5m}; {@code 512MB}, {@code 4GB}). */
public final class Units {

    private Units() {
    }

    /** {@code 250ms}, {@code 30s}, {@code 5m}, {@code 1h} or {@code 2d}; {@code what} names the key in the refusal. */
    public static Duration duration(String s, String what) {
        String t = s.trim().toLowerCase(Locale.ROOT);
        try {
            if (t.endsWith("ms")) {
                return Duration.ofMillis(Long.parseLong(t.substring(0, t.length() - 2).trim()));
            }
            long n = Long.parseLong(t.substring(0, t.length() - 1).trim());
            return switch (t.charAt(t.length() - 1)) {
                case 's' -> Duration.ofSeconds(n);
                case 'm' -> Duration.ofMinutes(n);
                case 'h' -> Duration.ofHours(n);
                case 'd' -> Duration.ofDays(n);
                default -> throw new NumberFormatException();
            };
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(what + " is a duration such as 250ms, 30s, 5m or 1h, not '" + s + "'");
        }
    }

    /** {@code 512MB}, {@code 4GB} (B, KB, MB, GB, TB, binary multiples), or a plain number of bytes. */
    public static long bytes(String s, String what) {
        String t = s.trim().toUpperCase(Locale.ROOT).replace(" ", "");
        long unit = 1;
        String n = t;
        for (String[] u : new String[][] {{"TB", "1099511627776"}, {"GB", "1073741824"}, {"MB", "1048576"}, {"KB", "1024"}, {"B", "1"}}) {
            if (t.endsWith(u[0])) {
                unit = Long.parseLong(u[1]);
                n = t.substring(0, t.length() - u[0].length());
                break;
            }
        }
        try {
            return Math.round(Double.parseDouble(n) * unit);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(what + " is a size such as 512MB or 4GB, not '" + s + "'");
        }
    }
}
