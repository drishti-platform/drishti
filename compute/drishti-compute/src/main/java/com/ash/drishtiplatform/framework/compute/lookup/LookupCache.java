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
package com.ash.drishtiplatform.framework.compute.lookup;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The lookup connector's memory, per node (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"): the newest documents by kind and id (at most
 * {@code size}, the least recently used leave first), the ids the service does not know (kept {@code notFoundFor}), the last failure of an
 * id (for the "why not held" line), and the rows waiting to be written into the lake (written behind, in batches). Keys are kind and id only:
 * nothing here names who asked.
 */
final class LookupCache {

    /** A document and when it was fetched. */
    record Held(Map<String, Object> doc, Instant fetchedAt) {
    }

    /** A row waiting for the lake. */
    record Pending(String kind, String id, String json, Instant fetchedAt) {
    }

    private final int size;
    private final Duration notFoundFor;
    private final Clock clock;
    private final LinkedHashMap<String, Held> held;
    private final Map<String, Instant[]> unknown = new LinkedHashMap<>();
    private final Map<String, String> unknownWords = new LinkedHashMap<>();
    private final LinkedHashMap<String, String> failures = new LinkedHashMap<>();
    private final LinkedHashMap<String, Pending> pending = new LinkedHashMap<>();
    final java.util.concurrent.atomic.AtomicLong hits = new java.util.concurrent.atomic.AtomicLong();
    final java.util.concurrent.atomic.AtomicLong lakeHits = new java.util.concurrent.atomic.AtomicLong();
    final java.util.concurrent.atomic.AtomicLong misses = new java.util.concurrent.atomic.AtomicLong();

    LookupCache(int size, Duration notFoundFor, Clock clock) {
        this.size = Math.max(1, size);
        this.notFoundFor = notFoundFor;
        this.clock = clock;
        this.held = new LinkedHashMap<>(16, 0.75f, true);
    }

    static String key(String kind, String id) {
        return kind + "|" + id;
    }

    synchronized Optional<Held> get(String kind, String id) {
        return Optional.ofNullable(held.get(key(kind, id)));
    }

    synchronized void put(String kind, String id, Held h) {
        String k = key(kind, id);
        Held before = held.get(k);
        if (before != null && before.fetchedAt().isAfter(h.fetchedAt())) {
            return;                                                     // a lake row older than what memory holds never replaces it
        }
        held.put(k, h);
        unknown.remove(k);
        unknownWords.remove(k);
        failures.remove(k);
        while (held.size() > size) {
            held.remove(held.keySet().iterator().next());
        }
    }

    /** The service knows no such id: not asked again for {@code notFoundFor}. */
    synchronized void unknown(String kind, String id, String words) {
        String k = key(kind, id);
        unknown.put(k, new Instant[] {clock.instant().plus(notFoundFor)});
        unknownWords.put(k, words);
        trim(unknown);
        trim(unknownWords);
    }

    /** The words of an id the service does not know, while that is remembered. */
    synchronized Optional<String> unknownWords(String kind, String id) {
        String k = key(kind, id);
        Instant[] until = unknown.get(k);
        if (until == null) {
            return Optional.empty();
        }
        if (clock.instant().isAfter(until[0])) {
            unknown.remove(k);
            unknownWords.remove(k);
            return Optional.empty();
        }
        return Optional.ofNullable(unknownWords.get(k));
    }

    synchronized void failed(String kind, String id, String words) {
        failures.put(key(kind, id), words);
        trim(failures);
    }

    synchronized Optional<String> failure(String kind, String id) {
        return Optional.ofNullable(failures.get(key(kind, id)));
    }

    /** Queues a row for the lake (the newest of an id replaces a waiting older one); the count waiting. */
    synchronized int queue(Pending p) {
        pending.put(key(p.kind(), p.id()), p);
        while (pending.size() > size) {                                 // the lake has been away long: the oldest waiting rows go
            pending.remove(pending.keySet().iterator().next());
        }
        return pending.size();
    }

    synchronized List<Pending> drain() {
        List<Pending> out = new ArrayList<>(pending.values());
        pending.clear();
        return out;
    }

    /** Rows a write could not take go back, unless a newer row of the id is already waiting. */
    synchronized void requeue(List<Pending> rows) {
        for (Pending p : rows) {
            pending.putIfAbsent(key(p.kind(), p.id()), p);
        }
    }

    synchronized int backlog() {
        return pending.size();
    }

    synchronized int size() {
        return held.size();
    }

    synchronized void clear() {
        held.clear();
        unknown.clear();
        unknownWords.clear();
        failures.clear();
    }

    private void trim(Map<String, ?> m) {
        while (m.size() > size) {
            m.remove(m.keySet().iterator().next());
        }
    }
}
