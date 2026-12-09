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

import com.ash.drishtiplatform.framework.identity.db.IdentityRepositories;
import com.ash.drishtiplatform.framework.identity.db.OverrideEntity;
import com.ash.drishtiplatform.framework.identity.db.OverrideLogEntity;
import com.ash.drishtiplatform.framework.identity.db.SwitchEntity;
import com.ash.drishtiplatform.framework.identity.db.SwitchLogEntity;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * i9f hyphen retirement: a database of an earlier release holds module rows under hyphen ids. The ledgers read them as the current ids and
 * write them back in the new form once; no schema file changes and there is no migration step (ModuleIdMap).
 */
@Tag("kernel")
class ModuleIdRenameStoresTest {

    @TempDir
    Path tmp;

    @Test
    void theSwitchLedgerReadsAnOldModuleRowAsTheNewIdAndWritesItBackOnce() {
        ConfigurableApplicationContext ctx = LedgerContexts.open(tmp.resolve("identity/drishti.db"), tmp);
        try {
            IdentityRepositories.Switches rows = ctx.getBean(IdentityRepositories.Switches.class);
            IdentityRepositories.SwitchLog log = ctx.getBean(IdentityRepositories.SwitchLog.class);
            TransactionTemplate tx = ctx.getBean(TransactionTemplate.class);
            long t = Instant.parse("2026-12-01T10:00:00Z").toEpochMilli() << 16;
            tx.executeWithoutResult(s -> {
                rows.save(switchRow("module:market-data:*", "market-data", "*", false, t, "n1"));                  // the module switched off
                rows.save(switchRow("module:market-data:role:trader", "market-data", "role:trader", true, t + 1, "n1"));
                rows.save(switchRow("module:market_data:role:risk", "market_data", "role:risk", true, t + 2, "n1"));  // a row already new
                rows.save(switchRow("connector:market-data:*", "market-data", "*", false, t + 3, "n1"));            // not a module: untouched
                SwitchLogEntity l = new SwitchLogEntity();
                l.scope = "module";
                l.name = "market-data";
                l.grantee = "*";
                l.enabled = false;
                l.stamp = t;
                l.node = "n1";
                l.at = Instant.parse("2026-12-01T10:00:00Z");
                l.appliedAt = l.at;
                log.save(l);
            });

            SwitchLedger ledger = new SwitchLedger(rows, log, tx, "n1", null);
            assertThat(ledger.on("module", "market_data")).as("the old row says off").isFalse();
            assertThat(ledger.on("module", "market-data")).as("asking by the old id finds the same row").isFalse();
            assertThat(ledger.find("module", "market_data", "role:trader")).get().extracting(SwitchLedger.Entry::on).isEqualTo(true);
            assertThat(ledger.find("module", "market_data", "role:risk")).isPresent();
            assertThat(ledger.on("connector", "market-data")).as("a connector row keeps its name").isFalse();

            // the database now holds the new form: no old row, the log follows
            assertThat(rows.findAll()).extracting(e -> e.id).containsExactlyInAnyOrder("module:market_data:*", "module:market_data:role:trader",
                    "module:market_data:role:risk", "connector:market-data:*");
            assertThat(log.findAll()).extracting(e -> e.name).containsExactly("market_data");
            assertThat(ledger.history("module", "market_data", 10)).hasSize(1);

            // a restart reads the same, and a new write by the old id lands on the new row
            SwitchLedger again = new SwitchLedger(rows, log, tx, "n1", null);
            assertThat(again.hash()).isEqualTo(ledger.hash());
            again.set(List.of(new SwitchLedger.Change("module", "market-data", true)), "back on", "ann");
            assertThat(rows.findAll()).extracting(e -> e.id).doesNotContain("module:market-data:*");
            assertThat(again.on("module", "market_data")).isTrue();
        } finally {
            ctx.close();
        }
    }

    @Test
    void whenAnOldAndANewRowExistTheNewerStampWins() {
        ConfigurableApplicationContext ctx = LedgerContexts.open(tmp.resolve("identity2/drishti.db"), tmp);
        try {
            IdentityRepositories.Switches rows = ctx.getBean(IdentityRepositories.Switches.class);
            IdentityRepositories.SwitchLog log = ctx.getBean(IdentityRepositories.SwitchLog.class);
            TransactionTemplate tx = ctx.getBean(TransactionTemplate.class);
            long t = Instant.parse("2026-12-01T10:00:00Z").toEpochMilli() << 16;
            tx.executeWithoutResult(s -> {
                rows.save(switchRow("module:external-data:*", "external-data", "*", false, t + 9, "n1"));           // the newer one is the old row
                rows.save(switchRow("module:external_data:*", "external_data", "*", true, t, "n1"));
            });
            SwitchLedger ledger = new SwitchLedger(rows, log, tx, "n1", null);
            assertThat(ledger.on("module", "external_data")).isFalse();
            assertThat(rows.findAll()).extracting(e -> e.id).containsExactly("module:external_data:*");
            assertThat(rows.findById("module:external_data:*").orElseThrow().enabled).isFalse();
        } finally {
            ctx.close();
        }
    }

    @Test
    void aPeerOnTheOldReleaseSendsAnOldIdAndItIsMerged() {
        ConfigurableApplicationContext ctx = LedgerContexts.open(tmp.resolve("identity3/drishti.db"), tmp);
        try {
            SwitchLedger a = ctx.getBean(SwitchLedger.class);
            long t = Instant.parse("2026-12-01T10:00:00Z").toEpochMilli() << 16;
            SwitchLedger.Entry old = new SwitchLedger.Entry("module", "news-and-events", "*", false, "", "ann", t, "n-bbbbbbbbbb", null);
            assertThat(old.name()).isEqualTo("news_and_events");
            assertThat(a.merge(List.of(old))).hasSize(1);
            assertThat(a.on("module", "news_and_events")).isFalse();
        } finally {
            ctx.close();
        }
    }

    @Test
    void theModuleSetRowsAreReadAsTheNewIdWithTheirDocumentAndRevisionLog() {
        ConfigurableApplicationContext ctx = LedgerContexts.open(tmp.resolve("identity4/drishti.db"), tmp);
        try {
            IdentityRepositories.Overrides rows = ctx.getBean(IdentityRepositories.Overrides.class);
            IdentityRepositories.OverrideLog log = ctx.getBean(IdentityRepositories.OverrideLog.class);
            TransactionTemplate tx = ctx.getBean(TransactionTemplate.class);
            tx.executeWithoutResult(s -> {
                OverrideEntity e = new OverrideEntity();
                e.scope = "module";
                e.name = "reference-data";
                e.document = "{\"id\":\"reference-data\",\"version\":\"1.0.0\",\"state\":\"active\"}";
                e.version = 1;
                e.stamp = 7L << 16;
                e.node = "n1";
                e.updatedAt = Instant.parse("2026-12-01T10:00:00Z");
                rows.save(e);
                OverrideEntity connector = new OverrideEntity();
                connector.scope = "connector";
                connector.name = "reference-data";
                connector.document = "x";
                connector.stamp = 1;
                connector.updatedAt = e.updatedAt;
                rows.save(connector);
                OverrideLogEntity l = new OverrideLogEntity();
                l.scope = "module";
                l.name = "reference-data";
                l.document = e.document;
                l.version = 1;
                l.stamp = e.stamp;
                l.node = "n1";
                l.at = e.updatedAt;
                log.save(l);
            });
            OverrideStore store = OverrideStore.jpa(rows, log, tx, "n1", null, 10);
            assertThat(store.find("module", "reference_data")).isPresent();
            assertThat(store.find("module", "reference-data")).as("by the old id too").isPresent();
            assertThat(store.find("module", "reference_data").orElseThrow().document()).contains("\"id\":\"reference_data\"");
            assertThat(store.find("connector", "reference-data")).as("a connector override keeps its name").isPresent();
            assertThat(rows.findAll()).extracting(r -> r.scope + ":" + r.name).containsExactlyInAnyOrder("module:reference_data", "connector:reference-data");
            assertThat(log.findAll()).extracting(r -> r.name).containsExactly("reference_data");
            assertThat(store.history("module", "reference_data")).hasSize(1);
        } finally {
            ctx.close();
        }
    }

    /** A template whose write transactions lose on the primary key, as the second of two nodes writing back at once does. */
    private static TransactionTemplate losing(ConfigurableApplicationContext ctx) {
        return new TransactionTemplate(ctx.getBean(org.springframework.transaction.PlatformTransactionManager.class)) {
            @Override
            public void executeWithoutResult(java.util.function.Consumer<org.springframework.transaction.TransactionStatus> action) {
                throw new org.springframework.dao.DataIntegrityViolationException("duplicate key (the other node wrote first)");
            }
        };
    }

    @Test
    void aLostWriteBackRaceDoesNotFailTheLedgerOrTheOverrideStore() {
        ConfigurableApplicationContext ctx = LedgerContexts.open(tmp.resolve("identity5/drishti.db"), tmp);
        try {
            IdentityRepositories.Switches rows = ctx.getBean(IdentityRepositories.Switches.class);
            IdentityRepositories.SwitchLog log = ctx.getBean(IdentityRepositories.SwitchLog.class);
            IdentityRepositories.Overrides orows = ctx.getBean(IdentityRepositories.Overrides.class);
            IdentityRepositories.OverrideLog olog = ctx.getBean(IdentityRepositories.OverrideLog.class);
            TransactionTemplate tx = ctx.getBean(TransactionTemplate.class);
            long t = Instant.parse("2026-12-01T10:00:00Z").toEpochMilli() << 16;
            tx.executeWithoutResult(s -> {
                rows.save(switchRow("module:market-data:*", "market-data", "*", false, t, "n1"));
                OverrideEntity e = new OverrideEntity();
                e.scope = "module";
                e.name = "reference-data";
                e.document = "{\"id\":\"reference-data\"}";
                e.version = 1;
                e.stamp = 7L << 16;
                e.node = "n1";
                e.updatedAt = Instant.parse("2026-12-01T10:00:00Z");
                orows.save(e);
            });
            TransactionTemplate lost = losing(ctx);
            SwitchLedger ledger = new SwitchLedger(rows, log, lost, "n1", null);
            assertThat(ledger.on("module", "market_data")).isFalse();
            OverrideStore store = OverrideStore.jpa(orows, olog, lost, "n1", null, 10);
            assertThat(store.find("module", "reference_data")).isPresent();
        } finally {
            ctx.close();
        }
    }

    private static SwitchEntity switchRow(String id, String name, String grantee, boolean on, long stamp, String node) {
        SwitchEntity e = new SwitchEntity();
        e.id = id;
        e.scope = id.substring(0, id.indexOf(':'));
        e.name = name;
        e.grantee = grantee;
        e.enabled = on;
        e.stamp = stamp;
        e.node = node;
        e.updatedAt = Instant.parse("2026-12-01T10:00:00Z");
        return e;
    }
}
