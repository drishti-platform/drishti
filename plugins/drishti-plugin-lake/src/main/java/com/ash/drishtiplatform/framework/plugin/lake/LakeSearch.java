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
package com.ash.drishtiplatform.framework.plugin.lake;

import com.ash.drishtiplatform.lake.read.TableSnapshot;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** LakeSearch: a part of {@link LakeSourcePlugin}, moved out of it without change of behaviour (i12 S3). */
final class LakeSearch {
    final LakeSourcePlugin p;

    LakeSearch(LakeSourcePlugin p) {
        this.p = p;
    }

    /** Which read of a kind's type-ahead words failed: the newest day's listing, an earlier day's listing, a day of the multi-day index. */
    enum Words { NEWEST, EARLIER, DAYS }

    private record WordsKey(String kind, Words which) {}

    /** An earlier day's search index, kept for the table version ({@link LakeTables#stamp}) and day it was built from. */
    private record EarlierDay(String stamp, LocalDate day, com.ash.drishtiplatform.api.pluginkit.HitIndex index) {}

    /**
     * Each kind's last earlier-day index (one per kind: a weekend or holiday type-ahead asks for the same day at every keystroke). Built again
     * when the table's version or the day changes; an index whose words could not be read is not kept, so the next keystroke tries again.
     */
    private final Map<String, EarlierDay> earlierDays = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Each kind's type-ahead words reads that failed and were logged, with the listing (table version, and day) they failed on: one warning per
     * kind, read and listing. An earlier-day or multi-day entry also makes the kind's listing partial until the words read again.
     */
    private final Map<WordsKey, String> wordsFailing = new java.util.concurrent.ConcurrentHashMap<>();

    /** Warnings logged for failed words reads so far (tests: once per kind, read and listing). */
    final java.util.concurrent.atomic.AtomicInteger wordsWarnings = new java.util.concurrent.atomic.AtomicInteger();

    /** Earlier-day indexes built so far (tests: the cache answers repeated searches). */
    final java.util.concurrent.atomic.AtomicInteger earlierDayBuilds = new java.util.concurrent.atomic.AtomicInteger();


    boolean indexed(String kind) {
        return p.scope.indexed(kind);
    }

    public List<EntityRef> reverse(EntityRef target, String kind) {
        return reverse(target, kind, AsOf.LATEST);
    }

    public List<EntityRef> reverse(EntityRef target, String kind, AsOf asOf) {
        List<EntityRef> out = new ArrayList<>();
        for (String k : kind == null ? p.tables.keySet() : List.of(kind)) {
            p.lakeTables.layout(k, asOf.knownAt()).ifPresent(l -> {
                Set<String> seen = new HashSet<>();
                Map<String, String> cols = p.lakeTables.promotedColumns(k, l);
                for (LocalDate d : p.lakeTables.candidates(k, l, asOf.businessDate())) {
                    if (!cols.isEmpty() && !l.deletes()) {
                        // promoted link columns (book, nettingSet, counterparty.id …): no document is read
                        com.ash.drishtiplatform.api.ColumnSet c = p.lakeBulk.columnSet(k, l, d, cols);
                        List<String> found = new ArrayList<>();
                        c.texts().values().forEach(values -> {
                            for (int i = 0; i < values.length; i++) {
                                if (target.id().equals(values[i])) {
                                    found.add(c.ids()[i]);
                                }
                            }
                        });
                        found.stream().filter(seen::add).sorted().forEach(id -> out.add(EntityRef.of(k, id)));
                    } else if (p.lakeIdMaps.idMap(k, l, d).size() <= p.maxLoadRows) {
                        p.lakeDocs.part(k, l, d).refs().getOrDefault(target.id(), Set.of()).stream().filter(seen::add).sorted()
                                .forEach(id -> out.add(EntityRef.of(k, id)));
                    }
                }
            });
        }
        return out;
    }

    public List<EntityHit> search(String kind, String text, int limit) {
        return p.index.search(kind, text, limit);
    }

    /**
     * A listing of the kind as of a business date. The multi-day index answers when it is on; otherwise the search index (the newest date's
     * ids) answers when the date reads the newest partition. A date that reads an older partition of a snapshot table lists that partition's
     * ids (the ids a fetch on that date finds: a table whose ids carry their date, SACVA-20261204-TOTAL, shares none with the newest day), and
     * a date no partition answers (before the first, or past the look-back) lists nothing.
     */
    public List<EntityHit> search(String kind, String text, int limit, AsOf asOf) {
        LocalDate date = asOf == null ? null : asOf.businessDate();
        if (p.dated.enabled()) {
            var hits = p.dated.search(kind, text, limit, date);
            if (hits.isPresent()) {
                return hits.get();
            }
        }
        if (date != null && kind != null && !"effective".equals(p.modes.get(kind))) {
            Optional<TableSnapshot> l = p.lakeTables.layout(kind, asOf.knownAt());
            if (l.isPresent() && !l.get().dates().isEmpty()) {
                List<LocalDate> answering = p.lakeTables.candidates(kind, l.get(), date);
                if (answering.isEmpty()) {
                    return List.of();
                }
                if (!answering.get(0).equals(l.get().dates().last())) {
                    if (!indexed(kind)) {
                        return List.of();
                    }
                    // the earlier day answers by the search index's own rule (id prefix, id, then title and type-ahead words): the same
                    // entities are found by the same text whichever day a date reads (a weekend or holiday date reads the day before the newest)
                    return earlierDay(kind, l.get(), answering.get(0)).search(kind, text, limit);
                }
            }
        }
        return p.index.search(kind, text, limit);
    }

    /** The earlier day's search index of the kind: the kept one when the table's version and the day are the same, else built (and kept when whole). */
    private com.ash.drishtiplatform.api.pluginkit.HitIndex earlierDay(String kind, TableSnapshot l, LocalDate day) {
        String stamp = LakeTables.stamp(l);
        EarlierDay had = earlierDays.get(kind);
        if (had != null && had.stamp().equals(stamp) && had.day().equals(day)) {
            return had.index();
        }
        earlierDayBuilds.incrementAndGet();
        Map<String, String> words;
        boolean whole = true;
        try {
            words = readTypeAheadWords(kind, l, day);
            wordsRead(kind, Words.EARLIER);
        } catch (RuntimeException e) {
            wordsFailed(kind, Words.EARLIER, stamp + " " + day, day, "that day is found by id only until they read", e);
            words = Map.of();                                   // ids alone: the type-ahead still finds them by id, and the listing says partial
            whole = false;
        }
        com.ash.drishtiplatform.api.pluginkit.HitIndex index = new com.ash.drishtiplatform.api.pluginkit.HitIndex();
        indexDay(index, kind, l, day, words);
        if (whole) {
            earlierDays.put(kind, new EarlierDay(stamp, day, index));
        }
        return index;
    }

    /**
     * One rule for the search index and an earlier day's listing: the day's ids, each with its type-ahead words ({@code words}: id to
     * words, empty for none), into {@code index} as the kind's entries.
     */
    void indexDay(com.ash.drishtiplatform.api.pluginkit.HitIndex index, String kind, TableSnapshot l, LocalDate day, Map<String, String> words) {
        String[] ids = p.lakeIdMaps.idsOf(kind, l, day);
        String[] own = null;
        if (!words.isEmpty()) {
            own = new String[ids.length];
            for (int i = 0; i < ids.length; i++) {
                own[i] = words.get(ids[i]);
            }
        }
        index.replaceKind(kind, kind + " · " + p.sourceName, ids, own);
    }

    /**
     * A day's ids from the id column alone, for the multi-day type-ahead. A words read that fails throws (logged once, the listing says
     * partial): the multi-day index keeps the day as it was and tries it again, rather than keeping it without its words.
     */
    List<EntityHit> dayHits(String kind, LocalDate day) {
        Optional<TableSnapshot> l = p.lakeTables.layout(kind, null);
        List<EntityHit> out = new ArrayList<>();
        if (indexed(kind) && l.isPresent() && l.get().dates().contains(day)) {
            Map<String, String> words;
            try {
                words = readTypeAheadWords(kind, l.get(), day);
                wordsRead(kind, Words.DAYS);
            } catch (RuntimeException e) {
                wordsFailed(kind, Words.DAYS, LakeTables.stamp(l.get()) + " " + day, day, "that day keeps its earlier entries until they read", e);
                throw e;
            }
            out.addAll(idHits(kind, l.get(), day, words));
        }
        return out;
    }

    /**
     * A day's type-ahead hits: its ids from the id column alone, each with the values of the kind's {@code layout.<kind>.type-ahead}
     * columns ({@code words}, from {@link #readTypeAheadWords}) in its subtitle, so a name or another identifier finds the entity too.
     */
    List<EntityHit> idHits(String kind, TableSnapshot l, LocalDate day, Map<String, String> words) {
        String subtitle = kind + " · " + p.sourceName;
        List<EntityHit> out = new ArrayList<>();
        for (String id : p.lakeIdMaps.idsOf(kind, l, day)) {
            String w = words.get(id);
            out.add(new EntityHit(EntityRef.of(kind, id), id, w == null ? subtitle : w + " · " + subtitle));
        }
        return out;
    }

    /**
     * Id to the joined values of the kind's type-ahead columns on one day; empty when it declares none. A column read that fails throws:
     * no caller loses a kind's words without saying so.
     */
    Map<String, String> readTypeAheadWords(String kind, TableSnapshot l, LocalDate day) {
        List<String> wanted = p.typeAhead.getOrDefault(kind, List.of());
        Map<String, String> cols = p.lakeTables.promotedColumns(kind, l);
        if (wanted.stream().noneMatch(cols::containsKey) || l.deletes()) {
            return Map.of();
        }
        com.ash.drishtiplatform.api.ColumnSet c = p.lakeBulk.columnSet(kind, l, day, cols);
        Map<String, String> out = new HashMap<>();
        for (int i = 0; i < c.size(); i++) {
            StringBuilder b = new StringBuilder();
            for (String path : wanted) {
                Object v = c.has(path) ? c.value(path, i) : null;
                if (v != null && !String.valueOf(v).isBlank()) {
                    b.append(b.isEmpty() ? "" : " · ").append(v);
                }
            }
            if (!b.isEmpty()) {
                out.put(c.ids()[i], b.toString());
            }
        }
        return out;
    }

    /** A words read of the kind succeeded: its warning may be logged again, and (earlier days, multi-day) its listing is whole again. */
    void wordsRead(String kind, Words which) {
        wordsFailing.remove(new WordsKey(kind, which));
    }

    /**
     * A words read of the kind failed on {@code listing}: logged once per kind, read and listing, with its cause and what the person sees
     * meanwhile ({@code meanwhile}); never swallowed.
     */
    void wordsFailed(String kind, Words which, String listing, LocalDate day, String meanwhile, RuntimeException e) {
        if (!listing.equals(wordsFailing.put(new WordsKey(kind, which), listing))) {
            wordsWarnings.incrementAndGet();
            LakeSourcePlugin.LOG.warn("lake {}: the type-ahead words of {} on {} cannot be read; {}", p.sourceName, kind, day, meanwhile, e);
        }
    }

    /** Why the kind's type-ahead is partial now (an earlier day's or the multi-day index's words failed to read); empty when it is whole. */
    Optional<String> wordsProblem(String kind) {
        if (wordsFailing.containsKey(new WordsKey(kind, Words.EARLIER)) || wordsFailing.containsKey(new WordsKey(kind, Words.DAYS))) {
            return Optional.of("the names and other type-ahead words of its earlier days cannot be read yet: those days are found by id only");
        }
        return Optional.empty();
    }

    /** Forgets what is kept for kinds the connector no longer has. */
    void retainKinds(Set<String> kinds) {
        earlierDays.keySet().retainAll(kinds);
        wordsFailing.keySet().removeIf(k -> !kinds.contains(k.kind()));
    }

    public java.util.Optional<com.ash.drishtiplatform.api.TypeAheadIndex> typeAheadIndex() {
        return p.dated.enabled() ? java.util.Optional.of(p.dated) : java.util.Optional.empty();
    }
}
