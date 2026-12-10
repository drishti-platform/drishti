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
package com.ash.drishtiplatform.framework.server.live.api;

import com.ash.drishtiplatform.framework.compute.arrow.ArrowMemory;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.vector.BigIntVector;
import org.apache.arrow.vector.BitVector;
import org.apache.arrow.vector.FieldVector;
import org.apache.arrow.vector.Float4Vector;
import org.apache.arrow.vector.Float8Vector;
import org.apache.arrow.vector.NullVector;
import org.apache.arrow.vector.VarCharVector;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.VectorUnloader;
import org.apache.arrow.vector.ipc.WriteChannel;
import org.apache.arrow.vector.ipc.message.ArrowRecordBatch;
import org.apache.arrow.vector.ipc.message.MessageSerializer;
import org.apache.arrow.vector.types.FloatingPointPrecision;
import org.apache.arrow.vector.types.pojo.ArrowType;
import org.apache.arrow.vector.types.pojo.Field;
import org.apache.arrow.vector.types.pojo.FieldType;
import org.apache.arrow.vector.types.pojo.Schema;

/**
 * The Arrow form of the live channel ({@code Accept: application/vnd.apache.arrow.stream} on {@code /api/v1/rdp/changes}): a chunked
 * stream of length-prefixed frames, one change of the JSON form written as one or more frames, never half of one.
 *
 * <p><b>Frame.</b> {@code u32 length} (little-endian, as Arrow's own prefixes; the bytes after the type), {@code u8 type}, then
 * {@code length} bytes. Types: {@code 1} schema, {@code 2} upsert batch, {@code 3} delete-keys batch, {@code 4} heartbeat (no body),
 * {@code 5} reset batch, {@code 6} event (any change without rows: {@code gap}, {@code subd}, a patch that carries only a total; the body
 * is the change's JSON, exactly as the JSON form's {@code data:} line). The body of types 1, 2, 3 and 5 is {@code u32 headerLength}, a
 * JSON header (padded with spaces so the Arrow bytes start 8-aligned in the frame), then one Arrow IPC encapsulated message: a schema
 * message for type 1, a record batch message for the others.
 *
 * <p><b>Schemas.</b> There are two: {@code rows} (the rows of {@code reset}, {@code update} and {@code add}) and {@code keys} (the key
 * values of {@code remove}, one column per key part, named by the table's key). A schema frame's header is {@code {"for": "rows"|"keys"}};
 * a batch is read against the last schema sent for its slot: a reader concatenates the schema message, the batch message and the
 * end-of-stream marker and hands the bytes to any Arrow IPC stream reader. The first batch of a slot is preceded by its schema; later
 * batches reuse it; a batch whose columns or types the schema cannot carry sends a new one first.
 *
 * <p><b>A change.</b> A {@code msg} whose patch carries rows becomes one frame per run of rows (rows of one column set, at most
 * 65,536): {@code reset}, then {@code remove}, then {@code update}, then {@code add}, as a reader applies them (PROTOCOL 8.1). Every
 * batch frame's header has {@code id} (the sequence token, {@code <epoch>:<seq>}, the SSE {@code id:}, so {@code after=} resumes on either
 * form), {@code op}, {@code part} and {@code parts}; part 0 also has {@code frame}: the change as the JSON form carries it, its rows left
 * out. A row carries exactly the fields it had: rows of different column sets go in different batches, so an absent field is never read
 * back as a null (an {@code update} merges only the fields it gives).
 *
 * <p><b>Values.</b> Text is Utf8, whole numbers Int64, doubles Float64, floats Float32, booleans Bool, a column of nulls Null. A masked
 * cell ({@code {"$masked": true, "reason"?}}) is a null slot plus {@code <name>$masked} (Bool, field metadata {@code rachana.masked}) and,
 * when a reason is given, {@code <name>$reason} (Utf8, {@code rachana.reason}): PROTOCOL 3.2. Masks are applied before the change reaches
 * an encoder (the subscription shows every row as the reader may see it), so this writes only what the JSON form writes. Any other value,
 * and a column whose cells mix kinds, is Utf8 holding the cell's JSON text with field metadata {@code drishti.json=true}, so every cell
 * reads back exactly as the JSON form gives it.
 *
 * <p>One encoder per stream (it remembers the schemas sent). Its Arrow buffers come from a capped child of the process's one allocator
 * and are reused from change to change; the frame bytes go through one reused buffer. Close it when the stream ends.
 */
public final class ArrowFrameEncoder implements FrameEncoder {

    /** The media type of the stream. */
    public static final String MEDIA_TYPE = "application/vnd.apache.arrow.stream";

    public static final byte SCHEMA = 1;
    public static final byte UPSERT = 2;
    public static final byte DELETE = 3;
    /** A keep-alive with no body (the JSON form's {@code : hb}), sent after the stream has been quiet a while. */
    public static final byte HEARTBEAT = 4;
    public static final byte RESET = 5;
    public static final byte EVENT = 6;

    /** Field metadata of a column whose cells are JSON text. */
    public static final String JSON_META = "drishti.json";
    /** Field metadata of a mask column ({@code <name>$masked}) and a reason column ({@code <name>$reason}): the column they belong to. */
    public static final String MASK_META = "rachana.masked";
    public static final String REASON_META = "rachana.reason";

    /** Rows per Arrow batch at most (PROTOCOL 13: {@code arrowBatchRows}). */
    static final int BATCH_ROWS = 65_536;
    /** The Arrow bytes one stream may hold at once (a patch is at most 1 MB as JSON, PROTOCOL 13; its batch is near that). */
    static final long STREAM_LIMIT = 64L << 20;

    /** The order a reader applies a patch's parts in (PROTOCOL 8.1). */
    private static final List<String> OPS = List.of("reset", "remove", "update", "add");

    private enum Kind { NULL, BOOL, INT64, FLOAT32, FLOAT64, TEXT, JSON }

    private final ObjectMapper json;
    private final List<String> key;
    private final Map<String, String> metadata;
    private BufferAllocator alloc;
    private final Slot rows = new Slot("rows");
    private final Slot keys = new Slot("keys");
    private final Frames buf = new Frames();
    private final java.util.concurrent.locks.ReentrantLock lock = new java.util.concurrent.locks.ReentrantLock();

    /**
     * @param json the server's mapper (the JSON form's)
     * @param table the table's name (schema metadata {@code rachana.table}), or null
     * @param key the table's key column names in key order (names of the {@code keys} schema), or empty when not known ({@code key0}, ...)
     */
    public ArrowFrameEncoder(ObjectMapper json, String table, List<String> key) {
        this.json = json;
        this.key = key == null ? List.of() : List.copyOf(key);
        Map<String, String> md = new LinkedHashMap<>();
        if (table != null) {
            md.put("rachana.table", table);
        }
        if (!this.key.isEmpty()) {
            try {
                md.put("rachana.key", json.writeValueAsString(this.key));
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
        this.metadata = md;
    }

    @Override
    public String mediaType() {
        return MEDIA_TYPE;
    }

    @Override
    public void write(Map<String, Object> delta, OutputStream out) throws IOException {
        lock.lock();                                              // a lock, not synchronized: the stream write below may block (Java 21 pins a virtual thread inside synchronized)
        try {
            writeFrame(delta, out);
        } finally {
            lock.unlock();
        }
    }

    private void writeFrame(Map<String, Object> delta, OutputStream out) throws IOException {
        List<Part> parts = parts(delta);
        buf.reset();
        if (parts == null) {
            buf.begin();
            buf.write(json.writeValueAsBytes(delta));
            buf.end(EVENT);
        } else {
            Map<String, Object> frame = new LinkedHashMap<>(delta);
            @SuppressWarnings("unchecked")
            Map<String, Object> data = new LinkedHashMap<>((Map<String, Object>) delta.get("data"));
            parts.forEach(p -> data.remove(p.op));
            frame.put("data", data);
            String id = delta.get("epoch") == null ? null : delta.get("epoch") + ":" + delta.get("seq");
            for (int i = 0; i < parts.size(); i++) {
                Part p = parts.get(i);
                Map<String, Object> header = new LinkedHashMap<>();
                if (id != null) {
                    header.put("id", id);
                }
                header.put("op", p.op);
                header.put("part", i);
                header.put("parts", parts.size());
                if (i == 0) {
                    header.put("frame", frame);
                }
                Slot slot = p.op.equals("remove") ? keys : rows;
                slot.batch(p.rows, header, p.op.equals("remove") ? DELETE : p.op.equals("reset") ? RESET : UPSERT);
            }
        }
        out.write(buf.array(), 0, buf.size());
        out.flush();
    }

    /** A heartbeat frame: length 0, type {@link #HEARTBEAT}. */
    @Override
    public void heartbeat(OutputStream out) throws IOException {
        out.write(HB);
        out.flush();
    }

    private static final byte[] HB = {0, 0, 0, 0, HEARTBEAT};

    @Override
    public void close() {
        lock.lock();
        try {
            rows.drop();
            keys.drop();
            if (alloc != null) {
                alloc.close();
                alloc = null;
            }
        } finally {
            lock.unlock();
        }
    }

    // ---- planning ---------------------------------------------------------------------------------------------------

    /** One batch: an operation and rows of one column set (a key list as a row of the key's names). */
    private record Part(String op, List<Map<String, Object>> rows) {}

    /**
     * The batches of a change, or null when it goes as an event: anything but a {@code msg} whose patch carries rows, or a patch whose
     * rows are not objects or whose removed keys are not lists (the JSON event then says it exactly).
     */
    @SuppressWarnings("unchecked")
    private List<Part> parts(Map<String, Object> delta) {
        if (!"msg".equals(delta.get("t")) || !(delta.get("data") instanceof Map<?, ?> data)) {
            return null;
        }
        List<Part> parts = new ArrayList<>();
        for (String op : OPS) {
            if (!(data.get(op) instanceof List<?> list) || list.isEmpty()) {
                continue;
            }
            List<Map<String, Object>> asRows = new ArrayList<>(list.size());
            for (Object o : list) {
                if (op.equals("remove")) {
                    if (!(o instanceof List<?> k) || k.isEmpty()) {
                        return null;
                    }
                    Map<String, Object> r = new LinkedHashMap<>();
                    for (int i = 0; i < k.size(); i++) {
                        r.put(k.size() == key.size() ? key.get(i) : "key" + i, k.get(i));
                    }
                    asRows.add(r);
                } else if (o instanceof Map<?, ?> m && m.keySet().stream().allMatch(String.class::isInstance)) {
                    asRows.add((Map<String, Object>) m);
                } else {
                    return null;
                }
            }
            int from = 0;
            for (int i = 1; i <= asRows.size(); i++) {             // runs of one column set, each at most BATCH_ROWS
                if (i == asRows.size() || i - from == BATCH_ROWS || !asRows.get(i).keySet().equals(asRows.get(from).keySet())) {
                    parts.add(new Part(op, asRows.subList(from, i)));
                    from = i;
                }
            }
        }
        return parts.isEmpty() ? null : parts;
    }

    // ---- columns ----------------------------------------------------------------------------------------------------

    /** A data column of a schema: its kind and whether it has a mask and a reason column beside it. */
    private record Col(String name, Kind kind, boolean masked, boolean reason) {}

    private static boolean isMask(Object v) {
        return v instanceof Map<?, ?> m && Boolean.TRUE.equals(m.get("$masked"))
                && (m.size() == 1 || m.size() == 2 && m.get("reason") instanceof String);
    }

    private static Kind kindOf(Object v) {
        if (v == null || isMask(v)) {
            return Kind.NULL;
        }
        if (v instanceof String) {
            return Kind.TEXT;
        }
        if (v instanceof Boolean) {
            return Kind.BOOL;
        }
        if (v instanceof Long || v instanceof Integer || v instanceof Short || v instanceof Byte) {
            return Kind.INT64;
        }
        if (v instanceof Double) {
            return Kind.FLOAT64;
        }
        if (v instanceof Float) {
            return Kind.FLOAT32;
        }
        return Kind.JSON;
    }

    private static Kind merge(Kind a, Kind b) {
        return a == Kind.NULL ? b : b == Kind.NULL || a == b ? a : Kind.JSON;
    }

    /** Whether a column of kind {@code have} can carry cells of kind {@code need}. */
    private static boolean carries(Kind have, Kind need) {
        return need == Kind.NULL || have == need || have == Kind.JSON;
    }

    /** The columns a run of rows needs, in the first row's order. */
    private static List<Col> needed(List<Map<String, Object>> rows) {
        List<Col> out = new ArrayList<>();
        for (String name : rows.get(0).keySet()) {
            Kind k = Kind.NULL;
            boolean masked = false;
            boolean reason = false;
            for (Map<String, Object> r : rows) {
                Object v = r.get(name);
                k = merge(k, kindOf(v));
                if (isMask(v)) {
                    masked = true;
                    reason |= ((Map<?, ?>) v).get("reason") != null;
                }
            }
            out.add(new Col(name, k, masked, reason));
        }
        return out;
    }

    private static ArrowType arrowType(Kind k) {
        return switch (k) {
            case NULL -> ArrowType.Null.INSTANCE;
            case BOOL -> ArrowType.Bool.INSTANCE;
            case INT64 -> new ArrowType.Int(64, true);
            case FLOAT32 -> new ArrowType.FloatingPoint(FloatingPointPrecision.SINGLE);
            case FLOAT64 -> new ArrowType.FloatingPoint(FloatingPointPrecision.DOUBLE);
            case TEXT, JSON -> ArrowType.Utf8.INSTANCE;
        };
    }

    // ---- one schema slot ----------------------------------------------------------------------------------------------

    /** The schema last sent for {@code rows} or {@code keys}, and its vectors (reused from batch to batch). */
    private final class Slot {
        private final String name;
        private List<Col> cols;
        private VectorSchemaRoot root;

        Slot(String name) {
            this.name = name;
        }

        /** Writes the batch of a run, the schema first when the one sent cannot carry it. */
        void batch(List<Map<String, Object>> run, Map<String, Object> header, byte type) throws IOException {
            List<Col> need = needed(run);
            if (!fits(need)) {
                cols = widen(need);
                drop();
                root = VectorSchemaRoot.create(schema(), allocator());
                root.allocateNew();
                buf.begin();
                buf.header(json.writeValueAsBytes(Map.of("for", name)));
                MessageSerializer.serialize(new WriteChannel(Channels.newChannel(buf)), root.getSchema());
                buf.end(SCHEMA);
            }
            fill(run);
            buf.begin();
            buf.header(json.writeValueAsBytes(header));
            try (ArrowRecordBatch batch = new VectorUnloader(root).getRecordBatch()) {
                MessageSerializer.serialize(new WriteChannel(Channels.newChannel(buf)), batch);
            }
            buf.end(type);
        }

        private boolean fits(List<Col> need) {
            if (cols == null || cols.size() != need.size()) {
                return false;
            }
            Map<String, Col> have = new LinkedHashMap<>();
            cols.forEach(c -> have.put(c.name(), c));
            for (Col n : need) {
                Col h = have.get(n.name());
                if (h == null || !carries(h.kind(), n.kind()) || n.masked() && !h.masked() || n.reason() && !h.reason()) {
                    return false;
                }
            }
            return true;
        }

        /** The new schema's columns: the run's, keeping what the old schema already widened for a column it shares. */
        private List<Col> widen(List<Col> need) {
            Map<String, Col> had = new LinkedHashMap<>();
            if (cols != null) {
                cols.forEach(c -> had.put(c.name(), c));
            }
            List<Col> out = new ArrayList<>();
            for (Col n : need) {
                Col h = had.get(n.name());
                out.add(h == null ? n : new Col(n.name(), merge(h.kind(), n.kind()), h.masked() || n.masked(), h.reason() || n.reason()));
            }
            return out;
        }

        private Schema schema() {
            List<Field> fields = new ArrayList<>();
            for (Col c : cols) {
                Map<String, String> md = c.kind() == Kind.JSON ? Map.of(JSON_META, "true") : null;
                fields.add(new Field(c.name(), new FieldType(true, arrowType(c.kind()), null, md), null));
                if (c.masked()) {
                    fields.add(new Field(c.name() + "$masked", new FieldType(true, ArrowType.Bool.INSTANCE, null, Map.of(MASK_META, c.name())), null));
                }
                if (c.reason()) {
                    fields.add(new Field(c.name() + "$reason", new FieldType(true, ArrowType.Utf8.INSTANCE, null, Map.of(REASON_META, c.name())), null));
                }
            }
            return new Schema(fields, metadata.isEmpty() ? null : metadata);
        }

        /** The run's cells into the reused vectors. */
        private void fill(List<Map<String, Object>> run) throws IOException {
            int n = run.size();
            int at = 0;
            for (Col c : cols) {
                FieldVector v = root.getVector(at++);
                prepare(v, n);
                for (int i = 0; i < n; i++) {
                    Object cell = run.get(i).get(c.name());
                    cell(v, c.kind(), i, isMask(cell) ? null : cell);
                }
                v.setValueCount(n);
                if (c.masked()) {
                    BitVector m = (BitVector) root.getVector(at++);
                    prepare(m, n);
                    for (int i = 0; i < n; i++) {
                        m.setSafe(i, 1, isMask(run.get(i).get(c.name())) ? 1 : 0);
                    }
                    m.setValueCount(n);
                }
                if (c.reason()) {
                    VarCharVector r = (VarCharVector) root.getVector(at++);
                    prepare(r, n);
                    for (int i = 0; i < n; i++) {
                        Object cell = run.get(i).get(c.name());
                        if (isMask(cell) && ((Map<?, ?>) cell).get("reason") instanceof String why) {
                            r.setSafe(i, why.getBytes(StandardCharsets.UTF_8));
                        } else {
                            r.setNull(i);
                        }
                    }
                    r.setValueCount(n);
                }
            }
            root.setRowCount(n);
        }

        private void cell(FieldVector v, Kind kind, int i, Object cell) throws IOException {
            switch (kind) {
                case NULL -> { }
                case BOOL -> ((BitVector) v).setSafe(i, cell == null ? 0 : 1, Boolean.TRUE.equals(cell) ? 1 : 0);
                case INT64 -> ((BigIntVector) v).setSafe(i, cell == null ? 0 : 1, cell == null ? 0 : ((Number) cell).longValue());
                case FLOAT32 -> ((Float4Vector) v).setSafe(i, cell == null ? 0 : 1, cell == null ? 0 : ((Number) cell).floatValue());
                case FLOAT64 -> ((Float8Vector) v).setSafe(i, cell == null ? 0 : 1, cell == null ? 0 : ((Number) cell).doubleValue());
                case TEXT, JSON -> {
                    VarCharVector s = (VarCharVector) v;
                    if (cell == null) {
                        s.setNull(i);
                    } else {
                        s.setSafe(i, kind == Kind.TEXT ? ((String) cell).getBytes(StandardCharsets.UTF_8) : json.writeValueAsBytes(cell));
                    }
                }
            }
        }

        /** Empties a vector for a batch of {@code n} rows, keeping its buffers when they are big enough. */
        private void prepare(FieldVector v, int n) {
            if (v instanceof NullVector) {
                return;                                   // no buffers: only its count
            }
            v.reset();
            while (v.getValueCapacity() < n) {
                int had = v.getValueCapacity();
                v.reAlloc();
                if (v.getValueCapacity() <= had) {
                    throw new IllegalStateException("the Arrow vector " + v.getName() + " cannot grow past " + had + " cells");
                }
            }
        }

        void drop() {
            if (root != null) {
                root.close();
                root = null;
            }
        }
    }

    /** The Arrow bytes this stream holds now (its reused vectors). */
    long held() {
        lock.lock();
        try {
            return heldLocked();
        } finally {
            lock.unlock();
        }
    }

    private long heldLocked() {
        return alloc == null ? 0 : alloc.getAllocatedMemory();
    }

    private BufferAllocator allocator() {
        if (alloc == null) {
            alloc = ArrowMemory.child("live-arrow-frames", STREAM_LIMIT);
        }
        return alloc;
    }

    // ---- the frame bytes ----------------------------------------------------------------------------------------------

    /** The bytes of one change's frames, in one buffer reused from change to change. */
    private static final class Frames extends ByteArrayOutputStream {
        private int start;
        private int bodyStart;

        Frames() {
            super(4096);
        }

        byte[] array() {
            return buf;
        }

        /** Starts a frame: room for its length and type. */
        void begin() {
            start = count;
            write(0);
            write(0);
            write(0);
            write(0);
            write(0);
            bodyStart = count;
        }

        /** The header of a batch frame: its length, its JSON padded so the Arrow message starts 8-aligned in the frame. */
        void header(byte[] h) {
            int pad = (8 - (4 + 1 + 4 + h.length) % 8) % 8;
            int len = h.length + pad;
            write(len & 0xFF);
            write(len >>> 8 & 0xFF);
            write(len >>> 16 & 0xFF);
            write(len >>> 24 & 0xFF);
            write(h, 0, h.length);
            for (int i = 0; i < pad; i++) {
                write(' ');
            }
        }

        /** Ends a frame: its length and type into the room left for them. */
        void end(byte type) {
            int len = count - bodyStart;
            buf[start] = (byte) len;
            buf[start + 1] = (byte) (len >>> 8);
            buf[start + 2] = (byte) (len >>> 16);
            buf[start + 3] = (byte) (len >>> 24);
            buf[start + 4] = type;
        }
    }
}
