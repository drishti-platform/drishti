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

import com.ash.drishtiplatform.api.hot.Tier;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotMemory;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import com.ash.drishtiplatform.framework.server.caches.CacheReport;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The hot memory's rows of Admin, Caches (i12 H12): one per tier, {@code hot.resident} and {@code hot.mapped} (off the heap, memory-mapped) and
 * {@code hot.disk} (files kept, not mapped), with the bytes, the entries, the pinned ones and the leases; the memory totals above the rows add
 * these under {@code offHeapMeasuredBytes}. Purge is the hot memory's own admin route ({@code /api/v1/admin/hot}), so nothing is purged here.
 */
public final class HotCacheReports implements CacheReport.Owner {

    public static final String RESIDENT = "hot.resident";
    public static final String MAPPED = "hot.mapped";
    public static final String DISK = "hot.disk";

    private final HotMemory hot;

    public HotCacheReports(HotMemory hot) {
        this.hot = hot;
    }

    @Override
    public List<CacheReport> reports() {
        HotStatus s = hot.status(new HotFilter(Optional.empty(), Optional.empty(), Optional.empty()));
        return List.of(row(RESIDENT, "Hot dates kept resident (mapped, pre-touched, locked where the OS allows)", "mapped", s, Tier.RESIDENT, s.residentBytes()),
                row(MAPPED, "Hot dates mapped read-only (the OS keeps or drops the pages)", "mapped", s, Tier.MAPPED, s.mappedBytes()),
                row(DISK, "Hot files kept on disk, not mapped", "disk", s, null, s.diskBytes()));
    }

    private static CacheReport row(String name, String type, String where, HotStatus s, Tier tier, long bytes) {
        List<HotStatus.Entry> in = s.entries().stream().filter(e -> tier == null ? e.tier() == Tier.COLD && !"DELETED".equals(e.state()) : e.tier() == tier).toList();
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("pinned", in.stream().filter(HotStatus.Entry::pinned).count());
        stats.put("leases", in.stream().mapToInt(HotStatus.Entry::leases).sum());
        stats.put("deletePending", in.stream().filter(HotStatus.Entry::deletePending).count());
        stats.put("residentMode", s.residentMode());
        s.residentNote().ifPresent(n -> stats.put("residentNote", n));
        return new CacheReport(name, "hot", type, where, null, bytes, null, (long) in.size(), null, null, null, null, null, "data-version", true, stats);
    }

    @Override
    public List<String> purge(String name, LocalDate date) {
        return List.of();
    }
}
