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
package com.ash.drishtiplatform.framework.enginehost;

import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.engine.BatchSink;
import com.ash.drishtiplatform.api.engine.Control;
import com.ash.drishtiplatform.api.engine.Descriptor;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineException.Kind;
import com.ash.drishtiplatform.api.engine.Filter;
import com.ash.drishtiplatform.api.engine.GroupScan;
import com.ash.drishtiplatform.api.engine.InputTable;
import com.ash.drishtiplatform.api.engine.Inputs;
import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.api.engine.Scan;
import com.ash.drishtiplatform.api.engine.VectorScan;
import com.ash.drishtiplatform.api.engine.VectorSink;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

/**
 * A session's inputs (engine specification 5.2), read through the host's {@link KindData} (EN-40) for one snapshot and, per viewer, as one
 * caller: the site's column map applied (the engine sees the contract's names), the caller's row rule on each kind and the site's
 * {@code where} applied before delivery, masked fields delivered as null. Columns are read once per session as arrays by reference
 * ({@link ColumnBatch}); a grouped scan is answered here, after the rules ({@link GroupedScan}). A kind the caller may not open is not
 * present for them. Scans stop between batches when the request is cancelled.
 */
final class LakeInputs implements Inputs {


    /** A cancellation point. */
    @FunctionalInterface
    interface Check {
        void run() throws EngineException;
    }

    /**
     * The control of the request running on this thread (bound around each call into the engine: a scoped value, Java 25), for scans
     * to stop when it is cancelled.
     */
    static final ScopedValue<Control> CURRENT = ScopedValue.newInstance();

    private final Descriptor descriptor;
    private final Map<String, InputBinder.Bound> bound;
    private final KindData data;
    private final ViewerAccess viewer;
    private final LocalDate date;
    private final Map<String, RowRule> wheres;
    private final AtomicLong rowsIn;
    /** The caller's node grants on this engine (null: its file names none); a lease of the host's whole file needs null or all. */
    private final com.ash.drishtiplatform.api.engine.Visibility.Grants grants;
    /** {@code drishti.engine-lib.lease-several-dates}: an input of several dates may be leased as one file a date (off as shipped). */
    private final boolean severalDates;
    private final Map<String, Table> tables = new ConcurrentHashMap<>();
    /** Told when a read finds an input at another version than the session's stamp names (the host marks the session stale). */
    private volatile Runnable moved = () -> { };

    /**
     * @param viewer the caller (per-viewer isolation), or null for a shared session (no caller's rule applied; the engine filters by the
     *     request's visibility)
     * @param wheres each input's compiled {@code where}, by input name
     * @param rowsIn counts the rows delivered (the host's stats)
     * @param grants the caller's node grants on the engine ({@link NodeGrants#of}), null when its file names none or the session is shared
     *     (invariant: a shared session, viewer null, reads every row and holds no grants, so its lease is allowed; each request's visibility
     *     carries its caller's filters and grants to the engine)
     * @param severalDates whether an input of several dates may be leased ({@code drishti.engine-lib.lease-several-dates})
     */
    LakeInputs(Descriptor descriptor, Map<String, InputBinder.Bound> bound, KindData data, ViewerAccess viewer, LocalDate date,
            Map<String, RowRule> wheres, AtomicLong rowsIn, com.ash.drishtiplatform.api.engine.Visibility.Grants grants, boolean severalDates) {
        this.descriptor = descriptor;
        this.bound = bound;
        this.data = data;
        this.viewer = viewer;
        this.date = date;
        this.wheres = wheres;
        this.rowsIn = rowsIn;
        this.grants = grants;
        this.severalDates = severalDates;
    }

    /** {@code r} runs when a read finds an input moved past the version this session's stamp names. */
    void onMoved(Runnable r) {
        moved = r == null ? () -> { } : r;
    }

    /** A read this session was refused (its input moved past the version its stamp names), or null. */
    private volatile EngineException refused;

    /**
     * The refusal of a read in this session, kept for the host: an engine may read an input through {@code present()} or
     * {@code columns()}, which cannot throw, and would take the refusal for an absent input; the host turns it into the ask's own
     * refusal ({@code ENG-5025}, "preparing") and closes the session instead of serving or keeping that answer.
     */
    EngineException refused() {
        return refused;
    }

    /** The stage word of a refusal of a read whose input moved past the session's stamp (and the words that say so). */
    static final String NEW_VERSION = "a new version of ";
    private static final String SINCE_OPENED = " since the session opened: its new version is being prepared";

    /**
     * True when {@code e} is this host's refusal of a read whose input moved past the version the session opened on ({@code ENG-5025}):
     * a session of the new version answers, so the ask may be made once more. A preparation of a snapshot, or any other refusal, is not.
     */
    static boolean movedSinceOpened(EngineException e) {
        if (e == null || !"ENG-5025".equals(e.code())) {
            return false;
        }
        String stage = e.detail() == null ? null : e.detail().get("stage");
        return stage != null && stage.startsWith(NEW_VERSION) || e.getMessage() != null && e.getMessage().contains(SINCE_OPENED);
    }

    private EngineException refuse(EngineException e) {
        refused = e;
        return e;
    }

    /** The version word of a source that names no version: an answer stamped with it is never kept (two contents could share it). */
    static final String UNKNOWN = "?";

    /**
     * True when any input stamp of {@code stamps} has a kind whose source named no version ({@link #UNKNOWN}): such a stamp cannot tell
     * two contents apart, so nothing is kept or served from the answer cache under it.
     */
    static boolean unversioned(Map<String, String> stamps) {
        for (String st : stamps.values()) {
            for (String part : st.split(";")) {
                int eq = part.indexOf('=');
                String v = eq < 0 ? part : part.substring(eq + 1);
                if (v.equals(UNKNOWN) || v.endsWith(":" + UNKNOWN)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public Set<String> names() {
        return descriptor.inputs().keySet();
    }

    @Override
    public InputTable table(String name) {
        Descriptor.Input in = descriptor.inputs().get(name);
        if (in == null) {
            throw new IllegalArgumentException(name + " is not an input of " + descriptor.id() + "; its inputs are " + descriptor.inputs().keySet());
        }
        return tables.computeIfAbsent(name, n -> new Table(n, in, bound.get(n), in.columns()));
    }

    @Override
    public InputTable table(String input, String table) {
        Descriptor.Input in = descriptor.inputs().get(input);
        if (in == null || !in.open()) {
            throw new IllegalArgumentException(input + " is not an open input of " + descriptor.id());
        }
        InputBinder.Bound b = bound.get(input);
        InputBinder.Bound one = new InputBinder.Bound(input, in.contract(), List.of(table), 0, "named by the request",
                b == null ? Map.of() : b.columns(), b == null ? null : b.where());
        return tables.computeIfAbsent(input + ":" + table, n -> new Table(input + ":" + table, in, one, List.of()));
    }

    /** The stamps of the tables read so far and of every bound input: what the answer's stamp names (input, or input:table, to stamp). */
    SortedMap<String, String> stamps() {
        SortedMap<String, String> out = new TreeMap<>();
        for (String name : descriptor.inputs().keySet()) {
            if (!descriptor.inputs().get(name).open()) {
                out.put(name, table(name).stamp());
            }
        }
        tables.forEach((k, t) -> {
            if (k.contains(":")) {
                out.put(k, t.stamp());
            }
        });
        return out;
    }

    /**
     * The stamps the bound inputs would have if read now (the sources' data versions, composed without reading a row): what the host's
     * data-version look compares with {@link #stamps()}, which stay fixed for the session (ENGINE_SPEC 5.2 rule 8).
     */
    SortedMap<String, String> currentStamps() {
        SortedMap<String, String> out = new TreeMap<>();
        for (String name : descriptor.inputs().keySet()) {
            if (!descriptor.inputs().get(name).open()) {
                out.put(name, ((Table) table(name)).composedStamp());
            }
        }
        tables.forEach((k, t) -> {
            if (k.contains(":")) {
                out.put(k, t.composedStamp());
            }
        });
        return out;
    }

    private static void check() throws EngineException {
        Control c = CURRENT.isBound() ? CURRENT.get() : null;
        if (c != null) {
            c.check();
        }
    }

    /** One input's rows for the snapshot, as the caller may read them. */
    private final class Table implements InputTable {

        private final String name;
        private final Descriptor.Input input;
        private final InputBinder.Bound bound;
        private final List<String> declared;
        private final List<String> kinds;
        /** The rows while a scan reads them; released when it ends (ENGINE_SPEC 5.2 rule 9: the source's column cache is the one copy). */
        private volatile Loaded loaded;
        /** What a read showed, kept without the rows: whether the input is there, its columns and row count. */
        private volatile Shape shape;
        /** The input's stamp, composed from the sources' data versions without reading a row, fixed once taken (5.2 rule 8). */
        private volatile String stamp;

        Table(String name, Descriptor.Input input, InputBinder.Bound bound, List<String> declared) {
            this.name = name;
            this.input = input;
            this.bound = bound;
            this.declared = declared;
            List<String> k = bound == null ? List.of() : bound.kinds();
            this.kinds = viewer == null ? k : k.stream().filter(viewer::mayOpen).toList();   // a kind the caller may not open is not there for them
        }

        /** The rows read once: every contract column by its name, the rows the rules let through. */
        private record Loaded(Map<String, ColumnBatch.Column> columns, int size, int[] visible, String stamp, boolean present) {

            int count() {
                return visible == null ? size : visible.length;
            }
        }

        /** A read's outline: kept after its rows are released. */
        private record Shape(boolean present, Set<String> columns, int count) {}

        private RowRule rule(String kind) {
            return viewer == null ? RowRule.ALL : viewer.rows(kind);
        }

        private RowRule where() {
            return wheres.getOrDefault(input.open() ? name.substring(0, name.indexOf(':')) : name, RowRule.ALL);
        }

        private Loaded load() throws EngineException {
            if (!input.open()) {
                Loaded l = loaded;
                if (l == null) {
                    synchronized (this) {
                        l = loaded;
                        if (l == null) {
                            l = read(declared);
                            loaded = l;
                            shape = new Shape(l.present(), l.columns().keySet(), l.count());
                        }
                    }
                }
                return l;
            }
            return null;
        }

        /** An open input's columns, read for one scan (never kept: 5.2 rule 9). */
        private Loaded openLoad(List<String> columns) throws EngineException {
            return read(List.copyOf(new TreeSet<>(columns)));
        }

        /**
         * True when the engine declares the input not per date ({@code per: []}: an official-records history, the desk P&amp;L, a
         * parameter file by version) and the binding reads it plainly: every date the kind holds is read, the engine selects by date.
         */
        private boolean whole() {
            return input.per() != null && input.per().isEmpty() && !bound.onOrBefore() && bound.field() == null;
        }

        /**
         * Reads {@code contractColumns} at one version: the sources' versions are taken before and after the read and the read is made
         * again while they differ (a commit between), so the rows are exactly the version the stamp names. When the session's stamp is
         * fixed already and the version read is another, the input has moved since the session opened: the host is told (the session is
         * stale) and the read refused as "preparing", never served under the old stamp.
         */
        private Loaded read(List<String> contractColumns) throws EngineException {
            for (int attempt = 0; ; attempt++) {
                String before = versions();
                Loaded l = readOnce(contractColumns, before);
                String after = versions();
                if (before.equals(after)) {
                    verify(before);
                    return l;
                }
                if (attempt == 2) {
                    throw movedWhileReading(before, after);
                }
            }
        }

        /** The read is of {@code version}; it must be the one the session's stamp names, once that is fixed. */
        private void verify(String version) throws EngineException {
            String fixed = stamp;
            if (fixed != null && !fixed.equals(version)) {
                moved.run();
                throw refuse(new EngineException("ENG-5025", Kind.UNAVAILABLE, name + " moved from " + fixed + " to " + version
                        + " since the session opened: its new version is being prepared; ask again in a few seconds",
                        Map.of("input", name, "stage", NEW_VERSION + name, "retry-after-seconds", "2"), null));
            }
        }

        private EngineException movedWhileReading(String before, String after) {
            moved.run();
            return refuse(new EngineException("ENG-5025", Kind.UNAVAILABLE, name + " kept changing while it was read (" + before + " to " + after
                    + "): its new version is being prepared; ask again in a few seconds",
                    Map.of("input", name, "stage", NEW_VERSION + name, "retry-after-seconds", "2"), null));
        }

        private Loaded readOnce(List<String> contractColumns, String version) throws EngineException {
            if (kinds.isEmpty()) {
                return new Loaded(Map.of(), 0, null, "absent", false);
            }
            RowRule where = where();
            List<ColumnSet> sets = new ArrayList<>();
            List<RowRule> rules = new ArrayList<>();
            for (String kind : kinds) {
                check();
                RowRule rule = rule(kind);
                Set<String> paths = new LinkedHashSet<>();
                for (String c : contractColumns) {
                    if (!c.equals(input.vector())) {                   // the vector column is read with vectors(), never as a column
                        paths.add(bound.column(c));
                    }
                }
                paths.addAll(rule.fields());
                paths.addAll(where.fields());
                java.util.NavigableSet<LocalDate> held = whole() ? data.dates(kind).orElse(null) : null;
                if (held != null && !held.isEmpty()) {                 // per: [] (not per date): every date the kind holds, oldest first
                    for (LocalDate d : held) {
                        check();
                        Optional<ColumnSet> set = data.columns(kind, paths, d);
                        if (set.isPresent()) {
                            sets.add(set.get());
                            rules.add(rule);
                        }
                    }
                    continue;
                }
                Optional<ColumnSet> set = bound.onOrBefore() || bound.field() != null
                        ? data.columns(kind, paths, date, bound.onOrBefore(), bound.field()) : data.columns(kind, paths, date);
                if (set.isPresent()) {
                    sets.add(set.get());
                    rules.add(rule);
                }
            }
            if (sets.isEmpty()) {
                return new Loaded(Map.of(), 0, null, version, false);
            }
            ColumnSet all = ColumnSet.concat(sets);
            int size = all.size();
            int[] visible = null;
            boolean filtered = !where.all() || rules.stream().anyMatch(r -> !r.all());
            if (filtered) {
                int[] keep = new int[size];
                int n = 0;
                int offset = 0;
                for (int s = 0; s < sets.size(); s++) {
                    RowRule rule = rules.get(s);
                    int end = offset + sets.get(s).size();
                    for (int i = offset; i < end; i++) {
                        int row = i;
                        Function<String, Object> value = p -> all.value(p, row);
                        if ((rule.all() || rule.test(value)) && (where.all() || where.test(value))) {
                            keep[n++] = i;
                        }
                    }
                    offset = end;
                }
                visible = Arrays.copyOf(keep, n);
            }
            Map<String, ColumnBatch.Column> cols = new LinkedHashMap<>();
            String idKey = input.key().size() == 1 ? input.key().get(0) : null;
            for (String c : contractColumns) {
                String path = bound.column(c);
                boolean masked = viewer != null && (viewer.masked(path) || viewer.masked(c));
                if (all.numbers().containsKey(path)) {
                    cols.put(c, new ColumnBatch.Column(all.numbers().get(path), null, null, masked));
                } else if (all.texts().containsKey(path)) {
                    cols.put(c, new ColumnBatch.Column(null, all.texts().get(path), null, masked));
                } else if (all.mixed().containsKey(path)) {
                    cols.put(c, new ColumnBatch.Column(null, null, all.mixed().get(path), masked));
                } else if (c.equals(idKey)) {
                    cols.put(c, new ColumnBatch.Column(null, all.ids(), null, masked));   // the key is the entity's id
                }
            }
            return new Loaded(java.util.Collections.unmodifiableMap(cols), size, visible, version, true);
        }

        @Override
        public String name() {
            return name;
        }

        /** The outline of the input, read once (the rows then released unless a scan holds them). */
        private Shape shape() throws EngineException {
            Shape s = shape;
            if (s == null) {
                load();
                s = shape;
            }
            return s;
        }

        /** Releases the rows a finished scan read: a later scan reads the source again (the kernel's column cache is the one copy). */
        private void release() {
            loaded = null;
        }

        @Override
        public boolean present() {
            try {
                return input.open() ? !kinds.isEmpty() && kinds.stream().anyMatch(data::serves) : shape().present();
            } catch (EngineException e) {
                return false;
            }
        }

        @Override
        public Set<String> columns() {
            try {
                if (input.open()) {                                    // the caller names the columns: asked, not listed (OpenColumns)
                    return new OpenColumns(c -> kinds.stream().anyMatch(k -> data.serves(k) && (data.columnar(k).isEmpty() || data.columnar(k).contains(c))));
                }
                Shape l = shape();
                if (!l.present()) {
                    return Set.of();
                }
                LinkedHashSet<String> cols = new LinkedHashSet<>(l.columns());
                if (input.vector() != null) {
                    cols.add(input.vector());                          // read with vectors(); there when the table is
                }
                return java.util.Collections.unmodifiableSet(cols);
            } catch (EngineException e) {
                return Set.of();
            }
        }

        @Override
        public String stamp() {
            if (input.open()) {
                return versions();
            }
            String s = stamp;
            if (s == null) {
                synchronized (this) {
                    s = stamp;
                    if (s == null) {
                        s = composedStamp();
                        stamp = s;
                    }
                }
            }
            return s;
        }

        /** The stamp the input would have now: {@link #versions()}. */
        private String composedStamp() {
            return versions();
        }

        /**
         * The input's version from the sources' data versions alone, without reading a row (one form for a read and for a look): per kind
         * its version on the date, {@link #UNKNOWN} when the source names none; for an input read across dates the table's own version
         * (any date's commit moves it: a corrected older date is a new stamp), or, when the source names no table version, the count of
         * dates and the newest one's version; {@code absent} when no kind is bound (or the caller may open none).
         */
        private String versions() {
            if (kinds.isEmpty()) {
                return "absent";
            }
            StringBuilder out = new StringBuilder();
            for (String kind : kinds) {
                out.append(out.length() == 0 ? "" : ";").append(kind).append('=');
                java.util.NavigableSet<LocalDate> held = !input.open() && whole() ? data.dates(kind).orElse(null) : null;
                if (held != null && !held.isEmpty()) {
                    Optional<String> table = data.stamp(kind, null);
                    out.append(table.isPresent() ? "table:" + table.get()
                            : held.size() + " dates to " + held.last() + ':' + data.stamp(kind, held.last()).orElse(UNKNOWN));
                } else {
                    out.append(data.stamp(kind, date).orElse(UNKNOWN));
                }
            }
            return out.toString();
        }

        @Override
        public long rows() {
            Shape l = shape;
            return l == null ? -1 : l.count();
        }

        private Loaded forScan(List<String> columns) throws EngineException {
            if (!input.open()) {
                for (String c : columns) {
                    if (!declared.contains(c)) {
                        throw new EngineException("ENG-2003", Kind.REFUSED, c + " is not a declared column of " + name + "; it declares " + declared);
                    }
                }
                return load();
            }
            return openLoad(columns);
        }

        @Override
        public void scan(Scan scan, BatchSink sink) throws EngineException {
            try {
                scanLoaded(forScan(scan.columns()), scan, sink);
            } finally {
                release();
            }
        }

        private void scanLoaded(Loaded l, Scan scan, BatchSink sink) throws EngineException {
            if (!l.present()) {
                return;
            }
            int[] rows = narrowed(l, scan.where());
            int total = rows == null ? l.size() : rows.length;
            int size = scan.batchRows() <= 0 ? 4_096 : scan.batchRows();
            ColumnBatch b = new ColumnBatch(l.columns(), scan.columns());
            if (rows == null && total <= size) {
                b.at(null, total);                                   // the whole input in one batch: the reader's arrays, by reference
                sink.batch(b);
                rowsIn.addAndGet(total);
                return;
            }
            int[] all = rows;
            if (all == null) {
                all = new int[total];
                Arrays.setAll(all, i -> i);
            }
            int[] window = new int[Math.min(size, Math.max(total, 1))];
            for (int from = 0; from < total; from += size) {
                check();
                int n = Math.min(size, total - from);
                System.arraycopy(all, from, window, 0, n);
                b.at(window, n);
                sink.batch(b);
                rowsIn.addAndGet(n);
            }
        }

        /** The rows of {@code l} the scan's own filter (over scope columns) lets through; null: every visible row is every row. */
        private int[] narrowed(Loaded l, Filter where) {
            if (where == null || where instanceof Filter.All) {
                return l.visible();
            }
            int n = l.count();
            int[] keep = new int[n];
            int k = 0;
            for (int i = 0; i < n; i++) {
                int row = l.visible() == null ? i : l.visible()[i];
                if (where.test(c -> l.columns().getOrDefault(c, ColumnBatch.Column.ABSENT).text(row))) {
                    keep[k++] = row;
                }
            }
            return Arrays.copyOf(keep, k);
        }

        @Override
        public void vectors(VectorScan scan, VectorSink sink) throws EngineException {
            if (input.vector() == null || !input.vector().equals(scan.column())) {
                throw new EngineException("ENG-2003", Kind.REFUSED, scan.column() + " is not the vector column of " + name);
            }
            String version = versions();
            verify(version);                                           // the vectors of the version the session's stamp names
            RowRule where = where();
            List<String> asked = scan.texts();
            for (String kind : kinds) {
                check();
                RowRule rule = rule(kind);
                List<String> texts = new ArrayList<>();
                Set<String> held = data.columnar(kind);
                // a text the source does not keep as a column is not asked (the vectors then come by column, the text reads as null;
                // a key column the source keeps as the entity's id is the row's id)
                asked.forEach(c -> texts.add(held.isEmpty() || held.contains(bound.column(c)) ? bound.column(c) : "\u0000absent:" + c));
                Set<String> extra = new LinkedHashSet<>(rule.fields());
                extra.addAll(where.fields());
                scan.where().columns().forEach(c -> extra.add(bound.column(c)));
                extra.removeAll(texts);
                texts.addAll(extra);
                Map<String, Integer> at = new LinkedHashMap<>();
                for (int i = 0; i < texts.size(); i++) {
                    at.putIfAbsent(texts.get(i), i);
                }
                String[] out = new String[asked.size()];
                boolean[] masked = new boolean[asked.size()];
                for (int i = 0; i < asked.size(); i++) {
                    masked[i] = viewer != null && (viewer.masked(bound.column(asked.get(i))) || viewer.masked(asked.get(i)));
                }
                List<String> readable = texts.stream().filter(t -> !t.startsWith("\u0000absent:")).toList();
                int[] slot = new int[texts.size()];
                for (int i = 0, r = 0; i < texts.size(); i++) {
                    slot[i] = texts.get(i).startsWith("\u0000absent:") ? -1 : r++;
                }
                try {
                    data.vectors(kind, bound.column(scan.column()), readable, date, (id, values, length, got) -> {
                        String[] row = new String[texts.size()];
                        for (int i = 0; i < row.length; i++) {
                            row[i] = slot[i] < 0 ? null : got[slot[i]];
                        }
                        Function<String, Object> value = p -> {
                            Integer i = at.get(p);
                            return i == null ? null : row[i];
                        };
                        if (!rule.all() && !rule.test(value) || !where.all() && !where.test(value)
                                || !scan.where().test(c -> (String) value.apply(bound.column(c)))) {
                            return;
                        }
                        for (int i = 0; i < out.length; i++) {
                            out[i] = masked[i] ? null : row[i];
                        }
                        rowsIn.incrementAndGet();
                        sink.row(id, values, length, out);
                    });
                } catch (EngineException e) {
                    throw e;
                } catch (Exception e) {
                    throw new EngineException("ENG-2010", Kind.UNAVAILABLE, kind + " could not be read for " + name + ": " + e.getMessage(), Map.of(), e);
                }
            }
            String after = versions();
            if (!after.equals(version)) {
                throw movedWhileReading(version, after);               // a commit during the read: these rows are of no one version
            }
        }

        /**
         * The hot date's own file, only when this caller may see all of it: one kind of one date, no row rule or site {@code where}, no
         * asked field masked, and every node (node grants absent or {@code all}: a caller limited by grants alone is not handed the rows of
         * other nodes). It holds every row and field of the kind, so any doubt answers empty and the caller's rows are written for the engine
         * instead. Several dates are leased only when {@code drishti.engine-lib.lease-several-dates} is on.
         */
        @Override
        public Optional<MappedInput> mapped(List<String> columns) throws EngineException {
            if (input.open() || kinds.size() != 1 || bound.onOrBefore() || bound.field() != null) {
                return Optional.empty();
            }
            String kind = kinds.get(0);
            if (!rule(kind).all() || !where().all() || NodeGrants.limits(grants)) {
                return Optional.empty();
            }
            for (String c : columns) {
                if (!declared.contains(c) && !c.equals(input.vector())) {
                    throw new EngineException("ENG-2003", Kind.REFUSED, c + " is not a declared column of " + name + "; it declares " + declared);
                }
                if (viewer != null && (viewer.masked(bound.column(c)) || viewer.masked(c))) {
                    return Optional.empty();
                }
            }
            java.util.NavigableSet<LocalDate> held = whole() ? data.dates(kind).orElse(null) : null;
            List<LocalDate> days = held == null || held.isEmpty() ? java.util.Collections.singletonList(date) : List.copyOf(held);
            String idKey = input.key().size() == 1 ? input.key().get(0) : null;
            Set<String> columnar = data.columnar(kind);
            List<String> paths = new ArrayList<>();
            List<String> vectors = new ArrayList<>();
            Set<String> dated = new java.util.HashSet<>();             // supplied by the host, not asked of the file
            for (String c : columns) {
                String path = bound.column(c);
                if (c.equals(input.vector())) {
                    vectors.add(path);
                } else if (path.equals(data.datedBy(kind))) {
                    dated.add(c);
                } else if (columnar.isEmpty() || columnar.contains(path)) {
                    paths.add(path);
                } else if (!c.equals(idKey)) {
                    return Optional.empty();
                }
            }
            // several dates: ask of every date before taking any, so that nothing is built for an input that ends up written
            if (days.size() > 1 && (!severalDates || !days.stream().allMatch(day -> data.hot(kind, day)))) {
                return Optional.empty();
            }
            String before = versions();
            List<MappedInput> files = new ArrayList<>();               // one a date, oldest first; all of them or none
            boolean ok = false;
            try {
                long rows = 0;
                for (LocalDate day : days) {
                    check();
                    Optional<KindData.HostFile> got = data.hostFile(kind, paths, vectors, day);
                    Optional<MappedInput> one = got.isEmpty() ? Optional.empty() : leased(got.get(), columns, dated);
                    if (one.isEmpty()) {
                        return Optional.empty();                       // one date not hot or not to be handed over: the whole input is written
                    }
                    files.add(one.get());
                    rows += got.get().rows();
                }
                if (!versions().equals(before)) {
                    return Optional.empty();                           // a commit while they were taken: the written read sorts it out
                }
                verify(before);
                rowsIn.addAndGet(rows);
                ok = true;
                return Optional.of(files.size() == 1 ? files.get(0) : MappedInput.several(files));
            } finally {
                if (!ok) {
                    MappedInput.closeAll(files);
                }
            }
        }

        /** One date's file under the contract's column names; empty, the file let go, when the caller may not be given it. */
        private Optional<MappedInput> leased(KindData.HostFile file, List<String> columns, Set<String> dated) {
            boolean ok = false;
            try {
                if (viewer != null && file.paths().stream().anyMatch(viewer::masked)) {
                    return Optional.empty();                           // the file is read whole: one masked field in it rules it out
                }
                if (!dated.isEmpty() && file.businessDate() == null) {
                    return Optional.empty();
                }
                Map<String, String> fields = new LinkedHashMap<>();
                Map<String, String> constants = new LinkedHashMap<>();
                for (String c : columns) {
                    String path = bound.column(c);
                    if (c.equals(input.vector())) {
                        fields.put(c, "v:" + path);
                    } else if (dated.contains(c)) {
                        fields.put(c, "c:" + path);
                        constants.put(c, file.businessDate().toString());
                    } else if (file.numbers().contains(path)) {
                        fields.put(c, "n:" + path);
                    } else if (file.texts().contains(path)) {
                        fields.put(c, "t:" + path);
                    } else {
                        fields.put(c, "$id");                          // the key is the entity's id
                    }
                }
                ok = true;
                return Optional.of(MappedInput.held(file.file(), fields, constants, file.release()));
            } finally {
                if (!ok) {
                    file.release().run();
                }
            }
        }

        @Override
        public boolean offers(GroupScan scan) {
            return !input.open() && present() && GroupedScan.offers(scan, new java.util.HashSet<>(declared));
        }

        @Override
        public void groups(GroupScan scan, BatchSink sink) throws EngineException {
            if (!offers(scan)) {
                throw new EngineException("ENG-2003", Kind.REFUSED, "a grouped scan that was not offered was asked of " + name);
            }
            try {
                Loaded l = load();
                GroupedScan.run(scan, l.columns(), l.visible(), l.size(), sink, LakeInputs::check);
                rowsIn.addAndGet(l.count());
            } finally {
                release();
            }
        }
    }
}
