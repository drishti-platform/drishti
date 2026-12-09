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
package com.ash.drishtiplatform.framework.server.admission;

import java.io.IOException;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.nio.file.Path;

/** The space of the disk that holds a path: what the admission signals and the disk budget both read. */
public final class DiskSpace {

    private DiskSpace() {
    }

    /** The usable bytes on the disk holding {@code p} (its nearest existing ancestor). */
    public static long usable(Path p) {
        FileStore s = store(p);
        try {
            return s == null ? Long.MAX_VALUE / 4 : s.getUsableSpace();
        } catch (IOException e) {
            return Long.MAX_VALUE / 4;
        }
    }

    /** The size of the disk holding {@code p}. */
    public static long total(Path p) {
        FileStore s = store(p);
        try {
            return s == null ? 0 : s.getTotalSpace();
        } catch (IOException e) {
            return 0;
        }
    }

    private static FileStore store(Path p) {
        Path x = p == null ? null : p.toAbsolutePath();
        while (x != null && !Files.exists(x)) {
            x = x.getParent();
        }
        try {
            return x == null ? null : Files.getFileStore(x);
        } catch (IOException e) {
            return null;
        }
    }
}
