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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.compute.arrow.ArrowMemory;
import com.ash.drishtiplatform.framework.server.analytics.host.query.ArrowTestReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.vector.Float8Vector;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.complex.FixedSizeListVector;
import org.apache.arrow.vector.ipc.ArrowStreamReader;
import org.apache.arrow.vector.types.pojo.ArrowType;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * TR15-2 (data-transport design 3.2–3.4, 7): the one batched writer. 200,000 rows are four batches (65,536 + 65,536 + 65,536 + 3,392)
 * equal cell for cell to the table; the official Arrow Java reader reads it; a fixed-size list of float64 round-trips; a value of a hidden
 * row or a masked (null) cell never occurs in the bytes, also when the buffers are reused from batch to batch; the off-heap memory is back to
 * what it was after a caller that went away half way; the counted length equals the written one.
 */
@Tag("kernel")
class ArrowBatchedWriterTest {

    static final String CANARY = "CANARY-7f3a-hidden";
    static final double CANARY_D = -98765.4321012345;

    static List<ArrowIpcWriter.Column> table(int n) {
        Object[] id = new Object[n];
        Object[] desk = new Object[n];
        Object[] qty = new Object[n];
        Object[] pnl = new Object[n];
        for (int i = 0; i < n; i++) {
            id[i] = "T-" + i;
            desk[i] = i % 7 == 0 ? null : "DESK-" + (i % 5);
            qty[i] = i % 11 == 0 ? null : (long) i * 3;
            pnl[i] = i % 13 == 0 ? null : i * 0.25 - 1e6;
        }
        return List.of(new ArrowIpcWriter.Column("id", ArrowIpcWriter.Kind.TEXT, id), new ArrowIpcWriter.Column("desk", ArrowIpcWriter.Kind.TEXT, desk),
                new ArrowIpcWriter.Column("qty", ArrowIpcWriter.Kind.INT64, qty), new ArrowIpcWriter.Column("pnl", ArrowIpcWriter.Kind.FLOAT64, pnl));
    }

    /** The record batches' row counts, read from the stream's own framing. */
    static List<Long> batches(byte[] bytes) {
        ByteBuffer in = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        List<Long> out = new ArrayList<>();
        while (in.remaining() >= 8) {
            in.getInt();
            int size = in.getInt();
            if (size == 0) {
                break;
            }
            var m = org.apache.arrow.flatbuf.Message.getRootAsMessage(in.slice().order(ByteOrder.LITTLE_ENDIAN).limit(size));
            in.position(in.position() + size + (int) m.bodyLength());
            if (m.headerType() == org.apache.arrow.flatbuf.MessageHeader.RecordBatch) {
                out.add(((org.apache.arrow.flatbuf.RecordBatch) m.header(new org.apache.arrow.flatbuf.RecordBatch())).length());
            }
        }
        return out;
    }

    @Test
    void twoHundredThousandRowsAreFourBatchesEqualCellForCell() throws Exception {
        int n = 200_000;
        List<ArrowIpcWriter.Column> cols = table(n);
        ArrowIpcWriter.Stream s = new ArrowIpcWriter.Stream(cols, n, Map.of("drishti.answer", "{}"), Set.of(1), Set.of());
        byte[] bytes = s.bytes();
        assertThat(batches(bytes)).containsExactly(65_536L, 65_536L, 65_536L, 3_392L);
        assertThat(s.streamBytes()).isEqualTo(bytes.length);
        String dump = System.getenv("DRISHTI_ARROW_DUMP");                // a folder: pyarrow and Arrow JS read the same bytes (DATA_GUIDE 2.6)
        if (dump != null && !dump.isBlank()) {
            java.nio.file.Files.write(java.nio.file.Path.of(dump, "batched-200000.arrow"), bytes);
            double[][] v = new double[70_000][];
            for (int i = 0; i < v.length; i++) {
                v[i] = i % 4 == 1 ? null : new double[] {i, -i, i * 0.5};
            }
            java.nio.file.Files.write(java.nio.file.Path.of(dump, "vectors-70000.arrow"),
                    ArrowIpcWriter.stream(List.of(ArrowIpcWriter.Column.vectors("pnl", 3, v)), v.length).bytes());
        }
        ArrowTestReader.Table t = ArrowTestReader.read(bytes);
        assertThat(t.rows()).isEqualTo(n);
        for (ArrowIpcWriter.Column c : cols) {
            assertThat(t.columns().get(c.name())).as(c.name()).containsExactly(c.values());
        }
        // the official reader agrees, and the dictionary was written once, before the first batch
        try (BufferAllocator a = ArrowMemory.child("test-read", 0); ArrowStreamReader r = new ArrowStreamReader(new ByteArrayInputStream(bytes), a)) {
            long rows = 0;
            int got = 0;
            while (r.loadNextBatch()) {
                VectorSchemaRoot root = r.getVectorSchemaRoot();
                Float8Vector pnl = (Float8Vector) root.getVector("pnl");
                for (int i = 0; i < root.getRowCount(); i++) {
                    Object want = cols.get(3).values()[(int) rows + i];
                    if (want == null) {
                        assertThat(pnl.isNull(i)).isTrue();
                    } else {
                        assertThat(Double.doubleToRawLongBits(pnl.get(i))).isEqualTo(Double.doubleToRawLongBits((Double) want));
                    }
                }
                rows += root.getRowCount();
                got++;
            }
            assertThat(rows).isEqualTo(n);
            assertThat(got).isEqualTo(4);
            assertThat(r.getDictionaryVectors()).hasSize(1);
        }
    }

    @Test
    void theScenarioMatrixOverOneBatchIsBitEqualCellForCell() {
        Map<String, Object> m = ArrowAnswersBitEqualTest.matrix(70_000, 3);
        byte[] bytes = ArrowAnswers.encode(m, "records", "rows").orElseThrow();
        assertThat(batches(bytes)).containsExactly(65_536L, 4_464L);
        ArrowTestReader.Table t = ArrowTestReader.read(bytes);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) m.get("rows");
        for (String col : List.of("T0", "T1", "T2")) {
            List<Object> got = t.columns().get(col);
            for (int i = 0; i < rows.size(); i++) {
                assertThat(Double.doubleToRawLongBits((Double) got.get(i))).as(col + " row " + i)
                        .isEqualTo(Double.doubleToRawLongBits((Double) rows.get(i).get(col)));
            }
        }
    }

    @Test
    void aFixedSizeListOfFloat64RoundTripsAndANullRowHoldsZeroes() throws Exception {
        int n = 70_000;
        double[][] v = new double[n][];
        for (int i = 0; i < n; i++) {
            v[i] = i % 4 == 1 ? null : new double[] {i, -i, i * 0.5};
        }
        byte[] bytes = ArrowIpcWriter.stream(List.of(ArrowIpcWriter.Column.vectors("pnl", 3, v)), n).bytes();
        try (BufferAllocator a = ArrowMemory.child("test-read", 0); ArrowStreamReader r = new ArrowStreamReader(new ByteArrayInputStream(bytes), a)) {
            assertThat(r.getVectorSchemaRoot().getSchema().getFields().get(0).getType()).isEqualTo(new ArrowType.FixedSizeList(3));
            int row = 0;
            while (r.loadNextBatch()) {
                FixedSizeListVector l = (FixedSizeListVector) r.getVectorSchemaRoot().getVector(0);
                Float8Vector items = (Float8Vector) l.getDataVector();
                for (int i = 0; i < l.getValueCount(); i++, row++) {
                    for (int k = 0; k < 3; k++) {
                        double got = items.get(i * 3 + k);
                        if (v[row] == null) {
                            assertThat(l.isNull(i)).isTrue();
                            assertThat(Double.doubleToRawLongBits(got)).as("a null row's slots are zero").isZero();
                        } else {
                            assertThat(got).isEqualTo(v[row][k]);
                        }
                    }
                }
            }
            assertThat(row).isEqualTo(n);
        }
        assertThatThrownBy(() -> ArrowIpcWriter.stream(List.of(ArrowIpcWriter.Column.vectors("x", 2, new double[][] {{1, 2, 3}})), 1).bytes())
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not a double[] of 2");
    }

    static int occurrences(byte[] hay, byte[] needle) {
        int count = 0;
        outer:
        for (int i = 0; i + needle.length <= hay.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (hay[i + j] != needle[j]) {
                    continue outer;
                }
            }
            count++;
        }
        return count;
    }

    static byte[] le(double d) {
        return ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putDouble(d).array();
    }

    @Test
    void aHiddenRowsOrAMaskedCellsValueNeverOccursInTheBytes() {
        // the read path hands the writer the visible rows; the canary sits in a row it filtered out and in cells it masked (null)
        int n = 140_000;
        List<Map<String, Object>> all = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Map<String, Object> r = new LinkedHashMap<>();
            boolean hidden = i % 1000 == 999;
            r.put("desk", hidden ? CANARY : "DESK-" + (i % 4));
            r.put("pnl", hidden ? CANARY_D : (double) i);
            r.put("dv01", i < 65_536 ? (Object) CANARY_D : null);       // seen in the first batch only; masked (null) in the rest
            r.put("hidden", hidden);
            all.add(r);
        }
        List<Map<String, Object>> visible = new ArrayList<>();
        for (Map<String, Object> r : all) {
            if (!Boolean.TRUE.equals(r.get("hidden"))) {
                Map<String, Object> c = new LinkedHashMap<>(r);
                c.remove("hidden");
                visible.add(c);
            }
        }
        // the batch reused for rows 65,536 on held the canary in every dv01 slot: reset zeroes it, so it occurs only in the first batch
        long seen = visible.stream().filter(r -> r.get("dv01") != null).count();
        byte[] bytes = ArrowAnswers.encode(new LinkedHashMap<>(Map.of("rows", visible)), "records", "rows").orElseThrow();
        assertThat(occurrences(bytes, CANARY.getBytes(StandardCharsets.UTF_8))).as("a hidden row's text, dictionary included").isZero();
        assertThat(occurrences(bytes, le(CANARY_D))).as("the canary only where it is seen").isEqualTo((int) seen);
        Map<String, Object> masked = new LinkedHashMap<>();
        masked.put("rows", visible.subList(65_536, visible.size()));
        assertThat(occurrences(ArrowAnswers.encode(masked, "records", "rows").orElseThrow(), le(CANARY_D))).as("masked cells only").isZero();
    }

    static final byte[] EOS = {-1, -1, -1, -1, 0, 0, 0, 0};

    static boolean ended(byte[] b) {
        return b.length >= 8 && java.util.Arrays.equals(java.util.Arrays.copyOfRange(b, b.length - 8, b.length), EOS);
    }

    @Test
    void aFailureInTheSecondBatchBreaksTheStreamOffWithoutItsEndMarker() {
        Object[] bad = new Object[70_001];
        java.util.Arrays.fill(bad, "ok");
        bad[70_000] = 42L;                                              // a cell of the wrong type: the filler throws in batch 2
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        long before = ArrowMemory.allocated();
        assertThatThrownBy(() -> ArrowIpcWriter.stream(List.of(new ArrowIpcWriter.Column("x", ArrowIpcWriter.Kind.TEXT, bad)), bad.length).writeTo(out))
                .isInstanceOf(ClassCastException.class);
        byte[] b = out.toByteArray();
        assertThat(batches(b)).as("only the first batch went out").containsExactly(65_536L);
        assertThat(ended(b)).as("no end-of-stream marker after a failure").isFalse();
        assertThat(ArrowMemory.allocated()).isEqualTo(before);
        assertThat(ended(ArrowIpcWriter.write(table(70_000), 70_000))).as("a whole stream ends with it").isTrue();
    }

    @Test
    void theConverterAnswersABusyRefusalInWordsAndBreaksOffAFailureAfterTheFirstByte() throws Exception {
        ArrowStreamConverter conv = new ArrowStreamConverter();
        org.springframework.mock.web.MockHttpServletResponse res = new org.springframework.mock.web.MockHttpServletResponse();
        Object[] bad = new Object[70_001];
        java.util.Arrays.fill(bad, "ok");
        bad[70_000] = 42L;
        assertThatThrownBy(() -> conv.write(ArrowIpcWriter.stream(List.of(new ArrowIpcWriter.Column("x", ArrowIpcWriter.Kind.TEXT, bad)), bad.length),
                org.springframework.http.MediaType.parseMediaType(ArrowIpcWriter.ARROW), new org.springframework.http.server.ServletServerHttpResponse(res)))
                .isInstanceOf(ArrowStreamConverter.Aborted.class);
        assertThat(ended(res.getContentAsByteArray())).isFalse();
        // admission: refused before a byte is written, so the error handlers can still answer it (503, in words)
        assertThatThrownBy(() -> ArrowIpcWriter.admit(ArrowIpcWriter.TOTAL_BYTES + 1)).isInstanceOf(com.ash.drishtiplatform.api.error.DrishtiException.class)
                .hasMessageContaining("very busy");
        assertThat(ArrowIpcWriter.answersAllocated()).isZero();
    }

    @Test
    void wideRowsMakeSmallerBatches() {
        double[][] v = new double[70_000][];
        for (int i = 0; i < v.length; i++) {
            v[i] = new double[500];
        }
        List<ArrowIpcWriter.Column> wide = List.of(ArrowIpcWriter.Column.vectors("path", 500, v));
        int step = ArrowIpcWriter.batchRows(wide, Set.of(), Set.of());
        assertThat(step).isEqualTo((int) (ArrowIpcWriter.BATCH_BYTES / (1 + 8 * 500)));
        assertThat(ArrowIpcWriter.batchRows(table(10), Set.of(), Set.of(1))).isEqualTo(ArrowIpcWriter.BATCH_ROWS);
        assertThat(batches(ArrowIpcWriter.stream(wide.stream().map(c -> new ArrowIpcWriter.Column(c.name(), c.kind(),
                java.util.Arrays.copyOf(c.values(), 10_000), 500)).toList(), 10_000).bytes())).allMatch(n -> n <= step).hasSize((10_000 + step - 1) / step);
    }

    @Test
    void theMemoryIsGivenBackWhenTheCallerGoesAwayHalfWay() {
        long before = ArrowMemory.allocated();
        ArrowIpcWriter.Stream s = new ArrowIpcWriter.Stream(table(150_000), 150_000, Map.of(), Set.of(1), Set.of());
        OutputStream aborting = new OutputStream() {
            int written;

            @Override
            public void write(int b) throws IOException {
                write(new byte[] {(byte) b}, 0, 1);
            }

            @Override
            public void write(byte[] b, int off, int len) throws IOException {
                written += len;
                if (written > 1_500_000) {
                    throw new IOException("Broken pipe (the caller went away)");
                }
            }
        };
        assertThatThrownBy(() -> s.writeTo(aborting)).isInstanceOf(IOException.class).hasMessageContaining("Broken pipe");
        assertThat(ArrowMemory.allocated()).isEqualTo(before);
        assertThat(ArrowMemory.root().getChildAllocators()).noneMatch(a -> a.getName().equals("arrow-answer"));
        // and the stream is never closed by the writer (the response belongs to the server)
        ByteArrayOutputStream open = new ByteArrayOutputStream() {
            @Override
            public void close() {
                throw new AssertionError("closed the caller's stream");
            }
        };
        ArrowIpcWriter.stream(table(10), 10).bytes();
        try {
            ArrowIpcWriter.stream(table(10), 10).writeTo(open);
        } catch (IOException e) {
            throw new AssertionError(e);
        }
        assertThat(open.size()).isPositive();
    }
}
