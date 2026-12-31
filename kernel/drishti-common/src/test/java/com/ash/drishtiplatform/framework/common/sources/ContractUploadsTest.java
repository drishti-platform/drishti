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
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The contract-upload area: refused by size while reading (never buffered whole), by content
 * against the ending, without a scanner when one is required, past the person's quota; handles of 192 bits kept only as a hash, bound to person
 * and contract, consumed once, pinned against the sweep; never listed with the person's own files.
 */
@Tag("kernel")
class ContractUploadsTest {

    @TempDir Path base;
    final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2027-01-12T10:00:00Z"));
    final Clock clock = new Clock() {
        public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(java.time.ZoneId z) { return this; }
        public Instant instant() { return now.get(); }
    };
    static final ContractUploads.Spec LOADS = new ContractUploads.Spec("loads.file", List.of(".jsonl", ".gz", ".zip"), 10_000, false, Duration.ofHours(24));

    private UploadSpace space() {
        return new UploadSpace(base.resolve("personal"), new UploadSpace.Limits(1000, 1500, 90, 30), clock);
    }

    private ContractUploads area(ContractUploads.Scanner scanner) {
        return new ContractUploads(space(), clock, new ContractUploads.Quota(50_000, 3), scanner, scanner == null ? null : "test-scanner");
    }

    static InputStream jsonl(int bytes) {
        StringBuilder b = new StringBuilder();
        while (b.length() < bytes) {
            b.append("{\"a\":1}\n");
        }
        return new ByteArrayInputStream(b.substring(0, bytes).getBytes(StandardCharsets.UTF_8));
    }

    private static String files(Path root) throws IOException {
        StringBuilder all = new StringBuilder();
        try (Stream<Path> s = Files.walk(root)) {
            for (Path p : s.filter(Files::isRegularFile).toList()) {
                all.append(p).append('\n').append(Files.readString(p, StandardCharsets.ISO_8859_1));
            }
        }
        return all.toString();
    }

    @Test
    void aFileIsKeptUnderTheHashOfItsHandleAndThePageNeverGetsTheHash() throws Exception {
        ContractUploads a = area(null);
        ContractUploads.Kept k = a.store("ana", LOADS, "C:\\Users\\ana\\trades.jsonl", jsonl(500), 0, Duration.ofSeconds(5));
        assertThat(k.handle()).startsWith("u-").hasSize(34);
        assertThat(k.name()).as("the client's name as text, never a path").isEqualTo("trades.jsonl");
        assertThat(k.bytes()).isEqualTo(500);
        assertThat(k.mediaType()).isEqualTo("application/x-ndjson");
        assertThat(k.sha256()).hasSize(64);
        assertThat(k.page()).containsOnlyKeys("handle", "name", "bytes", "mediaType", "checks");
        assertThat(files(base)).as("the handle itself is kept nowhere").doesNotContain(k.handle()).contains(ContractUploads.key(k.handle()));
        assertThat(space().list("ana")).as("not listed with the person's own files").isEmpty();
        ContractUploads.Kept back = a.resolve("ana", List.of("loads.file"), k.handle());
        assertThat(back.file()).exists().hasSize(500);
        assertThat(back.handle()).isNull();
    }

    @Test
    void aHandleIsThePersonsAndItsContractsAndIsConsumedOnce() {
        ContractUploads a = area(null);
        String h = a.store("ana", LOADS, "t.jsonl", jsonl(100), 0, Duration.ofSeconds(5)).handle();
        String words = "this file is not yours, not for this action, or no longer kept: send it again";
        assertThatThrownBy(() -> a.resolve("bo", List.of("loads.file"), h)).as("another person").hasMessage(words);
        assertThatThrownBy(() -> a.resolve("ana", List.of("other.file"), h)).as("another contract").hasMessage(words);
        assertThatThrownBy(() -> a.resolve("ana", List.of("loads.file"), "u-" + "A".repeat(32))).as("a guess").hasMessage(words);
        assertThat(a.resolve("ana", List.of("loads.file"), h)).as("checks read it any number of times").isNotNull();
        assertThat(a.resolve("ana", List.of("loads.file"), h)).isNotNull();
        a.consume("ana", h);
        assertThatThrownBy(() -> a.resolve("ana", List.of("loads.file"), h)).as("consumed").isInstanceOf(ContractUploads.Refused.class)
                .extracting(x -> ((ContractUploads.Refused) x).code()).isEqualTo("ACT-423");
        String h2 = a.store("ana", LOADS, "t2.jsonl", jsonl(100), 0, Duration.ofSeconds(5)).handle();
        now.set(now.get().plus(Duration.ofHours(25)));
        assertThatThrownBy(() -> a.resolve("ana", List.of("loads.file"), h2)).as("expired").hasMessage(words);
    }

    @Test
    void refusedBySizeWhileReadingNeverBufferedWhole() {
        ContractUploads a = new ContractUploads(space(), clock, new ContractUploads.Quota(0, 0), null, null);
        AtomicInteger read = new AtomicInteger();
        InputStream endless = new InputStream() {
            public int read() {
                read.incrementAndGet();
                return '{';
            }

            public int read(byte[] b, int off, int len) {
                read.addAndGet(len);
                java.util.Arrays.fill(b, off, off + len, (byte) '{');
                return len;
            }
        };
        assertThatThrownBy(() -> a.store("ana", new ContractUploads.Spec("loads.file", List.of(".jsonl"), 1_000_000_000L, false, Duration.ofHours(1)),
                "big.jsonl", endless, 200_000, Duration.ofSeconds(5))).isInstanceOf(ContractUploads.Refused.class).hasMessageContaining("larger than");
        assertThat(read.get()).as("stopped at the site ceiling, not read to the end").isLessThan(400_000);
        assertThatThrownBy(() -> area(null).store("ana", LOADS, "t.jsonl", jsonl(60_000), 0, Duration.ofSeconds(5))).as("the contract's own most")
                .hasMessageContaining("larger than 9 KB");
        ContractUploads small = new ContractUploads(space(), clock, new ContractUploads.Quota(5_000, 0), null, null);
        assertThatThrownBy(() -> small.store("ana", LOADS, "t.jsonl", jsonl(6_000), 0, Duration.ofSeconds(5))).as("the person's quota")
                .hasMessageContaining("does not fit");
    }

    @Test
    void refusedByContentAgainstTheEndingAndByAnEndingNotAccepted() throws Exception {
        ContractUploads a = area(null);
        byte[] zip = {'P', 'K', 3, 4, 1, 2, 3};
        assertThatThrownBy(() -> a.store("ana", LOADS, "trades.jsonl", new ByteArrayInputStream(zip), 0, Duration.ofSeconds(5)))
                .hasMessageContaining("not accepted").hasMessageContaining("jsonl text");
        assertThatThrownBy(() -> a.store("ana", LOADS, "trades.gz", jsonl(50), 0, Duration.ofSeconds(5))).hasMessageContaining("gz");
        assertThatThrownBy(() -> a.store("ana", LOADS, "run.exe", jsonl(50), 0, Duration.ofSeconds(5))).hasMessageContaining("does not end in .jsonl, .gz, .zip");
        assertThat(a.store("ana", LOADS, "archive.zip", new ByteArrayInputStream(zip), 0, Duration.ofSeconds(5)).mediaType()).isEqualTo("application/zip");
        try (Stream<Path> s = Files.walk(base)) {
            assertThat(s.filter(p -> p.getFileName().toString().startsWith(".part-")).count()).as("refused bytes deleted at once").isZero();
        }
    }

    @Test
    void theArchiveHookRefusesBeforeAHandleExistsAndKeepsNothing() throws Exception {
        java.util.List<String> asked = new java.util.ArrayList<>();
        ContractUploads.ArchiveCheck check = (file, name) -> {
            asked.add(name);
            String text = Files.readString(file, StandardCharsets.ISO_8859_1);
            return text.contains("BIG") ? new ContractUploads.ArchiveCheck.Refusal(true, "past lake.archive.max-ratio")
                    : text.contains("OUT") ? new ContractUploads.ArchiveCheck.Refusal(false, "an entry is named as a path out of the archive") : null;
        };
        ContractUploads a = new ContractUploads(space(), clock, new ContractUploads.Quota(50_000, 3), null, null, check);
        byte[] big = {'P', 'K', 3, 4, 'B', 'I', 'G'};
        byte[] out = {'P', 'K', 3, 4, 'O', 'U', 'T'};
        assertThatThrownBy(() -> a.store("ana", LOADS, "big.zip", new ByteArrayInputStream(big), 0, Duration.ofSeconds(5)))
                .isInstanceOfSatisfying(ContractUploads.Refused.class, r -> assertThat(r.code()).isEqualTo("ACT-413")).hasMessageContaining("max-ratio");
        assertThatThrownBy(() -> a.store("ana", LOADS, "out.zip", new ByteArrayInputStream(out), 0, Duration.ofSeconds(5)))
                .isInstanceOfSatisfying(ContractUploads.Refused.class, r -> assertThat(r.code()).isEqualTo("ACT-415")).hasMessageContaining("path out");
        assertThat(asked).as("the person's file name, not the stored part's").containsExactly("big.zip", "out.zip");
        assertThat(files(base)).as("nothing kept, no handle").doesNotContain("BIG").doesNotContain("OUT");
        assertThat(a.store("ana", LOADS, "fine.zip", new ByteArrayInputStream(new byte[] {'P', 'K', 3, 4, 1}), 0, Duration.ofSeconds(5)).handle()).startsWith("u-");
    }

    @Test
    void theScanRunsBeforeAHandleExistsAndAnyDoubtRefuses() throws Exception {
        ContractUploads.Spec scanned = new ContractUploads.Spec("loads.file", List.of(".jsonl"), 10_000, true, Duration.ofHours(1));
        assertThatThrownBy(() -> area(null).store("ana", scanned, "t.jsonl", jsonl(10), 0, Duration.ofSeconds(5))).hasMessageContaining("no scanner is installed");
        assertThatThrownBy(() -> area((f, m, l) -> "a known test signature").store("ana", scanned, "t.jsonl", jsonl(10), 0, Duration.ofSeconds(5)))
                .hasMessageContaining("a known test signature");
        assertThatThrownBy(() -> area((f, m, l) -> { throw new IllegalStateException("down"); }).store("ana", scanned, "t.jsonl", jsonl(10), 0,
                Duration.ofSeconds(5))).hasMessageContaining("the scanner failed");
        assertThatThrownBy(() -> area((f, m, l) -> { Thread.sleep(5_000); return null; }).store("ana", scanned, "t.jsonl", jsonl(10), 0,
                Duration.ofMillis(200))).hasMessageContaining("did not finish");
        assertThat(area(null).live("ana")).as("nothing kept from a refused scan").isEmpty();
        assertThat(area((f, m, l) -> null).store("ana", scanned, "t.jsonl", jsonl(10), 0, Duration.ofSeconds(5)).handle()).startsWith("u-");
    }

    @Test
    void theAreaHasItsOwnQuotaOfLiveHandles() {
        ContractUploads a = area(null);
        for (int i = 0; i < 3; i++) {
            a.store("ana", LOADS, "t" + i + ".jsonl", jsonl(10), 0, Duration.ofSeconds(5));
        }
        assertThatThrownBy(() -> a.store("ana", LOADS, "t4.jsonl", jsonl(10), 0, Duration.ofSeconds(5))).isInstanceOf(ContractUploads.Refused.class)
                .extracting(x -> ((ContractUploads.Refused) x).code()).isEqualTo("ACT-429");
        assertThat(a.store("bo", LOADS, "t.jsonl", jsonl(10), 0, Duration.ofSeconds(5))).as("another person's quota").isNotNull();
    }

    @Test
    void theSweepDeletesExpiredFilesUnlessPinnedByWhatStillNeedsThem() {
        ContractUploads a = area(null);
        String pinned = a.store("ana", LOADS, "p.jsonl", jsonl(10), 0, Duration.ofSeconds(5)).handle();
        String loose = a.store("ana", LOADS, "l.jsonl", jsonl(10), 0, Duration.ofSeconds(5)).handle();
        a.pin("ana", pinned, "run:r-1");
        now.set(now.get().plus(Duration.ofHours(25)));
        assertThat(a.sweep(by -> by.equals("run:r-1"))).isEqualTo(1);
        assertThatThrownBy(() -> a.resolve("ana", List.of("loads.file"), loose)).isInstanceOf(ContractUploads.Refused.class);
        assertThat(a.sweep(by -> false)).as("the run ended: the pin no longer holds").isEqualTo(1);
    }

    @Test
    void theClientNameIsCleanedText() {
        assertThat(ContractUploads.clean("../../etc/passwd")).isEqualTo("passwd");
        assertThat(ContractUploads.clean("..hidden.jsonl")).isEqualTo("hidden.jsonl");
        assertThat(ContractUploads.clean("a\u0000b\u202e.jsonl")).isEqualTo("ab.jsonl");
        assertThat(ContractUploads.clean("")).isEqualTo("file");
        assertThat(ContractUploads.clean("x".repeat(200) + ".jsonl")).hasSize(120).endsWith(".jsonl");
    }
}
