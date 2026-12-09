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
package com.ash.drishtiplatform.framework.plugin.iceberg;

import com.ash.drishtiplatform.framework.lakehost.MappedIdMap;
import com.ash.drishtiplatform.framework.lakehost.LakeReads;
import com.ash.drishtiplatform.lake.read.ColumnAsk;
import com.ash.drishtiplatform.lake.read.ColumnBlock;
import com.ash.drishtiplatform.lake.read.DataFile;
import com.ash.drishtiplatform.lake.read.DayFiles;
import com.ash.drishtiplatform.lake.read.IdMap;
import com.ash.drishtiplatform.lake.read.LakeHealth;
import com.ash.drishtiplatform.lake.read.LakeReader;
import com.ash.drishtiplatform.lake.read.TableReader;
import com.ash.drishtiplatform.lake.read.TableSnapshot;
import com.ash.drishtiplatform.lake.read.VectorRequest;
import com.ash.drishtiplatform.lake.spi.ColumnType;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.common.support.DatedHitIndex;
import com.ash.drishtiplatform.framework.common.support.HitIndex;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.ReferenceScanner;
import com.github.benmanes.caffeine.cache.AsyncCache;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Serves entities from Apache Iceberg tables, one table per kind, read through Drishti Lake's read API ({@code com.ash.drishtiplatform.lake.read}):
 * path-based tables at {@code <root>/<domain>/<kind>} or tables in a REST catalog's namespace, partitioned by
 * {@code business_date}, rows {@code (id, doc)} with the pack's promoted fields beside them.
 *
 * <p>A read for a business date takes the entity from the newest date on or before it: within {@code lookback-days}
 * for {@code snapshot} tables (every entity every date, the default; an entity absent that day is gone), or without
 * limit for {@code effective} tables (a row when the entity changes). {@code knownAt} reads the table's snapshot as of
 * that instant (Iceberg time travel), before later corrections.
 *
 * <p>Nothing reads a whole day of documents. A date's ids come from the id column alone (an id map, {@code id-map-mb},
 * 1024); one entity from the one file the id map names, read with {@code id = …} so Parquet skips every row group but
 * the one holding it ({@code doc-cache-mb}, 256, keeps recent documents; at most {@code max-concurrent-reads}, 16, at
 * once); searches, aggregates and reverse lookups from the promoted columns ({@code layout.<kind>.columns};
 * {@code columns-cache-mb}, 1024). Caches are keyed by a date's files, so a commit of a new day keeps every other day
 * cached. Each table's current snapshot is checked every {@code refresh-seconds} (10); a new one rebuilds type-ahead
 * from the newest day's ids and loads that day's columns in the background. Delete files are applied by every read.
 *
 * <p>Settings: {@code catalog} ({@code hadoop}|{@code rest}), {@code root} ({@code ./data/iceberg}), {@code domain},
 * {@code uri}, {@code warehouse}, {@code credential}, {@code token}, {@code namespace}, {@code kinds} (default: every
 * table found), {@code mode.<kind>}, {@code table.<kind>} (the table a kind is read from, default the kind: {@code trade_calypso} for kind
 * {@code trade}), {@code lookback-days} (10), {@code max-load-rows} (200000), {@code reverse-index}
 * (true), {@code cache-mb} (512), {@code source-name} ({@code iceberg}); object storage as Drishti Lake says.
 *
 * <p>Vector columns ({@code layout.<kind>.vectors}, a {@code list<double>} such as a trade's P&amp;L vector) are read in bulk by
 * {@link #vectors} and put back into a fetched document in place of their markers ; {@link #documents} reads
 * a date in one pass. Id maps are written to disk and memory-mapped, and documents read are kept in a disk cache, both across restarts
 * ({@code id-map-disk.enabled}, {@code doc-disk-cache.enabled}, default true: {@link IcebergDiskCaches}). Delta is Drishti's default
 * lake format; this connector serves the same kinds when a deployment chooses Iceberg by configuration.
 */
public final class IcebergSourcePlugin implements SourcePlugin {

    private record SnapKey(String kind, long snapshotId) {}

    /** A business date's files of a kind: the key of everything read from them. */
    private record DayKey(String kind, LocalDate date, String stamp) {}

    /** A whole day of a small table, for reverse lookups without promoted columns: its ids and who refers to what. */
    private record Part(Set<String> ids, Map<String, Set<String>> refs) {}

    private final Map<String, TableReader> tables = new ConcurrentHashMap<>();
    private final Map<String, String> modes = new ConcurrentHashMap<>();
    private final Map<String, Long> current = new ConcurrentHashMap<>();
    private final Map<String, List<String>> promoted = new ConcurrentHashMap<>();
    /** Per kind, its vector columns ({@code layout.<kind>.vectors}: list&lt;double&gt; columns such as a P&amp;L vector). */
    private final Map<String, List<String>> vectorCols = new ConcurrentHashMap<>();
    /** Id maps and documents on disk, kept across restarts ({@code id-map-disk.enabled}, {@code doc-disk-cache.enabled}). */
    private IcebergDiskCaches disk;
    /** The warehouse is in memory ({@code mem://}): nothing of it is written to a disk by this connector (docs/architecture/DATA_ARCHITECTURE.md section 8). */
    private volatile boolean memoryOnly;
    /** Set when a data-load signal found a new snapshot: the next refresh rebuilds type-ahead. */
    private volatile boolean reindexDue;
    private final HitIndex index = new HitIndex();
    /** Which kinds are held in the search index: the rule every lake connector shares ({@link com.ash.drishtiplatform.framework.common.support.SearchScope}). */
    private volatile boolean reindexed;
    private volatile com.ash.drishtiplatform.framework.common.support.SearchScope scope = new com.ash.drishtiplatform.framework.common.support.SearchScope(Map.of());
    private volatile DatedHitIndex dated = new DatedHitIndex(Map.of(), null);   // past days (index.days > 1), set at start
    private final Map<String, Long> datedSnapshots = new java.util.concurrent.ConcurrentHashMap<>();
    // loads run on virtual threads and callers of the same key wait on its future without holding a lock
    private final ExecutorService loaders = Executors.newVirtualThreadPerTaskExecutor();
    private final ReentrantLock refreshing = new ReentrantLock();
    private AsyncCache<SnapKey, TableSnapshot> layouts;
    private AsyncCache<DayKey, IdMap> idMaps;
    private AsyncCache<DayKey, ColumnSet> columnSets;
    private AsyncCache<DayKey, Part> parts;
    private Cache<String, String> docs;
    private com.ash.drishtiplatform.framework.common.support.ReadSlots docReads;   // bounded queue; a read whose caller has gone leaves it (QA3A-01)
    private LakeReader lake;
    private SourceContext context;
    private String sourceName;
    private int lookbackDays;
    private int maxLoadRows;
    private boolean reverseIndex;
    /** True when no {@code kinds} are configured: every table in the domain is served, including new ones. */
    private boolean discover;
    private volatile Instant lastUpdate;
    /** The kinds whose ids the last reindex could not list (the reads' own problems are the lake reader's). */
    private final LakeReads.Listings listings = new LakeReads.Listings();
    private volatile java.util.concurrent.ScheduledFuture<?> refreshTask;

    @Override
    public PluginManifest manifest() {
        return new PluginManifest(sourceName == null ? "iceberg" : sourceName, "1.0", tables.keySet(), new SourceCapabilities(false, true, true, true));
    }

    /** A table's snapshots answer {@code knownAt}. */
    @Override
    public boolean timeTravel() {
        return true;
    }

    @Override
    public void start(SourceContext given) throws IOException {
        SourceContext ctx = given;
        // catalog: s3tables (a table bucket's ARN) and relocate pairs are settings of the lake's address: Drishti Lake expands and checks them
        if ("s3tables".equalsIgnoreCase(ctx.setting("catalog", "")) && ctx.setting("table-bucket-arn", "").isBlank()) {
            throw new com.ash.drishtiplatform.api.PluginNotConfigured("iceberg with catalog: s3tables needs settings.table-bucket-arn "
                    + "(arn:aws:s3tables:<region>:<account>:bucket/<name>)");
        }
        if (ctx.setting("root", "").isBlank() && ctx.setting("uri", "").isBlank() && ctx.setting("table-bucket-arn", "").isBlank()) {
            // installed but not configured (the plugin running as itself): idle, rather than DOWN on a lake nobody named
            throw new com.ash.drishtiplatform.api.PluginNotConfigured("iceberg needs settings.root (a folder or s3a://…) or settings.uri (a REST catalog)");
        }
        this.context = ctx;
        this.sourceName = ctx.setting("source-name", "iceberg");
        com.ash.drishtiplatform.framework.common.support.IdMapFolder.ttl(sourceName, ctx.setting("id-map-disk.ttl", ""));   // a TTL under 24h fails the start, before anything opens
        com.ash.drishtiplatform.framework.common.support.IdMapFolder.idleRelease(sourceName, ctx.setting("id-map-disk.idle-release", "30m"));   // under 5m fails the start too
        this.lookbackDays = Integer.parseInt(ctx.setting("lookback-days", "10"));
        this.maxLoadRows = Integer.parseInt(ctx.setting("max-load-rows", "200000"));
        this.reverseIndex = Boolean.parseBoolean(ctx.setting("reverse-index", "true"));
        this.lake = LakeReads.open("iceberg", ctx.settings());
        String root = ctx.setting("root", "").replaceAll("/+$", "");
        com.ash.drishtiplatform.lake.LakeRuntime runtime = com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime();
        this.memoryOnly = runtime.memoryOnly(root) || runtime.memoryOnly(ctx.setting("warehouse", ""));
        this.dated = new DatedHitIndex(memoryOnly ? null : sourceName, memoryOnly ? null : DatedHitIndex.defaultRoot(), ctx.settings(), this::dayHits, (k, d) -> {
            Long v = datedSnapshots.get(k);
            return v == null ? null : "s" + v;
        });
        this.layouts = Caffeine.newBuilder().executor(loaders).maximumSize(Long.parseLong(ctx.setting("layout-cache", "64"))).buildAsync();
        this.idMaps = Caffeine.newBuilder().executor(loaders).maximumWeight(mb(ctx, "id-map-mb", "1024"))
                .weigher((DayKey k, IdMap v) -> (int) Math.min(Integer.MAX_VALUE, v.bytes()))
                .removalListener((DayKey k, IdMap v, com.github.benmanes.caffeine.cache.RemovalCause c) -> {
                    if (v instanceof MappedIdMap mm) {
                        mm.close();                                    // unmapped once its readers are done (2.9.7)
                    }
                }).buildAsync();
        this.columnSets = Caffeine.newBuilder().executor(loaders).maximumWeight(mb(ctx, "columns-cache-mb", "1024"))
                .weigher((DayKey k, ColumnSet v) -> (int) Math.min(Integer.MAX_VALUE, weight(v))).buildAsync();
        this.parts = Caffeine.newBuilder().executor(loaders).maximumWeight(mb(ctx, "cache-mb", "512"))
                .weigher((DayKey k, Part v) -> (int) Math.min(Integer.MAX_VALUE,
                        64L + 56L * v.ids().size() + v.refs().values().stream().mapToLong(s -> 64L + 40L * s.size()).sum()))
                .buildAsync();
        this.docs = Caffeine.newBuilder().maximumWeight(mb(ctx, "doc-cache-mb", "256"))
                .weigher((String k, String v) -> 2 * (k.length() + v.length()) + 64).build();
        this.docReads = new com.ash.drishtiplatform.framework.common.support.ReadSlots("document reads of " + ctx.setting("source-name", "iceberg"),
                Integer.parseInt(ctx.setting("max-concurrent-reads", "16")), Integer.parseInt(ctx.setting("max-queued-reads", "4096")));
        this.scope = new com.ash.drishtiplatform.framework.common.support.SearchScope(ctx.settings());
        ctx.settings().forEach((k, v) -> {
            if (k.startsWith("layout.") && k.endsWith(".columns")) {
                promoted.put(k.substring(7, k.length() - 8), Arrays.stream(v.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList());
            } else if (k.startsWith("layout.") && k.endsWith(".vectors")) {
                vectorCols.put(k.substring(7, k.length() - 8), Arrays.stream(v.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList());
            }
        });
        this.disk = new IcebergDiskCaches(sourceName, ctx, memoryOnly);
        if (disk.idMapFolder() != null) {
            disk.idMapFolder().latestDates(this::latestDates);
            disk.idMapFolder().schedule(ctx.scheduler(), loaders);
        }
        String kinds = ctx.setting("kinds", "");
        this.discover = kinds.isBlank();
        for (String kind : kinds.split(",")) {
            if (!kind.isBlank()) {
                add(kind.trim());
            }
        }
        refresh();
        long every = Long.parseLong(ctx.setting("refresh-seconds", "10"));
        // the scheduler's tasks must be short: the refresh (metadata reads, an id map) runs on a virtual thread
        refreshTask = ctx.scheduler().scheduleWithFixedDelay(() -> loaders.execute(this::refresh), every, every, TimeUnit.SECONDS);
    }

    private static long mb(SourceContext ctx, String key, String fallback) {
        return Long.parseLong(ctx.setting(key, fallback)) * 1024 * 1024;
    }

    private void add(String kind) {
        modes.put(kind, context.setting("mode." + kind, "snapshot"));
        tables.putIfAbsent(kind, lake.table(kind));
    }

    /**
     * Checks every table's current snapshot (and, with no {@code kinds} configured, looks for new tables). When one
     * changed: type-ahead is rebuilt from the newest days' ids and the newest day's columns are loaded in the background.
     */
    void refresh() {
        if (!refreshing.tryLock()) {
            return;                                            // the previous refresh is still running
        }
        try {
            if (discover) {
                try {
                    lake.newTables(tables.keySet()).forEach(this::add);   // shows in /api/v1/sources and Admin → Health
                } catch (IOException | RuntimeException e) {
                    // the lake is unreachable for now: health says so, and the next refresh tries again
                }
            }
            boolean changed = false;
            lake.refresh();                                    // each table's current snapshot is read again at its next snapshot()
            for (Map.Entry<String, TableReader> e : tables.entrySet()) {
                try {
                    Optional<Long> id = currentSnapshot(e.getValue());
                    if (id.isPresent() && !id.get().equals(current.get(e.getKey()))) {
                        current.put(e.getKey(), id.get());
                        changed = true;
                        Instant committed = layout(e.getKey(), null).map(TableSnapshot::committed).orElse(Instant.EPOCH);
                        Instant before = lastUpdate;
                        if (before == null || committed.isAfter(before)) {
                            lastUpdate = committed;
                        }
                    }
                } catch (RuntimeException ex) {
                    // unreachable or being rewritten: the last snapshot keeps serving, health reports reachability
                }
            }
            if (changed || reindexDue || !reindexed) {
                reindexDue = false;
                reindexed = true;
                reindex();
            }
        } finally {
            refreshing.unlock();
        }
    }

    /** Type-ahead from ids alone: the newest day's (snapshot kinds) or every day's (effective kinds, which are small). */
    private void reindex() {
        for (String kind : tables.keySet()) {
            try {
                layout(kind, null).ifPresent(l -> {
                    if (l.dates().isEmpty()) {
                        index.removeKind(kind);
                        return;
                    }
                    boolean indexed = scope.indexed(kind);
                    if (indexed) {
                        String subtitle = kind + " \u00b7 " + sourceName;
                        Collection<DayFiles> days = effective(kind) ? days(l, l.dates()) : days(l, List.of(l.dates().last()));
                        Set<String> seen = new LinkedHashSet<>();
                        List<String> newest = new ArrayList<>();
                        for (DayFiles d : days) {
                            for (String id : idMap(kind, l, d).ids()) {
                                if (seen.add(id)) {
                                    newest.add(id);
                                }
                            }
                        }
                        index.replaceKind(kind, subtitle, newest.toArray(String[]::new), null);
                        if (!effective(kind) && dated.enabled()) {
                            dated.putDay(kind, l.dates().last(), dayHits(kind, l.dates().last()));
                            dated.plan(kind, l.dates());
                            Long was = datedSnapshots.put(kind, l.version());
                            if (was != null && was != l.version()) {
                                dated.restatedAll(kind);        // a new snapshot: a past day may have been restated
                            }
                        }
                    } else {
                        index.removeKind(kind);
                    }
                    Map<String, String> cols = promotedColumns(kind, l);
                    if (!cols.isEmpty() && !effective(kind)) {   // the newest day's columns, ready before the first search
                        loaders.execute(() -> {
                            try {
                                columnSet(kind, l, l.day(l.dates().last()).orElseThrow(), cols);
                            } catch (RuntimeException e) {
                                // the first search loads them instead
                            }
                        });
                    }
                });
            } catch (RuntimeException e) {
                // a table being rewritten is indexed next time (its older ids stay)
            }
        }
        index.retainKinds(tables.keySet());
    }

    private boolean effective(String kind) {
        return "effective".equals(modes.get(kind));
    }

    private static long weight(ColumnSet c) {
        long w = 64L + 48L * c.size();
        for (String id : c.ids()) {
            w += id.length();
        }
        return w + 8L * c.size() * (c.numbers().size() + c.texts().size());   // texts share their values (books, desks)
    }

    /** The table's snapshot (the current one, or as known at {@code knownAt}) planned by business date. */
    private Optional<TableSnapshot> layout(String kind, Instant knownAt) {
        TableReader t = tables.get(kind);
        if (t == null) {
            return Optional.empty();
        }
        Optional<Long> snapshot;
        if (knownAt == null) {
            Long id = current.get(kind);
            snapshot = id != null ? Optional.of(id) : currentSnapshot(t);
        } else {
            snapshot = read(t, com.ash.drishtiplatform.lake.spi.AsOf.time(knownAt)).map(TableSnapshot::version);
        }
        return snapshot.map(id -> load(kind, layouts, new SnapKey(kind, id), k -> read(t, com.ash.drishtiplatform.lake.spi.AsOf.version(id)).orElseThrow(
                () -> new IllegalStateException("snapshot " + id + " of " + kind + " is gone"))));
    }

    /** The table's current snapshot id, if it has one. */
    private static Optional<Long> currentSnapshot(TableReader t) {
        return read(t, com.ash.drishtiplatform.lake.spi.AsOf.LATEST).map(TableSnapshot::version);
    }

    private static Optional<TableSnapshot> read(TableReader t, com.ash.drishtiplatform.lake.spi.AsOf asOf) {
        try {
            return t.snapshot(asOf);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        } catch (com.ash.drishtiplatform.lake.LakeException e) {
            throw com.ash.drishtiplatform.framework.lakehost.LakeReads.unreadable(e);     // LK-1006: the words, no stack trace
        }
    }

    /** The files of each of the dates (those the snapshot holds). */
    private static List<DayFiles> days(TableSnapshot l, Collection<LocalDate> dates) {
        List<DayFiles> out = new ArrayList<>();
        for (LocalDate d : dates) {
            l.day(d).ifPresent(out::add);
        }
        return out;
    }

    private static <T> T io(IoRead<T> r) {
        try {
            return r.run();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @FunctionalInterface
    private interface IoRead<T> {
        T run() throws IOException;
    }

    /** The day's id map: from the heap, else mapped from disk (written by this run or an earlier one), else read from the id column. */
    private IdMap idMap(String kind, TableSnapshot l, DayFiles d) {
        DayKey key = new DayKey(kind, d.date(), d.stamp());
        IdMap m = load(kind, idMaps, key, k -> disk.idMap(kind, d, () -> io(() -> l.ids(d.date()))));
        if (m instanceof MappedIdMap mm && mm.closed()) {               // its file was pruned or trimmed meanwhile: mapped or read again
            idMaps.synchronous().asMap().remove(key, m);
            m = load(kind, idMaps, key, k -> disk.idMap(kind, d, () -> io(() -> l.ids(d.date()))));
        }
        return m;
    }

    /** The index of the file holding {@code id} on day {@code d}, or -1; a map released meanwhile (replaced, dropped) is asked again. */
    private int fileOf(String kind, TableSnapshot l, DayFiles d, String id) {
        for (int tries = 0;; tries++) {
            try {
                return idMap(kind, l, d).file(id);
            } catch (com.ash.drishtiplatform.framework.common.support.MappedIdFile.Closed e) {
                if (tries >= 3) {
                    throw e;
                }
            }
        }
    }

    /** Each table's latest and previous dates (the id-map TTL never drops them); throws when a table cannot be read now. */
    private java.util.Set<LocalDate> latestDates() {
        java.util.Set<LocalDate> out = new java.util.HashSet<>();
        for (String kind : tables.keySet()) {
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
    private Map<String, String> promotedColumns(String kind, TableSnapshot l) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String path : promoted.getOrDefault(kind, List.of())) {
            String column = path.replace(".", "__");              // a promoted path's column (Drishti Lake's layout rule)
            if (l.columns().indexOf(column) >= 0) {
                out.put(path, column);
            }
        }
        return out;
    }

    /** Every promoted column of one date, read once and kept (by memory), shared by searches and aggregates. */
    private ColumnSet columnSet(String kind, TableSnapshot l, DayFiles d, Map<String, String> cols) {
        return load(kind, columnSets, new DayKey(kind, d.date(), d.stamp()), k -> {
            Map<String, ColumnType> types = l.columns().types();
            List<ColumnAsk> asks = new ArrayList<>();
            cols.forEach((path, column) -> asks.add(new ColumnAsk(path, column, numeric(types.get(column)) && !com.ash.drishtiplatform.framework.common.support.IdText.isIdField(path))));
            ColumnBlock b = io(() -> l.columns(d.date(), asks));
            return new ColumnSet(b.ids(), b.numbers(), b.texts(), LocalDate.MIN.equals(d.date()) ? null : d.date());
        });
    }

    /** A column read as numbers: Iceberg's double, float, long and int columns (as the table layer read them before). */
    private static boolean numeric(ColumnType t) {
        return t == ColumnType.DOUBLE || t == ColumnType.LONG || t == ColumnType.INT;
    }

    private Part part(String kind, TableSnapshot l, DayFiles d) {
        return load(kind, parts, new DayKey(kind, d.date(), d.stamp()), k -> {
            Map<String, Set<String>> refs = new HashMap<>();
            Set<String> ids = new HashSet<>();
            io(() -> {
                l.documents(d.date(), (id, json) -> {
                    ids.add(id);
                    ReferenceScanner.referencedIds(json).forEach(r -> refs.computeIfAbsent(r, x -> new HashSet<>()).add(id));
                });
                return null;
            });
            return new Part(ids, refs);
        });
    }

    /**
     * A load that fails without Caffeine's own WARN and stack trace, which a table moved after it was written gave at every refresh
     * (QA2-22): the failure reaches its caller as before; Drishti Lake's reader records it for Health and logs one short line when it is
     * new or changes.
     */
    private <K, V> V load(String kind, AsyncCache<K, V> cache, K key, java.util.function.Function<K, V> fn) {
        CompletableFuture<V> f = cache.get(key, (k, executor) -> {
            CompletableFuture<V> out = new CompletableFuture<>();
            executor.execute(() -> {
                try {
                    out.complete(fn.apply(k));
                } catch (Throwable e) {
                    out.completeExceptionally(new QuietFailure(e));   // Caffeine logs every failed load but a cancellation
                }
            });
            return out;
        });
        V v;
        try {
            v = f.join();
        } catch (RuntimeException e) {
            QuietFailure q = QuietFailure.in(e);
            if (q == null) {
                throw e;
            }
            if (q.getCause() instanceof Error err) {
                throw err;
            }
            throw LakeReads.failure(kind, "log", q.getCause());
        }
        return v;
    }

    /** A failed load, carried as a cancellation so the cache drops it without logging it (its cause is what the caller gets). */
    static final class QuietFailure extends java.util.concurrent.CancellationException {
        QuietFailure(Throwable cause) {
            super(cause.toString());
            initCause(cause);
        }

        /**
         * The quiet failure {@code e} is or carries. {@code join()} throws it as it is on JDK 21, but newer JDKs (25) throw a new
         * {@code CancellationException("join")} with it as the cause: catching the type alone missed every failed load there, so a
         * moved table was never recorded (Health UP) and each read answered a generic 502 with a stack trace (QA4-01).
         */
        static QuietFailure in(Throwable e) {
            for (Throwable c = e; c != null; c = c.getCause() == c ? null : c.getCause()) {
                if (c instanceof QuietFailure q) {
                    return q;
                }
                if (!(c instanceof java.util.concurrent.CancellationException || c instanceof CompletionException)) {
                    return null;          // only the future's own wrappers are looked through
                }
            }
            return null;
        }
    }

    /** Waits for a load, rethrowing what it threw (not wrapped). */
    private static <T> T join(CompletableFuture<T> f) {
        try {
            return f.join();
        } catch (CompletionException e) {
            if (e.getCause() instanceof RuntimeException re) {
                throw re;
            }
            if (e.getCause() instanceof Error err) {
                throw err;
            }
            throw e;
        }
    }

    /** The days to look in for {@code date}, newest first: one for a snapshot kind, every earlier one for an effective kind. */
    private List<DayFiles> candidates(String kind, TableSnapshot l, LocalDate date) {
        var head = date == null ? l.dates().descendingSet() : l.dates().headSet(date, true).descendingSet();
        List<DayFiles> out = new ArrayList<>();
        for (DayFiles d : days(l, head)) {
            if (!effective(kind) && date != null && d.date().isBefore(date.minusDays(lookbackDays))) {
                break;
            }
            out.add(d);
            if (!effective(kind)) {
                break;   // a snapshot table: the newest day on or before the date holds everything
            }
        }
        return out;
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref) throws IOException {
        return fetch(ref, AsOf.LATEST);
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) throws IOException {
        Optional<TableSnapshot> l = layout(ref.kind(), asOf.knownAt());
        if (l.isEmpty()) {
            return Optional.empty();
        }
        for (DayFiles d : candidates(ref.kind(), l.get(), asOf.businessDate())) {
            // the id map names the file holding the entity; only that file's matching row group is read
            int file = fileOf(ref.kind(), l.get(), d, ref.id());
            if (file < 0) {
                continue;
            }
            String key = ref.kind() + "\u001f" + d.stamp() + "\u001f" + d.date() + "\u001f" + ref.id();
            String json = docs.getIfPresent(key);
            if (json == null) {
                json = disk.doc(key);                          // second tier: read before, on disk (also by an earlier run)
                if (json != null) {
                    docs.put(key, json);
                }
            }
            if (json == null) {
                docReads.acquire();
                try {
                    json = io(() -> l.get().document(d.date(), file, ref.id())).orElse(null);
                    if (json != null && json.contains("\"$vector\"")) {
                        json = withVectors(ref, l.get(), d, file, json);   // kept with its vectors: a hit reads no data file
                    }
                } finally {
                    docReads.release();
                }
                if (json != null) {
                    disk.putDoc(key, json);                    // the disk first, so a document in the heap is on disk too
                    docs.put(key, json);
                }
            }
            if (json != null) {
                DataNode doc = context.parseJson(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)));
                long generation = l.get().sequence();
                return Optional.of(new EntityDocument(ref, doc, new Provenance(sourceName, generation, Instant.now(), false,
                        LocalDate.MIN.equals(d.date()) ? null : d.date())));
            }
        }
        return Optional.empty();
    }

    /**
     * History queries (DATA_ARCHITECTURE.md › History queries: an entity over time, section 10): the days of the snapshot's layout from..to whose id map holds the entity, so the
     * per-day read touches only those days' row groups. The id maps are the ones single reads use. (The planned scan of the design, pruning
     * by the manifests' id bounds without an id map, is not built yet.)
     */
    @Override
    public Optional<java.util.NavigableSet<LocalDate>> days(EntityRef ref, LocalDate from, LocalDate to) {
        java.util.TreeSet<LocalDate> out = new java.util.TreeSet<>();
        if (!tables.containsKey(ref.kind())) {
            return Optional.of(out);
        }
        Optional<TableSnapshot> l = layout(ref.kind(), null);
        if (l.isEmpty()) {
            return Optional.of(out);
        }
        for (DayFiles d : days(l.get(), l.get().dates().subSet(from, true, to, true))) {
            if (!LocalDate.MIN.equals(d.date()) && fileOf(ref.kind(), l.get(), d, ref.id()) >= 0) {
                out.add(d.date());
            }
        }
        return Optional.of(out);
    }

    @Override
    public List<EntityRef> reverse(EntityRef target, String kind) {
        return reverse(target, kind, AsOf.LATEST);
    }

    /**
     * Entities of {@code kind} (every kind when null) referring to {@code target} on the date: from the promoted text
     * columns when the table has them (no document is read), else from the documents of days of at most
     * {@code max-load-rows} rows. An effective kind is judged by each entity's latest row on or before the date.
     */
    @Override
    public List<EntityRef> reverse(EntityRef target, String kind, AsOf asOf) {
        if (!reverseIndex) {
            return List.of();
        }
        List<EntityRef> out = new ArrayList<>();
        for (String k : kind == null ? tables.keySet() : Set.of(kind)) {
            if (!tables.containsKey(k)) {
                continue;
            }
            layout(k, asOf.knownAt()).ifPresent(l -> {
                Map<String, String> cols = promotedColumns(k, l);
                Set<String> seen = new HashSet<>();
                Set<String> found = new TreeSet<>();
                for (DayFiles d : candidates(k, l, asOf.businessDate())) {
                    if (!cols.isEmpty()) {
                        ColumnSet c = columnSet(k, l, d, cols);
                        for (int i = 0; i < c.size(); i++) {
                            if (!seen.add(c.ids()[i])) {
                                continue;                       // a newer row of this entity was already judged
                            }
                            for (String[] values : c.texts().values()) {
                                if (target.id().equals(values[i])) {
                                    found.add(c.ids()[i]);
                                    break;
                                }
                            }
                        }
                    } else if (d.rows() <= maxLoadRows) {
                        Part p = part(k, l, d);
                        Set<String> referring = p.refs().getOrDefault(target.id(), Set.of());
                        for (String id : p.ids()) {
                            if (seen.add(id) && referring.contains(id)) {
                                found.add(id);
                            }
                        }
                    }
                }
                found.forEach(id -> out.add(EntityRef.of(k, id)));
            });
        }
        return out;
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit) {
        return index.search(kind, text, limit);
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit, AsOf asOf) {
        if (dated.enabled()) {
            var hits = dated.search(kind, text, limit, asOf == null ? null : asOf.businessDate());
            if (hits.isPresent()) {
                return hits.get();
            }
        }
        return index.search(kind, text, limit);
    }

    /** A day's ids from the id column alone, for the multi-day type-ahead. */
    private List<EntityHit> dayHits(String kind, java.time.LocalDate day) {
        List<EntityHit> out = new ArrayList<>();
        Optional<TableSnapshot> l = layout(kind, null);
        if (scope.indexed(kind) && l.isPresent() && l.get().dates().contains(day)) {
            String subtitle = kind + " · " + sourceName;
            for (String id : idMap(kind, l.get(), l.get().day(day).orElseThrow()).ids()) {
                out.add(new EntityHit(EntityRef.of(kind, id), id, subtitle));
            }
        }
        return out;
    }

    @Override
    public Instant lastUpdate() {
        return lastUpdate;
    }

    /** A document whose vector columns were kept out of it ({@code {"$vector": "PNL"}} markers) with the vectors put back. */
    private String withVectors(EntityRef ref, TableSnapshot l, DayFiles d, int file, String json) {
        List<String> cols = vectorCols.getOrDefault(ref.kind(), List.of()).stream().filter(c -> l.columns().indexOf(c) >= 0).toList();
        if (cols.isEmpty()) {
            return json;
        }
        Map<String, double[]> vecs = io(() -> l.vectorsOf(d.date(), file, Set.of(ref.id()), cols)).getOrDefault(ref.id(), Map.of());
        return vecs.isEmpty() ? json : com.ash.drishtiplatform.lake.read.Documents.withVectors(json, vecs);
    }

    /**
     * The date's documents in one pass over its files (derived pages): a snapshot table only, whose newest day on or before the date
     * holds every entity; an effective table (an entity's latest row across dates) is read entity by entity. As the Delta connector, a
     * document comes as stored (a vector column's marker stays).
     */
    @Override
    public boolean documents(String kind, AsOf asOf, java.util.function.Consumer<EntityDocument> sink) {
        if (!tables.containsKey(kind) || effective(kind)) {
            return false;
        }
        Optional<TableSnapshot> l = layout(kind, asOf.knownAt());
        if (l.isEmpty()) {
            return true;                                       // no such table yet: it holds nothing
        }
        List<DayFiles> days = candidates(kind, l.get(), asOf.businessDate());
        if (days.isEmpty()) {
            return true;
        }
        DayFiles d = days.get(0);
        long generation = l.get().sequence();
        LocalDate date = LocalDate.MIN.equals(d.date()) ? null : d.date();
        try {
            l.get().documents(d.date(), (id, json) -> {
                try {
                    sink.accept(new EntityDocument(EntityRef.of(kind, id), context.parseJson(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))),
                            new Provenance(sourceName, generation, Instant.now(), false, date)));
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
        } catch (IOException | RuntimeException e) {
            throw LakeReads.failure(kind, d.date().toString(), e);
        }
        return true;
    }

    /** A connector's {@code where} pushed down (docs/guides/DATA_LAKE_GUIDE.md, "Several source systems"): what it read and left out. */
    private final com.ash.drishtiplatform.framework.lakehost.WherePushdown pushdown = new com.ash.drishtiplatform.framework.lakehost.WherePushdown();

    /** The pushed-down reads' counts since start: {@code filesRead}, {@code filesSkipped}, {@code rowsReturned}. */
    public Map<String, Long> pushdownStats() {
        return pushdown.stats();
    }

    /**
     * The day's documents of the files that may hold the rows {@code where} accepts, as the Delta connector; the whole day when nothing can be
     * left out. The connector tests every document it is given.
     */
    @Override
    public boolean documents(String kind, AsOf asOf, List<com.ash.drishtiplatform.api.ScanRequest.Filter> where, java.util.function.Consumer<EntityDocument> sink) {
        if (where == null || where.isEmpty() || !tables.containsKey(kind) || effective(kind)) {
            return documents(kind, asOf, sink);
        }
        Optional<TableSnapshot> l = layout(kind, asOf.knownAt());
        List<DayFiles> days = l.isEmpty() ? List.of() : candidates(kind, l.get(), asOf.businessDate());
        com.ash.drishtiplatform.framework.lakehost.WherePushdown.Plan plan = days.isEmpty() ? null
                : com.ash.drishtiplatform.framework.lakehost.WherePushdown.plan(l.get(), days.get(0), where, promotedColumns(kind, l.get()));
        if (plan == null) {
            return documents(kind, asOf, sink);
        }
        DayFiles d = days.get(0);
        long generation = l.get().sequence();
        LocalDate date = LocalDate.MIN.equals(d.date()) ? null : d.date();
        try {
            boolean read = pushdown.documents(l.get(), plan, "doc" /* the layout's document column */, (id, json) -> {
                try {
                    sink.accept(new EntityDocument(EntityRef.of(kind, id), context.parseJson(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8))),
                            new Provenance(sourceName, generation, Instant.now(), false, date)));
                } catch (IOException e) {
                    throw new java.io.UncheckedIOException(e);
                }
            });
            return read || documents(kind, asOf, sink);
        } catch (IOException | RuntimeException e) {
            throw LakeReads.failure(kind, d.date().toString(), e);
        }
    }

    @Override
    public Set<String> vectorColumns(String kind) {
        List<String> v = vectorCols.get(kind);
        if (v == null || effective(kind)) {
            return Set.of();
        }
        try {
            return layout(kind, null).map(l -> {
                Set<String> have = new java.util.LinkedHashSet<>();
                v.stream().filter(c -> l.columns().indexOf(c) >= 0).forEach(have::add);
                return have;
            }).orElse(Set.of());
        } catch (RuntimeException e) {
            return Set.of();
        }
    }

    /**
     * Every entity's vector {@code column} on the date with the text columns {@code texts} (each one the table keeps as a promoted
     * column), streamed file by file (VAR_GUIDE.md section 29.3). False, having given nothing, when the column is not a vector column
     * of the kind or a text column is not kept (as the Delta connector); true when the date was read (possibly nothing).
     */
    @Override
    public boolean vectors(String kind, String column, List<String> texts, AsOf asOf, com.ash.drishtiplatform.api.VectorSink sink) {
        return vectors(kind, column, texts, asOf, null, sink);
    }

    /**
     * The date's vectors for the keys of {@code range} (a VaR shard, DATA_ARCHITECTURE.md#13-var-sharding-how-it-is-built): a data file whose manifest bounds of the first key
     * column (and its null count) show none of them is not read; the reader checks every row.
     */
    @Override
    public boolean vectors(String kind, String column, List<String> texts, AsOf asOf, com.ash.drishtiplatform.api.KeyRange range,
            com.ash.drishtiplatform.api.VectorSink sink) {
        if (!vectorColumns(kind).contains(column)) {
            return false;
        }
        Optional<TableSnapshot> l = layout(kind, asOf.knownAt());
        if (l.isEmpty()) {
            return true;
        }
        Map<String, String> cols = promotedColumns(kind, l.get());
        List<String> physical = new ArrayList<>();
        for (String t : texts) {
            String c = cols.get(t);
            if (c == null) {
                return false;                                   // a text column the table does not keep: not answerable as columns
            }
            physical.add(c);
        }
        List<DayFiles> days = candidates(kind, l.get(), asOf.businessDate());
        if (days.isEmpty()) {
            return true;
        }
        DayFiles day = days.get(0);
        String keyColumn = range == null || range.columns().isEmpty() ? null : cols.get(range.columns().get(0));
        java.util.function.Predicate<DataFile> keep = keyColumn == null ? f -> true : f -> {
            com.ash.drishtiplatform.lake.read.Bounds b = f.bounds().get(keyColumn);      // the manifest's bounds, by the column's logical name
            return b == null || range.mayHold(b.min(), b.max(), b.nulls() == null || b.nulls() != 0);
        };
        VectorRequest request = VectorRequest.of(day.date(), column, physical).keep(keep);
        if (sink instanceof com.ash.drishtiplatform.framework.common.support.VectorReads.Parallel p) {   // the reader allowed several decoders (VectorReads.parallel)
            request = request.parallel(p.options().threads(), p.options().bufferBytes());
        }
        try {
            l.get().vectors(request, sink::row);
        } catch (IOException | RuntimeException e) {
            throw LakeReads.failure(kind, day.date().toString(), e);
        }
        return true;
    }

    /** What the table holds, newest business date first: each date's ids from its id map (no document is read). */
    @Override
    public Map<LocalDate, Long> inventory(String kind, int maxDates) {
        if (!tables.containsKey(kind)) {
            return Map.of();
        }
        Map<LocalDate, Long> out = new LinkedHashMap<>();
        layout(kind, null).ifPresent(l -> {
            for (DayFiles d : days(l, l.dates().descendingSet())) {
                if (out.size() >= maxDates) {
                    break;
                }
                out.put(d.date(), (long) idMap(kind, l, d).size());
            }
        });
        return out;
    }

    /**
     * The table's {@code table-uuid} from its metadata ({@code iceberg:<uuid>}), else its location: the same on every server reading this
     * table (Drishti*net's replicas), and the same after the table is copied elsewhere and read through {@code relocate}.
     */
    @Override
    public Optional<String> tableIdentity(String kind) {
        TableReader t = tables.get(kind);
        if (t == null) {
            return Optional.empty();
        }
        try {
            com.ash.drishtiplatform.lake.read.TableIdentity u = t.identity();
            if ("iceberg".equals(u.kind()) && u.id() != null && !u.id().isBlank()) {
                return Optional.of("iceberg:" + u.id());
            }
            String where = u.location() == null ? "" : u.location().replaceAll("/+$", "");
            boolean remote = where.matches("^[a-zA-Z][a-zA-Z0-9+.-]*://.*") && !where.startsWith("file:");
            return Optional.of("location:" + (remote ? "" : host() + ":") + where);
        } catch (IOException | RuntimeException e) {
            return Optional.empty();                           // unreachable now: it cannot say
        }
    }

    private static String host() {
        try {
            return java.net.InetAddress.getLocalHost().getHostName();
        } catch (IOException e) {
            return "localhost";
        }
    }

    /** No table for the kind, or a table with no snapshot yet: nothing of it is here (Drishti*net leaves this source out of the digest). */
    @Override
    public boolean holdsNone(String kind) {
        if (!tables.containsKey(kind)) {
            return true;
        }
        try {
            return layout(kind, null).isEmpty();
        } catch (RuntimeException e) {
            return false;                                      // cannot be read now: it may hold some
        }
    }

    /**
     * A data-load signal: each table's current snapshot is read again now (metadata only), so the next read sees the load; type-ahead is
     * rebuilt in the background when one changed. No cached data is dropped (each day's caches are keyed by its files).
     */
    @Override
    public void refreshVersions() {
        boolean changed = false;
        lake.refresh();
        for (Map.Entry<String, TableReader> e : tables.entrySet()) {
            try {
                Optional<Long> id = currentSnapshot(e.getValue());
                if (id.isPresent() && !id.get().equals(current.put(e.getKey(), id.get()))) {
                    changed = true;
                }
            } catch (RuntimeException ex) {
                // unreachable now: the scheduled refresh tries again
            }
        }
        if (changed) {
            reindexDue = true;
            loaders.execute(this::refresh);
        }
    }

    /**
     * BI's column scan from the promoted columns ({@link com.ash.drishtiplatform.framework.common.support.ColumnScans}), as the Delta connector's: a table of a union
     * whose source systems are stored part in Delta, part in Iceberg ({@code lake demo-all --store calypso=iceberg}) is read as columns,
     * never document by document.
     */
    @Override
    public Optional<com.ash.drishtiplatform.api.ArrowScan> scan(com.ash.drishtiplatform.api.ScanRequest request) {
        return com.ash.drishtiplatform.framework.common.support.ColumnScans.over(this, request);
    }

    /** The table's snapshot id and commit time: what the BI store and the history cache key their answers by. */
    @Override
    public Optional<String> dataVersion(String kind) {
        try {
            return safeLayout(kind).map(l -> l.version() + "@" + l.committed().toEpochMilli());
        } catch (RuntimeException e) {
            return Optional.empty();                           // unreadable now: the caller keeps what it has
        }
    }

    /** One business date's files (their fingerprint, which survives commits of other dates), or {@code none}. */
    @Override
    public Optional<String> dataVersion(String kind, LocalDate date) {
        if (date == null) {
            return dataVersion(kind);
        }
        try {
            return safeLayout(kind).map(l -> l.day(date).map(DayFiles::stamp).orElse("none"));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /**
     * The date's rows from the current snapshot's manifests: the sum of the {@code record_count} of its data files (docs/architecture/ARCHITECTURE.md §28
     * section 4.1). The plan is the cached one the reads use; no data file is read. A date without files holds 0 rows. With delete files the
     * count is an upper bound (the deleted rows are still counted), which an estimate may be.
     */
    @Override
    public Optional<com.ash.drishtiplatform.api.RowEstimate> rowEstimate(String kind, LocalDate date) {
        if (date == null) {
            return Optional.empty();
        }
        return safeLayout(kind).map(l -> new com.ash.drishtiplatform.api.RowEstimate(l.day(date).map(DayFiles::rows).orElse(0L),
                com.ash.drishtiplatform.api.RowEstimate.ICEBERG_MANIFESTS));
    }

    /**
     * The date's Parquet data files and the promoted columns, for the pivot engine's direct lake route (docs/architecture/ARCHITECTURE.md section 26
     * section 6.2): only a snapshot table on a local disk whose date has no delete files (a reader of the bare files would see deleted
     * rows). No data file is read: the plan is the cached one.
     */
    @Override
    public Optional<com.ash.drishtiplatform.api.LakeFiles> lakeFiles(String kind, com.ash.drishtiplatform.api.AsOf asOf) {
        if (effective(kind) || asOf.knownAt() != null) {
            return Optional.empty();
        }
        Optional<TableSnapshot> l = safeLayout(kind);
        if (l.isEmpty() || l.get().dates().isEmpty()) {
            return Optional.empty();
        }
        LocalDate date = asOf.businessDate() == null ? l.get().dates().last() : l.get().dates().floor(asOf.businessDate());
        DayFiles day = date == null ? null : l.get().day(date).orElse(null);
        if (day == null || day.deletes() || day.files().isEmpty()) {
            return Optional.empty();
        }
        List<String> files = new ArrayList<>();
        long bytes = 0;
        for (DataFile f : day.files()) {
            if (f.format() != com.ash.drishtiplatform.lake.read.FileFormat.PARQUET) {
                return Optional.empty();
            }
            Optional<java.nio.file.Path> local = f.local();
            if (local.isEmpty()) {
                return Optional.empty();                       // an object store: the connector reads it
            }
            files.add(local.get().toString());
            bytes += f.size();
        }
        Map<String, String> columns = new java.util.LinkedHashMap<>();
        for (String path : promoted.getOrDefault(kind, List.of())) {
            String c = path.replace(".", "__");
            if (l.get().columns().indexOf(c) >= 0) {
                columns.put(path, c);
            }
        }
        return Optional.of(new com.ash.drishtiplatform.api.LakeFiles("iceberg", files, columns, l.get().idColumn(), date == LocalDate.MIN ? null : date,
                bytes, day.rows()));
    }

    /** The newest business date of the kind's table, from its current snapshot's plan (cached; no data read). */
    @Override
    public Optional<LocalDate> latestDate(String kind) {
        return safeLayout(kind).filter(l -> !l.dates().isEmpty()).map(l -> l.dates().last());
    }

    @Override
    public Optional<LocalDate> earliestDate(String kind) {
        return safeLayout(kind).filter(l -> !l.dates().isEmpty()).map(l -> l.dates().first());
    }

    @Override
    public Optional<java.util.NavigableSet<LocalDate>> heldDates(String kind) {
        return safeLayout(kind).map(l -> java.util.Collections.unmodifiableNavigableSet(new TreeSet<>(l.dates())));
    }

    private Optional<TableSnapshot> safeLayout(String kind) {
        if (!tables.containsKey(kind)) {
            return Optional.empty();
        }
        try {
            return layout(kind, null);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    @Override
    public Set<String> columnar(String kind) {
        if (!promoted.containsKey(kind) || effective(kind)) {
            return Set.of();                                   // effective tables need each entity's latest row: documents
        }
        try {
            return layout(kind, null).map(l -> promotedColumns(kind, l).keySet()).orElse(Set.of());
        } catch (RuntimeException e) {
            return Set.of();
        }
    }

    @Override
    public Optional<ColumnSet> columns(String kind, Collection<String> paths, AsOf asOf) {
        if (effective(kind)) {
            return Optional.empty();
        }
        Optional<TableSnapshot> l = layout(kind, asOf.knownAt());
        if (l.isEmpty()) {
            return Optional.empty();
        }
        Map<String, String> cols = promotedColumns(kind, l.get());
        if (!cols.keySet().containsAll(paths)) {
            return Optional.empty();
        }
        List<DayFiles> days = candidates(kind, l.get(), asOf.businessDate());
        if (days.isEmpty()) {
            return Optional.empty();                           // a date this table does not hold: another source may
        }
        ColumnSet all = columnSet(kind, l.get(), days.get(0), cols);
        Map<String, double[]> nums = new LinkedHashMap<>();
        Map<String, String[]> texts = new LinkedHashMap<>();
        for (String p : paths) {
            if (all.numbers().containsKey(p)) {
                nums.put(p, all.numbers().get(p));
            } else {
                texts.put(p, all.texts().get(p));
            }
        }
        return Optional.of(new ColumnSet(all.ids(), nums, texts, all.businessDate()));
    }

    /** The columns of the rows {@code where} may accept, as the Delta connector; the whole day from its cache when nothing can be left out. */
    @Override
    public Optional<ColumnSet> columns(String kind, Collection<String> paths, AsOf asOf, List<com.ash.drishtiplatform.api.ScanRequest.Filter> where) {
        if (where == null || where.isEmpty() || effective(kind)) {
            return columns(kind, paths, asOf);
        }
        Optional<TableSnapshot> l = layout(kind, asOf.knownAt());
        if (l.isEmpty()) {
            return columns(kind, paths, asOf);
        }
        Map<String, String> cols = promotedColumns(kind, l.get());
        List<DayFiles> days = cols.keySet().containsAll(paths) ? candidates(kind, l.get(), asOf.businessDate()) : List.of();
        com.ash.drishtiplatform.framework.lakehost.WherePushdown.Plan plan = days.isEmpty() ? null
                : com.ash.drishtiplatform.framework.lakehost.WherePushdown.plan(l.get(), days.get(0), where, cols);
        if (plan == null) {
            return columns(kind, paths, asOf);
        }
        Map<String, ColumnType> types = l.get().columns().types();
        Map<String, String> asks = new LinkedHashMap<>();
        Set<String> numbers = new HashSet<>();
        for (String p : paths) {
            asks.put(p, cols.get(p));
            if (numeric(types.get(cols.get(p))) && !com.ash.drishtiplatform.framework.common.support.IdText.isIdField(p)) {
                numbers.add(p);                                // as the whole day's read asks it
            }
        }
        try {
            ColumnSet some = pushdown.columns(l.get(), plan, asks, numbers);
            return some == null ? columns(kind, paths, asOf) : Optional.of(some);
        } catch (IOException | RuntimeException e) {
            throw LakeReads.failure(kind, days.get(0).date().toString(), e);
        }
    }

    @Override
    public java.util.Optional<com.ash.drishtiplatform.api.TypeAheadIndex> typeAheadIndex() {
        return dated.enabled() ? java.util.Optional.of(dated) : java.util.Optional.empty();
    }

    @Override
    public Map<String, Object> cacheStats() {
        long deletes = 0;
        for (String kind : tables.keySet()) {
            try {
                deletes += layout(kind, null).map(l -> days(l, l.dates()).stream().filter(DayFiles::deletes).count()).orElse(0L);
            } catch (RuntimeException e) {
                // not readable now
            }
        }
        Map<String, Object> m = new java.util.LinkedHashMap<>(Map.of("tables", tables.size(), "snapshots", layouts.synchronous().estimatedSize(), "idMaps", idMaps.synchronous().estimatedSize(),
                "columnSets", columnSets.synchronous().estimatedSize(), "documents", docs.estimatedSize(),
                "partitions", parts.synchronous().estimatedSize(), "daysWithDeletes", deletes, "ids", index.size()));
        m.putAll(disk.stats());
        m.put("searchIndexEntries", index.size());
        m.put("searchIndexBytes", index.heapBytes());
        m.put("wherePushdown", pushdown.stats());
        if (dated.enabled()) {
            m.putAll(dated.health());
        }
        return m;
    }

    /** Forgets the cached documents only (a read then opens its row group again: what the speed table measures). */
    void purgeDocs() {
        docs.invalidateAll();
    }

    @Override
    public void purgeCaches() {
        layouts.synchronous().invalidateAll();
        idMaps.synchronous().invalidateAll();
        columnSets.synchronous().invalidateAll();
        parts.synchronous().invalidateAll();
        docs.invalidateAll();
        disk.purge();
        lake.purge();                                   // the lake reader's per-file caches (footers, manifests, delete files)
    }

    /** One date's id maps, column sets and day parts go, in memory and its id-map files on disk (2.9.7); documents by their key. */
    @Override
    public boolean purgeDate(LocalDate date) {
        idMaps.synchronous().asMap().keySet().removeIf(k -> date.equals(k.date()));
        columnSets.synchronous().asMap().keySet().removeIf(k -> date.equals(k.date()));
        parts.synchronous().asMap().keySet().removeIf(k -> date.equals(k.date()));
        docs.asMap().keySet().removeIf(k -> k.contains(date.toString()));
        disk.purgeDate(date);
        return true;
    }

    /** A table that cannot be read lists none of its entities: searches and the connector's Test say why (QA4-01). */
    @Override
    public Optional<String> listingProblem(String kind) {
        if (problem(kind).isEmpty()) {
            return listings.listing(kind);
        }
        return Optional.of("the table " + kind + " cannot be read now; Admin → Health says why");
    }

    /** Why the kind's table cannot be read now (Health's words), or empty. */
    Optional<String> problem(String kind) {
        return lake.problems().all().stream().filter(p -> p.table().equals(kind)).reduce((a, b) -> b).map(com.ash.drishtiplatform.lake.read.ReadProblem::reason);
    }

    @Override
    public void close() {
        if (refreshTask != null) {
            refreshTask.cancel(false);
        }
        loaders.shutdownNow();               // loads in flight are abandoned; their callers get an error, not a hang
        if (disk != null) {
            try {
                loaders.awaitTermination(5, TimeUnit.SECONDS);   // a read still inside the disk cache leaves it before it closes
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            disk.close();
        }
        if (lake == null) {
            return;                          // the start failed before the lake was opened (a relocate it cannot read: QA4-05)
        }
        lake.close();
    }

    @Override
    public boolean memoryOnly() {
        return memoryOnly;
    }

    @Override
    public com.ash.drishtiplatform.api.engine.Health health() {
        Instant now = Instant.now();
        LakeHealth h = lake.health(now);
        if (!h.reachable()) {
            return com.ash.drishtiplatform.api.engine.Health.down(now, "cannot reach " + h.describe());
        }
        if (tables.isEmpty()) {
            return com.ash.drishtiplatform.api.engine.Health.down(now, "no Iceberg tables under " + h.describe());
        }
        // a pack declared a layout the table does not have: it works, but searches over it read documents
        List<String> notLaidOut = new ArrayList<>();
        promoted.forEach((kind, paths) -> {
            try {
                layout(kind, null).ifPresent(l -> {
                    int have = promotedColumns(kind, l).size();
                    if (have < paths.size()) {
                        notLaidOut.add(kind + " (" + have + " of " + paths.size() + " columns)");
                    }
                });
            } catch (RuntimeException e) {
                // reported by reads
            }
        });
        if (!listings.isEmpty(lake.problems())) {
            return com.ash.drishtiplatform.api.engine.Health.degraded(now, "cannot read " + listings.summary(lake.problems(), 5));
        }
        List<String> notes = new ArrayList<>();
        if (!notLaidOut.isEmpty()) {
            notes.add("not laid out as the pack declares: " + String.join(", ", notLaidOut) + "; searches read documents");
        }
        if (dated.enabled()) {
            notes.add(dated.summary());
        }
        notes.addAll(h.notes());
        return new com.ash.drishtiplatform.api.engine.Health(com.ash.drishtiplatform.api.engine.Health.State.UP, notes, now);
    }
}
