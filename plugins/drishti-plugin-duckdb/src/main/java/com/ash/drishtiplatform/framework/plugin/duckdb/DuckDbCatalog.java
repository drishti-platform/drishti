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

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.framework.common.support.DatedHitIndex;
import com.ash.drishtiplatform.framework.common.support.HitIndex;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * What the connector keeps in memory for one data domain of the file (see {@code plugins/drishti-plugin-duckdb/README.md}):
 * each kind's business dates (from the loader's dates table), the newest day's ids for type-ahead, and days of
 * promoted columns for searches, pick lists, derived kinds, impact and reverse lookups, kept by memory. The file is
 * opened read-only, so nothing in it changes until a load replaces it: the catalogue is read again only when
 * {@link DuckDbFile} opened a new generation. Nothing here ever reads a document.
 */
final class DuckDbCatalog {

    private record DayKey(String kind, LocalDate day) {}

    private static final System.Logger LOG = System.getLogger(DuckDbCatalog.class.getName());

    private final DuckDbFile file;
    private final String schema;
    private volatile String table;
    private final String sourceName;
    private final Predicate<String> effective;
    private final int lookbackDays;
    private final Map<String, List<String>> promoted;                  // kind -> paths the pack declares
    private final int scanThreads;
    private final HitIndex index = new HitIndex();
    private final DatedHitIndex dated;                                 // past days' ids by business date (index.days > 1)
    private final Cache<DayKey, ColumnSet> columnSets;
    private final com.ash.drishtiplatform.framework.common.support.ReadSlots dayReads = new com.ash.drishtiplatform.framework.common.support.ReadSlots("day reads", 2, 256);   // bounded queue (QA3A-01)
    private volatile Map<String, NavigableSet<LocalDate>> dates = Map.of();
    private volatile Map<String, Boolean> present = Map.of();          // promoted column -> number
    private volatile Instant loadedAt;
    private volatile String problem;
    private volatile long readGeneration;

    DuckDbCatalog(DuckDbFile file, String schema, String sourceName, Predicate<String> effective, int lookbackDays,
            Map<String, List<String>> promoted, int scanThreads, long columnsCacheMb, Duration columnsTtl, Map<String, String> settings) {
        this.file = file;
        this.schema = schema;
        this.table = schema + "." + DuckDbLayout.TABLE;                // fully qualified once the file is open
        this.sourceName = sourceName;
        this.effective = effective;
        this.lookbackDays = lookbackDays;
        this.promoted = Map.copyOf(promoted);
        this.scanThreads = Math.max(1, scanThreads);
        this.dated = new DatedHitIndex(sourceName, DatedHitIndex.defaultRoot(), settings, (kind, day) -> {
            List<EntityHit> list = new ArrayList<>();
            file.with(c -> {
                ids(c, kind, day, id -> list.add(new EntityHit(EntityRef.of(kind, id), id, kind + " · " + sourceName)));
                return null;
            });
            return list;
        }, (kind, day) -> loadedAt == null ? null : loadedAt.toString());
        this.columnSets = Caffeine.newBuilder().maximumWeight(columnsCacheMb * 1024 * 1024)
                .weigher((DayKey k, ColumnSet v) -> (int) Math.min(Integer.MAX_VALUE, weight(v))).expireAfterWrite(columnsTtl).build();
    }

    /**
     * Checks the file; when a new generation is open (a load replaced the file) or the last read failed, re-reads the
     * dates, the columns and the ids, drops the days of columns kept, and loads the newest day's columns in the
     * background. False when nothing could be read (the last catalogue stays).
     */
    boolean refresh(Collection<String> configuredKinds) {
        file.check();
        long generation = file.generation();
        if (generation == 0) {
            problem = file.problem();
            return false;
        }
        if (generation == readGeneration && problem == null) {
            return true;                                                // a read-only file: nothing changed
        }
        Map<String, NavigableSet<LocalDate>> ds;
        Map<String, Boolean> cols;
        Instant loaded;
        Map<String, List<EntityHit>> hits = new HashMap<>();
        try {
            String db = file.database();
            table = DuckDbLayout.qualified(db, schema) + "." + DuckDbLayout.TABLE;
            Object[] got = file.with(c -> {
                if (!DuckDbLayout.schemas(c, db).contains(schema)) {
                    throw new SQLException(schema + "." + DuckDbLayout.TABLE + " is not in " + file.path());
                }
                return new Object[] {DuckDbLayout.dates(c, db, schema), DuckDbLayout.loadedAt(c, db, schema),
                    DuckDbLayout.columns(c, db, schema, DuckDbLayout.TABLE)};
            });
            @SuppressWarnings("unchecked")
            Map<String, NavigableSet<LocalDate>> d = (Map<String, NavigableSet<LocalDate>>) got[0];
            ds = d;
            loaded = (Instant) got[1];
            @SuppressWarnings("unchecked")
            Map<String, Boolean> cs = (Map<String, Boolean>) got[2];
            cols = cs;
            if (!configuredKinds.isEmpty()) {
                ds.keySet().retainAll(configuredKinds);
            }
            for (var e : ds.entrySet()) {
                String kind = e.getKey();
                if (e.getValue().isEmpty()) {
                    continue;
                }
                List<EntityHit> list = new ArrayList<>();
                LocalDate day = effective.test(kind) ? null : e.getValue().last();
                file.with(c -> {
                    ids(c, kind, day, id -> list.add(new EntityHit(EntityRef.of(kind, id), id, kind + " · " + sourceName)));
                    return null;
                });
                hits.put(kind, list);
            }
        } catch (Exception e) {
            problem = "catalogue not refreshed: " + e.getMessage();
            LOG.log(System.Logger.Level.WARNING, "{0}: {1}", sourceName, problem);
            return false;
        }
        present = Map.copyOf(cols);
        dates = ds;
        loadedAt = loaded;
        columnSets.invalidateAll();                                     // days of the old file
        List<EntityHit> all = new ArrayList<>();
        hits.values().forEach(all::addAll);
        index.replaceAll(all);
        if (dated.enabled()) {
            boolean replaced = readGeneration != 0 && generation != readGeneration;     // a load replaced the file
            for (var e : ds.entrySet()) {
                if (!effective.test(e.getKey()) && !e.getValue().isEmpty()) {
                    dated.putDay(e.getKey(), e.getValue().last(), hits.get(e.getKey()));
                    dated.plan(e.getKey(), e.getValue());
                    if (replaced) {
                        dated.restatedAll(e.getKey());
                    }
                }
            }
        }
        readGeneration = generation;
        problem = null;
        warm();
        return true;
    }

    /** The newest day's columns of every laid-out kind, loaded in the background so the first search finds them. */
    private void warm() {
        dates.forEach((kind, ds) -> {
            Set<String> cols = columnar(kind);
            if (!ds.isEmpty() && !cols.isEmpty() && columnSets.getIfPresent(new DayKey(kind, ds.last())) == null) {
                Thread.ofVirtual().name("duckdb-warm-" + kind).start(() -> {
                    try {
                        Objects.requireNonNull(columnSets.get(new DayKey(kind, ds.last()), k -> readDay(kind, ds.last(), List.copyOf(cols))));
                    } catch (RuntimeException e) {
                        // the first search loads it instead
                    }
                });
            }
        });
    }

    /** The domain's table, fully qualified ({@code "drishti".trading.entities}). */
    String table() {
        return table;
    }

    Set<String> kinds() {
        return dates.keySet();
    }

    boolean known(String kind) {
        return dates.containsKey(kind);
    }

    /** Why the last refresh failed, or null. */
    String problem() {
        return problem;
    }

    /** True once a refresh has read the catalogue of an open file (the kinds and dates it holds). */
    boolean catalogued() {
        return readGeneration != 0;
    }

    Instant loadedAt() {
        return loadedAt;
    }

    List<EntityHit> search(String kind, String text, int limit) {
        return index.search(kind, text, limit);
    }

    /** Type-ahead for a business date: the day's own bitmap when the kept days hold it, else the newest day's ids. */
    List<EntityHit> search(String kind, String text, int limit, AsOf asOf) {
        if (dated.enabled()) {
            var hits = dated.search(kind, text, limit, asOf == null ? null : asOf.businessDate());
            if (hits.isPresent()) {
                return hits.get();
            }
        }
        return index.search(kind, text, limit);
    }

    DatedHitIndex dated() {
        return dated;
    }

    /** The kind's newest business date on or before {@code asked}, within the lookback (snapshot kinds). */
    Optional<LocalDate> snapshotDate(String kind, LocalDate asked) {
        NavigableSet<LocalDate> ds = dates.get(kind);
        if (ds == null || ds.isEmpty()) {
            return Optional.empty();
        }
        LocalDate d = asked == null ? ds.last() : ds.floor(asked);
        if (d == null || asked != null && d.isBefore(asked.minusDays(lookbackDays))) {
            return Optional.empty();
        }
        return Optional.of(d);
    }

    /** The paths the pack promotes for the kind that the table has as columns (none for effective kinds). */
    Set<String> columnar(String kind) {
        if (effective.test(kind)) {
            return Set.of();
        }
        Set<String> out = new LinkedHashSet<>();
        for (String p : promoted.getOrDefault(kind, List.of())) {
            if (present.containsKey(DuckDbLayout.column(p))) {
                out.add(p);
            }
        }
        return out;
    }

    /** Kinds whose declared columns the table does not have, for Health ({@code trade (0 of 19 columns)}). */
    List<String> notLaidOut() {
        List<String> out = new ArrayList<>();
        promoted.forEach((kind, paths) -> {
            if (dates.containsKey(kind) && !effective.test(kind) && columnar(kind).size() < paths.size()) {
                out.add(kind + " (" + columnar(kind).size() + " of " + paths.size() + " columns)");
            }
        });
        return out;
    }

    /** A day of the kind's promoted columns: empty when the file does not hold the day (another store may). */
    Optional<ColumnSet> columns(String kind, Collection<String> paths, LocalDate asked) {
        Set<String> have = columnar(kind);
        if (!have.containsAll(paths)) {
            return Optional.empty();
        }
        Optional<LocalDate> day = snapshotDate(kind, asked);
        if (day.isEmpty()) {
            return Optional.empty();
        }
        ColumnSet all = columnSets.get(new DayKey(kind, day.get()), k -> readDay(kind, day.get(), List.copyOf(have)));
        if (all == null || all.size() == 0) {
            return Optional.empty();
        }
        Map<String, double[]> nums = new LinkedHashMap<>();
        Map<String, String[]> texts = new LinkedHashMap<>();
        for (String p : paths) {
            if (all.numbers().containsKey(p)) {
                nums.put(p, all.numbers().get(p));
            } else if (all.texts().containsKey(p)) {
                texts.put(p, all.texts().get(p));
            }
        }
        return Optional.of(new ColumnSet(all.ids(), nums, texts, all.businessDate()));
    }

    /**
     * The columns of the rows a connector's {@code where} may accept: its comparisons of a promoted text column with text values go into the
     * query's {@code WHERE} (not cached: a smaller read); the whole day from its cache when none can.
     */
    Optional<ColumnSet> columns(String kind, Collection<String> paths, LocalDate asked, List<com.ash.drishtiplatform.api.ScanRequest.Filter> where) {
        Set<String> have = columnar(kind);
        Map<String, Set<String>> text = com.ash.drishtiplatform.framework.common.support.TextEqualities.of(where,
                p -> have.contains(p) && !Boolean.TRUE.equals(present.get(DuckDbLayout.column(p))) ? DuckDbLayout.quoted(p) : null);
        Optional<LocalDate> day = text.isEmpty() || !have.containsAll(paths) ? Optional.empty() : snapshotDate(kind, asked);
        if (day.isEmpty()) {
            return columns(kind, paths, asked);
        }
        return Optional.ofNullable(readDay(kind, day.get(), List.copyOf(paths), text));   // no row the where accepts: none, not "not held"
    }

    /** Entities of the kind whose promoted text columns hold {@code target} on the day; empty when the kind has none. */
    Optional<Set<String>> referrers(String kind, String target, LocalDate asked) {
        Set<String> cols = columnar(kind);
        if (cols.isEmpty() || snapshotDate(kind, asked).isEmpty()) {
            return Optional.empty();
        }
        Optional<ColumnSet> c = columns(kind, cols, asked);
        if (c.isEmpty()) {
            return Optional.empty();
        }
        Set<String> found = new TreeSet<>();
        c.get().texts().values().forEach(values -> {
            for (int i = 0; i < values.length; i++) {
                if (target.equals(values[i])) {
                    found.add(c.get().ids()[i]);
                }
            }
        });
        return Optional.of(found);
    }

    /** A business date's ids of a kind (snapshot), or every id it ever had (effective, day null). */
    private void ids(Connection c, String kind, LocalDate day, Consumer<String> each) throws SQLException {
        String sql = day == null ? "SELECT DISTINCT id FROM " + table + " WHERE kind = ?"
                : "SELECT id FROM " + table + " WHERE kind = ? AND business_date = CAST(? AS DATE)";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, kind);
            if (day != null) {
                ps.setString(2, day.toString());
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    each.accept(rs.getString(1));
                }
            }
        }
    }

    /** {@code n - 1} ids that cut a day's ids into {@code n} ranges of about equal size. */
    private List<String> boundaries(Connection c, String kind, LocalDate day, int n) throws SQLException {
        if (n <= 1) {
            return List.of();
        }
        StringBuilder fractions = new StringBuilder();
        for (int i = 1; i < n; i++) {
            fractions.append(i == 1 ? "" : ",").append((double) i / n);
        }
        try (PreparedStatement ps = c.prepareStatement("SELECT DISTINCT unnest(quantile_disc(id, [" + fractions + "])) AS b FROM " + table
                + " WHERE kind = ? AND business_date = CAST(? AS DATE) ORDER BY b")) {
            ps.setString(1, kind);
            ps.setString(2, day.toString());
            List<String> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    if (rs.getString(1) != null) {
                        out.add(rs.getString(1));
                    }
                }
            }
            return out;
        }
    }

    /** One id range's rows, column by column. */
    private static final class Chunk {
        final List<String> ids = new ArrayList<>();
        final double[][] numbers;
        final List<List<String>> texts = new ArrayList<>();
        int size;

        Chunk(int numberColumns, int textColumns) {
            numbers = new double[numberColumns][1024];
            for (int i = 0; i < textColumns; i++) {
                texts.add(new ArrayList<>());
            }
        }
    }

    /**
     * A day's ids and promoted columns: with {@code scan-threads} above 1 the day's ids are cut into as many ranges and
     * the ranges are read at once on as many connections (DuckDB scans in parallel within one query too; the ranges
     * spread the work of turning rows into Java values), at most two days at a time.
     */
    private ColumnSet readDay(String kind, LocalDate day, List<String> paths) {
        return readDay(kind, day, paths, Map.of());
    }

    /** As above, only the rows whose quoted text column holds one of its values ({@code "COL" IN (?, ?)}: a connector's where at the source). */
    private ColumnSet readDay(String kind, LocalDate day, List<String> paths, Map<String, Set<String>> where) {
        List<String> numberPaths = paths.stream().filter(p -> Boolean.TRUE.equals(present.get(DuckDbLayout.column(p)))).toList();
        List<String> textPaths = paths.stream().filter(p -> !numberPaths.contains(p)).toList();
        StringBuilder select = new StringBuilder("SELECT id");
        numberPaths.forEach(p -> select.append(", ").append(DuckDbLayout.quoted(p)));
        textPaths.forEach(p -> select.append(", ").append(DuckDbLayout.quoted(p)));
        select.append(" FROM ").append(table).append(" WHERE kind = ? AND business_date = CAST(? AS DATE)");
        List<String> bound = new ArrayList<>();
        where.forEach((col, values) -> {
            if (values.isEmpty()) {
                select.append(" AND FALSE");                         // comparisons that no value meets
                return;
            }
            List<String> sorted = values.stream().sorted().toList();
            select.append(" AND ").append(col).append(" IN (").append(String.join(", ", java.util.Collections.nCopies(sorted.size(), "?"))).append(')');
            bound.addAll(sorted);
        });
        dayReads.acquire();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<String> cuts = file.with(c -> boundaries(c, kind, day, scanThreads));
            List<Future<Chunk>> parts = new ArrayList<>();
            for (int r = 0; r <= cuts.size(); r++) {
                String from = r == 0 ? null : cuts.get(r - 1);
                String to = r == cuts.size() ? null : cuts.get(r);
                String sql = select + (from == null ? "" : " AND id >= ?") + (to == null ? "" : " AND id < ?") + " ORDER BY id";
                parts.add(pool.submit(() -> file.with(c -> {
                    Chunk ch = new Chunk(numberPaths.size(), textPaths.size());
                    Map<String, String> shared = new HashMap<>();
                    try (PreparedStatement ps = c.prepareStatement(sql)) {
                        int i = 1;
                        ps.setString(i++, kind);
                        ps.setString(i++, day.toString());
                        for (String v : bound) {                  // the where's values come right after the day in the query
                            ps.setString(i++, v);
                        }
                        if (from != null) {
                            ps.setString(i++, from);
                        }
                        if (to != null) {
                            ps.setString(i, to);
                        }
                        try (ResultSet rs = ps.executeQuery()) {
                            while (rs.next()) {
                                add(ch, rs, numberPaths.size(), textPaths.size(), shared);
                            }
                        }
                    }
                    return ch;
                })));
            }
            List<Chunk> chunks = new ArrayList<>();
            for (Future<Chunk> f : parts) {
                chunks.add(f.get());
            }
            return assemble(chunks, numberPaths, textPaths, day);
        } catch (Exception e) {
            throw new IllegalStateException("reading " + kind + " columns of " + day + ": " + e.getMessage(), e);
        } finally {
            dayReads.release();
        }
    }

    private static void add(Chunk ch, ResultSet rs, int numbers, int texts, Map<String, String> shared) throws SQLException {
        ch.ids.add(rs.getString(1));
        if (numbers > 0 && ch.size == ch.numbers[0].length) {
            for (int i = 0; i < numbers; i++) {
                ch.numbers[i] = Arrays.copyOf(ch.numbers[i], ch.numbers[i].length * 2);
            }
        }
        for (int i = 0; i < numbers; i++) {
            double v = rs.getDouble(2 + i);
            ch.numbers[i][ch.size] = rs.wasNull() ? Double.NaN : v;
        }
        for (int i = 0; i < texts; i++) {
            String v = rs.getString(2 + numbers + i);
            ch.texts.get(i).add(v == null || shared.size() > 200_000 ? v : shared.computeIfAbsent(v, k -> k));   // books, desks: one copy each
        }
        ch.size++;
    }

    private static ColumnSet assemble(List<Chunk> chunks, List<String> numberPaths, List<String> textPaths, LocalDate day) {
        int n = chunks.stream().mapToInt(c -> c.size).sum();
        String[] ids = new String[n];
        Map<String, double[]> nums = new LinkedHashMap<>();
        Map<String, String[]> texts = new LinkedHashMap<>();
        numberPaths.forEach(p -> nums.put(p, new double[n]));
        textPaths.forEach(p -> texts.put(p, new String[n]));
        int at = 0;
        for (Chunk c : chunks) {
            for (int i = 0; i < c.size; i++) {
                ids[at + i] = c.ids.get(i);
            }
            for (int j = 0; j < numberPaths.size(); j++) {
                System.arraycopy(c.numbers[j], 0, nums.get(numberPaths.get(j)), at, c.size);
            }
            for (int j = 0; j < textPaths.size(); j++) {
                String[] into = texts.get(textPaths.get(j));
                List<String> from = c.texts.get(j);
                for (int i = 0; i < c.size; i++) {
                    into[at + i] = from.get(i);
                }
            }
            at += c.size;
        }
        return new ColumnSet(ids, nums, texts, day);
    }

    private static long weight(ColumnSet c) {
        long w = 64L + 56L * c.size();
        for (String id : c.ids()) {
            w += 2L * id.length();
        }
        return w + 8L * c.size() * (c.numbers().size() + c.texts().size());   // texts share their values (books, desks)
    }

    Map<String, Object> stats() {
        Map<String, Object> m = new java.util.LinkedHashMap<>(Map.of("kinds", dates.size(), "datesIndexed",
                dates.values().stream().mapToInt(Set::size).sum(), "ids", index.size(), "columnSets", columnSets.estimatedSize(),
                "generation", readGeneration));
        if (dated.enabled()) {
            m.putAll(dated.health());
        }
        return m;
    }

    void clear() {
        columnSets.invalidateAll();
    }
}
