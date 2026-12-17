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
import com.ash.drishtiplatform.api.hot.HotMapping;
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
 * <p>A mapping is one {@link ByteBuffer}: a date over {@link #MAX_BYTES} is refused at build, and the node serves it cold.
 */
final class ArrowDayBuilder implements HotBuilder, HotStamping {
    static final String FORMAT = "arrow-day-1";
    /** The most one mapped file holds (a Java ByteBuffer is int-sized). */
    static final long MAX_BYTES = 1_900L << 20;

    /** What a build writes: the rows of one date, every column the same length. Vectors are aligned to {@code ids}; a null row is a missing vector. */
    record Day(String[] ids, Map<String, double[]> numbers, Map<String, String[]> texts, Map<String, double[][]> vectors) {
    }

    /** What a build asks of its host. */
    interface Host {
        Map<String, String> dayStamps(LocalDate date) throws IOException;

        Day read(LocalDate date) throws IOException;
    }

    private final Host host;
    private final String table;

    ArrowDayBuilder(String table, Host host) {
        this.table = table;
        this.host = host;
    }

    @Override
    public String formatId() {
        return FORMAT;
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
    public void build(HotInputs in, Path out) throws IOException {
        Day d = host.read(in.date());
        long estimate = 64L * d.ids().length;
        for (double[] n : d.numbers().values()) {
            estimate += 8L * n.length;
        }
        Map<String, Integer> widths = new LinkedHashMap<>();
        for (Map.Entry<String, double[][]> v : d.vectors().entrySet()) {
            int w = 0;
            for (double[] r : v.getValue()) {
                w = r == null ? w : Math.max(w, r.length);
            }
            widths.put(v.getKey(), w);
            estimate += 8L * w * d.ids().length;
        }
        if (estimate > MAX_BYTES) {
            throw new IOException("the " + table + " date " + in.date() + " is about " + (estimate >> 20) + " MB: more than one mapped file holds ("
                    + (MAX_BYTES >> 20) + " MB); it is read cold");
        }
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
                VectorSchemaRoot root = VectorSchemaRoot.create(new Schema(fields), alloc)) {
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
        HotMapping m = mapper.map(file);
        return new Mapped(m.buffer().duplicate().order(ByteOrder.LITTLE_ENDIAN), file);
    }

    /** One mapped day: where each field's buffers lie in the file. */
    static final class Mapped implements HotView {
        private record Spot(String name, byte type, int rowsOrWidth, int[] buf) {      // buf: offset,length pairs, in file order
        }

        private final ByteBuffer map;
        private final int rows;
        private final Map<String, Spot> fields = new LinkedHashMap<>();
        private final List<String> numberPaths = new ArrayList<>();
        private final List<String> textPaths = new ArrayList<>();
        private final List<String> vectorNames = new ArrayList<>();

        private final Path file;

        Mapped(ByteBuffer map, Path file) throws IOException {
            this.map = map;
            this.file = file;
            int size = map.limit();
            if (size < 20 || !magic(map, 0) || !magic(map, size - 6)) {
                throw new IOException("not an Arrow file (arrow-day-1)");
            }
            int footerLen = map.getInt(size - 10);
            ByteBuffer fb = map.slice(size - 10 - footerLen, footerLen).order(ByteOrder.LITTLE_ENDIAN);
            Footer footer = Footer.getRootAsFooter(fb);
            if (footer.recordBatchesLength() != 1) {
                throw new IOException("arrow-day-1 holds one record batch, this file has " + footer.recordBatchesLength());
            }
            long at = footer.recordBatches(0).offset();
            int metaLen = footer.recordBatches(0).metaDataLength();
            int msgLen = map.getInt((int) at + 4);
            Message msg = Message.getRootAsMessage(map.slice((int) at + 8, msgLen).order(ByteOrder.LITTLE_ENDIAN));
            RecordBatch rb = (RecordBatch) msg.header(new RecordBatch());
            rows = (int) rb.length();
            long body = at + metaLen;
            org.apache.arrow.flatbuf.Schema schema = footer.schema();
            int b = 0;
            for (int f = 0; f < schema.fieldsLength(); f++) {
                org.apache.arrow.flatbuf.Field fld = schema.fields(f);
                byte type = fld.typeType();
                int count = type == Type.Utf8 ? 3 : type == Type.FixedSizeList ? 3 : 2;
                int[] spots = new int[count * 2];
                for (int k = 0; k < count; k++) {
                    spots[2 * k] = (int) (body + rb.buffers(b + k).offset());
                    spots[2 * k + 1] = (int) rb.buffers(b + k).length();
                }
                b += count;
                int width = type == Type.FixedSizeList ? ((org.apache.arrow.flatbuf.FixedSizeList) fld.type(new org.apache.arrow.flatbuf.FixedSizeList())).listSize() : 0;
                String name = fld.name();
                fields.put(name, new Spot(name, type, width, spots));
                if (name.startsWith("n:")) {
                    numberPaths.add(name.substring(2));
                } else if (name.startsWith("t:")) {
                    textPaths.add(name.substring(2));
                } else if (name.startsWith("v:")) {
                    vectorNames.add(name.substring(2));
                }
            }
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

        private ByteBuffer slice(int off, int len) {
            return map.slice(off, len).order(ByteOrder.LITTLE_ENDIAN);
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
                    return slice(s.buf[2], rows * 8).asDoubleBuffer().asReadOnlyBuffer();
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
                    int from = map.getInt(s.buf[2] + 4 * row);
                    int to = map.getInt(s.buf[2] + 4 * (row + 1));
                    byte[] bytes = new byte[to - from];                 // one value, a few bytes: not a column copy
                    map.get(s.buf[4] + from, bytes);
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
                    return s.type == Type.Utf8 ? invalid(s, row) : Double.isNaN(map.getDouble(s.buf[2] + 8 * row));
                }
            };
        }

        private boolean invalid(Spot s, int row) {
            return s.buf[1] != 0 && (map.get(s.buf[0] + (row >> 3)) & (1 << (row & 7))) == 0;     // no validity bytes: every row is set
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
            DoubleBuffer all = slice(s.buf[4], rows * width * 8).asDoubleBuffer();
            IntBuffer lengths = slice(l.buf[2], rows * 4).asIntBuffer();
            return VectorViews.doubles(width == 0 ? List.of() : List.of(all), width, lengths, lease);
        }

        @Override
        public void close() {
            // the service unmaps the file when the entry goes; a reader never closes a view
        }
    }
}
