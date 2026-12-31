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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * {@link ArrowIpcWriter#complete}: a stream is whole only with its end-of-stream marker as its last message. Cut anywhere, at every message
 * boundary and inside every message, it is not; the cut right after a batch whose last value is the int64 4294967295 ends in the marker's
 * bytes and is still not whole, because the framing is walked, not the last eight bytes compared.
 */
@Tag("kernel")
class ArrowStreamWholeTest {

    static final byte[] EOS = {(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0, 0, 0, 0};

    /** Two batches of one int64 column, its last value 4294967295 (bytes FF FF FF FF 00 00 00 00). */
    static byte[] twoBatches() {
        int rows = ArrowIpcWriter.BATCH_ROWS + 5;
        Object[] v = new Object[rows];
        for (int i = 0; i < rows; i++) {
            v[i] = (long) i;
        }
        v[rows - 1] = 4_294_967_295L;
        return ArrowIpcWriter.write(List.of(new ArrowIpcWriter.Column("n", ArrowIpcWriter.Kind.INT64, v)), rows);
    }

    /** Where each message starts, and where the stream ends, as Arrow's own reader frames them. */
    static List<Integer> boundaries(byte[] b) throws java.io.IOException {
        List<Integer> out = new ArrayList<>();
        org.apache.arrow.vector.ipc.ReadChannel ch = new org.apache.arrow.vector.ipc.ReadChannel(
                java.nio.channels.Channels.newChannel(new java.io.ByteArrayInputStream(b)));
        while (true) {
            out.add((int) ch.bytesRead());
            org.apache.arrow.vector.ipc.message.MessageMetadataResult m = org.apache.arrow.vector.ipc.message.MessageSerializer.readMessage(ch);
            if (m == null) {
                break;
            }
            ch.readFully(java.nio.ByteBuffer.allocate((int) m.getMessageBodyLength()));
        }
        out.add((int) ch.bytesRead());
        return out;
    }

    @Test
    void aWholeStreamIsWholeAndEveryCutIsNot() throws Exception {
        byte[] b = twoBatches();
        assertThat(ArrowIpcWriter.complete(b)).isTrue();
        List<Integer> at = boundaries(b);
        assertThat(at).as("schema, two batches, the marker, the end").hasSize(5);
        assertThat(at.get(3)).isEqualTo(b.length - 8);
        assertThat(at.get(at.size() - 1)).isEqualTo(b.length);
        for (int cut = 0; cut < b.length; cut++) {
            if (com.ash.drishtiplatform.framework.server.net.ArrowFraming.complete(b, cut)) {
                throw new AssertionError("a stream cut at byte " + cut + " of " + b.length + " reads as whole (boundaries " + at + ")");
            }
        }
        assertThat(ArrowIpcWriter.complete(Arrays.copyOf(b, b.length + 8))).as("nothing after the marker").isFalse();
        byte[] twice = Arrays.copyOf(b, b.length + 8);
        System.arraycopy(EOS, 0, twice, b.length, 8);
        assertThat(ArrowIpcWriter.complete(twice)).as("a second marker is something after the first").isFalse();
    }

    @Test
    void theCutAfterABatchEndingInTheMarkersBytesIsNotWhole() throws Exception {
        byte[] b = twoBatches();
        List<Integer> at = boundaries(b);
        int afterSecondBatch = at.get(3);
        byte[] cut = Arrays.copyOf(b, afterSecondBatch);
        assertThat(Arrays.copyOfRange(cut, cut.length - 8, cut.length)).as("the batch ends in the bytes of the marker").isEqualTo(EOS);
        assertThat(ArrowIpcWriter.complete(cut)).isFalse();
    }

    @Test
    void aZeroRowAnswerAndOneBatchAreWholeAndNothingElseIs() {
        assertThat(ArrowIpcWriter.complete(ArrowIpcWriter.write(List.of(new ArrowIpcWriter.Column("x", ArrowIpcWriter.Kind.TEXT, new Object[0])), 0))).isTrue();
        assertThat(ArrowIpcWriter.complete(ArrowIpcWriter.write(List.of(new ArrowIpcWriter.Column("x", ArrowIpcWriter.Kind.TEXT, new Object[] {"a", null})), 2))).isTrue();
        assertThat(ArrowIpcWriter.complete(EOS)).as("a marker alone is no stream").isFalse();
        assertThat(ArrowIpcWriter.complete(new byte[0])).isFalse();
        assertThat(ArrowIpcWriter.complete(null)).isFalse();
        assertThat(ArrowIpcWriter.complete("{\"rows\":[]}".getBytes(java.nio.charset.StandardCharsets.UTF_8))).isFalse();
    }
}
