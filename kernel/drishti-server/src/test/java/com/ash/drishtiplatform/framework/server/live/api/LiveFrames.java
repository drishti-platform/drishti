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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.memory.RootAllocator;
import org.apache.arrow.vector.FieldVector;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.ipc.ArrowStreamReader;
import org.apache.arrow.vector.types.pojo.Field;

/**
 * The readers of both forms of the live channel, for tests: the SSE events' {@code data:} lines as changes, and the Arrow frames
 * ({@link ArrowFrameEncoder}) as the same changes, read with Arrow Java's own stream reader (schema message + batch message +
 * end-of-stream). Also the reader's state: patches applied as PROTOCOL 8.1 says, so the final tables of two streams compare.
 */
public final class LiveFrames {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final byte[] EOS = {(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0, 0, 0, 0};

    private LiveFrames() {}

    /** The changes of an SSE body: each event's {@code data:} as JSON, with its {@code id:} (null when it has none). */
    public static List<Map<String, Object>> sse(byte[] body) throws IOException {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String event : new String(body, StandardCharsets.UTF_8).split("\n\n")) {
            String data = null;
            for (String line : event.split("\n")) {
                if (line.startsWith("data:")) {
                    data = line.substring(5);
                }
            }
            if (data != null) {
                out.add(JSON.readValue(data, Map.class));
            }
        }
        return out;
    }

    /** A decoded Arrow stream: its changes, the sequence token of each batch frame, and what it was made of. */
    public record Decoded(List<Map<String, Object>> changes, List<String> ids, int schemas, int batches, int events, int complete) {}

    /** Reads an Arrow frame stream; a trailing partial frame is left unread ({@code complete} counts whole frames). */
    @SuppressWarnings("unchecked")
    public static Decoded arrow(byte[] body) throws IOException {
        List<Map<String, Object>> out = new ArrayList<>();
        List<String> ids = new ArrayList<>();
        byte[] rowsSchema = null;
        byte[] keysSchema = null;
        Map<String, Object> building = null;
        int schemas = 0;
        int batches = 0;
        int events = 0;
        int frames = 0;
        ByteBuffer in = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN);
        try (BufferAllocator alloc = new RootAllocator()) {
            while (in.remaining() >= 5) {
                int len = in.getInt(in.position());
                if (in.remaining() < 5 + len) {
                    break;
                }
                in.getInt();
                byte type = in.get();
                byte[] frame = new byte[len];
                in.get(frame);
                frames++;
                if (type == ArrowFrameEncoder.HEARTBEAT) {
                    continue;
                }
                if (type == ArrowFrameEncoder.EVENT) {
                    events++;
                    out.add(JSON.readValue(frame, Map.class));
                    continue;
                }
                ByteBuffer f = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
                int h = f.getInt();
                Map<String, Object> header = JSON.readValue(frame, 4, h, Map.class);
                if ((9 + h) % 8 != 0) {
                    throw new IllegalStateException("the Arrow message does not start 8-aligned in its frame");
                }
                byte[] message = java.util.Arrays.copyOfRange(frame, 4 + h, frame.length);
                if (type == ArrowFrameEncoder.SCHEMA) {
                    schemas++;
                    if ("keys".equals(header.get("for"))) {
                        keysSchema = message;
                    } else {
                        rowsSchema = message;
                    }
                    continue;
                }
                batches++;
                String op = (String) header.get("op");
                List<Object> rows = read(alloc, op.equals("remove") ? keysSchema : rowsSchema, message, op.equals("remove"));
                if (((Number) header.get("part")).intValue() == 0) {
                    building = (Map<String, Object>) header.get("frame");
                    building.put("data", new LinkedHashMap<>((Map<String, Object>) building.get("data")));
                }
                ids.add((String) header.get("id"));
                Map<String, Object> data = (Map<String, Object>) building.get("data");
                ((List<Object>) data.computeIfAbsent(op, k -> new ArrayList<>())).addAll(rows);
                if (((Number) header.get("part")).intValue() == ((Number) header.get("parts")).intValue() - 1) {
                    out.add(building);
                    building = null;
                }
            }
        }
        return new Decoded(out, ids, schemas, batches, events, frames);
    }

    /** The rows (or, for keys, the key lists) of one batch, read against its schema. */
    private static List<Object> read(BufferAllocator alloc, byte[] schema, byte[] batch, boolean keys) throws IOException {
        ByteArrayOutputStream s = new ByteArrayOutputStream();
        s.write(schema);
        s.write(batch);
        s.write(EOS);
        List<Object> out = new ArrayList<>();
        try (ArrowStreamReader r = new ArrowStreamReader(new ByteArrayInputStream(s.toByteArray()), alloc)) {
            VectorSchemaRoot root = r.getVectorSchemaRoot();
            if (!r.loadNextBatch()) {
                throw new IllegalStateException("a batch frame without a batch");
            }
            List<Field> fields = root.getSchema().getFields();
            for (int i = 0; i < root.getRowCount(); i++) {
                Map<String, Object> row = new LinkedHashMap<>();
                List<Object> key = new ArrayList<>();
                for (Field f : fields) {
                    Map<String, String> md = f.getMetadata();
                    if (md.containsKey(ArrowFrameEncoder.MASK_META) || md.containsKey(ArrowFrameEncoder.REASON_META)) {
                        continue;
                    }
                    Object v = cell(root, f, i);
                    row.put(f.getName(), v);
                    key.add(v);
                }
                out.add(keys ? key : row);
            }
        }
        return out;
    }

    private static Object cell(VectorSchemaRoot root, Field f, int i) throws IOException {
        FieldVector mask = root.getVector(f.getName() + "$masked");
        if (mask != null && Boolean.TRUE.equals(mask.getObject(i))) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("$masked", true);
            FieldVector why = root.getVector(f.getName() + "$reason");
            if (why != null && why.getObject(i) != null) {
                m.put("reason", why.getObject(i).toString());
            }
            return m;
        }
        Object v = root.getVector(f.getName()).getObject(i);
        if (v == null) {
            return null;
        }
        if ("true".equals(f.getMetadata().get(ArrowFrameEncoder.JSON_META))) {
            return JSON.readValue(v.toString(), Object.class);
        }
        return v instanceof org.apache.arrow.vector.util.Text t ? t.toString() : v;
    }

    /** A value as its JSON reads back: two values are the same change when these are equal. */
    public static JsonNode canonical(Object v) throws IOException {
        return JSON.readTree(JSON.writeValueAsBytes(v));
    }

    /**
     * A reader's table after these changes (PROTOCOL 8.1): {@code reset} replaces every row, {@code remove} drops keys, {@code update} and
     * {@code add} merge their fields into the row of their key. Keys compare as their JSON text; the result is keyed the same way.
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Map<String, Object>> apply(List<String> key, List<Map<String, Object>> changes) throws IOException {
        Map<String, Map<String, Object>> rows = new java.util.TreeMap<>();
        for (Map<String, Object> c : changes) {
            if (!"msg".equals(c.get("t")) || !(c.get("data") instanceof Map<?, ?> d)) {
                continue;
            }
            if (d.get("reset") instanceof List<?> reset) {
                rows.clear();
                for (Object r : reset) {
                    Map<String, Object> row = (Map<String, Object>) r;
                    rows.put(keyText(key, row), new LinkedHashMap<>(row));
                }
            }
            for (Object k : d.get("remove") instanceof List<?> l ? l : List.of()) {
                rows.remove(canonical(k).toString());
            }
            for (String op : List.of("update", "add")) {
                for (Object r : d.get(op) instanceof List<?> l ? l : List.of()) {
                    Map<String, Object> row = (Map<String, Object>) r;
                    rows.computeIfAbsent(keyText(key, row), x -> new LinkedHashMap<>()).putAll(row);
                }
            }
        }
        Map<String, Map<String, Object>> out = new java.util.TreeMap<>();
        for (Map.Entry<String, Map<String, Object>> e : rows.entrySet()) {
            out.put(e.getKey(), JSON.convertValue(canonical(e.getValue()), Map.class));
        }
        return out;
    }

    private static String keyText(List<String> key, Map<String, Object> row) throws IOException {
        List<Object> k = new ArrayList<>();
        key.forEach(c -> k.add(row.get(c)));
        return canonical(k).toString();
    }
}
