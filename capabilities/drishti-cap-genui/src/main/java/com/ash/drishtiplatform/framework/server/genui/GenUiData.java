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
package com.ash.drishtiplatform.framework.server.genui;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.List;

/**
 * Where the tables of the GenUI endpoint set come from: the tables ONE caller may use, as the caller sees them (a table the caller may not
 * read is not in the answer; a column the caller may never see is not in its table; a masked column is there, flagged). Names, types and the
 * contract's words only, never a value. A source says nothing about D14 (how much of the words go out): {@link GenUiTables} does.
 */
public interface GenUiData {

    /**
     * One column.
     *
     * @param name     its name
     * @param type     {@code text}, {@code number}, {@code integer}, {@code decimal}, {@code boolean}, {@code date} or {@code timestamp}
     * @param unit     its unit or currency, or null
     * @param words    the contract's words for it, or null
     * @param masked   true when the caller sees it masked (its name is offered, no value ever)
     * @param additive true when sums of it mean something, false when they do not, null when the contract does not say
     * @param ref      the kind of record its values name (and the sibling column holding the id, for a label column), or null; absent for a kind the caller may not open
     */
    record Col(String name, String type, String unit, String words, boolean masked, Boolean additive, Ref ref) {

        /** A column that names no kind. */
        public Col(String name, String type, String unit, String words, boolean masked, Boolean additive) {
            this(name, type, unit, words, masked, additive, null);
        }

        /** Whether the type is a figure (a number, an integer, a decimal). */
        public boolean figure() {
            return type.equals("number") || type.equals("integer") || type.equals("decimal");
        }
    }

    /** The state of the feed behind a live table: {@code live | waiting | stale | off} and since when (an ISO instant), or null when not known. Words only. */
    record Feed(String state, String since) {}

    /** The kind a column's values name, and the sibling column that holds the id when the column is a label (null: the column itself). */
    record Ref(String kind, String id) {}

    /**
     * One table.
     *
     * @param name    the name a Sutra reads it by ({@code data: x: {table: <name>}})
     * @param title   its title
     * @param words   what one row is, in the contract's words, or null
     * @param grain   what identifies a row, or null
     * @param live    whether it follows a change stream
     * @param dated   whether it is read on a business date
     * @param domain  its domain ({@code trading} of {@code trading.trade_legs}), or null
     * @param risk    whether it carries risk figures (design D7: a sum of one is refused while the contracts do not carry a non-additive mark)
     * @param columns the columns the caller may see, in order
     * @param feed    the state of the feed behind a live table (an MCP feed), or null when it has none
     */
    record Table(String name, String title, String words, String grain, boolean live, boolean dated, String domain, boolean risk, List<Col> columns, Feed feed) {

        public Table {
            columns = columns == null ? List.of() : List.copyOf(columns);
        }

        /** A table with no feed state. */
        public Table(String name, String title, String words, String grain, boolean live, boolean dated, String domain, boolean risk, List<Col> columns) {
            this(name, title, words, grain, live, dated, domain, risk, columns, null);
        }

        /** Whether a sum of the column is refused: a figure of a risk table that its contract does not say is additive. */
        public boolean nonAdditive(Col c) {
            return risk && c.figure() && !Boolean.TRUE.equals(c.additive());
        }
    }

    /** The tables the caller may use, in the catalogue's order. Read at every call: rights are never kept. */
    List<Table> tables(Principal who);
}
