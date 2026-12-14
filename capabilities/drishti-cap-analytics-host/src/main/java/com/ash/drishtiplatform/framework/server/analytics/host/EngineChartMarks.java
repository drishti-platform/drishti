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
package com.ash.drishtiplatform.framework.server.analytics.host;

import com.ash.drishtiplatform.engines.analytics.scale.ChartThinning;
import com.ash.drishtiplatform.engines.analytics.scale.ScaleMarks;
import com.ash.drishtiplatform.framework.server.data.ChartMarks;
import java.time.Instant;
import java.util.Map;
import org.springframework.stereotype.Component;

/** The chart marks of the analytics engine ({@link ScaleMarks}), for the modules that cannot name the engine. */
@Component
public class EngineChartMarks implements ChartMarks {

    @Override
    public Map<String, Object> thinned(long rowsIn, int pointsOut, String method, String asOf) {
        return ScaleMarks.of().series(new ChartThinning.Thinned(rowsIn, pointsOut, method, ChartThinning.rule(method, rowsIn, pointsOut)))
                .asOf(asOf).count(rowsIn).toMap();
    }

    @Override
    public Map<String, Object> counted(String asOf, long count) {
        return ScaleMarks.of().asOf(asOf).count(count).toMap();
    }

    @Override
    public void stampStale(Map<String, Object> marks, Instant since) {
        ScaleMarks.stampStale(marks, since);
    }
}
