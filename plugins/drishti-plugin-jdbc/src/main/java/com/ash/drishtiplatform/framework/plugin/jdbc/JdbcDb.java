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
package com.ash.drishtiplatform.framework.plugin.jdbc;

import java.sql.Connection;

/** The connector's connection pool as the query mode uses it: work on one borrowed connection, returned at once. */
interface JdbcDb {

    /** Work on a pooled connection. */
    @FunctionalInterface
    interface Work<T> {
        T run(Connection c) throws Exception;
    }

    <T> T with(Work<T> work) throws Exception;
}
