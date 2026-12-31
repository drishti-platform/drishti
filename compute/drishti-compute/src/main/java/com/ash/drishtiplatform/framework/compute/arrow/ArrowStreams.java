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

import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.time.Duration;
import org.apache.arrow.memory.BufferAllocator;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.dictionary.DictionaryProvider;
import org.apache.arrow.vector.ipc.ArrowStreamWriter;
import org.apache.arrow.vector.types.pojo.Schema;

/**
 * The one Arrow IPC stream writer of the server: every Arrow stream Drishti writes (the table answers and desktop grants of
 * {@code ArrowIpcWriter}, the compute exchange's tables of {@link ArrowIpc}) goes through {@link #run}. It lives here, at the lowest layer that
 * writes Arrow, so both reach it. It owns the stream's framing only: the schema, the dictionaries once, the batches a {@link BatchFiller} puts
 * in one root, the end marker; what goes in the vectors is the caller's.
 *
 * <p>A failure part-way (a filler, an allocator's cap, the reader gone, the deadline) breaks the stream off where it is: nothing more goes
 * out, the end marker included, so a reader sees a broken stream and never a valid one with fewer rows.
 */
public final class ArrowStreams {

    private ArrowStreams() {}

    /** Fills the root with the next batch: the rows it put there, or -1 when there are no more. */
    @FunctionalInterface
    public interface BatchFiller {
        /**
         * @param root  the one root of the stream: its vectors keep their buffers from batch to batch
         * @param batch 0 for the first batch, then 1, 2...
         */
        int fill(VectorSchemaRoot root, int batch) throws IOException;
    }

    /**
     * Writes one stream: {@code schema}, the dictionaries of {@code provider} (may be null) once before the first batch, then the batches
     * {@code filler} puts in one root until it answers -1, then the end marker. {@code target} is flushed after each batch and never closed.
     * The root comes from {@code alloc} and is closed here; {@code alloc} and the dictionaries stay the caller's.
     *
     * @param maxRows  the most rows one batch may hold (a filler that puts more fails the stream)
     * @param deadline the longest the whole stream may take, checked after each batch; null for none
     * @param what     what the stream is, for the deadline's words ("the answer")
     */
    public static void run(OutputStream target, Schema schema, DictionaryProvider provider, BufferAllocator alloc, int maxRows, Duration deadline,
            String what, BatchFiller filler) throws IOException {
        Guarded out = new Guarded(target, what);
        long end = deadline == null ? 0 : System.nanoTime() + deadline.toNanos();
        try (VectorSchemaRoot root = VectorSchemaRoot.create(schema, alloc);
                ArrowStreamWriter writer = new ArrowStreamWriter(root, provider, Channels.newChannel(out))) {
            boolean ended = false;
            try {
                writer.start();
                for (int batch = 0; ; batch++) {
                    int n = filler.fill(root, batch);
                    if (n < 0) {
                        break;
                    }
                    if (n > maxRows) {
                        throw new IllegalStateException("a batch holds at most " + maxRows + " rows, not " + n);
                    }
                    root.setRowCount(n);
                    writer.writeBatch();
                    out.flush();
                    if (deadline != null && System.nanoTime() - end > 0) {
                        throw new IOException(what + " took longer than " + deadline.toMinutes() + " minutes to write: the caller reads too slowly");
                    }
                }
                writer.end();
                ended = true;
            } finally {
                if (!ended) {
                    // whatever failed propagates as it is; nothing more goes out, the end marker included (closing the writer would
                    // otherwise write one), so closing it then only gives buffers back
                    out.abort();
                }
            }
        }
        out.rethrow();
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

    /** The caller's stream behind the writer: never closed; after a failure nothing more is written to it. */
    private static final class Guarded extends OutputStream {
        private final OutputStream out;
        private final String what;
        private IOException failed;

        Guarded(OutputStream out, String what) {
            this.out = out;
            this.what = what;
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
        void abort() {
            if (failed == null) {
                failed = new IOException(what + " was broken off while it was written");
            }
        }

        void rethrow() throws IOException {
            if (failed != null) {
                throw failed;
            }
        }
    }
}
