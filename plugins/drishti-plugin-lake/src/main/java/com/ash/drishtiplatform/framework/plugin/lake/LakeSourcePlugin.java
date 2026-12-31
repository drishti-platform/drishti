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

import com.ash.drishtiplatform.framework.plugin.lake.LakeCaches.Shared;
import com.ash.drishtiplatform.framework.lakehost.LakeReads;
import com.ash.drishtiplatform.lake.read.IdMap;
import com.ash.drishtiplatform.lake.read.LakeReader;
import com.ash.drishtiplatform.lake.read.TableReader;
import com.ash.drishtiplatform.lake.read.TableSnapshot;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.pluginkit.DatedHitIndex;
import com.ash.drishtiplatform.api.pluginkit.HitIndex;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SqlTarget;
import com.ash.drishtiplatform.lake.read.SqlRelation;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.github.benmanes.caffeine.cache.AsyncCache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Serves entities from Delta Lake tables, one table per kind, partitioned by business date:
 * {@code <root>/<domain>/<kind>/} with {@code business_date=yyyy-MM-dd/} partitions of {@code (id, doc)} rows.
 *
 * <p>A read for a business date takes the entity from the latest partition on or before that date: within
 * {@code lookback-days} for {@code snapshot} tables (a full copy every business date, the default), or without
 * limit for {@code effective} tables (a row only when the entity changes, e.g. reference data). {@code knownAt}
 * reads the table as it was at that instant (Delta time travel), before later corrections.
 *
 * <p>Settings: {@code root} (from the lake file, {@code lake: <name>}; a connector naming neither is refused; or {@code lake: <name>}, resolved through its lake file), {@code domain} (a sub-folder, e.g. {@code finance}),
 * {@code kinds} (comma list; default: every table found), {@code mode.<kind>} ({@code snapshot}|{@code effective}),
 * {@code lookback-days} (10), {@code id-column} ({@code id}), {@code doc-column} ({@code doc}), {@code date-column}
 * ({@code business_date}), {@code refresh-seconds} (10: how often a table's latest version is checked), {@code may-be-empty} (false: a store over what a feed loads is healthy while its folder is not there), {@code warm-dates}
 * (3: after start, in the background, each table's newest dates have their id maps and a first document read, so the
 * first read of a recent past date is not the slow one; 0 turns it off),
 * {@code cache-mb} (512: whole partitions of small tables kept in memory, by size), {@code source-name} ({@code delta}),
 * read through Drishti Lake's read API ({@code com.ash.drishtiplatform.lake.read}: Delta Kernel without Hadoop, the same on Windows).
 *
 * <p>Large tables (millions of entities a day) are read without loading a day: a date's ids come from the id column
 * alone (an id map, {@code id-map-mb}, 1024), one entity from the one file and row group that hold it
 * ({@code doc-cache-mb}, 256, keeps recent documents), and searches and aggregates from the columns a pack's
 * {@code layout.<kind>.columns} promotes beside the document ({@code columns-cache-mb}, 1024). Reverse lookups use the
 * promoted columns; without them a day is loaded only when it has at most {@code max-load-rows} (200000) rows. At most
 * {@code max-concurrent-reads} (16) single-entity reads run at once (each decodes one row group of documents), and at most
 * {@code max-queued-reads} (4096) wait for one: more are refused at once, and a read whose caller stopped waiting leaves the queue.
 */
public class LakeSourcePlugin implements SourcePlugin, com.ash.drishtiplatform.framework.common.support.HotDeclares {
    final LakeTables lakeTables = new LakeTables(this);
    final LakeCaches lakeCaches = new LakeCaches(this);
    final LakeIdMaps lakeIdMaps = new LakeIdMaps(this);
    final LakeDocs lakeDocs = new LakeDocs(this);
    final LakeSearch lakeSearch = new LakeSearch(this);
    final LakeBulk lakeBulk = new LakeBulk(this);
    final LakeHot lakeHot = new LakeHot(this);
    final LakeHandover lakeHandover = new LakeHandover(this);
    final LakeStatus lakeStatus = new LakeStatus(this);


    /**
     * A partition of one table version. The version's commit time is part of the key: a table removed and written again (lake demo, a
     * rebuild) starts its versions at 0 again, so the number alone would serve the old table's ids, documents and columns.
     */
    static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(LakeSourcePlugin.class);
    /** A table date with at least this many ids says it was loaded at INFO; smaller ones at DEBUG. */
    static final int ANNOUNCE_IDS = 10_000;

    /** A table date of one connector ({@code owner}): connectors may share the caches (see {@link Shared}), and kinds repeat across them. */
    record PartKey(String owner, String kind, LocalDate date, String dayStamp, String schema) {
    }

    /** One partition in memory: documents by id, and a reverse index (referenced id to referring ids). */
    record Part(Map<String, String> docs, Map<String, Set<String>> refs) {}

    // concurrent: a reindex adds tables that appeared in the lake while reads go on
    final Map<String, TableReader> tables = new java.util.concurrent.ConcurrentHashMap<>();
    final Map<String, String> modes = new java.util.concurrent.ConcurrentHashMap<>();
    /** True when no {@code kinds} are configured: every table in the domain is served, including new ones. */
    boolean discover;
    final HitIndex index = new HitIndex();
    volatile DatedHitIndex dated = new DatedHitIndex(Map.of(), null);   // past days (index.days > 1), set at start
    // Async caches: a load (the Delta log, a Parquet partition) runs on a virtual thread, and callers wanting the same
    // key wait on its future without holding any lock. A synchronous Caffeine load would run inside the map's
    // compute and pin the carrier thread for the whole read. One read still serves every caller of a key.
    final java.util.concurrent.ExecutorService loaders = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor();
    AsyncCache<String, TableSnapshot> latest;
    AsyncCache<String, TableSnapshot> travelled;
    AsyncCache<PartKey, Part> parts;
    /** This connector in the shared caches' keys. */
    final String owner = "c" + OWNERS.incrementAndGet();
    static final java.util.concurrent.atomic.AtomicLong OWNERS = new java.util.concurrent.atomic.AtomicLong();

    /** Id maps opened from a file an earlier read (or run) wrote, for the cache report ({@code idMapsMappedFromDisk}). */
    final java.util.concurrent.atomic.AtomicLong mappedFromDisk = new java.util.concurrent.atomic.AtomicLong();
    AsyncCache<PartKey, IdMap> idMaps;
    AsyncCache<PartKey, com.ash.drishtiplatform.api.ColumnSet> columnSets;
    com.github.benmanes.caffeine.cache.Cache<String, String> docs;
    /** Where id maps are kept on disk (id-map-disk.enabled), or null: they are then built in the heap at every start. */
    java.nio.file.Path idMapDir;
    /** The id-map folder's cap, TTL and drops ({@code id-map-disk.max-gb} 5, {@code id-map-disk.ttl} off: {@link com.ash.drishtiplatform.framework.common.support.IdMapFolder}). */
    com.ash.drishtiplatform.framework.common.support.IdMapFolder idMapFolder;
    /** The lake is in memory ({@code mem://}): nothing of it is written to a disk by this connector. */
    volatile boolean memoryOnly;
    /** Documents read before, on disk (doc-disk-cache.enabled), or null. */
    volatile com.ash.drishtiplatform.framework.diskcache.DiskCache diskDocs;
    volatile java.util.concurrent.ScheduledFuture<?> diskDocsRetry;
    /** The periodic reindex: cancelled at close, so a stopped connector reads nothing and logs nothing (QA2-23). */
    volatile java.util.concurrent.ScheduledFuture<?> reindexTask;
    /** The start's background warm-up of recent dates: its end, and whether a purge told it to stop. */
    volatile java.util.concurrent.CountDownLatch warmDone;
    volatile boolean warmStopped;
    /** Seconds between attempts to open a document cache found locked (tests shorten it). */
    static long diskRetrySeconds = 30;
    /** Kind to the document paths its pack promotes to columns ({@code layout.<kind>.columns}). */
    final Map<String, List<String>> promoted = new java.util.concurrent.ConcurrentHashMap<>();
    /**
     * Kind to the promoted columns the type-ahead also matches ({@code layout.<kind>.type-ahead: NAME,LEI}): their values join the
     * hit's subtitle, so a name finds its id ({@code Ford} finds {@code F}), not only an id prefix.
     */
    final Map<String, List<String>> typeAhead = new java.util.concurrent.ConcurrentHashMap<>();
    /** Which kinds are held in the search index: the rule every lake connector shares. */
    volatile com.ash.drishtiplatform.framework.common.support.SearchScope scope = new com.ash.drishtiplatform.framework.common.support.SearchScope(Map.of());
    /**
     * Kind to its vector columns ({@code layout.<kind>.vectors: PNL}): {@code list<double>} columns kept out of the document (which holds
     * a marker {@code {"$vector": "PNL"}} instead), read in bulk by {@link #vectors} and put back into a document {@link #fetch} returns.
     */
    final Map<String, List<String>> vectorCols = new java.util.concurrent.ConcurrentHashMap<>();
    final VectorBatches vectorBatches = new VectorBatches();
    int maxLoadRows;
    /**
     * Single-entity reads decode a row group each: bounded, so a burst of them cannot exhaust memory; at most {@code max-queued-reads}
     * wait, and a read whose caller has stopped waiting leaves the queue (QA3A-01).
     */
    com.ash.drishtiplatform.framework.common.support.ReadSlots docReads;
    /** Single reads of background work (the start-up warm-up): apart from {@link #docReads}, so a page never waits behind them. */
    com.ash.drishtiplatform.framework.common.support.ReadSlots warmReads = new com.ash.drishtiplatform.framework.common.support.ReadSlots("warm-up reads", 2, 64);
    SourceContext context;
    String sourceName;
    int lookbackDays;
    LakeReader lake;
    String lakeName = "";
    String domain = "";
    /** The lake root as given (empty: none). */
    String root = "";
    /** A store over what a feed loads: until it has loaded, its folder is not there, which is no fault ({@link LakeStatus#nothingLoadedYet}). */
    boolean mayBeEmpty;
    /** The kinds whose ids the last reindex could not list: searches say so (the reads' own problems are the lake reader's). */
    final LakeReads.Listings listings = new LakeReads.Listings();

    /**
     * The store this connector reads (delta, iceberg, postgres, aerospike, ...): the connector's {@code format} setting at start, else the
     * one {@link #of(String)} gave. Everything else is the same code, so there is one way to read a lake.
     */
    String format;

    /** The plugin the service loader and the kernel's aliases start: its store comes from the {@code format} setting. */
    public LakeSourcePlugin() {
    }

    /** A plugin of one store, for callers that build it themselves (tests, benches): the store as the {@code format} setting would say. */
    public static LakeSourcePlugin of(String format) {
        LakeSourcePlugin p = new LakeSourcePlugin();
        p.format = format;
        return p;
    }

    final SqlTarget sql = new LakeSqlTarget(this);

    /** The store the connector reads; the unstarted prototype of the service loader has none. */
    protected final String format() {
        return format;
    }

    @Override
    public PluginManifest manifest() {
        return new PluginManifest(sourceName == null ? (format == null ? "lake" : format) : sourceName, "1.0", tables.keySet(), new SourceCapabilities(false, true, true, true));
    }

    /** What the row counts of a date came from: an Iceberg table's manifests, else the files' own statistics (Delta, and the stores read as Delta). */
    /** The store's name in the files a pivot engine reads directly ({@code delta}, {@code iceberg}). */
    String lakeFilesFormat() {
        return format;
    }

    String estimateSource() {
        return "iceberg".equals(format) ? com.ash.drishtiplatform.api.RowEstimate.ICEBERG_MANIFESTS : com.ash.drishtiplatform.api.RowEstimate.DELTA_STATS;
    }

    @Override
    public boolean timeTravel() {
        return true;
    }

    @Override
    public void start(SourceContext ctx) throws IOException {
        this.context = ctx;
        String given = ctx.setting("format", "");
        if (!given.isBlank()) {
            this.format = given.strip();
        }
        if (format == null) {
            throw new com.ash.drishtiplatform.api.PluginNotConfigured("connector " + ctx.setting("source-name", "lake")
                    + " names no store format: give it lake: <name> (the lake file says the format), or format: delta|iceberg|postgres|aerospike");
        }
        // the lake's name is "lake" in the connector file and "lake-name" once ConnectorLake has expanded it (the database: block's hosts and namespace are then its own)
        if (format.equals("aerospike") && ctx.setting("lake", "").isBlank() && ctx.setting("lake-name", "").isBlank() && !(ctx.setting("hosts", "").isBlank() && ctx.setting("namespace", "").isBlank())) {
            throw new IllegalArgumentException("plugin: aerospike reads an Aerospike lake: give the connector lake: <name>, and put hosts and namespace in the lake file's "
                    + "database: block (config/lakes.examples/aerospike/aerospike.yaml); hosts and namespace in the connector file are no longer read");
        }
        this.sourceName = ctx.setting("source-name", format());
        com.ash.drishtiplatform.framework.common.support.IdMapFolder.ttl(sourceName, ctx.setting("id-map-disk.ttl", ""));   // a TTL under 24h fails the start, before anything opens
        com.ash.drishtiplatform.framework.common.support.IdMapFolder.idleRelease(sourceName, ctx.setting("id-map-disk.idle-release", "30m"));   // under 5m fails the start too
        this.lookbackDays = Integer.parseInt(ctx.setting("lookback-days", "10"));
        // local disk, object storage or memory, read through Drishti Lake: the rest of the connector does not know which
        this.root = ctx.setting("root", "");                   // from the lake file (ConnectorLake): nothing here guesses a folder
        this.mayBeEmpty = Boolean.parseBoolean(ctx.setting("may-be-empty", "false"));
        LakeStores.requireAddress(format, sourceName, ctx);
        this.lakeName = ctx.setting("lake-name", "");
        this.domain = ctx.setting("domain", "");
        // a lake in memory (mem://, docs/architecture/DATA_ARCHITECTURE.md section 8): memory-only by contract, so nothing of it may reach a disk here either:
        // no id-map files, no document cache on disk, no index segments on disk (the memory caches still apply)
        this.memoryOnly = java.util.Arrays.stream(LakeStores.memorySettings(format))
                .anyMatch(k -> com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime().memoryOnly(ctx.setting(k, "").replaceAll("/+$", "")));
        this.lake = LakeReads.open(format(), ctx.settings());
        this.discover = ctx.setting("kinds", "").isBlank();
        for (String kind : lakeTables.kinds(ctx.setting("kinds", ""))) {
            lakeTables.add(kind);
        }
        long refresh = Long.parseLong(ctx.setting("refresh-seconds", "10"));
        this.latest = Caffeine.newBuilder().executor(loaders).expireAfterWrite(Duration.ofSeconds(refresh)).buildAsync();
        this.travelled = Caffeine.newBuilder().executor(loaders).maximumSize(256).buildAsync();
        // bounded by memory, not by count: a partition weighs about its documents' text (two bytes a character)
        Map<String, String> set = ctx.settings();
        this.parts = !set.containsKey("cache-mb") ? Shared.PARTS
                : Caffeine.newBuilder().executor(loaders).maximumWeight(Long.parseLong(set.get("cache-mb")) * 1024 * 1024)
                        .weigher((PartKey k, Part v) -> LakeCaches.partWeight(v)).buildAsync();
        this.idMaps = !set.containsKey("id-map-mb") ? Shared.ID_MAPS
                : Caffeine.newBuilder().executor(loaders).maximumWeight(Long.parseLong(set.get("id-map-mb")) * 1024 * 1024)
                        .weigher((PartKey k, IdMap v) -> (int) Math.min(Integer.MAX_VALUE, v.bytes()))
                        .removalListener((PartKey k, IdMap v, com.github.benmanes.caffeine.cache.RemovalCause c) -> LakeIdMaps.unmap(v)).buildAsync();
        this.columnSets = !set.containsKey("columns-cache-mb") ? Shared.COLUMNS
                : Caffeine.newBuilder().executor(loaders).maximumWeight(Long.parseLong(set.get("columns-cache-mb")) * 1024 * 1024)
                        .weigher((PartKey k, com.ash.drishtiplatform.api.ColumnSet v) -> (int) Math.min(Integer.MAX_VALUE, LakeCaches.weight(v))).buildAsync();
        idMapFolder = memoryOnly ? null : com.ash.drishtiplatform.framework.common.support.IdMapFolder.of(sourceName, ctx);
        if (idMapFolder != null) {
            // each table date's id map written once per table version, then memory-mapped: no heap per id, kept across restarts; the folder
            // capped (never a map in use) and, with id-map-disk.ttl, maps unused that long dropped (never the latest dates nor an open one)
            idMapDir = idMapFolder.dir();
            LakeIdMaps.sweepVersions(idMapDir);                                // what an earlier release left (a folder per table version), half-written files, over the cap
            LakeIdMaps.sweepDays(idMapDir);                                    // per date only the newest map stays
            idMapFolder.trim(null);
            idMapFolder.latestDates(lakeTables::latestDates);
            idMapFolder.schedule(ctx.scheduler(), loaders);
        }
        if (!memoryOnly && Boolean.parseBoolean(ctx.setting("doc-disk-cache.enabled", "true"))) {
            // documents already read, on disk under <data dir>/cache/<connector>/docs (one RocksDB per connector: no shared files or
            // compactions between connectors): keyed by the table version they were read from (never stale), capped by size, a time
            // limit and a daily clearing, compacted hourly, kept across restarts. It is a cache: when it cannot open, reads go on without it
            // A server restarted while the previous process is still stopping finds the cache locked: it retries every 30 s for
            // 10 minutes (reads go on without it meanwhile) rather than run without the cache until its next restart
            String failed = lakeCaches.openDiskDocs(ctx);
            if (failed != null) {
                org.slf4j.LoggerFactory.getLogger(LakeSourcePlugin.class).warn("{}: documents are not cached on disk ({}): reads go on without it{}", sourceName,
                        failed, ctx.scheduler() == null ? "" : "; trying again every 30 s for 10 minutes");
                if (ctx.scheduler() != null) {
                    long until = System.nanoTime() + TimeUnit.MINUTES.toNanos(10);
                    diskDocsRetry = ctx.scheduler().scheduleWithFixedDelay(() -> {
                        String again = lakeCaches.openDiskDocs(ctx);
                        if (again == null) {
                            org.slf4j.LoggerFactory.getLogger(LakeSourcePlugin.class).info("{}: documents are cached on disk again", sourceName);
                        } else if (System.nanoTime() < until) {
                            return;
                        } else {
                            org.slf4j.LoggerFactory.getLogger(LakeSourcePlugin.class).warn("{}: documents are not cached on disk until the next start ({})", sourceName, again);
                        }
                        diskDocsRetry.cancel(false);
                    }, diskRetrySeconds, diskRetrySeconds, TimeUnit.SECONDS);
                }
            }
        }
        this.docs = !set.containsKey("doc-cache-mb") ? Shared.DOCS : Caffeine.newBuilder().maximumWeight(Long.parseLong(set.get("doc-cache-mb")) * 1024 * 1024)
                .weigher((String k, String v) -> 2 * (k.length() + v.length()) + 64).build();
        this.maxLoadRows = Integer.parseInt(ctx.setting("max-load-rows", "200000"));
        this.docReads = new com.ash.drishtiplatform.framework.common.support.ReadSlots("document reads of " + ctx.setting("source-name", "lake"),
                Integer.parseInt(ctx.setting("max-concurrent-reads", "16")), Integer.parseInt(ctx.setting("max-queued-reads", "4096")));
        this.warmReads = new com.ash.drishtiplatform.framework.common.support.ReadSlots("warm-up reads of " + ctx.setting("source-name", "lake"), 2, 64);
        this.scope = new com.ash.drishtiplatform.framework.common.support.SearchScope(ctx.settings());
        ctx.settings().forEach((k, v) -> {
            if (k.startsWith("layout.") && k.endsWith(".columns")) {
                promoted.put(k.substring(7, k.length() - 8), java.util.Arrays.stream(v.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList());
            } else if (k.startsWith("layout.") && k.endsWith(".type-ahead")) {
                typeAhead.put(k.substring(7, k.length() - 11), java.util.Arrays.stream(v.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList());
            } else if (k.startsWith("layout.") && k.endsWith(".vectors")) {
                vectorCols.put(k.substring(7, k.length() - 8), java.util.Arrays.stream(v.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList());
            }
        });
        this.dated = new DatedHitIndex(memoryOnly ? null : sourceName, memoryOnly ? null : DatedHitIndex.defaultRoot(), ctx.settings(), lakeSearch::dayHits, (k, d) -> {
            String v = lakeTables.versions.get(k);
            return v == null ? null : "v" + v;
        });
        lakeTables.reindex();
        reindexTask = ctx.scheduler().scheduleWithFixedDelay(lakeTables::reindex, refresh * 6, refresh * 6, TimeUnit.SECONDS);
        int warm = Integer.parseInt(ctx.setting("warm-dates", "3"));
        if (warm > 0) {
            java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
            warmDone = done;
            loaders.execute(() -> {                                // in the background: start does not wait for it
                try {
                    lakeDocs.warmRecentDates(warm);
                } finally {
                    done.countDown();
                }
            });
        }
    }

    /** The newest commit time among the domain's tables (data loaded, appended or restated). */
    volatile java.time.Instant lastUpdate;

    @Override
    public void close() {
        if (reindexTask != null) {
            reindexTask.cancel(false);
        }
        loaders.shutdownNow();               // loads in flight are abandoned; their callers get an error, not a hang
        try {
            // a background read still inside the disk cache keeps its store open (and locked) after the close below, until it leaves:
            // a moment for it to leave, so a restart in the same folder finds the cache free and holding what was read
            loaders.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (diskDocsRetry != null) {
            diskDocsRetry.cancel(false);
        }
        if (idMapFolder != null) {
            idMapFolder.close();
        }
        if (diskDocs != null) {
            diskDocs.close();
        }
        if (lake != null) {
            lake.close();                    // the lake reader's S3 connections
        }
    }

    @Override
    public boolean memoryOnly() {
        return memoryOnly;
    }

    /** What the hot memory says is wrong now for this connector's own targets ({@link LakeHot#own}; none when the node has none or it is well). */
    List<String> hotProblems() {
        try {
            return context == null || memoryOnly ? List.of() : context.hot().map(h -> LakeHot.own(lakeHot.targets(), h.problems())).orElse(List.of());
        } catch (RuntimeException e) {
            return List.of();
        }
    }

    @Override
    public com.ash.drishtiplatform.api.engine.Health health() {
        return lakeStatus.health();
    }

    /**
     * Aggregate pushdown, a capability of the store: when the table's latest layout carries a SQL relation (the {@code postgres} store), a
     * {@code direct} table of the analytic engine is compiled to one SELECT that the database runs over the table version's live rows
     * (the segments the log lists, the newest copy of an id, text in byte order), not read row by row into the engine.
     */
    @Override
    public Optional<SqlTarget> sqlTarget() {
        for (String kind : manifest().kinds()) {
            if (pushdown(kind) != null) {
                return Optional.of(sql);
            }
        }
        return Optional.empty();
    }

    SqlRelation pushdown(String kind) {
        Optional<TableSnapshot> l = lakeTables.readableLayout(kind, null);
        return l.flatMap(TableSnapshot::sqlRelation).filter(r -> r.dialect().equals("postgresql")).orElse(null);
    }

    public static Map<String, com.github.benmanes.caffeine.cache.Cache<?, ?>> sharedCaches() {
        return LakeCaches.sharedCaches();
    }
    public static Map<String, Object> sharedBudget() {
        return LakeCaches.sharedBudget();
    }
    @Override
    public Optional<LocalDate> latestDate(String kind) {
        return lakeTables.latestDate(kind);
    }
    @Override
    public Optional<LocalDate> earliestDate(String kind) {
        return lakeTables.earliestDate(kind);
    }
    @Override
    public Optional<java.util.NavigableSet<LocalDate>> heldDates(String kind) {
        return lakeTables.heldDates(kind);
    }
    @Override
    public void declareHot(java.util.function.BiPredicate<String, String> wanted) {
        lakeHot.declare(wanted);
    }
    @Override
    public Map<LocalDate, Long> inventory(String kind, int maxDates) {
        return lakeTables.inventory(kind, maxDates);
    }
    static void pruneOtherVersions(java.nio.file.Path versionDir) {
        LakeIdMaps.pruneOtherVersions(versionDir);
    }
    static void pruneOtherVersions(java.nio.file.Path versionDir, com.ash.drishtiplatform.framework.common.support.IdMapFolder folder) {
        LakeIdMaps.pruneOtherVersions(versionDir, folder);
    }
    static void sweepIdMaps(java.nio.file.Path root, long maxBytes) {
        LakeIdMaps.sweepIdMaps(root, maxBytes);
    }
    @Override
    public Optional<EntityDocument> fetch(EntityRef ref) throws IOException {
        return lakeDocs.fetch(ref);
    }
    @Override
    public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) throws IOException {
        return lakeDocs.fetch(ref, asOf);
    }
    @Override
    public Optional<java.util.NavigableSet<LocalDate>> days(EntityRef ref, LocalDate from, LocalDate to) {
        return lakeDocs.days(ref, from, to);
    }
    @Override
    public boolean documents(String kind, AsOf asOf, java.util.function.Consumer<EntityDocument> sink) {
        return lakeDocs.documents(kind, asOf, sink);
    }
    public Map<String, Long> pushdownStats() {
        return lakeDocs.pushdownStats();
    }
    @Override
    public boolean documents(String kind, AsOf asOf, List<com.ash.drishtiplatform.api.ScanRequest.Filter> where, java.util.function.Consumer<EntityDocument> sink) {
        return lakeDocs.documents(kind, asOf, where, sink);
    }
    static java.time.Duration duration(String text) {
        return LakeDocs.duration(text);
    }
    @Override
    public List<EntityRef> reverse(EntityRef target, String kind) {
        return lakeSearch.reverse(target, kind);
    }
    @Override
    public List<EntityRef> reverse(EntityRef target, String kind, AsOf asOf) {
        return lakeSearch.reverse(target, kind, asOf);
    }
    @Override
    public List<EntityHit> search(String kind, String text, int limit) {
        return lakeSearch.search(kind, text, limit);
    }
    @Override
    public List<EntityHit> search(String kind, String text, int limit, AsOf asOf) {
        return lakeSearch.search(kind, text, limit, asOf);
    }
    @Override
    public Optional<String> dataVersion(String kind, LocalDate date) {
        return lakeTables.dataVersion(kind, date);
    }
    @Override
    public Optional<com.ash.drishtiplatform.api.RowEstimate> rowEstimate(String kind, LocalDate date) {
        return lakeBulk.rowEstimate(kind, date);
    }
    @Override
    public Optional<String> dataVersion(String kind) {
        return lakeTables.dataVersion(kind);
    }
    @Override
    public Optional<String> tableIdentity(String kind) {
        return lakeTables.tableIdentity(kind);
    }
    @Override
    public boolean holdsNone(String kind) {
        return lakeTables.holdsNone(kind);
    }
    @Override
    public java.time.Instant lastUpdate() {
        return lakeTables.lastUpdate();
    }
    void reindex() {
        lakeTables.reindex();
    }
    boolean reindexScheduled() {
        return lakeTables.reindexScheduled();
    }
    @Override
    public Optional<String> listingProblem(String kind) {
        return lakeTables.listingProblem(kind);
    }
    @Override
    public Optional<com.ash.drishtiplatform.api.ArrowScan> scan(com.ash.drishtiplatform.api.ScanRequest request) {
        return lakeBulk.scan(request);
    }
    @Override
    public Set<String> columnar(String kind) {
        return lakeBulk.columnar(kind);
    }
    /**
     * One date as views: mapped over the hot entry on a hot date (the lease closes with the answer), the default answer, from {@code columns} and
     * {@code vectors} of one snapshot of the table, otherwise.
     */
    @Override
    public Optional<com.ash.drishtiplatform.api.BulkRead> bulk(com.ash.drishtiplatform.api.BulkRequest request) throws Exception {
        Optional<com.ash.drishtiplatform.api.BulkRead> hot = lakeHot.bulk(request);
        return hot.isPresent() || request.mappedOnly() ? hot
                : lakeTables.fromOneSnapshot(request.kind(), request.asOf() == null ? null : request.asOf().knownAt(), () -> SourcePlugin.super.bulk(request));
    }
    @Override
    public Optional<com.ash.drishtiplatform.api.HotFile> hotFile(com.ash.drishtiplatform.api.BulkRequest request) {
        return lakeHot.mappedFile(request);
    }
    @Override
    public boolean hotReady(String kind, AsOf asOf) {
        return lakeHot.ready(kind, asOf);
    }
    @Override
    public Optional<com.ash.drishtiplatform.api.Handover> handover(com.ash.drishtiplatform.api.BulkRequest request, String caller) {
        return lakeHandover.handover(request, caller);
    }
    @Override
    public Set<String> vectorColumns(String kind) {
        return lakeBulk.vectorColumns(kind);
    }
    @Override
    public boolean vectors(String kind, String column, List<String> texts, AsOf asOf, com.ash.drishtiplatform.api.VectorSink sink) {
        return lakeBulk.vectors(kind, column, texts, asOf, sink);
    }
    @Override
    public boolean vectors(String kind, String column, List<String> texts, AsOf asOf, com.ash.drishtiplatform.api.KeyRange range, com.ash.drishtiplatform.api.VectorSink sink) {
        return lakeBulk.vectors(kind, column, texts, asOf, range, sink);
    }
    @Override
    public Optional<com.ash.drishtiplatform.api.LakeFiles> lakeFiles(String kind, AsOf asOf) {
        return lakeBulk.lakeFiles(kind, asOf);
    }
    @Override
    public Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, java.util.Collection<String> paths, AsOf asOf) {
        return lakeBulk.columns(kind, paths, asOf);
    }
    @Override
    public Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, java.util.Collection<String> paths, AsOf asOf, List<com.ash.drishtiplatform.api.ScanRequest.Filter> where) {
        return lakeBulk.columns(kind, paths, asOf, where);
    }
    @Override
    public java.util.Optional<com.ash.drishtiplatform.api.TypeAheadIndex> typeAheadIndex() {
        return lakeSearch.typeAheadIndex();
    }
    @Override
    public Map<String, Object> cacheStats() {
        return lakeCaches.cacheStats();
    }
    @Override
    public void purgeCaches() {
        lakeCaches.purgeCaches();
    }
    @Override
    public boolean purgeDate(LocalDate date) {
        return lakeCaches.purgeDate(date);
    }
    @Override
    public void refreshVersions() {
        lakeTables.refreshVersions();
    }

}
