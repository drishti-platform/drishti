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
package com.ash.drishtiplatform.framework.server.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;

import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.engine.live.LiveProperties;
import com.ash.drishtiplatform.framework.engine.live.LiveStreamSlots;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("kernel")
class LiveStreamSlotsTest {

    @Test
    void concurrentRequestsNeverExceedTheCapAndSlotsReleaseOnce() throws Exception {
        LiveStreamSlots slots = new LiveStreamSlots(new LiveProperties(Duration.ofMillis(50), null, 10, null, null, null));
        CountDownLatch go = new CountDownLatch(1);
        List<Future<LiveStreamSlots.Slot>> tries = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(16)) {
            for (int i = 0; i < 200; i++) {
                tries.add(pool.submit(() -> {
                    go.await();
                    return slots.tryAcquire(new Principal("u" + java.util.concurrent.ThreadLocalRandom.current().nextInt(200), List.of()));
                }));
            }
            go.countDown();
        }
        List<LiveStreamSlots.Slot> held = new ArrayList<>();
        for (Future<LiveStreamSlots.Slot> f : tries) {
            if (f.get() != null) {
                held.add(f.get());
            }
        }
        assertThat(held).hasSize(10);
        assertThat(slots.open()).isEqualTo(10);
        held.forEach(s -> {
            s.release();
            s.release();                      // idempotent
        });
        assertThat(slots.open()).isZero();
    }

    private static LiveStreamSlots capped(int server, int perUser) {
        return new LiveStreamSlots(new LiveProperties(Duration.ofMillis(50), null, server, null, null, perUser));
    }

    @Test
    void oneUserIsCappedAndAnotherUserIsNot() {
        LiveStreamSlots slots = capped(100, 3);
        Principal ann = new Principal("ann", List.of());
        Principal bob = new Principal("bob", List.of());
        List<LiveStreamSlots.Slot> mine = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            mine.add(slots.tryAcquire(ann));
        }
        assertThatThrownBy(() -> slots.tryAcquire(ann)).isInstanceOf(DrishtiException.class).hasMessageContaining("already hold 3 live streams")
                .hasMessageContaining("drishti.live.max-streams-per-user").satisfies(e -> assertThat(((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.LIVE_STREAM));
        assertThat(slots.open()).as("a refused request holds nothing").isEqualTo(3);
        assertThat(slots.tryAcquire(bob)).as("another user is not held up by ann").isNotNull();
        mine.get(0).release();
        assertThat(slots.tryAcquire(ann)).as("a released slot is free again").isNotNull();
    }

    @Test
    void anEmbeddedAppUserIsCountedApartFromTheSameUserInTheConsole() {
        LiveStreamSlots slots = capped(100, 1);
        Principal console = new Principal("ann", List.of());
        Principal embedded = new Principal("ann", List.of(), "risk-app");
        assertThat(slots.tryAcquire(console)).isNotNull();
        assertThat(slots.tryAcquire(embedded)).as("the same person through an embedded application has a count of their own").isNotNull();
        assertThatThrownBy(() -> slots.tryAcquire(embedded)).isInstanceOf(DrishtiException.class);
        assertThat(slots.openFor(console)).isEqualTo(1);
        assertThat(slots.openFor(embedded)).isEqualTo(1);
    }

    @Test
    void releaseIsIdempotentAndFreesTheUsersSlot() {
        LiveStreamSlots slots = capped(100, 2);
        Principal ann = new Principal("ann", List.of());
        LiveStreamSlots.Slot a = slots.tryAcquire(ann);
        LiveStreamSlots.Slot b = slots.tryAcquire(ann);
        a.release();
        a.release();                                                   // a second release must not free b's place
        assertThat(slots.openFor(ann)).isEqualTo(1);
        assertThat(slots.tryAcquire(ann)).isNotNull();
        assertThatThrownBy(() -> slots.tryAcquire(ann)).isInstanceOf(DrishtiException.class);
        b.release();
        assertThat(slots.openFor(ann)).isEqualTo(1);
    }

    @Test
    void concurrentAcquiresNeverOvershootTheUserCap() throws Exception {
        LiveStreamSlots slots = capped(10_000, 64);
        Principal ann = new Principal("ann", List.of());
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> tries = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(64)) {
            for (int t = 0; t < 64; t++) {
                tries.add(pool.submit(() -> {
                    go.await();
                    int got = 0;
                    for (int i = 0; i < 5; i++) {
                        try {
                            if (slots.tryAcquire(ann) != null) {
                                got++;
                            }
                        } catch (DrishtiException e) {
                            // the user's cap
                        }
                    }
                    return got;
                }));
            }
            go.countDown();
        }
        int total = 0;
        for (Future<Integer> f : tries) {
            total += f.get();
        }
        assertThat(total).isEqualTo(64);
        assertThat(slots.openFor(ann)).isEqualTo(64);
        assertThat(slots.open()).isEqualTo(64);
    }
}
