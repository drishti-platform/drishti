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

/**
 * The heap the server runs with, read in exactly one place (the one {@code Runtime.maxMemory()} of the platform's code outside the engine
 * host's own budget): modules and plugins size their caches as a share of it, never from {@code Runtime} themselves. An engine takes its
 * memory from its context, never from here.
 */
public final class KernelMemory {

    private KernelMemory() {}

    /** The largest heap this JVM will use, in bytes ({@code -Xmx}). */
    public static long heapBytes() {
        return Runtime.getRuntime().maxMemory();
    }

    /** The memory of the machine, or of the container this JVM runs in, in bytes; the heap's when the platform does not tell. */
    public static long machineBytes() {
        if (java.lang.management.ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os && os.getTotalMemorySize() > 0) {
            return os.getTotalMemorySize();
        }
        return heapBytes();
    }

    /** {@code fraction} of the heap in bytes, for the named user (the name is for readers and logs). */
    public static long share(String name, double fraction) {
        if (name == null || name.isBlank() || !(fraction > 0 && fraction <= 1)) {
            throw new IllegalArgumentException("a share needs a name and a fraction in (0, 1]: " + name + " " + fraction);
        }
        return (long) (heapBytes() * fraction);
    }
}
