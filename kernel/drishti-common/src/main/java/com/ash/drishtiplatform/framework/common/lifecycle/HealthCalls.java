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

import com.ash.drishtiplatform.api.engine.Health;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

/**
 * The one guard of every part's own health check (docs/architecture/LIFECYCLE.md section 7; the engine specification 7.4 rule 2): a
 * connector's, a module's. The board hands it the check ({@code plugin::health}); nothing else calls a part's {@code health()}.
 * <ul>
 *   <li>a check that throws (an exception or an error) is {@code DEGRADED} "health check failed: ..." with its words;</li>
 *   <li>a check that does not answer within the bound keeps the part's last verdict (its {@code checkedAt} shows how old it is); still
 *       unanswered at the next call, the part is {@code DEGRADED} "health check late" (two late answers in a row, so a loaded machine does
 *       not make a slow check flicker); a part with no verdict yet is late at once;</li>
 *   <li>one call in flight per part: a check that hangs is never asked again until it answers, and it holds no other part.</li>
 * </ul>
 * The same rule as the engine host's board ({@code com.ash.drishtiplatform.api.engine.host.HealthBoard}). A failing or late check never stops a start: the
 * start never asks one.
 */
public final class HealthCalls {

    /** The bound of one check (the engine specification's, 7.4 rule 2). */
    public static final Duration BOUND = Duration.ofMillis(50);

    /** The first words of the reason a late check gives. */
    public static final String LATE = "health check late";

    /** The first words of the reason a check that throws gives. */
    public static final String FAILED = "health check failed";

    /** The checks' threads: daemon, made as needed (one per hanging check at most), idle ones end after a minute. */
    private static final Executor CHECKS = Executors.newCachedThreadPool(Thread.ofPlatform().daemon(true).name("part-health-", 0).factory());

    /** A call in flight: its answer (recorded as the part's verdict when it comes) and when it was asked. */
    private record Call(CompletableFuture<Health> answer, long since) {
    }

    private final Duration bound;
    private final Executor checks;
    private final Map<String, Health> last = new ConcurrentHashMap<>();
    private final Map<String, Call> inFlight = new ConcurrentHashMap<>();

    /** The guard with the specification's bound. */
    public HealthCalls() {
        this(BOUND);
    }

    /** The guard with another bound (a probe that may take longer, a test). */
    public HealthCalls(Duration bound) {
        this(bound, CHECKS);
    }

    /** The guard whose checks run on {@code checks}: give each call a thread of its own, or one hanging check holds the others. */
    public HealthCalls(Duration bound, Executor checks) {
        this.bound = bound;
        this.checks = checks;
    }

    /**
     * {@code part}'s verdict ({@code connector:trades}, {@code module:sample}) from {@code check}, within the bound: the answer, or the
     * last verdict once, or DEGRADED late; DEGRADED failed when the check throws. Never throws, never waits longer than the bound.
     */
    public Health bounded(String part, Supplier<Health> check) {
        long start = System.nanoTime();
        Call busy = inFlight.get(part);
        if (busy != null && !busy.answer().isDone()) {
            Health late = late(start - busy.since());                  // the last call has not answered: late twice in a row
            last.put(part, late);
            return late;
        }
        CompletableFuture<Health> asked = CompletableFuture.supplyAsync(() -> safely(check), checks);
        Call call = new Call(asked.thenApply(h -> {
            last.put(part, h);                                         // an answer, in time or late, is the part's verdict
            return h;
        }), start);
        inFlight.put(part, call);
        try {
            Health h = call.answer().get(bound.toNanos(), TimeUnit.NANOSECONDS);
            inFlight.remove(part, call);
            return h;
        } catch (TimeoutException e) {
            Health was = last.get(part);
            if (was != null) {
                return was;                                            // late once: the last verdict, as old as its checkedAt says
            }
            Health late = late(System.nanoTime() - start);
            last.putIfAbsent(part, late);
            return late;
        } catch (ExecutionException e) {
            inFlight.remove(part, call);
            return failed(e.getCause() == null ? e : e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return last.getOrDefault(part, late(System.nanoTime() - start));
        }
    }

    /** The answer of {@code part}'s call in flight once it comes (its last verdict when none is in flight): a test waits on it, never on a clock. */
    public CompletableFuture<Health> pending(String part) {
        Call c = inFlight.get(part);
        if (c != null) {
            return c.answer();
        }
        Health h = last.get(part);
        return CompletableFuture.completedFuture(h == null ? Health.up(Instant.now()) : h);
    }

    /** Forgets a part (shut down, removed): its verdict and any call in flight. */
    public void forget(String part) {
        last.remove(part);
        inFlight.remove(part);
    }

    private static Health safely(Supplier<Health> check) {
        try {
            Health h = check.get();
            return h == null ? Health.up(Instant.now()) : h;
        } catch (RuntimeException | StackOverflowError | LinkageError | AssertionError e) {
            return failed(e);
        }
    }

    private static Health failed(Throwable e) {
        String words = e.getMessage() == null || e.getMessage().isBlank() ? e.getClass().getSimpleName() : e.getMessage();
        return Health.degraded(Instant.now(), FAILED + ": " + words);
    }

    private Health late(long nanos) {
        return Health.degraded(Instant.now(), LATE + ": no answer for " + TimeUnit.NANOSECONDS.toMillis(nanos) + " ms (bound " + bound.toMillis() + " ms)");
    }
}
