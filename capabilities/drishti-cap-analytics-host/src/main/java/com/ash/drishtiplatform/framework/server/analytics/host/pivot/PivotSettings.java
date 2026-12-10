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
package com.ash.drishtiplatform.framework.server.analytics.host.pivot;

import com.ash.drishtiplatform.engines.analytics.core.PivotCore;
import com.ash.drishtiplatform.engines.analytics.sql.DuckDbExecutor;
import com.ash.drishtiplatform.framework.engine.pivot.PivotProperties;

/** The engine's settings objects, made from the one {@link PivotProperties} record ({@code drishti.pivot}; the record is the kernel's, these types are the engine's). */
public final class PivotSettings {

    private PivotSettings() {
    }

    /** The core's settings. */
    public static PivotCore.Settings core(PivotProperties p) {
        return new PivotCore.Settings(p.maxCells(), p.maxHolisticCells(), p.busyCells(), Math.max(1, p.aggregateOnly().minMembersPerCell() == null ? 1
                : p.aggregateOnly().minMembersPerCell()), p.provenanceKept(), p.localShards(), p.estimate().confirmAboveSeconds() == null ? 60
                        : p.estimate().confirmAboveSeconds(), p.estimate().confirmAboveRows() == null ? 500_000_000L : p.estimate().confirmAboveRows());
    }

    /** The executor's settings. */
    public static DuckDbExecutor.Settings executor(PivotProperties p) {
        var d = p.duckdb();
        return new DuckDbExecutor.Settings(d.connections() == null ? 0 : d.connections(), d.threads() == null ? 0 : d.threads(),
                d.memoryLimitMb() == null ? 4096 : d.memoryLimitMb(), d.tempDirectory());
    }
}
