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

import com.ash.drishtiplatform.api.kernel.api.vocabulary.DomainVocabulary;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The data-shape side of fragment search: which table parameter of a fragment each caller table can fill, how much of the fragment it covers,
 * and the ready {@code use:} with its column mapping. It reads names and types only, never a row. Deterministic: no model, no embedding.
 * The rules are those of the Rachana kit's standalone catalogue, so both backends answer the same question the same way.
 */
final class GenUiFit {

    private static final Set<String> NUMBER = Set.of("number", "integer", "decimal", "money", "float", "double", "int", "long", "bigint");
    private static final Set<String> TEXT = Set.of("text", "string", "str", "varchar");
    private static final Map<String, Set<String>> SYNONYMS = new HashMap<>();
    private static final Map<String, String> ABBREVIATIONS = Map.of("previous", "prev", "prior", "prev", "yesterday", "prev",
            "utilisation", "util", "utilization", "util", "amount", "amt", "number", "num", "quantity", "qty");

    static {
        syn("label", "name", "desk", "book", "region", "counterparty", "sector", "group", "category", "scenario");
        syn("name", "label", "desk", "book", "counterparty", "instrument", "issuer", "entity");
        syn("value", "amount", "amt", "total");
        syn("used", "usage", "utilisation", "utilization", "usedamt", "current");
        syn("limit", "lim", "limitamt", "cap", "max");
        syn("date", "day", "asof", "businessdate", "cob", "valuedate", "dt");
        syn("group", "sector", "industry", "country", "region", "desk");
        syn("headline", "title", "subject", "heading", "summary", "topic");
        syn("source", "publisher", "provider", "origin", "outlet", "agency", "author");
        syn("link", "url", "href", "uri", "permalink");
    }

    /** The kernel's generic synonyms and abbreviations with the loaded modules' (the domain words come from {@link DomainVocabulary}). */
    private record Vocab(Map<String, Set<String>> synonyms, Map<String, String> abbreviations) {

        static Vocab current() {
            Map<String, Set<String>> syn = new HashMap<>();
            SYNONYMS.forEach((k, w) -> syn.put(k, new HashSet<>(w)));
            DomainVocabulary.allColumnSynonyms().forEach((k, w) -> syn.computeIfAbsent(k, x -> new HashSet<>()).addAll(w));
            Map<String, String> abbr = new HashMap<>(ABBREVIATIONS);
            abbr.putAll(DomainVocabulary.allColumnAbbreviations());
            return new Vocab(syn, abbr);
        }
    }

    private GenUiFit() {
    }

    private static void syn(String key, String... words) {
        SYNONYMS.put(key, Set.of(words));
    }

    /** One column of a caller's table: name and type. */
    record Col(String name, String type) {
    }

    /** One caller table: its columns, and whether it is a single record rather than rows. */
    record Table(List<Col> columns, boolean record) {
    }

    // ---- the shape of a fragment ----------------------------------------------------------------------------------------------

    /** The table and value parameters a fragment declares, from its {@code params:} (a parameter is typed when it is a map with a {@code type}). */
    static Map<String, Object> shape(Map<String, Object> params) {
        Map<String, Object> tables = new LinkedHashMap<>();
        Map<String, Object> values = new LinkedHashMap<>();
        for (var e : params.entrySet()) {
            if (!(e.getValue() instanceof Map<?, ?> p)) {
                continue;
            }
            String type = String.valueOf(p.get("type"));
            boolean required = Boolean.TRUE.equals(p.get("required"));
            if ("table".equals(type)) {
                Map<String, Object> cols = new LinkedHashMap<>();
                boolean allOptional = true;
                Object declared = p.get("columns");
                if (declared instanceof Map<?, ?> dm) {
                    for (var c : dm.entrySet()) {
                        Map<?, ?> d = c.getValue() instanceof Map<?, ?> x ? x : Map.of();
                        boolean optional = Boolean.TRUE.equals(d.get("optional"));
                        allOptional &= optional;
                        Map<String, Object> col = new LinkedHashMap<>();
                        col.put("type", d.get("type"));
                        col.put("optional", optional);
                        col.put("doc", d.get("doc"));
                        cols.put(String.valueOf(c.getKey()), col);
                    }
                }
                Map<String, Object> t = new LinkedHashMap<>();
                t.put("required", required);
                t.put("columns", cols);
                t.put("open", cols.isEmpty() || allOptional);
                tables.put(e.getKey(), t);
            } else if (Set.of("number", "integer", "decimal", "money", "text", "date", "datetime", "boolean").contains(type)) {
                Map<String, Object> v = new LinkedHashMap<>();
                v.put("type", type);
                v.put("required", required);
                v.put("doc", p.get("doc"));
                values.put(e.getKey(), v);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tables", tables);
        out.put("values", values);
        return out;
    }

    // ---- the fit ---------------------------------------------------------------------------------------------------------------

    /** The result of fitting a fragment to the caller's tables. */
    record Fit(Map<String, Map<String, Object>> tables, Map<String, Map<String, Object>> values, double coverage) {

        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("coverage", coverage);
            m.put("tables", tables);
            m.put("values", values);
            return m;
        }
    }

    @SuppressWarnings("unchecked")
    static Fit fit(Map<String, Object> shape, Map<String, Table> callers) {
        Vocab vocab = Vocab.current();
        Map<String, Map<String, Object>> shapeTables = (Map<String, Map<String, Object>>) shape.get("tables");
        Map<String, Map<String, Object>> shapeValues = (Map<String, Map<String, Object>>) shape.get("values");
        Map<String, Map<String, Object>> outTables = new LinkedHashMap<>();
        Map<String, Map<String, Object>> outValues = new LinkedHashMap<>();
        int parts = 0;
        double covered = 0;
        for (var pe : shapeTables.entrySet()) {
            Map<String, Map<String, Object>> pcols = (Map<String, Map<String, Object>>) pe.getValue().get("columns");
            double[] bestRank = null;
            Map<String, Object> best = null;
            for (var te : callers.entrySet()) {
                if (te.getValue().record()) {
                    continue;
                }
                List<Col> cols = te.getValue().columns();
                List<String[]> req = new ArrayList<>();
                List<String[]> opt = new ArrayList<>();
                for (var c : pcols.entrySet()) {
                    String[] lk = {c.getKey(), kind((String) c.getValue().get("type"))};
                    (Boolean.TRUE.equals(c.getValue().get("optional")) ? opt : req).add(lk);
                }
                List<String[]> all = new ArrayList<>(req);
                all.addAll(opt);
                record Pair(double aff, boolean optional, String local, String caller) {
                }
                List<Pair> pairs = new ArrayList<>();
                for (String[] l : all) {
                    boolean isOpt = opt.contains(l);
                    for (Col c : cols) {
                        if (fits(l[1], kind(c.type()))) {
                            pairs.add(new Pair(affinity(vocab, l[0], c.name()), isOpt, l[0], c.name()));
                        }
                    }
                }
                pairs.sort(Comparator.comparingDouble((Pair p) -> -p.aff).thenComparing(Pair::optional).thenComparing(Pair::local)
                        .thenComparing(Pair::caller));
                Set<String> used = new HashSet<>();
                Map<String, String> mapping = new LinkedHashMap<>();
                double aff = 0;
                for (Pair p : pairs) {
                    if (p.aff > 0 && !mapping.containsKey(p.local) && !used.contains(p.caller)) {
                        used.add(p.caller);
                        mapping.put(p.local, p.caller);
                        aff += p.aff;
                    }
                }
                List<String> missing = new ArrayList<>();
                for (String[] l : req) {
                    if (mapping.containsKey(l[0])) {
                        continue;
                    }
                    String rest = cols.stream().filter(c -> !used.contains(c.name()) && fits(l[1], kind(c.type()))).map(Col::name).sorted()
                            .findFirst().orElse(null);
                    if (rest != null) {
                        used.add(rest);
                        mapping.put(l[0], rest);
                    } else {
                        missing.add(l[0]);
                    }
                }
                double cov = req.isEmpty() ? 1.0 : (double) (req.size() - missing.size()) / req.size();
                double[] rank = {cov, aff};
                if (bestRank == null || rank[0] > bestRank[0] || rank[0] == bestRank[0] && rank[1] > bestRank[1]) {
                    bestRank = rank;
                    best = new LinkedHashMap<>();
                    best.put("table", te.getKey());
                    best.put("coverage", round(cov, 3));
                    best.put("mapping", mapping);
                    best.put("missing", missing);
                }
            }
            if (best != null) {
                outTables.put(pe.getKey(), best);
            }
            if (Boolean.TRUE.equals(pe.getValue().get("required"))) {
                parts++;
                covered += best == null ? 0 : (double) best.get("coverage");
            }
        }
        record VPair(double aff, String value, String table, String field) {
        }
        List<VPair> vpairs = new ArrayList<>();
        for (var ve : shapeValues.entrySet()) {
            for (var te : callers.entrySet()) {
                if (!te.getValue().record()) {
                    continue;
                }
                for (Col c : te.getValue().columns()) {
                    if (fits(kind((String) ve.getValue().get("type")), kind(c.type()))) {
                        vpairs.add(new VPair(affinity(vocab, ve.getKey(), c.name()), ve.getKey(), te.getKey(), c.name()));
                    }
                }
            }
        }
        vpairs.sort(Comparator.comparingDouble((VPair p) -> -p.aff).thenComparing(VPair::value).thenComparing(VPair::table)
                .thenComparing(VPair::field));
        Set<String> taken = new HashSet<>();
        for (VPair p : vpairs) {
            if (p.aff > 0 && !outValues.containsKey(p.value) && taken.add(p.table + "\u0000" + p.field)) {
                Map<String, Object> v = new LinkedHashMap<>();
                v.put("table", p.table);
                v.put("field", p.field);
                outValues.put(p.value, v);
            }
        }
        for (var ve : shapeValues.entrySet()) {
            if (Boolean.TRUE.equals(ve.getValue().get("required"))) {
                parts++;
                covered += outValues.containsKey(ve.getKey()) ? 1 : 0;
            }
        }
        return new Fit(outTables, outValues, parts == 0 ? 0.0 : round(covered / parts, 3));
    }

    /** A ready {@code use:}: the doc's example, or the mapping a fit found. */
    static Map<String, Object> use(String ref, Map<String, Object> doc, Fit fit) {
        if (fit == null || fit.tables().isEmpty() && fit.values().isEmpty()) {
            if (doc.get("example") instanceof Map<?, ?> ex && ex.get("use") != null) {
                Map<String, Object> m = new LinkedHashMap<>();
                ex.forEach((k, v) -> m.put(String.valueOf(k), v));
                return m;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("use", ref);
            m.put("with", Map.of());
            return m;
        }
        Map<String, Object> with = new LinkedHashMap<>();
        for (var t : fit.tables().entrySet()) {
            Map<?, ?> mapping = (Map<?, ?>) t.getValue().get("mapping");
            String from = "$." + t.getValue().get("table");
            if (mapping.isEmpty()) {
                with.put(t.getKey(), from);
            } else {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("from", from);
                m.put("columns", mapping);
                with.put(t.getKey(), m);
            }
        }
        for (var v : fit.values().entrySet()) {
            with.put(v.getKey(), "$." + v.getValue().get("table") + "." + v.getValue().get("field"));
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("use", ref);
        m.put("with", with);
        return m;
    }

    // ---- names and types ---------------------------------------------------------------------------------------------------------

    private static String norm(String s) {
        return s.toLowerCase().replaceAll("[^a-z0-9]", "");
    }

    static String kind(String t) {
        String x = t == null ? "" : t.toLowerCase().replaceAll("\\?+$", "");
        if (NUMBER.contains(x)) {
            return "number";
        }
        if (TEXT.contains(x)) {
            return "text";
        }
        if (x.equals("date")) {
            return "date";
        }
        if (Set.of("datetime", "timestamp", "date-time").contains(x)) {
            return "datetime";
        }
        if (x.equals("boolean") || x.equals("bool")) {
            return "boolean";
        }
        return x.isEmpty() ? "any" : x;
    }

    private static boolean fits(String local, String caller) {
        return local.equals("any") || local.equals(caller)
                || local.equals("date") && caller.equals("datetime")
                || local.equals("text") && (caller.equals("date") || caller.equals("datetime"));
    }

    private static double affinity(Vocab vocab, String local, String caller) {
        String a = norm(local);
        String b = norm(caller);
        if (a.equals(b)) {
            return 1.0;
        }
        if (vocab.synonyms().getOrDefault(a, Set.of()).contains(b) || vocab.synonyms().getOrDefault(b, Set.of()).contains(a)) {
            return 0.8;
        }
        if (!a.isEmpty() && !b.isEmpty() && (b.contains(a) || a.contains(b))) {
            return 0.6;
        }
        for (String syn : vocab.synonyms().getOrDefault(a, Set.of())) {
            if (b.contains(syn)) {
                return 0.5;
            }
        }
        Set<String> lt = parts(vocab, local);
        Set<String> ct = parts(vocab, caller);
        if (!lt.isEmpty() && !ct.isEmpty()) {
            double share = (double) lt.stream().filter(ct::contains).count() / lt.size();
            return share == 1 ? 0.5 : round(0.3 * share, 3);
        }
        return 0.0;
    }

    private static Set<String> parts(Vocab vocab, String name) {
        Set<String> out = new TreeSet<>();
        var m = java.util.regex.Pattern.compile("[a-z]+|[0-9]+").matcher(name.replaceAll("([a-z])([A-Z])", "$1 $2").toLowerCase());
        while (m.find()) {
            String w = m.group();
            if (!Character.isDigit(w.charAt(0))) {
                out.add(vocab.abbreviations().getOrDefault(w, w));
            }
        }
        return out;
    }

    static double round(double v, int digits) {
        double f = Math.pow(10, digits);
        return Math.round(v * f) / f;
    }

    /** The caller's {@code tables} body ({@code {name: {columns: [{name, type}], as?: rows|record}}}) as typed tables; a malformed one is refused. */
    @SuppressWarnings("unchecked")
    static Map<String, Table> tables(Object body) {
        Map<String, Table> out = new TreeMap<>();
        if (body == null) {
            return out;
        }
        if (!(body instanceof Map<?, ?> m) || m.size() > 20) {
            throw GenUiException.bad("tables must be an object of at most 20 tables: {name: {columns: [{name, type}]}}");
        }
        for (var e : ((Map<String, Object>) m).entrySet()) {
            if (!(e.getValue() instanceof Map<?, ?> t) || !(t.get("columns") instanceof List<?> cols) || cols.size() > 500) {
                throw GenUiException.bad("table " + e.getKey() + " needs columns: [{name, type}] (at most 500)");
            }
            List<Col> cs = new ArrayList<>();
            for (Object c : cols) {
                if (!(c instanceof Map<?, ?> cm) || !(cm.get("name") instanceof String n) || n.isBlank()) {
                    throw GenUiException.bad("a column of " + e.getKey() + " has no name");
                }
                cs.add(new Col(n, cm.get("type") instanceof String s ? s : null));
            }
            out.put(e.getKey(), new Table(cs, "record".equals(t.get("as"))));
        }
        return out;
    }
}
