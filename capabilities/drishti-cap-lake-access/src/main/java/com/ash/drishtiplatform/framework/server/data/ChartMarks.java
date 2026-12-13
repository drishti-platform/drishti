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
package com.ash.drishtiplatform.framework.server.data;

import java.time.Instant;
import java.util.Map;

/**
 * The marks a chart answer carries (how many rows, as of when, since when stale, thinned by what rule), as a port: the modules that answer a
 * chart (live-tables, pivot) ask it, and the analytics host, the one module that calls the analytics engine, implements it with the engine's
 * {@code ScaleMarks}. The maps are the engine's mark names, so every chart answer says the same things in the same words.
 */
public interface ChartMarks {

    /** The marks of a thinned series: {@code rowsIn} rows read, {@code pointsOut} points drawn by {@code method}, the rule in words, as of {@code asOf}. */
    Map<String, Object> thinned(long rowsIn, int pointsOut, String method, String asOf);

    /** The marks of an answer that is counted and dated: {@code count} rows, as of {@code asOf}. */
    Map<String, Object> counted(String asOf, long count);

    /** Adds {@code staleSince} to {@code marks} when the source is stale since {@code since} (null: not stale, nothing added). */
    void stampStale(Map<String, Object> marks, Instant since);
}
