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
package com.ash.drishtiplatform.framework.common.support;

import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.SourcePlugin;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * An in-memory search index for {@link SourcePlugin#search}, sized for millions of entities. Read-mostly and
 * lock-free on reads. Ranking: identifier prefix, then identifier substring, then title/subtitle substring; ties by
 * id. Identifiers are kept sorted per kind, so a prefix is found by binary search and an empty search lists in id
 * order without sorting; substring matches scan, stopping once the limit is reached. Additions go to a small
 * pending list, folded into the sorted arrays in batches.
 *
 * <p>An entry is small: its kind, its identifier, and only what differs from the common case: a title (none when it is
 * the identifier), a subtitle (the kind's own one is kept once, {@link #replaceKind}, and an entry adds only its own
 * words). No lower-cased copy and no {@link EntityHit} is kept: both are made when a row matches.
 */
public final class HitIndex {

    /**
     * One entity: {@code title} is null when it is the id; {@code sub} is the entry's own subtitle part (null: only the kind's);
     * {@code full}: {@code sub} is the whole subtitle (an entity added one at a time), the kind's part is not added to it.
     */
    private record Entry(String kind, String id, String title, String sub, boolean full) {}

    /**
     * One immutable version: entries sorted by id, per kind; the subtitle each kind adds after an entry's own words; additions
     * not yet folded in; and entities removed from the sorted arrays but not yet folded out (searches skip them).
     */
    private record State(Map<String, Entry[]> byKind, Map<String, String> suffix, List<Entry> pending, java.util.Set<EntityRef> removed, int size) {}

    private static final int FOLD_AT = 4096;
    private static final Comparator<Entry> BY_ID = (a, b) -> compareLower(a.id(), b.id());
    private final AtomicReference<State> state = new AtomicReference<>(new State(Map.of(), Map.of(), List.of(), java.util.Set.of(), 0));
    /** Folds made (each rewrites the arrays of the kinds it touches): the work a test counts instead of timing it. */
    private final java.util.concurrent.atomic.AtomicLong folds = new java.util.concurrent.atomic.AtomicLong();

    private static Entry entry(EntityHit h, Map<String, String> pool) {
        String id = h.ref().id();
        String sub = h.subtitle();
        return new Entry(h.ref().kind(), id, id.equals(h.title()) ? null : h.title(), pool == null || sub == null ? sub : pool.computeIfAbsent(sub, x -> x), true);
    }

    /** An empty index. */
    public HitIndex() {
    }

    /** The entry's subtitle: its own words, then the kind's. */
    private static String subtitle(State s, Entry e) {
        String suffix = e.full() ? null : s.suffix().get(e.kind());
        if (suffix == null) {
            return e.sub();
        }
        return e.sub() == null ? suffix : e.sub() + " · " + suffix;
    }

    private static EntityHit hit(State s, Entry e) {
        return new EntityHit(EntityRef.of(e.kind(), e.id()), e.title() == null ? e.id() : e.title(), subtitle(s, e));
    }

    private static EntityRef ref(Entry e) {
        return EntityRef.of(e.kind(), e.id());
    }

    /** Adds one entity, or replaces the one with its kind and id. */
    public void add(EntityHit hit) {
        Entry e = entry(hit, null);
        state.updateAndGet(old -> {
            List<Entry> pending = new ArrayList<>(old.pending().size() + 1);
            pending.addAll(old.pending());
            pending.add(e);
            State next = new State(old.byKind(), old.suffix(), List.copyOf(pending), old.removed(), old.size() + 1);
            return pending.size() >= FOLD_AT ? counted(fold(next)) : next;
        });
    }

    /**
     * Forgets {@code ref} (a deleted entity). Cheap at any size: an entry still waiting to be folded is dropped from
     * the pending list, and one in the sorted arrays is marked removed (searches skip it) until the next fold drops
     * it. Does nothing when the index does not hold {@code ref}.
     */
    public void remove(EntityRef ref) {
        state.updateAndGet(old -> {
            List<Entry> pending = old.pending();
            boolean inPending = false;
            for (Entry e : pending) {
                if (ref(e).equals(ref)) {
                    inPending = true;
                    break;
                }
            }
            if (inPending) {
                pending = pending.stream().filter(e -> !ref(e).equals(ref)).toList();
            }
            boolean inArrays = !old.removed().contains(ref) && find(old.byKind().get(ref.kind()), ref);
            if (!inPending && !inArrays) {
                return old;
            }
            java.util.Set<EntityRef> removed = old.removed();
            if (inArrays) {
                java.util.Set<EntityRef> r = new java.util.HashSet<>(removed);
                r.add(ref);
                removed = java.util.Set.copyOf(r);
            }
            int size = old.size() - (inPending ? old.pending().size() - pending.size() : 0) - (inArrays ? 1 : 0);
            State next = new State(old.byKind(), old.suffix(), pending, removed, Math.max(0, size));
            return removed.size() >= FOLD_AT ? counted(fold(next)) : next;
        });
    }

    /** True when the sorted array holds {@code ref} (binary search on its lower-cased id, then the exact ref). */
    private static boolean find(Entry[] a, EntityRef ref) {
        if (a == null) {
            return false;
        }
        String id = ref.id();
        for (int i = lowerBound(a, id); i < a.length && compareLower(a[i].id(), id) == 0; i++) {
            if (a[i].id().equals(id)) {
                return true;
            }
        }
        return false;
    }

    /** Replaces the whole index with {@code hits}, atomically for readers. */
    public void replaceAll(List<EntityHit> hits) {
        Map<String, String> pool = new HashMap<>();
        Map<String, List<Entry>> grouped = new HashMap<>();
        for (EntityHit h : hits) {
            grouped.computeIfAbsent(h.ref().kind(), k -> new ArrayList<>()).add(entry(h, pool));
        }
        Map<String, Entry[]> byKind = new HashMap<>();
        grouped.forEach((k, list) -> byKind.put(k, sorted(list)));
        state.set(new State(Map.copyOf(byKind), Map.of(), List.of(), java.util.Set.of(), hits.size()));
    }

    /**
     * Replaces one kind's entries with {@code ids}, atomically for readers, the other kinds untouched. Every entity has the
     * identifier as its title; its subtitle is {@code words[i]} (null or blank: none) and then {@code subtitle}, which the
     * index keeps once for the kind instead of once for each entity. {@code words} may be null (none have words).
     */
    public void replaceKind(String kind, String subtitle, String[] ids, String[] words) {
        List<Entry> list = new ArrayList<>(ids.length);
        for (int i = 0; i < ids.length; i++) {
            String w = words == null || words[i] == null || words[i].isBlank() ? null : words[i];
            list.add(new Entry(kind, ids[i], null, w, false));
        }
        Entry[] sorted = sorted(list);
        state.updateAndGet(old -> {
            Map<String, Entry[]> byKind = new HashMap<>(old.byKind());
            byKind.put(kind, sorted);
            Map<String, String> suffix = new HashMap<>(old.suffix());
            suffix.put(kind, subtitle);
            return rebuilt(old, byKind, suffix, kind);
        });
    }

    /** Forgets every entry of the kinds not in {@code keep}. */
    public void retainKinds(java.util.Set<String> keep) {
        state.updateAndGet(old -> {
            if (keep.containsAll(old.byKind().keySet())) {
                return old;
            }
            Map<String, Entry[]> byKind = new HashMap<>(old.byKind());
            byKind.keySet().retainAll(keep);
            Map<String, String> suffix = new HashMap<>(old.suffix());
            suffix.keySet().retainAll(keep);
            return rebuilt(old, byKind, suffix, null);
        });
    }

    /** Forgets every entry of one kind. */
    public void removeKind(String kind) {
        state.updateAndGet(old -> {
            if (!old.byKind().containsKey(kind)) {
                return old;
            }
            Map<String, Entry[]> byKind = new HashMap<>(old.byKind());
            byKind.remove(kind);
            Map<String, String> suffix = new HashMap<>(old.suffix());
            suffix.remove(kind);
            return rebuilt(old, byKind, suffix, kind);
        });
    }

    /** A state over new arrays: the kind's pending additions and removals (made against its older entries) are dropped. */
    private static State rebuilt(State old, Map<String, Entry[]> byKind, Map<String, String> suffix, String replaced) {
        List<Entry> pending = replaced == null ? old.pending() : old.pending().stream().filter(e -> !e.kind().equals(replaced)).toList();
        java.util.Set<EntityRef> removed = replaced == null ? old.removed()
                : old.removed().stream().filter(r -> !r.kind().equals(replaced)).collect(java.util.stream.Collectors.toUnmodifiableSet());
        int size = pending.size() + byKind.values().stream().mapToInt(a -> a.length).sum() - removed.size();
        return new State(Map.copyOf(byKind), Map.copyOf(suffix), pending, removed, Math.max(0, size));
    }

    /**
     * Removed entities dropped from the sorted arrays, then pending additions merged in; a later entry for the same
     * entity replaces the earlier.
     */
    private static State fold(State s) {
        Map<String, Entry[]> byKind = new HashMap<>(s.byKind());
        if (!s.removed().isEmpty()) {
            java.util.Set<String> touched = new java.util.HashSet<>();
            s.removed().forEach(r -> touched.add(r.kind()));
            for (String k : touched) {
                Entry[] a = byKind.get(k);
                if (a != null) {
                    byKind.put(k, Arrays.stream(a).filter(e -> !s.removed().contains(ref(e))).toArray(Entry[]::new));
                }
            }
        }
        Map<String, List<Entry>> added = new HashMap<>();
        s.pending().forEach(e -> added.computeIfAbsent(e.kind(), k -> new ArrayList<>()).add(e));
        added.forEach((k, list) -> {
            Map<String, Entry> merged = new java.util.LinkedHashMap<>();
            for (Entry e : byKind.getOrDefault(k, new Entry[0])) {
                merged.put(e.id(), e);
            }
            list.forEach(e -> merged.put(e.id(), e));
            byKind.put(k, sorted(new ArrayList<>(merged.values())));
        });
        int size = byKind.values().stream().mapToInt(a -> a.length).sum();
        return new State(Map.copyOf(byKind), s.suffix(), List.of(), java.util.Set.of(), size);
    }

    private State counted(State folded) {
        folds.incrementAndGet();
        return folded;
    }

    /** How many folds this index has made (a retried update may count one twice; a test counts them single-threaded). */
    long folds() {
        return folds.get();
    }

    private static Entry[] sorted(List<Entry> list) {
        Entry[] a = list.toArray(new Entry[0]);
        Arrays.sort(a, BY_ID);
        return a;
    }

    /** The number of entities indexed. */
    public int size() {
        return state.get().size();
    }

    /**
     * The heap this index holds, in bytes (an estimate: entries, their strings, the sorted arrays; strings shared by several
     * entries are counted once), for the caches page and a test's ceiling.
     */
    public long heapBytes() {
        State s = state.get();
        java.util.Set<String> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        long bytes = 0;
        List<Entry> all = new ArrayList<>(s.pending());
        for (Entry[] a : s.byKind().values()) {
            bytes += 16 + 4L * a.length;
            all.addAll(Arrays.asList(a));
        }
        for (Entry e : all) {
            bytes += 32;
            for (String str : new String[] {e.id(), e.title(), e.sub()}) {
                if (str != null && seen.add(str)) {
                    bytes += 24 + 16 + str.length();
                }
            }
        }
        for (String str : s.suffix().values()) {
            bytes += 40 + str.length();
        }
        return bytes;
    }

    /** Hits of {@code kind} (null or blank for any kind) matching {@code text}; blank text matches all. */
    public List<EntityHit> search(String kind, String text, int limit) {
        int max = Math.max(0, limit);
        if (max == 0) {
            return List.of();
        }
        String q = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        State s = state.get();
        List<Entry[]> arrays = new ArrayList<>();
        if (kind == null || kind.isBlank()) {
            s.byKind().keySet().stream().sorted().forEach(k -> arrays.add(s.byKind().get(k)));
        } else if (s.byKind().containsKey(kind)) {
            arrays.add(s.byKind().get(kind));
        }
        List<Entry> pending = s.pending().stream().filter(e -> kind == null || kind.isBlank() || e.kind().equals(kind)).toList();
        // rank 0: ids starting with q (binary search in each sorted array), in id order
        List<Entry> out = new ArrayList<>();
        java.util.Set<EntityRef> seen = new java.util.HashSet<>();
        List<Entry> prefix = new ArrayList<>();
        for (Entry[] a : arrays) {
            for (int i = lowerBound(a, q); i < a.length && startsLower(a[i].id(), q) && prefix.size() < max + pending.size(); i++) {
                if (s.removed().isEmpty() || !s.removed().contains(ref(a[i]))) {
                    prefix.add(a[i]);
                }
            }
        }
        pending.stream().filter(e -> startsLower(e.id(), q)).forEach(prefix::add);
        prefix.sort(BY_ID);
        take(prefix, out, seen, max);
        if (q.isEmpty() || out.size() >= max) {
            return out.stream().map(e -> hit(s, e)).toList();
        }
        // rank 1: ids containing q; rank 2: titles containing q (scans, stopping at the limit)
        for (int rank = 1; rank <= 2 && out.size() < max; rank++) {
            List<Entry> found = new ArrayList<>();
            for (Entry[] a : arrays) {
                for (Entry e : a) {
                    if (found.size() >= max) {
                        break;
                    }
                    if (matches(s, e, q, rank) && !seen.contains(ref(e)) && (s.removed().isEmpty() || !s.removed().contains(ref(e)))) {
                        found.add(e);
                    }
                }
            }
            for (Entry e : pending) {
                if (matches(s, e, q, rank) && !seen.contains(ref(e))) {
                    found.add(e);
                }
            }
            found.sort(BY_ID);
            take(found, out, seen, max);
        }
        return out.stream().map(e -> hit(s, e)).toList();
    }

    private static boolean matches(State s, Entry e, String q, int rank) {
        if (rank == 1) {
            return !startsLower(e.id(), q) && containsLower(e.id(), q);
        }
        return !containsLower(e.id(), q) && textContains(s, e, q);
    }

    /** True when the lower-cased "title subtitle" contains q (made only when q has a space, which could span the joining space). */
    private static boolean textContains(State s, Entry e, String q) {
        String title = e.title() == null ? e.id() : e.title();
        String sub = subtitle(s, e);
        if (q.indexOf(' ') >= 0) {
            return (title + " " + sub).toLowerCase(Locale.ROOT).contains(q);
        }
        return containsLower(title, q) || (sub != null && containsLower(sub, q)) || (sub == null && containsLower("null", q));
    }

    private static void take(List<Entry> from, List<Entry> out, java.util.Set<EntityRef> seen, int max) {
        for (Entry e : from) {
            if (out.size() >= max) {
                return;
            }
            if (seen.add(ref(e))) {
                out.add(e);
            }
        }
    }

    /** The first index whose id is not less than {@code q} (compared lower-cased). */
    private static int lowerBound(Entry[] a, String q) {
        int lo = 0;
        int hi = a.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (compareLower(a[mid].id(), q) < 0) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        return lo;
    }

    /** Compares two strings as their lower-case forms, character by character, without making them. */
    private static int compareLower(String a, String b) {
        int n = Math.min(a.length(), b.length());
        for (int i = 0; i < n; i++) {
            char x = Character.toLowerCase(a.charAt(i));
            char y = Character.toLowerCase(b.charAt(i));
            if (x != y) {
                return x - y;
            }
        }
        return a.length() - b.length();
    }

    /** True when {@code s}, lower-cased, starts with {@code q} (already lower-case). */
    private static boolean startsLower(String s, String q) {
        return s.regionMatches(true, 0, q, 0, q.length());
    }

    /** True when {@code s}, lower-cased, contains {@code q} (already lower-case). */
    private static boolean containsLower(String s, String q) {
        int n = q.length();
        for (int i = 0; i + n <= s.length(); i++) {
            if (s.regionMatches(true, i, q, 0, n)) {
                return true;
            }
        }
        return false;
    }
}
