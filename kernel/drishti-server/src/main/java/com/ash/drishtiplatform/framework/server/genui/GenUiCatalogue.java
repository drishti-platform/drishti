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

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Pattern;

/**
 * The fragment catalogue (GenUI, docs/guides/API_REFERENCE.md): one entry per fragment and major, built from its {@code doc:} block (the only
 * prose it reads) and its declared interface. Built once from the {@link GenUiSource}, <b>unfiltered and immutable</b>, and rebuilt only when
 * the source's fingerprint changes; <b>every question is filtered per request</b> by the caller's visibility, and nothing is cached by a
 * result, so one user's answer is never another's. Ranking (text weights, rarer words count more) runs over the entries the caller sees
 * only, so a score reveals nothing about a fragment the caller may not see.
 */
public final class GenUiCatalogue {

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final Pattern WORD = Pattern.compile("[a-z0-9&]+");
    private static final Set<String> STOP = Set.of("a", "an", "the", "by", "of", "for", "and", "or", "in", "on", "to", "with", "per", "show", "me",
            "what", "is", "it", "its", "as", "at", "from", "each", "one", "all", "my", "our", "screen", "panel", "board", "view",
            // pronouns and question words carry no subject ("who" and "when" stay: they name a column's subject)
            "their", "they", "them", "we", "you", "your", "us", "whom", "which", "how", "where", "that", "this", "are", "was", "were", "be", "do",
            "did", "does", "can", "i", "have", "has", "much", "many");
    private static final Map<String, Double> WEIGHTS = new LinkedHashMap<>();
    /** The most results one search answers. */
    public static final int MAX_LIMIT = 25;
    /** The longest query text. */
    public static final int MAX_QUERY = 400;

    static {
        WEIGHTS.put("name", 5.0);
        WEIGHTS.put("keywords", 3.0);
        WEIGHTS.put("summary", 2.0);
        WEIGHTS.put("use-when", 2.0);
        WEIGHTS.put("tags", 2.0);
        WEIGHTS.put("category", 1.5);
        WEIGHTS.put("description", 1.0);
    }

    /** One fragment of the catalogue. */
    public static final class Entry {
        private final GenUiSource.Raw raw;
        private final Map<String, Object> params;
        private final Map<String, Object> slots;
        private final List<Object> emits;
        private final Map<String, Object> shape;
        private final Map<String, List<String>> text = new HashMap<>();

        Entry(GenUiSource.Raw raw) {
            this.raw = raw;
            Map<String, Object> file = Map.of();
            try {
                file = YAML.readValue(raw.text().replace("%{", "_{"), new TypeReference<Map<String, Object>>() { });
            } catch (Exception | StackOverflowError e) {
                // a file that does not parse is listed by its doc alone
            }
            this.params = file.get("params") instanceof Map<?, ?> p ? cast(p) : Map.of();
            this.slots = file.get("slots") instanceof Map<?, ?> s ? cast(s) : Map.of();
            this.emits = file.get("emits") instanceof List<?> l ? new ArrayList<>(l) : List.of();
            this.shape = GenUiFit.shape(params);
            Map<String, Object> d = raw.doc();
            text.put("name", tokens(raw.name().replace('-', ' ')));
            for (String f : List.of("keywords", "summary", "use-when", "tags", "category", "description", "avoid-when")) {
                text.put(f, tokens(d.get(f)));
            }
        }

        public String id() {
            return raw.library() + "/" + raw.name() + "@" + raw.major();
        }

        /** How a Sutra's {@code use:} names it (the kit's plain {@code name@N}, a library's {@code lib/name@N}). */
        public String ref() {
            return raw.ref();
        }

        public String library() {
            return raw.library();
        }

        public String name() {
            return raw.name();
        }

        public int major() {
            return raw.major();
        }

        public String origin() {
            return raw.origin();
        }

        /** The owning pack, or null. */
        public String pack() {
            return raw.pack();
        }

        /** The module that owns the pack, or null. */
        public String module() {
            return raw.module();
        }

        String category() {
            return raw.doc().get("category") instanceof String s ? s : "";
        }

        Map<String, Object> summary(double score, GenUiFit.Fit fit) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id());
            m.put("library", library());
            m.put("name", name());
            m.put("major", major());
            m.put("origin", origin());
            m.put("doc", raw.doc());
            m.put("shape", shape);
            if (fit != null) {
                m.put("fit", fit.json());
            }
            m.put("use", GenUiFit.use(raw.ref(), raw.doc(), fit));
            m.put("score", GenUiFit.round(score, 3));
            return m;
        }

        Map<String, Object> full(GenUiFit.Fit fit) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("found", true);
            m.put("id", id());
            m.put("library", library());
            m.put("name", name());
            m.put("major", major());
            m.put("origin", origin());
            m.put("doc", raw.doc());
            m.put("shape", shape);
            m.put("params", params);
            m.put("slots", slots);
            m.put("emits", emits);
            m.put("use", GenUiFit.use(raw.ref(), raw.doc(), fit));
            m.put("libraries_line", raw.libraryVersion().isEmpty() ? "" : library() + "@" + major());
            m.put("library_version", raw.libraryVersion());
            m.put("source", raw.text());
            return m;
        }
    }

    /** The unfiltered entries, as of one fingerprint. */
    private record Snapshot(String fingerprint, List<Entry> entries) {
    }

    private final GenUiSource source;
    private volatile Snapshot snapshot;

    public GenUiCatalogue(GenUiSource source) {
        this.source = source;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    /** The entries now, rebuilt when the source changed; sorted by id; not filtered. */
    private List<Entry> entries() {
        String fp = source.fingerprint();
        Snapshot s = snapshot;
        if (s == null || !s.fingerprint().equals(fp)) {
            synchronized (this) {
                s = snapshot;
                if (s == null || !s.fingerprint().equals(fp)) {
                    List<Entry> built = new ArrayList<>();
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    for (GenUiSource.Raw r : source.fragments()) {
                        Entry e = new Entry(r);
                        if (seen.add(e.id())) {
                            built.add(e);
                        }
                    }
                    built.sort(Comparator.comparing(Entry::id));
                    s = new Snapshot(fp, List.copyOf(built));
                    snapshot = s;
                }
            }
        }
        return s.entries();
    }

    /** The search: a request's words, the shape of its tables, filters and a limit. */
    public record Query(String query, Map<String, GenUiFit.Table> tables, String library, String category, int limit) {

        /** A validated query from a request body ({@code query}, {@code tables}, {@code library}, {@code category}, {@code limit}). */
        public static Query of(Map<String, Object> body) {
            Map<String, Object> b = body == null ? Map.of() : body;
            String q = b.get("query") == null ? "" : String.valueOf(b.get("query"));
            if (q.length() > MAX_QUERY) {
                throw GenUiException.bad("query is at most " + MAX_QUERY + " characters");
            }
            int limit = 10;
            if (b.get("limit") != null) {
                if (!(b.get("limit") instanceof Number n) || n.intValue() < 1) {
                    throw GenUiException.bad("limit is a whole number from 1 to " + MAX_LIMIT);
                }
                limit = Math.min(n.intValue(), MAX_LIMIT);
            }
            return new Query(q, GenUiFit.tables(b.get("tables")), str(b.get("library")), str(b.get("category")), limit);
        }

        private static String str(Object o) {
            return o instanceof String s ? s : "";
        }
    }

    /** What a search answers: the ranked results, the entries' count, and the categories among the entries the caller sees. */
    public record Found(List<Map<String, Object>> results, List<String> categories) {

        public Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("results", results);
            m.put("count", results.size());
            m.put("categories", categories);
            return m;
        }
    }

    /** Search over the entries {@code visible} lets through. */
    public Found search(Query q, Predicate<Entry> visible) {
        List<Entry> seen = entries().stream().filter(visible).toList();
        Map<String, Integer> df = new HashMap<>();
        for (Entry e : seen) {
            java.util.Set<String> words = new java.util.HashSet<>();
            WEIGHTS.keySet().forEach(f -> words.addAll(e.text.get(f)));
            words.forEach(w -> df.merge(w, 1, Integer::sum));
        }
        int n = Math.max(seen.size(), 1);
        List<String> words = tokens(q.query());
        record Scored(Entry e, double score, GenUiFit.Fit fit) {
        }
        List<Scored> scored = new ArrayList<>();
        for (Entry e : seen) {
            if (!q.library().isEmpty() && !e.library().equals(q.library()) || !q.category().isEmpty() && !e.category().equals(q.category())) {
                continue;
            }
            double ts = words.isEmpty() ? 0 : textScore(e, words, df, n);
            GenUiFit.Fit fit = q.tables().isEmpty() ? null : GenUiFit.fit(e.shape, q.tables());
            if (!words.isEmpty() && ts == 0 && !(fit != null && fit.coverage() >= 1.0)) {
                continue;
            }
            if (words.isEmpty() && fit != null && fit.coverage() == 0) {
                continue;
            }
            scored.add(new Scored(e, ts + (fit == null ? 0 : 4.0 * fit.coverage()), fit));
        }
        scored.sort(Comparator.comparingDouble((Scored s) -> -s.score).thenComparing(s -> s.e.id()));
        List<Map<String, Object>> out = scored.stream().limit(q.limit()).map(s -> s.e.summary(s.score, s.fit)).toList();
        TreeSet<String> categories = new TreeSet<>();
        seen.forEach(e -> {
            if (!e.category().isEmpty()) {
                categories.add(e.category());
            }
        });
        return new Found(out, List.copyOf(categories));
    }

    /**
     * One fragment, the newest major unless {@code major} is given, as the caller sees it; empty for an unknown fragment and for one the
     * caller may not see alike (never a different answer). With {@code tables} the {@code use} maps the caller's columns.
     */
    public Optional<Map<String, Object>> get(String library, String name, Integer major, Map<String, GenUiFit.Table> tables,
            Predicate<Entry> visible) {
        return entries().stream().filter(e -> e.library().equals(library) && e.name().equals(name) && (major == null || e.major() == major))
                .filter(visible).max(Comparator.comparingInt(Entry::major))
                .map(e -> e.full(tables == null || tables.isEmpty() ? null : GenUiFit.fit(e.shape, tables)));
    }

    /** Whether the caller sees a fragment a {@code use:} names ({@code lib/name@N}, the kit's {@code name@N}, or either without {@code @N}). */
    public boolean has(String ref, Predicate<Entry> visible) {
        boolean major = ref.contains("@");
        return entries().stream().filter(visible).anyMatch(e -> major ? e.id().equals(ref) || e.ref().equals(ref)
                : e.id().startsWith(ref + "@") || e.ref().startsWith(ref + "@"));
    }

    /** The number of fragments in the unfiltered catalogue (for the operator's overview, never for a caller). */
    /** The {@code aggregates:} of the doc of the fragment a {@code use:} names (Rachana 1.4.0), empty when it has none or the caller may not see it. */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> aggregates(String ref, Predicate<Entry> visible) {
        boolean major = ref.contains("@");
        return entries().stream().filter(visible).filter(e -> major ? e.id().equals(ref) || e.ref().equals(ref) : e.id().startsWith(ref + "@") || e.ref().startsWith(ref + "@"))
                .findFirst().map(e -> e.raw.doc().get("aggregates") instanceof List<?> l
                        ? l.stream().filter(x -> x instanceof Map<?, ?>).map(x -> (Map<String, Object>) x).toList() : List.<Map<String, Object>>of())
                .orElse(List.of());
    }

    public int size() {
        return entries().size();
    }

    private double textScore(Entry e, List<String> words, Map<String, Integer> df, int n) {
        double score = 0;
        for (String w : new TreeSet<>(words)) {
            for (var f : WEIGHTS.entrySet()) {
                if (e.text.get(f.getKey()).contains(w)) {
                    int c = df.getOrDefault(w, 0);
                    score += f.getValue() * (c == 0 ? 1.0 : Math.log(1 + (double) n / c));
                    break;
                }
            }
        }
        return score;
    }

    static List<String> tokens(Object text) {
        String t = text instanceof List<?> l ? String.join(" ", l.stream().map(String::valueOf).toList()) : text == null ? "" : String.valueOf(text);
        List<String> out = new ArrayList<>();
        var m = WORD.matcher(t.toLowerCase().replace("p&l", "pnl"));
        while (m.find()) {
            String w = m.group();
            if (STOP.contains(w)) {
                continue;
            }
            out.add(stem(w));
        }
        return out;
    }

    /** One light, deterministic stem for both sides of a match (a request's word and a doc's word), as in the Rachana kit's catalogue.py:
     * quote, quoted and quotes meet, as do breach, breaching and breaches. Short words, words ending in "ss" and words with digits are left alone. */
    static String stem(String word) {
        String w = word;
        if (w.length() <= 3 || !w.chars().allMatch(c -> c >= 'a' && c <= 'z')) {
            return w;
        }
        if (w.endsWith("ies") && w.length() > 4) {
            w = w.substring(0, w.length() - 3) + "y";
        } else if (w.endsWith("ing") && w.length() > 5) {
            w = w.substring(0, w.length() - 3);
        } else if (w.endsWith("ed") && w.length() > 4) {
            w = w.substring(0, w.length() - 2);
        } else if ((w.endsWith("es") && w.length() > 4 && "sxz".indexOf(w.charAt(w.length() - 3)) >= 0) || w.endsWith("ches") || w.endsWith("shes")) {
            w = w.substring(0, w.length() - 2);
        } else if (w.endsWith("s") && !w.endsWith("ss")) {
            w = w.substring(0, w.length() - 1);
        }
        if (w.length() > 4 && w.endsWith("e")) {
            w = w.substring(0, w.length() - 1);
        }
        return w;
    }
}
