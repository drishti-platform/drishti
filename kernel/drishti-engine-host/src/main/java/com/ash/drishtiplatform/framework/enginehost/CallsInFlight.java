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

import com.ash.drishtiplatform.api.engine.host.HostControl;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * The calls of one engine instance (one generation: from its init to its switch-off) that hold its sessions, and through them what the
 * host maps for the engine (kept images). Review D1, owner Q1: a switch-off (and a quarantine, and the end of the server) never unmaps a
 * mapping a live call holds.
 *
 * <ol>
 *   <li>{@link #enter} / {@link #exit} around every ask that leases a session; {@link #enter} refuses once the generation is stopping.</li>
 *   <li>{@link #stop}: no new ask, then a bounded wait for the calls in flight (and the sessions still opening), then a cancel through each
 *       call's control, then the bounded wait again.</li>
 *   <li>{@link #releaseWhenIdle}: the generation's release (its sessions closed, its images unmapped, its threads ended) runs at once when
 *       nothing holds it; otherwise the generation is <b>pinned</b> and the release runs when the last holder ends (a waiter on a virtual
 *       thread of its own), or never before the node exits. {@link #notes} and {@link #pinnedBytes} say so for Admin and the health.</li>
 * </ol>
 */
final class CallsInFlight {

    /** How often a pinned generation looks again at holders the host is not told about (a session still opening). */
    private static final long LOOK_NANOS = TimeUnit.MILLISECONDS.toNanos(100);

    private final List<HostControl> calls = new ArrayList<>();
    private boolean stopping;
    private Instant stoppedAt;
    private boolean pinned;
    private LongSupplier pinnedBytes = () -> 0;
    private BooleanSupplier opening = () -> false;

    /** A call begins; false (refused) once the generation is stopping. */
    synchronized boolean enter(HostControl control) {
        if (stopping) {
            return false;
        }
        calls.add(control);
        return true;
    }

    /** A call ends (in a {@code finally}); the last one ending lets a pinned generation be released. */
    synchronized void exit(HostControl control) {
        for (int i = 0; i < calls.size(); i++) {
            if (calls.get(i) == control) {
                calls.remove(i);
                break;
            }
        }
        notifyAll();
    }

    /** Calls in flight now. */
    synchronized int held() {
        return calls.size();
    }

    /** True once {@link #stop} began: asks are refused. */
    synchronized boolean stopping() {
        return stopping;
    }

    /**
     * Stops the generation: no new ask from here; waits at most {@code grace} for the calls in flight and the opens in progress
     * ({@code opening}), cancels the calls still running through their controls, waits {@code grace} again. True when nothing holds the
     * generation any more (it may be released at once), false when something still does (it will be pinned).
     */
    boolean stop(Duration grace, BooleanSupplier opening) {
        List<HostControl> running;
        synchronized (this) {
            if (!stopping) {
                stopping = true;
                stoppedAt = Instant.now();
            }
            if (awaitIdle(grace, opening)) {
                return true;
            }
            running = List.copyOf(calls);
        }
        running.forEach(HostControl::cancel);                          // outside the lock: a control is the caller's
        synchronized (this) {
            return awaitIdle(grace, opening);
        }
    }

    /** Waits, holding the monitor (released while waiting), at most {@code bound} until idle; true when idle. */
    private boolean awaitIdle(Duration bound, BooleanSupplier opening) {
        long end = System.nanoTime() + Math.max(0, bound == null ? 0 : bound.toNanos());
        while (!idle(opening)) {
            long left = end - System.nanoTime();
            if (left <= 0) {
                return false;
            }
            try {
                TimeUnit.NANOSECONDS.timedWait(this, Math.min(left, LOOK_NANOS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return idle(opening);
            }
        }
        return true;
    }

    private boolean idle(BooleanSupplier opening) {
        return calls.isEmpty() && !opening.getAsBoolean();
    }

    /**
     * Runs {@code release} now when nothing holds the generation (true); otherwise pins it (false): {@code bytes} says how much stays mapped
     * for the holders, and {@code release} runs once the last call has ended and no session is opening, on a virtual thread of its own.
     */
    boolean releaseWhenIdle(Runnable release, LongSupplier bytes, BooleanSupplier opening) {
        synchronized (this) {
            stopping = true;
            if (stoppedAt == null) {
                stoppedAt = Instant.now();
            }
            if (idle(opening)) {
                pinned = false;
            } else {
                pinned = true;
                pinnedBytes = bytes == null ? () -> 0 : bytes;
                this.opening = opening;
            }
        }
        if (!pinned()) {
            release.run();
            return true;
        }
        Thread.ofVirtual().name("drishti-engine-pinned").start(() -> {
            synchronized (this) {
                while (!idle(opening)) {
                    try {
                        TimeUnit.NANOSECONDS.timedWait(this, LOOK_NANOS);
                    } catch (InterruptedException e) {
                        return;                                         // the node is ending: the mapping goes with the process
                    }
                }
                pinned = false;                                         // nothing holds it any more: released now
                pinnedBytes = () -> 0;
            }
            release.run();
        });
        return false;
    }

    /** True while the generation is switched off but held by a call (or an open) still running. */
    synchronized boolean pinned() {
        return pinned;
    }

    /** Bytes the host keeps mapped for the calls of a pinned generation (zero when not pinned). */
    synchronized long pinnedBytes() {
        return pinned ? Math.max(0, pinnedBytes.getAsLong()) : 0;
    }

    /** The health and Admin lines of this generation: switching off with calls in flight, or pinned; none otherwise. */
    synchronized List<String> notes() {
        if (!stopping || !pinned && calls.isEmpty()) {
            return List.of();
        }
        int n = calls.size();
        String held = n + " call" + (n == 1 ? "" : "s") + " in flight" + (opening.getAsBoolean() ? " and a session still opening" : "");
        if (!pinned) {
            return List.of("switching off since " + stoppedAt + ": " + held);
        }
        long b = pinnedBytes();
        return List.of("switched off at " + stoppedAt + " with " + held + ": " + mb(b) + " mapped for " + (n == 1 ? "it" : "them")
                + " stays pinned until " + (n == 1 ? "it ends" : "they end") + " or the node restarts");
    }

    private static String mb(long bytes) {
        return bytes < (1 << 20) ? bytes + " bytes" : String.format(java.util.Locale.ROOT, "%.1f MB", bytes / (double) (1 << 20));
    }
}
