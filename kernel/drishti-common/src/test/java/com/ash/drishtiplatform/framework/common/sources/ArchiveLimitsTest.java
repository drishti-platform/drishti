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
package com.ash.drishtiplatform.framework.common.sources;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link ArchiveLimits} at the upload door (KG-2 fix 8, invariant 11): an archive over the loaders' caps ({@code lake.archive.*}, one set of
 * settings) is refused before a handle exists and leaves nothing behind; an entry named as a path out of the archive refuses it; an archive
 * within the caps is kept.
 */
@Tag("kernel")
class ArchiveLimitsTest {

    @TempDir Path base;
    static final ContractUploads.Spec LOADS = new ContractUploads.Spec("loads.file", List.of(".jsonl", ".gz", ".zip"), 10_000_000, false, Duration.ofHours(24));

    private ContractUploads area(ArchiveLimits limits) {
        UploadSpace space = new UploadSpace(base.resolve("personal"), new UploadSpace.Limits(100_000_000, 100_000_000, 90, 30), Clock.systemUTC());
        return new ContractUploads(space, Clock.systemUTC(), new ContractUploads.Quota(100_000_000, 10), null, null, limits);
    }

    static byte[] gzipOfZeros(int bytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(out)) {
            g.write(new byte[bytes]);
        }
        return out.toByteArray();
    }

    static byte[] zip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (var e : entries.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue());
                z.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private long filesLeft() throws IOException {
        try (Stream<Path> s = Files.walk(base)) {
            return s.filter(Files::isRegularFile).count();
        }
    }

    @Test
    void theCapsAreTheLoadersSettings() {
        ArchiveLimits d = ArchiveLimits.defaults();
        assertThat(d.maxBytes()).isEqualTo(102_400L << 20);
        assertThat(d.maxRatio()).isEqualTo(200);
        assertThat(d.maxMembers()).isEqualTo(100_000);
        assertThat(ArchiveLimits.MAX_MB).isEqualTo("lake.archive.max-mb");
        ArchiveLimits set = ArchiveLimits.of(Map.of("lake.archive.max-mb", "2", "lake.archive.max-members", "3", "lake.archive.max-ratio", "x")::get);
        assertThat(set.maxBytes()).isEqualTo(2L << 20);
        assertThat(set.maxMembers()).isEqualTo(3);
        assertThat(set.maxRatio()).isEqualTo(200);                // a value that is no number keeps the default
        assertThat(set.cap(10)).isEqualTo(ArchiveLimits.FLOOR);   // a tiny file may still expand to the floor
    }

    @Test
    void aGzipPastTheRatioIsRefusedAndLeavesNothing() throws IOException {
        byte[] bomb = gzipOfZeros(8 << 20);                          // 8 MB of zeros, a few KB packed: far over 200 times
        ContractUploads area = area(ArchiveLimits.defaults());
        assertThatThrownBy(() -> area.store("dan", LOADS, "trades.jsonl.gz", new ByteArrayInputStream(bomb), 0, Duration.ofSeconds(5)))
                .isInstanceOfSatisfying(ContractUploads.Refused.class, r -> {
                    assertThat(r.code()).isEqualTo("ACT-413");
                    assertThat(r.getMessage()).contains("200 times its own size").contains("lake.archive.max-ratio");
                });
        assertThat(filesLeft()).isZero();
        assertThat(area.live("dan")).isEmpty();
    }

    @Test
    void aGzipPastTheTotalIsRefused() throws IOException {
        byte[] gz = gzipOfZeros(3 << 20);
        ContractUploads area = area(new ArchiveLimits(2L << 20, 1e9, 10, 1L << 40));
        assertThatThrownBy(() -> area.store("dan", LOADS, "t.gz", new ByteArrayInputStream(gz), 0, Duration.ofSeconds(5)))
                .hasMessageContaining("more than 2 MB (lake.archive.max-mb)");
    }

    @Test
    void aZipWithTooManyEntriesOrAPathOutIsRefused() throws IOException {
        byte[] row = "{\"a\":1}\n".getBytes(StandardCharsets.UTF_8);
        ContractUploads area = area(new ArchiveLimits(1L << 30, 1e9, 2, 1L << 30));
        byte[] three = zip(Map.of("a.jsonl", row, "b.jsonl", row, "c.jsonl", row));
        assertThatThrownBy(() -> area.store("dan", LOADS, "t.zip", new ByteArrayInputStream(three), 0, Duration.ofSeconds(5)))
                .isInstanceOfSatisfying(ContractUploads.Refused.class, r -> {
                    assertThat(r.code()).isEqualTo("ACT-413");
                    assertThat(r.getMessage()).contains("more than 2 entries (lake.archive.max-members)");
                });
        byte[] out = zip(Map.of("../../etc/x.jsonl", row));
        assertThatThrownBy(() -> area.store("dan", LOADS, "t.zip", new ByteArrayInputStream(out), 0, Duration.ofSeconds(5)))
                .isInstanceOfSatisfying(ContractUploads.Refused.class, r -> {
                    assertThat(r.code()).isEqualTo("ACT-415");
                    assertThat(r.getMessage()).contains("path out of it");
                });
        assertThat(filesLeft()).isZero();
    }

    @Test
    void anEntryPastItsOwnCapIsRefused() throws IOException {
        byte[] big = zip(Map.of("a.jsonl", new byte[3 << 20]));
        ContractUploads area = area(new ArchiveLimits(1L << 30, 1e9, 10, 2L << 20));
        assertThatThrownBy(() -> area.store("dan", LOADS, "t.zip", new ByteArrayInputStream(big), 0, Duration.ofSeconds(5)))
                .hasMessageContaining("lake.archive.max-member-mb");
    }

    @Test
    void anArchiveWithinTheCapsIsKept() throws IOException {
        byte[] rows = "{\"a\":1}\n{\"a\":2}\n".getBytes(StandardCharsets.UTF_8);
        ContractUploads area = area(ArchiveLimits.defaults());
        var kept = area.store("dan", LOADS, "t.zip", new ByteArrayInputStream(zip(Map.of("dir/a.jsonl", rows))), 0, Duration.ofSeconds(5));
        assertThat(kept.handle()).startsWith("u-");
        ByteArrayOutputStream gz = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(gz)) {
            g.write(rows);
        }
        assertThat(area.store("dan", LOADS, "t.jsonl.gz", new ByteArrayInputStream(gz.toByteArray()), 0, Duration.ofSeconds(5)).handle()).startsWith("u-");
    }

    @Test
    void entryNamesStayInside() {
        assertThat(ArchiveLimits.plainName("a/b.jsonl")).isTrue();
        assertThat(ArchiveLimits.plainName("/etc/passwd")).isFalse();
        assertThat(ArchiveLimits.plainName("a/../../b")).isFalse();
        assertThat(ArchiveLimits.plainName("C:\\x")).isFalse();
        assertThat(ArchiveLimits.plainName("..\\x")).isFalse();
    }
}
