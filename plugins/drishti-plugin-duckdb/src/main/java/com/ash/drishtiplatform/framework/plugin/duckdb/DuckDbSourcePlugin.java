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
package com.ash.drishtiplatform.framework.plugin.duckdb;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.PluginNotConfigured;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import com.ash.drishtiplatform.api.pool.PoolStats;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Reads a data domain from a DuckDB file laid out by {@link DuckDbLoader} ({@link DuckDbLayout}): {@code
 * <domain>.entities}, a row per entity per business date with the pack's promoted fields as columns. The file is opened
 * read-only and shared by every connector on it ({@link DuckDbFile}); a load writes a new file and renames it over the
 * old one, and the connector reopens it within {@code refresh-seconds}.
 *
 * <p>Settings: {@code path} (the database file), {@code table} ({@code trading.entities}), {@code mode.<kind>}
 * ({@code snapshot}, the default, or {@code effective}), {@code lookback-days} (10), {@code layout.<kind>.columns},
 * {@code kinds}, {@code pool-size} (4), {@code refresh-seconds} (10), {@code scan-threads} (4),
 * {@code columns-cache-mb} (1024), {@code columns-seconds} (300), {@code max-load-rows} (200000), {@code reverse-index}
 * (true), {@code memory-limit} (1GB), {@code threads} (DuckDB's default: every core) and {@code source-name}
 * ({@code duckdb}). See {@code plugins/drishti-plugin-duckdb/README.md}.
 */
public final class DuckDbSourcePlugin implements SourcePlugin {

    private final Map<String, String> modes = new LinkedHashMap<>();
    private DuckDbFile file;
    private DuckDbCatalog catalog;

    /** The multi-day index (tests). */
    com.ash.drishtiplatform.framework.common.support.DatedHitIndex datedIndexForTest() {
        return catalog.dated();
    }
    private String table;
    private String sourceName = "duckdb";
    private SourceContext context;
    private int poolSize;
    private final java.util.concurrent.atomic.AtomicInteger waiting = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.Map<Long, Long> reading = new java.util.concurrent.ConcurrentHashMap<>();
    private int maxLoadRows = 200_000;
    private int lookbackDays = 10;
    private boolean reverseIndex = true;
    private volatile List<String> kinds = List.of();
    private volatile String lastError;

    @Override
    public PluginManifest manifest() {
        return new PluginManifest("duckdb", "1.0", new HashSet<>(kinds), new SourceCapabilities(false, reverseIndex, true, true));
    }

    @Override
    public void start(SourceContext ctx) {
        this.context = ctx;
        String path = ctx.setting("path", "");
        String t = ctx.setting("table", "");
        if (path.isBlank() || t.isBlank()) {
            throw new PluginNotConfigured("duckdb needs settings.path (the database file) and settings.table (schema.entities)");
        }
        this.table = DuckDbLayout.checked(t);
        if (!table.contains(".")) {
            throw new PluginNotConfigured("duckdb settings.table is schema.entities, not " + t);
        }
        this.sourceName = ctx.setting("source-name", "duckdb");
        ctx.settings().forEach((k, v) -> {
            if (k.startsWith("mode.")) {
                modes.put(k.substring(5), v);
            }
        });
        Map<String, List<String>> promoted = new LinkedHashMap<>();
        ctx.settings().forEach((k, v) -> {
            if (k.startsWith("layout.") && k.endsWith(".columns")) {
                promoted.put(k.substring(7, k.length() - 8), Arrays.stream(v.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList());
            }
        });
        this.lookbackDays = Integer.parseInt(ctx.setting("lookback-days", "10"));
        this.maxLoadRows = Integer.parseInt(ctx.setting("max-load-rows", "200000"));
        this.reverseIndex = Boolean.parseBoolean(ctx.setting("reverse-index", "true"));
        this.poolSize = Integer.parseInt(ctx.setting("pool-size", "4"));
        this.file = DuckDbFile.attach(Path.of(path), ctx.setting("memory-limit", "1GB"), Integer.parseInt(ctx.setting("threads", "0")), poolSize);
        this.catalog = new DuckDbCatalog(file, table.substring(0, table.indexOf('.')), sourceName, k -> "effective".equals(modes.get(k)), lookbackDays,
                promoted, Integer.parseInt(ctx.setting("scan-threads", "4")), Long.parseLong(ctx.setting("columns-cache-mb", "1024")),
                Duration.ofSeconds(Long.parseLong(ctx.setting("columns-seconds", "300"))), ctx.settings());
        String configured = ctx.setting("kinds", "");
        List<String> fixed = configured.isBlank() ? List.of() : Arrays.stream(configured.split(",")).map(String::trim).filter(x -> !x.isEmpty()).toList();
        if (!fixed.isEmpty()) {
            kinds = fixed;
        }
        // the file opened (or reopened after a load), its dates, the newest day's ids and columns; a stat when nothing changed
        Runnable refresh = () -> {
            if (catalog.refresh(fixed) && fixed.isEmpty()) {
                kinds = List.copyOf(catalog.kinds());
            }
        };
        refresh.run();
        long every = Long.parseLong(ctx.setting("refresh-seconds", "10"));
        if (ctx.scheduler() != null) {
            ctx.scheduler().scheduleWithFixedDelay(refresh, every, every, TimeUnit.SECONDS);
        }
    }

    private boolean effective(String kind) {
        return "effective".equals(modes.get(kind));
    }

    private <T> T with(DuckDbFile.Work<T> work) throws Exception {
        waiting.incrementAndGet();
        boolean[] entered = new boolean[1];
        try {
            T out = file.with(c -> {
                entered[0] = true;
                waiting.decrementAndGet();                         // has its place: now reading
                Long id = Thread.currentThread().threadId();
                reading.put(id, System.nanoTime());
                try {
                    return work.run(c);
                } finally {
                    reading.remove(id);
                }
            });
            lastError = null;
            return out;
        } catch (SQLException e) {
            lastError = e.getMessage();
            throw e;
        } finally {
            if (!entered[0]) {
                waiting.decrementAndGet();                         // gave up waiting, or there was no file
            }
        }
    }

    /**
     * Reads running now and waiting for a place, against {@code pool-size}. DuckDB is an embedded, in-process file: there are no
     * connections to pool (a read takes a cheap duplicate of the one handle and closes it), so this is not a connection pool and is
     * exempt from {@code drishti.db.pool.*}; {@code pool-size} only bounds the reads at once.
     */
    @Override
    public Optional<PoolStats> poolStats() {
        long now = System.nanoTime();
        long longest = reading.values().stream().mapToLong(t -> (now - t) / 1_000_000).max().orElse(0);
        int running = reading.size();
        return Optional.of(new PoolStats("duckdb", poolSize, running, running, 0, Math.max(0, waiting.get()), longest, 0, 0));
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref) throws Exception {
        return fetch(ref, AsOf.LATEST);
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) throws Exception {
        if (!kinds.contains(ref.kind())) {
            requireCatalogue();
            return Optional.empty();
        }
        Optional<Object[]> hit;
        if (!effective(ref.kind())) {
            // the snapshot date from memory, then one row: the zone maps of (kind, business_date, id) leave one row group to read
            Optional<LocalDate> day = catalog.snapshotDate(ref.kind(), asOf.businessDate());
            if (day.isEmpty()) {
                requireCatalogue();
                return Optional.empty();
            }
            hit = with(c -> one(c, "SELECT doc, CAST(business_date AS VARCHAR) FROM " + catalog.table()
                    + " WHERE kind = ? AND business_date = CAST(? AS DATE) AND id = ?", ref.kind(), day.get().toString(), ref.id()));
        } else {
            LocalDate on = asOf.businessDate() == null ? LocalDate.of(9999, 12, 31) : asOf.businessDate();
            hit = with(c -> one(c, "SELECT doc, CAST(business_date AS VARCHAR) FROM " + catalog.table()
                    + " WHERE kind = ? AND business_date <= CAST(? AS DATE) AND id = ? ORDER BY business_date DESC LIMIT 1", ref.kind(), on.toString(), ref.id()));
        }
        if (hit.isEmpty()) {
            return Optional.empty();
        }
        LocalDate date = LocalDate.parse((String) hit.get()[1]);
        DataNode d = context.parseJson(new ByteArrayInputStream(((String) hit.get()[0]).getBytes(StandardCharsets.UTF_8)));
        return Optional.of(new EntityDocument(ref, d, new Provenance(sourceName, date.toEpochDay(), Instant.now(), false, date)));
    }

    /**
     * Until the file has been opened and its catalogue read (missing, locked, corrupt), the connector cannot tell what
     * it holds: a read is a failure (DRS-1003), not "not held", which would let another store answer with other data.
     */
    private void requireCatalogue() throws SQLException {
        if (!catalog.catalogued()) {
            String why = catalog.problem() != null ? catalog.problem() : file.problem();
            throw new SQLException(sourceName + " has not read its catalogue yet: " + (why != null ? why : "no DuckDB file at " + file.path()));
        }
    }

    /**
     * History queries' fast path (DATA_ARCHITECTURE.md › History queries: an entity over time, section 10): the entity's rows from..to in one query; a snapshot kind has a row on each
     * date it holds the entity, an effective kind on each date it changed.
     */
    @Override
    public com.ash.drishtiplatform.api.HistoryRead history(com.ash.drishtiplatform.api.HistoryRequest r) throws Exception {
        if (!kinds.contains(r.ref().kind())) {
            requireCatalogue();
            return com.ash.drishtiplatform.api.HistoryRead.NONE;
        }
        List<Object[]> rows = with(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT doc, CAST(business_date AS VARCHAR) FROM " + catalog.table()
                    + " WHERE kind = ? AND id = ? AND business_date >= CAST(? AS DATE) AND business_date <= CAST(? AS DATE) ORDER BY business_date DESC")) {
                ps.setString(1, r.ref().kind());
                ps.setString(2, r.ref().id());
                ps.setString(3, r.from().toString());
                ps.setString(4, r.to().toString());
                List<Object[]> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(new Object[] {rs.getString(1), rs.getString(2)});
                    }
                }
                return out;
            }
        });
        Set<LocalDate> wanted = r.dates().isEmpty() ? null : new HashSet<>(r.candidateDates());
        List<com.ash.drishtiplatform.api.HistoryDay> days = new ArrayList<>();
        for (Object[] row : rows) {                                             // newest first, for the last N days
            LocalDate date = LocalDate.parse((String) row[1]);
            if (wanted != null && !wanted.contains(date)) {
                continue;
            }
            if (r.lastDays() > 0 && days.size() >= r.lastDays()) {
                break;
            }
            DataNode d = context.parseJson(new ByteArrayInputStream(((String) row[0]).getBytes(StandardCharsets.UTF_8)));
            EntityDocument doc = new EntityDocument(r.ref(), d, new Provenance(sourceName, date.toEpochDay(), Instant.now(), false, date));
            days.add(new com.ash.drishtiplatform.api.HistoryDay(date, com.ash.drishtiplatform.api.HistoryReads.project(doc, r.fields()), null));
        }
        Set<LocalDate> covered = new HashSet<>();
        for (LocalDate d : r.candidateDates()) {
            if (coverage(r.ref().kind(), AsOf.of(d)) == com.ash.drishtiplatform.api.DateCoverage.HELD) {
                covered.add(d);
            }
        }
        return new com.ash.drishtiplatform.api.HistoryRead(days, covered, Map.of());
    }

    private static Optional<Object[]> one(Connection c, String sql, String... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(new Object[] {rs.getString(1), rs.getString(2)}) : Optional.empty();
            }
        }
    }

    @Override
    public List<EntityRef> reverse(EntityRef target, String kind) {
        return reverse(target, kind, AsOf.LATEST);
    }

    @Override
    public List<EntityRef> reverse(EntityRef target, String kind, AsOf asOf) {
        if (!reverseIndex) {
            return List.of();
        }
        List<EntityRef> out = new ArrayList<>();
        for (String k : kind == null ? kinds : List.of(kind)) {
            if (!kinds.contains(k)) {
                continue;                                      // a kind this file does not hold: no query
            }
            try {
                // promoted link columns (nettingSet, book, counterparty.id …) of the day: no document is read
                Optional<Set<String>> fromColumns = catalog.referrers(k, target.id(), asOf.businessDate());
                Collection<String> ids = fromColumns.isPresent() ? fromColumns.get() : with(c -> referrersFromDocuments(c, k, target.id(), asOf.businessDate()));
                ids.forEach(i -> out.add(EntityRef.of(k, i)));
            } catch (Exception e) {
                // no referrers from here, not an error page
            }
        }
        return out;
    }

    /**
     * Entities of a kind whose document holds {@code target} as a string value anywhere, reading at most
     * {@code max-load-rows} documents (a kind of millions a day is answered from its promoted link columns instead).
     */
    private List<String> referrersFromDocuments(Connection c, String kind, String target, LocalDate asked) throws SQLException {
        String rows;
        List<String> params = new ArrayList<>();
        params.add(kind);
        if (effective(kind)) {
            LocalDate on = asked == null ? LocalDate.of(9999, 12, 31) : asked;
            rows = "SELECT id, arg_max(doc, business_date) AS doc FROM " + catalog.table() + " WHERE kind = ? AND business_date <= CAST(? AS DATE) GROUP BY id";
            params.add(on.toString());
        } else {
            Optional<LocalDate> day = catalog.snapshotDate(kind, asked);
            if (day.isEmpty()) {
                return List.of();
            }
            rows = "SELECT id, doc FROM " + catalog.table() + " WHERE kind = ? AND business_date = CAST(? AS DATE)";
            params.add(day.get().toString());
        }
        params.add("\"" + target.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
        List<String> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM (" + rows + " LIMIT " + maxLoadRows + ") WHERE contains(doc, ?) ORDER BY id")) {
            for (int i = 0; i < params.size(); i++) {
                ps.setString(i + 1, params.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getString(1));
                }
            }
        }
        return out;
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit, com.ash.drishtiplatform.api.AsOf asOf) {
        return catalog == null ? List.of() : catalog.search(kind, text, limit, asOf);
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit) {
        return catalog == null ? List.of() : catalog.search(kind, text, limit);   // in memory: the newest day's ids
    }

    @Override
    public Set<String> columnar(String kind) {
        return catalog == null ? Set.of() : catalog.columnar(kind);
    }

    @Override
    public Optional<ColumnSet> columns(String kind, Collection<String> paths, AsOf asOf) {
        return catalog == null ? Optional.empty() : catalog.columns(kind, paths, asOf.businessDate());
    }

    /** The columns with a connector's where in the query's {@code WHERE} (its text comparisons). */
    @Override
    public Optional<ColumnSet> columns(String kind, Collection<String> paths, AsOf asOf, java.util.List<com.ash.drishtiplatform.api.ScanRequest.Filter> where) {
        return catalog == null ? Optional.empty() : catalog.columns(kind, paths, asOf.businessDate(), where);
    }

    @Override
    public Optional<com.ash.drishtiplatform.api.ArrowScan> scan(com.ash.drishtiplatform.api.ScanRequest request) {
        return com.ash.drishtiplatform.framework.common.support.ColumnScans.over(this, request);
    }

    @Override
    public Optional<com.ash.drishtiplatform.api.SqlTarget> sqlTarget() {
        if (catalog == null || !catalog.catalogued()) {
            return Optional.empty();
        }
        DuckDbCatalog cat = catalog;
        return Optional.of(new com.ash.drishtiplatform.api.SqlTarget() {
            @Override
            public String dialect() {
                return "duckdb";
            }

            @Override
            public Relation relation(String kind) {
                if (!cat.known(kind)) {
                    return null;
                }
                Set<String> promoted = cat.columnar(kind);
                return new Relation(cat.table(), "kind", "business_date", "id", path -> promoted.contains(path) ? DuckDbLayout.quoted(path) : null);
            }

            @Override
            public <T> T with(Work<T> work) throws Exception {
                return DuckDbSourcePlugin.this.with(c -> work.run(c));
            }
        });
    }

    @Override
    public Instant lastUpdate() {
        return catalog == null ? null : catalog.loadedAt();
    }

    @Override
    public java.util.Optional<com.ash.drishtiplatform.api.TypeAheadIndex> typeAheadIndex() {
        return catalog != null && catalog.dated().enabled() ? java.util.Optional.of(catalog.dated()) : java.util.Optional.empty();
    }

    @Override
    public Map<String, Object> cacheStats() {
        return catalog == null ? Map.of() : catalog.stats();
    }

    @Override
    public void purgeCaches() {
        if (catalog != null) {
            catalog.clear();
        }
    }

    @Override
    public com.ash.drishtiplatform.api.engine.Health health() {
        java.time.Instant now = java.time.Instant.now();
        if (file == null) {
            return com.ash.drishtiplatform.api.engine.Health.down(now, "not started");
        }
        if (file.generation() == 0) {
            return com.ash.drishtiplatform.api.engine.Health.down(now, file.problem() != null ? file.problem() : "no DuckDB file at " + file.path());
        }
        String e = lastError;
        if (e != null) {
            return com.ash.drishtiplatform.api.engine.Health.down(now, e);
        }
        if (catalog.problem() != null) {
            return new com.ash.drishtiplatform.api.engine.Health(com.ash.drishtiplatform.api.engine.Health.State.UP, List.of(catalog.problem()), now);
        }
        if (file.problem() != null) {
            return new com.ash.drishtiplatform.api.engine.Health(com.ash.drishtiplatform.api.engine.Health.State.UP, List.of(file.problem()), now);
        }
        List<String> notLaidOut = catalog.notLaidOut();
        if (notLaidOut.isEmpty()) {
            return catalog.dated().enabled() ? new com.ash.drishtiplatform.api.engine.Health(com.ash.drishtiplatform.api.engine.Health.State.UP, List.of(catalog.dated().summary()), now) : com.ash.drishtiplatform.api.engine.Health.up(now);
        }
        return new com.ash.drishtiplatform.api.engine.Health(com.ash.drishtiplatform.api.engine.Health.State.UP, List.of("not laid out as the pack declares: " + String.join(", ", notLaidOut) + "; searches read documents"), now);
    }

    @Override
    public void close() {
        if (file != null) {
            file.detach(poolSize);
            file = null;
        }
    }
}
