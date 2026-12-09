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
package com.ash.drishtiplatform.framework.common.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A7: the start's preparations run one at a time, and the start's other warm-up work sees them busy until the last has run. */
@Tag("kernel")
class StartPreparationsTest {

    @Test
    void preparationsAtStartRunOneAtATimeAndAreBusyUntilTheLastEnds() throws Exception {
        StartPreparations.Ticket a = StartPreparations.enqueue();
        StartPreparations.Ticket b = StartPreparations.enqueue();
        assertThat(StartPreparations.busy()).isTrue();
        AtomicInteger running = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        CountDownLatch go = new CountDownLatch(1);
        Runnable work = () -> {
            most.accumulateAndGet(running.incrementAndGet(), Math::max);
            try {
                go.await(5, TimeUnit.SECONDS);
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            running.decrementAndGet();
        };
        Thread ta = Thread.ofVirtual().start(() -> a.run(work));
        Thread tb = Thread.ofVirtual().start(() -> b.run(work));
        Thread.sleep(100);
        assertThat(running.get()).as("the second waits its turn").isEqualTo(1);
        go.countDown();
        ta.join(5_000);
        tb.join(5_000);
        assertThat(most.get()).isEqualTo(1);
        assertThat(StartPreparations.busy()).isFalse();
    }

    @Test
    void aPreparationThatFailsStillEndsItsTurn() {
        StartPreparations.Ticket t = StartPreparations.enqueue();
        try {
            t.run(() -> {
                throw new IllegalStateException("the engine refused");
            });
        } catch (IllegalStateException expected) {
            // the failure is the caller's to log
        }
        assertThat(StartPreparations.busy()).isFalse();
    }
}
