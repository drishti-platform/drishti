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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * The ONE table of the old tiered-memory settings the hot memory replaces (Fable ruling 4): each old key and environment name, whether it still
 * MAPs to a {@code drishti.hot.*} key or is IGNOREd (logged with its replacement), and the release that removes it. Nothing else names an old key.
 * {@link #apply} wraps the settings resolver so {@link HotConfig#from} sees the new keys only: a new key beats an old one (logged); two old keys
 * into one: {@code max-disk-gb} is the sum of the positive values, {@code keep-on-shutdown} is true if either is true. A {@code 0} on an old
 * disk key means "not set" (the 50 GB default, logged); {@code 0} on the new key is "no byte cap".
 * The retired set ({@code ProductionProfile.RETIRED_NAMES}) and this set are disjoint (guard test); each row is a CONFIGURATION.md row
 * ({@link #markdownRows}).
 */
public final class HotKeyAliases {

    /** What the alias does. */
    public enum Kind { MAP, IGNORE }

    /** One old setting. {@code newKey} is the replacement (for IGNORE, the key that now covers the job). */
    public record Alias(String oldKey, String oldEnv, Kind kind, String newKey, String removedIn, String note) {
    }

    public static final String REMOVED_IN = "i14";
    public static final String MAX_GB = HotConfig.PREFIX + "disk.max-gb";
    public static final String KEEP = HotConfig.PREFIX + "keep-on-shutdown";
    public static final String DIR = HotConfig.PREFIX + "dir";
    public static final String WINDOW = HotConfig.PREFIX + "window-dates";

    public static final List<Alias> ALL = List.of(
            new Alias("drishti.var.tier.max-disk-gb", "DRISHTI_VAR_MAX_DISK_GB", Kind.MAP, MAX_GB, REMOVED_IN, "summed with the exposure key when both are positive"),
            new Alias("drishti.ccr.exposure.max-disk-gb", "DRISHTI_EXPOSURE_MAX_DISK_GB", Kind.MAP, MAX_GB, REMOVED_IN, "summed with the VaR key when both are positive"),
            new Alias("drishti.var.tier.keep-on-shutdown", "DRISHTI_VAR_KEEP_HOT_FILES", Kind.MAP, KEEP, REMOVED_IN, "true if either old key is true"),
            new Alias("drishti.ccr.exposure.keep-on-shutdown", "DRISHTI_EXPOSURE_KEEP_HOT_FILES", Kind.MAP, KEEP, REMOVED_IN, "true if either old key is true"),
            new Alias("drishti.var.tier.disk-dates", null, Kind.IGNORE, HotConfig.PREFIX + "window-dates", REMOVED_IN, "the disk is bounded by bytes, not by a count of dates"),
            new Alias("drishti.ccr.exposure.disk-dates", null, Kind.IGNORE, HotConfig.PREFIX + "window-dates", REMOVED_IN, "the disk is bounded by bytes, not by a count of dates"),
            new Alias("drishti.module.banking.var.hot-dates", null, Kind.MAP, WINDOW, REMOVED_IN, "the larger of the VaR and exposure values, raised to resident-dates if lower"),
            new Alias("drishti.ccr.exposure.hot-dates", "DRISHTI_EXPOSURE_HOT_DATES", Kind.MAP, WINDOW, REMOVED_IN, "the larger of the VaR and exposure values, raised to resident-dates if lower"),
            new Alias("drishti.var.tier.close-grace-seconds", null, Kind.IGNORE, HotConfig.PREFIX + "cleanup.grace", REMOVED_IN, "a leased file stays mapped until its last reader is done"),
            new Alias("drishti.ccr.exposure.close-grace-seconds", null, Kind.IGNORE, HotConfig.PREFIX + "cleanup.grace", REMOVED_IN, "a leased file stays mapped until its last reader is done"),
            new Alias("drishti.ccr.exposure.version-check", "DRISHTI_EXPOSURE_VERSION_CHECK", Kind.IGNORE, HotConfig.PREFIX + "freshness.interval", REMOVED_IN, "day stamps are compared by the hot memory"),
            new Alias("drishti.var.tier.dir", "DRISHTI_VAR_HOT_DIR", Kind.IGNORE, DIR, REMOVED_IN, "one hot folder for every module; old folders are removed by default only"),
            new Alias("drishti.ccr.exposure.hot-folder", "DRISHTI_EXPOSURE_HOT_DIR", Kind.IGNORE, DIR, REMOVED_IN, "one hot folder for every module; old folders are removed by default only"));

    private HotKeyAliases() {
    }

    /** The resolver {@link HotConfig#from} reads: the given one, with the mapped old keys answered under their new keys. */
    public static Function<String, String> apply(Function<String, String> get, Consumer<String> log) {
        String maxGb = maxGb(get, log);
        String keep = keep(get, log);
        String window = window(get, log);
        for (Alias a : ALL) {
            if (a.kind() == Kind.IGNORE && set(get, a.oldKey(), a.oldEnv()) != null) {
                log.accept(a.oldKey() + " is no longer read (removed in " + a.removedIn() + "): " + a.note() + "; use " + a.newKey());
            }
        }
        return k -> {
            String direct = get.apply(k);
            if (k.equals(MAX_GB) && (direct == null || direct.isBlank())) {
                return maxGb;
            }
            if (k.equals(WINDOW) && (direct == null || direct.isBlank())) {
                return window;
            }
            if (k.equals(KEEP) && (direct == null || direct.isBlank())) {
                return keep;
            }
            return direct;
        };
    }

    private static String maxGb(Function<String, String> get, Consumer<String> log) {
        List<Alias> old = mapped(MAX_GB);
        String now = get.apply(MAX_GB);
        double sum = 0;
        boolean any = false;
        for (Alias a : old) {
            String v = set(get, a.oldKey(), a.oldEnv());
            if (v == null) {
                continue;
            }
            any = true;
            double d = Double.parseDouble(v);
            if (d > 0) {
                sum += d;
            } else {
                log.accept(a.oldKey() + "=" + v + " means \"not set\" now: the default (50 GB) applies unless " + MAX_GB + " says otherwise (0 there is no byte cap)");
            }
        }
        if (now != null && !now.isBlank()) {
            if (any) {
                log.accept(MAX_GB + " wins over the old disk keys (removed in " + REMOVED_IN + ")");
            }
            return null;
        }
        if (sum > 0) {
            log.accept("old max-disk-gb keys map to " + MAX_GB + "=" + sum + " (removed in " + REMOVED_IN + "): set " + MAX_GB + " instead");
            return Double.toString(sum);
        }
        return null;
    }

    private static String window(Function<String, String> get, Consumer<String> log) {
        String now = get.apply(WINDOW);
        int max = 0;
        boolean any = false;
        for (Alias a : mapped(WINDOW)) {
            String v = set(get, a.oldKey(), a.oldEnv());
            if (v != null) {
                any = true;
                max = Math.max(max, Integer.parseInt(v));
            }
        }
        if (now != null && !now.isBlank()) {
            if (any) {
                log.accept(WINDOW + " wins over the old hot-dates keys (removed in " + REMOVED_IN + ")");
            }
            return null;
        }
        if (!any || max <= 0) {
            return null;
        }
        String r = get.apply(HotConfig.PREFIX + "resident-dates");
        int resident = r == null || r.isBlank() ? 5 : Integer.parseInt(r.trim());
        int w = Math.max(max, resident);
        log.accept("old hot-dates keys map to " + WINDOW + "=" + w + " (removed in " + REMOVED_IN + "): set " + WINDOW + " instead");
        return Integer.toString(w);
    }

    private static String keep(Function<String, String> get, Consumer<String> log) {
        String now = get.apply(KEEP);
        boolean any = false;
        boolean yes = false;
        for (Alias a : mapped(KEEP)) {
            String v = set(get, a.oldKey(), a.oldEnv());
            if (v != null) {
                any = true;
                yes |= Boolean.parseBoolean(v);
            }
        }
        if (now != null && !now.isBlank()) {
            if (any) {
                log.accept(KEEP + " wins over the old keep-on-shutdown keys (removed in " + REMOVED_IN + ")");
            }
            return null;
        }
        if (any) {
            log.accept("old keep-on-shutdown keys map to " + KEEP + "=" + yes + " (removed in " + REMOVED_IN + "): set " + KEEP + " instead");
            return Boolean.toString(yes);
        }
        return null;
    }

    private static List<Alias> mapped(String newKey) {
        List<Alias> out = new ArrayList<>();
        for (Alias a : ALL) {
            if (a.kind() == Kind.MAP && a.newKey().equals(newKey)) {
                out.add(a);
            }
        }
        return out;
    }

    private static String set(Function<String, String> get, String key, String env) {
        String v = get.apply(key);
        if ((v == null || v.isBlank()) && env != null) {
            v = get.apply(env);
        }
        return v == null || v.isBlank() ? null : v.trim();
    }

    /** One CONFIGURATION.md table row per alias: old key, environment variable, what happens, the new key, the release that removes it. */
    public static List<String> markdownRows() {
        List<String> rows = new ArrayList<>();
        for (Alias a : ALL) {
            rows.add("| `" + a.oldKey() + "` | " + (a.oldEnv() == null ? "" : "`" + a.oldEnv() + "`") + " | " + (a.kind() == Kind.MAP ? "mapped" : "ignored (logged)")
                    + " | `" + a.newKey() + "` | " + a.removedIn() + " | " + a.note() + " |");
        }
        return rows;
    }
}
