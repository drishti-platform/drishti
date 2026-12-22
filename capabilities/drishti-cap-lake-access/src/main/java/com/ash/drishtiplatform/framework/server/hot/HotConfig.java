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
package com.ash.drishtiplatform.framework.server.hot;

import java.nio.file.Path;
import java.time.Duration;
import java.util.function.Function;

/**
 * The hot-memory settings (docs/admin/CONFIGURATION.md, {@code drishti.hot.*}). Read through the server one settings resolver (the
 * Spring environment: command line, then environment variable, then settings file, then the default here), so precedence is its, not ours.
 * The keys with their defaults: {@code drishti.hot.enabled} true, {@code drishti.hot.dir} ({@code hot/<node>} under the data folder),
 * {@code drishti.hot.resident-dates} 5, {@code drishti.hot.window-dates} 15,
 * {@code drishti.hot.cleanup.grace} 1d, {@code drishti.hot.cleanup.interval} 1h, {@code drishti.hot.freshness.interval} 15m,
 * {@code drishti.hot.disk.max-gb} 50, {@code drishti.hot.disk.min-free-pct} 10, {@code drishti.hot.strict-scopes} false,
 * {@code drishti.hot.warmup.retry-after} 1h (a date whose build failed is not built ahead again before it; a request or an administrator still may),
 * {@code drishti.hot.warmup.cluster-settle} 10s (on a Drishti*net member: how long its member list stays the same before the warm-up builds,
 * at start and after a member joins or leaves; 0 builds at once).
 */
public record HotConfig(boolean enabled, Path dir, int residentDates, int windowDates, String residentMode, long residentMaxMb,
        Duration retouch, double diskMaxGb, int diskMinFreePct, Duration cleanupGrace, Duration cleanupInterval, String warmupAt,
        String warmupZone, boolean warmupAfterLoad, int warmupThreads, Duration freshnessInterval, boolean strictScopes, Duration retryAfter,
        Duration clusterSettle) {

    public static final String PREFIX = "drishti.hot.";

    public HotConfig {
        if (residentDates < 0 || windowDates < residentDates) {
            throw new IllegalArgumentException("drishti.hot.window-dates (" + windowDates + ") must be at least drishti.hot.resident-dates ("
                    + residentDates + ")");
        }
        if (!java.util.List.of("auto", "lock", "touch", "off").contains(residentMode)) {
            throw new IllegalArgumentException("drishti.hot.resident.mode is auto, lock, touch or off, not " + residentMode);
        }
    }

    /** The folder of a node under the data folder: {@code hot/<node>}, so nodes that share a data folder never share hot files. */
    static Path nodeFolder(Path dataHome, String node) {
        String name = node.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9._-]+", "-").replaceAll("^[.-]+", "");
        return dataHome.resolve("hot").resolve(name.isEmpty() ? "node" : name);
    }

    /** @param get the settings resolver (null for a key that is not set); {@code defaultDir} is the folder when {@code drishti.hot.dir} is not set */
    public static HotConfig from(Function<String, String> get, Path defaultDir) {
        long ramMb = com.ash.drishtiplatform.framework.common.support.KernelMemory.machineBytes() / (1 << 20);   // resident pages are mapped files: the machine's memory, not the heap
        return new HotConfig(
                bool(get, "enabled", true),
                Path.of(str(get, "dir", defaultDir.toString())),
                (int) num(get, "resident-dates", 5), (int) num(get, "window-dates", 15),
                str(get, "resident.mode", "auto").toLowerCase(java.util.Locale.ROOT),
                num(get, "resident.max-mb", Math.max(256, ramMb / 4)),
                duration(str(get, "resident.retouch", "60s")),
                Double.parseDouble(str(get, "disk.max-gb", "50")), (int) num(get, "disk.min-free-pct", 10),
                duration(str(get, "cleanup.grace", "1d")), duration(str(get, "cleanup.interval", "1h")),
                time(get, "warmup.at", "06:00"), str(get, "warmup.zone", ""), bool(get, "warmup.after-load", true),
                (int) num(get, "warmup.threads", 2), duration(str(get, "freshness.interval", "15m")),
                bool(get, "strict-scopes", false), duration(str(get, "warmup.retry-after", "1h")),
                duration(str(get, "warmup.cluster-settle", "10s")));
    }

    /**
     * One target's own settings, {@code drishti.hot.target.<name>.enabled}, {@code .resident-dates} and {@code .window-dates}: each wins over what its
     * module declares, which wins over the node's. Empty when not set.
     */
    public record TargetSettings(java.util.Optional<Boolean> enabled, java.util.OptionalInt residentDates, java.util.OptionalInt windowDates) {

        public static TargetSettings of(Function<String, String> get, String target) {
            String own = PREFIX + "target." + target + ".";
            String on = get.apply(own + "enabled");
            return new TargetSettings(on == null || on.isBlank() ? java.util.Optional.empty() : java.util.Optional.of(Boolean.parseBoolean(on.trim())),
                    count(get, own + "resident-dates"), count(get, own + "window-dates"));
        }

        private static java.util.OptionalInt count(Function<String, String> get, String key) {
            String v = get.apply(key);
            if (v == null || v.isBlank()) {
                return java.util.OptionalInt.empty();
            }
            try {
                int n = Integer.parseInt(v.trim());
                if (n >= 0) {
                    return java.util.OptionalInt.of(n);
                }
            } catch (NumberFormatException e) {
                // said below
            }
            throw new IllegalArgumentException(key + " is a number of dates, 0 or more, not " + v);
        }
    }

    /** A time that may be set empty: no time, not the default. */
    private static String time(Function<String, String> get, String key, String dflt) {
        String v = get.apply(PREFIX + key);
        return v == null ? dflt : v.trim();
    }

    private static String str(Function<String, String> get, String key, String dflt) {
        String v = get.apply(PREFIX + key);
        return v == null || v.isBlank() ? dflt : v.trim();
    }

    private static long num(Function<String, String> get, String key, long dflt) {
        return Long.parseLong(str(get, key, Long.toString(dflt)));
    }

    private static boolean bool(Function<String, String> get, String key, boolean dflt) {
        return Boolean.parseBoolean(str(get, key, Boolean.toString(dflt)));
    }

    /** {@code 90s}, {@code 15m}, {@code 1h}, {@code 1d}; a bare number is seconds; {@code 0} is zero. */
    public static Duration duration(String s) {
        String t = s.trim().toLowerCase(java.util.Locale.ROOT);
        char u = t.charAt(t.length() - 1);
        if (Character.isDigit(u)) {
            return Duration.ofSeconds(Long.parseLong(t));
        }
        long n = Long.parseLong(t.substring(0, t.length() - 1));
        return switch (u) {
            case 's' -> Duration.ofSeconds(n);
            case 'm' -> Duration.ofMinutes(n);
            case 'h' -> Duration.ofHours(n);
            case 'd' -> Duration.ofDays(n);
            default -> throw new IllegalArgumentException("a duration is 90s, 15m, 1h or 1d: " + s);
        };
    }
}
