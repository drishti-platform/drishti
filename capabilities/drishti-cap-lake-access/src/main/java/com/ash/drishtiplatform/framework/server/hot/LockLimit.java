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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.OptionalLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How many bytes this process may lock in RAM, read from Linux's {@code /proc}: the soft "Max locked memory" of {@code /proc/self/limits}
 * ({@code ulimit -l}), or no limit for a process with the capability {@code CAP_IPC_LOCK}. Empty where there is no {@code /proc} to ask (macOS,
 * Windows) or its text is not as expected: then nothing is known before the OS answers a lock. In a container's own user namespace the capability may
 * not count for the host's kernel; a lock refused at run time is still handled by {@link HotMemoryService#applyTier}.
 */
final class LockLimit {
    static final long NO_LIMIT = Long.MAX_VALUE;

    /** {@code CAP_IPC_LOCK} of linux/capability.h. */
    private static final int CAP_IPC_LOCK = 14;
    private static final Pattern SOFT = Pattern.compile("(?m)^Max locked memory\\s+(unlimited|\\d+)\\s");
    private static final Pattern EFFECTIVE = Pattern.compile("(?m)^CapEff:\\s*([0-9a-fA-F]{1,16})\\s*$");

    private LockLimit() {
    }

    /** What this process may lock, in bytes; {@link #NO_LIMIT} when unlimited; empty when unknown. */
    static OptionalLong ofThisProcess() {
        return of(Path.of("/proc/self/limits"), Path.of("/proc/self/status"));
    }

    static OptionalLong of(Path limits, Path status) {
        return of(text(limits), text(status));
    }

    static OptionalLong of(String limits, String status) {
        Matcher cap = EFFECTIVE.matcher(status);
        if (cap.find() && (Long.parseUnsignedLong(cap.group(1), 16) >>> CAP_IPC_LOCK & 1) == 1) {
            return OptionalLong.of(NO_LIMIT);
        }
        Matcher m = SOFT.matcher(limits);
        if (!m.find()) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(m.group(1).equals("unlimited") ? NO_LIMIT : Long.parseLong(m.group(1)));
    }

    private static String text(Path p) {
        try {
            return Files.readString(p);
        } catch (IOException | SecurityException e) {
            return "";
        }
    }

    /** Why locking {@code needMb} cannot work under {@code limit}; empty when it can, or when the limit is not known. */
    static java.util.Optional<String> tooLow(OptionalLong limit, long needMb) {
        if (limit.isEmpty() || limit.getAsLong() == NO_LIMIT || limit.getAsLong() >= needMb << 20) {
            return java.util.Optional.empty();
        }
        long b = limit.getAsLong();
        return java.util.Optional.of("the memory-lock limit (ulimit -l) is " + (b >= 1 << 20 ? (b >> 20) + " MB" : (b >> 10) + " KB")
                + " and drishti.hot.resident.max-mb needs " + needMb + " MB");
    }
}
