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
package com.ash.drishtiplatform.framework.server.modules;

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
        assertThat(CompletableFuture.supplyAsync(() -> t.enter("m")).get(10, TimeUnit.SECONDS)).as("closed: a new request is refused and not counted")
                .isFalse();
        assertThat(t.enter("m")).as("the change that closed the gate still passes (its own calls into the module)").isTrue();
        t.exit("m");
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

    /**
     * Review D1: the kernel's calls into a module (the guard's proxies and run) are counted, so a remove waits for them, and a closed gate
     * refuses a new one in words ({@code 404 DRS-1025}); a request whose answer goes on after its first dispatch stays counted until the
     * answer completes, and a stream is closed with the module removed event (spec R4).
     */
    @Test
    void kernelCallsAndOpenAnswersAreCountedAndAStreamEndsWithTheRemovedEvent() throws Exception {
        ModuleTraffic t = new ModuleTraffic();
        com.ash.drishtiplatform.framework.server.modules.host.ModuleCallGuard guard = new com.ash.drishtiplatform.framework.server.modules.host.ModuleCallGuard(
                com.ash.drishtiplatform.framework.server.modules.host.ModuleCallGuard.Settings.defaults()).count(t);
        try {
            CountDownLatch inside = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            CompletableFuture<String> call = CompletableFuture.supplyAsync(() -> guard.run("m", com.ash.drishtiplatform.framework.module.runtime.Contributions.Surface.FUNCTION,
                    "a function word", () -> {
                        inside.countDown();
                        try {
                            release.await(10, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        return "done";
                    }));
            assertThat(inside.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(t.inside("m")).as("the kernel's call into the module is counted").isEqualTo(1);
            t.close("m");
            assertThat(t.drain("m", Duration.ofMillis(50))).as("the drain waits for it").isFalse();
            Throwable refused = CompletableFuture.supplyAsync(() -> org.assertj.core.api.Assertions.catchThrowable(() -> guard.run("m",
                    com.ash.drishtiplatform.framework.module.runtime.Contributions.Surface.FUNCTION, "another", () -> "x"))).get(10, TimeUnit.SECONDS);
            assertThat(refused).isInstanceOf(com.ash.drishtiplatform.framework.server.modules.host.ModuleCallGuard.Refused.class).hasMessageContaining("being removed");
            assertThat(((com.ash.drishtiplatform.framework.server.modules.host.ModuleCallGuard.Refused) refused).fault().code()).isEqualTo("DRS-1025");
            release.countDown();
            assertThat(call.get(10, TimeUnit.SECONDS)).isEqualTo("done");
            assertThat(t.drain("m", Duration.ofSeconds(10))).isTrue();
            t.open("m");

            // an answer that goes on after its first dispatch: counted until it completes; a stream ends with the removed event
            org.springframework.mock.web.MockHttpServletRequest req = new org.springframework.mock.web.MockHttpServletRequest("GET", "/api/v1/m/live");
            req.setAsyncSupported(true);
            org.springframework.mock.web.MockHttpServletResponse res = new org.springframework.mock.web.MockHttpServletResponse();
            res.setContentType("text/event-stream");
            jakarta.servlet.AsyncContext ctx = req.startAsync(req, res);
            assertThat(t.enter("m")).isTrue();
            t.holdUntilComplete("m", ctx);
            assertThat(t.inside("m")).as("the open answer is still inside").isEqualTo(1);
            t.close("m");
            assertThat(t.closeStreams("m", "the module 'm' is being removed from this server")).isEqualTo(1);
            assertThat(res.getContentAsString()).contains("event: " + ModuleTraffic.REMOVED_EVENT, "\"module\":\"m\"", "being removed");
            assertThat(t.drain("m", Duration.ofSeconds(5))).as("completed by the close: nothing left inside").isTrue();
            assertThat(t.answers("m")).isZero();
        } finally {
            guard.close();
        }
    }
}
