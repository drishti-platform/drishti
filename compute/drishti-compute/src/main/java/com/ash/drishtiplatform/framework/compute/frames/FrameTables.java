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
package com.ash.drishtiplatform.framework.compute.frames;

import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.api.engine.Columns;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import com.ash.drishtiplatform.math.core.MathException;
import com.ash.drishtiplatform.math.core.Vec;
import com.ash.drishtiplatform.math.frame.Column;
import com.ash.drishtiplatform.math.frame.Frame;
import java.nio.DoubleBuffer;
import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * The two ways between the engine API's {@link Table} and a math {@link Frame}: a table of float64, int64, bool and utf8 columns becomes a
 * frame (a float64 column of a table read in place is a view over the map, the other types are copied), and a frame becomes the Arrow table
 * the host writes as a result file. Any other column type is refused in words, naming the column and its type.
 */
final class FrameTables {

    private FrameTables() {
    }

    /** The table as a frame of the contract's four types; a {@link MathException} names the first column of another type. */
    static Frame frame(Table t) {
        boolean inPlace = t.inPlace();
        Columns cols = inPlace ? t.columns() : null;
        List<Column> out = new ArrayList<>();
        for (ColumnSchema c : t.schema().columns()) {
            int n = t.rows();
            boolean[] keep = new boolean[n];
            boolean anyNull = false;
            for (int r = 0; r < n; r++) {
                keep[r] = !t.isNull(c.name(), r);
                anyNull |= !keep[r];
            }
            Column col;
            switch (c.type()) {
                case "number" -> {
                    if (inPlace) {
                        DoubleBuffer b = cols.numbers(c.name());
                        col = Column.doubles(c.name(), Vec.of(b));
                    } else {
                        col = Column.doubles(c.name(), Vec.of(t.numbers(c.name())));
                    }
                }
                case "integer" -> {
                    if (inPlace) {
                        LongBuffer b = cols.integers(c.name());
                        long[] v = new long[n];
                        b.duplicate().get(v);
                        col = Column.longs(c.name(), v);
                    } else {
                        col = Column.longs(c.name(), t.integers(c.name()));
                    }
                }
                case "boolean" -> {
                    boolean[] v = new boolean[n];
                    for (int r = 0; r < n; r++) {
                        v[r] = keep[r] && (inPlace ? cols.flag(c.name(), r) : t.flags(c.name())[r]);
                    }
                    col = Column.bools(c.name(), v);
                }
                case "string" -> {
                    String[] v = new String[n];
                    for (int r = 0; r < n; r++) {
                        v[r] = keep[r] ? (inPlace ? cols.text(c.name(), r) : t.texts(c.name())[r]) : null;
                    }
                    col = Column.strings(c.name(), v);
                    anyNull = false;                       // the nulls are in the values
                }
                default -> throw new MathException("frames take float64, int64, bool and utf8 columns; " + c.name() + " is " + c.type());
            }
            out.add(anyNull ? col.withValidity(keep) : col);
        }
        return Frame.of(out);
    }

    /** Writes the table as an Arrow IPC FILE of exactly one record batch (a frame result is one batch: the contract's D8), so it maps and chains as a source. */
    static void writeOneBatch(ArrowTable t, java.nio.file.Path file) throws java.io.IOException {
        try (org.apache.arrow.memory.BufferAllocator alloc = com.ash.drishtiplatform.framework.compute.arrow.ArrowMemory.child("frame-result", 0);
                org.apache.arrow.vector.VectorSchemaRoot root = org.apache.arrow.vector.VectorSchemaRoot.create(com.ash.drishtiplatform.framework.compute.arrow.ArrowIpc.schema(t), alloc);
                java.nio.channels.FileChannel ch = java.nio.channels.FileChannel.open(file, java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.TRUNCATE_EXISTING,
                        java.nio.file.StandardOpenOption.WRITE);
                org.apache.arrow.vector.ipc.ArrowFileWriter w = new org.apache.arrow.vector.ipc.ArrowFileWriter(root, null, ch)) {
            w.start();
            com.ash.drishtiplatform.framework.compute.arrow.ArrowIpc.fill(root, t, 0, t.rows());
            w.writeBatch();
            w.end();
        }
    }

    /** The frame as an Arrow table (the types of the contract); the arrays are copies. */
    static ArrowTable arrow(Frame f) {
        List<ArrowTable.Column> out = new ArrayList<>();
        int n = f.rows();
        for (Column c : f.columns()) {
            BitSet nulls = new BitSet(n);
            for (int r = 0; r < n; r++) {
                if (c.isNull(r)) {
                    nulls.set(r);
                }
            }
            switch (c.type()) {
                case FLOAT64 -> {
                    double[] v = new double[n];
                    for (int r = 0; r < n; r++) {
                        v[r] = nulls.get(r) ? 0.0 : c.getDouble(r);
                    }
                    out.add(new ArrowTable.Column(c.name(), ArrowTable.Type.FLOAT64, 1, v, nulls));
                }
                case INT64 -> {
                    long[] v = new long[n];
                    for (int r = 0; r < n; r++) {
                        v[r] = nulls.get(r) ? 0L : c.getLong(r);
                    }
                    out.add(new ArrowTable.Column(c.name(), ArrowTable.Type.INT64, 1, v, nulls));
                }
                case BOOL -> {
                    boolean[] v = new boolean[n];
                    for (int r = 0; r < n; r++) {
                        v[r] = !nulls.get(r) && c.getBool(r);
                    }
                    out.add(new ArrowTable.Column(c.name(), ArrowTable.Type.BOOL, 1, v, nulls));
                }
                case STRING -> {
                    String[] v = new String[n];
                    for (int r = 0; r < n; r++) {
                        v[r] = nulls.get(r) ? "" : c.getString(r);
                    }
                    out.add(new ArrowTable.Column(c.name(), ArrowTable.Type.UTF8, 1, v, nulls));
                }
            }
        }
        return new ArrowTable(out);
    }
}
