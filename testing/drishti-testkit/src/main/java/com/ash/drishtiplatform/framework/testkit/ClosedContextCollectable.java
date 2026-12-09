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
package com.ash.drishtiplatform.framework.testkit;

import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;

/**
 * The rule of "a context owns what it puts into the process": a closed application context is collectable. Starts a context twice in a
 * row, closes each, drops every reference and collects; the weak references must clear (a static, a running thread or a cache that
 * reaches the context keeps it). On failure the message names the threads started since the test began and the live heap dump written to
 * {@code dumps} (walk it with {@code heap-hunt/roots2.py}).
 */
public final class ClosedContextCollectable {

    private ClosedContextCollectable() {}

    /** Null when both closed contexts were collected; else what is still held. */
    public static String uncollected(Supplier<? extends AutoCloseable> start, Path dumps) throws Exception {
        Set<String> before = threads();
        WeakReference<Object> first = once(start);
        WeakReference<Object> second = once(start);
        long end = System.currentTimeMillis() + 20_000;
        while ((first.get() != null || second.get() != null) && System.currentTimeMillis() < end) {
            System.gc();
            Thread.sleep(200);
        }
        if (first.get() == null && second.get() == null) {
            return null;
        }
        Set<String> started = threads();
        started.removeAll(before);
        Files.createDirectories(dumps);
        Path dump = dumps.resolve("closed-context-" + System.nanoTime() + ".hprof");
        ManagementFactory.newPlatformMXBeanProxy(ManagementFactory.getPlatformMBeanServer(), "com.sun.management:type=HotSpotDiagnostic",
                com.sun.management.HotSpotDiagnosticMXBean.class).dumpHeap(dump.toString(), true);
        return "a closed context is still reachable (first " + (first.get() == null ? "collected" : "HELD") + ", the last "
                + (second.get() == null ? "collected" : "HELD") + "); threads started since the test began: " + started + "; heap dump: " + dump;
    }

    private static WeakReference<Object> once(Supplier<? extends AutoCloseable> start) throws Exception {
        AutoCloseable c = start.get();
        WeakReference<Object> w = new WeakReference<>(c);
        c.close();
        return w;
    }

    private static Set<String> threads() {
        Set<String> names = new TreeSet<>();
        Thread.getAllStackTraces().keySet().stream().filter(Thread::isAlive).forEach(t -> names.add(t.getName()));
        return names;
    }
}
