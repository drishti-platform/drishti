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
package com.ash.drishti.banking.var;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The scenario matrix as files the server makes (CSV and JSON Lines): the console only streams them. {@link #csv} is a row per scenario (or
 * trade) and a column per date, then the summary rows (VaR, ES, base PV, the VaR rank) and each date's source and gap; {@link #jsonl} is one
 * record a row ({@code {"record":"row", "scenario"|"trade": .., "values": {date: ..}}}) then one a date ({@code {"record":"date", ..}}).
 * A gap's cells are empty (null), never zeros.
 */
final class VarMatrixExport {

    static final String CSV_TYPE = "text/csv; charset=utf-8";
    static final String JSONL_TYPE = "application/x-ndjson; charset=utf-8";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String[] DATE_KEYS = {"total", "var", "es", "basePv", "k", "source", "gap"};

    private VarMatrixExport() {
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Object o) {
        return o instanceof List<?> l ? (List<Map<String, Object>>) l : List.of();
    }

    private static String first(Map<String, Object> answer) {
        return "trade".equals(answer.get("by")) ? "trade" : "scenario";
    }

    private static List<String> dateNames(List<Map<String, Object>> meta) {
        List<String> out = new ArrayList<>();
        for (Map<String, Object> m : meta) {
            out.add(String.valueOf(m.get("date")));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    static String csv(Map<String, Object> answer) {
        List<Map<String, Object>> meta = list(answer.get("dates"));
        List<String> dates = dateNames(meta);
        boolean byTrade = "trade".equals(answer.get("by"));
        String first = first(answer);
        Map<String, Object> labels = answer.get("labels") instanceof Map<?, ?> l ? (Map<String, Object>) l : Map.of();
        StringBuilder out = new StringBuilder();
        List<Object> head = new ArrayList<>();
        head.add(first);
        head.addAll(dates);
        line(out, head);
        for (Map<String, Object> r : list(answer.get("rows"))) {
            List<Object> cells = new ArrayList<>();
            cells.add(r.get(first));
            for (String d : dates) {
                cells.add(r.get(d));
            }
            line(out, cells);
        }
        if (byTrade) {
            summary(out, "total", meta, "total");
        } else {
            summary(out, String.valueOf(labels.getOrDefault("var", "VaR")), meta, "var");
            summary(out, String.valueOf(labels.getOrDefault("es", "ES")), meta, "es");
            summary(out, String.valueOf(labels.getOrDefault("basePv", "Base PV")), meta, "basePv");
            summary(out, "VaR rank (k)", meta, "k");
        }
        summary(out, "source", meta, "source");
        summary(out, "gap", meta, "gap");
        return out.toString();
    }

    private static void summary(StringBuilder out, String label, List<Map<String, Object>> meta, String key) {
        List<Object> cells = new ArrayList<>();
        cells.add(label);
        for (Map<String, Object> m : meta) {
            cells.add(m.get(key));
        }
        line(out, cells);
    }

    private static void line(StringBuilder out, List<Object> cells) {
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            out.append(cell(cells.get(i)));
        }
        out.append('\n');
    }

    private static String cell(Object v) {
        if (v == null) {
            return "";
        }
        String s = v instanceof Double || v instanceof Float ? BigDecimal.valueOf(((Number) v).doubleValue()).toPlainString() : String.valueOf(v);
        boolean quote = s.indexOf(',') >= 0 || s.indexOf('"') >= 0 || s.indexOf('\n') >= 0 || s.indexOf('\r') >= 0;
        return quote ? '"' + s.replace("\"", "\"\"") + '"' : s;
    }

    static String jsonl(Map<String, Object> answer) {
        List<Map<String, Object>> meta = list(answer.get("dates"));
        List<String> dates = dateNames(meta);
        String first = first(answer);
        StringBuilder out = new StringBuilder();
        try {
            for (Map<String, Object> r : list(answer.get("rows"))) {
                Map<String, Object> rec = new LinkedHashMap<>();
                rec.put("record", "row");
                rec.put(first, r.get(first));
                Map<String, Object> values = new LinkedHashMap<>();
                for (String d : dates) {
                    values.put(d, r.get(d));
                }
                rec.put("values", values);
                out.append(JSON.writeValueAsString(rec)).append('\n');
            }
            for (Map<String, Object> m : meta) {
                Map<String, Object> rec = new LinkedHashMap<>();
                rec.put("record", "date");
                rec.put("date", m.get("date"));
                for (String k : DATE_KEYS) {
                    if (m.containsKey(k)) {
                        rec.put(k, m.get(k));
                    }
                }
                out.append(JSON.writeValueAsString(rec)).append('\n');
            }
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        return out.toString();
    }

    /** {@code scenario-matrix-<scope or id>-<last date>.<ext>}: the name the console used to give. */
    static String filename(Map<String, Object> answer, String ext) {
        Object scope = answer.get("scope") != null && !String.valueOf(answer.get("scope")).isEmpty() ? answer.get("scope")
                : answer.get("id") != null && !String.valueOf(answer.get("id")).isEmpty() ? answer.get("id") : "matrix";
        String stem = String.valueOf(scope).replaceAll("[^A-Za-z0-9_.~-]+", "-").replaceAll("^-+|-+$", "");
        List<Map<String, Object>> meta = list(answer.get("dates"));
        String last = meta.isEmpty() || meta.get(meta.size() - 1).get("date") == null ? "" : String.valueOf(meta.get(meta.size() - 1).get("date"));
        return "scenario-matrix-" + stem + "-" + last + "." + ext;
    }
}
