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

import com.ash.drishti.server.caches.CacheReport;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The exposure engine's caches as Admin, Caches shows them (2.9.7, O1, O2): answers, trade paths, open dates, hot files and views; each
 * purged whole or for one business date.
 */
@org.springframework.core.annotation.Order(2)
public final class ExposureCaches implements com.ash.drishti.server.caches.CacheGroup, CacheReport.Owner {

    static final String ANSWERS = "exposure.answers";
    static final String PATHS = "exposure.trade-paths";
    static final String DATES = "exposure.dates";
    static final String HOT = "exposure.hot-files";
    static final String VIEWS = "exposure.views";
    static final String REFERENCE = "exposure.reference";

    private final ExposureService svc;
    private final java.util.function.BooleanSupplier onEngine;

    public ExposureCaches(ExposureService svc) {
        this(svc, () -> false);
    }

    /** {@code onEngine}: true when {@code exposure.route} is engine (i9a heap A3: the in-tree answers and paths then join no pool). */
    public ExposureCaches(ExposureService svc, java.util.function.BooleanSupplier onEngine) {
        this.svc = svc;
        this.onEngine = onEngine == null ? () -> false : onEngine;
        // the dates open here are never dropped from the connectors' id-map folders by their TTL (2.9.7); held weakly, no cycle
        com.ash.drishti.api.DatesInUse.register(svc, ExposureService::openDates);
    }

    /**
     * Joins the answers and trade paths to {@code engine.answers}, the views and the engine path's references to {@code small} (D3; i9a
     * heap A5: the references were outside the budget, never squeezed). On {@code exposure.route} engine the in-tree answers and paths stay
     * out of the pool (i9a heap A3: nobody fills them there, and each took an even part of the pool from the host's answer cache); they keep
     * their own limits.
     */
    @Override
    public void join(com.ash.drishti.server.caches.MemoryBudget b) {
        if (onEngine.getAsBoolean()) {
            b.leave(ANSWERS);
            b.leave(PATHS);
        } else {
            b.join("engine.answers", com.ash.drishti.server.caches.MemoryBudget.of(ANSWERS, svc.answers(), 64L << 20));
            b.join("engine.answers", com.ash.drishti.server.caches.MemoryBudget.of(PATHS, svc.pathsCache(), 256L << 20));
        }
        b.join("small", com.ash.drishti.server.caches.MemoryBudget.of(VIEWS, svc.access().cache(), (long) svc.props().viewCacheMb() << 20));
        b.join("small", com.ash.drishti.server.caches.MemoryBudget.of(REFERENCE, svc.loader().referenceCache(), ExposureLoader.REFERENCE_BYTES));
    }

    @Override
    public List<CacheReport> reports() {
        List<CacheReport> out = new ArrayList<>();
        if (!svc.running()) {
            return out;
        }
        out.add(CacheReport.of(ANSWERS, "exposure", "Exposure answers per scope, date, run and parameters", "heap", svc.answers(),
                svc.answers().policy().eviction().map(e -> e.getMaximum()).orElse(64L << 20), null, null, "data-version", true));
        out.add(CacheReport.of(PATHS, "exposure", "Trades' paths read from the lake, per date and set of trades", "heap", svc.pathsCache(),
                svc.pathsCache().policy().eviction().map(e -> e.getMaximum()).orElse(256L << 20), null, null, "data-version", true));
        List<Map<String, Object>> loaded = svc.loaded();
        long bytes = loaded.stream().mapToLong(m -> m.get("matrixBytes") instanceof Number n ? n.longValue() : 0).sum();
        out.add(new CacheReport(DATES, "exposure", "Open business dates (netting-set matrices mapped or on the heap)", "mapped", null, bytes,
                (long) (svc.props().memoryBudgetGb() * (1L << 30)), (long) svc.openDates().size(), (long) svc.props().hotDates(), null, null,
                null, null, "data-version (watched every drishti.ccr.exposure.version-check)", true, Map.of()));
        ExposureTier tier = svc.loader().tier();
        Map<String, Object> t = tier.describe();
        out.add(new CacheReport(HOT, "exposure", "Exposure hot files", "disk", tier.root().toString(), t.get("diskBytes") instanceof Number n
                ? n.longValue() : null, tier.maxDiskBytes(), t.get("files") instanceof Number f ? f.longValue() : null,
                (long) svc.props().diskDates(), null, null, null, null, "data-version (inputs digest)", true, Map.of("open", t.get("open"))));
        out.add(CacheReport.of(VIEWS, "exposure", "Viewers' views per date, version and role set", "heap", svc.access().cache(),
                (long) svc.props().viewCacheMb() << 20, null, 3600L, "data-version", true));
        out.add(CacheReport.of(REFERENCE, "exposure", "A date's reference without its paths (the engine path's tree and pages): netting sets, CSA terms, "
                + "flags, names, groups, limits, per date and data version of every kind read", "heap", svc.loader().referenceCache(),
                svc.loader().referenceCache().policy().eviction().map(e -> e.getMaximum()).orElse(ExposureLoader.REFERENCE_BYTES), null, null,
                "data-version (every kind the reference reads)", true));
        return out;
    }

    @Override
    public List<String> purge(String name, LocalDate date) {
        List<String> done = new ArrayList<>();
        boolean all = "all".equals(name) || "exposure".equals(name);
        if (all || ANSWERS.equals(name) || PATHS.equals(name) || VIEWS.equals(name) || DATES.equals(name) || HOT.equals(name)) {
            if (date == null) {
                svc.reload();
            } else {
                svc.reload(date);                                       // the date, its answers, paths and views
            }
            done.add(all ? "exposure" : name);
        }
        if (all || VIEWS.equals(name) || REFERENCE.equals(name)) {
            if (date == null) {
                svc.loader().referenceCache().invalidateAll();
            } else {
                svc.loader().referenceCache().asMap().keySet().removeIf(k -> k.startsWith(date + "|"));
            }
            if (REFERENCE.equals(name)) {
                done.add(name);
            }
        }
        if (HOT.equals(name)) {                                         // only by name: "all" keeps the files (a rebuild reads the lake)
            ExposureTier tier = svc.loader().tier();
            if (date == null) {
                tier.dates().forEach(m -> tier.purgeDateLater(LocalDate.parse((String) m.get("date"))));
            } else {
                tier.purgeDateLater(date);
            }
        }
        return done;
    }

    @Override
    public List<Map<String, Object>> dates(String name) {
        Map<String, Map<String, Object>> open = new LinkedHashMap<>();
        for (Map<String, Object> m : svc.loaded()) {
            if (m.get("version") != null) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("date", m.get("businessDate"));
                r.put("state", "open");
                r.put("sizeBytes", m.get("matrixBytes"));
                r.put("versions", Map.of("version", String.valueOf(m.get("version")), "run", String.valueOf(m.get("runId"))));
                r.put("loadMs", m.get("loadMs"));
                open.put((String) m.get("businessDate"), r);
            }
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
        return new ArrayList<>(open.values());
    }
}
