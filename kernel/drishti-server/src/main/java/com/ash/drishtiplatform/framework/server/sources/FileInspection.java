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
package com.ash.drishtiplatform.framework.server.sources;

import java.util.List;
import java.util.Map;

/**
 * What reading a file under a source root showed: its format, its columns with a type each, and the first rows typed as the columns say.
 *
 * @param format {@code parquet}, {@code csv} or {@code jsonl} (a {@code .gz} suffix is part of the name, not of the format)
 * @param columns the columns in file order
 * @param preview the first rows, each a map in column order; values are numbers, booleans or ISO text
 * @param size the file's size in bytes
 * @param modified the file's modification time, epoch milliseconds
 */
public record FileInspection(String format, List<Column> columns, List<Map<String, Object>> preview, long size, long modified) {

    /** One column: its name and its type, one of {@code ColumnDef.TYPES} ({@code string}, {@code integer}, {@code decimal}, {@code boolean}, {@code date}, {@code timestamp}, {@code list}). */
    public record Column(String name, String type) {}

    /** The columns as {@code name -> type}, in order. */
    public Map<String, String> types() {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        columns.forEach(c -> m.put(c.name(), c.type()));
        return m;
    }
}
