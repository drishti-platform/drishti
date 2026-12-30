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

import com.ash.drishtiplatform.ai.api.llm.Canonical.ChatMessage;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.rachana.AnswerSchema;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The direct profile of Ask (Sutra S3 d): for a small model that cannot hold a tool loop. The server does the retrieval (the caller's tables the
 * question names, the fragments the catalogue's own search matches to them, as the caller sees both), the model writes ONE answer held to the
 * per-request answer schema (Rachana {@link AnswerSchema}: the offered ids, the offered columns), and the server's check judges it; a refused answer
 * goes back with each problem's {@code code}, {@code message}, {@code range}, {@code expected} and {@code fix}, at most {@code checks} times. The
 * answer is read by {@link AnswerSchema#read} (the one reader, the evaluation's too): {@code DECLINED:} or {@code ASK:} at the start of its
 * reasoning is an ending, and its floor panel is never drawn. The endings are the tool loop's. Everything here is plain functions over one
 * call: nothing is kept.
 */
final class GenUiAskDirect {

    /** The tables offered to the model at most (the ones the question names first). */
    static final int TABLES_MAX = 5;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory().disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER)
            .enable(YAMLGenerator.Feature.MINIMIZE_QUOTES).enable(YAMLGenerator.Feature.ALWAYS_QUOTE_NUMBERS_AS_STRINGS));

    private GenUiAskDirect() {}

    /**
     * The direct profile's prompt card ({@code drishti.genui.ask.direct.card}: a file; the reference card is Rachana's
     * {@code eval/cards/sutra-direct.md}). It must fit {@link GenUiAskCard#MAX_CHARS} and teach both endings; a card that does not is refused and
     * the direct profile answers "switched off".
     */
    record Card(String text, String hash, String problem) {
        boolean usable() {
            return problem == null;
        }

        static Card load(String path) {
            if (path == null || path.isBlank()) {
                return new Card("", "", "no prompt card for the direct profile: set drishti.genui.ask.direct.card to its file");
            }
            String text;
            try {
                text = Files.readString(Path.of(path.strip()), StandardCharsets.UTF_8).strip();
            } catch (IOException | RuntimeException e) {
                return new Card("", "", "the direct profile's card could not be read from " + path.strip() + ": " + e.getMessage());
            }
            String hash = com.ash.drishtiplatform.tools.codec.Hashes.sha256Hex(text).substring(0, 16);
            if (text.isEmpty() || text.length() > GenUiAskCard.MAX_CHARS) {
                return new Card("", hash, "the direct profile's card is " + text.length() + " characters; 1 to " + GenUiAskCard.MAX_CHARS);
            }
            if (!text.contains(AnswerSchema.DECLINED) || !text.contains(AnswerSchema.ASK)) {
                return new Card("", hash, "the direct profile's card does not teach the endings " + AnswerSchema.DECLINED + " and " + AnswerSchema.ASK);
            }
            return new Card(text, hash, null);
        }
    }

    /** One question's offer: the tables, the matched fragments (each as {@code get} answers it), the answer schema (JSON text) and the opening messages. */
    record Prompt(List<GenUiData.Table> tables, List<Map<String, Object>> found, String schema, List<ChatMessage> messages) {}

    /** The offer for {@code question} as {@code who} sees the data and the catalogue. */
    static Prompt prompt(Principal who, String question, GenUiData data, GenUiCatalogue catalogue, GenUiVisibility visibility, Card card, int fragments, int shots) {
        List<GenUiData.Table> tables = offered(data.tables(who), question, TABLES_MAX);
        Map<String, GenUiFit.Table> shapes = new LinkedHashMap<>();
        Map<String, Object> schemaTables = new LinkedHashMap<>();
        for (GenUiData.Table t : tables) {
            shapes.put(t.name(), new GenUiFit.Table(t.columns().stream().map(c -> new GenUiFit.Col(c.name(), c.type())).toList(), false));
            schemaTables.put(t.name(), Map.of("columns", t.columns().stream().map(GenUiData.Col::name).toList()));
        }
        List<Map<String, Object>> found = new ArrayList<>();
        if (!tables.isEmpty()) {
            for (Map<String, Object> hit : catalogue.search(new GenUiCatalogue.Query(GenUiAsk.cut(GenUiAsk.flat(question), GenUiCatalogue.MAX_QUERY), shapes, "", "",
                    Math.max(1, Math.min(GenUiCatalogue.MAX_LIMIT, fragments))), visibility.of(who)).results()) {
                catalogue.get(String.valueOf(hit.get("library")), String.valueOf(hit.get("name")), ((Number) hit.get("major")).intValue(), shapes, visibility.ofCall(who))
                        .ifPresent(found::add);
            }
        }
        Map<String, Object> offer = new LinkedHashMap<>();
        offer.put("fragments", found.stream().map(GenUiAskDirect::offered).toList());
        offer.put("tables", schemaTables);
        offer.put("formats", List.of());
        String schema;
        try {
            schema = JSON.writeValueAsString(AnswerSchema.build(offer));
        } catch (IOException e) {
            throw new IllegalStateException("the answer schema could not be written", e);
        }
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(card.text() + "\n\nOffered fragments:\n" + menu(found)));
        messages.addAll(shots(found, shots));
        messages.add(ChatMessage.user(GenUiAsk.flat(question) + "\n" + tablesText(tables)));
        return new Prompt(tables, found, schema, messages);
    }

    /** The caller's tables the question names most (words of the question in a table's name, title or column names), at most {@code max}; all of them, in order, when none is named. */
    static List<GenUiData.Table> offered(List<GenUiData.Table> all, String question, int max) {
        Set<String> words = new TreeSet<>();
        for (String w : (question == null ? "" : question).toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (w.length() > 2) {
                words.add(GenUiCatalogue.stem(w));
            }
        }
        Map<GenUiData.Table, Integer> score = new LinkedHashMap<>();
        for (GenUiData.Table t : all) {
            StringBuilder text = new StringBuilder(t.name()).append(' ').append(t.title() == null ? "" : t.title());
            t.columns().forEach(c -> text.append(' ').append(c.name()));
            Set<String> have = new TreeSet<>();
            for (String w : text.toString().replace('_', ' ').replace('.', ' ').toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
                if (!w.isEmpty()) {
                    have.add(GenUiCatalogue.stem(w));
                }
            }
            score.put(t, (int) words.stream().filter(have::contains).count());
        }
        List<GenUiData.Table> hit = all.stream().filter(t -> score.get(t) > 0).sorted(Comparator.comparingInt((GenUiData.Table t) -> -score.get(t))).toList();
        return (hit.isEmpty() ? all : hit).stream().limit(max).toList();
    }

    /** The offer's entry of one fragment (its id, its parameters' type, required and options, whether it has slots): a field selection; the schema is AnswerSchema's. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> offered(Map<String, Object> found) {
        Map<String, Object> params = new LinkedHashMap<>();
        if (found.get("params") instanceof Map<?, ?> ps) {
            for (Map.Entry<?, ?> e : ps.entrySet()) {
                Map<String, Object> p = e.getValue() instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
                Map<String, Object> o = new LinkedHashMap<>();
                o.put("type", String.valueOf(p.get("type")));
                o.put("required", Boolean.TRUE.equals(p.get("required")));
                if (p.get("options") instanceof List<?> opts) {
                    o.put("options", opts.stream().map(String::valueOf).toList());
                }
                params.put(String.valueOf(e.getKey()), o);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", found.get("id"));
        out.put("params", params);
        if (found.get("slots") instanceof Map<?, ?> s && !s.isEmpty()) {
            out.put("slots", true);
        }
        return out;
    }

    /** The offered fragments in words: id, summary, use-when, parameters, and a table parameter's own column names (the keys of its mapping). */
    @SuppressWarnings("unchecked")
    static String menu(List<Map<String, Object>> found) {
        StringBuilder out = new StringBuilder();
        for (Map<String, Object> f : found) {
            Map<String, Object> doc = f.get("doc") instanceof Map<?, ?> d ? (Map<String, Object>) d : Map.of();
            out.append("- ").append(f.get("id")).append(": ").append(str(doc.get("summary"))).append('\n');
            if (doc.get("use-when") instanceof List<?> uw) {
                uw.stream().limit(2).forEach(w -> out.append("    use when: ").append(w).append('\n'));
            }
            Map<String, Object> params = f.get("params") instanceof Map<?, ?> p ? (Map<String, Object>) p : Map.of();
            for (Map.Entry<String, Object> e : params.entrySet()) {
                Map<String, Object> p = e.getValue() instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
                out.append("    ").append(e.getKey()).append(" (").append(p.get("type")).append(Boolean.TRUE.equals(p.get("required")) ? ", required" : "").append("): ")
                        .append(str(p.get("doc"))).append('\n');
                if (p.get("columns") instanceof Map<?, ?> cols) {
                    for (Map.Entry<?, ?> c : cols.entrySet()) {
                        Map<String, Object> cd = c.getValue() instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
                        out.append("      column ").append(c.getKey()).append(Boolean.TRUE.equals(cd.get("optional")) ? " (optional)" : "").append(": ")
                                .append(str(cd.get("doc"))).append('\n');
                    }
                }
            }
        }
        return out.toString().stripTrailing();
    }

    /** k-shot examples from the matched fragments: a question each answers (its first listed question, else its summary) and its own example as the answer. */
    @SuppressWarnings("unchecked")
    static List<ChatMessage> shots(List<Map<String, Object>> found, int k) {
        List<ChatMessage> out = new ArrayList<>();
        for (Map<String, Object> f : found) {
            Map<String, Object> doc = f.get("doc") instanceof Map<?, ?> d ? (Map<String, Object>) d : Map.of();
            if (out.size() >= 2 * k || !(doc.get("example") instanceof Map<?, ?> ex)) {
                continue;
            }
            String q = doc.get("questions") instanceof List<?> qs && !qs.isEmpty() ? String.valueOf(qs.get(0)) : str(doc.get("summary"));
            try {
                Map<String, Object> a = new LinkedHashMap<>();
                a.put("reasoning", "");
                a.put("panels", List.of(ex));
                out.add(ChatMessage.user(q));
                out.add(ChatMessage.assistant(JSON.writeValueAsString(a), null));
            } catch (IOException e) {
                // an example that cannot be written is left out
            }
        }
        return out;
    }

    /** The tables in words: name, then each column's name and type with its marks (masked, not additive). Names and types only: never a row. */
    static String tablesText(List<GenUiData.Table> tables) {
        StringBuilder out = new StringBuilder("Tables (read them as $.<name>):");
        for (GenUiData.Table t : tables) {
            out.append('\n').append(t.name()).append(": ");
            List<String> cols = new ArrayList<>();
            for (GenUiData.Col c : t.columns()) {
                cols.add(c.name() + " " + c.type() + (c.masked() ? " masked" : "") + (t.nonAdditive(c) || Boolean.FALSE.equals(c.additive()) ? " not additive" : ""));
            }
            out.append(String.join(", ", cols));
        }
        return out.toString();
    }

    /**
     * The Sutra of an answer's panels: the header the server writes (level, name, doc that answers the question, the libraries the panels use, the offered
     * tables they read, all of them when none is named) and the panels as the model wrote them. Null when the panels cannot be written.
     */
    static String compose(String question, Prompt p, List<Object> panels) {
        String q = GenUiAsk.flat(question).replace("\"", "'");
        return compose(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.level(), "ask-direct", null, GenUiAsk.cut(q, 118), "Answers the question: " + GenUiAsk.cut(q, 300), p.tables(), p.found(), panels);
    }

    /**
     * The one composer of a Sutra from a model's panels (Ask's direct profile and a page of a local-model application, {@link GenUiLocalApp}): the level as given, {@code sutra}
     * name, {@code app:} when {@code app} is not null, the doc ({@code summary}; {@code description} followed by the server's words on where figures come
     * from), the libraries the panels use (from the offered fragments' {@code libraries_line}), the offered tables the panels read (all of them when none is
     * named) and the panels as written. Null when the panels cannot be written.
     */
    static String compose(String level, String sutra, String app, String summary, String description, List<GenUiData.Table> tables, List<Map<String, Object>> found, List<Object> panels) {
        String body;
        try {
            body = YAML.writeValueAsString(Map.of("panels", panels));
        } catch (IOException e) {
            return null;
        }
        Set<String> libraries = libraries(found, panels);
        List<GenUiData.Table> read = tables.stream().filter(t -> body.contains("$." + t.name())).toList();
        StringBuilder data = new StringBuilder();
        for (GenUiData.Table t : read.isEmpty() ? tables : read) {
            data.append("  ").append(t.name()).append(": { table: ").append(t.name()).append(" }\n");
        }
        return "rachana: " + level + "\nsutra: " + sutra + "\nversion: 1\n" + (app == null ? "" : "app: " + app + "\n")
                + "doc:\n  summary: \"" + summary
                + "\"\n  description: \"" + description + ". Figures are as supplied by "
                + com.ash.drishtiplatform.framework.common.Branding.name("the server") + "; nothing is computed on the view beyond layout.\"\nlibraries: ["
                + String.join(", ", libraries) + "]\ndata:\n" + data + body;
    }

    /** The {@code libraries:} lines of the offered fragments the panels use, in the panels' order. */
    static Set<String> libraries(List<Map<String, Object>> found, List<Object> panels) {
        Map<String, String> lines = new LinkedHashMap<>();
        for (Map<String, Object> f : found) {
            lines.put(String.valueOf(f.get("id")), str(f.get("libraries_line")));
        }
        Set<String> libraries = new LinkedHashSet<>();
        for (Object o : panels) {
            if (o instanceof Map<?, ?> m && lines.get(String.valueOf(m.get("use"))) instanceof String l && !l.isEmpty()) {
                libraries.add(l);
            }
        }
        return libraries;
    }

    /** What goes back to the model after a refused answer: one line per error, with {@code code}, {@code message}, {@code range}, {@code expected} and {@code fix}. */
    static String refusal(Map<String, Object> verdict) {
        StringBuilder out = new StringBuilder("The compiler refused the answer:");
        int n = 0;
        for (Object o : verdict.get("problems") instanceof List<?> l ? l : List.of()) {
            if (!(o instanceof Map<?, ?> p) || !"error".equals(p.get("severity")) || n++ >= 5) {
                continue;
            }
            Map<String, Object> line = new LinkedHashMap<>();
            for (String k : List.of("code", "message", "range", "expected", "fix")) {
                if (p.get(k) != null) {
                    line.put(k, p.get(k));
                }
            }
            try {
                out.append('\n').append(JSON.writeValueAsString(line));
            } catch (IOException e) {
                out.append('\n').append(p.get("code")).append(' ').append(p.get("message"));
            }
        }
        return out.append("\nSend the corrected answer.").toString();
    }

    /** What an answer's text says ({@link AnswerSchema#read}), or null when it is not JSON or not the schema's object. */
    static Map<String, Object> read(String text) {
        try {
            return AnswerSchema.read(JSON.readValue(text == null ? "" : text, Object.class));
        } catch (IOException e) {
            return null;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
