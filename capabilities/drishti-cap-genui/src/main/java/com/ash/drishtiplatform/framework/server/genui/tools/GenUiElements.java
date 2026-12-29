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
package com.ash.drishtiplatform.framework.server.genui.tools;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The Elements kinds the {@code elements} layer offers (the tools' {@code search_elements} and {@code get_element}): read once at start from the
 * kind manifests ({@code drishti_kinds.json} of Drishti Elements, format 1) the setting {@code drishti.genui.elements.manifests} names. Only kinds
 * whose manifest says {@code genui: offered}, and that {@code drishti.genui.elements.offered} lists when it lists any, are offered; a kind marked
 * {@code not-offered} answers its {@code use} (the Core construct to write) and nothing else. A manifest holds no row: names, words and shapes.
 *
 * <p>The answers are the shapes of the kit's own reading ({@code tools/sajha/drishti_rachana_genui/elements.py} of Drishti Rachana), so the two
 * backends of the tools answer alike.
 */
public final class GenUiElements {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> OFFERED_CLASSES = Set.of("value", "expression", "data");

    private final Map<String, Map<String, Object>> kinds;
    private final Map<String, Path> folders;
    private final Set<String> allow;

    /** No manifests: the elements layer offers nothing (and the language card leaves it out). */
    public static GenUiElements none() {
        return new GenUiElements(Map.of(), Map.of(), Set.of());
    }

    GenUiElements(Map<String, Map<String, Object>> kinds, Map<String, Path> folders, Set<String> allow) {
        this.kinds = kinds;
        this.folders = folders;
        this.allow = allow;
    }

    /**
     * Reads the manifests; a file that cannot be read stops the start (a defect of the site's settings, never silently ignored).
     *
     * @param manifests the files or folders (a folder holds {@code drishti_kinds.json})
     * @param offered   the kinds the site offers; empty: every kind its manifest offers
     */
    @SuppressWarnings("unchecked")
    public static GenUiElements read(List<String> manifests, List<String> offered) {
        Map<String, Map<String, Object>> kinds = new TreeMap<>();
        Map<String, Path> folders = new TreeMap<>();
        for (String m : manifests == null ? List.<String>of() : manifests) {
            if (m == null || m.isBlank()) {
                continue;
            }
            Path p = Path.of(m.strip());
            if (Files.isDirectory(p)) {
                p = p.resolve("drishti_kinds.json");
            }
            Map<String, Object> doc;
            try {
                doc = JSON.readValue(Files.readString(p), Map.class);
            } catch (IOException | RuntimeException e) {
                throw new IllegalArgumentException("drishti.genui.elements.manifests: " + p + " cannot be read as a kind manifest: " + e.getMessage(), e);
            }
            if (doc.get("kinds") instanceof List<?> list) {
                for (Object o : list) {
                    if (o instanceof Map<?, ?> k && k.get("kind") instanceof String name && name.startsWith("el.") && !kinds.containsKey(name)) {
                        kinds.put(name, (Map<String, Object>) k);
                        folders.put(name, p.toAbsolutePath().getParent());
                    }
                }
            }
        }
        Set<String> allow = new TreeSet<>();
        for (String k : offered == null ? List.<String>of() : offered) {
            if (k != null && !k.isBlank()) {
                allow.add(k.strip());
            }
        }
        return new GenUiElements(Map.copyOf(kinds), Map.copyOf(folders), Set.copyOf(allow));
    }

    /** The kinds offered, sorted. */
    public List<String> offered() {
        List<String> out = new ArrayList<>();
        kinds.forEach((k, e) -> {
            if ("offered".equals(e.get("genui")) && (allow.isEmpty() || allow.contains(k))) {
                out.add(k);
            }
        });
        return out;
    }

    /** Offered kinds matching the words (every kind for no words), best first, at most {@code limit} (1 to 25). */
    public List<Map<String, Object>> search(String query, int limit, String library) {
        String[] words = query == null || query.isBlank() ? new String[0] : query.toLowerCase(Locale.ROOT).strip().split("\\s+");
        List<Map.Entry<Integer, String>> hits = new ArrayList<>();
        for (String k : offered()) {
            Map<String, Object> e = kinds.get(k);
            if (library != null && !library.isBlank() && !library.equals(e.get("library"))) {
                continue;
            }
            String text = String.join(" ", k, str(e.get("label")), str(e.get("doc")), str(e.get("library")), String.join(" ", names(e.get("options"))),
                    String.join(" ", strs(e.get("events")))).toLowerCase(Locale.ROOT);
            int score = words.length == 0 ? 1 : 0;
            for (String w : words) {
                score += count(text, w);
            }
            if (score > 0) {
                hits.add(Map.entry(-score, k));
            }
        }
        hits.sort(Map.Entry.<Integer, String>comparingByKey().thenComparing(Map.Entry.comparingByValue()));
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < Math.min(hits.size(), Math.max(1, Math.min(limit <= 0 ? 10 : limit, 25))); i++) {
            out.add(summary(kinds.get(hits.get(i).getValue())));
        }
        return out;
    }

    /** One kind: {@code found: true} with its detail when offered; else {@code found: false} with its {@code use} when the manifest gives one. */
    public Map<String, Object> get(String kind) {
        Map<String, Object> e = kinds.get(kind);
        if (e == null || !offered().contains(kind)) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("found", false);
            out.put("kind", kind);
            out.put("nearest", List.of());
            if (e != null && e.get("use") instanceof String u && !u.isBlank()) {
                out.put("use", u);
            }
            return out;
        }
        return detail(e, folders.get(kind));
    }

    static Map<String, Object> summary(Map<String, Object> e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("kind", e.get("kind"));
        m.put("label", str(e.get("label")));
        m.put("library", str(e.get("library")));
        m.put("doc", str(e.get("doc")));
        List<String> props = new ArrayList<>();
        if (e.get("options") instanceof Map<?, ?> opts) {
            opts.forEach((n, o) -> {
                if (o instanceof Map<?, ?> om && OFFERED_CLASSES.contains(String.valueOf(om.get("class")))) {
                    props.add(String.valueOf(n));
                }
            });
        }
        props.sort(null);
        m.put("props", props);
        m.put("events", strs(e.get("events")));
        m.put("bind", new ArrayList<>(new TreeSet<>(names(e.get("bind")))));
        m.put("data", strs(e.get("data")));
        return m;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> detail(Map<String, Object> e, Path folder) {
        Map<String, Object> props = new LinkedHashMap<>();
        List<String> codeOnly = new ArrayList<>();
        if (e.get("options") instanceof Map<?, ?> opts) {
            opts.forEach((n, o) -> {
                if (o instanceof Map<?, ?> om) {
                    String cls = String.valueOf(om.get("class"));
                    if (OFFERED_CLASSES.contains(cls)) {
                        Map<String, Object> p = new LinkedHashMap<>();
                        for (String k : List.of("class", "type", "required", "doc", "enum")) {
                            if (om.containsKey(k)) {
                                p.put(k, om.get(k));
                            }
                        }
                        props.put(String.valueOf(n), p);
                    } else if ("code-only".equals(cls)) {
                        codeOnly.add(String.valueOf(n));
                    }
                }
            });
        }
        codeOnly.sort(null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("found", true);
        out.put("kind", e.get("kind"));
        out.put("label", str(e.get("label")));
        out.put("library", str(e.get("library")));
        out.put("tag", str(e.get("tag")));
        out.put("stability", str(e.get("stability")));
        out.put("doc", str(e.get("doc")));
        out.put("props", props);
        out.put("code_only", codeOnly);
        out.put("events", strs(e.get("events")));
        out.put("event_detail", e.get("eventDetail") instanceof Map<?, ?> d ? d : Map.of());
        out.put("bind", e.get("bind") instanceof Map<?, ?> b ? b : Map.of());
        out.put("data", strs(e.get("data")));
        out.put("alt", str(e.get("alt")));
        out.put("when", Map.of("use", "when no Core kind says it (the ladder refuses an element Core covers, RGK-210)",
                "avoid", "for what a Core kind covers; never to write rows (data comes from data: entries)"));
        Map<String, Object> schema = schema(e, folder);
        if (schema != null) {
            out.put("schema", schema);
        }
        return out;
    }

    /** The kind's option schema ({@code schema: <file>#<pointer>}), read inside the manifest's folder only. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> schema(Map<String, Object> e, Path folder) {
        String ref = str(e.get("schema"));
        int hash = ref.indexOf('#');
        if (hash < 0 || folder == null) {
            return null;
        }
        String file = ref.substring(0, hash);
        for (Path candidate : List.of(folder.resolve(file), folder.resolve(file).resolveSibling("options.schema.json"))) {
            Path f = candidate.normalize();
            if (!f.startsWith(folder.normalize()) || !Files.isRegularFile(f)) {
                continue;
            }
            try {
                Object node = JSON.readValue(Files.readString(f), Map.class);
                for (String part : ref.substring(hash + 1).split("/")) {
                    if (part.isEmpty()) {
                        continue;
                    }
                    String key = part.replace("~1", "/").replace("~0", "~");
                    node = node instanceof Map<?, ?> m ? m.get(key) : null;
                }
                if (node instanceof Map<?, ?> m) {
                    return (Map<String, Object>) m;
                }
            } catch (IOException | RuntimeException ex) {
                return null;
            }
        }
        return null;
    }

    private static int count(String text, String w) {
        int n = 0;
        for (int i = text.indexOf(w); i >= 0; i = text.indexOf(w, i + 1)) {
            n++;
        }
        return n;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static List<String> strs(Object o) {
        return o instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
    }

    private static List<String> names(Object o) {
        return o instanceof Map<?, ?> m ? m.keySet().stream().map(String::valueOf).toList() : List.of();
    }
}
