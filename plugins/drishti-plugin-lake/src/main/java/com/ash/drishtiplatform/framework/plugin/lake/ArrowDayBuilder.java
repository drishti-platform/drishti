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
package com.ash.drishtiplatform.framework.plugin.lake;

import com.ash.drishtiplatform.api.BulkRead;
import com.ash.drishtiplatform.api.engine.ColumnSchema.Carrier;
import com.ash.drishtiplatform.api.engine.Columns;
import com.ash.drishtiplatform.api.engine.Lease;
import com.ash.drishtiplatform.api.engine.VectorViews;
import com.ash.drishtiplatform.api.hot.HotBuilder;
import com.ash.drishtiplatform.api.hot.HotInputs;
import com.ash.drishtiplatform.api.hot.HotMapper;
import com.ash.drishtiplatform.api.hot.HotStamping;
import com.ash.drishtiplatform.api.hot.HotView;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.DoubleBuffer;
import java.nio.IntBuffer;
import java.nio.LongBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.memory.RootAllocator;
import org.apache.arrow.vector.FieldVector;
import org.apache.arrow.vector.Float8Vector;
import org.apache.arrow.vector.IntVector;
import org.apache.arrow.vector.VarCharVector;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.complex.FixedSizeListVector;
import org.apache.arrow.vector.ipc.ArrowFileWriter;
import org.apache.arrow.vector.types.FloatingPointPrecision;
import org.apache.arrow.vector.types.pojo.ArrowType;
import org.apache.arrow.vector.types.pojo.Field;
import org.apache.arrow.vector.types.pojo.FieldType;
import org.apache.arrow.vector.types.pojo.Schema;
import org.apache.arrow.flatbuf.Footer;
import org.apache.arrow.flatbuf.Message;
import org.apache.arrow.flatbuf.RecordBatch;
import org.apache.arrow.flatbuf.Type;

/**
 * The hot source entry of one table date, format {@code arrow-day-1}: an Apache Arrow IPC file, uncompressed, one record batch, written
 * with the official library; the reader maps it and answers {@link Columns} and vector views straight over the mapped bytes (the footer
 * and the batch's buffer table are read as flatbuffers, nothing of the data is copied to the heap). Fields: the ids {@code $id} (utf8),
 * {@code n:<path>} (float8, NaN is a missing number), {@code t:<path>} (utf8, null is a missing text), and per vector column
 * {@code v:<name>} (a fixed-size list of float8, the vector padded with zeros to the widest, a null list is a missing vector) with
 * {@code l:<name>} (int32, each row's own length, {@code -1} for a missing vector).
 *
 * <p>Every buffer of a column is mapped on its own ({@code HotMapper.map(file, offset, length)}, at most {@link #MAX_BYTES} each: a Java
 * ByteBuffer is int-sized), so a file of any size maps as long as each column fits. A column with a buffer over the cap is not mapped: the
 * node reads it cold, and {@link Mapped#coldNotes()} names it in the hot status and health. A vector column too large to be held while the
 * file is written is left out of it, named in the schema's metadata ({@code cold:<name>}, the bytes it needs) and read cold the same way; a
 * node with room for it writes the file again. Every buffer starts on an 8-byte boundary (what
 * the official Arrow library writes); the reader asserts it.
 */
final class ArrowDayBuilder implements HotBuilder, HotStamping, com.ash.drishtiplatform.framework.common.support.HotOneSnapshot,
        com.ash.drishtiplatform.framework.common.support.HotHeld {
    static final String FORMAT = "arrow-day-1";
    /** The most one mapping holds (a Java ByteBuffer is int-sized). */
    static final long MAX_BYTES = 1_900L << 20;

    /** What a build writes: the rows of one date, every column the same length. Vectors are aligned to {@code ids}; a null row is a missing vector. */
    record Day(String[] ids, Map<String, double[]> numbers, Map<String, String[]> texts, Map<String, double[][]> vectors, Map<String, Needs> cold) {
        /** A day with every vector column in it; {@code cold} names those left out because of their size, with what each needs. */
        Day(String[] ids, Map<String, double[]> numbers, Map<String, String[]> texts, Map<String, double[][]> vectors) {
            this(ids, numbers, texts, vectors, Map.of());
        }
    }

    /** What a cold column means to who asks. */
    private static final String SLOWER = ". Every answer is right; what reads the column goes to the lake and is slower";

    /** The metadata key of a vector column left out of the file. */
    private static final String COLD = "cold:";

    /** The bytes a vector column needs, and all the vectors of its date with it (at least: the read ends when they are too many). */
    record Needs(long column, long date) {
        /** Whether one mapping holds the column, and {@code room} the date while its file is written. */
        boolean fit(long room) {
            return column <= MAX_BYTES && date <= room;
        }
    }

    /** What a build asks of its host. */
    interface Host {
        Map<String, String> dayStamps(LocalDate date) throws IOException;

        /** The rows of one snapshot of the table: the one whose {@code stamps} these are; throws when the table has changed since they were taken. */
        Day read(LocalDate date, Map<String, String> stamps) throws IOException;

        /** The dates of the table that can be hot; empty when that cannot be told now. */
        default java.util.Optional<? extends java.util.Collection<LocalDate>> heldDates() {
            return java.util.Optional.empty();
        }

        /** The heap there is for the vectors of one date while its file is written. */
        default long room() {
            return Long.MAX_VALUE;
        }
    }

    private final Host host;
    private final String table;
    private final long cap;

    ArrowDayBuilder(String table, Host host) {
        this(table, host, MAX_BYTES);
    }

    /** As above with the most one mapping holds ({@code cap} is a test's small value). */
    ArrowDayBuilder(String table, Host host, long cap) {
        this.table = table;
        this.host = host;
        this.cap = cap;
    }

    @Override
    public String formatId() {
        return FORMAT;
    }

    @Override
    public java.util.Optional<? extends java.util.Collection<LocalDate>> heldDates() {
        return host.heldDates();
    }

    @Override
    public Map<String, String> dayStamps(LocalDate date) throws IOException {
        return host.dayStamps(date);
    }

    @Override
    public String inputsDigest(HotInputs in) {
        java.security.MessageDigest md = com.ash.drishtiplatform.tools.codec.Hashes.sha256();
        com.ash.drishtiplatform.tools.codec.Hashes.update(md, FORMAT + "\n" + table + "\n" + in.date() + "\n" + new java.util.TreeMap<>(in.dayStamps()) + "\n"
                + new java.util.TreeMap<>(in.parameters()));
        return com.ash.drishtiplatform.tools.codec.Hashes.hex(md).substring(0, 24);
    }

    // ------------------------------------------------------------------------------------------------------------ write

    @Override
    public void build(HotInputs in, String digest, Path out) throws IOException {
        if (!digest.equals(inputsDigest(in))) {
            throw new IOException("the " + table + " file of " + in.date() + " was named for other inputs than it is built from");
        }
        build(in, out);                                        // it reads the day at the stamps of its inputs, or fails
    }

    @Override
    public void build(HotInputs in, Path out) throws IOException {
        Day d = host.read(in.date(), in.dayStamps());
        Map<String, Integer> widths = new LinkedHashMap<>();
        for (Map.Entry<String, double[][]> v : d.vectors().entrySet()) {
            int w = 0;
            for (double[] r : v.getValue()) {
                w = r == null ? w : Math.max(w, r.length);
            }
            if ((long) w * d.ids().length > Integer.MAX_VALUE) {
                throw new IOException("the " + table + " vector column " + v.getKey() + " of " + in.date() + " holds " + (long) w * d.ids().length
                        + " values: more than one Arrow vector holds; it is read cold");
            }
            widths.put(v.getKey(), w);
        }
        Map<String, String> notes = d.cold().isEmpty() ? null : new java.util.TreeMap<>();
        d.cold().forEach((name, bytes) -> notes.put(COLD + name, bytes.column() + " " + bytes.date()));
        int n = d.ids().length;
        FieldType f8 = FieldType.nullable(new ArrowType.FloatingPoint(FloatingPointPrecision.DOUBLE));
        List<Field> fields = new ArrayList<>();
        fields.add(new Field("$id", FieldType.nullable(ArrowType.Utf8.INSTANCE), null));
        d.numbers().keySet().forEach(k -> fields.add(new Field("n:" + k, f8, null)));
        d.texts().keySet().forEach(k -> fields.add(new Field("t:" + k, FieldType.nullable(ArrowType.Utf8.INSTANCE), null)));
        for (Map.Entry<String, Integer> w : widths.entrySet()) {
            fields.add(new Field("v:" + w.getKey(), FieldType.nullable(new ArrowType.FixedSizeList(w.getValue())),
                    List.of(new Field("$item", f8, null))));
            fields.add(new Field("l:" + w.getKey(), FieldType.nullable(new ArrowType.Int(32, true)), null));
        }
        try (BufferAllocator alloc = new RootAllocator(Long.MAX_VALUE);
                VectorSchemaRoot root = VectorSchemaRoot.create(new Schema(fields, notes), alloc)) {
            root.allocateNew();
            VarCharVector ids = (VarCharVector) root.getVector("$id");
            for (int i = 0; i < n; i++) {
                ids.setSafe(i, d.ids()[i].getBytes(StandardCharsets.UTF_8));
            }
            for (Map.Entry<String, double[]> c : d.numbers().entrySet()) {
                Float8Vector v = (Float8Vector) root.getVector("n:" + c.getKey());
                for (int i = 0; i < n; i++) {
                    v.setSafe(i, c.getValue()[i]);
                }
            }
            for (Map.Entry<String, String[]> c : d.texts().entrySet()) {
                VarCharVector v = (VarCharVector) root.getVector("t:" + c.getKey());
                for (int i = 0; i < n; i++) {
                    String s = c.getValue()[i];
                    if (s == null) {
                        v.setNull(i);
                    } else {
                        v.setSafe(i, s.getBytes(StandardCharsets.UTF_8));
                    }
                }
            }
            for (Map.Entry<String, Integer> w : widths.entrySet()) {
                FixedSizeListVector v = (FixedSizeListVector) root.getVector("v:" + w.getKey());
                IntVector lens = (IntVector) root.getVector("l:" + w.getKey());
                Float8Vector item = (Float8Vector) v.getDataVector();
                double[][] rows = d.vectors().get(w.getKey());
                int width = w.getValue();
                item.allocateNew(n * width);
                for (int i = 0; i < n; i++) {
                    double[] r = rows[i];
                    if (r == null) {
                        v.setNull(i);
                        lens.setSafe(i, -1);
                    } else {
                        v.setNotNull(i);
                        lens.setSafe(i, r.length);
                    }
                    for (int j = 0; j < width; j++) {
                        item.setSafe(i * width + j, r != null && j < r.length ? r[j] : 0d);
                    }
                }
                item.setValueCount(n * width);
            }
            root.setRowCount(n);
            for (FieldVector v : root.getFieldVectors()) {
                v.setValueCount(n);
            }
            try (FileChannel ch = FileChannel.open(out, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING);
                    ArrowFileWriter w = new ArrowFileWriter(root, null, ch)) {
                w.start();
                w.writeBatch();
                w.end();
                ch.force(true);
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ read

    @Override
    public HotView open(Path file, HotMapper mapper) throws IOException {
        return new Mapped(mapper, file, cap, host.room());
    }

    /** One mapped day: each column's buffers, mapped one by one. */
    static final class Mapped implements HotView, com.ash.drishtiplatform.framework.common.support.HotSizeLimits {
        /** {@code bufs}: validity, values or offsets, data (by position as Arrow lays them out); null where not needed or empty. */
        private record Spot(String name, byte type, int rowsOrWidth, ByteBuffer[] bufs) {
        }

        private final int rows;
        private final Map<String, Spot> fields = new LinkedHashMap<>();
        private final List<String> numberPaths = new ArrayList<>();
        private final List<String> textPaths = new ArrayList<>();
        private final List<String> vectorNames = new ArrayList<>();
        private final List<String> coldNotes = new ArrayList<>();
        /** Those of {@link #coldNotes} that no setting changes. */
        private final List<String> sizeLimits = new ArrayList<>();

        private final Path file;

        Mapped(HotMapper mapper, Path file, long cap, long room) throws IOException {
            this.file = file;
            long size = Files.size(file);
            if (size < 20) {
                throw new IOException("not an Arrow file (arrow-day-1)");
            }
            ByteBuffer tail = part(mapper, file, size - 10, 10, cap);
            if (!magic(part(mapper, file, 0, 6, cap), 0) || !magic(tail, 4)) {
                throw new IOException("not an Arrow file (arrow-day-1)");
            }
            int footerLen = tail.getInt(0);
            if (footerLen <= 0 || footerLen > size - 20) {
                throw new IOException("not an Arrow file (arrow-day-1): footer of " + footerLen + " bytes");
            }
            Footer footer = Footer.getRootAsFooter(part(mapper, file, size - 10 - footerLen, footerLen, cap));
            if (footer.recordBatchesLength() != 1) {
                throw new IOException("arrow-day-1 holds one record batch, this file has " + footer.recordBatchesLength());
            }
            long at = footer.recordBatches(0).offset();
            int metaLen = footer.recordBatches(0).metaDataLength();
            ByteBuffer meta = part(mapper, file, at, metaLen, cap);
            Message msg = Message.getRootAsMessage(meta.slice(8, meta.getInt(4)).order(ByteOrder.LITTLE_ENDIAN));
            RecordBatch rb = (RecordBatch) msg.header(new RecordBatch());
            rows = (int) rb.length();
            long body = at + metaLen;
            org.apache.arrow.flatbuf.Schema schema = footer.schema();
            for (int i = 0; i < schema.customMetadataLength(); i++) {
                String key = schema.customMetadata(i).key();
                if (key.startsWith(COLD)) {
                    String[] bytes = schema.customMetadata(i).value().split(" ");
                    Needs needs = new Needs(Long.parseLong(bytes[0]), Long.parseLong(bytes[1]));
                    if (needs.fit(room)) {
                        throw new IOException("written without " + key.substring(COLD.length()) + " for want of memory, and there is room for it now");
                    }
                    String why = "vector column " + key.substring(COLD.length()) + " is COLD for its size: ";
                    if (needs.column() > MAX_BYTES) {
                        sizeLimits.add(why + "it needs at least " + (needs.column() >> 20) + " MB, more than one mapping holds (" + (MAX_BYTES >> 20) + " MB)" + SLOWER
                                + "; no setting changes it");
                        coldNotes.add(sizeLimits.getLast());
                    } else {
                        coldNotes.add(why + "the vectors of its date need at least " + (needs.date() >> 20) + " MB of heap while the file is written, and a date may take " + (room >> 20)
                                + " MB, a quarter of it" + SLOWER + "; a heap of at least " + Math.ceilDiv(needs.date() * 4, 1L << 30) + " GB keeps it hot (drishti.launch.heap, or -Xmx)");
                    }
                }
            }
            int b = 0;
            java.util.Set<String> coldColumns = new java.util.HashSet<>();
            for (int f = 0; f < schema.fieldsLength(); f++) {
                org.apache.arrow.flatbuf.Field fld = schema.fields(f);
                byte type = fld.typeType();
                int count = type == Type.Utf8 ? 3 : type == Type.FixedSizeList ? 3 : 2;
                String name = fld.name();
                // the buffers a reader uses: text validity + offsets + data; a number its values; a vector's list its item values
                boolean[] want = type == Type.Utf8 ? new boolean[] {true, true, true} : type == Type.FixedSizeList ? new boolean[] {false, false, true}
                        : new boolean[] {false, true};
                ByteBuffer[] bufs = new ByteBuffer[count];
                String cold = null;
                for (int k = 0; k < count && cold == null; k++) {
                    long off = body + rb.buffers(b + k).offset();
                    long len = rb.buffers(b + k).length();
                    if (!want[k] || len == 0) {
                        continue;
                    }
                    if (off % 8 != 0) {
                        throw new IOException("arrow-day-1 buffers start on 8-byte boundaries; column " + name + " buffer " + k + " starts at " + off);
                    }
                    if (len > cap) {
                        cold = "column " + name.substring(2) + " buffer is " + (len >> 20) + " MB: more than one mapping holds (" + (cap >> 20)
                                + " MB), so reads of it are COLD" + SLOWER + "; no setting changes it";
                    } else {
                        bufs[k] = part(mapper, file, off, len, cap);
                    }
                }
                b += count;
                int width = type == Type.FixedSizeList ? ((org.apache.arrow.flatbuf.FixedSizeList) fld.type(new org.apache.arrow.flatbuf.FixedSizeList())).listSize() : 0;
                if (cold != null) {
                    if ("$id".equals(name)) {
                        throw new IOException("the id " + cold);
                    }
                    sizeLimits.add(cold);
                    coldNotes.add(cold);
                    coldColumns.add(name.substring(2));
                    continue;
                }
                fields.put(name, new Spot(name, type, width, bufs));
                if (name.startsWith("n:")) {
                    numberPaths.add(name.substring(2));
                } else if (name.startsWith("t:")) {
                    textPaths.add(name.substring(2));
                } else if (name.startsWith("v:")) {
                    vectorNames.add(name.substring(2));
                }
            }
            for (String c : coldColumns) {                  // a vector's lengths and values go together
                for (String prefix : List.of("n:", "t:", "v:", "l:")) {
                    fields.remove(prefix + c);
                }
                numberPaths.remove(c);
                textPaths.remove(c);
                vectorNames.remove(c);
            }
        }

        /** One section of the file, mapped on its own (never over {@code cap}). */
        private static ByteBuffer part(HotMapper mapper, Path file, long offset, long length, long cap) throws IOException {
            if (length > cap) {
                throw new IOException("a section of " + length + " bytes of " + file.getFileName() + " is more than one mapping holds (" + cap + ")");
            }
            return mapper.map(file, offset, length).buffer().order(ByteOrder.LITTLE_ENDIAN);
        }

        /** The columns read cold, in words (a column buffer over one mapping): shown in the hot status and health. */
        @Override
        public List<String> coldNotes() {
            return List.copyOf(coldNotes);
        }

        @Override
        public List<String> sizeLimits() {
            return List.copyOf(sizeLimits);
        }

        private static boolean magic(ByteBuffer b, int at) {
            return b.get(at) == 'A' && b.get(at + 1) == 'R' && b.get(at + 2) == 'R' && b.get(at + 3) == 'O' && b.get(at + 4) == 'W' && b.get(at + 5) == '1';
        }

        /** The file this view maps (a worker the host launched maps it too). */
        Path file() {
            return file;
        }

        int rows() {
            return rows;
        }

        List<String> numberPaths() {
            return numberPaths;
        }

        List<String> textPaths() {
            return textPaths;
        }

        List<String> vectorNames() {
            return vectorNames;
        }

        private static final ByteBuffer EMPTY = ByteBuffer.allocate(0).order(ByteOrder.LITTLE_ENDIAN);

        /** Buffer {@code i} of the column ({@code len} bytes of it); empty when the column has no rows. */
        private static ByteBuffer buf(Spot s, int i, int len) {
            ByteBuffer b = s.bufs[i];
            return b == null ? EMPTY : b.slice(0, len).order(ByteOrder.LITTLE_ENDIAN);
        }

        private static ByteBuffer buf(Spot s, int i) {
            ByteBuffer b = s.bufs[i];
            return b == null ? EMPTY : b;
        }

        /** Every document path the file holds. */
        java.util.Set<String> paths() {
            java.util.Set<String> all = new java.util.LinkedHashSet<>(numberPaths);
            all.addAll(textPaths);
            all.addAll(vectorNames);
            return all;
        }

        /** The requested columns and the ids as the engine API's {@link Columns}, over the mapped bytes; {@code lease} bounds their use. */
        Columns columns(List<String> paths, Lease lease) {
            Map<String, Spot> held = new LinkedHashMap<>();
            held.put(BulkRead.ID_COLUMN, fields.get("$id"));
            for (String p : paths) {
                Spot s = fields.get(numberPaths.contains(p) ? "n:" + p : "t:" + p);
                if (s == null) {
                    throw new IllegalArgumentException("the hot entry does not hold " + p);
                }
                held.put(p, s);
            }
            List<String> names = List.copyOf(held.keySet());
            return new Columns() {
                @Override
                public int rows() {
                    return rows;
                }

                @Override
                public List<String> names() {
                    return names;
                }

                @Override
                public Carrier carrier(String column) {
                    Spot s = held.get(column);
                    if (s == null) {
                        throw new IllegalArgumentException("the column " + column + " is not held here; held: " + names);
                    }
                    return s.type == Type.Utf8 ? Carrier.TEXT : Carrier.NUMBER;
                }

                @Override
                public Lease lease() {
                    return lease;
                }

                private Spot of(String column, Carrier want) {
                    if (!lease.open()) {
                        throw new IllegalStateException("ENG-5024 the data of version " + lease.version() + " was unloaded while this answer was computed; ask again");
                    }
                    if (carrier(column) != want) {
                        throw new IllegalArgumentException("the column " + column + " is held as " + carrier(column) + ", not " + want);
                    }
                    return held.get(column);
                }

                @Override
                public DoubleBuffer numbers(String column) {
                    Spot s = of(column, Carrier.NUMBER);
                    return buf(s, 1, rows * 8).asDoubleBuffer().asReadOnlyBuffer();
                }

                @Override
                public LongBuffer integers(String column) {
                    throw new IllegalArgumentException("the column " + column + " is held as " + carrier(column) + ", not INTEGER");
                }

                @Override
                public String text(String column, int row) {
                    Spot s = of(column, Carrier.TEXT);
                    java.util.Objects.checkIndex(row, rows);
                    if (invalid(s, row)) {
                        return null;
                    }
                    int from = buf(s, 1).getInt(4 * row);
                    int to = buf(s, 1).getInt(4 * (row + 1));
                    byte[] bytes = new byte[to - from];                 // one value, a few bytes: not a column copy
                    buf(s, 2).get(from, bytes);
                    return new String(bytes, StandardCharsets.UTF_8);
                }

                @Override
                public boolean flag(String column, int row) {
                    throw new IllegalArgumentException("the column " + column + " is held as " + carrier(column) + ", not FLAG");
                }

                @Override
                public boolean isNull(String column, int row) {
                    Spot s = of(column, carrier(column));
                    java.util.Objects.checkIndex(row, rows);
                    return s.type == Type.Utf8 ? invalid(s, row) : Double.isNaN(buf(s, 1).getDouble(8 * row));
                }
            };
        }

        private boolean invalid(Spot s, int row) {
            return s.bufs[0] != null && (s.bufs[0].get(row >> 3) & (1 << (row & 7))) == 0;     // no validity bytes: every row is set
        }

        /** One vector column as a double view over the mapped bytes. */
        com.ash.drishtiplatform.api.engine.DoubleVectors vectors(String name, Lease lease) {
            Spot s = fields.get("v:" + name);
            Spot l = fields.get("l:" + name);
            if (s == null) {
                throw new IllegalArgumentException("the hot entry holds no vector column " + name);
            }
            int width = s.rowsOrWidth;
            // the list's own validity is buffer 0, the item's validity 1, the item values 2
            DoubleBuffer all = buf(s, 2, rows * width * 8).asDoubleBuffer();
            IntBuffer lengths = buf(l, 1, rows * 4).asIntBuffer();
            return VectorViews.doubles(width == 0 ? List.of() : List.of(all), width, lengths, lease);
        }

        @Override
        public void close() {
            // the service unmaps the file when the entry goes; a reader never closes a view
        }
    }
}
