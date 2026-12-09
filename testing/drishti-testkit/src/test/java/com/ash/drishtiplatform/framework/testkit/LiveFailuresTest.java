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

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("kernel")
class LiveFailuresTest {

    @Test
    void aFailureIsAppendedAtOnceWithTheExceptionAndTheServerLogTail(@TempDir Path dir) throws Exception {
        Path log = dir.resolve("server.log");
        Files.write(log, java.util.stream.IntStream.range(0, 500).mapToObj(i -> "line " + i).toList());
        Path live = dir.resolve("out/live-failures.log");
        LiveFailures.record(live, "id", "com.x.SomeIT#boom", new IllegalStateException("deliberate"), List.of(log));
        LiveFailures.record(live, "id", "com.x.SomeIT#again", new RuntimeException("second"), List.of());
        String text = Files.readString(live);
        assertThat(text).contains("FAILED com.x.SomeIT#boom ", "IllegalStateException: deliberate", "line 499", "FAILED com.x.SomeIT#again ");
        assertThat(text).doesNotContain("line 299\n");
        assertThat(text.split("FAILED ", -1)).hasSize(3);
    }

    @Test
    void anUnwritableFileNeverThrows(@TempDir Path dir) throws Exception {
        Path blocker = Files.writeString(dir.resolve("file"), "x");
        LiveFailures.record(blocker.resolve("below/live.log"), "id", "n", new RuntimeException("x"), List.of());
    }
}
