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

import com.ash.drishtiplatform.lake.read.IdMap;
import com.ash.drishtiplatform.api.SourceContext;
import com.github.benmanes.caffeine.cache.AsyncCache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import com.ash.drishtiplatform.framework.plugin.lake.LakeSourcePlugin.PartKey;
import com.ash.drishtiplatform.framework.plugin.lake.LakeSourcePlugin.Part;

/** LakeCaches: a part of {@link LakeSourcePlugin}, moved out of it without change of behaviour (i12 S3). */
final class LakeCaches {
    final LakeSourcePlugin p;

    LakeCaches(LakeSourcePlugin p) {
        this.p = p;
    }


    /**
     * One memory budget for every Delta connector that sets no cache size of its own: their day loads, id maps, column sets and
     * documents share caches sized from the heap (5 %, 20 %, 20 % and 5 % of -Xmx: half the heap in all, however many connectors
     * run), instead of each connector holding up to its own 2.8 GB. A connector that sets cache-mb, id-map-mb, columns-cache-mb or
     * doc-cache-mb keeps a cache of its own of that size.
     */
    static final class Shared {
        static final long HEAP = com.ash.drishtiplatform.framework.common.support.KernelMemory.heapBytes();
        static final java.util.concurrent.ExecutorService LOADERS = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor();
        static final AsyncCache<PartKey, Part> PARTS = Caffeine.newBuilder().executor(LOADERS).maximumWeight(HEAP / 20)
                .weigher((PartKey k, Part v) -> partWeight(v)).buildAsync();
        static final AsyncCache<PartKey, IdMap> ID_MAPS = Caffeine.newBuilder().executor(LOADERS).maximumWeight(HEAP / 5)
                .weigher((PartKey k, IdMap v) -> (int) Math.min(Integer.MAX_VALUE, v.bytes()))
                .removalListener((PartKey k, IdMap v, com.github.benmanes.caffeine.cache.RemovalCause c) -> LakeIdMaps.unmap(v)).buildAsync();
        static final AsyncCache<PartKey, com.ash.drishtiplatform.api.ColumnSet> COLUMNS = Caffeine.newBuilder().executor(LOADERS).maximumWeight(HEAP / 5)
                .weigher((PartKey k, com.ash.drishtiplatform.api.ColumnSet v) -> (int) Math.min(Integer.MAX_VALUE, weight(v))).buildAsync();
        static final com.github.benmanes.caffeine.cache.Cache<String, String> DOCS = Caffeine.newBuilder().maximumWeight(HEAP / 20)
                .weigher((String k, String v) -> 2 * (k.length() + v.length()) + 64).build();
    }

    /**
     * The caches the Delta connectors share, by the memory pool each belongs to (2.9.7, D3): the server's one cache budget sets their
     * maxima ({@code connector.parts}, {@code connector.idmaps}, {@code connector.columns}, {@code connector.documents}).
     */
    public static Map<String, com.github.benmanes.caffeine.cache.Cache<?, ?>> sharedCaches() {
        Map<String, com.github.benmanes.caffeine.cache.Cache<?, ?>> m = new LinkedHashMap<>();
        m.put("connector.parts", Shared.PARTS.synchronous());
        m.put("connector.idmaps", Shared.ID_MAPS.synchronous());
        m.put("connector.columns", Shared.COLUMNS.synchronous());
        m.put("connector.documents", Shared.DOCS);
        return m;
    }

    /** The shared memory budget as it stands (Admin -> Caches): each shared cache's size and cap in MB, and the heap. */
    public static Map<String, Object> sharedBudget() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("heapMaxMB", Shared.HEAP / (1024 * 1024));
        out.put("heapUsedMB", (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024 * 1024));
        out.put("idMapsMB", mb(Shared.ID_MAPS.synchronous()) + " of " + Shared.HEAP / 5 / (1024 * 1024));
        out.put("columnsMB", mb(Shared.COLUMNS.synchronous()) + " of " + Shared.HEAP / 5 / (1024 * 1024));
        out.put("documentsMB", mb(Shared.DOCS) + " of " + Shared.HEAP / 20 / (1024 * 1024));
        out.put("dayLoadsMB", mb(Shared.PARTS.synchronous()) + " of " + Shared.HEAP / 20 / (1024 * 1024));
        return out;
    }

    static long mb(com.github.benmanes.caffeine.cache.Cache<?, ?> c) {
        return c.policy().eviction().map(e -> e.weightedSize().orElse(0L)).orElse(0L) / (1024 * 1024);
    }

    static int partWeight(Part v) {
        return (int) Math.min(Integer.MAX_VALUE, 64L + v.docs().values().stream().mapToLong(d -> 2L * d.length() + 64).sum() + 48L * v.refs().size());
    }

    static long weight(com.ash.drishtiplatform.api.ColumnSet c) {
        long w = 64L + 48L * c.size();
        for (String id : c.ids()) {
            w += 2L * id.length();
        }
        w += 8L * c.size() * c.numbers().size() + 8L * c.size() * c.texts().size();
        return w;
    }

    /** Opens the RocksDB document cache; null when it opened, else why it did not (it is a cache: reads go on without it). */
    String openDiskDocs(SourceContext ctx) {
        java.nio.file.Path dir = java.nio.file.Path.of(ctx.setting("doc-disk-cache.dir", com.ash.drishtiplatform.api.pluginkit.DataDir.under("cache/" + p.sourceName + "/docs")));
        try {
            p.diskDocs = com.ash.drishtiplatform.framework.diskcache.DiskCache.bounded(dir, (long) (Double.parseDouble(ctx.setting("doc-disk-cache.max-gb", "1")) * 1024 * 1024 * 1024),
                LakeDocs.duration(ctx.setting("doc-disk-cache.ttl", "12h")), true,
                ctx.scheduler() == null ? null : java.time.LocalTime.parse(ctx.setting("doc-disk-cache.reset-at", "02:00")), java.time.ZoneId.of(ctx.setting("doc-disk-cache.zone", "America/New_York")),
                ctx.scheduler(), java.time.Clock.systemUTC());
            return null;
        } catch (IOException | RuntimeException | LinkageError e) {
            p.diskDocs = null;
            return e.toString();
        }
    }

    public Map<String, Object> cacheStats() {
        Map<String, Object> m = new java.util.LinkedHashMap<>(Map.of("engine", p.lake.health(Instant.now()).engine(), "partitions", own(p.parts), "tables",
                p.latest.synchronous().estimatedSize(), "timeTravel", p.travelled.synchronous().estimatedSize(), "idMaps",
                own(p.idMaps), "columnSets", own(p.columnSets), "documents", p.docs.asMap().keySet().stream().filter(k -> k.startsWith(p.owner + "\u001f")).count()));
        m.put("wherePushdown", p.lakeDocs.pushdown.stats());
        m.put("searchIndexEntries", p.index.size());
        m.put("searchIndexBytes", p.index.heapBytes());
        if (p.dated.enabled()) {
            m.putAll(p.dated.health());
        }
        if (p.diskDocs != null) {
            m.put("docsOnDiskMB", p.diskDocs.sizeOnDisk() / (1024 * 1024));
            m.put("docsOnDiskHits", p.diskDocs.hits());
            m.put("docsOnDiskMisses", p.diskDocs.misses());
        }
        m.put("idMapsOnDisk", p.idMapFolder != null);
        m.put("idMapsMappedFromDisk", p.mappedFromDisk.get());
        if (p.idMapFolder != null) {
            m.putAll(p.idMapFolder.stats());
        }
        return m;
    }

    /** This connector's entries in a cache that may be shared. */
    long own(AsyncCache<PartKey, ?> c) {
        return c.synchronous().asMap().keySet().stream().filter(k -> k.owner().equals(p.owner)).count();
    }

    /**
     * Asks the start's warm-up of recent dates to stop (it checks between tables and dates) and waits for it to leave: a warm-up that was reading while the caches were purged would
     * put what it read (the files as they were) back into them, and the next read would not see the files as they are now.
     */
    void stopWarming() {
        p.warmStopped = true;
        java.util.concurrent.CountDownLatch done = p.warmDone;
        if (done == null || done.getCount() == 0) {
            return;
        }
        try {                                                    // no interrupt: it would fail the read in flight and be recorded as an unreadable table
            done.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public void purgeCaches() {
        stopWarming();
        if (p.idMapDir != null) {                                  // rebuilt from the lake at the next read, like everything else here
            try (var files = java.nio.file.Files.walk(p.idMapDir)) {
                for (java.nio.file.Path f : files.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    if (!java.nio.file.Files.isDirectory(f)) {
                        com.ash.drishtiplatform.framework.common.support.MappedIdFile.release(f, true);   // unmapped once its readers are done, then deleted
                        continue;
                    }
                    try {
                        java.nio.file.Files.deleteIfExists(f);
                    } catch (java.io.IOException e) {
                        // a file inside still waits for its readers: removed at the next sweep
                    }
                }
            } catch (java.io.IOException e) {
                // no folder yet
            }
        }
        if (p.diskDocs != null) {
            p.diskDocs.clear();
        }
        p.lake.purge();                       // the lake reader's own caches (Parquet footers, snapshots)
        p.latest.synchronous().invalidateAll();
        p.travelled.synchronous().invalidateAll();
        // this connector's entries only: the caches may be shared with the other Delta connectors
        p.parts.synchronous().asMap().keySet().removeIf(k -> k.owner().equals(p.owner));
        p.idMaps.synchronous().asMap().keySet().removeIf(k -> k.owner().equals(p.owner));
        p.columnSets.synchronous().asMap().keySet().removeIf(k -> k.owner().equals(p.owner));
        p.docs.asMap().keySet().removeIf(k -> k.startsWith(p.owner + "\u001f"));
        if (p.lakeTables.discoverTables()) {              // a table created by the load just signalled (the first into an empty lake): listed now
            p.lakeTables.reindex();
        }
    }

    /** One date's day parts, id maps, column sets and documents of this connector go, in memory and its id-map files on disk (2.9.7). */
    public boolean purgeDate(LocalDate date) {
        p.parts.synchronous().asMap().keySet().removeIf(k -> k.owner().equals(p.owner) && date.equals(k.date()));
        p.idMaps.synchronous().asMap().keySet().removeIf(k -> k.owner().equals(p.owner) && date.equals(k.date()));   // unmapped on removal
        p.columnSets.synchronous().asMap().keySet().removeIf(k -> k.owner().equals(p.owner) && date.equals(k.date()));
        p.docs.asMap().keySet().removeIf(k -> k.startsWith(p.owner + "\u001f") && k.contains(date.toString()));
        if (p.idMapDir != null) {
            try (var files = java.nio.file.Files.walk(p.idMapDir)) {
                for (java.nio.file.Path f : files.filter(p -> p.getFileName().toString().equals(date + ".idmap")).toList()) {
                    com.ash.drishtiplatform.framework.common.support.MappedIdFile.release(f, true);
                }
            } catch (java.io.IOException | java.io.UncheckedIOException e) {
                // no folder yet
            }
        }
        return true;
    }
}
