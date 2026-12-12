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

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The upload space: streamed uploads under a file limit and a person's quota, guarded names, content sniffing, one person's alone, retention with a notice, delete. */
@Tag("kernel")
class UploadSpaceTest {

    @TempDir Path base;
    AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-01T10:00:00Z"));
    Clock clock = new Clock() {
        public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(java.time.ZoneId z) { return this; }
        public Instant instant() { return now.get(); }
    };
    UploadSpace space;

    @BeforeEach
    void open() {
        space = new UploadSpace(base.resolve("personal"), new UploadSpace.Limits(1000, 1500, 90, 30), clock);
    }

    static InputStream text(int bytes) {
        StringBuilder b = new StringBuilder("a,b\n");
        while (b.length() < bytes) {
            b.append("1,2\n");
        }
        return new ByteArrayInputStream(b.substring(0, bytes).getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void anUploadUnderTheQuotaIsStoredAndListed() {
        UploadSpace.Upload u = space.store("alice", "sales.csv", text(400));
        assertThat(u.bytes()).isEqualTo(400);
        assertThat(space.list("alice")).extracting(UploadSpace.Upload::name).containsExactly("sales.csv");
        assertThat(space.used("alice")).isEqualTo(400);
        assertThat(space.folder("alice").resolve("sales.csv")).exists();
    }

    @Test
    void aFileOverTheFileLimitIsRefusedInWordsAndNothingIsLeft() throws Exception {
        assertThatThrownBy(() -> space.store("alice", "big.csv", text(1001))).isInstanceOf(DrishtiException.class)
                .hasMessageContaining("larger than the limit").extracting(e -> ((DrishtiException) e).errorCode()).isEqualTo(ErrorCode.PAYLOAD_TOO_LARGE);
        assertThat(space.list("alice")).isEmpty();
        try (var s = Files.list(space.folder("alice"))) {
            assertThat(s.toList()).isEmpty();                              // the part file is gone too
        }
    }

    @Test
    void aFileThatWouldTakeThePersonOverTheQuotaIsRefusedInWordsNamingTheWayOut() {
        space.store("alice", "a.csv", text(900));
        space.store("alice", "b.csv", text(500));
        assertThatThrownBy(() -> space.store("alice", "c.csv", text(300))).hasMessageContaining("does not fit in your upload space")
                .hasMessageContaining("Delete files you no longer use");
        assertThat(space.list("alice")).hasSize(2);
        space.delete("alice", "a.csv");
        assertThat(space.store("alice", "c.csv", text(300)).bytes()).isEqualTo(300);       // delete gives the space back
    }

    @Test
    void aNameIsOnePlainTableFileName() {
        for (String bad : List.of("../x.csv", "a/b.csv", "/etc/passwd.csv", "..\\x.csv", ".hidden.csv", "_x.csv", "x.exe", "x", "x.csv/", "%2e%2e.csv", "x\u0000.csv",
                "x．．/y.csv", "C:x.csv", "file:x.csv", "..", "")) {
            assertThatThrownBy(() -> space.store("alice", bad, text(10))).as(bad).isInstanceOf(DrishtiException.class);
        }
        assertThat(space.list("alice")).isEmpty();
        assertThat(space.store("alice", "Q3 sales (v2).csv.gz", new ByteArrayInputStream(new byte[] {0x1f, (byte) 0x8b, 8, 0})).name()).isEqualTo("Q3 sales (v2).csv.gz");
    }

    @Test
    void theTypeIsSniffedFromTheContentNotTheExtension() {
        assertThatThrownBy(() -> space.store("alice", "x.csv", new ByteArrayInputStream(new byte[] {'M', 'Z', 0, 1}))).hasMessageContaining("program or an archive");
        assertThatThrownBy(() -> space.store("alice", "y.json", new ByteArrayInputStream(new byte[] {'a', 0, 'b'}))).hasMessageContaining("binary");
        assertThatThrownBy(() -> space.store("alice", "z.parquet", text(20))).hasMessageContaining("is not");
        assertThat(space.store("alice", "ok.parquet", new ByteArrayInputStream("PAR1....".getBytes(StandardCharsets.UTF_8))).bytes()).isEqualTo(8);
    }

    @Test
    void aNameInTheSpaceAlreadyIsNotOverwritten() {
        space.store("alice", "a.csv", text(50));
        assertThatThrownBy(() -> space.store("alice", "a.csv", text(60))).hasMessageContaining("delete it first");
        assertThat(space.get("alice", "a.csv").bytes()).isEqualTo(50);
    }

    @Test
    void anotherPersonSeesAndReadsNothingOfIt() throws Exception {
        space.store("alice", "secret.csv", text(80));
        assertThat(space.list("bob")).isEmpty();
        assertThatThrownBy(() -> space.get("bob", "secret.csv")).hasMessageContaining("no file");
        assertThatThrownBy(() -> space.delete("bob", "secret.csv")).hasMessageContaining("no file");
        // through the root: bob's reads stay under bob's folder, however he spells a way to alice's
        Path lakes = Files.createDirectories(base.resolve("lakes"));
        SourceRoots roots = SourceRoots.read(lakes, k -> null).withPersonal(space);
        SourceRoots.Access alice = SourceRoots.access(false, p -> false, "alice");
        SourceRoots.Access bob = SourceRoots.access(false, p -> false, "bob");
        assertThat(roots.resolve(alice, "personal", "secret.csv")).exists();
        assertThat(roots.resolve(bob, "personal", "secret.csv")).doesNotExist();
        String aliceHome = space.folder("alice").getParent().getFileName().toString();
        assertThatThrownBy(() -> roots.resolve(bob, "personal", "../../" + aliceHome + "/files/secret.csv")).isInstanceOf(DrishtiException.class);
        assertThatThrownBy(() -> roots.resolve(SourceRoots.access(true, p -> true), "personal", "secret.csv")).hasMessageContaining("sign in");   // no person, no space
        assertThatThrownBy(() -> SourceRoots.read(lakes, k -> null).resolve(alice, "personal", "x")).hasMessageContaining("switched off");
        assertThat(roots.resolveAll(alice, "personal", "*.csv", n -> true)).hasSize(1);
        assertThat(roots.resolveAll(bob, "personal", "*.csv", n -> true)).isEmpty();
    }

    @Test
    void twoNamesNeverShareAFolder() {
        assertThat(UploadSpace.id("a.b")).isNotEqualTo(UploadSpace.id("a_b"));
        assertThat(UploadSpace.id("../../x")).doesNotContain("/").doesNotContain("..");
    }

    @Test
    void anUnusedFileGetsANoticeThenIsDeletedAfterTheGraceAndAUsedOneNever() {
        space.store("alice", "old.csv", text(50));
        space.store("alice", "kept.csv", text(50));
        now.set(now.get().plus(Duration.ofDays(89)));
        assertThat(space.sweep((u, n) -> false).marked()).isEmpty();
        now.set(Instant.parse("2026-12-01T10:00:00Z").plus(Duration.ofDays(91)));
        UploadSpace.Sweep s = space.sweep((u, n) -> n.equals("kept.csv"));
        assertThat(s.marked()).containsExactly("alice/old.csv");
        UploadSpace.Upload old = space.get("alice", "old.csv");
        assertThat(old.deleteOn()).isEqualTo(now.get().plus(Duration.ofDays(30)));
        assertThat(old.notice()).contains("Not used for 90 days").contains("will be deleted on 2027-04-01");
        assertThat(space.get("alice", "kept.csv").notice()).isEmpty();
        now.set(now.get().plus(Duration.ofDays(29)));
        assertThat(space.sweep((u, n) -> n.equals("kept.csv")).deleted()).isEmpty();            // still in the grace
        assertThat(space.get("alice", "old.csv")).isNotNull();
        now.set(now.get().plus(Duration.ofDays(2)));
        assertThat(space.sweep((u, n) -> n.equals("kept.csv")).deleted()).containsExactly("alice/old.csv");
        assertThat(space.list("alice")).extracting(UploadSpace.Upload::name).containsExactly("kept.csv");
    }

    @Test
    void useDuringTheGraceClearsTheNotice() {
        space.store("alice", "late.csv", text(50));
        now.set(now.get().plus(Duration.ofDays(91)));
        space.sweep((u, n) -> false);
        assertThat(space.get("alice", "late.csv").notice()).isNotEmpty();
        now.set(now.get().plus(Duration.ofDays(5)));
        space.sweep((u, n) -> true);                                         // a table reads it now
        assertThat(space.get("alice", "late.csv").notice()).isEmpty();
        now.set(now.get().plus(Duration.ofDays(60)));
        assertThat(space.sweep((u, n) -> true).deleted()).isEmpty();
    }

    @Test
    void retentionOffMarksNothing() {
        UploadSpace off = new UploadSpace(base.resolve("personal"), new UploadSpace.Limits(1000, 1500, 0, 30), clock);
        off.store("alice", "a.csv", text(50));
        now.set(now.get().plus(Duration.ofDays(1000)));
        assertThat(off.sweep((u, n) -> false).marked()).isEmpty();
        assertThat(Set.copyOf(off.list("alice"))).hasSize(1);
    }

    @Test
    void theAdminFolderKeepsItsSettingAndDefault() {
        assertThat(UploadSpace.adminDir("/d", "")).isEqualTo("/d/admin/bi-uploads");
        assertThat(UploadSpace.adminDir("/d", "/x/y")).isEqualTo("/x/y");
    }
}
