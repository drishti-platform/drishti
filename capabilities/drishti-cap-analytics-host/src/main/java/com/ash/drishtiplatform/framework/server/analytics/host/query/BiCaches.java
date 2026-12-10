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
package com.ash.drishtiplatform.framework.server.analytics.host.query;

import com.ash.drishtiplatform.framework.server.caches.CacheReport;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** BI's caches as Admin, Caches shows them: the query results (heap) and the layers (columns, rollups) on disk. */
public final class BiCaches implements CacheReport.Owner {

    static final String BI_RESULTS = "bi.results";
    static final String BI_LAYERS = "bi.layers";

    private final QueryService q;

    public BiCaches(QueryService q) {
        this.q = q;
    }

    @Override
    public List<CacheReport> reports() {
        List<CacheReport> out = new ArrayList<>();
        if (q.resultCache() != null) {
            out.add(CacheReport.of(BI_RESULTS, "bi", "BI query results", "heap", q.resultCache(), q.props().cacheMaxBytes(),
                    (long) q.props().cacheEntries(), q.props().cacheTtl().toSeconds(), "data-version, ttl, signal", false));
        }
        out.add(new CacheReport(BI_LAYERS, "bi", "BI layers (columns, rollups) on disk", "disk", q.layers().root().toString(),
                q.layers().bytesOnDisk(), (long) (q.props().storeMaxGb() * (1L << 30)), null, null, null, null, null, null,
                "data-version per partition", true, Map.of("maxDates", q.props().storeMaxDates())));
        return out;
    }

    @Override
    public List<String> purge(String name, LocalDate date) {
        List<String> done = new ArrayList<>();
        boolean all = "all".equals(name);
        if ((all || BI_RESULTS.equals(name)) && q.resultCache() != null) {
            q.resultCache().invalidateAll();                          // keyed by dataset and query, not date: all of it
            done.add(BI_RESULTS);
        }
        if (all || BI_LAYERS.equals(name)) {
            if (date != null) {
                q.layers().purgeDate(date);
            } else {
                q.layers().trim(1, 0);                                  // everything but each table's newest date
            }
            done.add(BI_LAYERS);
        }
        return done;
    }

    @Override
    public List<Map<String, Object>> dates(String name) {
        return BI_LAYERS.equals(name) ? q.layers().dates() : List.of();
    }
}
