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
package com.ash.drishti.server.modules;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The in-flight rule of a remove (i9f MM06): a closed gate refuses new requests; the drain waits for the requests already inside, and says
 * false when one outlasts the grace; reopening lets requests in again. Plain: no server.
 */
@Tag("kernel")
class ModuleTrafficTest {

    @Test
    void aClosedGateRefusesNewRequestsAndTheDrainWaitsForThoseInside() throws Exception {
        ModuleTraffic t = new ModuleTraffic();
        assertThat(t.enter("m")).isTrue();
        assertThat(t.inside("m")).isEqualTo(1);
        t.close("m");
        assertThat(t.enter("m")).as("closed: a new request is refused and not counted").isFalse();
        assertThat(t.inside("m")).isEqualTo(1);
        assertThat(t.drain("m", Duration.ofMillis(50))).as("one still inside past the grace").isFalse();
        CountDownLatch draining = new CountDownLatch(1);
        CompletableFuture<Boolean> drained = CompletableFuture.supplyAsync(() -> {
            draining.countDown();
            try {
                return t.drain("m", Duration.ofSeconds(10));
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        });
        draining.await();
        Thread.sleep(50);
        t.exit("m");
        assertThat(drained.get(10, TimeUnit.SECONDS)).as("drained when the last request left").isTrue();
        t.open("m");
        assertThat(t.enter("m")).isTrue();
        t.exit("m");
        assertThat(t.inside("m")).isZero();
    }
}
