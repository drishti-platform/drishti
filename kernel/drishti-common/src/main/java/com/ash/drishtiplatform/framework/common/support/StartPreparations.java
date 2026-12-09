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

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The start's heavy preparations taken in turn (i9a heap review A7): each hosted engine's {@code on: start} preparation runs alone, one
 * engine after the other, so two engines never read the same lake tables onto the heap at once; the start's other warm-up work (derived
 * pages' first computation, the Homes' snapshot) waits while any is queued or running ({@link #busy}). One per JVM: the engines of one
 * server share the heap.
 */
public final class StartPreparations {

    private static final ReentrantLock TURN = new ReentrantLock(true);   // fair: the engines prepare in the order they started
    private static final AtomicInteger PENDING = new AtomicInteger();

    private StartPreparations() {
    }

    /** A preparation queued at start: {@link #run} it once (on any thread); until it ends {@link #busy} is true. */
    public static final class Ticket {
        private final java.util.concurrent.atomic.AtomicBoolean used = new java.util.concurrent.atomic.AtomicBoolean();

        private Ticket() {
        }

        /** Runs {@code work} when no other preparation at start runs, then ends this ticket (also when {@code work} throws). */
        public void run(Runnable work) {
            if (!used.compareAndSet(false, true)) {
                throw new IllegalStateException("a start preparation's ticket runs once");
            }
            try {
                TURN.lock();
                try {
                    work.run();
                } finally {
                    TURN.unlock();
                }
            } finally {
                PENDING.decrementAndGet();
            }
        }
    }

    /** Queues a preparation at start: {@link #busy} is true from now until the ticket has run. */
    public static Ticket enqueue() {
        PENDING.incrementAndGet();
        return new Ticket();
    }

    /** True while a preparation at start is queued or running. */
    public static boolean busy() {
        return PENDING.get() > 0;
    }
}
