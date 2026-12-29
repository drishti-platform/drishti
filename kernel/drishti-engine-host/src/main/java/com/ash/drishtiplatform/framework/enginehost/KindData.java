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
package com.ash.drishtiplatform.framework.enginehost;

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.VectorSink;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * The read API an engine's inputs come from (EN-40): kinds and lake tables as the router serves them, which for a lake connector is Drishti
 * Lake's read API ({@code TableSnapshot.columns}, {@code vectors}). The engine never sees a connector, a credential or a path. The server
 * implements it over its {@code SourceRouter}; a test over arrays.
 */
public interface KindData {

    /** True when a connector serves the kind (or the lake table of that name) on this node. */
    boolean serves(String kind);

    /** The kind's newest business date; empty for undated data or nothing held. */
    Optional<LocalDate> latest(String kind);

    /** Changes when, and only when, the kind's rows for the date change (the table's version); empty when the source cannot say. */
    Optional<String> stamp(String kind, LocalDate date);

    /**
     * Some columns of every row of the kind on the date ({@code null}: the latest), the arrays handed over by reference, not copied (the
     * read API's {@code ColumnBlock}). Empty when the kind has no rows then or its source keeps no columns.
     */
    Optional<ColumnSet> columns(String kind, Collection<String> paths, LocalDate date);

    /**
     * As {@link #columns(String, Collection, LocalDate)}, read as the engine file binds the input (ENGINE SPEC, {@code inputs.<name>}):
     * {@code onOrBefore}, each record's latest version on or before the date (a reference kind loaded once, not every day: the read an
     * in-tree loader makes of documents as of a date); {@code field}, the rows are the items of each record's list-of-records field, the
     * record's own fields beside them (a parent's columns a child row lacks). Empty when the source cannot read so.
     */
    default Optional<ColumnSet> columns(String kind, Collection<String> paths, LocalDate date, boolean onOrBefore, String field) {
        return !onOrBefore && field == null ? columns(kind, paths, date) : Optional.empty();
    }

    /**
     * Every business date the kind's sources hold, oldest first (an input the engine declares {@code per: []}, not read per date, is read
     * on each of them: an official-records history, the desk P&amp;L of every day). Empty when the source cannot say or holds undated data.
     */
    default Optional<java.util.NavigableSet<LocalDate>> dates(String kind) {
        return Optional.empty();
    }

    /**
     * The columns the kind's source keeps as columns (its promoted columns): a read asks only these, a contract column outside them reads
     * as absent. Empty: the source cannot say, and every asked column is tried.
     */
    default java.util.Set<String> columnar(String kind) {
        return java.util.Set.of();
    }

    /**
     * The host's own file of the kind on the date ({@code null}: the latest), for a worker that reads it in place: only a hot date has one.
     * {@code paths} and {@code vectors} are columns the file must hold; {@link HostFile#release} lets go of it. Empty when there is none, or
     * the file lacks one of the columns.
     */
    default Optional<HostFile> hostFile(String kind, java.util.List<String> paths, java.util.List<String> vectors, LocalDate date) {
        return Optional.empty();
    }

    /**
     * A file held for a reader: the columns among those asked that it holds as numbers ({@code n:<path>}) and as texts ({@code t:<path>}),
     * every path the file holds (asked for or not: all of them are checked against the caller's masks), its rows, and what lets go of it. A vector column is the field {@code v:<path>}, its row lengths {@code l:<path>}, the ids {@code $id}.
     */
    record HostFile(java.nio.file.Path file, java.util.Set<String> numbers, java.util.Set<String> texts, java.util.Set<String> paths, long rows,
            LocalDate businessDate, Runnable release) {}

    /**
     * False when {@link #hostFile} of the date would have to build a file first, or has none to give; asking builds nothing. True when
     * the host cannot tell.
     */
    default boolean hot(String kind, LocalDate date) {
        return true;
    }

    /**
     * The field the kind's data contract says its documents are dated by ({@code dated-by}), or null when the contract says none. On a
     * one-date file every row holds the file's business date in that field, so the host may supply it.
     */
    default String datedBy(String kind) {
        return null;
    }

    /** One vector column with some text columns, row by row in a stable order; false when the kind keeps no such vector column. */

    boolean vectors(String kind, String column, List<String> texts, LocalDate date, VectorSink sink) throws Exception;
}
