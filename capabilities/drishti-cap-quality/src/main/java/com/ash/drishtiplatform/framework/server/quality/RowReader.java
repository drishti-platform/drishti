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
package com.ash.drishtiplatform.framework.server.quality;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * How the quality engine reads a kind's rows: one pass over a business date, only the columns asked (the key comes with every row), at
 * most until a deadline. The server's reader is the Data view's own pass ({@code DataViewService.walk}); tests give rows from memory.
 */
public interface RowReader {

    /** Gets each row (column name to value); false stops the pass. */
    interface Sink {
        boolean row(Map<String, Object> row);
    }

    /** What one pass read: rows seen, whether it stopped before the end (the deadline or the sink), whether the kind holds the date at all. */
    record Read(long rows, boolean stopped, boolean present) {}

    /**
     * One pass over {@code kind} on {@code date} (null: the kind's newest or undated rows).
     *
     * @param deadline {@link System#nanoTime()} to stop at, 0 for none
     */
    Read read(String kind, LocalDate date, List<String> columns, long deadline, Sink sink) throws IOException;

    /** The columns the kind's source keeps, or null when the source does not list them. */
    Set<String> columns(String kind);

    /** The kind's key column (one), or null. */
    String key(String kind);
}
