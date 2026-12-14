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
package com.ash.drishtiplatform.framework.compute.functions;

import com.ash.drishtiplatform.framework.compute.sched.Latencies;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What the catalogue counts per function reference, for every source: calls, failures, retries, the 50th and 95th percentile of the last 512
 * answered calls, and the last error with its time. Nothing per person; any number of callers record at once.
 */
public final class FunctionStats {

    /** One function's figures. */
    public record Row(String ref, long calls, long failures, long retries, long p50, long p95, String lastError, Instant lastErrorAt, Instant lastCallAt) {
    }

    private static final class Cell {
        final Latencies latencies = new Latencies(512);
        long calls;
        long failures;
        long retries;
        String lastError;
        Instant lastErrorAt;
        Instant lastCallAt;
    }

    private final ConcurrentHashMap<String, Cell> cells = new ConcurrentHashMap<>();

    /** Records one call. {@code outcome} is the audit's: {@code ok}, {@code ok retried}, {@code refused <code>}, {@code failed <code>}, {@code failed <code> retried}. */
    public void record(String ref, String outcome, long millis, Instant at) {
        Cell c = cells.computeIfAbsent(ref, k -> new Cell());
        boolean refused = outcome.startsWith("refused ");
        if (!refused) {
            c.latencies.add(millis);
        }
        synchronized (c) {
            c.calls++;
            c.lastCallAt = at;
            if (outcome.startsWith("failed")) {
                c.failures++;
                c.lastError = outcome;
                c.lastErrorAt = at;
            }
            if (outcome.endsWith(" retried")) {
                c.retries++;
            }
        }
    }

    /** The figures of {@code ref}; zeros for a function never called. */
    public Row row(String ref) {
        Cell c = cells.get(ref);
        if (c == null) {
            return new Row(ref, 0, 0, 0, 0, 0, null, null, null);
        }
        synchronized (c) {
            return new Row(ref, c.calls, c.failures, c.retries, c.latencies.percentile(50), c.latencies.percentile(95), c.lastError, c.lastErrorAt, c.lastCallAt);
        }
    }

    /** Forgets a function's figures (a pack withdrawn). */
    public void forget(String ref) {
        cells.remove(ref);
    }
}
