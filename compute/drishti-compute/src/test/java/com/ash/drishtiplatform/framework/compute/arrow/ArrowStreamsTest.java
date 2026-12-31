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
package com.ash.drishtiplatform.framework.compute.arrow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.memory.RootAllocator;
import org.apache.arrow.vector.BigIntVector;
import org.apache.arrow.vector.types.pojo.ArrowType;
import org.apache.arrow.vector.types.pojo.Field;
import org.apache.arrow.vector.types.pojo.Schema;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The one stream writer when it fails: the caller sees the failure, and no end marker follows what was already sent. */
@Tag("kernel")
class ArrowStreamsTest {

    private static final byte[] EOS = {(byte) 0xFF, (byte) 0xFF, (byte) 0xFF, (byte) 0xFF, 0, 0, 0, 0};
    private static final Schema SCHEMA = new Schema(List.of(Field.nullable("ID", new ArrowType.Int(64, true))));

    private static ArrowStreams.BatchFiller rows(int batches, int failAt) {
        return (root, batch) -> {
            if (batch == failAt) {
                throw new IOException("the source failed at batch " + batch);
            }
            if (batch >= batches) {
                return -1;
            }
            BigIntVector id = (BigIntVector) root.getVector("ID");
            id.allocateNew(10);
            for (int i = 0; i < 10; i++) {
                id.set(i, batch * 10L + i);
            }
            return 10;
        };
    }

    private static boolean endsWithEos(byte[] b) {
        return b.length >= EOS.length && Arrays.equals(Arrays.copyOfRange(b, b.length - EOS.length, b.length), EOS);
    }

    @Test
    void aWholeStreamEndsWithTheEndMarker() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (BufferAllocator alloc = new RootAllocator()) {
            ArrowStreams.run(out, SCHEMA, null, alloc, 100, null, "the table", rows(3, -1));
            assertThat(alloc.getAllocatedMemory()).isZero();
        }
        assertThat(endsWithEos(out.toByteArray())).isTrue();
    }

    @Test
    void aFillerThatFailsOnTheSecondBatchBreaksTheStreamOffWithoutItsEndMarker() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (BufferAllocator alloc = new RootAllocator()) {
            assertThatThrownBy(() -> ArrowStreams.run(out, SCHEMA, null, alloc, 100, null, "the table", rows(3, 1)))
                    .isInstanceOf(IOException.class).hasMessageContaining("batch 1");
            assertThat(alloc.getAllocatedMemory()).as("the root is given back").isZero();
        }
        byte[] sent = out.toByteArray();
        assertThat(sent).as("the schema and the first batch went out").isNotEmpty();
        assertThat(endsWithEos(sent)).isFalse();
    }

    @Test
    void aBatchPastTheRowCapFailsTheStreamTheSameWay() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (BufferAllocator alloc = new RootAllocator()) {
            assertThatThrownBy(() -> ArrowStreams.run(out, SCHEMA, null, alloc, 5, null, "the table", rows(3, -1)))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("at most 5 rows");
        }
        assertThat(endsWithEos(out.toByteArray())).isFalse();
    }

    @Test
    void anErrorInTheFillerGoesOnAsItIsAndNoEndMarkerFollows() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ArrowStreams.BatchFiller first = rows(3, -1);
        try (BufferAllocator alloc = new RootAllocator()) {
            assertThatThrownBy(() -> ArrowStreams.run(out, SCHEMA, null, alloc, 100, null, "the table", (root, batch) -> {
                if (batch == 1) {
                    throw new AssertionError("an error, not an exception");
                }
                return first.fill(root, batch);
            })).isInstanceOf(AssertionError.class).hasMessage("an error, not an exception");
            assertThat(alloc.getAllocatedMemory()).isZero();
        }
        assertThat(out.toByteArray()).isNotEmpty();
        assertThat(endsWithEos(out.toByteArray())).isFalse();
    }
}
