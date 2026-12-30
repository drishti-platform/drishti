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
package com.ash.drishtiplatform.framework.server.analytics.host.query;

import com.ash.drishtiplatform.framework.server.data.ArrowAnswers;
import com.ash.drishtiplatform.framework.server.data.ArrowIpcWriter;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.arrow.flatbuf.Field;
import org.apache.arrow.flatbuf.Message;
import org.apache.arrow.flatbuf.MessageHeader;
import org.apache.arrow.flatbuf.RecordBatch;
import org.apache.arrow.flatbuf.Schema;
import org.apache.arrow.flatbuf.Type;

/** RUPAKA PHASE 0 PROOF OF CONCEPT (tests): reads back an Arrow IPC stream written by {@link ArrowIpcWriter}, from the format's own definitions. */
public final class ArrowTestReader {

    /** Column name to values (String, Long, Double or null), in order, and the row count. */
    public record Table(Map<String, List<Object>> columns, int rows) {}

    private ArrowTestReader() {}

    /** The schema's custom metadata (key to value, in order): what {@link ArrowAnswers} puts beside the table. */
    public static Map<String, String> metadata(byte[] bytes) {
        ByteBuffer in = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        if (in.getInt() != -1) {
            throw new IllegalStateException("no continuation marker");
        }
        int size = in.getInt();
        Message m = Message.getRootAsMessage(in.slice().order(ByteOrder.LITTLE_ENDIAN).limit(size));
        Schema s = (Schema) m.header(new Schema());
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < s.customMetadataLength(); i++) {
            out.put(s.customMetadata(i).key(), s.customMetadata(i).value());
        }
        return out;
    }

    public static Table read(byte[] bytes) {
        ByteBuffer in = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        List<String> names = new ArrayList<>();
        List<Byte> types = new ArrayList<>();
        List<Boolean> encoded = new ArrayList<>();
        Map<Long, List<Object>> dictionaries = new java.util.HashMap<>();
        Map<String, List<Object>> out = new LinkedHashMap<>();
        int rows = 0;
        boolean ended = false;
        while (in.remaining() >= 8) {
            if (in.getInt() != -1) {
                throw new IllegalStateException("no continuation marker");
            }
            int size = in.getInt();
            if (size == 0) {
                ended = true;
                break;
            }
            ByteBuffer meta = in.slice().order(ByteOrder.LITTLE_ENDIAN).limit(size);
            in.position(in.position() + size);
            Message m = Message.getRootAsMessage(meta);
            ByteBuffer body = in.slice().order(ByteOrder.LITTLE_ENDIAN).limit((int) m.bodyLength());
            in.position(in.position() + (int) m.bodyLength());
            if (m.headerType() == MessageHeader.Schema) {
                Schema s = (Schema) m.header(new Schema());
                for (int i = 0; i < s.fieldsLength(); i++) {
                    Field f = s.fields(i);
                    names.add(f.name());
                    types.add(f.typeType());
                    encoded.add(f.dictionary() != null);
                }
            } else if (m.headerType() == MessageHeader.DictionaryBatch) {     // a dictionary column's values (text), by the column's id
                org.apache.arrow.flatbuf.DictionaryBatch db = (org.apache.arrow.flatbuf.DictionaryBatch) m.header(new org.apache.arrow.flatbuf.DictionaryBatch());
                RecordBatch rb = db.data();
                List<Object> values = new ArrayList<>();
                var offsets = rb.buffers(1);
                var data = rb.buffers(2);
                for (int r = 0; r < rb.length(); r++) {
                    int from = body.getInt((int) offsets.offset() + r * 4);
                    int to = body.getInt((int) offsets.offset() + r * 4 + 4);
                    byte[] raw = new byte[to - from];
                    body.get((int) data.offset() + from, raw);
                    values.add(new String(raw, StandardCharsets.UTF_8));
                }
                dictionaries.put(db.id(), values);
            } else if (m.headerType() == MessageHeader.RecordBatch) {
                RecordBatch rb = (RecordBatch) m.header(new RecordBatch());
                int batchRows = (int) rb.length();
                rows += batchRows;                                    // a stream of several batches: the columns go on where the last ended
                int b = 0;
                for (int c = 0; c < names.size(); c++) {
                    long nulls = rb.nodes(c).nullCount();
                    var validity = rb.buffers(b++);
                    List<Object> col = new ArrayList<>();
                    boolean dict = encoded.get(c);
                    boolean text = types.get(c) == Type.Utf8 && !dict;
                    var first = rb.buffers(b++);
                    var second = text ? rb.buffers(b++) : null;
                    for (int r = 0; r < batchRows; r++) {
                        boolean valid = nulls == 0 || (body.get((int) validity.offset() + (r >> 3)) >> (r & 7) & 1) == 1;
                        if (!valid) {
                            col.add(null);
                        } else if (dict) {
                            col.add(dictionaries.get((long) c).get(body.getInt((int) first.offset() + r * 4)));
                        } else if (text) {
                            int from = body.getInt((int) first.offset() + r * 4);
                            int to = body.getInt((int) first.offset() + r * 4 + 4);
                            byte[] raw = new byte[to - from];
                            body.get((int) second.offset() + from, raw);
                            col.add(new String(raw, StandardCharsets.UTF_8));
                        } else if (types.get(c) == Type.Bool) {
                            col.add((body.get((int) first.offset() + (r >> 3)) >> (r & 7) & 1) == 1);
                        } else if (types.get(c) == Type.Int) {
                            col.add(body.getLong((int) first.offset() + r * 8));
                        } else {
                            col.add(body.getDouble((int) first.offset() + r * 8));
                        }
                    }
                    out.computeIfAbsent(names.get(c), k -> new ArrayList<>()).addAll(col);
                }
            }
        }
        names.forEach(n -> out.computeIfAbsent(n, k -> new ArrayList<>()));
        if (!ended) {
            throw new IllegalStateException("no end-of-stream marker");
        }
        return new Table(out, rows);
    }
}
