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
package com.ash.drishtiplatform.framework.plugin.lake;

import com.ash.drishtiplatform.api.SqlTarget;
import com.ash.drishtiplatform.lake.read.SqlRelation;

/** The analytic engine's SQL pushdown of a store whose table carries a SQL relation (PostgreSQL), a part of {@link LakeSourcePlugin} (i12 S3). */
final class LakeSqlTarget implements SqlTarget {
    private final LakeSourcePlugin plugin;

    LakeSqlTarget(LakeSourcePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String dialect() {
        return "postgresql";
    }

    @Override
    public Relation relation(String kind) {
        SqlRelation p = plugin.pushdown(kind);
        return p == null ? null : new Relation(p.from(), null, p.dateColumn(), p.idColumn(), p::columnOf);
    }

    @Override
    public <T> T with(Work<T> work) throws Exception {
        for (String kind : plugin.manifest().kinds()) {
            SqlRelation p = plugin.pushdown(kind);
            if (p != null) {
                return p.with(work::run);
            }
        }
        throw new java.sql.SQLException(plugin.manifest().name() + " holds no table yet: nothing to query");
    }
}
