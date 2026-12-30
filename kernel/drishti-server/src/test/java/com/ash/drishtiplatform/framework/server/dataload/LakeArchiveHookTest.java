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
package com.ash.drishtiplatform.framework.server.dataload;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The door's archive hook delegates to Lake's check and defines no cap: only archive endings are asked; Lake sees the part under a name with
 * the upload's ending (gone after); a refusal Lake names a cap for is too large, any other is not acceptable, in Lake's words.
 */
@Tag("kernel")
class LakeArchiveHookTest {

    @TempDir Path dir;

    @Test
    void delegatesToLakeAndMapsItsRefusals() throws IOException {
        Path part = Files.writeString(dir.resolve(".part-1"), "PK");
        List<String> seen = new ArrayList<>();
        LakeArchiveHook hook = new LakeArchiveHook(f -> {
            seen.add(f.getFileName().toString());
            String n = f.getFileName().toString();
            if (n.endsWith(".zip")) {
                throw new IOException(f + ": past lake.archive.max-ratio (200)");
            }
            if (n.endsWith(".gz")) {
                throw new IOException(f + ": an entry is named as a path out of the archive");
            }
        }, t -> String.valueOf(t.getMessage()).contains("max-ratio") ? Optional.of("max-ratio") : Optional.empty());
        assertThat(hook.check(part, ".jsonl")).as("not an archive: Lake is not asked").isNull();
        var big = hook.check(part, ".zip");
        assertThat(big.tooLarge()).isTrue();
        assertThat(big.words()).contains("max-ratio").doesNotContain("-check");
        var out = hook.check(part, ".gz");
        assertThat(out.tooLarge()).isFalse();
        assertThat(hook.check(part, ".xlsx")).isNull();
        assertThat(seen).containsExactly(".part-1-check.zip", ".part-1-check.gz", ".part-1-check.xlsx");
        try (var s = Files.list(dir)) {
            assertThat(s.map(p -> p.getFileName().toString()).toList()).containsExactly(".part-1");
        }
    }
}
