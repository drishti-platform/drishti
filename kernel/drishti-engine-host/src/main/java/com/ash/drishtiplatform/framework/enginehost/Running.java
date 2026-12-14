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

package com.ash.drishtiplatform.framework.enginehost;

import com.ash.drishtiplatform.api.engine.host.Admission;
import com.ash.drishtiplatform.api.engine.host.HostControl;
import com.ash.drishtiplatform.api.engine.host.Sessions;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The three things one attempt of an ask holds, released together (R1): the place in {@link CallsInFlight}, the admission permit and
 * the session lease. {@code NEW -> HANDED -> RELEASED} or {@code NEW -> RELEASED}, each one compare-and-set: the call's end releases a
 * handed one (never the caller), the caller's {@code finally} releases one that never reached the engine.
 */
final class Running {
    private enum State { NEW, HANDED, RELEASED }

    private final AtomicReference<State> state = new AtomicReference<>(State.NEW);
    private final CallsInFlight held;
    private final HostControl control;
    private final Admission.Permit permit;
final Sessions.Lease lease;

    private final AtomicLong closed;

    Running(CallsInFlight held, HostControl control, Admission.Permit permit, Sessions.Lease lease, AtomicLong closed) {
        this.closed = closed;
        this.held = held;
        this.control = control;
        this.permit = permit;
        this.lease = lease;
    }

    void hand() {
        state.compareAndSet(State.NEW, State.HANDED);
    }

    void release() {
        if (state.compareAndSet(State.HANDED, State.RELEASED)) {
            free();
        }
    }

    void releaseUnlessHanded() {
        if (state.compareAndSet(State.NEW, State.RELEASED)) {
            free();
        }
    }

    private void free() {
        try {
            lease.close();
            closed.incrementAndGet();
        } finally {
            try {
                permit.close();
            } finally {
                held.exit(control);
            }
        }
    }
}
