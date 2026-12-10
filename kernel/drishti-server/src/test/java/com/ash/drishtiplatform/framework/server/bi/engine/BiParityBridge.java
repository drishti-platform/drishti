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

import com.ash.drishtiplatform.framework.server.analytics.host.query.DuckDbEngine;
import com.ash.drishtiplatform.framework.server.analytics.host.query.Layers;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryProperties;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryService;
import com.ash.drishtiplatform.framework.server.bi.mq.LoadedDataset;
import java.nio.file.Path;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * BI's parity totals as the answer recorder asks them (i10 W5.0, re-homed in W5.4 onto the moved host code): every case of {@link BiParityCases}, each level
 * by one grouped query, as the figures {@code BiParityRecorder} writes, kept in memory instead of in a fixture file.
 */
public final class BiParityBridge {

    private BiParityBridge() {}

    /** Case name to its levels. */
    public static Map<String, Object> answers(Path store) {
        TestLake lake = new TestLake(true);
        QueryProperties props = RecordKnobs.props(store.toString());
        Map<String, Object> cases = new LinkedHashMap<>();
        try (QueryService service = new QueryService(props, new DuckDbEngine(props), lake, Clock.systemUTC())) {
            LoadedDataset ds = new LoadedDataset("file:dataset:lake-test", Layers.key("file:dataset:lake-test"), TestLake.dataset().dataset(), "h1");
            for (BiParityCases.Case c : BiParityCases.CASES) {
                cases.put(c.name(), BiParityCases.record(service, ds, c));
            }
        }
        return cases;
    }
}
