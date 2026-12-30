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
package com.ash.drishtiplatform.framework.server.edit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.zaxxer.hikari.HikariDataSource;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The cache of a record's overlays and owned values never outlives the transaction that writes them: the moment an apply commits (its
 * state "applied" is visible), every read shows the new value, before anyone calls {@link EditRecords#forget} (which the apply does
 * later, after it closed the draft and told the consoles); a read while the transaction is open is never kept.
 */
@Tag("kernel")
class EditRecordsCacheTest {

    @TempDir
    Path dir;
    private HikariDataSource ds;

    @AfterEach
    void close() {
        if (ds != null) {
            ds.close();
        }
    }

    private static EditRecords.Overlay overlay(String change, Object value) {
        return new EditRecords.Overlay(change, "$.NOTIONAL", "trade", "MX-1", value, new BigDecimal("28000000"), LocalDate.of(2026, 11, 6), null,
                EditRecords.ACTIVE, "tia", Instant.now());
    }

    @Test
    void aCommittedOverlayIsReadAtOnceNotTheCachedRecordFromBefore() throws Exception {
        ds = EditTestDb.sqlite(dir);
        EditLog log = new EditLog(ds);
        EditRecords records = new EditRecords(ds);
        try (Connection c = ds.getConnection()) {
            records.overlay(c, new EditRecords.Overlay("chg-0", "$.NOTIONAL", "trade", "MX-2", 1, 0, LocalDate.of(2026, 11, 6), null,
                    EditRecords.ACTIVE, "tia", Instant.now()));                            // the site has an overlay: reads use the cache
        }
        assertThat(records.overlays("trade", "MX-1")).as("read before: cached empty").isEmpty();
        assertThat(records.owned("trade", "MX-1")).isEmpty();

        log.tx(c -> {
            records.overlay(c, overlay("chg-1", new BigDecimal("28001250")));
            assertThat(records.overlays("trade", "MX-1")).as("not committed yet: another connection reads the record as it was").isEmpty();
            records.owned(c, new EditRecords.Owned("trade", "MX-1", "$.BOOK", "RATES-2", "chg-1", "tia", Instant.now()));
            return null;
        }, "apply chg-1");

        assertThat(records.overlays("trade", "MX-1")).as("committed: read at once, no forget needed").extracting(EditRecords.Overlay::value)
                .singleElement().satisfies(v -> assertThat(new BigDecimal(v.toString())).isEqualByComparingTo("28001250"));
        assertThat(records.owned("trade", "MX-1")).extracting(EditRecords.Owned::value).containsExactly("RATES-2");
    }

    @Test
    void aRolledBackWriteLeavesTheRecordAsItWasAndCachedAgain() throws Exception {
        ds = EditTestDb.sqlite(dir);
        EditLog log = new EditLog(ds);
        EditRecords records = new EditRecords(ds);
        log.tx(c -> {
            records.overlay(c, overlay("chg-1", 28_001_250));
            return null;
        }, "apply chg-1");
        assertThat(records.overlays("trade", "MX-1")).hasSize(1);
        assertThatThrownBy(() -> log.tx(c -> {
            records.overlay(c, new EditRecords.Overlay("chg-2", "$.NOTIONAL", "trade", "MX-1", 1, 28_001_250, LocalDate.of(2026, 11, 6), null,
                    EditRecords.ACTIVE, "tia", Instant.now()));
            throw new IllegalStateException("fenced");
        }, "apply chg-2")).hasMessageContaining("fenced");
        assertThat(records.overlays("trade", "MX-1")).extracting(EditRecords.Overlay::changeId).containsExactly("chg-1");
    }

    @Test
    void aWithdrawalIsReadAtOnce() throws Exception {
        ds = EditTestDb.sqlite(dir);
        EditLog log = new EditLog(ds);
        EditRecords records = new EditRecords(ds);
        log.tx(c -> {
            records.overlay(c, overlay("chg-1", 28_001_250));
            return null;
        }, "apply chg-1");
        assertThat(records.overlays("trade", "MX-1")).hasSize(1);
        log.tx(c -> {
            records.withdraw(c, "chg-1");
            return null;
        }, "withdraw chg-1");
        assertThat(records.overlays("trade", "MX-1")).as("the source's value shows again at once").isEmpty();
    }

    /**
     * Review 4.3, cluster-wide: a node that started on an empty database (nothing was ever written, so its reads skip the database) sees
     * another node's first correction: at once when that node's broadcast reaches it ({@link EditRecords#forget}), and within the 30 s
     * clean-up ({@link EditRecords#forgetAll}) when the broadcast was missed; the kind's revision, and so its data version, moves with it.
     */
    @Test
    void aNodeThatStartedEmptySeesAnotherNodesFirstCorrection() throws Exception {
        ds = EditTestDb.sqlite(dir);
        EditLog log = new EditLog(ds);
        EditRecords a = new EditRecords(ds);                     // two nodes over one Drishti database
        EditRecords b = new EditRecords(ds);
        EditRecords c = new EditRecords(ds);
        assertThat(b.any()).as("started empty").isFalse();
        EditLayer layerB = new EditLayer(b, true, () -> LocalDate.of(2026, 11, 6));
        assertThat(layerB.revision("trade")).isEmpty();

        log.tx(cn -> {
            a.overlay(cn, overlay("chg-1", 28_001_250));
            return null;
        }, "apply chg-1 on node a");
        String onA = new EditLayer(a, true, () -> LocalDate.of(2026, 11, 6)).revision("trade");
        assertThat(onA).isNotEmpty();

        // node b missed the broadcast: the clean-up probes the database again
        assertThat(b.any()).isFalse();
        b.forgetAll();
        assertThat(b.any()).isTrue();
        assertThat(layerB.revision("trade")).as("the same revision on every node").isEqualTo(onA);
        assertThat(layerB.overrides("trade", null, com.ash.drishtiplatform.api.AsOf.of(LocalDate.of(2026, 11, 6))).of("MX-1"))
                .containsKey("NOTIONAL");

        // node c is told by the broadcast (the record changed): it reads the database at once
        assertThat(c.any()).isFalse();
        c.forget("trade", "MX-1");
        assertThat(c.any()).isTrue();
        assertThat(c.overlays("trade", "MX-1")).hasSize(1);
        assertThat(new EditLayer(c, true, () -> LocalDate.of(2026, 11, 6)).revision("trade")).isEqualTo(onA);
    }
}
