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
package com.ash.drishtiplatform.framework.server.flight;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.hot.HotScope;
import com.ash.drishtiplatform.framework.flight.FlightBackend;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.arrow.vector.VectorSchemaRoot;
import org.apache.arrow.vector.types.pojo.Schema;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A Flight stream's hot reader scope (i12 H8-4): what the form's batches hold is the stream's, whichever gRPC thread runs a {@code next()},
 * and it is given back when the stream is closed: at its end, or at once on a client cancel.
 */
@Tag("kernel")
class FlightReaderScopeTest {

    /** A form's batches that hold one key per batch, as a hand-out of an open book does. */
    static final class Holding implements FlightBackend.BatchSource {
        final AtomicInteger readers = new AtomicInteger();
        final Object key = new Object();
        int left;

        Holding(int batches) {
            left = batches;
        }

        @Override
        public Schema schema() {
            return new Schema(java.util.List.of());
        }

        @Override
        public boolean next(VectorSchemaRoot root) {
            HotScope.hold(key, "test", () -> {
                readers.incrementAndGet();
                return readers::decrementAndGet;
            });
            return --left > 0;
        }
    }

    private static ServerFlightBackend.ScopedSource stream(Holding src) {
        HotScope opened = HotScope.open("flight var part 0");
        return new ServerFlightBackend.ScopedSource(src, opened.detach());
    }

    @Test
    void theStreamHoldsWhatItsBatchesReadUntilItEnds() throws Exception {
        Holding src = new Holding(3);
        ServerFlightBackend.ScopedSource s = stream(src);
        assertThat(HotScope.active()).as("the opening thread is free").isFalse();
        ExecutorService grpc = Executors.newFixedThreadPool(2);
        try {
            boolean more = true;
            while (more) {
                more = grpc.submit(() -> s.next(null)).get(10, TimeUnit.SECONDS);       // each batch on whichever thread gRPC gives
            }
            assertThat(src.readers.get()).as("held once by the stream, still open").isEqualTo(1);
            assertThat(HotScope.readers(src.key)).extracting(HotScope.Reader::scope).containsExactly("flight var part 0");
        } finally {
            grpc.shutdownNow();
        }
        s.close();
        assertThat(src.readers.get()).isZero();
        assertThat(HotScope.readers(src.key)).isEmpty();
    }

    @Test
    void aClientCancelReleasesAtOnce() {
        Holding src = new Holding(100);
        ServerFlightBackend.ScopedSource s = stream(src);
        s.next(null);                                                   // one batch, then the client goes away
        assertThat(src.readers.get()).isEqualTo(1);
        s.close();                                                      // the producer's try-with-resources on the cancel
        assertThat(src.readers.get()).isZero();
    }
}
