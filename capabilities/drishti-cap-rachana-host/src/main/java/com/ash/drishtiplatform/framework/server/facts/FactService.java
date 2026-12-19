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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The facts of the packs a person has on (ONE_WAY_AUDIT F12): each pack's {@code config/facts.yaml} read once per change of its text, run as
 * the person on the business date with the one expression language, in a stable order turned by the date so everyone sees the same fact
 * first. {@link #rows} is the {@code home_fact} table's content. The server computes; the console only displays.
 */
public final class FactService {

    private static final Logger LOG = LoggerFactory.getLogger(FactService.class);

    /** A pack's facts file as data, with a stamp that changes when the file does. */
    public record PackFacts(String pack, String stamp, Object doc) {}

    private final Predicate<String> engines;
    private final Map<String, Map.Entry<String, List<Fact>>> parsed = new ConcurrentHashMap<>();

    /** @param engines whether a word is an engine's id ({@code var}, {@code exposure}): the steps' fetch keys besides search and raw */
    public FactService(Predicate<String> engines) {
        this.engines = engines;
    }

    /** The facts of one pack, read again when its stamp changes; problems are logged once per change. */
    List<Fact> factsOf(PackFacts p) {
        Map.Entry<String, List<Fact>> hit = parsed.get(p.pack());
        if (hit != null && hit.getKey().equals(p.stamp())) {
            return hit.getValue();
        }
        FactFile.Parsed r = p.doc() == null ? new FactFile.Parsed(List.of(), List.of()) : FactFile.parse(p.doc(), p.pack(), engines);
        r.problems().forEach(x -> LOG.warn("fact left out: {}", x));
        parsed.put(p.pack(), Map.entry(p.stamp(), r.facts()));
        return r.facts();
    }

    /** The facts whose packs are all on for the person. */
    List<Fact> eligible(List<PackFacts> packs) {
        Set<String> on = new java.util.HashSet<>();
        packs.forEach(p -> on.add(p.pack()));
        List<Fact> out = new ArrayList<>();
        for (PackFacts p : packs) {
            for (Fact f : factsOf(p)) {
                if (on.containsAll(f.needs())) {
                    out.add(f);
                }
            }
        }
        return out;
    }

    /**
     * The facts that hold on {@code day} for the person the fetcher reads as, the day's fact first. The facts are independent, so they run
     * at the same time (one virtual thread each): the day's answer takes as long as the slowest fact, not the sum (the first ask of a date
     * waits for the engines to open it, once, and every fact that needs an engine waits on the same opening).
     */
    public List<Map<String, Object>> today(List<PackFacts> packs, FactFetcher fetcher, LocalDate day) {
        List<Fact> facts = eligible(packs);
        List<java.util.concurrent.CompletableFuture<Optional<Map<String, Object>>>> runs = new ArrayList<>();
        for (Fact f : facts) {
            runs.add(java.util.concurrent.CompletableFuture.supplyAsync(() -> run(f, fetcher, day),
                    r -> Thread.ofVirtual().name("drishti-fact").start(com.ash.drishtiplatform.api.hot.HotScope.carry(r))));   // i12 H8-4: the caller's reader scope goes with each fact
        }
        List<Map<String, Object>> found = new ArrayList<>();
        for (java.util.concurrent.CompletableFuture<Optional<Map<String, Object>>> r : runs) {
            r.join().ifPresent(found::add);
        }
        return rotate(found, day);
    }

    private Optional<Map<String, Object>> run(Fact f, FactFetcher fetcher, LocalDate day) {
        try {
            return FactRunner.compute(f, fetcher, day.toString());
        } catch (RuntimeException e) {
            LOG.info("fact {}/{} not computed: {}", f.pack(), f.id(), e.toString());       // one fact failing never hides the others
            return Optional.empty();
        }
    }

    /** The facts in a stable order (pack, id), turned so the day's fact is first: deterministic by the date. */
    static List<Map<String, Object>> rotate(List<Map<String, Object>> items, LocalDate day) {
        List<Map<String, Object>> ordered = new ArrayList<>(items);
        ordered.sort(Comparator.comparing((Map<String, Object> x) -> String.valueOf(x.get("pack"))).thenComparing(x -> String.valueOf(x.get("id"))));
        if (ordered.isEmpty()) {
            return ordered;
        }
        int k = (int) (day.toEpochDay() + 719163L) % ordered.size();     // Python's date.toordinal: 0001-01-01 is 1
        List<Map<String, Object>> out = new ArrayList<>(ordered.subList(k, ordered.size()));
        out.addAll(ordered.subList(0, k));
        return out;
    }

    /**
     * The {@code home_fact} rows (one per fact, the day's first): ID, PACK, DOMAIN, TEXT, WHY, CAPTION, PICTURE_KIND, PICTURE (the picture's
     * rows: bars, or the share's or line's one row), OPEN, WHAT and KNOWLEDGE.
     */
    public static List<Map<String, Object>> rows(List<Map<String, Object>> facts) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> f : facts) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("ID", f.get("id"));
            r.put("PACK", f.get("pack"));
            r.put("DOMAIN", f.get("domain"));
            r.put("TEXT", f.get("text"));
            r.put("WHY", f.get("why"));
            @SuppressWarnings("unchecked")
            Map<String, Object> pic = (Map<String, Object>) f.get("picture");
            r.put("CAPTION", pic == null ? null : pic.get("caption"));
            r.put("PICTURE_KIND", pic == null ? null : pic.get("type"));
            r.put("PICTURE", pic == null ? List.of() : pictureRows(pic));
            r.put("OPEN", f.get("command"));
            r.put("WHAT", f.get("what"));
            r.put("KNOWLEDGE", f.get("knowledge"));
            out.add(r);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> pictureRows(Map<String, Object> pic) {
        Map<String, Object> one = new LinkedHashMap<>();
        switch (String.valueOf(pic.get("type"))) {
            case "bars" -> {
                List<Map<String, Object>> rows = new ArrayList<>();
                for (Map<String, Object> b : (List<Map<String, Object>>) pic.get("bars")) {
                    Map<String, Object> x = new LinkedHashMap<>();
                    x.put("LABEL", b.get("label"));
                    x.put("VALUE", b.get("value"));
                    x.put("DISPLAY", b.get("display"));
                    x.put("TONE", b.get("tone"));
                    x.put("WIDTH", b.get("width"));
                    rows.add(x);
                }
                return rows;
            }
            case "share" -> {
                one.put("LABEL", pic.get("label"));
                one.put("RATIO", pic.get("ratio"));
                one.put("DISPLAY", pic.get("display"));
            }
            default -> {
                one.put("VALUES", pic.get("values"));
                one.put("LABELS", pic.get("labels"));
                one.put("MARK", pic.get("mark"));
            }
        }
        return List.of(one);
    }
}
