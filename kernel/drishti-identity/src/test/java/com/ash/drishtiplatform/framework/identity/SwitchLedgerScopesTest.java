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

import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * S-T1 (i9b lane C), the part that needs no new ledger API: the scopes {@code module}, {@code engine} and {@code connector} store, merge
 * by stamp and hash like the others, and an engine entry for one node is kept apart from the entry for every node. Red until
 * {@link SwitchLedger#merge} takes the new scopes (today it drops every scope it does not know, in silence). The tombstone checks join
 * {@code SwitchLedgerChecks} when {@code Entry.on} becomes three-state, after i9a merges.
 */
@Tag("kernel")
class SwitchLedgerScopesTest {

    @TempDir
    Path tmp;

    @Test
    void theNewScopesMergeByStampAndHashAndANodeEntryIsKeptApartFromTheEntryForAll() {
        ConfigurableApplicationContext ctx = LedgerContexts.open(tmp.resolve("identity/drishti.db"), tmp);
        try {
            SwitchLedger a = ctx.getBean(SwitchLedger.class);
            long t = Instant.parse("2026-11-30T10:00:00Z").toEpochMilli() << 16;
            SwitchLedger.Entry module = new SwitchLedger.Entry("module", "market-risk", "*", false, "audit", "ann", t, "n-bbbbbbbbbb", null);
            SwitchLedger.Entry connector = new SwitchLedger.Entry("connector", "trades", "*", false, "", "ann", t + 1, "n-bbbbbbbbbb", null);
            SwitchLedger.Entry engineAll = new SwitchLedger.Entry("engine", "blas", "*", true, "", "ann", t + 2, "n-bbbbbbbbbb", null);
            SwitchLedger.Entry engineNode = new SwitchLedger.Entry("engine", "blas", "n-aaaaaaaaaa", false, "", "ann", t + 3, "n-bbbbbbbbbb", null);
            String before = a.hash();

            assertThat(a.merge(List.of(module, connector, engineAll, engineNode)))
                    .as("a peer's module, connector and engine entries are applied, not dropped")
                    .containsExactlyInAnyOrder(module, connector, engineAll, engineNode);
            assertThat(a.hash()).isNotEqualTo(before);
            assertThat(a.on("module", "market-risk")).isFalse();
            assertThat(a.on("connector", "trades")).isFalse();
            assertThat(a.on("engine", "blas")).as("the entry for every node").isTrue();
            assertThat(a.entries()).extracting(SwitchLedger.Entry::key).contains("engine:blas:*", "engine:blas:n-aaaaaaaaaa");

            SwitchLedger.Entry older = new SwitchLedger.Entry("module", "market-risk", "*", true, "", "bob", t - 1, "n-cccccccccc", null);
            assertThat(a.merge(List.of(older))).as("an older entry loses").isEmpty();

            SwitchLedger restarted = new SwitchLedger(ctx.getBean(com.ash.drishtiplatform.framework.identity.db.IdentityRepositories.Switches.class),
                    ctx.getBean(com.ash.drishtiplatform.framework.identity.db.IdentityRepositories.SwitchLog.class),
                    ctx.getBean(org.springframework.transaction.support.TransactionTemplate.class), "n-aaaaaaaaaa", null);
            assertThat(restarted.hash()).as("stored: a restart holds the same").isEqualTo(a.hash());
        } finally {
            ctx.close();
        }
    }

    @Test
    void aJobPauseIsStoredAndSpreadLikeTheOtherScopes() {
        ConfigurableApplicationContext ctx = LedgerContexts.open(tmp.resolve("identity/drishti.db"), tmp);
        try {
            SwitchLedger a = ctx.getBean(SwitchLedger.class);
            a.set(List.of(new SwitchLedger.Change(SwitchLedger.JOB, "host/inbox-purge", false)), "month end", "ann");
            assertThat(a.on(SwitchLedger.JOB, "host/inbox-purge")).isFalse();
            assertThat(a.find(SwitchLedger.JOB, "host/inbox-purge").orElseThrow().reason()).isEqualTo("month end");
            long t = Instant.parse("2027-11-30T10:00:00Z").toEpochMilli() << 16;
            SwitchLedger.Entry peer = new SwitchLedger.Entry("job", "banking/var-prewarm", "*", false, "", "bob", t, "n-bbbbbbbbbb", null);
            assertThat(a.merge(List.of(peer))).as("a peer's job pause is applied, not dropped").containsExactly(peer);
            assertThat(a.on(SwitchLedger.JOB, "banking/var-prewarm")).isFalse();
        } finally {
            ctx.close();
        }
    }
}
