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
package com.ash.drishtiplatform.framework.identity.collab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.identity.IdentityProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The file stores pass the same contract as the database stores ({@link CollabStoreChecks}), and survive a restart. */
@Tag("kernel")
class FileCollabStoreTest {

    @TempDir
    Path tmp;

    @Test
    void sharesFollowTheContract() throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("collab-shares"));
        CollabStoreChecks.shares(new FileShareStore(dir));
    }

    @Test
    void inboxFollowsTheContract() throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("collab-inbox"));
        CollabStoreChecks.inbox(new FileInboxStore(dir, 1000));
    }

    @Test
    void inboxPurgeFollowsTheContractAndSurvivesARestart() throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("collab-inbox-purge"));
        FileInboxStore store = new FileInboxStore(dir, 1000);
        CollabStoreChecks.inboxPurge(store);
        store.add(new Notice(0, "keeper", Instant.now().minus(java.time.Duration.ofDays(90)), "share", "trade", "MX-9", null, null, null, null, "ann", null));
        assertThat(store.purgeBefore(Instant.now().minus(java.time.Duration.ofDays(30)))).isEqualTo(1);
        FileInboxStore again = new FileInboxStore(dir, 1000);
        assertThat(again.list("keeper", null, false, 10, 0)).isEmpty();
    }

    @Test
    void outboxFollowsTheContractAndSurvivesARestart() throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("collab-outbox"));
        CollabStoreChecks.outbox(new FileOutboxStore(dir));
        FileOutboxStore again = new FileOutboxStore(dir);
        OutboxItem n = again.add(OutboxItem.pending("email", "ravi", "share", "sh_9", Instant.now()));
        assertThat(new FileOutboxStore(dir).find(n.seq())).isPresent();
        assertThat(n.seq()).isGreaterThan(3);
    }

    @Test
    void threadsFollowTheContractAndSurviveARestart() throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("collab-threads"));
        CollabStoreChecks.threads(new FileThreadStore(dir));
        FileThreadStore again = new FileThreadStore(dir);
        CommentThread t = again.page(null, 100_000).stream().filter(x -> again.chain(x.id()).size() == 4).findFirst().orElseThrow();
        assertThat(HashChain.verify(t.id(), again.chain(t.id()))).isNull();
        assertThat(again.chain(t.id())).hasSize(4);
    }

    @Test
    void removalAndHoldsFollowTheContractAndSurviveARestart() throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("collab-removal"));
        FileThreadStore threads = new FileThreadStore(dir);
        CollabStoreChecks.removal(threads, new FileShareStore(dir));
        CollabStoreChecks.holds(new FileHoldStore(dir));
        assertThat(new FileHoldStore(dir).list(false)).hasSize(2);
        FileThreadStore again = new FileThreadStore(dir);
        assertThat(again.page(null, 100)).hasSize(1);
        assertThat(again.comments(again.page(null, 1).get(0).id())).hasSize(1);
        assertThat(new FileShareStore(dir).page(null, 100)).hasSize(1);
    }

    @Test
    void whatWasWrittenIsThereAfterARestart() throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("collab-restart"));
        FileShareStore shares = new FileShareStore(dir);
        FileInboxStore inbox = new FileInboxStore(dir, 1000);
        Share s = new Share(Ulid.next("sh_"), "ann", Instant.now(), "trade", "MX-1", null, null,
                new Pin(null, true, Instant.now(), 5, null), "hello", List.of(), "in-app", null, null).signed();
        shares.save(s, List.of(new Recipient("user:ravi", "ravi", Recipient.NOTIFIED, null)));
        shares.markOpened(s.id(), "ravi", Instant.now());
        Notice n = inbox.add(new Notice(0, "ravi", Instant.now(), "share", "trade", "MX-1", null, s.id(), null, null, "ann", null));
        inbox.markRead("ravi", List.of(n.seq()), Instant.now());
        inbox.add(new Notice(0, "ravi", Instant.now(), "share", "trade", "MX-2", null, null, null, null, "ann", null));

        FileShareStore shares2 = new FileShareStore(dir);
        FileInboxStore inbox2 = new FileInboxStore(dir, 1000);
        assertThat(shares2.find(s.id())).contains(s);
        assertThat(shares2.recipients(s.id()).get(0).openedAt()).isNotNull();
        assertThat(inbox2.unread("ravi")).isEqualTo(1);
        assertThat(inbox2.maxSeq()).isEqualTo(2);
        assertThat(inbox2.add(new Notice(0, "ravi", Instant.now(), "share", "trade", "MX-3", null, null, null, null, "ann", null)).seq())
                .isEqualTo(3);
    }

    @Test
    void aFileStoreIsRefusedBesideASharedDatabase() {
        CollabProperties file = new CollabProperties(null, "file", null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null);
        IdentityProperties postgres = new IdentityProperties(null, null, null, null, null, null, null, null, null, null, null, null, null,
                "jdbc:postgresql://db.invalid/x", null, null, null, null);
        assertThat(file.jpa()).isFalse();
        assertThatThrownBy(() -> com.ash.drishtiplatform.framework.identity.IdentityConfiguration.requireSingleServerForFiles(file, postgres))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("shared database");
    }

    @Test
    void inboxNeverReusesASequenceNumberAfterPurgingTheNewestRows() throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("collab-inbox-hw"));
        FileInboxStore store = new FileInboxStore(dir, 1000);
        Instant old = Instant.now().minus(java.time.Duration.ofDays(90));
        long last = 0;
        for (int i = 0; i < 3; i++) {
            last = store.add(new Notice(0, "u", old, "share", "trade", "MX-" + i, null, null, null, null, "ann", null)).seq();
        }
        assertThat(store.purgeBefore(Instant.now())).isEqualTo(3);
        FileInboxStore again = new FileInboxStore(dir, 1000);
        Notice n = again.add(new Notice(0, "u", Instant.now(), "share", "trade", "MX-9", null, null, null, null, "ann", null));
        assertThat(n.seq()).isGreaterThan(last);
    }

    @Test
    void outboxNeverReusesASequenceNumberAfterPurgingSentRows() throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("collab-outbox-hw"));
        FileOutboxStore store = new FileOutboxStore(dir);
        OutboxItem a = store.add(OutboxItem.pending("email", "ravi", "share", "sh_1", Instant.now()));
        store.sent(a.seq(), Instant.now().minusSeconds(100));
        assertThat(store.purgeSent(Instant.now())).isEqualTo(1);
        OutboxItem b = new FileOutboxStore(dir).add(OutboxItem.pending("email", "ravi", "share", "sh_2", Instant.now()));
        assertThat(b.seq()).isGreaterThan(a.seq());
    }
}
