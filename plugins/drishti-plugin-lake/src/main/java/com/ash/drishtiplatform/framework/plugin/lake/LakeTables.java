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
import com.ash.drishtiplatform.lake.read.DayFiles;
import com.ash.drishtiplatform.lake.read.TableReader;
import com.ash.drishtiplatform.lake.read.TableSnapshot;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.ash.drishtiplatform.framework.plugin.lake.LakeSourcePlugin.PartKey;

/** LakeTables: a part of {@link LakeSourcePlugin}, moved out of it without change of behaviour (i12 S3). */
final class LakeTables {
    final LakeSourcePlugin p;

    LakeTables(LakeSourcePlugin p) {
        this.p = p;
    }


    PartKey key(String kind, TableSnapshot l, LocalDate date) {
        // the date's own rows (a commit on another date keeps this date's entries) and the table's columns
        return new PartKey(p.owner, kind, date, dayVersion(l, date), schemaDigest(l));
    }

    /**
     * The one name of what a snapshot holds of a date: every cache key, the hot file's check and the version a figure carries are made from it. It changes
     * when the date's readable rows may have changed: a data file added, replaced or removed, or a deletion vector or delete file that applies to one of the
     * date's own files. A date without deleted rows is named by its files alone, the same text in every release, so a version kept in an official record or an
     * approval stays the version of the same data. Empty for a date the table does not hold.
     */
    static String dayVersion(TableSnapshot l, LocalDate date) {
        DayFiles day = l.day(date).orElse(null);
        if (day == null) {
            return "";
        }
        if (!day.deletes()) {
            return day.stamp();
        }
        String version = l.dayStamp(date);
        // a table read through another table's schema names its files but not their deletes: then the snapshot stands for them, for such a date only
        return version.equals(day.stamp()) ? DayFiles.foldStamp(version, java.util.List.of(stamp(l))) : version;
    }

    /** A snapshot's schema digest, kept while the snapshot is: a change of columns with no new file (a metadata-only commit) still misses. */
    static final com.github.benmanes.caffeine.cache.Cache<TableSnapshot, String> SCHEMAS = Caffeine.newBuilder().weakKeys().build();

    static String schemaDigest(TableSnapshot l) {
        return SCHEMAS.get(l, s -> {
            java.security.MessageDigest md = com.ash.drishtiplatform.tools.codec.Hashes.sha256();
            com.ash.drishtiplatform.tools.codec.Hashes.update(md, s.columns() + "\n" + new java.util.TreeMap<>(s.promoted()));
            return com.ash.drishtiplatform.tools.codec.Hashes.hex(md).substring(0, 16);
        });
    }

    /** The newest business date of the kind's table, from its latest layout (cached; no data read). */
    public Optional<LocalDate> latestDate(String kind) {
        if (!p.tables.containsKey(kind)) {
            return Optional.empty();
        }
        return readableLayout(kind, null).filter(l -> !l.dates().isEmpty()).map(l -> l.dates().last());
    }

    /** The oldest business date of the kind's table, from its latest layout (cached; no data read). */
    public Optional<LocalDate> earliestDate(String kind) {
        if (!p.tables.containsKey(kind)) {
            return Optional.empty();
        }
        return readableLayout(kind, null).filter(l -> !l.dates().isEmpty()).map(l -> l.dates().first());
    }

    /** Every business date of the kind's table, from its latest layout (cached; no data read). */
    public Optional<java.util.NavigableSet<LocalDate>> heldDates(String kind) {
        if (!p.tables.containsKey(kind)) {
            return Optional.empty();
        }
        return readableLayout(kind, null).map(l -> java.util.Collections.unmodifiableNavigableSet(new java.util.TreeSet<>(l.dates())));
    }

    /** A table's versions answer {@code knownAt}. */
    public Map<LocalDate, Long> inventory(String kind, int maxDates) {
        if (!p.tables.containsKey(kind)) {
            return Map.of();
        }
        Optional<TableSnapshot> l = readableLayout(kind, null);
        Map<LocalDate, Long> out = new LinkedHashMap<>();
        if (l.isPresent()) {
            for (LocalDate d : l.get().dates().descendingSet()) {
                if (out.size() >= maxDates) {
                    break;
                }
                out.put(d, (long) p.lakeIdMaps.idMap(kind, l.get(), d).size());
            }
        }
        return out;
    }

    void add(String kind) {
        p.modes.put(kind, p.context.setting("mode." + kind, "snapshot"));
        p.tables.putIfAbsent(kind, p.lake.table(kind));
    }

    /** New tables in the domain (a kind loaded after start), served without a restart; true when one was found. */
    boolean discoverTables() {
        if (!p.discover) {
            return false;
        }
        try {
            List<String> found = p.lake.newTables(p.tables.keySet());
            found.forEach(this::add);
            return !found.isEmpty();
        } catch (IOException | RuntimeException e) {
            return false;                                       // the lake cannot be listed now: the next reindex tries again
        }
    }

    List<String> kinds(String configured) throws IOException {
        if (!configured.isBlank()) {
            return java.util.Arrays.stream(configured.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        }
        return p.lake.tables();
    }

    /** The one snapshot of a kind that every read of the running call is answered from. */
    private record Pinned(String kind, TableSnapshot snapshot) {}

    private static final ScopedValue<Pinned> PINNED = ScopedValue.newInstance();

    /** Runs {@code read} with every look at {@code kind}'s table answered from the snapshot of {@code knownAt} as it is now: an answer made of several reads is of one version. */
    <T> T fromOneSnapshot(String kind, Instant knownAt, java.util.concurrent.Callable<T> read) throws Exception {
        Optional<TableSnapshot> l = readableLayout(kind, knownAt);
        return l.isEmpty() ? read.call() : ScopedValue.where(PINNED, new Pinned(kind, l.get())).call(read::call);
    }

    Optional<TableSnapshot> layout(String kind, Instant knownAt) {
        if (PINNED.isBound() && PINNED.get().kind().equals(kind)) {
            return Optional.of(PINNED.get().snapshot());
        }
        TableReader t = p.tables.get(kind);
        if (t == null) {
            return Optional.empty();
        }
        if (knownAt == null) {
            return Optional.ofNullable(LakeDocs.join(p.latest.get(kind, k -> {
                if (LakeStores.rereadsEachCycle(p.format)) {
                    p.lake.refresh();                // the store keeps a table's current state until told: read it again each cycle
                }
                return snapshot(t, com.ash.drishtiplatform.lake.spi.AsOf.LATEST);
            })));
        }
        return Optional.ofNullable(LakeDocs.join(p.travelled.get(kind + "@" + knownAt.toEpochMilli(), k -> snapshot(t, com.ash.drishtiplatform.lake.spi.AsOf.time(knownAt)))));
    }

    /** The table's snapshot {@code asOf}, or null when there is no table then. */
    static TableSnapshot snapshot(TableReader t, com.ash.drishtiplatform.lake.spi.AsOf asOf) {
        try {
            return t.snapshot(asOf).orElse(null);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    /** The files of the snapshot's {@code date} (none when it holds no such date). */
    static int fileCount(TableSnapshot l, LocalDate date) {
        return l.day(date).map(d -> d.files().size()).orElse(0);
    }

    /** Each table's latest and previous dates (the id-map TTL never drops them); throws when a table cannot be read now. */
    java.util.Set<LocalDate> latestDates() {
        java.util.Set<LocalDate> out = new java.util.HashSet<>();
        for (String kind : p.tables.keySet()) {
            layout(kind, null).ifPresent(l -> {
                java.util.NavigableSet<LocalDate> ds = l.dates();
                if (!ds.isEmpty()) {
                    out.add(ds.last());
                    LocalDate prev = ds.lower(ds.last());
                    if (prev != null) {
                        out.add(prev);
                    }
                }
            });
        }
        return out;
    }

    /** The promoted paths the table really has as columns (a pack may declare more than a writer wrote). */
    Map<String, String> promotedColumns(String kind, TableSnapshot l) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String path : p.promoted.getOrDefault(kind, List.of())) {
            String column = path.replace(".", "__");
            if (l.columns().indexOf(column) >= 0) {
                out.put(path, column);
            }
        }
        return out;
    }

    /** Partitions to look in for {@code date}, newest first. */
    List<LocalDate> candidates(String kind, TableSnapshot l, LocalDate date) {
        var head = date == null ? l.dates().descendingSet() : l.dates().headSet(date, true).descendingSet();
        List<LocalDate> out = new ArrayList<>();
        boolean effective = "effective".equals(p.modes.get(kind));
        for (LocalDate d : head) {
            if (!effective && date != null && d.isBefore(date.minusDays(p.lookbackDays))) {
                break;
            }
            out.add(d);
            if (!effective) {
                break;   // a snapshot table: the newest partition on or before the date holds everything
            }
        }
        return out;
    }

    /** The table's snapshot; a log that cannot be read (the lake reader records it: health says so) is a failure, not "not held". */
    Optional<TableSnapshot> readableLayout(String kind, Instant knownAt) {
        try {
            return layout(kind, knownAt);
        } catch (RuntimeException e) {
            throw LakeReads.failure(kind, "log", e);
        }
    }
    final Map<String, String> versions = new java.util.concurrent.ConcurrentHashMap<>();

    /** The table's version and its commit time ({@code 7@1760700000000}): a rewritten table has a new one even when its version number repeats. */
    static String stamp(TableSnapshot l) {
        return l.version() + "@" + l.committed().toEpochMilli();
    }

    /** {@link #dayVersion} of the current snapshot; {@code none} for a date the table does not hold (rows that arrive for it later give it a version). */
    public Optional<String> dataVersion(String kind, LocalDate date) {
        if (date == null) {
            return dataVersion(kind);
        }
        try {
            return layout(kind, null).map(l -> dayVersion(l, date)).map(v -> v.isEmpty() ? "none" : v);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    public Optional<String> dataVersion(String kind) {
        try {
            return layout(kind, null).map(LakeTables::stamp);
        } catch (RuntimeException e) {
            return Optional.empty();                           // the log cannot be read now: the caller keeps what it has
        }
    }

    /** The table's id from its Delta log, else its location: the same on every server that reads this table (Drishti*net's replicas). */
    static String host() {
        try {
            return java.net.InetAddress.getLocalHost().getHostName();
        } catch (IOException e) {
            return "localhost";
        }
    }

    public Optional<String> tableIdentity(String kind) {
        TableReader t = p.tables.get(kind);
        if (t == null) {
            return Optional.empty();
        }
        try {
            com.ash.drishtiplatform.lake.read.TableIdentity u = t.identity();
            if (u.id() != null && !u.id().isBlank()) {
                return Optional.of(u.text());
            }
            String where = u.location() == null ? "" : u.location().replaceAll("/+$", "");     // no id: where it is, on this host when local
            boolean remote = where.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*") && !where.startsWith("file:");
            return Optional.of("location:" + (remote ? "" : host() + ":") + where);
        } catch (IOException | RuntimeException e) {
            return Optional.empty();
        }
    }

    /** No table for the kind, or a table not created yet: nothing of it is here (Drishti*net leaves this source out of the digest). */
    public boolean holdsNone(String kind) {
        if (p.tables.get(kind) == null) {
            return true;
        }
        try {
            return layout(kind, null).isEmpty();
        } catch (RuntimeException e) {
            return false;                                      // the log cannot be read now: it may hold some
        }
    }

    public java.time.Instant lastUpdate() {
        return p.lastUpdate;
    }

    /**
     * Rebuilds the search index from each table's newest partition (identifiers are stable across dates). A table whose
     * log or newest ids cannot be read keeps the ids it listed before (type-ahead still finds them), says so to searches
     * ({@link #listingProblem}) and to health, and is tried again at the next reindex.
     */
    void reindex() {
        if (p.loaders.isShutdown()) {
            return;                                    // closed: a run already due when the connector stopped reads nothing (QA2-23)
        }
        discoverTables();
        for (String kind : p.tables.keySet()) {
            String where = "log";
            try {
                Optional<TableSnapshot> layout = layout(kind, null);
                if (layout.isEmpty()) {
                    listed.remove(kind);
                    p.index.removeKind(kind);
                    p.listings.ok(kind);
                    continue;
                }
                if (!layout.get().dates().isEmpty()) {
                    where = layout.get().dates().last().toString();
                }
                refresh(kind, layout.get());
                listed.put(kind, Instant.now());
                p.listings.ok(kind);
            } catch (RuntimeException e) {
                if (p.loaders.isShutdown()) {
                    return;                            // closed while this run was reading: nothing to report (QA2-23)
                }
                // a table being rewritten, a broken log, an unreadable newest day: the previous ids stay listed
                RuntimeException why = LakeReads.failure(kind, where, e);
                Instant kept = listed.get(kind);
                p.listings.failed(kind, why instanceof com.ash.drishtiplatform.api.UnreadableData ? why.getMessage()
                        : "log".equals(where) ? "the table's log cannot be read" : "its " + where + " files cannot be read",
                        kept);
            }
        }
        listed.keySet().retainAll(p.tables.keySet());
        p.index.retainKinds(p.tables.keySet());
    }

    /** True while the periodic reindex is scheduled (from start to close). */
    boolean reindexScheduled() {
        java.util.concurrent.ScheduledFuture<?> f = p.reindexTask;
        return f != null && !f.isCancelled() && !f.isDone();
    }

    /** When each kind last listed its ids at a reindex (the ids themselves are in the index, one kind replaced at a time, so a kind that cannot be read keeps its older ones). */
    final Map<String, Instant> listed = new java.util.concurrent.ConcurrentHashMap<>();

    /** Kind to the listing (version stamp) whose type-ahead words failed to read and were logged: one warning per kind and listing. */
    private final Map<String, String> wordsWarned = new java.util.concurrent.ConcurrentHashMap<>();

    public Optional<String> listingProblem(String kind) {
        // a search says why, instead of an empty list: for a kind this connector is known to read (a table it holds, or any kind
        // of a lake file's connector); an older-form root that found no tables claims no kind, so it never marks other searches partial
        if (!p.memoryOnly && !p.lake.health(Instant.now()).reachable() && (p.tables.containsKey(kind) || !p.lakeName.isEmpty())) {
            if (p.lakeStatus.nothingLoadedYet()) {
                return p.listings.listing(kind);                // nothing to search yet: the other sources answer, and the answer is whole
            }
            return Optional.of(p.lakeStatus.unreachable());
        }
        return p.listings.listing(kind);
    }

    /**
     * The kind's ids on its newest date into the search index (when {@link #indexed}); the date's columns load on first use. The index keeps the kind's subtitle once, and an entity's own type-ahead words.
     */
    void refresh(String kind, TableSnapshot l) {
        RuntimeException wordsUnread = null;
        String now = stamp(l);
        String was = versions.get(kind);                        // the stamp is put once the newest day's ids and words were read (below)
        if (was == null || !was.equals(now)) {
            Instant committed = l.committed();                  // the version's commit time
            Instant before = p.lastUpdate;
            if (before == null || committed.isAfter(before)) {
                p.lastUpdate = committed;
            }
        }
        if (!l.dates().isEmpty()) {                             // ids from the id column alone: no document is read
            if (p.lakeSearch.indexed(kind)) {
                LocalDate newest = l.dates().last();
                Map<String, String> words;
                try {
                    words = p.lakeSearch.readTypeAheadWords(kind, l, newest);
                    wordsWarned.remove(kind);
                } catch (RuntimeException e) {
                    if (!now.equals(wordsWarned.put(kind, now))) {   // once per kind and listing, with its cause: never swallowed
                        LakeSourcePlugin.LOG.warn("lake {}: the type-ahead words of {} on {} cannot be read; {}", p.sourceName, kind, newest,
                                listed.containsKey(kind) ? "its earlier ids and words stay searchable" : "it is found by id only until they read", e);
                    }
                    if (listed.containsKey(kind)) {
                        throw e;                                // the kind's earlier ids and words stay in the index; the reindex reports why
                    }
                    wordsUnread = e;                            // first listing: its ids now, found by id only; the search says why
                    words = Map.of();
                }
                p.lakeSearch.indexDay(p.index, kind, l, newest, words);
                if (wordsUnread != null) {
                    listed.put(kind, Instant.now());            // its ids are listed (by id only): the listing says so, not "none"
                }
            } else {
                p.index.removeKind(kind);
            }
            versions.put(kind, now);                            // after a failed read the stamp stays the older one: the retry restates
            if (p.lakeSearch.indexed(kind) && p.dated.enabled()) {
                p.dated.putDay(kind, l.dates().last(), p.lakeSearch.idHits(kind, l, l.dates().last()));
                p.dated.plan(kind, l.dates());
                if (was != null && !was.equals(now)) {
                    p.dated.restatedAll(kind);                    // a commit: a past day may have been restated
                }
            }
            // the newest day's columns are NOT read here: start-up holds no column set (minimal heap); the first search or scan of the kind
            // loads them into the budgeted cache (columnSet), and the same answers follow
        } else {
            p.index.removeKind(kind);
            versions.put(kind, now);
        }
        if (wordsUnread != null) {
            throw new com.ash.drishtiplatform.api.UnreadableData("its names and other type-ahead words cannot be read yet: it is found by id only", wordsUnread);
        }
    }

    /** A data-load signal merged into the next purge: the tables' newest versions are read again at the next read (layouts only). */
    public void refreshVersions() {
        p.lake.refresh();                      // the store reads its tables' current state again now (Iceberg keeps its table metadata until told)
        p.latest.synchronous().invalidateAll();
        if (discoverTables()) {              // a new table in the domain is listed at once, not at the next reindex
            p.loaders.execute(this::reindex);
        }
        if (p.memoryOnly) {
            p.loaders.execute(this::reindex);   // a memory table just filled (or evicted): its kind is found and listed now, not at the next sweep
        }
    }
}
