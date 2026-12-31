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
package com.ash.drishtiplatform.framework.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.identity.content.ContentStore;
import com.ash.drishtiplatform.framework.identity.content.FileContentStore;
import com.ash.drishtiplatform.framework.identity.db.EmbedAppEntity;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/** Embed apps, pack switches and the audit trail in the content store (DATA_ARCHITECTURE.md › The content store: user content every node reaches, section 9): two nodes on one filesystem root. */
@Tag("kernel")
class ContentAdminDataTest {

    @TempDir
    Path tmp;

    private Path root;

    @BeforeEach
    void setUp() throws Exception {
        Path dir = tmp.toAbsolutePath();
        root = dir.resolve("fstore");
    }

    private ContentStore node() {
        return new FileContentStore(root);
    }

    private static final AuditLog NO_AUDIT = new AuditLog() {
        @Override
        public void recordAllOrThrow(java.util.List<com.ash.drishtiplatform.framework.identity.AuditLog.Event> events) {
            recordAll(events);
        }

        @Override
        public void record(String actor, String action, String subject, String detail) {}

        @Override
        public List<Event> recent(int limit, String subject) {
            return List.of();
        }
    };

    @SuppressWarnings("unchecked")
    private static TransactionTemplate tx() {
        TransactionTemplate tx = mock(TransactionTemplate.class);
        when(tx.execute(any())).thenAnswer(inv -> ((TransactionCallback<Object>) inv.getArgument(0)).doInTransaction(null));
        return tx;
    }

    @Test
    void theAuditTrailMergesBothNodesAndShowsTampering() {
        ContentAuditLog a = new ContentAuditLog(node(), "node-a");
        ContentAuditLog b = new ContentAuditLog(node(), "node-b");
        a.record("ann", "login", "ann", "1");
        b.record("bob", "login", "bob", "2");
        a.record("ann", "user-created", "bob", "3");
        b.record("bob", "logout", "bob", "4");
        assertThat(new ContentAuditLog(node(), "node-c").recent(10, null)).extracting(AuditLog.Event::detail).containsExactly("4", "3", "2", "1");
        assertThat(a.recent(10, "bob")).extracting(AuditLog.Event::detail).containsExactly("4", "3", "2");
        assertThat(a.verify(10)).isEmpty();

        ContentStore raw = node();
        String seg = raw.list("audit/").stream().filter(k -> k.contains("node-a")).findFirst().orElseThrow();
        String text = raw.get(seg).orElseThrow().text();
        raw.putLatest(seg, text.replace("user-created", "user-deleted").getBytes(StandardCharsets.UTF_8));
        assertThat(b.verify(10)).anyMatch(p -> p.contains("node-a#2"));
        raw.putLatest(seg, text.substring(0, text.indexOf('\n') + 1).getBytes(StandardCharsets.UTF_8));
        assertThat(b.verify(10)).anyMatch(p -> p.contains("lost its newest lines"));
    }

    @Test
    void anEmbedAppEditedOnTwoNodesGivesOneConflict() {
        EmbedAppRows.Content a = new EmbedAppRows.Content(node());
        EmbedAppRows.Content b = new EmbedAppRows.Content(node());
        EmbedAppEntity e = new EmbedAppEntity();
        e.id = "portal";
        e.name = "Portal";
        e.createdAt = Instant.now();
        a.save(e);
        EmbedAppEntity onA = a.findById("portal").orElseThrow();
        EmbedAppEntity onB = b.findById("portal").orElseThrow();
        onB.name = "Portal B";
        b.save(onB);
        onA.name = "Portal A";
        assertThatThrownBy(() -> a.save(onA)).isInstanceOf(DrishtiException.class)
                .matches(x -> ((DrishtiException) x).errorCode() == ErrorCode.CONTENT_CONFLICT);
        assertThat(a.findById("portal").orElseThrow().name).isEqualTo("Portal B");
        assertThat(b.findAll()).hasSize(1);
    }
}
