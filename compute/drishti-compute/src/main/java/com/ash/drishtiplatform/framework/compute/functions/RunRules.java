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

import com.ash.drishtiplatform.framework.compute.ComputeException;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The run rules of the Python source, per function reference: three failures in a row of the worker kind (a crash, a limit passed, a call
 * out of time) switch that one function off until an administrator clears it or the server restarts; a call answered, even with the
 * function's own error, starts the count again; only a pure function that crashed before it handed out anything is run once more. In memory,
 * per node, nothing per person.
 */
final class RunRules {

    /** How many failures in a row switch a function off. */
    static final int LIMIT = 3;

    private final Map<String, Integer> row = new ConcurrentHashMap<>();
    private final Map<String, String> off = new ConcurrentHashMap<>();

    /** Whether a failure of this kind counts toward the switch-off: the worker's, not the function's own error. */
    boolean counts(ComputeException.Code c) {
        return c == ComputeException.Code.CRASHED || c == ComputeException.Code.LIMIT || c == ComputeException.Code.TIMEOUT;
    }

    /** Records a failed call; the third counted one in a row switches the function off. */
    void failed(String ref, ComputeException.Code c, String words, Instant at) {
        if (!counts(c)) {
            if (c == ComputeException.Code.ENGINE || c == ComputeException.Code.REFUSED || c == ComputeException.Code.INVALID || c == ComputeException.Code.FAILED) {
                row.remove(ref);        // the function's own answer, not a crash: the count starts again (busy, cancelled and off say nothing about the function)
            }
            return;
        }
        int n = row.merge(ref, 1, Integer::sum);
        if (n >= LIMIT) {
            off.put(ref, "switched off after " + LIMIT + " failures in a row (last: " + c.label() + " " + words + ") at " + at
                    + "; an administrator switches it on again (Admin → Compute → Functions)");
            row.remove(ref);
        }
    }

    /** A call was answered (success or the function's own error): the count starts again. */
    void answered(String ref) {
        row.remove(ref);
    }

    /** Why the function is switched off, empty when it is not. */
    Optional<String> off(String ref) {
        return Optional.ofNullable(off.get(ref));
    }

    /** Switches the function on again; true when it was switched off. */
    boolean clear(String ref) {
        row.remove(ref);
        return off.remove(ref) != null;
    }

    /** Whether a failed call is run once more: a pure function, after a crash, before it handed anything out. */
    boolean retry(boolean pure, ComputeException.Code c, boolean handedOut) {
        return pure && c == ComputeException.Code.CRASHED && !handedOut;
    }
}
