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

/**
 * A PostgreSQL lake read as a connector ({@code plugin: postgres}, {@code lake: <name>} of a lake file whose format is {@code postgres}): the Delta
 * connector's code over Drishti Lake's {@code postgres} store. Dates, id maps, columns, vectors, searches, time travel and the caches are the ones
 * every lake connector has; only the store behind the lake read API differs. The database comes from the lake file's {@code database:} block
 * ({@code url}, {@code schema}, {@code user}, {@code password-env}, {@code tls.*}, {@code pool.*}).
 */
public final class PostgresSourcePlugin extends DeltaSourcePlugin {

    @Override
    protected String format() {
        return "postgres";
    }
}
