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
package com.ash.drishti.banking.exposure;

import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import com.ash.drishti.banking.compute.ccr.ExposureBook;
import com.ash.drishti.compute.vector.OrdinalSet;
import com.ash.drishti.server.security.Entitlements;
import com.ash.drishti.kernel.api.security.Principal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Who sees what of the exposure engine (EXPOSURE_GUIDE.md section 9). Each role is given, per counterparty, connected group
 * or bank legal entity, one of three levels ({@code drishti.ccr.exposure.access.<role>[CP-ALDERSHOT]}): {@code trades} (the figures,
 * the netting sets and the trades), {@code aggregate} (the figures only: no netting-set row below it, no trade, no trade
 * contribution) or {@code none}. A netting set takes the widest level of its counterparty, its counterparty's group and its legal
 * entity. A role with no entry sees everything at {@code trades} when it may open the exposure paths; a role with entries sees nothing
 * else. A scope is computed over the netting sets the viewer sees; the others are left out and counted. The counterparty kind's
 * {@code NAME} mask shows a counterparty's id in place of its name.
 *
 * <p>On the engine path (i9a, decision D2) the levels are the person's row rules on the paths kind: the engine counts only the rows the viewer
 * may see ({@link #engineRows}, handed to the kernel with each ask); the host hides the netting-set rows and trades of the sets at {@code aggregate} ({@link #setLevels}).
 */
final class ExposureAccess {

    static final int NONE = 0;
    static final int AGGREGATE = 1;
    static final int TRADES = 2;

    /**
     * What one viewer sees on one date.
     *
     * @param level per netting set ordinal: {@link #NONE}, {@link #AGGREGATE} or {@link #TRADES}
     * @param visible the trades of the sets the viewer sees at any level
     * @param detailed the trades of the sets the viewer sees at trades level
     */
    record View(int[] level, OrdinalSet visible, OrdinalSet detailed, boolean full, String signature) {
        boolean seesTrades(OrdinalSet set) {
            return full || detailed.containsAll(set);
        }

        boolean seesSet(int s) {
            return full || level[s] >= AGGREGATE;
        }

        boolean detailsSet(int s) {
            return full || level[s] == TRADES;
        }
    }

    private final ExposureProperties props;
    private final Entitlements entitlements;
    /**
     * The views built, per date, version and role set: bounded by their bytes ({@code drishti.ccr.exposure.view-cache-mb}) and an idle hour,
     * and released with their date ({@link #forget}).
     */
    private final com.github.benmanes.caffeine.cache.Cache<String, View> views;

    ExposureAccess(ExposureProperties props, Entitlements entitlements) {
        this.props = props;
        this.entitlements = entitlements;
        this.views = com.github.benmanes.caffeine.cache.Caffeine.newBuilder().maximumWeight(Math.max(1L, props.viewCacheMb()) << 20)
                .weigher((String k, View v) -> weight(v)).expireAfterAccess(java.time.Duration.ofHours(1)).recordStats().build();
    }

    private static int weight(View v) {
        long b = 64L + (long) v.level().length * 4 + (long) v.visible().words().length * 8 + (long) v.detailed().words().length * 8;
        return (int) Math.min(Integer.MAX_VALUE, b);
    }

    /** Releases the views of a date (every version); null releases them all. */
    void forget(java.time.LocalDate date) {
        if (date == null) {
            views.invalidateAll();
        } else {
            views.asMap().keySet().removeIf(k -> k.startsWith(date + "@"));
        }
    }

    /** The views cache, for Admin, Caches. */
    com.github.benmanes.caffeine.cache.Cache<String, View> cache() {
        return views;
    }

    /** Refuses a caller who may not open the paths, as {@link #view} does (the engine path's reference-only reads, R2). */
    void requireOpen(Principal p) {
        if (p != null && !entitlements.mayOpen(p, props.kinds().paths())) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "your role may not see exposure (the kind " + props.kinds().paths() + ")");
        }
    }

    /** The viewer's view of the date (refused when the caller may not open the paths); the server itself ({@code p} null) sees all. */
    View view(Principal p, ExposureDate d) {
        if (p == null) {
            return views.get(d.date() + "@" + d.version() + "|server", s -> build(Map.of(), d, s));
        }
        if (!entitlements.mayOpen(p, props.kinds().paths())) {
            throw new DrishtiException(ErrorCode.FORBIDDEN, "your role may not see exposure (the kind " + props.kinds().paths() + ")");
        }
        Map<String, String> levels = levels(p);
        String sig = d.date() + "@" + d.version() + "|" + new java.util.TreeMap<>(levels);
        return views.get(sig, s -> build(levels, d, s));
    }

    /** The levels the caller's roles give (a later role widens); empty: no restriction. */
    Map<String, String> levels(Principal p) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String role : p.roles() == null ? List.<String>of() : p.roles()) {
            Map<String, String> m = props.access().get(role);
            if (m == null) {
                continue;
            }
            m.forEach((key, level) -> {
                String l = level.trim().toLowerCase(Locale.ROOT);
                String now = out.get(key);
                if (now == null || rank(l) > rank(now)) {
                    out.put(key, l);
                }
            });
        }
        return out;
    }

    private static int rank(String level) {
        return switch (level) {
            case "trades", "positions" -> TRADES;
            case "aggregate" -> AGGREGATE;
            default -> NONE;
        };
    }

    private static int levelOf(Map<String, String> levels, Map<String, String> groupOf, String set, String counterparty, String legalEntity) {
        int l = NONE;
        for (String key : new String[] {set, counterparty, groupOf.get(counterparty), legalEntity}) {
            if (key != null && levels.containsKey(key)) {
                l = Math.max(l, rank(levels.get(key)));
            }
        }
        return l;
    }

    /**
     * The level of each netting set of the date the viewer's roles give, by set id, from the date's reference alone (no book, no paths: the engine
     * path never opens the date in-tree). Empty when the viewer has no levels (every set at {@code trades}).
     */
    Map<String, Integer> setLevels(Principal p, ExposureDate d) {
        Map<String, String> levels = p == null ? Map.of() : levels(p);
        Map<String, Integer> out = new LinkedHashMap<>();
        if (levels.isEmpty()) {
            return out;
        }
        Map<String, String> groupOf = new java.util.HashMap<>();
        d.groups().forEach((g, ms) -> ms.forEach(c -> groupOf.putIfAbsent(c, g)));
        d.known().forEach((id, k) -> out.put(id, levelOf(levels, groupOf, id, k.counterparty(), k.legalEntity())));
        return out;
    }

    /** The rules of {@link #engineRows}, per date, version and levels: bounded, idle an hour. */
    private final com.github.benmanes.caffeine.cache.Cache<String, String> rules = com.github.benmanes.caffeine.cache.Caffeine.newBuilder()
            .maximumSize(512).expireAfterAccess(java.time.Duration.ofHours(1)).build();

    /**
     * Decision D2 (i9a): a role's exposure access levels are the person's row rule on the paths kind, supplied by this module to the kernel
     * with each engine ask ({@code Engines.ask(..., rowRules)}): the kernel combines it with the role's own {@code rows:} (both must pass), the
     * engine counts only the rows the viewer may see, and another set of visible rows is another session's answers, as for VaR. The rule
     * passes the rows of every netting set the levels show (aggregate or trades) and no other; the sets are the date's reference's
     * ({@link #setLevels}), so nothing of the paths is read to build it. Empty when the viewer has no levels (they see every set).
     */
    Map<String, String> engineRows(Principal p, ExposureDate d) {
        Map<String, Integer> lv = setLevels(p, d);
        if (lv.isEmpty()) {
            return Map.of();
        }
        String key = d.date() + "@" + d.version() + "|" + new java.util.TreeMap<>(levels(p));
        return Map.of(props.kinds().paths(), rules.get(key, k -> rule(lv)));
    }

    /** The row rule that passes the rows of the netting sets at {@code aggregate} or {@code trades} and no other. */
    static String rule(Map<String, Integer> lv) {
        java.util.StringJoiner in = new java.util.StringJoiner(", ", "NETTING_SET in (", ")");
        boolean any = false;
        for (Map.Entry<String, Integer> e : lv.entrySet()) {
            if (e.getValue() >= AGGREGATE) {
                String id = e.getKey();
                if (id.indexOf('\'') >= 0 || id.indexOf('"') >= 0 || id.indexOf('\\') >= 0) {
                    throw new DrishtiException(ErrorCode.EXPOSURE_BAD_PARAMETER, "the netting set id " + id
                            + " holds a quote or a backslash: the access levels cannot be handed to the engine as a row rule");
                }
                in.add("'" + id + "'");
                any = true;
            }
        }
        return any ? in.toString() : "NETTING_SET in ('<no netting set>')";      // no set shown: a rule no row passes
    }

    private static View build(Map<String, String> levels, ExposureDate d, String sig) {
        ExposureBook b = d.book();
        int n = b.trades().size();
        if (levels.isEmpty()) {
            OrdinalSet all = OrdinalSet.range(0, n);
            int[] lv = new int[b.sets().size()];
            java.util.Arrays.fill(lv, TRADES);
            return new View(lv, all, all, true, "all|" + sig);
        }
        Map<String, String> groupOf = new java.util.HashMap<>();
        d.groups().forEach((g, ms) -> ms.forEach(c -> groupOf.putIfAbsent(c, g)));
        int[] lv = new int[b.sets().size()];
        OrdinalSet.Builder vis = new OrdinalSet.Builder();
        OrdinalSet.Builder det = new OrdinalSet.Builder();
        for (int s = 0; s < lv.length; s++) {
            ExposureBook.SetInfo set = b.set(s);
            int l = levelOf(levels, groupOf, set.id(), set.counterparty(), set.legalEntity());
            lv[s] = l;
            if (l >= AGGREGATE) {
                vis.addRange(set.from(), set.to());
            }
            if (l == TRADES) {
                det.addRange(set.from(), set.to());
            }
        }
        return new View(lv, vis.build(), det.build(), false, sig);
    }

    boolean masked(Principal p, String field) {
        return p != null && entitlements.masked(p, field);
    }

    /** True when the caller sees everything at trades level (the official records are theirs to read). */
    boolean seesAll(Principal p) {
        return p == null || levels(p).isEmpty() && entitlements.mayOpen(p, props.kinds().paths());
    }
}
