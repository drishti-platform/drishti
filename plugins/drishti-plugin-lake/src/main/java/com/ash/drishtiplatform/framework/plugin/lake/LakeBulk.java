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
import com.ash.drishtiplatform.lake.read.ColumnAsk;
import com.ash.drishtiplatform.lake.read.ColumnBlock;
import com.ash.drishtiplatform.lake.read.DayFiles;
import com.ash.drishtiplatform.lake.read.TableReader;
import com.ash.drishtiplatform.lake.read.TableSnapshot;
import com.ash.drishtiplatform.lake.read.VectorRequest;
import com.ash.drishtiplatform.lake.spi.ColumnType;
import com.ash.drishtiplatform.api.AsOf;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** LakeBulk: a part of {@link LakeSourcePlugin}, moved out of it without change of behaviour (i12 S3). */
final class LakeBulk {
    final LakeSourcePlugin p;

    LakeBulk(LakeSourcePlugin p) {
        this.p = p;
    }


    /** Per kind: the snapshot version its counts are of, and the counts (one log read per new version). */
    record Counted(long version, java.util.NavigableMap<LocalDate, DayFiles> days, double bytesPerRow) {}

    final Map<String, Counted> counted = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The date's rows from the add actions of the current snapshot (docs/architecture/ARCHITECTURE.md §28 › BI runs: every BI query as a bounded, visible job (built in 2.6.7), section 4.1): the sum of {@code numRecords} in
     * their statistics; a file without statistics counts its bytes ÷ the bytes per row of the files that have both. No data file is read. A date
     * without files holds 0 rows. Empty when the log cannot be read now, or no file of the table has a record count to learn from.
     */
    public Optional<com.ash.drishtiplatform.api.RowEstimate> rowEstimate(String kind, LocalDate date) {
        TableReader t = p.tables.get(kind);
        if (t == null || date == null) {
            return Optional.empty();
        }
        try {
            Optional<TableSnapshot> l = p.lakeTables.layout(kind, null);
            if (l.isEmpty()) {
                return Optional.empty();
            }
            long version = l.get().version();
            Counted c = counted.get(kind);
            if (c == null || c.version() != version) {
                java.util.NavigableMap<LocalDate, DayFiles> days = new java.util.TreeMap<>();
                for (LocalDate d : l.get().dates()) {
                    l.get().day(d).ifPresent(f -> days.put(d, f));
                }
                long records = 0;
                long bytes = 0;
                for (DayFiles d : days.values()) {
                    records += d.rows();
                    bytes += d.bytes() - d.bytesUncounted();       // the bytes of the files that state their rows
                }
                c = new Counted(version, days, records == 0 ? 0 : (double) bytes / records);
                counted.put(kind, c);
            }
            DayFiles d = c.days().get(date);
            if (d == null) {
                return Optional.of(new com.ash.drishtiplatform.api.RowEstimate(0, p.estimateSource()));
            }
            long rows = d.rows();
            if (d.filesUncounted() > 0) {
                if (c.bytesPerRow() <= 0) {
                    return Optional.empty();
                }
                rows += Math.round(d.bytesUncounted() / c.bytesPerRow());
            }
            return Optional.of(new com.ash.drishtiplatform.api.RowEstimate(rows, p.estimateSource()));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    public Optional<com.ash.drishtiplatform.api.ArrowScan> scan(com.ash.drishtiplatform.api.ScanRequest request) {
        return com.ash.drishtiplatform.framework.common.support.ColumnScans.over(p, request);
    }

    public Set<String> columnar(String kind) {
        if (!p.promoted.containsKey(kind) || "effective".equals(p.modes.get(kind))) {
            return Set.of();                                   // effective tables need each entity's latest row: documents
        }
        try {
            return p.lakeTables.layout(kind, null).filter(l -> !l.deletes()).map(l -> p.lakeTables.promotedColumns(kind, l).keySet()).orElse(Set.of());
        } catch (RuntimeException e) {
            return Set.of();
        }
    }

    public Set<String> vectorColumns(String kind) {
        if (p.vectorCols.get(kind) == null || "effective".equals(p.modes.get(kind))) {
            return Set.of();
        }
        try {
            return p.lakeTables.layout(kind, null).map(l -> vectorColumns(kind, l)).orElse(Set.of());
        } catch (RuntimeException e) {
            return Set.of();
        }
    }

    /** The vector columns the table has in one snapshot of it. */
    Set<String> vectorColumns(String kind, TableSnapshot l) {
        Set<String> have = new java.util.LinkedHashSet<>();
        p.vectorCols.getOrDefault(kind, List.of()).stream().filter(c -> l.columns().indexOf(c) >= 0).forEach(have::add);
        return have;
    }

    public boolean vectors(String kind, String column, List<String> texts, AsOf asOf, com.ash.drishtiplatform.api.VectorSink sink) {
        return vectors(kind, column, texts, asOf, null, sink);
    }

    /**
     * The date's vectors for the keys of {@code range} (a shard of a risk measure, DATA_ARCHITECTURE.md#13-var-sharding-how-it-is-built): a file whose statistics (the first key column's
     * {@code minValues} and {@code maxValues}, its {@code nullCount}) show none of them is not read; the reader checks every row.
     */
    public boolean vectors(String kind, String column, List<String> texts, AsOf asOf, com.ash.drishtiplatform.api.KeyRange range,
            com.ash.drishtiplatform.api.VectorSink sink) {
        if (!vectorColumns(kind).contains(column)) {
            return false;
        }
        Optional<TableSnapshot> l = p.lakeTables.readableLayout(kind, asOf.knownAt());
        if (l.isEmpty()) {
            return true;
        }
        return vectors(kind, l.get(), column, texts, asOf.businessDate(), range, sink);
    }

    /** The refusal of a whole date's vectors while the table carries rows deleted in place: why, and what to do. */
    static com.ash.drishtiplatform.api.error.DrishtiException deletedInPlace(String kind) {
        return new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.SOURCE_FAILED, "the table of " + kind
                + " carries rows deleted in place (Delta deletion vectors or Iceberg delete files), on this date or another: a calculation over a whole date does not"
                + " read it. Write the deletes into its data files (Delta: REORG TABLE ... APPLY (PURGE); Iceberg: rewrite_data_files), then ask again");
    }

    /** As above from one snapshot of the table: what is read with it (the columns of a hot file) is of the same version. */
    boolean vectors(String kind, TableSnapshot l, String column, List<String> texts, LocalDate date, com.ash.drishtiplatform.api.KeyRange range,
            com.ash.drishtiplatform.api.VectorSink sink) {
        Map<String, String> cols = p.lakeTables.promotedColumns(kind, l);
        List<String> physical = new ArrayList<>();
        for (String t : texts) {
            String c = cols.get(t);
            if (c == null) {
                if (l.deletes() && !p.lakeTables.candidates(kind, l, date).isEmpty()) {
                    throw deletedInPlace(kind);                 // asked blind: such a table names no columns ({@link #columnar})
                }
                return false;                                   // a text column the table does not keep: not answerable as columns
            }
            physical.add(c);
        }
        List<LocalDate> dates = p.lakeTables.candidates(kind, l, date);
        if (dates.isEmpty()) {
            return true;
        }
        String keyColumn = range == null || range.columns().isEmpty() ? null : cols.get(range.columns().get(0));
        java.util.function.Predicate<com.ash.drishtiplatform.lake.read.DataFile> keep = keyColumn == null ? f -> true : f -> {
            com.ash.drishtiplatform.lake.read.Bounds b = f.bounds().get(keyColumn);      // statistics by the column's logical name
            return b == null || range.mayHold(b.min(), b.max(), b.nulls() == null || b.nulls() != 0);
        };
        VectorRequest request = VectorRequest.of(dates.get(0), column, physical).keep(keep);
        if (sink instanceof com.ash.drishtiplatform.framework.common.support.VectorReads.Parallel p) {   // the reader allowed several decoders (VectorReads.parallel)
            request = request.parallel(p.options().threads(), p.options().bufferBytes());
        }
        try {
            l.vectors(request, sink::row);
        } catch (IOException | RuntimeException e) {
            throw LakeReads.failure(kind, dates.get(0).toString(), e);
        }
        return true;
    }

    /** The date's Parquet files and the promoted columns, for the pivot engine's direct lake route ({@link LakeDirectFiles}). */
    public Optional<com.ash.drishtiplatform.api.LakeFiles> lakeFiles(String kind, AsOf asOf) {
        return LakeDirectFiles.of(p, kind, asOf);
    }

    public Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, java.util.Collection<String> paths, AsOf asOf) {
        Optional<TableSnapshot> l = p.lakeTables.readableLayout(kind, asOf.knownAt());
        if (l.isEmpty() || l.get().deletes()) {
            return Optional.empty();
        }
        Map<String, String> cols = p.lakeTables.promotedColumns(kind, l.get());
        if (!cols.keySet().containsAll(paths)) {
            return Optional.empty();
        }
        List<LocalDate> dates = p.lakeTables.candidates(kind, l.get(), asOf.businessDate());
        if (dates.isEmpty()) {
            return Optional.empty();                           // a date this table does not hold: another source may
        }
        com.ash.drishtiplatform.api.ColumnSet all;
        try {
            all = columnSet(kind, l.get(), dates.get(0), cols);
        } catch (RuntimeException e) {
            throw LakeReads.failure(kind, dates.get(0).toString(), e);
        }
        Map<String, double[]> nums = new LinkedHashMap<>();
        Map<String, String[]> texts = new LinkedHashMap<>();
        for (String p : paths) {
            if (all.numbers().containsKey(p)) {
                nums.put(p, all.numbers().get(p));
            } else {
                texts.put(p, all.texts().get(p));
            }
        }
        return Optional.of(new com.ash.drishtiplatform.api.ColumnSet(all.ids(), nums, texts, all.businessDate()));
    }

    /**
     * The columns of the rows {@code where} may accept: the date's files that cannot hold one are not read, nor are the other rows of the
     * files read (Lake's read API: {@link com.ash.drishtiplatform.framework.lakehost.WherePushdown}); the whole date from its cache when nothing can be left out.
     */
    public Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, java.util.Collection<String> paths, AsOf asOf,
            List<com.ash.drishtiplatform.api.ScanRequest.Filter> where) {
        if (where == null || where.isEmpty()) {
            return columns(kind, paths, asOf);
        }
        Optional<TableSnapshot> l = p.lakeTables.readableLayout(kind, asOf.knownAt());
        if (l.isEmpty() || l.get().deletes()) {
            return columns(kind, paths, asOf);
        }
        Map<String, String> cols = p.lakeTables.promotedColumns(kind, l.get());
        List<LocalDate> dates = cols.keySet().containsAll(paths) ? p.lakeTables.candidates(kind, l.get(), asOf.businessDate()) : List.of();
        com.ash.drishtiplatform.framework.lakehost.WherePushdown.Plan plan = dates.isEmpty() ? null
                : com.ash.drishtiplatform.framework.lakehost.WherePushdown.plan(l.get(), l.get().day(dates.get(0)).orElse(null), where, cols);
        if (plan == null) {
            return columns(kind, paths, asOf);
        }
        Map<String, ColumnType> types = l.get().columns().types();
        Map<String, String> asks = new LinkedHashMap<>();
        Set<String> numeric = new java.util.HashSet<>();
        for (String p : paths) {
            asks.put(p, cols.get(p));
            if (types.get(cols.get(p)) == ColumnType.DOUBLE && !com.ash.drishtiplatform.framework.common.support.IdText.isIdField(p)) {
                numeric.add(p);                                // as the whole date's read asks it
            }
        }
        try {
            com.ash.drishtiplatform.api.ColumnSet some = p.lakeDocs.pushdown.columns(l.get(), plan, asks, numeric);
            return some == null ? columns(kind, paths, asOf) : Optional.of(some);
        } catch (IOException | RuntimeException e) {
            throw LakeReads.failure(kind, dates.get(0).toString(), e);
        }
    }

    /** Every promoted column of one date, read once and kept (by memory), shared by searches and aggregates. */
    com.ash.drishtiplatform.api.ColumnSet columnSet(String kind, TableSnapshot l, LocalDate date, Map<String, String> cols) {
        return LakeDocs.join(p.columnSets.get(p.lakeTables.key(kind, l, date), k -> {
            Map<String, ColumnType> types = l.columns().types();
            List<ColumnAsk> asks = new ArrayList<>();
            cols.forEach((path, column) -> asks.add(new ColumnAsk(path, column,
                    types.get(column) == ColumnType.DOUBLE && !com.ash.drishtiplatform.framework.common.support.IdText.isIdField(path))));
            ColumnBlock b;
            try {
                b = l.columns(date, asks);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return new com.ash.drishtiplatform.api.ColumnSet(b.ids(), b.numbers(), b.texts(), date == LocalDate.MIN ? null : date);
        }));
    }
}
