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
package com.ash.drishtiplatform.framework.server.genui.drive;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.genui.GenUiData;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The synthetic rows of a driven session: made from the data contracts' samples (each field's {@code example} and {@code enum}), never read
 * from a lake or a source. Deterministic: the same table and contract give the same rows, so a scenario's {@code row: 2} is the same record on
 * every server. A column whose contract has no sample gets a plain value of its type ({@code <column> 1}, {@code 100}, a date from
 * 2026-01-01). A masked column is never filled: it answers {@code null}, as a masked value does.
 */
public final class GenUiSynthetic {

    /** Rows a table gets in a driven session. */
    public static final int ROWS = 5;

    /** The samples of a table's columns, from its data contract: column → values (example first, then the enum), empty when none. */
    public interface Samples {
        Map<String, List<String>> of(Principal who, String table);

        /** No contract samples (a test, a server without packs): every column gets a value of its type. */
        Samples NONE = (who, table) -> Map.of();
    }

    private GenUiSynthetic() {
    }

    /** The table as a driven session answers it: {@code {table, synthetic: true, source, columns, rows}}. */
    public static Map<String, Object> table(GenUiData.Table t, Map<String, List<String>> samples, int n) {
        java.util.Set<String> keys = new java.util.HashSet<>();
        if (t.grain() != null) {
            for (String k : t.grain().split(",")) {
                keys.add(k.strip());
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 1; i <= n; i++) {
            Map<String, Object> row = new LinkedHashMap<>();
            for (GenUiData.Col c : t.columns()) {
                row.put(c.name(), c.masked() ? null : value(c, samples.get(c.name()), i, keys.contains(c.name())));
            }
            rows.add(row);
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("table", t.name());
        m.put("synthetic", true);
        m.put("source", samples.isEmpty() ? "the column types (no contract samples)" : "the data contract's samples");
        m.put("columns", t.columns().stream().map(c -> Map.of("name", c.name(), "type", c.type() == null ? "text" : c.type())).toList());
        m.put("rows", rows);
        return m;
    }

    /** Row {@code i} (from 1) of a column: the samples in turn (a key column's made unique when the samples run out), else a value of the type. */
    static Object value(GenUiData.Col c, List<String> samples, int i, boolean key) {
        String type = c.type() == null ? "text" : c.type();
        if (samples != null && !samples.isEmpty()) {
            String s = samples.get((i - 1) % samples.size());
            if (samples.size() < i && key && type.equals("text")) {
                s = s + "-" + i;                                     // keys stay distinct when the samples run out
            }
            return typed(type, s);
        }
        return switch (type) {
            case "number", "decimal", "amount" -> 100.0 * i;
            case "integer", "count" -> (long) i;
            case "boolean" -> i % 2 == 1;
            case "date" -> LocalDate.of(2026, 1, 1).plusDays(i - 1).toString();
            case "timestamp" -> LocalDate.of(2026, 1, 1).plusDays(i - 1) + "T12:00:00Z";
            default -> key ? c.name() + "-" + i : c.name() + " " + i;
        };
    }

    private static Object typed(String type, String s) {
        try {
            return switch (type) {
                case "number", "decimal", "amount" -> Double.parseDouble(s);
                case "integer", "count" -> Long.parseLong(s);
                case "boolean" -> Boolean.parseBoolean(s);
                default -> s;
            };
        } catch (NumberFormatException e) {
            return s;
        }
    }
}
