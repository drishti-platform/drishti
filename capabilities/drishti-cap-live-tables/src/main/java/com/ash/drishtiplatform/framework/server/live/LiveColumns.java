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
package com.ash.drishtiplatform.framework.server.live;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.ColumnSet;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.source.RowPredicate;
import com.ash.drishtiplatform.rachana.live.LiveTables;
import com.ash.drishtiplatform.rachana.live.spi.Authoriser;
import com.ash.drishtiplatform.rachana.table.LiveTableSpec;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Drishti's {@link ColumnAccess}: a plain kind table read as the typed arrays of its store. The person's view is the authoriser's own
 * ({@link DrishtiAuthoriser#columnView}: the same refusal, the same masks, the same row rule as one {@link RowPredicate} object), so there is one rule
 * engine; the rule is tested in one columnar pass ({@link RowPredicate#visible}) over the fields it reads, which are read for the test and never
 * handed on. The rows of the answer are in the order the table's rows come in (by key text), so a plan sees the same table either way.
 *
 * <p>Answered by columns only for: a table that is a kind's own (not a FORM's result or a feed), without a table-level condition, whose snapshot is
 * of the {@code columns} tier (no peers, not read whole), with a text key of one column, no live change applied for this reader since its snapshot
 * (the live side would shadow the store), and every field asked and every field the rule reads a column of the store (the key may be the record id).
 * Anything else is the rows' business.
 */
final class LiveColumns implements ColumnAccess {

    private final DrishtiAuthoriser authoriser;
    private final Function<String, LiveTableSpec> specs;
    private final KindBindings bindings;
    private final Predicate<String> plain;
    private final LiveTables tables;

    /**
     * @param plain whether a snapshot name is a kind's own, read as the kind: not a FORM's result made in code, not an MCP feed
     * @param tables the live tables, asked for the reader's version (a change applied for them is {@code seq > 0})
     */
    LiveColumns(DrishtiAuthoriser authoriser, Function<String, LiveTableSpec> specs, KindBindings bindings, Predicate<String> plain, LiveTables tables) {
        this.authoriser = authoriser;
        this.specs = specs;
        this.bindings = bindings;
        this.plain = plain;
        this.tables = tables;
    }

    @Override
    public Result columnsAs(String table, List<String> fields, Object caller) {
        DrishtiAuthoriser.ColumnView cv;
        try {
            cv = authoriser.columnView(caller, table);
        } catch (Authoriser.Refusal r) {
            return new Fallback("refused");
        }
        if (!cv.byColumns() || !(caller instanceof Principal)) {
            return new Fallback("view");
        }
        LiveTableSpec spec = specs.apply(table);
        if (spec == null || spec.where() != null || !plain.test(spec.snapshot()) || spec.key().size() != 1) {
            return new Fallback("table");
        }
        for (String f : fields) {
            if (cv.view().maskedColumns().contains(f) || spec.column(f) == null) {
                return new Fallback("view");                      // a masked column, or one the table does not declare, is never read by columns
            }
        }
        String key = spec.key().get(0);
        LiveTableSpec.Column keyColumn = spec.column(key);
        if (keyColumn == null || keyColumn.type() != null && !"string".equals(keyColumn.type())) {
            return new Fallback("key");                           // the rows' order is by the key's text; only a text key is ordered here
        }
        Object seq = tables.version(table, caller).get("seq");
        if (seq instanceof Number n && n.longValue() > 0) {
            return new Fallback("live");
        }
        Optional<KindBindings.Store> opened = bindings.store(spec.snapshot(), AsOf.LATEST);
        if (opened.isEmpty()) {
            return new Fallback("tier");
        }
        KindBindings.Store store = opened.get();
        Set<String> ask = new LinkedHashSet<>(fields);
        Set<String> tested = cv.rule() == null ? Set.of() : cv.rule().fields();
        ask.addAll(tested);
        ask.add(key);                                             // the order of the rows is the key's
        boolean keyIsId = false;
        List<String> read = new ArrayList<>();
        for (String f : ask) {
            if (store.column(f)) {
                read.add(f);
            } else if (f.equals(key) && !tested.contains(f)) {
                keyIsId = true;                                   // the record's id is the key's value when no column holds it
            } else {
                return new Fallback("field");
            }
        }
        ColumnSet cs;
        try {
            Optional<ColumnSet> got = store.columns(read);
            if (got.isEmpty()) {
                return new Fallback("store");
            }
            cs = got.get();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        if (keyIsId) {
            Map<String, String[]> texts = new LinkedHashMap<>(cs.texts());
            texts.put(key, cs.ids());
            cs = new ColumnSet(cs.ids(), cs.numbers(), texts, cs.businessDate(), cs.incomplete(), cs.mixed());
        }
        int[] rows = null;
        if (cv.rule() != null && !cv.rule().all()) {
            BitSet visible = cv.rule().visible(cs);
            rows = visible.stream().toArray();
        }
        rows = ordered(cs, key, rows);
        return new ColumnRead(cs, rows);
    }

    /** The rows in the order the table's rows come in: by the key's text, as is when the store holds them so. */
    private static int[] ordered(ColumnSet cs, String key, int[] rows) {
        String[] k = cs.texts().containsKey(key) ? cs.texts().get(key) : null;
        if (k == null) {
            Object[] m = cs.mixed().get(key);
            if (m == null) {
                return rows;
            }
            k = new String[m.length];
            for (int i = 0; i < k.length; i++) {
                k[i] = m[i] == null ? "null" : String.valueOf(m[i]);
            }
        }
        int n = rows == null ? k.length : rows.length;
        boolean sorted = true;
        for (int i = 1; i < n && sorted; i++) {
            String a = k[rows == null ? i - 1 : rows[i - 1]];
            String b = k[rows == null ? i : rows[i]];
            sorted = String.valueOf(a).compareTo(String.valueOf(b)) <= 0;
        }
        if (sorted) {
            return rows;
        }
        Integer[] at = new Integer[n];
        for (int i = 0; i < n; i++) {
            at[i] = rows == null ? i : rows[i];
        }
        String[] kk = k;
        Arrays.sort(at, (x, y) -> String.valueOf(kk[x]).compareTo(String.valueOf(kk[y])));
        int[] out = new int[n];
        for (int i = 0; i < n; i++) {
            out[i] = at[i];
        }
        return out;
    }
}
