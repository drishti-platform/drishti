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
package com.ash.drishtiplatform.framework.common;


import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The per-process temp folder: made under the base, java.io.tmpdir points into it, left-over folders of dead processes go, ours stays until clean-up. */
@Tag("kernel")
class TempFilesTest {

    @TempDir Path base;

    @Test
    void startMakesTheProcessFolderPointsTmpdirAtItAndCleansUp() throws Exception {
        String before = System.getProperty("java.io.tmpdir");
        try {
            Path dead = Files.createDirectories(base.resolve("drishti-2147483646"));
            Files.writeString(dead.resolve(TempFiles.MARKER), "x");
            Files.writeString(dead.resolve("spill.tmp"), "data");
            Path lookalike = Files.createDirectories(base.resolve("drishti-2147483645"));            // no marker: not ours, never removed
            Path other = Files.createDirectories(base.resolve("something-else"));
            Path leftOver = Files.writeString(base.resolve("libduckdb_java123456.so"), "60 MB once");    // a killed JVM's DuckDB copy
            Files.setLastModifiedTime(leftOver, java.nio.file.attribute.FileTime.from(java.time.Instant.now().minus(java.time.Duration.ofHours(1))));
            Path dir = TempFiles.start(base.toString());
            assertThat(leftOver).as("stale native copies in the base go at start").doesNotExist();
            assertThat(TempFiles.info()).containsEntry("nativeCopiesRemoved", 1);
            assertThat(TempFiles.startWarning()).as("the fork got -Djava.io.tmpdir=").isNull();
            assertThat(dir).isEqualTo(base.toAbsolutePath().resolve("drishti-" + ProcessHandle.current().pid()));
            assertThat(System.getProperty("java.io.tmpdir")).isEqualTo(dir.toString());
            assertThat(dead).as("a dead process's folder is removed at start (the owner: do not litter)").doesNotExist();
            assertThat(TempFiles.staleFolders()).isEmpty();
            assertThat(dir.resolve(TempFiles.HOST_FILE)).as("the process folder names its host").exists();
            assertThat(lookalike).exists();
            assertThat(other).exists();
            Path f = TempFiles.createFile("x-", ".tmp");
            Files.writeString(f, "12345");
            assertThat(f.getParent()).isEqualTo(dir);
            assertThat(TempFiles.createDir("d-").getParent()).isEqualTo(dir);
            assertThat(TempFiles.info()).containsEntry("path", dir.toString()).containsEntry("bytes", 5L + Files.size(dir.resolve(TempFiles.MARKER)) + Files.size(dir.resolve(TempFiles.HOST_FILE)));
            assertThat(TempFiles.start(base.toString())).as("a second start returns the same folder").isEqualTo(dir);
            TempFiles.cleanUp();
            assertThat(dir).doesNotExist();
        } finally {
            System.setProperty("java.io.tmpdir", before);
            TempFiles.cleanUp();
        }
    }

    @Test
    void aFolderOfAnotherHostOrOfALiveProcessIsKeptAndATrimmedOneWithoutHostFileIsRemoved() throws Exception {
        String before = System.getProperty("java.io.tmpdir");
        try {
            Path elsewhere = Files.createDirectories(base.resolve("drishti-2147483640"));
            Files.writeString(elsewhere.resolve(TempFiles.MARKER), "x");
            Files.writeString(elsewhere.resolve(TempFiles.HOST_FILE), "other-host");
            Path alive = Files.createDirectories(base.resolve("drishti-" + ProcessHandle.current().parent().orElseThrow().pid()));
            Files.writeString(alive.resolve(TempFiles.MARKER), "x");
            Path plain = Files.createDirectories(base.resolve("drishti-2147483639"));              // made before V1: no host file
            Files.writeString(plain.resolve(TempFiles.MARKER), "x");
            Path bare = Files.createDirectories(base.resolve("drishti-2147483638"));               // no marker: untouched
            TempFiles.start(base.toString());
            assertThat(elsewhere).exists();
            assertThat(alive).exists();
            assertThat(plain).doesNotExist();
            assertThat(bare).exists();
            assertThat(TempFiles.staleFolders()).anyMatch(f -> f.endsWith("drishti-2147483640"));
            TempFiles.cleanUp();
        } finally {
            System.setProperty("java.io.tmpdir", before);
            TempFiles.cleanUp();
        }
    }

    @Test
    void javacppCacheSitsInTheTempBaseAndTheCapIsOff() {
        String c = System.getProperty("org.bytedeco.javacpp.cachedir");
        String m = System.getProperty("org.bytedeco.javacpp.maxPhysicalBytes");
        try {
            System.clearProperty("org.bytedeco.javacpp.cachedir");
            System.clearProperty("org.bytedeco.javacpp.maxPhysicalBytes");
            Path cache = TempFiles.configureJavacpp(base.resolve("drishti-1"));
            assertThat(cache).isEqualTo(base.toAbsolutePath().resolve("javacpp"));
            assertThat(System.getProperty("org.bytedeco.javacpp.cachedir")).isEqualTo(cache.toString());
            assertThat(System.getProperty("org.bytedeco.javacpp.maxPhysicalBytes")).isEqualTo("0");
        } finally {
            restore("org.bytedeco.javacpp.cachedir", c);
            restore("org.bytedeco.javacpp.maxPhysicalBytes", m);
        }
    }

    private static void restore(String k, String v) {
        if (v == null) {
            System.clearProperty(k);
        } else {
            System.setProperty(k, v);
        }
    }
}
