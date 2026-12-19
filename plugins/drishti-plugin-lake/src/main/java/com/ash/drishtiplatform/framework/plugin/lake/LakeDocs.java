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

import com.ash.drishtiplatform.framework.lakehost.LakeReads;
import com.ash.drishtiplatform.lake.read.IdMap;
import com.ash.drishtiplatform.lake.read.TableSnapshot;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.framework.common.ReferenceScanner;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import com.ash.drishtiplatform.framework.plugin.lake.LakeSourcePlugin.Part;

/** LakeDocs: a part of {@link LakeSourcePlugin}, moved out of it without change of behaviour (i12 S3). */
final class LakeDocs {
    final LakeSourcePlugin p;

    LakeDocs(LakeSourcePlugin p) {
        this.p = p;
    }


    /**
     * Makes the first read of a recent past date as quick as a later one: for each table, the id map of its newest
     * {@code dates} partitions and one document of each (which loads the Parquet reader and its classes). The newest
     * partition is already warm from the reindex. A failure is ignored: the read does the same work and reports it.
     */
    void warmRecentDates(int dates) {
        for (String kind : p.tables.keySet()) {
            if (p.warmStopped) {
                return;
            }
            try {
                Optional<TableSnapshot> l = p.lakeTables.layout(kind, null);
                if (l.isEmpty()) {
                    continue;
                }
                int n = 0;
                for (LocalDate d : l.get().dates().descendingSet()) {
                    if (n++ >= dates || p.warmStopped) {
                        break;
                    }
                    IdMap ids = p.lakeIdMaps.idMap(kind, l.get(), d);
                    if (ids.size() > 0) {
                        doc(EntityRef.of(kind, ids.id(0)), l.get(), d, p.warmReads);   // background: its own slot, never a page's
                    }
                }
            } catch (RuntimeException e) {
                // the read of that date will say what is wrong
            }
        }
    }

    Part part(String kind, TableSnapshot l, LocalDate date) {
        return join(p.parts.get(p.lakeTables.key(kind, l, date), k -> {
            Map<String, String> docs = new HashMap<>();
            try {
                l.documents(date, docs::put);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            Map<String, Set<String>> refs = new HashMap<>();
            docs.forEach((id, json) -> ReferenceScanner.referencedIds(json).forEach(r -> refs.computeIfAbsent(r, x -> new HashSet<>()).add(id)));
            return new Part(Collections.unmodifiableMap(docs), Collections.unmodifiableMap(refs));
        }));
    }

    /** Waits for a load, rethrowing what it threw (not wrapped). */
    static <T> T join(java.util.concurrent.CompletableFuture<T> f) {
        try {
            return f.join();
        } catch (java.util.concurrent.CompletionException e) {
            if (e.getCause() instanceof RuntimeException re) {
                throw re;
            }
            if (e.getCause() instanceof Error err) {
                throw err;
            }
            throw e;
        }
    }

    public Optional<EntityDocument> fetch(EntityRef ref) throws IOException {
        return fetch(ref, AsOf.LATEST);
    }

    public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) throws IOException {
        Optional<TableSnapshot> l = p.lakeTables.readableLayout(ref.kind(), asOf.knownAt());
        if (l.isEmpty()) {
            return Optional.empty();
        }
        for (LocalDate d : p.lakeTables.candidates(ref.kind(), l.get(), asOf.businessDate())) {
            String json;
            try {
                json = doc(ref, l.get(), d);
            } catch (RuntimeException e) {
                // the date's files cannot be read (truncated, a codec the engine does not decompress): the read fails
                // naming them, rather than looking as if the table did not hold the entity
                throw LakeReads.failure(ref.kind(), d.toString(), e);
            }
            if (json == null) {
                continue;
            }
            if (json.contains("\"$vector\"")) {
                json = withVectors(ref, l.get(), d, json);
            }
            DataNode doc = p.context.parseJson(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
            return Optional.of(new EntityDocument(ref, doc, new Provenance(p.sourceName, l.get().version(), Instant.now(), false,
                    d == LocalDate.MIN ? null : d)));
        }
        return Optional.empty();
    }

    /**
     * History queries' fast path (DATA_ARCHITECTURE.md › History queries: an entity over time, section 10): the dates the table's snapshot already lists in memory
     * ({@code business_date=} partitions from..to) whose id map holds the entity, so the per-day read
     * ({@link com.ash.drishtiplatform.api.HistoryReads#perDay}) reads only those days' row groups and never a date without the entity. Id maps are
     * the ones single reads use (memory-mapped, cached). For an effective table these are the entity's change dates. No document is read.
     */
    public Optional<java.util.NavigableSet<LocalDate>> days(EntityRef ref, LocalDate from, LocalDate to) {
        if (!p.tables.containsKey(ref.kind())) {
            return Optional.of(new java.util.TreeSet<>());
        }
        Optional<TableSnapshot> l = p.lakeTables.readableLayout(ref.kind(), null);
        if (l.isEmpty()) {
            return Optional.of(new java.util.TreeSet<>());
        }
        java.util.TreeSet<LocalDate> out = new java.util.TreeSet<>();
        for (LocalDate d : l.get().dates().subSet(from, true, to, true)) {
            if (d == LocalDate.MIN) {
                continue;
            }
            try {
                if (p.lakeIdMaps.fileOf(ref.kind(), l.get(), d, ref.id()) >= 0) {
                    out.add(d);
                }
            } catch (RuntimeException e) {
                throw LakeReads.failure(ref.kind(), d.toString(), e);
            }
        }
        return Optional.of(out);
    }

    /**
     * The date's documents in one pass over its files (derived pages): a snapshot table only, whose newest partition on or
     * before the date holds every entity; an effective table (an entity's latest row across dates) is read entity by entity.
     */
    public boolean documents(String kind, AsOf asOf, java.util.function.Consumer<EntityDocument> sink) {
        if (!p.tables.containsKey(kind) || "effective".equals(p.modes.get(kind))) {
            return false;
        }
        Optional<TableSnapshot> l = p.lakeTables.readableLayout(kind, asOf.knownAt());
        if (l.isEmpty()) {
            return true;                                       // no such table yet: it holds nothing
        }
        List<LocalDate> dates = p.lakeTables.candidates(kind, l.get(), asOf.businessDate());
        if (dates.isEmpty()) {
            return true;
        }
        LocalDate d = dates.get(0);
        long version = l.get().version();
        RuntimeException[] callers = {null};                   // what the caller's own sink threw
        try {
            l.get().documents(d, (id, json) -> {
                DataNode doc;
                try {
                    doc = p.context.parseJson(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
                try {
                    sink.accept(new EntityDocument(EntityRef.of(kind, id), doc,
                            new Provenance(p.sourceName, version, Instant.now(), false, d == LocalDate.MIN ? null : d)));
                } catch (RuntimeException e) {
                    callers[0] = e;
                    throw e;
                }
            });
        } catch (IOException | RuntimeException e) {
            if (callers[0] != null) {
                throw callers[0];                              // the caller stopped reading (enough rows, a closed download): the table is fine
            }
            throw LakeReads.failure(kind, d.toString(), e);
        }
        return true;
    }

    /** A connector's {@code where} pushed down (docs/guides/DATA_LAKE_GUIDE.md, "Several source systems"): what it read and left out. */
    final com.ash.drishtiplatform.framework.lakehost.WherePushdown pushdown = new com.ash.drishtiplatform.framework.lakehost.WherePushdown();

    /** The pushed-down reads' counts since start: {@code filesRead}, {@code filesSkipped}, {@code rowsReturned}. */
    public Map<String, Long> pushdownStats() {
        return pushdown.stats();
    }

    /**
     * The date's documents of the files that may hold the rows {@code where} accepts (partition values, file statistics), the other rows of
     * those files left out by Lake's row test; the whole date (as {@link #documents(String, AsOf, java.util.function.Consumer)}) when
     * nothing can be left out. The connector tests every document it is given.
     */
    public boolean documents(String kind, AsOf asOf, List<com.ash.drishtiplatform.api.ScanRequest.Filter> where,
            java.util.function.Consumer<EntityDocument> sink) {
        if (where == null || where.isEmpty() || !p.tables.containsKey(kind) || "effective".equals(p.modes.get(kind))) {
            return documents(kind, asOf, sink);
        }
        Optional<TableSnapshot> l = p.lakeTables.readableLayout(kind, asOf.knownAt());
        List<LocalDate> dates = l.isEmpty() ? List.of() : p.lakeTables.candidates(kind, l.get(), asOf.businessDate());
        com.ash.drishtiplatform.framework.lakehost.WherePushdown.Plan plan = dates.isEmpty() ? null
                : com.ash.drishtiplatform.framework.lakehost.WherePushdown.plan(l.get(), l.get().day(dates.get(0)).orElse(null), where, p.lakeTables.promotedColumns(kind, l.get()));
        if (plan == null) {
            return documents(kind, asOf, sink);
        }
        LocalDate d = dates.get(0);
        long version = l.get().version();
        RuntimeException[] callers = {null};
        try {
            boolean read = pushdown.documents(l.get(), plan, p.context.setting("doc-column", "doc"), (id, json) -> {
                DataNode doc;
                try {
                    doc = p.context.parseJson(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
                try {
                    sink.accept(new EntityDocument(EntityRef.of(kind, id), doc,
                            new Provenance(p.sourceName, version, Instant.now(), false, d == LocalDate.MIN ? null : d)));
                } catch (RuntimeException e) {
                    callers[0] = e;
                    throw e;
                }
            });
            return read || documents(kind, asOf, sink);
        } catch (IOException | RuntimeException e) {
            if (callers[0] != null) {
                throw callers[0];
            }
            throw LakeReads.failure(kind, d.toString(), e);
        }
    }

    /** {@code 90s}, {@code 30m}, {@code 12h}, {@code 7d}, or an ISO-8601 duration ({@code PT12H}). */
    static java.time.Duration duration(String text) {
        String t = text.trim().toLowerCase(java.util.Locale.ROOT);
        if (t.startsWith("p")) {
            return java.time.Duration.parse(t.toUpperCase(java.util.Locale.ROOT));
        }
        long n = Long.parseLong(t.substring(0, t.length() - 1));
        return switch (t.charAt(t.length() - 1)) {
            case 's' -> java.time.Duration.ofSeconds(n);
            case 'm' -> java.time.Duration.ofMinutes(n);
            case 'h' -> java.time.Duration.ofHours(n);
            case 'd' -> java.time.Duration.ofDays(n);
            default -> throw new IllegalArgumentException("not a duration: " + text + " (use 90s, 30m, 12h or 7d)");
        };
    }

    /** The entity's document on one date, or null when that date's files do not hold it. */
    String doc(EntityRef ref, TableSnapshot l, LocalDate d) {
        return doc(ref, l, d, p.docReads);
    }

    /** The entity's document on one date, read under {@code slots} (pages: {@link #docReads}; background work: {@link #warmReads}). */
    String doc(EntityRef ref, TableSnapshot l, LocalDate d, com.ash.drishtiplatform.framework.common.support.ReadSlots slots) {
        // the id map says which file holds the entity; only that file's matching row group is read
        int file = p.lakeIdMaps.fileOf(ref.kind(), l, d, ref.id());
        if (file < 0) {
            return null;
        }
        String key = ref.kind() + "\u001f" + LakeIdMaps.diskStamp(l, d) + "\u001f" + d + "\u001f" + ref.id();
        String heapKey = p.owner + "\u001f" + key;                // the heap cache may be shared by connectors; the disk one is this connector's
        String json = p.docs.getIfPresent(heapKey);
        if (json == null && p.diskDocs != null) {                // second tier: documents read before, on disk (also by an earlier run)
            byte[] b = p.diskDocs.get(key);
            if (b != null) {
                json = new String(b, StandardCharsets.UTF_8);
                p.docs.put(heapKey, json);
                return json;
            }
        }
        if (json == null) {
            slots.acquire();                                   // refused when too many wait; never taken for a caller that has gone
            try {
                json = l.document(d, file, ref.id()).orElse(null);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            } finally {
                slots.release();
            }
            if (json != null) {
                // the disk first: a document in the heap tier is already on disk, so a reader the heap answers never leaves the disk
                // without it (the start-up warm-up and a page reading one document at once; a close dropping the warm-up's late write)
                if (p.diskDocs != null) {
                    p.diskDocs.put(key, json.getBytes(StandardCharsets.UTF_8));
                }
                p.docs.put(heapKey, json);
            }
        }
        return json;
    }

    /** A document whose vector columns were kept out of it ({@code {"$vector": "PNL"}} markers) with the vectors put back. */
    String withVectors(EntityRef ref, TableSnapshot l, LocalDate d, String json) {
        List<String> cols = p.vectorCols.getOrDefault(ref.kind(), List.of()).stream().filter(c -> l.columns().indexOf(c) >= 0).toList();
        if (cols.isEmpty()) {
            return json;
        }
        int file = p.lakeIdMaps.fileOf(ref.kind(), l, d, ref.id());
        // the records of a page are fetched at once: one read of the file's vector columns for all of them (VectorBatches)
        Map<String, double[]> vecs = p.vectorBatches.get(ref.kind() + "|" + System.identityHashCode(l) + "|" + d + "|" + file + "|" + cols, ref.id(),
                ids -> {
                    try {
                        return l.vectorsOf(d, file, ids, cols);
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                });
        return vecs.isEmpty() ? json : com.ash.drishtiplatform.lake.read.Documents.withVectors(json, vecs);
    }
}
