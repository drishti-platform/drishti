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

import com.ash.drishtiplatform.api.engine.Columns;
import com.ash.drishtiplatform.api.engine.Lease;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.TableSchema;
import com.ash.drishtiplatform.api.engine.host.arrow.MappedColumns;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowIpc;
import com.ash.drishtiplatform.framework.compute.functions.EngineTables;
import com.ash.drishtiplatform.math.arrow.MappedArrowFile;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * A frame result as the engine API's {@link Table}: the host's Arrow file, mapped. {@link #columns()} reads the file in place (one record
 * batch; a file of several batches reads as a copy); the array accessors copy the column asked for from those cells, as for every table read in place. Valid
 * until {@link #close()}.
 */
final class FileTable implements Table, AutoCloseable {

    private final Path file;
    private final MappedArrowFile map;
    private final AtomicBoolean closed = new AtomicBoolean();
    private final Lease lease = new Lease() {
        @Override
        public String version() {
            return "";
        }

        @Override
        public boolean open() {
            return !closed.get();
        }
    };
    private volatile Table copy;

    FileTable(Path file) {
        this.file = file;
        this.map = MappedArrowFile.open(file);
    }

    private Table copy() {
        Table c = copy;
        if (c == null) {
            synchronized (this) {
                if (copy == null) {
                    try {
                        copy = EngineTables.of(ArrowIpc.readFile(file));
                    } catch (IOException e) {
                        throw new UncheckedIOException("the result file cannot be read: " + e.getMessage(), e);
                    }
                }
                c = copy;
            }
        }
        return c;
    }

    private void open() {
        if (closed.get()) {
            throw new IllegalStateException("ENG-5024 the frame result was closed: run the plan again");
        }
    }

    @Override
    public TableSchema schema() {
        open();
        return copy().schema();
    }

    @Override
    public int rows() {
        open();
        return (int) map.rows();
    }

    @Override
    public String[] texts(String column) {
        Columns c = cells();
        String[] out = new String[c.rows()];
        for (int i = 0; i < out.length; i++) {
            out[i] = c.isNull(column, i) ? null : c.text(column, i);
        }
        return out;
    }

    @Override
    public long[] integers(String column) {
        java.nio.LongBuffer b = cells().integers(column);
        long[] out = new long[rows()];
        for (int i = 0; i < out.length; i++) {
            out[i] = b.get(i);
        }
        return out;
    }

    @Override
    public double[] numbers(String column) {
        java.nio.DoubleBuffer b = cells().numbers(column);
        double[] out = new double[rows()];
        for (int i = 0; i < out.length; i++) {
            out[i] = b.get(i);
        }
        return out;
    }

    @Override
    public boolean[] flags(String column) {
        Columns c = cells();
        boolean[] out = new boolean[c.rows()];
        for (int i = 0; i < out.length; i++) {
            out[i] = c.flag(column, i);
        }
        return out;
    }

    @Override
    public double[][] lists(String column) {
        Columns c = cells();
        double[][] out = new double[c.rows()][];
        for (int i = 0; i < out.length; i++) {
            if (!c.isNull(column, i)) {
                java.nio.DoubleBuffer b = c.list(column, i);
                double[] cell = new double[b.remaining()];
                b.duplicate().get(cell);
                out[i] = cell;
            }
        }
        return out;
    }

    @Override
    public boolean isNull(String column, int row) {
        open();
        return copy().isNull(column, row);
    }

    @Override
    public boolean inPlace() {
        return map.batches() == 1;
    }

    @Override
    public Columns columns() {
        return cells();
    }

    /** The cells of the file: its mapped buffers for one record batch, else the one copy of the file (read once). */
    private Columns cells() {
        open();
        if (map.batches() != 1) {
            return copy().columns();
        }
        List<Columns> one = MappedColumns.of(map, lease);
        return one.get(0);
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            map.close();
        }
    }
}
