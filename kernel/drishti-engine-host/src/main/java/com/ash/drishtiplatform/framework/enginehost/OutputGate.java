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

import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.api.engine.Descriptor;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineException.Kind;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.TableSchema;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * The host's enforcement on outputs (engine specification 8.6 rule 6; EN-47): every column that {@code passes} a masked input column is
 * masked for the caller, and for a column that carries a scope column through {@code passes} every returned row is checked against the
 * caller's row rule on that input; a row outside it fails the request ({@code ENG-4005}) and is never served. Inputs are already read as the
 * caller (per-viewer), so this holds by construction there; it is the second side for a shared engine and a guard against an engine that
 * leaks.
 */
final class OutputGate {

    private OutputGate() {
    }

    /** {@code answer} as the caller may see it. */
    static Answer apply(Descriptor d, Answer answer, ViewerAccess viewer, InputBinder.Binding binding) throws EngineException {
        if (viewer == null || answer.tables().isEmpty()) {
            return answer;
        }
        List<Table> out = new ArrayList<>(answer.tables().size());
        for (Table t : answer.tables()) {
            Descriptor.Output o = d.output(t.schema().name());
            if (o == null) {
                out.add(t);
                continue;
            }
            Set<String> mask = new java.util.HashSet<>();
            for (Descriptor.Column c : o.columns()) {
                String passes = c.passes();
                if (passes == null || passes.indexOf('.') < 0) {
                    continue;
                }
                String input = passes.substring(0, passes.indexOf('.'));
                String column = passes.substring(passes.indexOf('.') + 1);
                InputBinder.Bound b = binding.inputs().get(input);
                String path = b == null ? column : b.column(column);
                if (viewer.masked(path) || viewer.masked(column)) {
                    mask.add(c.name());
                }
                Descriptor.Input in = d.inputs().get(input);
                if (in != null && in.scopeColumns().contains(column) && b != null) {
                    for (String kind : b.kinds()) {
                        RowRule rule = viewer.rows(kind);
                        if (!rule.all() && Set.of(path).containsAll(rule.fields())) {
                            checkRows(d.id(), t, c.name(), path, rule);
                        }
                    }
                }
            }
            out.add(mask.isEmpty() ? t : new Masked(t, mask));
        }
        return new Answer(answer.status(), out, answer.missing(), answer.stamp(), answer.notes(), answer.findings());
    }

    /**
     * Every row of the TEXT column {@code column} against the caller's row rule on the input column {@code path}: a row outside it fails the
     * request ({@code ENG-4005}). Read cell by cell through the table's columns (no array of a spilled table's rows, one lookup for all rows).
     */
    static void checkRows(String engine, Table t, String column, String path, RowRule rule) throws EngineException {
        if (t.schema().column(column).carrier() != ColumnSchema.Carrier.TEXT) {
            return;
        }
        com.ash.drishtiplatform.api.engine.Columns cells = t.columns();
        String[] cell = new String[1];
        java.util.function.Function<String, Object> field = f -> f.equals(path) ? cell[0] : null;
        for (int r = 0; r < t.rows(); r++) {
            cell[0] = cells.text(column, r);
            if (!rule.test(field)) {
                throw new EngineException("ENG-4005", Kind.NOT_PERMITTED, engine + " answered a row of " + t.schema().name()
                        + " outside what the caller may read (" + column + " " + cell[0] + "); it is not served");
            }
        }
    }

    /** A table with some columns read as null in every row. */
    /**
     * What the gate did to an answer, as text: each table's masked columns, sorted ("" when nothing was masked). Values a reader shapes
     * from a gated answer are kept under it, so a shape made through one viewer's masks never reaches a viewer with other masks (the
     * cache's key, the stamp, names the visibility; under shared isolation it does not name the masks).
     */
    static String key(Answer gated) {
        StringBuilder b = new StringBuilder();
        for (Table t : gated.tables()) {
            if (t instanceof Masked m) {
                b.append(t.schema().name()).append(new java.util.TreeSet<>(m.masked())).append(';');
            }
        }
        return b.toString();
    }

    record Masked(Table t, Set<String> masked) implements Table {

        @Override public TableSchema schema() { return t.schema(); }
        @Override public int rows() { return t.rows(); }
        @Override public boolean inPlace() { return t.inPlace(); }

        /** The inner table's columns, each masked column answering null, NaN, 0, false, no list and a null cell. */
        @Override
        public com.ash.drishtiplatform.api.engine.Columns columns() {
            return new MaskedColumns(t.columns(), masked, t.rows());
        }

        @Override
        public String[] texts(String c) {
            return masked.contains(c) ? new String[t.rows()] : t.texts(c);
        }

        @Override
        public long[] integers(String c) {
            return masked.contains(c) ? new long[t.rows()] : t.integers(c);
        }

        @Override
        public double[] numbers(String c) {
            if (!masked.contains(c)) {
                return t.numbers(c);
            }
            double[] a = new double[t.rows()];
            Arrays.fill(a, Double.NaN);
            return a;
        }

        @Override
        public boolean[] flags(String c) {
            return masked.contains(c) ? new boolean[t.rows()] : t.flags(c);
        }

        @Override
        public double[][] lists(String c) {
            return masked.contains(c) ? new double[t.rows()][] : t.lists(c);
        }

        @Override
        public boolean isNull(String c, int row) {
            return masked.contains(c) || t.isNull(c, row);
        }
    }

    /** The inner {@link com.ash.drishtiplatform.api.engine.Columns} with the masked columns read as nothing (a masked number column is NaN, never the value). */
    private record MaskedColumns(com.ash.drishtiplatform.api.engine.Columns in, Set<String> masked, int rows) implements com.ash.drishtiplatform.api.engine.Columns {

        @Override public List<String> names() { return in.names(); }
        @Override public ColumnSchema.Carrier carrier(String c) { return in.carrier(c); }
        @Override public com.ash.drishtiplatform.api.engine.Lease lease() { return in.lease(); }

        @Override
        public java.nio.DoubleBuffer numbers(String c) {
            if (!masked.contains(c)) {
                return in.numbers(c);
            }
            double[] a = new double[rows];
            Arrays.fill(a, Double.NaN);
            return java.nio.DoubleBuffer.wrap(a).asReadOnlyBuffer();
        }

        @Override
        public java.nio.LongBuffer integers(String c) {
            return masked.contains(c) ? java.nio.LongBuffer.wrap(new long[rows]).asReadOnlyBuffer() : in.integers(c);
        }

        @Override public String text(String c, int row) { return masked.contains(c) ? null : in.text(c, row); }
        @Override public boolean flag(String c, int row) { return !masked.contains(c) && in.flag(c, row); }
        @Override public java.nio.DoubleBuffer list(String c, int row) { return masked.contains(c) ? null : in.list(c, row); }
        @Override public boolean isNull(String c, int row) { return masked.contains(c) || in.isNull(c, row); }
        @Override public java.nio.IntBuffer codes(String c) { return masked.contains(c) ? null : in.codes(c); }
        @Override public List<String> dictionary(String c) { return masked.contains(c) ? null : in.dictionary(c); }
        @Override public java.nio.ByteBuffer validity(String c) { return masked.contains(c) ? null : in.validity(c); }
    }
}
