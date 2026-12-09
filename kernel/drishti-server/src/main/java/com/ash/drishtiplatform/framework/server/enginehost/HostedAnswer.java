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
package com.ash.drishtiplatform.framework.server.enginehost;

import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.api.kernel.api.services.EngineAnswer;
import com.ash.drishtiplatform.api.kernel.api.services.EngineColumn;
import com.ash.drishtiplatform.api.kernel.api.services.EngineTable;
import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.api.engine.Missing;
import com.ash.drishtiplatform.api.engine.Table;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * An engine's answer as the kernel API reads it ({@link EngineAnswer}): the gated answer's tables read in place, and what a module shapes
 * from it kept with the answer's entry in the host's one answer cache ({@link HostedEngine.Answered#keep}). Made per ask; the shaped values
 * and the indexes of {@link EngineTable#find} live in the cache entry, so a later ask of the same answer (same stamp: same question, rows
 * and data) reads them without building them again.
 */
final class HostedAnswer implements EngineAnswer {

    /** What a shaped value that does not say its size is counted as. */
    static final long UNSIZED_BYTES = 256;

    private final HostedEngine.Answered answered;
    private final Answer answer;
    /** Shaped values of an answer that is not kept (the cache off): this answer's own, for the life of the ask. */
    private final Map<String, Object> own = new java.util.concurrent.ConcurrentHashMap<>();

    HostedAnswer(HostedEngine.Answered answered) {
        this.answered = answered;
        this.answer = answered.answer();
    }

    @Override
    public String status() {
        return answer.status().name();
    }

    @Override
    public List<String> missing() {
        return answer.missing().stream().map(Missing::words).toList();
    }

    @Override
    public List<String> notes() {
        return answer.notes();
    }

    @Override
    public Map<String, String> inputStamps() {
        return answer.stamp() == null ? Map.of() : answer.stamp().inputs();
    }

    @Override
    public String key() {
        return answer.stamp() == null ? "" : answer.stamp().text();
    }

    @Override
    public EngineTable table(String output) {
        for (Table t : answer.tables()) {
            if (t.schema().name().equals(output)) {
                return new Columns(this, t);
            }
        }
        return null;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T shaped(String name, Function<EngineAnswer, T> shape) {
        Object have = answered.kept() != null ? answered.kept(name) : own.get(name);
        if (have != null) {
            return (T) have;
        }
        T made = shape.apply(this);
        if (made == null) {
            return null;
        }
        if (answered.kept() == null) {
            Object had = own.putIfAbsent(name, made);
            return had != null ? (T) had : made;
        }
        return (T) answered.keep(name, made, made instanceof Sized s ? s.bytes() : UNSIZED_BYTES);
    }

    /** One table read in place: each column's reader made once per reader of the table; {@link #find} indexes kept with the answer. */
    private static final class Columns implements EngineTable {

        private final HostedAnswer owner;
        private final Table t;
        private final com.ash.drishtiplatform.api.engine.Columns cells;
        private final Map<String, Column> readers = new HashMap<>();

        Columns(HostedAnswer owner, Table t) {
            this.owner = owner;
            this.t = t;
            this.cells = t.columns();
        }

        @Override
        public String name() {
            return t.schema().name();
        }

        @Override
        public List<String> columns() {
            return t.schema().columns().stream().map(ColumnSchema::name).toList();
        }

        @Override
        public int rows() {
            return t.rows();
        }

        private Column reader(String column) {
            Column c = readers.get(column);
            if (c == null) {
                ColumnSchema s = t.schema().column(column);
                if (s == null) {
                    throw new IllegalArgumentException(name() + " has no column " + column + "; its columns are " + columns());
                }
                c = new Column(cells, column, s.carrier());
                readers.put(column, c);
            }
            return c;
        }

        @Override
        public String text(String column, int row) {
            return reader(column).text(row);
        }

        @Override
        public double number(String column, int row) {
            return reader(column).number(row);
        }

        @Override
        public long integer(String column, int row) {
            return reader(column).integer(row);
        }

        @Override
        public boolean flag(String column, int row) {
            return reader(column).flag(row);
        }

        @Override
        public double[] list(String column, int row) {
            return reader(column).list(row);
        }

        @Override
        public boolean isNull(String column, int row) {
            return reader(column).isNull(row);
        }

        @Override
        public Object value(String column, int row) {
            return reader(column).value(row);
        }

        @Override
        public EngineColumn column(String column) {
            return reader(column);
        }

        @Override
        public int find(String keyColumn, String key) {
            Index index = owner.shaped("find|" + name() + "|" + keyColumn, x -> Index.of(this, keyColumn));
            Integer r = index.rows().get(key);
            return r == null ? -1 : r;
        }
    }

    /**
     * One column read through the table's {@link com.ash.drishtiplatform.api.engine.Columns} (buffers of the mapped file for a spilled answer, no copy of the
     * column): the cell by carrier, the way the arrays were read before (a number of an integer column, an integer of a number column,
     * a text of a non-text cell). A list cell is a fresh {@code double[]} each call.
     */
    private static final class Column implements EngineColumn {

        private final com.ash.drishtiplatform.api.engine.Columns cells;
        private final String name;
        private final ColumnSchema.Carrier carrier;
        private final java.nio.DoubleBuffer numbers;
        private final java.nio.LongBuffer integers;

        Column(com.ash.drishtiplatform.api.engine.Columns cells, String name, ColumnSchema.Carrier carrier) {
            this.cells = cells;
            this.name = name;
            this.carrier = carrier;
            this.numbers = carrier == ColumnSchema.Carrier.NUMBER ? cells.numbers(name) : null;
            this.integers = carrier == ColumnSchema.Carrier.INTEGER ? cells.integers(name) : null;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String text(int row) {
            return carrier == ColumnSchema.Carrier.TEXT ? cells.text(name, row) : isNull(row) ? null : String.valueOf(value(row));
        }

        @Override
        public double number(int row) {
            return numbers != null ? numbers.get(row) : integers != null ? (isNull(row) ? Double.NaN : integers.get(row)) : Double.NaN;
        }

        @Override
        public long integer(int row) {
            return integers != null ? integers.get(row) : numbers != null ? (long) numbers.get(row) : 0;
        }

        @Override
        public boolean flag(int row) {
            return carrier == ColumnSchema.Carrier.FLAG && cells.flag(name, row);
        }

        @Override
        public double[] list(int row) {
            if (carrier != ColumnSchema.Carrier.LIST) {
                return null;
            }
            java.nio.DoubleBuffer b = cells.list(name, row);
            if (b == null) {
                return null;
            }
            double[] out = new double[b.remaining()];
            b.duplicate().get(out);
            return out;
        }

        @Override
        public boolean isNull(int row) {
            return cells.isNull(name, row);
        }

        @Override
        public Object value(int row) {
            if (isNull(row)) {
                return null;
            }
            return switch (carrier) {
                case TEXT -> cells.text(name, row);
                case INTEGER -> integers.get(row);
                case NUMBER -> numbers.get(row);
                case FLAG -> cells.flag(name, row);
                case LIST -> list(row);
            };
        }
    }

    /** One column's rows by value (the first row of each), counted in bytes with the answer. */
    private record Index(Map<String, Integer> rows, long bytes) implements Sized {

        static Index of(Columns table, String column) {
            Map<String, Integer> rows = new HashMap<>(Math.max(16, table.rows() * 2));
            long bytes = 64;
            for (int r = 0; r < table.rows(); r++) {
                String v = table.text(column, r);
                if (v != null && rows.putIfAbsent(v, r) == null) {
                    bytes += 72 + 2L * v.length();
                }
            }
            return new Index(rows, bytes);
        }
    }
}
