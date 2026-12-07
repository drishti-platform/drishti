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

import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The requests inside each module's API on this node, and the gate a remove closes (i9f MM06, KERNEL_AND_MODULES.md 4.9; module model 2.3
 * R3 and R4). The gate filter counts a request in when it enters a module's API and out when it leaves; a remove closes the module's gate
 * (a new request answers {@code 404 DRS-1025}, "being removed"), then {@link #drain waits} for the requests already inside, bounded. The
 * rule for in-flight work: a request already inside runs to its end within the grace; when one is still inside at the bound, the remove is
 * refused in words, the gate opens again and nothing was removed. Nothing is cut off half way and nothing partial is published.
 *
 * <p>Zero cost when nothing is removed: one map lookup and one counter per module request; no thread.
 */
public final class ModuleTraffic {

    private final Map<String, AtomicInteger> inside = new ConcurrentHashMap<>();
    private final Set<String> closed = ConcurrentHashMap.newKeySet();

    /** Counts a request into the module's API: false (not counted) when its gate is closed. */
    public boolean enter(String module) {
        AtomicInteger n = inside.computeIfAbsent(module, k -> new AtomicInteger());
        n.incrementAndGet();
        if (closed.contains(module)) {                                  // closed after the count: the drain must not wait for this one
            exit(module);
            return false;
        }
        return true;
    }

    /** Counts a request out. */
    public void exit(String module) {
        AtomicInteger n = inside.get(module);
        if (n != null && n.decrementAndGet() == 0) {
            synchronized (n) {
                n.notifyAll();
            }
        }
    }

    /** The requests inside the module's API now. */
    public int inside(String module) {
        AtomicInteger n = inside.get(module);
        return n == null ? 0 : Math.max(0, n.get());
    }

    /** Whether the module's gate is closed (a remove is under way). */
    public boolean closed(String module) {
        return closed.contains(module);
    }

    /** Closes the module's gate: new requests are refused from now on. */
    public void close(String module) {
        closed.add(module);
    }

    /** Opens the module's gate again (a refused remove) or forgets it (the module is gone). */
    public void open(String module) {
        closed.remove(module);
    }

    /**
     * Waits until no request is inside the module's API, at most {@code grace}: true when it drained. The gate must be closed first, so the
     * count only falls.
     */
    public boolean drain(String module, Duration grace) throws InterruptedException {
        AtomicInteger n = inside.computeIfAbsent(module, k -> new AtomicInteger());
        long end = System.nanoTime() + grace.toNanos();
        synchronized (n) {
            while (n.get() > 0) {
                long left = end - System.nanoTime();
                if (left <= 0) {
                    return false;
                }
                n.wait(Math.max(1, left / 1_000_000));
            }
        }
        return true;
    }
}
