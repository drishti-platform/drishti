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
package com.ash.drishtiplatform.framework.diskcache;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.ZoneId;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A disk cache starting on a folder another cache is using (a second server on the same data folder, or a second cache in this process) never
 * deletes a generation that is open: it deletes only the leftovers nobody has open.
 */
@Tag("kernel")
class DiskCacheInUseTest {

    static final ZoneId NY = ZoneId.of("America/New_York");
    static final long MB64 = 64L * 1024 * 1024;

    @TempDir
    Path dir;

    static List<Path> generations(Path root) throws Exception {
        try (Stream<Path> s = Files.list(root)) {
            return s.filter(p -> p.getFileName().toString().startsWith("gen-")).sorted().toList();
        }
    }

    static byte[] bytes(String s) {
        return s.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void aCacheStartingBesideAnOpenOneLeavesItsGenerationInPlace() throws Exception {
        Path left = Files.createDirectories(dir.resolve("gen-1-1"));                // a leftover nobody has open: still deleted
        Files.writeString(left.resolve("old.sst"), "x");
        try (DiskCache first = new DiskCache(dir, MB64, null, NY, null, Clock.systemUTC())) {
            first.put("k", bytes("v"));
            List<Path> open = generations(dir);
            assertThat(open).hasSize(1);
            try (DiskCache second = new DiskCache(dir, MB64, null, NY, null, Clock.systemUTC())) {
                assertThat(Files.isDirectory(open.get(0))).as("the first cache's generation is open: it stays").isTrue();
                assertThat(first.get("k")).isEqualTo(bytes("v"));
                second.put("k", bytes("w"));
                assertThat(second.get("k")).isEqualTo(bytes("w"));
                assertThat(generations(dir)).hasSize(2);
            }
        }
    }
}
