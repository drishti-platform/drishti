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
package com.ash.drishtiplatform.framework.server.live;

import com.ash.drishtiplatform.api.ColumnSet;
import java.util.List;

/**
 * A table's columns as the caller may read them, without rows: the seam by which {@link FrameQuery} reads a plain kind table as the typed arrays its
 * store holds. It answers only when that read is the same as the table's rows (the caller's rights, the table's order, no live change over the store);
 * every other case is {@link Fallback} with a word naming why, and the rows are read as before (the reference).
 */
public interface ColumnAccess {

    /**
     * The columns {@code fields} of {@code table} as {@code caller} may read them: the view is decided first (a refusal is {@link Fallback}, so the
     * rows answer with their own error and nothing is read); then one read of the store for the fields and the fields the caller's row rule tests.
     */
    Result columnsAs(String table, List<String> fields, Object caller);

    /** What a read by columns answered. */
    sealed interface Result permits ColumnRead, Fallback {
    }

    /**
     * The columns of the rows the caller may read, in the table's own order. {@code columns} may hold more than was asked (the columns a row rule tested);
     * {@code rows} are the indexes into it to read, in order, or null for every row in the set's own order.
     */
    record ColumnRead(ColumnSet columns, int[] rows) implements Result {
        public int size() {
            return rows == null ? columns.size() : rows.length;
        }
    }

    /** Not by columns: why (a short word: refused, view, table, live, tier, field, key, order, store). */
    record Fallback(String reason) implements Result {
    }
}
