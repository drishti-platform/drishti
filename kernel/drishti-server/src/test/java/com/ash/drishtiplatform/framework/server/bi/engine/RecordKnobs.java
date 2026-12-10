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
package com.ash.drishtiplatform.framework.server.bi.engine;

import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryProperties;

/**
 * The answer recorder's one knob on BI's test engines (i10 W5.0): DuckDB's thread count, from {@code -Ddrishti.record.duck-threads}
 * (absent or 0: the properties' own default, as every other test). The three places that build a query service for the recorded cases
 * ({@code BiFoundationCases}, {@code BiFoundationLive}, the parity bridge) take their properties from here.
 */
public final class RecordKnobs {

    private RecordKnobs() {}

    public static QueryProperties props(String store) {
        QueryProperties d = QueryProperties.defaults(store);
        int threads = Integer.getInteger("drishti.record.duck-threads", 0);
        if (threads <= 0) {
            return d;
        }
        return new QueryProperties(d.storeDir(), d.timeout(), d.maxRows(), d.maxBytes(), d.maxConcurrent(), d.maxConcurrentPerUser(), d.jsonMaxRows(), d.cacheEntries(),
                d.cacheMaxBytes(), d.cacheTtl(), d.memoryLimit(), threads, d.scanBatchRows(), d.recordReadMax(), d.recordReadBudget(), d.latestTtl(), d.eagerRebuild(),
                d.liveTtl(), d.admission(), d.inferSample(), d.inferMinMatch(), d.storeMaxGb(), d.storeMaxDates());
    }
}
