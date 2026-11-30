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
package com.ash.drishti.banking.var;

import com.ash.drishti.server.caches.CacheReport;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The VaR engine's caches as Admin, Caches shows them (2.9.7, O1, O2): the answers, the open dates (their skeleton on the heap, their rows
 * mapped), the hot files on disk, the viewers' views and the shard books; each purged whole or for one business date.
 */
@org.springframework.core.annotation.Order(1)
public final class VarCaches implements com.ash.drishti.server.caches.CacheGroup, CacheReport.Owner {

    static final String ANSWERS = "var.answers";
    static final String DATES = "var.dates";
    static final String HOT = "var.hot-files";
    static final String VIEWS = "var.views";
    static final String NAMES = "var.names";
    static final String SHARDS = "var.shard-books";
    static final String STANDALONES = "var.standalones";
    static final String REFUSALS = "var.refusals";

    private final VarService svc;

    public VarCaches(VarService svc) {
        this.svc = svc;
        // the dates open here are never dropped from the connectors' id-map folders by their TTL (2.9.7); held weakly, no cycle
        com.ash.drishti.api.DatesInUse.register(svc, VarService::openDates);
    }

    /**
     * Joins the answers and the views to the one cache budget (D3): the answers to {@code engine.answers}, the views to {@code small}. On
     * {@code var.route} engine the in-tree answers stay out of the pool (i9a heap A3: nobody fills them there, and a member that holds
     * nothing took an even part of the pool from the host's answer cache); they keep their own limit.
     */
    @Override
    public void join(com.ash.drishti.server.caches.MemoryBudget b) {
        if (svc.engineRouteNow()) {
            b.leave("var.answers");
        } else {
            b.join("engine.answers", com.ash.drishti.server.caches.MemoryBudget.of("var.answers", svc.answers(), VarService.ANSWERS_BYTES));
        }
        b.join("small", com.ash.drishti.server.caches.MemoryBudget.of("var.views", svc.access().cache(), (long) svc.props().viewCacheMb() << 20));
        b.join("small", com.ash.drishti.server.caches.MemoryBudget.of(NAMES, svc.loader().namesCache(), VarLoader.NAMES_BYTES));
        b.join("small", com.ash.drishti.server.caches.MemoryBudget.of(STANDALONES, svc.partTotals().cache(), VarPartTotals.OWN_LIMIT));
    }

    @Override
    public List<CacheReport> reports() {
        List<CacheReport> out = new ArrayList<>();
        if (!svc.running()) {
            return out;
        }
        out.add(CacheReport.of(ANSWERS, "var", "VaR answers per date, version, view and scope", "heap", svc.answers(),
                svc.answers().policy().eviction().map(e -> e.getMaximum()).orElse(VarService.ANSWERS_BYTES), null, null, "data-version", true));
        List<Map<String, Object>> loaded = svc.loaded();
        long heap = 0;
        long mapped = 0;
        for (Map<String, Object> m : loaded) {
            long vec = num(m.get("vectorBytes"));
            mapped += "heap".equals(m.get("tier")) ? 0 : vec;
        }
        heap = svc.openHeapBytesUsed();                                 // every open book's heap, measured (VAR_GUIDE.md section 27.1)
        out.add(new CacheReport(DATES, "var", "Open business dates: every book's heap (base, currencies, stress, intraday), the rows mapped",
                "heap", null, heap, svc.props().openHeapBytes(), (long) svc.openDates().size(), (long) svc.props().hotDates(), null, null, null,
                null, "least recently used (drishti.module.banking.var.hot-dates; the byte safety net drishti.var.open-heap-mb)", true,
                Map.of("mappedBytes", mapped, "protected", svc.protectedDates(null).stream().map(Object::toString).sorted().toList())));
        out.add(new CacheReport(REFUSALS, "var", "Dates refused for room (capacity, disk), answered at once with Retry-After until room is freed",
                "heap", null, (long) svc.room().size() * 512, null, (long) svc.room().size(), null, (long) svc.props().refusalTtlSeconds(), null,
                null, null, "drishti.var.refusal-ttl-seconds, room freed, a new version", true, Map.of()));
        VarTier tier = svc.loader().tier();
        Map<String, Object> t = tier.describe();
        out.add(new CacheReport(HOT, "var", "VaR hot files (dates, listed currencies, shard books)", "disk", tier.root().toString(), tier.diskBytes(),
                tier.maxDiskBytes(), num(t.get("files")), (long) tier.settings().diskDates(), null, null, null, null, "data-version (inputs digest)",
                true, Map.of("open", t.get("open"), "built", t.get("built"), "reopened", t.get("reopened"), "pinned", svc.pins().all().size())));
        out.add(CacheReport.of(VIEWS, "var", "Viewers' views per date, version, currency and role set", "heap", svc.access().cache(),
                (long) svc.props().viewCacheMb() << 20, null, 3600L, "data-version", true));
        out.add(CacheReport.of(NAMES, "var", "Node display names per date, hierarchies and reference-data version (the engine path's labels)",
                "heap", svc.loader().namesCache(), VarLoader.NAMES_BYTES, null, null, "data-version (the naming kinds' versions)", true));
        out.add(CacheReport.of(STANDALONES, "var", "Each open book's whole positions' standalone VaRs, per lens (the totals over every part)",
                "heap", svc.partTotals().cache(), VarPartTotals.OWN_LIMIT, null, 3600L, "the book (released with it)", true));
        VarShards sh = svc.shards();
        if (sh != null && sh.on()) {
            List<VarShardBooks.Key> keys = sh.books().keys();
            out.add(new CacheReport(SHARDS, "var", "Shard books held by this member", "mapped", tier.root().toString(), null, null,
                    (long) keys.size(), null, null, null, null, null, "data-version (shard digest)", true, Map.of()));
        }
        return out;
    }

    @Override
    public List<String> purge(String name, LocalDate date) {
        List<String> done = new ArrayList<>();
        boolean all = "all".equals(name) || "var".equals(name);
        if (all || ANSWERS.equals(name)) {
            if (date == null) {
                svc.answers().invalidateAll();
            } else {
                svc.answers().asMap().keySet().removeIf(k -> k.startsWith(date + "|"));
            }
            done.add(ANSWERS);
        }
        if (all || VIEWS.equals(name) || NAMES.equals(name)) {
            svc.access().forget(date);
            if (date == null) {
                svc.loader().namesCache().invalidateAll();
            } else {
                svc.loader().namesCache().asMap().keySet().removeIf(k -> k.startsWith(date + "|"));
            }
            done.add(NAMES);
            done.add(VIEWS);
        }
        if (all || REFUSALS.equals(name)) {
            svc.room().roomFreed();                                     // the next request of a refused date tries again
            done.add(REFUSALS);
        }
        if (all || STANDALONES.equals(name)) {
            svc.partTotals().cache().invalidateAll();                    // per book, not per date: all of them (each is made again on use)
            done.add(STANDALONES);
        }
        if (all || DATES.equals(name) || HOT.equals(name)) {
            if (date == null) {
                svc.reload();
            } else {
                svc.reload(date);
            }
            done.add(DATES);
        }
        if (HOT.equals(name)) {                                         // only by name: "all" keeps the files (a rebuild reads the lake)
            VarTier tier = svc.loader().tier();
            if (date == null) {
                tier.dates().forEach(m -> tier.purgeDateLater(LocalDate.parse((String) m.get("date"))));
            } else {
                tier.purgeDateLater(date);
            }
            done.add(HOT);
        }
        VarShards sh = svc.shards();
        if (sh != null && (all || SHARDS.equals(name))) {
            for (VarShardBooks.Key k : sh.books().keys()) {
                if (date == null || date.equals(k.date())) {
                    sh.books().release(k, false);
                }
            }
            done.add(SHARDS);
        }
        return done;
    }

    @Override
    public List<Map<String, Object>> dates(String name) {
        if (ANSWERS.equals(name) || VIEWS.equals(name)) {
            Map<String, Integer> by = new java.util.TreeMap<>(java.util.Comparator.reverseOrder());
            var keys = ANSWERS.equals(name) ? svc.answers().asMap().keySet() : svc.access().cache().asMap().keySet();
            for (String k : keys) {
                String d = k.length() >= 10 ? k.substring(0, 10) : k;
                by.merge(d, 1, Integer::sum);
            }
            List<Map<String, Object>> out = new ArrayList<>();
            by.forEach((d, n) -> out.add(Map.of("date", d, "state", "held", "entries", n)));
            return out;
        }
        Map<String, Map<String, Object>> open = new LinkedHashMap<>();
        for (Map<String, Object> m : svc.loaded()) {
            if (m.get("businessDate") != null && m.get("version") != null) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("date", m.get("businessDate"));
                r.put("state", "open");
                r.put("sizeBytes", num(m.get("aggregateBytes")) + num(m.get("vectorBytes")));
                r.put("versions", Map.of("version", String.valueOf(m.get("version"))));
                r.put("loadMs", m.get("loadMs"));
                r.put("tier", m.get("tier"));
                open.put((String) m.get("businessDate"), r);
            }
        }
        if (DATES.equals(name)) {
            return new ArrayList<>(open.values());
        }
        if (HOT.equals(name)) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Map<String, Object> f : svc.loader().tier().dates()) {
                Map<String, Object> r = new LinkedHashMap<>(f);
                Map<String, Object> o = open.get((String) f.get("date"));
                if (o != null) {
                    r.put("state", "open");
                    r.put("versions", o.get("versions"));
                }
                out.add(r);
            }
            return out;
        }
        if (SHARDS.equals(name) && svc.shards() != null) {
            return svc.shards().books().describe();
        }
        return List.of();
    }

    private static long num(Object o) {
        return o instanceof Number n ? n.longValue() : 0;
    }
}
