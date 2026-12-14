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
package com.ash.drishtiplatform.framework.plugin.delta;

import com.ash.drishtiplatform.api.SqlTarget;
import com.ash.drishtiplatform.lake.read.SqlRelation;
import com.ash.drishtiplatform.lake.read.TableSnapshot;
import java.util.Optional;

/**
 * A PostgreSQL lake read as a connector ({@code plugin: postgres}, {@code lake: <name>} of a lake file whose format is {@code postgres}): the Delta
 * connector's code over Drishti Lake's {@code postgres} store. Dates, id maps, columns, vectors, searches, time travel and the caches are the ones
 * every lake connector has; only the store behind the lake read API differs. The database comes from the lake file's {@code database:} block
 * ({@code url}, {@code schema}, {@code user}, {@code password-env}, {@code tls.*}, {@code pool.*}).
 */
public final class PostgresSourcePlugin extends DeltaSourcePlugin {

    private final SqlTarget target = new LakeSql();

    @Override
    protected String format() {
        return "postgres";
    }

    /**
     * Aggregate pushdown: a {@code direct} table of the analytic engine is compiled to one SELECT that PostgreSQL runs over the table version's
     * live rows ({@code SqlRelation}: the segments the log lists, the newest copy of an id, text in byte order), not read row by row into the engine.
     */
    @Override
    public Optional<SqlTarget> sqlTarget() {
        return Optional.of(target);
    }

    private SqlRelation pushdown(String kind) {
        Optional<TableSnapshot> l = readableLayout(kind, null);
        return l.flatMap(TableSnapshot::sqlRelation).filter(r -> r.dialect().equals("postgresql")).orElse(null);
    }

    private final class LakeSql implements SqlTarget {
        @Override
        public String dialect() {
            return "postgresql";
        }

        @Override
        public Relation relation(String kind) {
            SqlRelation p = pushdown(kind);
            return p == null ? null : new Relation(p.from(), null, p.dateColumn(), p.idColumn(), p::columnOf);
        }

        @Override
        public <T> T with(Work<T> work) throws Exception {
            for (String kind : manifest().kinds()) {
                SqlRelation p = pushdown(kind);
                if (p != null) {
                    return p.with(work::run);
                }
            }
            throw new java.sql.SQLException(manifest().name() + " holds no table yet: nothing to query");
        }
    }
}
