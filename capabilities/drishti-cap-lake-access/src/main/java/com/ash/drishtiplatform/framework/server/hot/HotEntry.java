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
package com.ash.drishtiplatform.framework.server.hot;

import com.ash.drishtiplatform.api.hot.HotMapping;
import com.ash.drishtiplatform.api.hot.HotStamp;
import com.ash.drishtiplatform.api.hot.HotView;
import com.ash.drishtiplatform.api.hot.Tier;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

/** One hot file of one (target, date) and its life cycle (BUILDING > MAPPED <> RESIDENT > CLOSING > ON_DISK > DELETED; PINNED is a flag). */
final class HotEntry {

    enum State { BUILDING, MAPPED, RESIDENT, CLOSING, ON_DISK, DELETED }

    final String module;
    final String target;
    final LocalDate date;
    final String variant;
    final Path file;
    final String digest;
    final long bytes;
    final java.util.Map<String, String> dayStamps;
    final HotView view;
    final List<HotMapping> mappings;
    volatile State state = State.MAPPED;
    volatile boolean pinned;
    volatile boolean deletePending;
    /** False for a file whose inputs moved while it was built: its digest may not name exactly what it holds, so it goes with its entry. */
    volatile boolean keepFile = true;
    /** Why a date that should be RESIDENT is MAPPED (a refused lock, the budget); null when it is as it should be. It goes with the entry. */
    volatile String notResident;
    volatile HotStamp stamp;
    volatile long lastUsedMillis;
    private int leases;

    HotEntry(String module, String target, LocalDate date, String variant, Path file, String digest, long bytes, HotView view, List<HotMapping> mappings,
            HotStamp stamp, java.util.Map<String, String> dayStamps) {
        this.module = module;
        this.target = target;
        this.date = date;
        this.variant = variant;
        this.file = file;
        this.digest = digest;
        this.bytes = bytes;
        this.view = view;
        this.mappings = mappings;
        this.stamp = stamp;
        this.dayStamps = dayStamps;
    }

    HotMemoryService.Key key() {
        return new HotMemoryService.Key(date, variant);
    }

    Tier tier() {
        return state == State.RESIDENT ? Tier.RESIDENT : state == State.MAPPED || state == State.CLOSING ? Tier.MAPPED : Tier.COLD;
    }

    /** MAPPED <-> RESIDENT: the same file, the same mapping, no bytes move. False when the entry is closing or gone. */
    synchronized boolean setTier(Tier t) {
        if (state != State.MAPPED && state != State.RESIDENT) {
            return false;
        }
        state = t == Tier.RESIDENT ? State.RESIDENT : State.MAPPED;
        return true;
    }

    /** Takes a lease; false when the entry is closing or gone (the caller asks the current entry again). */
    synchronized boolean acquire() {
        if (state != State.MAPPED && state != State.RESIDENT) {
            return false;
        }
        leases++;
        return true;
    }

    /** Gives a lease back; true when this was the last one of a closing entry (the caller unmaps it). */
    synchronized boolean release() {
        leases--;
        return leases == 0 && state == State.CLOSING;
    }

    synchronized int leases() {
        return leases;
    }

    /** Leaves the window: true when nobody holds it (the caller unmaps it now), else it closes on the last release. */
    synchronized boolean retire() {
        if (state == State.MAPPED || state == State.RESIDENT) {
            state = State.CLOSING;
        }
        return leases == 0 && state == State.CLOSING;
    }

    /** Unmaps (idempotent). Only when no lease is held. */
    synchronized void unmap() {
        if (state == State.ON_DISK || state == State.DELETED) {
            return;
        }
        try {
            // the mappings go only once the view reports no reader inside (a view may defer its unmap to the last reader leaving)
            view.closeThen(() -> mappings.forEach(m -> m.release().run()));
        } finally {
            state = State.ON_DISK;
        }
    }
}
