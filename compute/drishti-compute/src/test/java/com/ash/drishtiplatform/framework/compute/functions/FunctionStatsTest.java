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
package com.ash.drishtiplatform.framework.compute.functions;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("kernel")
class FunctionStatsTest {

    private static final Instant T = Instant.parse("2026-12-14T10:00:00Z");

    @Test
    void outcomesUpdateCallsFailuresAndRetriesExactly() {
        FunctionStats s = new FunctionStats();
        s.record("p/f@1", "ok", 5, T);
        s.record("p/f@1", "ok retried", 7, T);
        s.record("p/f@1", "failed ENG-7001", 9, T.plusSeconds(1));
        s.record("p/f@1", "failed ENG-7001 retried", 11, T.plusSeconds(2));
        s.record("p/f@1", "refused ENG-3008", 0, T.plusSeconds(3));
        FunctionStats.Row r = s.row("p/f@1");
        assertThat(r.calls()).isEqualTo(5);
        assertThat(r.failures()).isEqualTo(2);
        assertThat(r.retries()).isEqualTo(2);
        assertThat(r.lastError()).isEqualTo("failed ENG-7001 retried");
        assertThat(r.lastErrorAt()).isEqualTo(T.plusSeconds(2));
        assertThat(r.lastCallAt()).isEqualTo(T.plusSeconds(3));
    }

    @Test
    void aRefusalAddsNoLatencySample() {
        FunctionStats s = new FunctionStats();
        s.record("p/f@1", "refused ENG-3008", 5000, T);
        assertThat(s.row("p/f@1").p95()).isZero();
        s.record("p/f@1", "ok", 4, T);
        assertThat(s.row("p/f@1").p95()).isEqualTo(4);
    }

    @Test
    void p95OfOneToAHundredMillisecondsIs95() {
        FunctionStats s = new FunctionStats();
        for (int i = 1; i <= 100; i++) {
            s.record("p/f@1", "ok", i, T);
        }
        assertThat(s.row("p/f@1").p95()).isEqualTo(95);
        assertThat(s.row("p/f@1").p50()).isEqualTo(50);
    }

    @Test
    void anUnknownReferenceIsZeros() {
        FunctionStats.Row r = new FunctionStats().row("nobody/x@1");
        assertThat(r.calls()).isZero();
        assertThat(r.failures()).isZero();
        assertThat(r.retries()).isZero();
        assertThat(r.lastError()).isNull();
        assertThat(r.lastCallAt()).isNull();
    }

    @Test
    void forgetStartsOver() {
        FunctionStats s = new FunctionStats();
        s.record("p/f@1", "ok", 1, T);
        s.forget("p/f@1");
        assertThat(s.row("p/f@1").calls()).isZero();
    }

    @Test
    void eightThreadsTenThousandRecordsEachCountEightyThousand() throws Exception {
        FunctionStats s = new FunctionStats();
        ExecutorService ex = Executors.newFixedThreadPool(8);
        for (int t = 0; t < 8; t++) {
            ex.submit(() -> {
                for (int i = 0; i < 10_000; i++) {
                    s.record("p/f@1", "ok", i % 50, T);
                }
            });
        }
        ex.shutdown();
        assertThat(ex.awaitTermination(60, TimeUnit.SECONDS)).isTrue();
        assertThat(s.row("p/f@1").calls()).isEqualTo(80_000);
    }
}
