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

import java.nio.file.Path;
import java.util.Map;

/**
 * The temp-folder variables of a child process, set in one place: every Python or other child the server starts gets the configured temp
 * folder, never the system one (the JDK ignores {@code TMPDIR}, so a Java child is also given {@code -Djava.io.tmpdir} by its launcher).
 */
public final class TempEnv {

    private TempEnv() {}

    /** Puts {@code TMPDIR}, {@code TEMP}, {@code TMP} and {@code QLRISK_TMP_DIR} = {@code tmp} into {@code env}; returns {@code env}. */
    public static Map<String, String> apply(Map<String, String> env, Path tmp) {
        String t = tmp.toAbsolutePath().toString();
        env.put("TMPDIR", t);
        env.put("TEMP", t);
        env.put("TMP", t);
        env.put("QLRISK_TMP_DIR", t);
        return env;
    }
}
