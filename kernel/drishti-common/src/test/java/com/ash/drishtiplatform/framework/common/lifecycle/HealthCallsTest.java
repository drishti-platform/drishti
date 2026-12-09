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
package com.ash.drishtiplatform.framework.common.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.Health;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * H-T3: the one guard every part's {@code health()} goes through (LIFECYCLE.md section 7). A check that throws is DEGRADED "health check
 * failed" with its words; a check that does not answer keeps the last verdict once (with its time, so its age shows) and is DEGRADED "health
 * check late" the second time in a row; one call in flight per part. Hanging checks wait on a latch: nothing here depends on how fast the
 * machine is (a check that answers is given a bound of seconds; a check that hangs never answers until the test lets it).
 */
@Tag("kernel")
class HealthCallsTest {

    private static final Duration ROOMY = Duration.ofSeconds(30);
    private static final Duration SHORT = Duration.ofMillis(20);

    @Test
    void aCheckThatAnswersIsTheVerdict() {
        HealthCalls calls = new HealthCalls(ROOMY);
        Health up = Health.up(Instant.now());
        assertThat(calls.bounded("connector:a", () -> up)).isEqualTo(up);
        Health degraded = Health.degraded(Instant.now(), "tables: cannot read t1");
        assertThat(calls.bounded("connector:a", () -> degraded)).isEqualTo(degraded);
        assertThat(calls.bounded("connector:b", () -> null).state()).as("no verdict is UP").isEqualTo(Health.State.UP);
    }

    @Test
    void aCheckThatThrowsIsDegradedWithItsWords() {
        HealthCalls calls = new HealthCalls(ROOMY);
        Health h = calls.bounded("module:sick", () -> {
            throw new IllegalStateException("the cache file is gone");
        });
        assertThat(h.state()).isEqualTo(Health.State.DEGRADED);
        assertThat(h.reasons()).singleElement().asString().startsWith(HealthCalls.FAILED).contains("the cache file is gone");
        Health err = calls.bounded("module:worse", () -> {
            throw new StackOverflowError();
        });
        assertThat(err.state()).as("an error in a check is the check's, never the server's").isEqualTo(Health.State.DEGRADED);
        assertThat(err.reasons().get(0)).startsWith(HealthCalls.FAILED);
    }

    @Test
    void aLateCheckKeepsTheLastVerdictOnceThenIsLateAndOneCallIsInFlight() throws Exception {
        HealthCalls calls = new HealthCalls(SHORT);
        Health good = Health.up(Instant.parse("2026-11-30T10:00:00Z"));
        calls.bounded("engine:slow", () -> good);
        assertThat(calls.pending("engine:slow").get(1, TimeUnit.MINUTES)).as("the last verdict is recorded, in time or not").isEqualTo(good);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger asked = new AtomicInteger();
        java.util.function.Supplier<Health> hanging = () -> {
            asked.incrementAndGet();
            try {
                release.await(1, TimeUnit.MINUTES);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return Health.degraded(Instant.now(), "cache: thrashing");
        };
        Health first = calls.bounded("engine:slow", hanging);
        assertThat(first).as("late once: the last verdict, with the time it was formed").isEqualTo(good);
        Health second = calls.bounded("engine:slow", hanging);
        assertThat(second.state()).isEqualTo(Health.State.DEGRADED);
        assertThat(second.reasons()).singleElement().asString().startsWith(HealthCalls.LATE);
        assertThat(calls.bounded("engine:slow", hanging).reasons().get(0)).startsWith(HealthCalls.LATE);
        assertThat(asked.get()).as("one call in flight per part: the hanging call is never asked again").isEqualTo(1);
        release.countDown();
        Health answered = calls.pending("engine:slow").get(1, TimeUnit.MINUTES);
        assertThat(answered.reasons()).containsExactly("cache: thrashing");
        calls.bounded("engine:slow", () -> good);
        assertThat(calls.pending("engine:slow").get(1, TimeUnit.MINUTES)).as("answered again: the new verdict, the late run over").isEqualTo(good);
    }

    @Test
    void aPartWithNoVerdictYetIsLateAtOnceAndOtherPartsAreNotHeld() throws Exception {
        HealthCalls calls = new HealthCalls(SHORT);
        CountDownLatch release = new CountDownLatch(1);
        Health h = calls.bounded("connector:hangs", () -> {
            try {
                release.await(1, TimeUnit.MINUTES);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return Health.up(Instant.now());
        });
        assertThat(h.state()).isEqualTo(Health.State.DEGRADED);
        assertThat(h.reasons().get(0)).startsWith(HealthCalls.LATE);
        AtomicInteger fine = new AtomicInteger();
        calls.bounded("connector:fine", () -> Health.up(Instant.ofEpochSecond(fine.incrementAndGet())));
        assertThat(calls.pending("connector:fine").get(1, TimeUnit.MINUTES).state()).as("parts apart: one hanging check holds no other")
                .isEqualTo(Health.State.UP);
        release.countDown();
        assertThat(calls.pending("connector:hangs").get(1, TimeUnit.MINUTES).state()).isEqualTo(Health.State.UP);
    }
}
