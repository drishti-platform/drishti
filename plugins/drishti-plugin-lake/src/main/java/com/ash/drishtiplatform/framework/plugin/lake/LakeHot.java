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

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.BulkRead;
import com.ash.drishtiplatform.api.HotFile;
import com.ash.drishtiplatform.api.BulkRequest;
import com.ash.drishtiplatform.api.engine.Lease;
import com.ash.drishtiplatform.api.hot.HotAccess;
import com.ash.drishtiplatform.api.hot.HotLease;
import com.ash.drishtiplatform.api.hot.HotSpec;
import com.ash.drishtiplatform.api.hot.HotView;
import com.ash.drishtiplatform.framework.common.support.KernelMemory;
import com.ash.drishtiplatform.lake.read.TableSnapshot;
import java.io.IOException;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * The lake plugin's side of the node's hot memory (i12 H7): one target per table ({@code lake-<connector>-<table>}), each built by an
 * {@link ArrowDayBuilder} from the lake read API (so the entry is the same whatever the store), leased by {@link LakeSourcePlugin#bulk}.
 * Registration is lazy (the node's hot memory may start after the plugin) and a date that cannot be hot (a table with deletes, an
 * effective table, a lake in memory, a time-travel read, a date over one mapping, a build that failed) is read cold, through the default
 * answer, so a reader never sees the difference but in speed.
 *
 * <p>Rows are given from a hot file only when it was made from what the table holds of the date now, in the same snapshot the connector names
 * its data version from ({@link LakeTables#dataVersion(String, LocalDate)}): whoever wrote the table, and whether or not this server was told.
 * A file of anything else is not read; its rebuild starts at once and no reader waits for it. The freshness pass is about speed only.
 */
final class LakeHot {
    private final LakeSourcePlugin p;
    private final Map<String, HotSpec> specs = new java.util.concurrent.ConcurrentHashMap<>();       // table -> its one spec (one builder)
    private final Map<String, HotAccess> registered = new java.util.concurrent.ConcurrentHashMap<>(); // table -> the hot memory it is declared to

    /**
     * The most bytes the vectors of one date may take on the heap while its file is written: a quarter of it, for the warm-up builds two at a time.
     * A vector column beyond that is read cold. The tests set a small one.
     */
    volatile long room = KernelMemory.heapBytes() / 4;

    /** The vector rows the builds have taken into memory since the start. */
    final java.util.concurrent.atomic.AtomicLong vectorRows = new java.util.concurrent.atomic.AtomicLong();

    LakeHot(LakeSourcePlugin p) {
        this.p = p;
    }

    /** Ends the read of a vector column that does not fit, at the first row that shows it. */
    private static final class TooLarge extends RuntimeException {
        private static final long serialVersionUID = 1L;

        TooLarge() {
            super("more than a hot file takes", null, false, false);
        }
    }

    /** The targets this connector has declared so far (registration is lazy: none until a table is first read hot). */
    Set<String> targets() {
        return registered.keySet().stream().map(specs::get).map(HotSpec::target).collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    /** A reason of the hot memory about one target: {@code <target>: ...} or {@code <target> unchecked since ...}; a node-wide reason never has this form. */
    private static final Pattern OF_A_TARGET = Pattern.compile("^[a-z0-9][a-z0-9._-]*(:| unchecked since )");

    /**
     * Of the hot memory's reasons, those this connector reports: the ones about its own {@code targets} and the node-wide ones, never another's target's
     * (its reads are not affected); none when it has declared no target (it reads cold anyway).
     */
    static List<String> own(Set<String> targets, List<String> reasons) {
        if (targets.isEmpty()) {
            return List.of();
        }
        return reasons.stream().filter(r -> targets.stream().anyMatch(t -> r.startsWith(t + ":") || r.startsWith(t + " ")) || !OF_A_TARGET.matcher(r).find()).toList();
    }

    static String targetOf(String connector, String kind) {
        return "lake-" + clean(connector) + "-" + clean(kind);
    }

    private static String clean(String s) {
        String t = s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        return t.isEmpty() ? "x" : t;
    }

    /** The hot answer, or empty when this request is read cold. */
    Optional<BulkRead> bulk(BulkRequest r) {
        if (p.memoryOnly || r.asOf() == null || r.asOf().knownAt() != null || !p.context.hot().isPresent()) {
            return Optional.empty();
        }
        String kind = r.kind();
        try {
            Day now = eligible(kind, r.asOf());
            if (now == null) {
                return Optional.empty();
            }
            LocalDate date = now.date();
            HotAccess hot = p.context.hot().get();
            String target = register(hot, kind);
            if (cold(hot, target, date)) {
                return Optional.empty();
            }
            HotLease lease = current(hot, target, kind, now);
            if (lease == null) {
                return Optional.empty();
            }
            boolean ok = false;
            try {
                if (!(lease.view(HotView.class) instanceof ArrowDayBuilder.Mapped day)) {
                    return Optional.empty();
                }
                AtomicBoolean open = new AtomicBoolean(true);
                Lease held = new Lease() {
                    @Override
                    public String version() {
                        return lease.stamp().inputsDigest();
                    }

                    @Override
                    public boolean open() {
                        return open.get();
                    }
                };
                for (String c : r.columns()) {
                    if (!day.numberPaths().contains(c) && !day.textPaths().contains(c)) {
                        return Optional.empty();
                    }
                }
                for (String v : r.vectorColumns()) {
                    if (!day.vectorNames().contains(v)) {
                        return Optional.empty();
                    }
                }
                Map<String, Object> vectors = new LinkedHashMap<>();
                for (String v : r.vectorColumns()) {
                    vectors.put(v, day.vectors(v, held));
                }
                BulkRead out = new BulkRead(day.columns(r.columns(), held), vectors, BulkRead.ID_COLUMN, date, null, Map.of(), lease.stamp(), () -> {
                    open.set(false);
                    lease.close();
                });
                ok = true;
                return Optional.of(out);
            } finally {
                if (!ok) {
                    lease.close();
                }
            }
        } catch (IOException | RuntimeException e) {
            LakeSourcePlugin.LOG.warn("hot {} {}: read cold ({})", kind, r.asOf().businessDate(), e.toString());
            return Optional.empty();
        }
    }

    /** The hot day's mapped file (holding the entry until released), or empty when it is read cold: the one route to the file. */
    Optional<HotFile> mappedFile(BulkRequest r) {
        if (p.memoryOnly || r.asOf() == null || r.asOf().knownAt() != null || !p.context.hot().isPresent()) {
            return Optional.empty();
        }
        try {
            Day now = eligible(r.kind(), r.asOf());
            if (now == null) {
                return Optional.empty();
            }
            HotAccess hot = p.context.hot().get();
            String target = register(hot, r.kind());
            if (cold(hot, target, now.date())) {
                return Optional.empty();
            }
            HotLease lease = current(hot, target, r.kind(), now);
            if (lease == null) {
                return Optional.empty();
            }
            boolean ok = false;
            try {
                if (!(lease.view(HotView.class) instanceof ArrowDayBuilder.Mapped day) || day.file() == null
                        || !day.numberPaths().containsAll(r.columns().stream().filter(c -> !day.textPaths().contains(c)).toList())
                        || !day.vectorNames().containsAll(r.vectorColumns())) {
                    return Optional.empty();
                }
                ok = true;
                return Optional.of(new HotFile(day.file(), java.util.Set.copyOf(day.numberPaths()), java.util.Set.copyOf(day.textPaths()),
                        java.util.Set.copyOf(day.vectorNames()), day.rows(), now.date(), lease.stamp(), lease::close));
            } finally {
                if (!ok) {
                    lease.close();
                }
            }
        } catch (IOException | RuntimeException e) {
            LakeSourcePlugin.LOG.warn("hot {} {}: no mapped file ({})", r.kind(), r.asOf().businessDate(), e.toString());
            return Optional.empty();
        }
    }

    /** True when {@link #mappedFile} has a built file to open for the date; builds and warms no date. */
    boolean ready(String kind, AsOf asOf) {
        if (p.memoryOnly || asOf == null || asOf.knownAt() != null || !p.context.hot().isPresent()) {
            return false;
        }
        try {
            Day now = eligible(kind, asOf);
            if (now == null) {
                return false;
            }
            HotAccess hot = p.context.hot().get();
            String target = register(hot, kind);
            return !(hot instanceof com.ash.drishtiplatform.framework.common.support.HotColdDates w) || w.built(target, now.date());
        } catch (RuntimeException e) {
            LakeSourcePlugin.LOG.warn("hot {} {}: not ready ({})", kind, asOf.businessDate(), e.toString());
            return false;
        }
    }

    /** The date that answers a read, in the snapshot of its table the read found. */
    private record Day(LocalDate date, TableSnapshot table) {}

    /** A rebuild asked for because a reader found the file older than its table: for which inputs, and when. */
    private record Renewal(String digest, long at) {}

    /** The last rebuild asked for per target and date; taken out when it is done. */
    private final Map<String, Renewal> renewals = new java.util.concurrent.ConcurrentHashMap<>();

    /** How long a rebuild for the same inputs is not asked for again (one that failed: health names the date and why). */
    static final long RENEW_PAUSE_NANOS = java.time.Duration.ofMinutes(1).toNanos();

    /**
     * The hot entry of the day when it was made from what the table holds of it in that snapshot, held for the reader; null when it is of another
     * state: the reader goes to the lake and the entry is made again behind it.
     */
    private HotLease current(HotAccess hot, String target, String kind, Day now) throws IOException {
        String digest = specs.get(kind).builder().inputsDigest(new com.ash.drishtiplatform.api.hot.HotInputs(target, now.date(), stamps(kind, now.table(), now.date()), Map.of()));
        HotLease lease = hot.lease(target, now.date());
        if (digest.equals(lease.stamp().inputsDigest())) {
            return lease;
        }
        lease.close();
        renew(hot, target, now.date(), digest);
        return null;
    }

    /** Has the date made again, once for these inputs however many readers ask. */
    private void renew(HotAccess hot, String target, LocalDate date, String digest) {
        String key = target + " " + date;
        Renewal mine = new Renewal(digest, System.nanoTime());
        if (renewals.compute(key, (k, was) -> was != null && was.digest().equals(digest) && mine.at() - was.at() < RENEW_PAUSE_NANOS ? was : mine) != mine) {
            return;
        }
        hot.warm(target, date).whenComplete((stamp, failed) -> {
            if (failed == null) {
                renewals.remove(key, mine);
            }
        });
    }

    /** A date older than the window is read through the lake, and no file is written for it. */
    private static boolean cold(HotAccess hot, String target, LocalDate date) {
        return hot instanceof com.ash.drishtiplatform.framework.common.support.HotColdDates w && w.cold(target, date);
    }

    /** Declares the targets of the tables {@code wanted} accepts (the target, the kind), so their window is warm before the first read. */
    void declare(java.util.function.BiPredicate<String, String> wanted) {
        if (p.context == null || p.memoryOnly || p.context.hot().isEmpty()) {
            return;
        }
        HotAccess hot = p.context.hot().get();
        for (String kind : List.copyOf(p.promoted.keySet())) {
            if (wanted.test(targetOf(p.sourceName == null ? "lake" : p.sourceName, kind), kind)) {
                register(hot, kind);
            }
        }
    }

    /** The tables read cold because they carry deletes, named in the log once. */
    private final java.util.Set<String> withDeletes = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Whether the table carries rows deleted in place on any date: it is read through the lake, all of it, until its deletes are written into its files. */
    private boolean deletes(String kind, TableSnapshot l) {
        if (!l.deletes()) {
            withDeletes.remove(kind);
            return false;
        }
        if (withDeletes.add(kind)) {
            LakeSourcePlugin.LOG.info("{}: {} carries rows deleted in place (deletion vectors or delete files): every date of it is read from the lake, not from hot memory, until the table is compacted", p.sourceName, kind);
        }
        return true;
    }

    /** The dates of a table the window counts: none for a table that is read cold by design; empty when its layout cannot be read now. */
    private Optional<java.util.Set<LocalDate>> held(String kind) {
        if (!p.promoted.containsKey(kind) || "effective".equals(p.modes.get(kind))) {
            return Optional.of(Set.of());
        }
        return p.lakeTables.readableLayout(kind, null).map(l -> deletes(kind, l) ? Set.<LocalDate>of() : new java.util.TreeSet<>(l.dates()));
    }

    /** The partition date that answers {@code asOf}, with the snapshot that says so, when the table can be hot; else null. */
    private Day eligible(String kind, AsOf asOf) {
        if (!p.promoted.containsKey(kind) || "effective".equals(p.modes.get(kind))) {
            return null;
        }
        Optional<TableSnapshot> l = p.lakeTables.readableLayout(kind, null);
        if (l.isEmpty() || deletes(kind, l.get())) {
            return null;
        }
        List<LocalDate> dates = p.lakeTables.candidates(kind, l.get(), asOf.businessDate());
        return dates.isEmpty() ? null : new Day(dates.get(0), l.get());
    }

    /** Declares the table's target to {@code hot} (once per hot memory: the spec and its builder are made once and re-declared only to another node). */
    private String register(HotAccess hot, String kind) {
        HotSpec spec = specs.computeIfAbsent(kind, this::spec);
        if (registered.put(kind, hot) != hot) {
            hot.register(spec);
        }
        return spec.target();
    }

    private TableSnapshot snapshot(String kind) throws IOException {
        return p.lakeTables.readableLayout(kind, null).orElseThrow(() -> new IOException(kind + " has no readable layout"));
    }

    /** What a date of one snapshot is made of: its files, the columns, the deletes. */
    private Map<String, String> stamps(String kind, TableSnapshot l, LocalDate date) {
        java.security.MessageDigest md = com.ash.drishtiplatform.tools.codec.Hashes.sha256();
        var key = p.lakeTables.key(kind, l, date);
        com.ash.drishtiplatform.tools.codec.Hashes.update(md, key.dayStamp() + "|" + key.schema() + "|");
        return Map.of(kind, com.ash.drishtiplatform.tools.codec.Hashes.hex(md).substring(0, 24));
    }

    private HotSpec spec(String kind) {
        String target = targetOf(p.sourceName == null ? "lake" : p.sourceName, kind);
        return new HotSpec(target, "lake", List.of(kind), new ArrowDayBuilder(kind, new ArrowDayBuilder.Host() {
            @Override
            public Map<String, String> dayStamps(LocalDate date) throws IOException {
                return stamps(kind, snapshot(kind), date);
            }

            @Override
            public Optional<java.util.Set<LocalDate>> heldDates() {
                return held(kind);
            }

            @Override
            public ArrowDayBuilder.Day read(LocalDate date, Map<String, String> stamps) throws IOException {
                TableSnapshot l = snapshot(kind);                  // the one snapshot this file is made of: its columns and its vectors
                if (!stamps(kind, l, date).equals(stamps)) {
                    throw new IOException(kind + " " + date + " changed before it was read");
                }
                if (l.deletes()) {
                    throw new IOException(kind + " holds deleted rows: it is read cold");
                }
                Map<String, String> cols = p.lakeTables.promotedColumns(kind, l);
                var all = p.lakeBulk.columnSet(kind, l, date, cols);
                Map<String, Integer> at = new HashMap<>();
                for (int i = 0; i < all.ids().length; i++) {
                    at.putIfAbsent(all.ids()[i], i);
                }
                Map<String, double[][]> vectors = new LinkedHashMap<>();
                Map<String, ArrowDayBuilder.Needs> cold = new LinkedHashMap<>();
                long most = room;
                long taken = 0;
                for (String v : p.lakeBulk.vectorColumns(kind, l)) {
                    double[][] rows = new double[all.ids().length][];
                    long before = taken;
                    // what the column needs: the date's rows at the widest vector seen, known at the first one, before any is kept
                    ArrowDayBuilder.Needs[] needs = {new ArrowDayBuilder.Needs(0, taken)};
                    boolean done;
                    try {
                        done = p.lakeBulk.vectors(kind, l, v, List.of(), date, null, (id, values, length, texts) -> {
                            long bytes = Math.max(needs[0].column(), (long) length * rows.length * Double.BYTES);
                            needs[0] = new ArrowDayBuilder.Needs(bytes, before + bytes);
                            if (!needs[0].fit(most)) {
                                throw new TooLarge();
                            }
                            Integer to = at.get(id);
                            if (to != null && length >= 0) {
                                rows[to] = java.util.Arrays.copyOf(values, length);
                                vectorRows.incrementAndGet();
                            }
                        });
                    } catch (RuntimeException e) {
                        if (needs[0].fit(most)) {
                            throw e;
                        }
                        cold.put(v, needs[0]);
                        continue;
                    }
                    if (done) {
                        vectors.put(v, rows);
                        taken = needs[0].date();
                    }
                }
                return new ArrowDayBuilder.Day(all.ids(), all.numbers(), all.texts(), vectors, cold);
            }

            @Override
            public long room() {
                return room;
            }
        }), java.util.OptionalInt.empty(), java.util.OptionalInt.empty(), false);
    }
}
