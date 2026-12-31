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
 * The one writer of Drishti's table answers (data-transport design 3.2, 3.3: batched and streamed): an Apache Arrow IPC <em>stream</em> (schema,
 * dictionaries, record batches of at most {@link #BATCH_ROWS} rows, end of stream) written straight to the caller's stream as it goes, with
 * the official Apache Arrow Java library. Perspective, DuckDB-Wasm, Arrow JS in the browser, Elements' reader and pyarrow read the bytes.
 *
 * <p>Columns are text, 64-bit integers, doubles, booleans and fixed-size lists of doubles (a vector a row: a P&amp;L path,
 * {@link Column#vectors}), each with nulls.
 * Buffers come from a child of {@link ArrowMemory} capped at {@link #MAX_BYTES} (off-heap; all answers together at {@link #TOTAL_BYTES},
 * checked before the first byte), batches sized by row width ({@link #BATCH_BYTES}), allocated once for the first batch and reset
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

    /**
     * Whether {@code bytes} is a whole stream: the framing walked to the end-of-stream marker as its last message. A stream this writer
     * stopped part-way has no marker, so a reader that asks this never takes a cut answer for a short one.
     */
    public static boolean complete(byte[] bytes) {
        return com.ash.drishtiplatform.framework.server.net.ArrowFraming.complete(bytes);
    }

    /** The most rows in one record batch. */
    public static final int BATCH_ROWS = 65_536;

    /** The body a batch aims at: rows a batch are {@link #batchRows} (at most {@link #BATCH_ROWS}, fewer for wide rows). */
    public static final long BATCH_BYTES = 16L << 20;

    /** The most off-heap bytes one answer may hold at once (its batch and its dictionaries): 64 MiB. */
    public static final long MAX_BYTES = 64L << 20;

    /**
     * The most off-heap bytes every answer being written holds together: 256 MiB, half the launchers' default Arrow budget
     * ({@code tools/lake/memory_caps.py}), so slow readers can never take the exchange's or Flight's share. An answer that would not fit
     * is refused before its first byte (busy, as a download is); a batch that would pass it fails the answer, which is then aborted.
     */
    public static final long TOTAL_BYTES = 256L << 20;

    /** How long one answer may take to write: a caller that reads slower than this is cut off (the stream is aborted, never ended). */
    public static final java.time.Duration WRITE_DEADLINE = java.time.Duration.ofMinutes(10);

    /** The parent of every answer's allocator (capped at {@link #TOTAL_BYTES}): what admission counts. */
    private static final BufferAllocator ANSWERS = ArrowMemory.child("arrow-answers", TOTAL_BYTES);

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
            CountingSink count = new CountingSink();
            try {
                writeTo(count);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return count.count();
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

    // -- the one encode core: field factory, dictionary builder, run, counting sink; every Arrow stream of the
    // -- server goes through run(): the heap front end (Stream) here, the desktop grants' off-heap accumulator (Batches)

    /** Fills the root with the next batch: the rows it put there (at most {@link #BATCH_ROWS}), or -1 when there are no more. */
    @FunctionalInterface
    public interface BatchFiller {
        /**
         * @param root  the one root of the stream: its vectors keep their buffers from batch to batch
         * @param batch 0 for the first batch, then 1, 2...: on 0 allocate ({@link #allocate}), after it reset ({@link #reuse})
         */
        int fill(VectorSchemaRoot root, int batch) throws IOException;
    }

    /** A column's field: text, int64, float64 or boolean; text as 32-bit dictionary codes when {@code dictionaryId >= 0}; a fixed-size list of float64 when {@code listSize > 0}. */
    public static Field field(String name, Kind kind, boolean bool, long dictionaryId, int listSize) {
        if (bool) {
            return new Field(name, FieldType.nullable(ArrowType.Bool.INSTANCE), null);
        }
        if (listSize > 0) {
            Field item = new Field("item", FieldType.notNullable(new ArrowType.FloatingPoint(FloatingPointPrecision.DOUBLE)), null);
            return new Field(name, FieldType.nullable(new ArrowType.FixedSizeList(listSize)), List.of(item));
        }
        if (kind == Kind.TEXT && dictionaryId >= 0) {
            // the root holds the indices (Arrow Java's in-memory form); the writer puts the values' type in the message
            DictionaryEncoding enc = new DictionaryEncoding(dictionaryId, false, new ArrowType.Int(32, true));
            return new Field(name, new FieldType(true, enc.getIndexType(), enc), null);
        }
        return new Field(name, FieldType.nullable(type(kind)), null);
    }

    /**
     * A dictionary of {@code field} (made by {@link #field} with a dictionary id) holding {@code values} in order (the code of a value is its
     * position): built from this answer's cells only (3.4), never a table's or a cache's. Its vector is the caller's to close.
     */
    public static Dictionary dictionary(Field field, java.util.Collection<String> values, BufferAllocator alloc) {
        VarCharVector v = new VarCharVector(new Field(field.getName(), FieldType.nullable(ArrowType.Utf8.INSTANCE), null), alloc);
        try {
            v.allocateNew(values.size());
            int i = 0;
            for (String x : values) {
                v.setSafe(i++, x.getBytes(StandardCharsets.UTF_8));
            }
            v.setValueCount(values.size());
            return new Dictionary(v, field.getDictionary());
        } catch (RuntimeException e) {
            v.close();
            throw e;
        }
    }

    /** First batch: a vector's buffers for {@code rows} rows, zeroed. */
    public static void allocate(FieldVector v, int rows) {
        v.setInitialCapacity(Math.max(rows, 1));
        v.allocateNew();
    }

    /** Every batch after the first: the same buffers, zeroed, so a null slot holds no earlier value. */
    public static void reuse(FieldVector v) {
        v.reset();
    }

    /**
     * The one stream writer: schema ({@code fields} and {@code metadata}), the dictionaries of {@code provider} once before the first batch,
     * then the batches {@code filler} puts in one root (at least one, empty when there are no rows), end of stream; {@code out} is flushed
     * after each batch and never closed. The root comes from {@code alloc} and is closed here; {@code alloc} and the dictionaries stay the
     * caller's. A caller that goes away half way: the bytes after the failure are dropped so every buffer is given back, then it is rethrown.
     */
    public static void run(OutputStream target, List<Field> fields, Map<String, String> metadata, DictionaryProvider provider, BufferAllocator alloc,
            BatchFiller filler) throws IOException {
        Guarded out = new Guarded(target);
        long deadline = System.nanoTime() + WRITE_DEADLINE.toNanos();
        try (VectorSchemaRoot root = VectorSchemaRoot.create(new Schema(fields, metadata == null || metadata.isEmpty() ? null : metadata), alloc);
                ArrowStreamWriter writer = new ArrowStreamWriter(root, provider, java.nio.channels.Channels.newChannel(out))) {
            try {
                writer.start();
                for (int batch = 0; ; batch++) {
                    int n = filler.fill(root, batch);
                    if (n < 0) {
                        break;
                    }
                    if (n > BATCH_ROWS) {
                        throw new IllegalStateException("a batch holds at most " + BATCH_ROWS + " rows, not " + n);
                    }
                    root.setRowCount(n);
                    writer.writeBatch();
                    out.flush();
                    if (System.nanoTime() - deadline > 0) {
                        throw new IOException("the answer took longer than " + WRITE_DEADLINE.toMinutes() + " minutes to write: the caller reads too slowly");
                    }
                }
                writer.end();
            } catch (Throwable t) {
                // any failure (a filler, the allocator's cap, the caller gone, the deadline): nothing more goes out, the end marker included,
                // so the reader sees a broken stream and never a valid one with fewer rows; closing the writer then only gives buffers back
                out.abort(t);
                throw t;
            }
        }
        out.rethrow();
    }

    /**
     * Rows a batch for columns of these kinds: the body of one batch stays near {@link #BATCH_BYTES} (text counted at 32 bytes, as the
     * compute exchange's {@code ArrowIpc.batchRows} does), at least 1 and at most {@link #BATCH_ROWS}.
     */
    public static int batchRows(List<Column> columns, Set<Integer> booleans, Set<Integer> dictionaries) {
        return (int) Math.max(1, Math.min(BATCH_ROWS, BATCH_BYTES / rowBytes(columns, booleans, dictionaries)));
    }

    /** The bytes one row of these columns takes in a batch, as {@link #batchRows} counts them. */
    static long rowBytes(List<Column> columns, Set<Integer> booleans, Set<Integer> dictionaries) {
        long rowBytes = 1;
        for (int c = 0; c < columns.size(); c++) {
            Column col = columns.get(c);
            rowBytes += booleans.contains(c) ? 1 : col.listSize() > 0 ? 8L * col.listSize() : col.kind() == Kind.TEXT ? dictionaries.contains(c) ? 4 : 32 : 8;
        }
        return rowBytes;
    }

    /** The one counting sink: counts the bytes written to it and keeps none (an exact length before sending). */
    public static final class CountingSink extends OutputStream {
        private long count;

        @Override
        public void write(int b) {
            count++;
        }

        @Override
        public void write(byte[] b, int off, int len) {
            count += len;
        }

        public long count() {
            return count;
        }
    }

    /**
     * Admission: refused (busy, before a byte is written) when the answers being written hold so much that this one's first batch would not
     * fit under {@link #TOTAL_BYTES}.
     */
    static void admit(long firstBatchBytes) {
        long held = ANSWERS.getAllocatedMemory();
        if (held + firstBatchBytes > TOTAL_BYTES) {
            throw new com.ash.drishtiplatform.api.error.DrishtiException(com.ash.drishtiplatform.api.error.ErrorCode.BUSY_DOWNLOAD,
                    "The server is very busy right now: the table answers being sent hold " + (held >> 20) + " MiB of the " + (TOTAL_BYTES >> 20)
                            + " MiB they may share. Try again in a few seconds");
        }
    }

    /** Bytes in use by the answers being written now (all of them, off-heap). */
    public static long answersAllocated() {
        return ANSWERS.getAllocatedMemory();
    }

    /** The heap front end on the core: the columns' cells, in slices of {@link #batchRows} rows, from a capped child of {@link ArrowMemory}. */
    static void writeTo(OutputStream target, Stream s) throws IOException {
        List<Column> columns = s.columns();
        int rows = s.rows();
        int step = batchRows(columns, s.booleans(), s.dictionaries());
        admit(Math.min(Math.max(rows, 1), step) * rowBytes(columns, s.booleans(), s.dictionaries()));
        List<FieldVector> dictVectors = new ArrayList<>();
        BufferAllocator alloc = ANSWERS.newChildAllocator("arrow-answer", 0, MAX_BYTES);
        try {
            DictionaryProvider.MapDictionaryProvider provider = new DictionaryProvider.MapDictionaryProvider();
            List<Field> fields = new ArrayList<>(columns.size());
            List<Map<Object, Integer>> indexes = new ArrayList<>(columns.size());
            for (int c = 0; c < columns.size(); c++) {
                Column col = columns.get(c);
                boolean bool = s.booleans().contains(c);
                boolean dict = !bool && col.kind() == Kind.TEXT && col.listSize() == 0 && s.dictionaries().contains(c);
                if (col.listSize() > 0) {
                    checkVectors(col, rows);
                }
                Field f = field(col.name(), col.kind(), bool, dict ? c : -1, bool ? 0 : col.listSize());
                fields.add(f);
                if (dict) {
                    Map<Object, Integer> index = new LinkedHashMap<>();
                    for (int r = 0; r < rows; r++) {
                        Object v = col.values()[r];
                        if (v != null) {
                            index.computeIfAbsent(v, k -> index.size());
                        }
                    }
                    List<String> values = new ArrayList<>(index.size());
                    index.keySet().forEach(k -> values.add((String) k));
                    Dictionary d = dictionary(f, values, alloc);
                    dictVectors.add(d.getVector());
                    provider.put(d);
                    indexes.add(index);
                } else {
                    indexes.add(null);
                }
            }
            run(target, fields, s.metadata(), provider, alloc, (root, batch) -> {
                long at = (long) batch * step;
                if (batch > 0 && at >= rows) {
                    return -1;
                }
                int from = (int) at;
                int n = Math.min(step, rows - from);
                for (int c = 0; c < columns.size(); c++) {
                    FieldVector v = root.getVector(c);
                    if (batch == 0) {
                        allocate(v, n);
                    } else {
                        reuse(v);
                    }
                    fill(v, columns.get(c), from, n, s.booleans().contains(c), indexes.get(c));
                }
                return n;
            });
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
     * An Arrow IPC stream of many record batches, built whole before a byte is sent (desktop grants): the batches are appended into
     * off-heap vectors of one child allocator of {@link ArrowMemory} (capped, so the memory is counted with the rest and a runaway build fails
     * there), text columns are dictionary-encoded as they come (32-bit codes; each distinct value once, in one dictionary batch written
     * before the first record batch), and {@link #write} sends schema, dictionaries, the batches and the end of stream. The stream's length is
     * known before sending ({@link #streamBytes}), so an answer can carry its {@code Content-Length} and its audit line the exact bytes. No
     * body compression (a JavaScript reader would need codecs). {@link #close} gives every buffer back.
     */
    public static final class Batches implements AutoCloseable {

        /** The wire types of a column. */
        public enum Type { FLOAT64, INT64, BOOL, TEXT, FLOAT64_VECTOR }

        /**
         * One column.
         *
         * @param name  its name
         * @param type  its type
         * @param width the vector width of a {@link Type#FLOAT64_VECTOR} column, else 0
         */
        public record Spec(String name, Type type, int width) {
            public Spec {
                if (type == Type.FLOAT64_VECTOR && width <= 0) {
                    throw new IllegalArgumentException(name + ": a vector column needs a width");
                }
            }
        }

        private final List<Spec> specs;
        private final BufferAllocator alloc;
        private final Schema batchSchema;
        private final List<VectorSchemaRoot> batches = new ArrayList<>();
        private final List<Map<String, Integer>> dictionaries = new ArrayList<>();
        private final List<FieldVector> dictVectors = new ArrayList<>();
        private DictionaryProvider.MapDictionaryProvider provider;
        private VectorSchemaRoot open;
        private long rows;
        private long body;
        /** The dictionaries' body bytes so far: 4 (an offset) plus the UTF-8 bytes of each distinct value, counted when it first enters. */
        private long dictBytes;
        private int dictColumns;
        private boolean closed;

        /**
         * @param name  the allocator's name (leak reports)
         * @param specs the columns, in order
         * @param limit the most off-heap bytes the build may take (the allocator's hard cap; a caller checks {@link #bodyBytes} for its own)
         */
        public Batches(String name, List<Spec> specs, long limit) {
            this.specs = List.copyOf(specs);
            List<Field> fields = new ArrayList<>();
            for (int c = 0; c < this.specs.size(); c++) {
                fields.add(field(c, this.specs.get(c)));
                dictionaries.add(this.specs.get(c).type() == Type.TEXT ? new LinkedHashMap<>() : null);
                dictColumns += this.specs.get(c).type() == Type.TEXT ? 1 : 0;
            }
            this.batchSchema = new Schema(fields);
            this.alloc = ArrowMemory.child(name, limit);
        }

        /** The column's field, from the writer's one field factory (text as dictionary codes, the dictionary's id its position). */
        private static Field field(int c, Spec s) {
            return switch (s.type()) {
                case FLOAT64 -> ArrowIpcWriter.field(s.name(), Kind.FLOAT64, false, -1, 0);
                case INT64 -> ArrowIpcWriter.field(s.name(), Kind.INT64, false, -1, 0);
                case BOOL -> ArrowIpcWriter.field(s.name(), Kind.INT64, true, -1, 0);
                case TEXT -> ArrowIpcWriter.field(s.name(), Kind.TEXT, false, c, 0);
                case FLOAT64_VECTOR -> ArrowIpcWriter.field(s.name(), Kind.FLOAT64, false, -1, s.width());
            };
        }

        /** The columns. */
        public List<Spec> specs() {
            return specs;
        }

        /** Starts a batch of {@code n} rows (1 to 65 536); every column is then filled once, and {@link #end} seals it. */
        public void begin(int n) {
            if (open != null || closed) {
                throw new IllegalStateException("a batch is open, or the stream is closed");
            }
            if (n <= 0 || n > BATCH_ROWS) {
                throw new IllegalArgumentException("a batch holds 1 to " + BATCH_ROWS + " rows, not " + n);
            }
            open = VectorSchemaRoot.create(batchSchema, alloc);
            open.setRowCount(n);
        }

        private <V extends FieldVector> V vector(int c, Type type, Class<V> cls) {
            if (open == null) {
                throw new IllegalStateException("no batch is open");
            }
            Spec s = specs.get(c);
            if (s.type() != type) {
                throw new IllegalArgumentException(s.name() + " is " + s.type() + ", not " + type);
            }
            return cls.cast(open.getVector(c));
        }

        private int n() {
            return open.getRowCount();
        }

        private static boolean isNull(java.util.BitSet nulls, int i) {
            return nulls != null && nulls.get(i);
        }

        /** A float64 column of the open batch. */
        public void float64(int c, double[] v, java.util.BitSet nulls) {
            Float8Vector d = vector(c, Type.FLOAT64, Float8Vector.class);
            int n = n();
            need(v.length >= n, c);
            d.allocateNew(n);
            for (int i = 0; i < n; i++) {
                if (isNull(nulls, i)) {
                    d.set(i, 0);                       // a null (or masked) slot sends zero, never the source's value
                    d.setNull(i);
                } else {
                    d.set(i, v[i]);
                }
            }
            d.setValueCount(n);
        }

        /** An int64 column of the open batch. */
        public void int64(int c, long[] v, java.util.BitSet nulls) {
            BigIntVector d = vector(c, Type.INT64, BigIntVector.class);
            int n = n();
            need(v.length >= n, c);
            d.allocateNew(n);
            for (int i = 0; i < n; i++) {
                if (isNull(nulls, i)) {
                    d.set(i, 0);                       // a null (or masked) slot sends zero, never the source's value
                    d.setNull(i);
                } else {
                    d.set(i, v[i]);
                }
            }
            d.setValueCount(n);
        }

        /** A boolean column of the open batch. */
        public void bool(int c, boolean[] v, java.util.BitSet nulls) {
            BitVector d = vector(c, Type.BOOL, BitVector.class);
            int n = n();
            need(v.length >= n, c);
            d.allocateNew(n);
            for (int i = 0; i < n; i++) {
                if (isNull(nulls, i)) {
                    d.set(i, 0);                       // a null (or masked) slot sends zero, never the source's value
                    d.setNull(i);
                } else {
                    d.set(i, v[i] ? 1 : 0);
                }
            }
            d.setValueCount(n);
        }

        /** A text column of the open batch (a null entry: no value), encoded against the column's dictionary. */
        public void text(int c, String[] v) {
            IntVector d = vector(c, Type.TEXT, IntVector.class);
            int n = n();
            need(v.length >= n, c);
            Map<String, Integer> index = dictionaries.get(c);
            d.allocateNew(n);
            for (int i = 0; i < n; i++) {
                if (v[i] == null) {
                    d.set(i, 0);
                    d.setNull(i);
                } else {
                    Integer code = index.get(v[i]);
                    if (code == null) {
                        code = index.size();
                        index.put(v[i], code);
                        dictBytes += 4 + utf8Length(v[i]);
                    }
                    d.set(i, code);
                }
            }
            d.setValueCount(n);
        }

        /** A fixed-width float64 vector column of the open batch: {@code width} values a row, row after row; a null row sends zeros. */
        public void float64Vector(int c, double[] v, java.util.BitSet nulls) {
            org.apache.arrow.vector.complex.FixedSizeListVector d = vector(c, Type.FLOAT64_VECTOR, org.apache.arrow.vector.complex.FixedSizeListVector.class);
            int n = n();
            int w = specs.get(c).width();
            need(v.length >= (long) n * w, c);
            d.setInitialCapacity(n);
            d.allocateNew();
            Float8Vector items = (Float8Vector) d.getDataVector();
            for (int i = 0; i < n; i++) {
                boolean none = isNull(nulls, i);
                if (none) {
                    d.setNull(i);
                } else {
                    d.setNotNull(i);
                }
                for (int j = 0; j < w; j++) {          // a null (or masked) row sends zeros: its values never travel
                    items.set(i * w + j, none ? 0.0 : v[i * w + j]);
                }
            }
            d.setValueCount(n);
        }

        private void need(boolean ok, int c) {
            if (!ok) {
                throw new IllegalArgumentException(specs.get(c).name() + ": fewer values than the batch's " + n() + " rows");
            }
        }

        /** Seals the open batch (every column must have been filled); its body bytes join {@link #bodyBytes}. */
        public void end() {
            if (open == null) {
                throw new IllegalStateException("no batch is open");
            }
            int n = n();
            for (int c = 0; c < specs.size(); c++) {
                FieldVector v = open.getVector(c);
                if (v.getValueCount() != n) {
                    VectorSchemaRoot bad = open;
                    open = null;
                    bad.close();
                    throw new IllegalArgumentException(specs.get(c).name() + " was not filled for the batch's " + n + " rows");
                }
                body += v.getBufferSize();
            }
            batches.add(open);
            rows += n;
            open = null;
        }

        /** Rows in the sealed batches. */
        public long rows() {
            return rows;
        }

        /** The distinct values of a text column so far (0 for another column). */
        public int distinct(int c) {
            Map<String, Integer> d = dictionaries.get(c);
            return d == null ? 0 : d.size();
        }

        /**
         * The body bytes of the sealed batches and of the dictionaries so far, exactly: each batch's buffers, and per dictionary its offsets
         * (one more than its values), its UTF-8 bytes and its validity bits. Kept as the values arrive: no pass over the dictionaries.
         */
        public long bodyBytes() {
            long validity = 0;
            for (Map<String, Integer> d : dictionaries) {
                if (d != null) {
                    validity += (d.size() + 7L) / 8;
                }
            }
            return body + dictBytes + 4L * dictColumns + validity;
        }

        /** The sealed batches' body bytes (without the dictionaries). */
        public long batchBytes() {
            return body;
        }

        /** Off-heap bytes held now (the allocator's own count, with Arrow's rounding of each buffer). */
        public long allocated() {
            return alloc.getAllocatedMemory();
        }

        /**
         * What a batch of {@code n} rows will take off-heap, Arrow's rounding included (a buffer under 16 MiB is rounded up to a power of two):
         * what a caller adds to {@link #allocated} to refuse a batch <em>before</em> it is copied.
         */
        public long allocationFor(int n) {
            long total = 0;
            for (Spec s : specs) {
                long data = switch (s.type()) {
                    case FLOAT64, INT64 -> 8L * n;
                    case BOOL -> (n + 7L) / 8;
                    case TEXT -> 4L * n;
                    case FLOAT64_VECTOR -> 8L * n * s.width();
                };
                total += rounded(data) + rounded((n + 7L) / 8);
                if (s.type() == Type.FLOAT64_VECTOR) {
                    total += rounded((n * (long) s.width() + 7) / 8);   // the items' own validity
                }
            }
            return total;
        }

        private static long rounded(long size) {
            if (size <= 1) {
                return Math.max(0, size);
            }
            return size < (16L << 20) ? Long.highestOneBit(size - 1) << 1 : size;
        }

        private static long utf8Length(String s) {
            long n = 0;
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch < 0x80) {
                    n += 1;
                } else if (ch < 0x800) {
                    n += 2;
                } else if (Character.isHighSurrogate(ch) && i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
                    n += 4;
                    i++;
                } else {
                    n += 3;
                }
            }
            return n;
        }

        /** Builds the dictionaries (once); afterwards no batch may be added. */
        private DictionaryProvider.MapDictionaryProvider seal() {
            if (provider != null) {
                return provider;
            }
            if (open != null) {
                throw new IllegalStateException("a batch is still open");
            }
            provider = new DictionaryProvider.MapDictionaryProvider();
            for (int c = 0; c < specs.size(); c++) {
                Map<String, Integer> index = dictionaries.get(c);
                if (index == null) {
                    continue;
                }
                Dictionary d = ArrowIpcWriter.dictionary(batchSchema.getFields().get(c), index.keySet(), alloc);
                dictVectors.add(d.getVector());
                provider.put(d);
            }
            return provider;
        }

        /** The exact length of the stream {@link #write} sends with this metadata (written once to the counting sink: no copy kept). */
        public long streamBytes(Map<String, String> metadata) throws IOException {
            CountingSink counter = new CountingSink();
            write(counter, metadata);
            return counter.count();
        }

        /**
         * Writes the stream through the writer's one {@link ArrowIpcWriter#run}: the schema with {@code metadata}, the dictionaries, every
         * sealed batch (loaded into the stream's root by reference, not copied) and the end of stream; {@code out} is never closed.
         */
        public void write(OutputStream out, Map<String, String> metadata) throws IOException {
            DictionaryProvider.MapDictionaryProvider p = seal();
            run(out, batchSchema.getFields(), metadata, p, alloc, (root, k) -> {
                if (batches.isEmpty() && k == 0) {                      // no rows: one empty batch, as every stream of the server
                    root.getFieldVectors().forEach(v -> ArrowIpcWriter.allocate(v, 0));
                    return 0;
                }
                if (k >= batches.size()) {
                    return -1;
                }
                VectorSchemaRoot b = batches.get(k);
                try (org.apache.arrow.vector.ipc.message.ArrowRecordBatch rb = new org.apache.arrow.vector.VectorUnloader(b).getRecordBatch()) {
                    new org.apache.arrow.vector.VectorLoader(root).load(rb);
                }
                return b.getRowCount();
            });
        }

        /** Gives every buffer back (the batches, the dictionaries, the allocator). */
        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            if (open != null) {
                open.close();
                open = null;
            }
            batches.forEach(VectorSchemaRoot::close);
            batches.clear();
            dictVectors.forEach(FieldVector::close);
            dictVectors.clear();
            alloc.close();
        }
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

        /** Nothing more goes out: the stream is broken off where it is (no end marker). */
        void abort(Throwable t) {
            if (failed == null) {
                failed = t instanceof IOException e ? e : new IOException("the answer failed while it was written: " + t, t);
            }
        }

        void rethrow() throws IOException {
            if (failed != null) {
                throw failed;
            }
        }
    }
}
