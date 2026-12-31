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
package com.ash.drishtiplatform.framework.server.desktop;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.preview.DesktopSource;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.source.RowPredicate;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.server.data.DataSelection;
import com.ash.drishtiplatform.framework.server.data.DataViewService;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * The built-in desktop source {@code kind:<kind>}: the numeric and dimension columns of one stored kind, read through the Data view's own
 * read ({@link DataViewService#walk}, as the pivot stages a kind: the person's masks applied to every document) and never through a reader
 * of its own. The person's row rule on the kind is applied here to every row, so two people asking the same see their own rows, and nothing
 * says how many were left out. Scope: {@code {where: ["DESK = 'X'", ...]}}, the Data view's selection lines (a masked field cannot be filtered on).
 */
final class KindDesktopSource implements DesktopSource {

    /** The prefix of a built-in source's id. */
    static final String PREFIX = "kind:";

    private static final Set<String> FLOATS = Set.of("amount", "rate", "number", "decimal", "double", "float");
    private static final Set<String> INTEGERS = Set.of("integer", "long", "int");
    private static final Set<String> BOOLEANS = Set.of("boolean", "bool", "flag");

    private final DataViewService.Dataset dataset;
    private final DataViewService data;
    private final SourceRouter router;
    private final Entitlements entitlements;
    /** The dataset with its columns: a kind with no data contract gets them from its entities, read once, when first needed. */
    private volatile DataViewService.Dataset resolved;

    KindDesktopSource(DataViewService.Dataset dataset, DataViewService data, SourceRouter router, Entitlements entitlements) {
        this.dataset = dataset;
        this.data = data;
        this.router = router;
        this.entitlements = entitlements;
    }

    private DataViewService.Dataset full() {
        DataViewService.Dataset d = resolved;
        if (d == null) {
            d = dataset.columns().isEmpty() ? data.dataset(dataset.kind()) : dataset;
            resolved = d;
        }
        return d;
    }

    @Override
    public String id() {
        return PREFIX + dataset.kind();
    }

    @Override
    public String title() {
        return dataset.title() == null || dataset.title().isBlank() ? dataset.kind() : dataset.title();
    }

    @Override
    public List<String> kinds() {
        return List.of(dataset.kind());
    }

    /** The wire type of a contract column, or null for one that is neither a number nor a dimension (a record, a list). */
    static Type type(DataViewService.Column c) {
        String t = c.type() == null ? "" : c.type().toLowerCase(Locale.ROOT);
        if (FLOATS.contains(t)) {
            return Type.FLOAT64;
        }
        if (INTEGERS.contains(t)) {
            return Type.INT64;
        }
        if (BOOLEANS.contains(t)) {
            return Type.BOOLEAN;
        }
        if (t.contains("list") || t.contains("record") || t.contains("object") || t.contains("map")) {
            return null;
        }
        return Type.TEXT;
    }

    static String unit(DataViewService.Column c) {
        String t = c.type() == null ? "" : c.type().toLowerCase(Locale.ROOT);
        String n = c.name().toUpperCase(Locale.ROOT);
        if ("amount".equals(t)) {
            return "money";
        }
        if ("rate".equals(t)) {
            return "rate";
        }
        if (n.endsWith("_PCT") || n.endsWith("PERCENT")) {
            return "pct";
        }
        if (n.equals("CURRENCY") || n.equals("CCY") || n.endsWith("_CCY") || n.endsWith("_CURRENCY")) {
            return "currency";
        }
        return "";
    }

    @Override
    public List<Column> columns(Principal viewer) {
        DataViewService.DesktopRule rule = data.desktopRule(dataset.kind());
        List<Column> out = new ArrayList<>();
        for (DataViewService.Column c : full().columns()) {
            Type t = type(c);
            if (t != null) {
                out.add(new Column(c.name(), t, unit(c), entitlements.masked(viewer, c.name()), rule.never(c.name()), 0,
                        c.name().equals(dataset.key())));
            }
        }
        return out;
    }

    /** The day asked (one the kind holds), else its latest; null for an undated kind. */
    LocalDate day(String asOf) {
        if (!dataset.dated()) {
            return null;
        }
        List<LocalDate> held = data.dates(dataset.kind());
        if (asOf == null || asOf.isBlank() || "latest".equalsIgnoreCase(asOf.strip())) {
            return held.isEmpty() ? null : held.get(held.size() - 1);
        }
        LocalDate day;
        try {
            day = LocalDate.parse(asOf.strip());
        } catch (DateTimeParseException e) {
            throw new DesktopRefusal(400, DesktopRefusal.ASK, "Not a date: '" + asOf + "' (write 2026-12-29)");
        }
        if (!held.isEmpty() && !held.contains(day)) {
            throw new DesktopRefusal(400, DesktopRefusal.ASK, dataset.kind() + " holds no data on " + day + ": its dates run from "
                    + held.get(0) + " to " + held.get(held.size() - 1));
        }
        return day;
    }

    /** The scope's selection: {@code where} lines of the Data view; a masked field cannot be filtered on. */
    DataSelection selection(Principal p, Map<String, Object> scope) {
        Object w = scope.get("where");
        List<String> lines = new ArrayList<>();
        if (w instanceof List<?> l) {
            l.forEach(x -> lines.add(String.valueOf(x)));
        } else if (w instanceof String s && !s.isBlank()) {
            lines.add(s);
        } else if (w != null) {
            throw new DesktopRefusal(400, DesktopRefusal.ASK, "The scope's where is a list of conditions, as the Data view writes them");
        }
        for (String k : scope.keySet()) {
            if (!"where".equals(k)) {
                throw new DesktopRefusal(400, DesktopRefusal.ASK, id() + " takes one scope key, where; not '" + k + "'");
            }
        }
        DataSelection sel;
        try {
            sel = DataSelection.parse(List.of(), lines);
        } catch (DrishtiException e) {
            throw new DesktopRefusal(400, DesktopRefusal.ASK, e.getMessage());
        }
        Set<String> known = new LinkedHashSet<>();
        full().columns().forEach(c -> known.add(c.name()));
        for (String f : sel.filterFields()) {
            if (!known.isEmpty() && !known.contains(f)) {
                throw new DesktopRefusal(400, DesktopRefusal.ASK, dataset.kind() + " has no column '" + f + "' to filter on");
            }
            if (data.desktopRule(dataset.kind()).never(f)) {          // a count by a filter on it would tell its values
                throw new DesktopRefusal(403, DesktopRefusal.COLUMN, f + " may not leave the server: its contract says desktop: never");
            }
            if (entitlements.masked(p, f)) {
                throw new DesktopRefusal(403, DesktopRefusal.MASKED, f + " is masked for you: it cannot be filtered on");
            }
        }
        return sel;
    }

    /**
     * The person's row rule on the kind, when it can be applied here exactly as {@link Entitlements#mayView} applies it to the record: every
     * field it reads is a top-level column of the kind's contract, none is masked for the person and masking changes no value inside other
     * fields. Otherwise the grant is refused with the limited view's own words (a field the read does not give would be null here and could
     * let through a row the person may not see).
     */
    Optional<RowPredicate> rule(Principal p) {
        Optional<RowPredicate> rule = entitlements.rowRule(p, dataset.kind());
        if (rule.isEmpty()) {
            return rule;
        }
        Set<String> declared = new LinkedHashSet<>();
        full().columns().forEach(c -> declared.add(c.name()));
        boolean exact = !entitlements.masksValues(p);
        for (String f : rule.get().fields()) {
            if (f.indexOf('.') >= 0 || !declared.contains(f) || entitlements.masked(p, f)) {
                exact = false;
            }
        }
        if (!exact) {
            throw new DesktopRefusal(403, DesktopRefusal.KIND, Entitlements.limitedWords(dataset.kind()));
        }
        return rule;
    }

    @Override
    public Estimate estimate(Principal viewer, Ask ask, long atMost) {
        LocalDate day = day(ask.asOf());
        DataSelection sel = selection(viewer, ask.scope());
        Optional<RowPredicate> rule = rule(viewer);
        long rows = -1;
        if (rule.isEmpty() && sel.lines().isEmpty()) {
            try {
                rows = router.rowEstimate(dataset.kind(), day).map(com.ash.drishtiplatform.api.RowEstimate::rows).orElse(-1L);
            } catch (RuntimeException e) {
                rows = -1;
            }
        }
        if (rows < 0) {                        // a row rule or a scope: counted through them, and no further than one past the cap
            long[] n = {0};
            long stop = atMost < Long.MAX_VALUE ? atMost + 1 : Long.MAX_VALUE;
            try {
                walk(viewer, day, sel, rule, List.of(), row -> ++n[0] < stop);
            } catch (IOException e) {
                throw new DrishtiException(ErrorCode.SOURCE_FAILED, dataset.kind() + " could not be counted: " + e.getMessage());
            }
            rows = n[0];
        }
        return new Estimate(rows, day == null ? "current" : day.toString(), version(day));
    }

    String version(LocalDate day) {
        try {
            return router.dataVersion(dataset.kind(), day == null ? AsOf.LATEST : AsOf.of(day)).orElse("");
        } catch (RuntimeException e) {
            return "";
        }
    }

    /** The Data view's read of the asked columns and the rule's fields (all top-level, unmasked: {@link #rule}); the rule tested on each row. */
    private void walk(Principal p, LocalDate day, DataSelection sel, Optional<RowPredicate> rule, List<String> asked, DataViewService.RowSink sink)
            throws IOException {
        Set<String> read = new LinkedHashSet<>(asked);
        rule.ifPresent(r -> read.addAll(r.fields()));
        if (read.isEmpty()) {
            full().columns().stream().findFirst().ifPresent(c -> read.add(c.name()));
        }
        data.walk(full(), day, sel, List.copyOf(read), entitlements.masks(p) ? entitlements.redactor(p) : null, true, 0, row -> {
            if (rule.isPresent() && !rule.get().test(DataNode.of(row))) {
                return true;                   // outside the person's rule: left out, and nothing counts it
            }
            return sink.row(row);
        });
    }

    @Override
    public Written write(Principal viewer, Ask ask, Sink sink) throws IOException {
        LocalDate day = day(ask.asOf());
        DataSelection sel = selection(viewer, ask.scope());
        Optional<RowPredicate> rule = rule(viewer);
        Written written = new Written(day == null ? "current" : day.toString(), version(day));   // before the first row
        List<String> cols = ask.columns();
        Map<String, Type> types = new java.util.HashMap<>();
        columns(viewer).forEach(c -> types.put(c.name(), c.type()));
        Buffer buf = new Buffer(cols, cols.stream().map(types::get).toList());
        boolean[] go = {true};
        walk(viewer, day, sel, rule, cols, row -> {
            buf.add(row);
            if (buf.n == MAX_BATCH_ROWS) {
                go[0] = sink.batch(buf.flush());
            }
            return go[0];
        });
        if (go[0] && buf.n > 0) {
            sink.batch(buf.flush());
        }
        return written;
    }

    /** One batch being filled, typed by column. */
    private static final class Buffer {
        final List<String> names;
        final List<Type> types;
        Object[] cols;
        BitSet[] nulls;
        int n;

        Buffer(List<String> names, List<Type> types) {
            this.names = names;
            this.types = types;
            reset();
        }

        private void reset() {
            cols = new Object[names.size()];
            nulls = new BitSet[names.size()];
            for (int c = 0; c < cols.length; c++) {
                nulls[c] = new BitSet();
                cols[c] = switch (types.get(c)) {
                    case FLOAT64 -> new double[MAX_BATCH_ROWS];
                    case INT64 -> new long[MAX_BATCH_ROWS];
                    case BOOLEAN -> new boolean[MAX_BATCH_ROWS];
                    case TEXT -> new String[MAX_BATCH_ROWS];
                    case FLOAT64_VECTOR -> throw new IllegalStateException("a stored kind has no vector columns");
                };
            }
            n = 0;
        }

        void add(Map<String, Object> row) {
            for (int c = 0; c < cols.length; c++) {
                Object v = row.get(names.get(c));
                if (DataNode.MASK.equals(v)) {        // a value masked in this row only (mask-copies): the column is refused, never sent masked
                    throw new DesktopRefusal(403, DesktopRefusal.MASKED, names.get(c) + " is masked for you");
                }
                switch (types.get(c)) {
                    case FLOAT64 -> {
                        Double d = number(v);
                        if (d == null) {
                            nulls[c].set(n);
                        } else {
                            ((double[]) cols[c])[n] = d;
                        }
                    }
                    case INT64 -> {
                        Double d = number(v);
                        if (d == null) {
                            nulls[c].set(n);
                        } else {
                            ((long[]) cols[c])[n] = v instanceof Number x && !(x instanceof Double || x instanceof Float) ? x.longValue() : (long) (double) d;
                        }
                    }
                    case BOOLEAN -> {
                        if (v instanceof Boolean b) {
                            ((boolean[]) cols[c])[n] = b;
                        } else if (v != null && ("true".equalsIgnoreCase(v.toString()) || "false".equalsIgnoreCase(v.toString()))) {
                            ((boolean[]) cols[c])[n] = Boolean.parseBoolean(v.toString());
                        } else {
                            nulls[c].set(n);
                        }
                    }
                    case TEXT -> ((String[]) cols[c])[n] = v == null ? null : v.toString();
                    case FLOAT64_VECTOR -> throw new IllegalStateException("a stored kind has no vector columns");
                }
            }
            n++;
        }

        private static Double number(Object v) {
            if (v instanceof Number x) {
                return x.doubleValue();
            }
            if (v instanceof String s && !s.isBlank()) {
                try {
                    return Double.valueOf(s.strip());
                } catch (NumberFormatException e) {
                    return null;
                }
            }
            return null;
        }

        Batch flush() {
            List<Values> out = new ArrayList<>(cols.length);
            for (int c = 0; c < cols.length; c++) {
                BitSet nl = nulls[c].isEmpty() ? null : nulls[c];
                out.add(switch (types.get(c)) {
                    case FLOAT64 -> new Values.Float64((double[]) cols[c], nl);
                    case INT64 -> new Values.Int64((long[]) cols[c], nl);
                    case BOOLEAN -> new Values.Bool((boolean[]) cols[c], nl);
                    case TEXT -> new Values.Text((String[]) cols[c]);
                    case FLOAT64_VECTOR -> throw new IllegalStateException("a stored kind has no vector columns");
                });
            }
            Batch b = new Batch(n, out);
            reset();
            return b;
        }
    }
}
