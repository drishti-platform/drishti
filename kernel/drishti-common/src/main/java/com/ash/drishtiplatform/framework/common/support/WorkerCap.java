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

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.Worker;
import com.ash.drishtiplatform.api.engine.WorkerSpec;
import com.ash.drishtiplatform.api.engine.Workers;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The node's ONE cap on Python worker processes ({@code drishti.python-workers-max}), over every pool of the compute service and every
 * hosted engine. The supervisor starts the processes; this decorates the worker seam it gives out: a set reserves its {@code max} from the
 * cap when it starts and gives it back when it closes, a set that does not fit whole is cut down to what is left (its {@code min} with it), and
 * a set with nothing left is refused in words ({@code ENG-7001}, so the engine or pool says why it is off and the others run on). 0 is no cap.
 */
public final class WorkerCap {

    private final int cap;
    private int reserved;

    /**
     * A cap on the node's Python worker processes.
     *
     * @param cap the most worker processes at once on the node, over every set; 0: no cap
     */
    public WorkerCap(int cap) {
        if (cap < 0) {
            throw new IllegalArgumentException("drishti.python-workers-max is 0 (no cap) or more, not " + cap);
        }
        this.cap = cap;
    }

    /** The cap; 0 when there is none. */
    public int cap() {
        return cap;
    }

    /** What the started sets have reserved, in processes. */
    public synchronized int reserved() {
        return reserved;
    }

    /** {@code inner} behind the cap. */
    public Workers wrap(Workers inner) {
        if (cap == 0) {
            return inner;
        }
        return new Workers() {
            @Override
            public Worker start(WorkerSpec spec) throws EngineException {
                int grant = claim(spec);
                WorkerSpec cut = grant == spec.max() ? spec : new WorkerSpec(spec.name(), spec.kind(), spec.entry(), spec.args(), spec.codePath(),
                        Math.min(spec.min(), grant), grant, spec.mode(), spec.isolation(), spec.memoryBytes(), spec.cpuSeconds(), spec.recycleAfter(),
                        spec.idleStop(), spec.startTimeout(), spec.batchShare());
                try {
                    return new Held(inner.start(cut), grant);
                } catch (EngineException | RuntimeException e) {
                    release(grant);
                    throw e;
                }
            }

            @Override
            public Set<String> offers() {
                return inner.offers();
            }
        };
    }

    private synchronized int claim(WorkerSpec spec) throws EngineException {
        int left = cap - reserved;
        if (left <= 0) {
            throw new EngineException("ENG-7001", EngineException.Kind.UNAVAILABLE, "the node's cap of " + cap + " Python worker processes ("
                    + "drishti.python-workers-max) is used by other pools and engines: worker " + spec.name() + " is not started; raise it or stop a pool");
        }
        int grant = Math.min(spec.max(), left);
        reserved += grant;
        return grant;
    }

    private synchronized void release(int n) {
        reserved = Math.max(0, reserved - n);
    }

    /** A set that gives its share back when it closes, once. */
    private final class Held implements Worker {
        private final Worker inner;
        private final int share;
        private final AtomicBoolean open = new AtomicBoolean(true);

        Held(Worker inner, int share) {
            this.inner = inner;
            this.share = share;
        }

        @Override
        public byte[] call(String requestId, String op, byte[] body, com.ash.drishtiplatform.api.engine.RequestClass c, com.ash.drishtiplatform.api.engine.Control control) throws EngineException {
            return inner.call(requestId, op, body, c, control);
        }

        @Override
        public byte[] call(String requestId, String op, byte[] body, com.ash.drishtiplatform.api.engine.RequestClass c, com.ash.drishtiplatform.api.engine.Control control, Progress progress)
                throws EngineException {
            return inner.call(requestId, op, body, c, control, progress);
        }

        @Override
        public byte[] call(String requestId, String op, byte[] body, com.ash.drishtiplatform.api.engine.RequestClass c, com.ash.drishtiplatform.api.engine.Control control, Progress progress,
                HostCalls hostCalls) throws EngineException {
            return inner.call(requestId, op, body, c, control, progress, hostCalls);     // every form forwarded: a default would drop the host calls
        }

        @Override
        public void cancel(String requestId) {
            inner.cancel(requestId);
        }

        @Override
        public void kill(String why) {
            inner.kill(why);
        }

        @Override
        public Status status() {
            return inner.status();
        }

        @Override
        public void close() {
            try {
                inner.close();
            } finally {
                if (open.compareAndSet(true, false)) {
                    release(share);
                }
            }
        }
    }
}
