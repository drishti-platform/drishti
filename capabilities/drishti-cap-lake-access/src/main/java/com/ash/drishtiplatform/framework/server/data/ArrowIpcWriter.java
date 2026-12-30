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
package com.ash.drishtiplatform.framework.server.data;

import com.ash.drishtiplatform.framework.compute.arrow.ArrowMemory;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.vector.BigIntVector;
import org.apache.arrow.vector.BitVector;
import org.apache.arrow.vector.FieldVector;
import org.apache.arrow.vector.Float8Vector;
import org.apache.arrow.vector.IntVector;
import org.apache.arrow.vector.VarCharVector;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.complex.FixedSizeListVector;
import org.apache.arrow.vector.dictionary.Dictionary;
import org.apache.arrow.vector.dictionary.DictionaryProvider;
import org.apache.arrow.vector.ipc.ArrowStreamWriter;
import org.apache.arrow.vector.types.FloatingPointPrecision;
import org.apache.arrow.vector.types.pojo.ArrowType;
import org.apache.arrow.vector.types.pojo.DictionaryEncoding;
import org.apache.arrow.vector.types.pojo.Field;
import org.apache.arrow.vector.types.pojo.FieldType;
import org.apache.arrow.vector.types.pojo.Schema;

/**
 * The one writer of Drishti's table answers (data-transport design 3.2, 3.3; TR15-2): an Apache Arrow IPC <em>stream</em> (schema,
 * dictionaries, record batches of at most {@link #BATCH_ROWS} rows, end of stream) written straight to the caller's stream as it goes, with
 * the official Apache Arrow Java library. Perspective, DuckDB-Wasm, Arrow JS in the browser, Elements' reader and pyarrow read the bytes.
 *
 * <p>Columns are text, 64-bit integers, doubles, booleans and fixed-size lists of doubles (a vector a row: a P&amp;L path,
 * {@link Column#vectors}), each with nulls.
 * Buffers come from a child of {@link ArrowMemory} capped at {@link #MAX_BYTES} (off-heap), allocated once for the first batch and reset
 * (zeroed) for every batch after it, so the memory of an answer is one batch and its dictionaries whatever its row count; everything is
 * closed in {@code finally}, also when the caller goes away half way (the bytes still to come are dropped and the error is rethrown).
 *
 * <p>Rights and masks (3.4): the writer is given only what the person may see. It copies the visible cells into fresh buffers (never a
 * shared buffer with an index list), builds each dictionary from this answer's cells only, and a null cell (a masked cell is null by then)
 * has zeroed value bytes: a value of a hidden row or a masked cell can never ride along in the stream.
 *
 * <p>An answer of at most {@link #BATCH_ROWS} rows is one batch and gives exactly the bytes the single-batch writer of v2.9.11.i_11 gave
 * ({@code ArrowAnswersBitEqualTest}); a larger one is several batches sharing one schema and one set of dictionaries.
 */
public final class ArrowIpcWriter {

    /** The media type of an Arrow IPC stream answer (the dataset and run doors both answer with it). */
    public static final String ARROW = "application/vnd.apache.arrow.stream";

    /** The most rows in one record batch. */
    public static final int BATCH_ROWS = 65_536;

    /** The most off-heap bytes one answer may hold at once (a batch and its dictionaries): 512 MiB. */
    public static final long MAX_BYTES = 512L << 20;

    /** The column kinds of an engine result. */
    public enum Kind { TEXT, INT64, FLOAT64 }

    /**
     * One column: values are {@code String}, {@code Long} or {@code Double} (by kind), or null. With a {@code listSize} above 0 the column
     * is a fixed-size list of doubles (kind {@code FLOAT64}): each value a {@code double[]} of exactly {@code listSize} values (a P&amp;L
     * path, a vector), or null.
     */
    public record Column(String name, Kind kind, Object[] values, int listSize) {

        public Column {
            if (listSize < 0 || listSize > 0 && kind != Kind.FLOAT64) {
                throw new IllegalArgumentException(name + ": a fixed-size list column is of doubles, with a list size of 1 or more");
            }
        }

        /** A column of single values. */
        public Column(String name, Kind kind, Object[] values) {
            this(name, kind, values, 0);
        }

        /** A fixed-size list column of doubles: each row a {@code double[]} of {@code listSize} values, or null. */
        public static Column vectors(String name, int listSize, double[][] values) {
            if (listSize < 1) {
                throw new IllegalArgumentException(name + ": a list size of 1 or more");
            }
            return new Column(name, Kind.FLOAT64, values, listSize);
        }
    }

    /**
     * A table to be written as an Arrow stream: what an HTTP answer carries as its body (the server's {@code ArrowStreamConverter} writes it to
     * the response as it goes, never as a whole {@code byte[]}). {@code dictionaries} and {@code booleans} are column positions.
     */
    public record Stream(List<Column> columns, int rows, Map<String, String> metadata, Set<Integer> dictionaries, Set<Integer> booleans) {

        public Stream {
            columns = List.copyOf(columns);
            metadata = metadata == null ? Map.of() : metadata;
            dictionaries = dictionaries == null ? Set.of() : dictionaries;
            booleans = booleans == null ? Set.of() : booleans;
        }

        /** Writes the stream to {@code out} batch by batch; {@code out} is flushed after each batch and never closed. */
        public void writeTo(OutputStream out) throws IOException {
            ArrowIpcWriter.writeTo(out, this);
        }

        /**
         * The exact length of the stream {@link #writeTo} writes, counted by writing it once to a sink that keeps nothing (an answer that must
         * carry its {@code Content-Length} or audit its exact bytes before the first byte goes out, as a desktop grant does).
         */
        public long streamBytes() {
            long[] n = {0};
            OutputStream count = new OutputStream() {
                @Override
                public void write(int b) {
                    n[0]++;
                }

                @Override
                public void write(byte[] b, int off, int len) {
                    n[0] += len;
                }
            };
            try {
                writeTo(count);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return n[0];
        }

        /** The whole stream in memory: for a consumer in this process (a worker's frame, a test), never for an HTTP answer. */
        public byte[] bytes() {
            ByteArrayOutputStream out = new ByteArrayOutputStream(1024 + Math.min(rows, BATCH_ROWS) * columns.size() * 12);
            try {
                writeTo(out);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return out.toByteArray();
        }
    }

    private ArrowIpcWriter() {}

    /** A table of {@code rows} rows to write as an Arrow stream. */
    public static Stream stream(List<Column> columns, int rows) {
        return new Stream(columns, rows, Map.of(), Set.of(), Set.of());
    }

    /** As above with the schema's custom metadata (an answer sent as Arrow carries the rest of its JSON there, see {@link ArrowAnswers}). */
    public static Stream stream(List<Column> columns, int rows, Map<String, String> metadata) {
        return new Stream(columns, rows, metadata, Set.of(), Set.of());
    }

    /** {@link Stream#bytes()} of {@link #stream(List, int)}: in-process consumers only. */
    public static byte[] write(List<Column> columns, int rows) {
        return stream(columns, rows).bytes();
    }

    /** {@link Stream#bytes()} with metadata: in-process consumers only. */
    public static byte[] write(List<Column> columns, int rows, Map<String, String> metadata) {
        return stream(columns, rows, metadata).bytes();
    }

    /**
     * {@link Stream#bytes()} with the text columns at the positions in {@code dictionaries} written as dictionaries (each distinct value of
     * this answer once, in a dictionary batch of its own, id = the column's position, and the cells as 32-bit indices) and the columns at
     * {@code booleans} as Arrow booleans (values {@code Boolean} or null, whatever the column's kind says): in-process consumers only.
     */
    public static byte[] write(List<Column> columns, int rows, Map<String, String> metadata, Set<Integer> dictionaries, Set<Integer> booleans) {
        return new Stream(columns, rows, metadata, dictionaries, booleans).bytes();
    }

    /** The one writer: schema, dictionaries, batches of at most {@link #BATCH_ROWS} rows, end of stream. */
    static void writeTo(OutputStream target, Stream s) throws IOException {
        List<Column> columns = s.columns();
        int rows = s.rows();
        Guarded out = new Guarded(target);
        List<FieldVector> dictVectors = new ArrayList<>();
        BufferAllocator alloc = ArrowMemory.child("arrow-answer", MAX_BYTES);
        try {
            DictionaryProvider.MapDictionaryProvider provider = new DictionaryProvider.MapDictionaryProvider();
            List<Field> fields = new ArrayList<>(columns.size());
            List<Map<Object, Integer>> indexes = new ArrayList<>(columns.size());
            for (int c = 0; c < columns.size(); c++) {
                Column col = columns.get(c);
                if (s.booleans().contains(c)) {
                    fields.add(new Field(col.name(), FieldType.nullable(ArrowType.Bool.INSTANCE), null));
                    indexes.add(null);
                } else if (col.kind() == Kind.TEXT && s.dictionaries().contains(c)) {
                    Map<Object, Integer> index = new LinkedHashMap<>();       // this answer's cells only (3.4): never a table's or a cache's
                    for (int r = 0; r < rows; r++) {
                        Object v = col.values()[r];
                        if (v != null) {
                            index.computeIfAbsent(v, k -> index.size());
                        }
                    }
                    DictionaryEncoding enc = new DictionaryEncoding(c, false, new ArrowType.Int(32, true));
                    VarCharVector values = new VarCharVector(new Field(col.name(), FieldType.nullable(ArrowType.Utf8.INSTANCE), null), alloc);
                    dictVectors.add(values);
                    values.allocateNew(index.size());
                    int i = 0;
                    for (Object v : index.keySet()) {
                        values.setSafe(i++, ((String) v).getBytes(StandardCharsets.UTF_8));
                    }
                    values.setValueCount(index.size());
                    provider.put(new Dictionary(values, enc));
                    // the root holds the indices (Arrow Java's in-memory form); the writer puts the values' type in the message
                    fields.add(new Field(col.name(), new FieldType(true, enc.getIndexType(), enc), null));
                    indexes.add(index);
                } else if (col.listSize() > 0) {
                    checkVectors(col, rows);
                    Field item = new Field("item", FieldType.notNullable(new ArrowType.FloatingPoint(FloatingPointPrecision.DOUBLE)), null);
                    fields.add(new Field(col.name(), FieldType.nullable(new ArrowType.FixedSizeList(col.listSize())), List.of(item)));
                    indexes.add(null);
                } else {
                    fields.add(new Field(col.name(), FieldType.nullable(type(col.kind())), null));
                    indexes.add(null);
                }
            }
            try (VectorSchemaRoot root = VectorSchemaRoot.create(new Schema(fields, s.metadata().isEmpty() ? null : s.metadata()), alloc);
                    ArrowStreamWriter writer = new ArrowStreamWriter(root, provider, java.nio.channels.Channels.newChannel(out))) {
                writer.start();
                int from = 0;
                do {
                    int n = Math.min(BATCH_ROWS, rows - from);
                    for (int c = 0; c < columns.size(); c++) {
                        FieldVector v = root.getVector(c);
                        if (from == 0) {
                            v.setInitialCapacity(Math.max(n, 1));
                            v.allocateNew();
                        } else {
                            v.reset();                                      // the same buffers, zeroed: a null slot holds no earlier value
                        }
                        fill(v, columns.get(c), from, n, s.booleans().contains(c), indexes.get(c));
                    }
                    root.setRowCount(n);
                    writer.writeBatch();
                    out.flush();
                    from += n;
                } while (from < rows);
                writer.end();
            }
            out.rethrow();
        } finally {
            dictVectors.forEach(FieldVector::close);
            alloc.close();
        }
    }

    /** A fixed-size list column holds a {@code double[]} of exactly its list size, or null, in every row. */
    private static void checkVectors(Column col, int rows) {
        for (int r = 0; r < rows; r++) {
            Object v = col.values()[r];
            if (v != null && !(v instanceof double[] d && d.length == col.listSize())) {
                throw new IllegalArgumentException(col.name() + ": row " + r + " is not a double[] of " + col.listSize() + " values");
            }
        }
    }

    private static ArrowType type(Kind kind) {
        return switch (kind) {
            case TEXT -> ArrowType.Utf8.INSTANCE;
            case INT64 -> new ArrowType.Int(64, true);
            case FLOAT64 -> new ArrowType.FloatingPoint(FloatingPointPrecision.DOUBLE);
        };
    }

    /**
     * Rows {@code from .. from + n} of a column into its vector at 0..n: booleans as bits, a dictionary column as 32-bit indices, else by kind.
     * A null cell is only marked null: its value bytes stay the zeroes the buffer was allocated or reset with.
     */
    private static void fill(FieldVector vector, Column col, int from, int n, boolean bool, Map<Object, Integer> index) {
        Object[] v = col.values();
        if (bool) {
            BitVector b = (BitVector) vector;
            for (int i = 0; i < n; i++) {
                Object x = v[from + i];
                if (x == null) {
                    b.setNull(i);
                } else {
                    b.setSafe(i, Boolean.TRUE.equals(x) ? 1 : 0);
                }
            }
        } else if (col.listSize() > 0) {
            FixedSizeListVector list = (FixedSizeListVector) vector;
            Float8Vector items = (Float8Vector) list.getDataVector();
            int size = col.listSize();
            for (int i = 0; i < n; i++) {
                if (v[from + i] instanceof double[] d) {
                    int at = list.startNewValue(i);
                    for (int k = 0; k < size; k++) {
                        items.setSafe(at + k, d[k]);
                    }
                } else {
                    list.setNull(i);
                    for (int k = 0; k < size; k++) {                    // the items are not nullable: a null row's slots are valid zeroes
                        items.setSafe(i * size + k, 0.0);
                    }
                }
            }
        } else if (index != null) {
            IntVector ix = (IntVector) vector;
            for (int i = 0; i < n; i++) {
                Object x = v[from + i];
                if (x == null) {
                    ix.setNull(i);
                } else {
                    ix.setSafe(i, index.get(x));
                }
            }
        } else {
            switch (col.kind()) {
                case TEXT -> {
                    VarCharVector s = (VarCharVector) vector;
                    for (int i = 0; i < n; i++) {
                        Object x = v[from + i];
                        if (x == null) {
                            s.setNull(i);
                        } else {
                            s.setSafe(i, ((String) x).getBytes(StandardCharsets.UTF_8));
                        }
                    }
                }
                case INT64 -> {
                    BigIntVector l = (BigIntVector) vector;
                    for (int i = 0; i < n; i++) {
                        Object x = v[from + i];
                        if (x == null) {
                            l.setNull(i);
                        } else {
                            l.setSafe(i, ((Number) x).longValue());
                        }
                    }
                }
                case FLOAT64 -> {
                    Float8Vector d = (Float8Vector) vector;
                    for (int i = 0; i < n; i++) {
                        Object x = v[from + i];
                        if (x == null) {
                            d.setNull(i);
                        } else {
                            d.setSafe(i, ((Number) x).doubleValue());
                        }
                    }
                }
            }
        }
        vector.setValueCount(n);
    }

    /**
     * The caller's stream as the Arrow writer sees it: never closed (the servlet's response belongs to the server), and once a write fails (the
     * caller went away) every byte after it is dropped, so the writer can still be closed and give its buffers back; the first failure is
     * rethrown when the stream is done.
     */
    private static final class Guarded extends OutputStream {
        private final OutputStream out;
        private IOException failed;

        Guarded(OutputStream out) {
            this.out = out;
        }

        @Override
        public void write(int b) throws IOException {
            if (failed == null) {
                try {
                    out.write(b);
                } catch (IOException e) {
                    failed = e;
                    throw e;
                }
            }
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            if (failed == null) {
                try {
                    out.write(b, off, len);
                } catch (IOException e) {
                    failed = e;
                    throw e;
                }
            }
        }

        @Override
        public void flush() throws IOException {
            if (failed == null) {
                try {
                    out.flush();
                } catch (IOException e) {
                    failed = e;
                    throw e;
                }
            }
        }

        @Override
        public void close() {
            // never closes the caller's stream
        }

        void rethrow() throws IOException {
            if (failed != null) {
                throw failed;
            }
        }
    }
}
