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
package com.ash.drishtiplatform.framework.server.bi.mq;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** BI's foundation answers as the answer recorder asks them (i10 W5.0): what {@code BiFoundationRecorder} writes as fixture files, in memory. */
public final class BiFoundationBridge {

    private BiFoundationBridge() {}

    /** File name to content: {@code model-<name>.json}, {@code report-<name>.json}, {@code board-<name>.json}, {@code live.json}, {@code index.json}. */
    public static Map<String, Object> files(Path scratch) throws Exception {
        Files.createDirectories(scratch.resolve("store"));
        Files.createDirectories(scratch.resolve("live"));
        return BiFoundationRecorder.record(scratch.resolve("store"), scratch.resolve("live"));
    }
}
