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

package com.ash.drishtiplatform.framework.lakehost;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The load worker ({@code DrishtiLakeCli serve}): one JVM, many loads, one answer line a load, whatever a load prints. */
@Tag("kernel")
class LakeServeTest {

    @Test
    void everyJobLineGetsOneAnswerLineAndAFailedLoadDoesNotEndTheWorker() throws Exception {
        String in = "[\"--no-such-option\"]\n\n[\"--no-such-option\",\"x\"]\nnot json\n";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = DrishtiLakeCli.serve(new ByteArrayInputStream(in.getBytes(StandardCharsets.UTF_8)), new PrintStream(out, true, StandardCharsets.UTF_8));
        assertEquals(0, code);
        String[] lines = out.toString(StandardCharsets.UTF_8).strip().split("\n");
        assertEquals(3, lines.length);                                  // two bad loads and one line that is not JSON: each answered, none fatal
        for (String line : lines) {
            assertTrue(line.startsWith("{\"exit\":"), line);
            assertTrue(!line.startsWith("{\"exit\":0,"), line);
        }
    }
}
