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
package com.ash.drishtiplatform.framework.server.model.mq;

import java.util.List;
import java.util.Map;

/** What was done, for the preview and the access log. */
/**
 * @param tableDates the business date each table was read at, for an answer as of one date (or the latest): a fact and a dimension may each
 *        stand at their own latest date on or before the asked one (2.6.7 patch); empty for a window or when nothing dated was read
 */
public record QueryMeta(String layer, String rollup, int rows, double millis, boolean cached, List<String> dates, List<String> tables, List<String> masked,
        List<String> warnings, String sql, long generation, Map<String, String> tableDates) {

    public QueryMeta {
        tableDates = tableDates == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(tableDates));
    }

    public QueryMeta(String layer, String rollup, int rows, double millis, boolean cached, List<String> dates, List<String> tables, List<String> masked,
            List<String> warnings, String sql, long generation) {
        this(layer, rollup, rows, millis, cached, dates, tables, masked, warnings, sql, generation, Map.of());
    }

    /**
     * The dates a model answer's tables stood at, for the page to say so: {@code asked}, the date the reader asked for (null: the latest), {@code tables},
     * each table's date, and {@code aligned}, whether they all stand at one date. Each table reads its latest date on or before the asked one, so a fact
     * and a dimension may differ; the console says so in one line.
     */
    public static java.util.Map<String, Object> dataAsOf(java.time.LocalDate asked, QueryMeta mm) {
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        java.util.Map<String, String> tables = mm == null ? java.util.Map.of() : mm.tableDates();
        out.put("asked", asked == null ? null : asked.toString());
        out.put("tables", tables);
        out.put("aligned", new java.util.HashSet<>(tables.values()).size() <= 1);
        return out;
    }
}
