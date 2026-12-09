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
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * The bytes each ask thread of one engine has allocated since its call began (MK-3): the request ceiling of MH 4.3 rule 2
 * ({@code drishti.engine-lib.request-alloc-mb}) and level 4 of the memory governor ("the request that has allocated most"). It has no
 * thread: the host's watch scheduler calls {@link #over}; a task is entered in the ask thread's own {@code try} and removed in its
 * {@code finally}, so an idle thread is referred to by nothing here. A task is cancelled through its control, once.
 */
final class AllocWatch {

    /** One running call: its control, the thread's allocation counter at its start, and the words it was cancelled with (null: not). */
    static final class Task {
        private final HostControl control;
        private final LongSupplier counter;
        private final long start;
        private volatile String cancelledWith;

        private Task(HostControl control, LongSupplier counter) {
            this.control = control;
            this.counter = counter;
            this.start = counter.getAsLong();
        }

        /** Bytes this call allocated so far. */
        long allocated() {
            return Math.max(0, counter.getAsLong() - start);
        }
    }

    private final Map<HostControl, Task> tasks = new ConcurrentHashMap<>();

    /** The allocation counter of the calling thread (0 where the JVM cannot measure it). */
    static LongSupplier ofThisThread() {
        if (ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean m && m.isThreadAllocatedMemorySupported()) {
            long id = Thread.currentThread().threadId();
            return () -> m.getThreadAllocatedBytes(id);
        }
        return () -> 0;
    }

    /** The call of {@code control} begins on this thread. */
    void begin(HostControl control) {
        begin(control, ofThisThread());
    }

    /** As {@link #begin(HostControl)} over a counter the caller gives (a test's). */
    void begin(HostControl control, LongSupplier counter) {
        tasks.put(control, new Task(control, counter));
    }

    /** The call ended: forgotten; answers the words it was cancelled with, or null. */
    String end(HostControl control) {
        Task t = tasks.remove(control);
        return t == null ? null : t.cancelledWith;
    }

    /** Calls watched now. */
    int running() {
        return tasks.size();
    }

    /** The bytes allocated by the call of the largest counter, 0 when none runs. */
    long heaviestBytes() {
        long most = 0;
        for (Task t : tasks.values()) {
            most = Math.max(most, t.allocated());
        }
        return most;
    }

    /** Cancels (once) every call that allocated more than {@code limitMb}; answers how many were cancelled now. */
    int over(long limitMb) {
        if (limitMb <= 0) {
            return 0;
        }
        int n = 0;
        for (Task t : new ArrayList<>(tasks.values())) {
            long mb = t.allocated() >> 20;
            if (mb > limitMb && cancel(t, "the request allocated " + mb + " MB, over request-alloc-mb " + limitMb)) {
                n++;
            }
        }
        return n;
    }

    /** Level 4: cancels the call that allocated most; answers its words ("N MB"), or null when none runs. */
    String cancelHeaviest() {
        Task most = null;
        for (Task t : tasks.values()) {
            if (t.cancelledWith == null && (most == null || t.allocated() > most.allocated())) {
                most = t;
            }
        }
        if (most == null) {
            return null;
        }
        long mb = most.allocated() >> 20;
        return cancel(most, "the request allocated " + mb + " MB while memory was short (memory governor, level 4)") ? mb + " MB" : null;
    }

    private static boolean cancel(Task t, String words) {
        synchronized (t) {
            if (t.cancelledWith != null) {
                return false;
            }
            t.cancelledWith = words;
        }
        t.control.cancel();
        return true;
    }
}
