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
package com.ash.drishtiplatform.framework.server.api;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.NodeType;
import com.ash.drishtiplatform.framework.engine.command.Mnemonics;
import com.ash.drishtiplatform.framework.engine.search.PhraseParser;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.inference.Semantics;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * A phrase in plain words turned into a structured search ({@link PhraseParser}), with how each part was read and
 * which words were not understood. It only writes the query; running it is a search like any other. The vocabulary is
 * the kinds the caller may open, and each kind's fields as its documents have them (types and the values that repeat),
 * learned from a sample of documents and kept a few minutes.
 */
@RestController
@RequestMapping("/api/v1/phrase")
public class PhraseController {

    private static final int SAMPLE = 50;
    private static final int MAX_VALUES = 40;
    private static final Duration KEEP = Duration.ofMinutes(5);
    private final Mnemonics mnemonics;
    private final SourceRouter router;
    private final Entitlements entitlements;
    private final Map<String, Learned> learned = new ConcurrentHashMap<>();

    private record Learned(List<PhraseParser.Field> fields, long at) {}

    public PhraseController(Mnemonics mnemonics, SourceRouter router, Entitlements entitlements) {
        this.mnemonics = mnemonics;
        this.router = router;
        this.entitlements = entitlements;
    }

    @GetMapping
    public PhraseParser.Parsed parse(@RequestParam String text, @RequestAttribute(Principal.ATTRIBUTE) Principal p) {
        List<PhraseParser.KindWord> kinds = new ArrayList<>();
        mnemonics.all().forEach((code, m) -> {
            if (entitlements.mayOpenKind(p, m.kind())) {
                kinds.add(new PhraseParser.KindWord(m.kind(), code, m.label() == null ? m.kind() : m.label()));
            }
        });
        Map<String, PhraseParser.KindWord> words = PhraseParser.kindWords(kinds);
        return new PhraseParser(new PhraseParser.Vocabulary() {
            @Override
            public Map<String, PhraseParser.KindWord> kinds() {
                return words;
            }

            @Override
            public List<PhraseParser.Field> fields(String kind) {
                List<PhraseParser.Field> fields = masked(fieldsOf(kind), p);
                // the values come from every record of the kind: for a person with a row rule on it, the fields without them
                return !entitlements.limited(p, kind) ? fields
                        : fields.stream().map(f -> new PhraseParser.Field(f.path(), f.label(), f.type(), Map.of())).toList();
            }

            @Override
            public java.util.Optional<String> entityId(String kind, String word) {
                return idOf(kind, word, p);
            }

            @Override
            public java.util.Optional<PhraseParser.KindWord> kindOfEntity(String word) {
                return kindOf(kinds, word, p);
            }
        }).maxDays(historyProps == null ? 366 : historyProps.limits().maxDays())
                .parse(com.ash.drishtiplatform.framework.engine.command.HistoryRange.asciiDigits(text.length() > 300 ? text.substring(0, 300) : text));
    }

    private com.ash.drishtiplatform.framework.engine.history.HistoryProperties historyProps;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    void historyProps(com.ash.drishtiplatform.framework.engine.history.HistoryProperties p) {
        this.historyProps = p;
    }

    private static final Duration ID_BUDGET = Duration.ofSeconds(2);

    /**
     * The id of the one entity of the kind a word names (QA1-08): the id as typed or in upper case when it exists, else the one id among
     * the kind's search hits that equals it in any case or ends with {@code -word} ({@code audusd} for {@code FX-AUDUSD}).
     */
    java.util.Optional<String> idOf(String kind, String word, Principal p) {
        if (word == null || word.isBlank() || word.length() > 120) {
            return java.util.Optional.empty();
        }
        List<com.ash.drishtiplatform.api.EntityRef> refs = new ArrayList<>(List.of(com.ash.drishtiplatform.api.EntityRef.of(kind, word)));
        if (!word.equals(word.toUpperCase(Locale.ROOT))) {
            refs.add(com.ash.drishtiplatform.api.EntityRef.of(kind, word.toUpperCase(Locale.ROOT)));
        }
        Map<com.ash.drishtiplatform.api.EntityRef, EntityDocument> found = router.fetchAll(refs, ID_BUDGET);
        for (com.ash.drishtiplatform.api.EntityRef r : refs) {
            if (found.containsKey(r) && entitlements.mayView(p, kind, found.get(r).data())) {
                return java.util.Optional.of(r.id());
            }
        }
        if (entitlements.limited(p, kind)) {
            return java.util.Optional.empty();                        // a near id would tell of a record they may not see
        }
        String w = word.toLowerCase(Locale.ROOT);
        List<String> ids = router.search(kind, word, 20, ID_BUDGET, AsOf.LATEST).stream().map(h -> h.ref().id())
                .filter(id -> id.toLowerCase(Locale.ROOT).equals(w) || id.toLowerCase(Locale.ROOT).endsWith("-" + w)).distinct().toList();
        return ids.size() == 1 ? java.util.Optional.of(ids.get(0)) : java.util.Optional.empty();
    }

    /** The kind (among those the caller may open) of the one entity whose id a word is, as typed or in upper case; empty for none or several. */
    java.util.Optional<PhraseParser.KindWord> kindOf(List<PhraseParser.KindWord> kinds, String word, Principal p) {
        if (word == null || word.isBlank() || word.length() > 120) {
            return java.util.Optional.empty();
        }
        Map<String, PhraseParser.KindWord> byKind = new LinkedHashMap<>();
        kinds.forEach(k -> byKind.putIfAbsent(k.kind(), k));
        List<com.ash.drishtiplatform.api.EntityRef> refs = new ArrayList<>();
        for (String kind : byKind.keySet()) {
            refs.add(com.ash.drishtiplatform.api.EntityRef.of(kind, word));
            if (!word.equals(word.toUpperCase(Locale.ROOT))) {
                refs.add(com.ash.drishtiplatform.api.EntityRef.of(kind, word.toUpperCase(Locale.ROOT)));
            }
        }
        java.util.Set<String> held = new java.util.LinkedHashSet<>();
        router.fetchAll(refs, ID_BUDGET).forEach((r, d) -> {
            if (entitlements.mayView(p, r.kind(), d.data())) {
                held.add(r.kind());
            }
        });
        if (held.size() > 1) {
            held.removeIf(k -> router.derivedOf(k).isPresent());          // a grouped page keyed by the same id is not the entity
        }
        return held.size() == 1 ? java.util.Optional.of(byKind.get(held.iterator().next())) : java.util.Optional.empty();
    }

    /**
     * The vocabulary as the caller may see it: a field the caller sees masked keeps its name and type but names no values,
     * so a phrase cannot reveal or match a masked value.
     */
    private List<PhraseParser.Field> masked(List<PhraseParser.Field> fields, Principal p) {
        if (!entitlements.masks(p)) {
            return fields;
        }
        Map<String, Object> hidden = com.ash.drishtiplatform.framework.engine.search.StructuredSearch.masks(fields.stream().map(PhraseParser.Field::path).toList(),
                entitlements.redactor(p));
        return fields.stream().map(f -> hidden.containsKey(f.path()) ? new PhraseParser.Field(f.path(), f.label(), f.type(), Map.of()) : f).toList();
    }

    /** The kind's fields, from a sample of its documents (cached {@link #KEEP}). */
    List<PhraseParser.Field> fieldsOf(String kind) {
        Learned l = learned.get(kind);
        if (l != null && System.currentTimeMillis() - l.at() < KEEP.toMillis()) {
            return l.fields();
        }
        // a sample spread across the whole book, not its first ids (which may all be one booking system or desk)
        List<EntityHit> all = router.search(kind, "", SAMPLE * 40, Duration.ofSeconds(3), AsOf.LATEST);
        List<EntityHit> hits = new ArrayList<>();
        for (int i = 0; i < all.size() && hits.size() < SAMPLE; i += Math.max(1, all.size() / SAMPLE)) {
            hits.add(all.get(i));
        }
        Map<com.ash.drishtiplatform.api.EntityRef, EntityDocument> docs = router.fetchAll(hits.stream().map(EntityHit::ref).toList(), Duration.ofSeconds(5));
        Map<String, Stats> stats = new LinkedHashMap<>();
        docs.values().forEach(d -> walk("", d.data(), stats, 0));
        List<PhraseParser.Field> fields = new ArrayList<>();
        stats.forEach((path, s) -> {
            PhraseParser.Type type = s.numbers > 0 && s.texts == 0 ? PhraseParser.Type.NUMBER
                    : s.dates > 0 && s.dates == s.texts ? PhraseParser.Type.DATE
                    : s.booleans > 0 && s.texts == 0 ? PhraseParser.Type.BOOLEAN : PhraseParser.Type.TEXT;
            // values worth naming: few distinct ones that repeat (statuses, currencies, books), not free text
            Map<String, String> values = type == PhraseParser.Type.TEXT && s.values.size() <= MAX_VALUES ? s.values : Map.of();
            String[] parts = path.split("\\.");
            String label = (parts.length > 1 ? Semantics.humanize(parts[parts.length - 2]) + " " : "") + Semantics.humanize(parts[parts.length - 1]);
            fields.add(new PhraseParser.Field(path, label.toLowerCase(Locale.ROOT), type, values));
        });
        learned.put(kind, new Learned(List.copyOf(fields), System.currentTimeMillis()));
        return fields;
    }

    private static final class Stats {
        int numbers;
        int texts;
        int dates;
        int booleans;
        final Map<String, String> values = new LinkedHashMap<>();
    }

    /** Scalars at the top and one level down ({@code counterparty.name}). */
    private static void walk(String prefix, DataNode node, Map<String, Stats> stats, int depth) {
        if (!(node instanceof DataNode.Obj obj)) {
            return;
        }
        obj.fields().forEach((name, v) -> {
            String path = prefix.isEmpty() ? name : prefix + "." + name;
            if (v.type() == NodeType.OBJECT && depth == 0) {
                walk(path, v, stats, 1);
                return;
            }
            Stats s = stats.computeIfAbsent(path, x -> new Stats());
            switch (v.type()) {
                case NUMBER -> s.numbers++;
                case BOOLEAN -> s.booleans++;
                case STRING -> {
                    String t = v.asText();
                    s.texts++;
                    if (t.matches("\\d{4}-\\d{2}-\\d{2}.*")) {
                        s.dates++;
                    } else if (t.length() <= 40 && s.values.size() <= MAX_VALUES) {
                        s.values.putIfAbsent(t.toLowerCase(Locale.ROOT), t);
                    }
                }
                default -> { }
            }
        });
    }
}
