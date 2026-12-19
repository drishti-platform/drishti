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
package com.ash.drishtiplatform.framework.engine.live;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The caps on open live streams, shared by view, monitor and live-table ({@code /rdp/changes}) streams: the server-wide cap
 * ({@code drishti.live.max-streams}) and the per-user cap ({@code drishti.live.max-streams-per-user}, counted per user, and per
 * {@code embedApp/user} for an embedded principal). A slot is taken atomically before any work, so concurrent requests can never
 * overshoot either cap, and each slot is released exactly once however its stream ends. It is a bean of the engine configuration
 * (a live-table stream and the view streams meet in it).
 */
public class LiveStreamSlots {

    private final AtomicInteger open = new AtomicInteger();
    private final Map<String, AtomicInteger> perUser = new ConcurrentHashMap<>();
    private final int max;
    private final int maxPerUser;

    public LiveStreamSlots(LiveProperties props) {
        this.max = props.maxStreams();
        this.maxPerUser = props.maxStreamsPerUser();
    }

    /** A held slot; {@link #release()} is idempotent. */
    public final class Slot {
        private final AtomicBoolean held = new AtomicBoolean(true);
        private final String owner;

        private Slot(String owner) {
            this.owner = owner;
        }

        public void release() {
            if (held.compareAndSet(true, false)) {
                open.decrementAndGet();
                give(owner);
            }
        }
    }

    /**
     * Takes a slot for the caller, or returns null when the server is at its cap.
     *
     * @throws DrishtiException {@code DRS-9051} (429), in words, when the caller already holds their own cap of streams
     */
    public Slot tryAcquire(Principal who) {
        if (open.incrementAndGet() > max) {
            open.decrementAndGet();
            return null;
        }
        String owner = ownerOf(who);
        int mine = perUser.computeIfAbsent(owner, k -> new AtomicInteger()).incrementAndGet();
        if (mine > maxPerUser) {
            open.decrementAndGet();
            give(owner);
            throw new DrishtiException(ErrorCode.LIVE_STREAM, "you already hold " + maxPerUser
                    + " live streams (drishti.live.max-streams-per-user): close a tab or a pane that follows live data, or ask an administrator to raise it");
        }
        return new Slot(owner);
    }

    private void give(String owner) {
        perUser.computeIfPresent(owner, (k, n) -> n.decrementAndGet() <= 0 ? null : n);
    }

    private static String ownerOf(Principal who) {
        String user = who == null || who.user() == null ? "" : who.user();
        return who == null || who.embedApp() == null || who.embedApp().isBlank() ? user : who.embedApp() + "/" + user;
    }

    public int open() {
        return open.get();
    }

    /** Streams one caller holds now (the same counting the cap uses). */
    public int openFor(Principal who) {
        AtomicInteger n = perUser.get(ownerOf(who));
        return n == null ? 0 : n.get();
    }

    public AtomicInteger counter() {
        return open;
    }
}
