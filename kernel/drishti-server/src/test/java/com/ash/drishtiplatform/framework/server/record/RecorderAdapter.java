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
package com.ash.drishtiplatform.framework.server.record;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * The one seam between the answer recorder and the code whose answers it records (i10 W5.0). The recorder (cases, canonical encoding,
 * files) is written once and never names a class of the BI, pivot or Calc code; only an implementation of this interface does
 * ({@link I10Adapter} for the i10 code, {@link I9fAdapter} for the framework's old pivot engine). When the code moves in W5 the new engine gets its own adapter and the same recorder runs
 * against it unchanged: every method takes and returns plain Java values (maps, lists, strings, numbers, booleans).
 *
 * <p>Visibilities are named by the recorder, not by the code: {@code full} (every row, every column), {@code rowrule} (a row rule: only
 * region EMEA) and {@code masked} (the column SALARY masked: not offered, a measure over it refused). The adapter maps a name
 * to whatever its code uses for a reader.
 */
public interface RecorderAdapter {

    /** What the code is (release name and build), for the manifest. */
    Map<String, Object> describe();

    /**
     * One pivot host: a seeded trades table, three readers, and the sharding asked.
     *
     * @param rows rows of the table
     * @param seed the table's seed
     * @param duckThreads DuckDB's threads (0: DuckDB's own default)
     * @param localShards the parts a mergeable plan is split into on one node (1: one pass)
     * @param nodes cluster nodes sharing the scan (1: no cluster)
     * @param units money, currency and percentage fields carry units (the conversion cases)
     */
    record PivotSetup(int rows, long seed, int duckThreads, int localShards, int nodes, boolean units) {}

    PivotHost openPivot(PivotSetup setup) throws Exception;

    /** A pivot host's questions; an answer that is refused or fails is a map with the key {@code refused} or {@code failed}. */
    interface PivotHost extends AutoCloseable {
        /**
         * The view's answer as a reader.
         *
         * @param scale {@code auto}, {@code exact} or {@code approximate}
         */
        Map<String, Object> query(String reader, Map<String, Object> view, String scale);

        /** The encoded states of the view: per set ({@code grand}, {@code leaf}), per cell key, per function: byte count and SHA-256. */
        Map<String, Object> states(String reader, Map<String, Object> view);

        /** {@code expand} (args: axis, path, by), {@code cell} (args: coords) or {@code compare} (args: otherDate). */
        Map<String, Object> operation(String reader, Map<String, Object> view, String op, Map<String, Object> args);

        /** The formula on the whole table as the Java path evaluates it (the SQL path is the view's answer); a number or {@code refused}. */
        Object javaFormula(String formula);

        @Override
        void close();
    }

    /**
     * BI's answers on the shipped models, reports and boards and the live replay, keyed by file as the BI foundation recorder writes them
     * ({@code model-<name>.json}: person to case to answer; {@code report-..}, {@code board-..}, {@code live.json}, {@code index.json}).
     */
    Map<String, Object> biFoundation(Path scratch, int duckThreads) throws Exception;

    /** BI's totals at every level on the test lake: per case, the levels as {@code [{by, measures, rows}]}. */
    Map<String, Object> biParity(Path scratch, int duckThreads) throws Exception;

    /** The shipped formula corpus's file (the formulas asked as {@code asked}), when the code keeps it somewhere else than the default. */
    default List<Map<String, String>> formulaCorpus() throws Exception {
        return null;
    }
}
