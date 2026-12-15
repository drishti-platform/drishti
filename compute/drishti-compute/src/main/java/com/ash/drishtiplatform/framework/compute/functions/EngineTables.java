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
package com.ash.drishtiplatform.framework.compute.functions;

import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.api.engine.Columns;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.TableSchema;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/** The two ways between the engine API's {@link Table} and the compute module's {@link ArrowTable}. */
public final class EngineTables {

    private EngineTables() {
    }

    /** An engine-API table over an Arrow table (no copy): INT64 integer, FLOAT64 number, BOOL boolean, UTF8 string, FLOAT64_VECTOR list. */
    public static Table of(ArrowTable t) {
        return new Over(t);
    }

    /** The engine-API table as an Arrow table: each column is copied from the table's {@link Columns} (the mapped buffers of a table read in place, a table's arrays otherwise). */
    public static ArrowTable toArrow(Table t) {
        List<ArrowTable.Column> cols = new ArrayList<>();
        Columns cells = t.columns();
        int n = t.rows();
        for (ColumnSchema c : t.schema().columns()) {
            String name = c.name();
            BitSet nulls = new BitSet();
            for (int r = 0; r < n; r++) {
                if (t.isNull(name, r)) {
                    nulls.set(r);
                }
            }
            switch (c.carrier()) {
                case TEXT -> {
                    String[] v = new String[n];
                    for (int r = 0; r < n; r++) {
                        v[r] = nulls.get(r) ? "" : cells.text(name, r);
                    }
                    cols.add(new ArrowTable.Column(name, ArrowTable.Type.UTF8, 1, v, nulls));
                }
                case INTEGER -> {
                    long[] v = new long[n];
                    cells.integers(name).duplicate().get(v);
                    cols.add(new ArrowTable.Column(name, ArrowTable.Type.INT64, 1, v, nulls));
                }
                case NUMBER -> {
                    double[] v = new double[n];
                    cells.numbers(name).duplicate().get(v);
                    cols.add(new ArrowTable.Column(name, ArrowTable.Type.FLOAT64, 1, v, nulls));
                }
                case FLAG -> {
                    boolean[] v = new boolean[n];
                    for (int r = 0; r < n; r++) {
                        v[r] = cells.flag(name, r);
                    }
                    cols.add(new ArrowTable.Column(name, ArrowTable.Type.BOOL, 1, v, nulls));
                }
                case LIST -> {
                    double[][] rows = new double[n][];
                    for (int r = 0; r < n; r++) {
                        if (!nulls.get(r)) {
                            java.nio.DoubleBuffer b = cells.list(name, r);
                            rows[r] = new double[b.remaining()];
                            b.duplicate().get(rows[r]);
                        }
                    }
                    int width = rows.length == 0 || rows[0] == null ? 1 : Math.max(1, rows[0].length);
                    double[] flat = new double[rows.length * width];
                    for (int r = 0; r < rows.length; r++) {
                        if (rows[r] != null && rows[r].length == width) {
                            System.arraycopy(rows[r], 0, flat, r * width, width);
                        } else if (!nulls.get(r)) {
                            throw new IllegalArgumentException("the list column " + name + " has rows of different lengths");
                        }
                    }
                    cols.add(new ArrowTable.Column(name, ArrowTable.Type.FLOAT64_VECTOR, width, flat, nulls));
                }
            }
        }
        return new ArrowTable(cols);
    }

    private static final class Over implements Table {
        private final ArrowTable t;
        private final TableSchema schema;

        Over(ArrowTable t) {
            this.t = t;
            List<ColumnSchema> cs = new ArrayList<>();
            for (ArrowTable.Column c : t.columns()) {
                String type = switch (c.type()) {
                    case INT64 -> "integer";
                    case FLOAT64 -> "number";
                    case BOOL -> "boolean";
                    case UTF8 -> "string";
                    case FLOAT64_VECTOR -> "list";
                    case DATE32 -> "date";
                    case TIMESTAMP_US -> "timestamp";
                    case DECIMAL128 -> "decimal";
                };
                cs.add(ColumnSchema.of(c.name(), type, c.nullCount() > 0));
            }
            this.schema = new TableSchema("result", cs, List.of(), List.of());
        }

        @Override
        public TableSchema schema() {
            return schema;
        }

        @Override
        public int rows() {
            return t.rows();
        }

        @Override
        public String[] texts(String column) {
            ArrowTable.Column c = t.column(column);
            if (c.type() == ArrowTable.Type.UTF8) {
                return t.strings(column);
            }
            String[] out = new String[t.rows()];       // a date, a timestamp or a decimal reads as its text (ISO-8601 or the plain digits)
            for (int r = 0; r < out.length; r++) {
                if (!c.isNull(r)) {
                    Object v = c.value(r);
                    out[r] = switch (c.type()) {
                        case DATE32 -> java.time.LocalDate.ofEpochDay((Integer) v).toString();
                        case TIMESTAMP_US -> java.time.Instant.EPOCH.plus((Long) v, java.time.temporal.ChronoUnit.MICROS).toString();
                        case DECIMAL128 -> ((java.math.BigDecimal) v).toPlainString();
                        default -> String.valueOf(v);
                    };
                }
            }
            return out;
        }

        @Override
        public long[] integers(String column) {
            return t.longs(column);
        }

        @Override
        public double[] numbers(String column) {
            return t.doubles(column);
        }

        @Override
        public boolean[] flags(String column) {
            return (boolean[]) t.column(column).data();
        }

        @Override
        public double[][] lists(String column) {
            double[][] out = new double[t.rows()][];
            for (int r = 0; r < out.length; r++) {
                out[r] = t.vector(column, r);
            }
            return out;
        }

        @Override
        public boolean isNull(String column, int row) {
            return t.column(column).isNull(row);
        }
    }
}
