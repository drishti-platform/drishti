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
package com.ash.drishtiplatform.framework.common;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What one application context owns in the process: the registrations it made in static holders (each install gives back its own undo,
 * {@link #hold}) and the background threads it started ({@link #start}). Closing the context closes the scope: the threads are
 * interrupted and the undos run in reverse, so a closed context is collectable (nothing static or running reaches it).
 */
public final class Scope implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(Scope.class);

    private final Deque<Runnable> undos = new ArrayDeque<>();
    private final List<Thread> threads = new ArrayList<>();
    private boolean closed;

    /** Takes {@code undo} on at close (at once when the scope is already closed). */
    public synchronized void hold(Runnable undo) {
        if (undo == null) {
            return;
        }
        if (closed) {
            run(undo);
            return;
        }
        undos.push(undo);
    }

    /** Starts a virtual thread that close interrupts. */
    public synchronized Thread start(String name, Runnable work) {
        Thread t = Thread.ofVirtual().name(name).unstarted(work);
        if (closed) {
            return t;                                                  // a closed scope starts nothing
        }
        threads.removeIf(x -> x.getState() == Thread.State.TERMINATED);
        threads.add(t);
        t.start();
        return t;
    }

    @Override
    public void close() {
        List<Thread> ts;
        List<Runnable> us;
        synchronized (this) {
            if (closed) {
                return;
            }
            closed = true;
            ts = new ArrayList<>(threads);
            threads.clear();
            us = new ArrayList<>(undos);                                // a stack: the last hold first
            undos.clear();
        }
        ts.forEach(Thread::interrupt);
        us.forEach(Scope::run);
    }

    private static void run(Runnable undo) {
        try {
            undo.run();
        } catch (RuntimeException e) {
            LOG.warn("scope: an undo failed at close: {}", e.toString());
        }
    }
}
