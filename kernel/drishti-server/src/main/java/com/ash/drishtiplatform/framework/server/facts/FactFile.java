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
package com.ash.drishtiplatform.framework.server.facts;

import com.ash.drishtiplatform.framework.server.facts.Fact.Bar;
import com.ash.drishtiplatform.framework.server.facts.Fact.Kind;
import com.ash.drishtiplatform.framework.server.facts.Fact.Picture;
import com.ash.drishtiplatform.framework.server.facts.Fact.Step;
import com.ash.drishtiplatform.rachana.el.Expr;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;

/**
 * A pack's facts file read: {@code facts: 2} (Rachana-EL) and a list under {@code items}. A fact with a problem is left out with its reason
 * and the others stand. Every expression and text is compiled here, so a mistake in a file is found when it is read, never when a person
 * opens Home.
 */
final class FactFile {

    /** The facts of one file and its problems. */
    record Parsed(List<Fact> facts, List<String> problems) {}

    static final String FILE = "config/facts.yaml";
    static final int VERSION = 2;
    static final int MAX_EACH = 500;
    private static final Set<String> PICTURES = Set.of("bars", "share", "line");
    private static final Set<String> TONES = Set.of("base", "alert", "muted");
    private static final Set<String> FACT_KEYS = Set.of("id", "domain", "title", "needs", "steps", "when", "text", "why", "picture", "open", "what",
            "knowledge");
    private static final Set<String> STEP_BASE_KEYS = Set.of("as", "params", "each", "limit", "where", "order", "desc");
    private static final Set<String> SPECIAL = Set.of("search", "raw", "let", "pick");

    private FactFile() {}

    /** The facts of {@code doc} (a file read as data) for {@code pack}; {@code engines} says which words are an engine's id. */
    static Parsed parse(Object doc, String pack, Predicate<String> engines) {
        String where0 = pack + "/" + FILE;
        if (!(doc instanceof Map<?, ?> m) || !(m.get("facts") instanceof Number v && v.intValue() == VERSION) || !(m.get("items") instanceof List<?> items)) {
            return new Parsed(List.of(), List.of(where0 + ": needs 'facts: " + VERSION + "' and a list under 'items'"));
        }
        List<Fact> out = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        int i = 0;
        for (Object raw : items) {
            i++;
            String where = where0 + " item " + i;
            try {
                if (!(raw instanceof Map<?, ?> f)) {
                    throw new IllegalArgumentException(where + ": a fact is a mapping");
                }
                String id = str(f.get("id")).strip();
                where = where0 + " fact " + (id.isEmpty() ? String.valueOf(i) : id);
                Set<String> unknown = new TreeSet<>();
                f.keySet().forEach(k -> {
                    if (!FACT_KEYS.contains(String.valueOf(k))) {
                        unknown.add(String.valueOf(k));
                    }
                });
                if (!unknown.isEmpty()) {
                    throw new IllegalArgumentException(where + ": unknown key(s) " + String.join(", ", unknown));
                }
                if (id.isEmpty() || !seen.add(id) || !id.chars().allMatch(c -> Character.isLetterOrDigit(c) || c == '-')) {
                    throw new IllegalArgumentException(where + ": id is needed, unique, letters, digits and hyphens");
                }
                for (String key : List.of("domain", "text", "open", "steps")) {
                    if (f.get(key) == null || "".equals(f.get(key)) || f.get(key) instanceof List<?> l && l.isEmpty()) {
                        throw new IllegalArgumentException(where + ": '" + key + "' is needed");
                    }
                }
                List<String> needs = new ArrayList<>(List.of(pack));
                if (f.get("needs") != null) {
                    if (!(f.get("needs") instanceof List<?> n)) {
                        throw new IllegalArgumentException(where + ": needs is a list of packs");
                    }
                    n.forEach(x -> {
                        if (!needs.contains(String.valueOf(x))) {
                            needs.add(String.valueOf(x));
                        }
                    });
                }
                needs.sort(null);
                List<Step> steps = new ArrayList<>();
                int j = 0;
                if (!(f.get("steps") instanceof List<?> rawSteps)) {
                    throw new IllegalArgumentException(where + ": steps is a list");
                }
                for (Object s : rawSteps) {
                    steps.add(step(s, where + " step " + (++j), engines));
                }
                out.add(new Fact(id, pack, str(f.get("domain")), f.get("title") == null ? id : str(f.get("title")), needs, steps,
                        f.get("when") == null ? null : expr(f.get("when")), text(f.get("text"), where), f.get("why") == null ? null : text(f.get("why"), where),
                        picture(f.get("picture"), where), text(f.get("open"), where), f.get("what") == null ? "" : str(f.get("what")),
                        f.get("knowledge") == null ? "" : str(f.get("knowledge"))));
            } catch (RuntimeException e) {
                String msg = String.valueOf(e.getMessage());
                problems.add(msg.startsWith(where0) ? msg : where + ": " + msg);
            }
        }
        return new Parsed(out, problems);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static Expr expr(Object source) {
        String s = str(source).strip();
        try {
            return FactScope.compile(s);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("cannot read '" + s + "': " + e.getMessage());
        }
    }

    private static FactText text(Object value, String where) {
        if (!(value instanceof String s) || s.isBlank()) {
            throw new IllegalArgumentException(where + ": a text is needed");
        }
        return new FactText(String.join(" ", s.strip().split("\\s+")));
    }

    private static Step step(Object raw, String where, Predicate<String> engines) {
        if (!(raw instanceof Map<?, ?> m)) {
            throw new IllegalArgumentException(where + ": a step is a mapping");
        }
        Set<String> unknown = new TreeSet<>();
        List<String> present = new ArrayList<>();
        for (Object k : m.keySet()) {
            String key = String.valueOf(k);
            if (SPECIAL.contains(key) || engines.test(key)) {
                present.add(key);
            } else if (!STEP_BASE_KEYS.contains(key)) {
                unknown.add(key);
            }
        }
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException(where + ": unknown key(s) " + String.join(", ", unknown));
        }
        if (present.size() != 1) {
            throw new IllegalArgumentException(where + ": one of search, raw, let, pick or an engine per step");
        }
        String name = str(m.get("as")).strip();
        if (name.isEmpty() || !Character.isJavaIdentifierStart(name.charAt(0)) || name.startsWith("_") || name.equals("it") || name.equals("asOf")
                || !name.chars().allMatch(Character::isJavaIdentifierPart)) {
            throw new IllegalArgumentException(where + ": 'as' names the step's result (a name, not it or asOf)");
        }
        String word = present.get(0);
        Object value = m.get(word);
        int limit = m.get("limit") instanceof Number n && n.intValue() > 0 ? n.intValue() : 100;
        boolean desc = !(m.get("desc") instanceof Boolean b) || b;
        Map<String, FactText> params = new LinkedHashMap<>();
        if (m.get("params") != null) {
            if (!(m.get("params") instanceof Map<?, ?> pm)) {
                throw new IllegalArgumentException(where + ": params is a mapping");
            }
            pm.forEach((k, v) -> params.put(String.valueOf(k), new FactText(str(v))));
        }
        Expr each = m.get("each") == null ? null : expr(m.get("each"));
        boolean fetch = !word.equals("let") && !word.equals("pick");
        if (each != null) {
            if (!fetch) {
                throw new IllegalArgumentException(where + ": each goes with a fetch (search, raw or an engine)");
            }
            limit = Math.max(1, Math.min(MAX_EACH, limit));
        }
        Kind kind = switch (word) {
            case "search" -> Kind.SEARCH;
            case "raw" -> Kind.RAW;
            case "let" -> Kind.LET;
            case "pick" -> Kind.PICK;
            default -> Kind.ENGINE;
        };
        Expr where2 = null;
        Expr order = null;
        if (kind == Kind.PICK) {
            where2 = m.get("where") == null ? null : expr(m.get("where"));
            order = m.get("order") == null ? null : expr(m.get("order"));
        } else if (m.get("where") != null || m.get("order") != null) {
            throw new IllegalArgumentException(where + ": where and order go with pick");
        }
        switch (kind) {
            case ENGINE -> {
                String path = str(value);
                if (!path.startsWith("/") || path.contains("..") || path.contains("?")) {
                    throw new IllegalArgumentException(where + ": " + word + " takes an API path such as /tree (parameters under params)");
                }
                return new Step(name, kind, word, new FactText(path), null, null, params, each, limit, null, null, null, desc);
            }
            case SEARCH -> {
                return new Step(name, kind, word, text(value, where), null, null, params, each, limit, null, null, null, desc);
            }
            case RAW -> {
                if (!(value instanceof Map<?, ?> r) || r.get("kind") == null || r.get("id") == null) {
                    throw new IllegalArgumentException(where + ": raw takes {kind, id}");
                }
                return new Step(name, kind, word, null, text(r.get("kind"), where), text(str(r.get("id")), where), params, each, limit, null, null, null, desc);
            }
            default -> {
                return new Step(name, kind, word, null, null, null, params, each, limit, expr(value), where2, order, desc);
            }
        }
    }

    private static Picture picture(Object raw, String where) {
        if (raw == null) {
            return null;
        }
        if (!(raw instanceof Map<?, ?> p) || !PICTURES.contains(str(p.get("type")))) {
            throw new IllegalArgumentException(where + ": picture.type is one of bars, line, share");
        }
        String type = str(p.get("type"));
        FactText caption = p.get("caption") == null ? null : text(p.get("caption"), where);
        FactText label = p.get("label") == null ? null : text(p.get("label"), where);
        switch (type) {
            case "bars" -> {
                if (!(p.get("bars") instanceof List<?> bars) || bars.size() < 2 || bars.size() > 6) {
                    throw new IllegalArgumentException(where + ": bars has 2 to 6 bars");
                }
                List<Bar> out = new ArrayList<>();
                for (Object b : bars) {
                    if (!(b instanceof Map<?, ?> bm) || !bm.containsKey("value") || !bm.containsKey("label")) {
                        throw new IllegalArgumentException(where + ": a bar has label and value");
                    }
                    String tone = bm.get("tone") == null ? "base" : str(bm.get("tone"));
                    if (!TONES.contains(tone)) {
                        throw new IllegalArgumentException(where + ": a bar's tone is one of alert, base, muted");
                    }
                    String format = bm.get("format") == null ? "money" : str(bm.get("format"));
                    if (!FactFormats.known(format)) {
                        throw new IllegalArgumentException(where + ": unknown bar format '" + format + "'");
                    }
                    out.add(new Bar(text(bm.get("label"), where), expr(bm.get("value")), tone, format));
                }
                return new Picture(type, caption, label, out, null, null, null, null, null, null);
            }
            case "share" -> {
                String format = p.get("format") == null ? "pct1" : str(p.get("format"));
                if (!FactFormats.known(format)) {
                    throw new IllegalArgumentException(where + ": unknown share format '" + format + "'");
                }
                return new Picture(type, caption, label, null, expr(p.get("value") == null ? "" : p.get("value")), expr(p.get("of") == null ? "1" : p.get("of")),
                        format, null, null, null);
            }
            default -> {
                return new Picture(type, caption, label, null, null, null, null, expr(p.get("values") == null ? "" : p.get("values")),
                        p.get("labels") == null ? null : expr(p.get("labels")), p.get("mark") == null ? null : expr(p.get("mark")));
            }
        }
    }
}
