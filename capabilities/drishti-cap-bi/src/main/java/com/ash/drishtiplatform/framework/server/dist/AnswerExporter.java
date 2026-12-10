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
package com.ash.drishtiplatform.framework.server.dist;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** A query answer (a run's result) as an export document: what the runs door writes as CSV, Excel or JSON Lines. Nothing here reads a report. */
public final class AnswerExporter {

    private final DistProperties.Export limits;

    public AnswerExporter(DistProperties.Export limits) {
        this.limits = limits;
    }

    /**
     * A stored answer (a BI run's result, docs/architecture/ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 14.1 export) as a one-table document: its columns, its rows up to
     * {@code drishti.distribution.export.max-rows} (cut with a note, never silently), its masked columns named. The answer is already the reader's own
     * version (masks applied), so nothing is computed here.
     */
    @SuppressWarnings("unchecked")
    public ExportDoc ofAnswer(String title, String subtitle, Map<String, Object> answer) {
        List<Map<String, Object>> cols = answer.get("columns") instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
        List<List<Object>> rows = answer.get("rows") instanceof List<?> l ? (List<List<Object>>) l : List.of();
        List<String> names = new ArrayList<>();
        List<String> masked = new ArrayList<>();
        for (Map<String, Object> c : cols) {
            String n = shortName(String.valueOf(c.get("name")));
            names.add(n);
            if (Boolean.TRUE.equals(c.get("masked"))) {
                masked.add(n);
            }
        }
        String note = null;
        List<List<Object>> kept = rows;
        if (rows.size() > limits.maxRows()) {
            kept = new ArrayList<>(rows.subList(0, limits.maxRows()));
            note = "Cut at " + limits.maxRows() + " of " + rows.size() + " rows (drishti.distribution.export.max-rows).";
        }
        if (!masked.isEmpty()) {
            note = (note == null ? "" : note + " ") + "Masked for you: " + String.join(", ", masked) + ".";
        }
        return new ExportDoc(title, subtitle, List.of(), List.of(new ExportDoc.Section("result", title, ExportDoc.TABLE, names, typed(kept), note, masked, "table")));
    }

    /** {@code trade.trader} reads as {@code trader}: the table prefix means nothing to a reader of the file. */
    public static String shortName(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 && dot < name.length() - 1 ? name.substring(dot + 1) : name;
    }

    /** Numbers stay numbers; an ISO date in a text column becomes a date cell; the rest is text. */
    public static List<List<Object>> typed(List<List<Object>> rows) {
        List<List<Object>> out = new ArrayList<>(rows.size());
        for (List<Object> r : rows) {
            List<Object> row = new ArrayList<>(r.size());
            for (Object v : r) {
                row.add(v instanceof String s && s.length() == 10 && s.charAt(4) == '-' && s.charAt(7) == '-' ? date(s) : v);
            }
            out.add(row);
        }
        return out;
    }

    private static Object date(String s) {
        try {
            return LocalDate.parse(s);
        } catch (java.time.format.DateTimeParseException e) {
            return s;
        }
    }
}
