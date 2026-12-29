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

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The overlay layer reads "today" from the business dates (a fixed today holds), never from the wall clock. */
@Tag("kernel")
class EditLayerTodayTest {

    @TempDir
    Path dir;
    private HikariDataSource ds;

    @AfterEach
    void close() {
        if (ds != null) {
            ds.close();
        }
    }

    @Test
    void aLiveReadShowsTheOverlaysOfTheBusinessTodayNotOfTheWallClock() throws Exception {
        ds = EditTestDb.sqlite(dir);
        EditRecords records = new EditRecords(ds);
        try (Connection c = ds.getConnection()) {
            records.overlay(c, new EditRecords.Overlay("chg-1", "$.NOTIONAL", "trade", "MX-1", 2, 1, LocalDate.of(2026, 11, 6), null,
                    EditRecords.ACTIVE, "asha", Instant.now()));
        }
        AtomicReference<LocalDate> today = new AtomicReference<>(LocalDate.of(2026, 11, 5));
        EditLayer layer = new EditLayer(records, true, today::get);
        EntityRef ref = EntityRef.of("trade", "MX-1");
        EntityDocument doc = new EntityDocument(ref, DataNode.of(Map.of("NOTIONAL", 1)), null);

        assertThat(layer.apply(doc, AsOf.LATEST).data().get("NOTIONAL").asDouble()).as("the change of 11-06 is not on the page of a fixed today 11-05").isEqualTo(1.0);
        assertThat(layer.note(ref, null)).isNull();

        today.set(LocalDate.of(2026, 11, 6));
        assertThat(layer.apply(doc, AsOf.LATEST).data().get("NOTIONAL").asDouble()).isEqualTo(2.0);
        assertThat(layer.note(ref, null)).contains("chg-1");
    }

    /** "How this view was built" names every correction laid over the record: change id, fields, who made it, who approved it and when. */
    @Test
    void theNoteNamesTheChangesTheirApproversAndWhen() throws Exception {
        ds = EditTestDb.sqlite(dir);
        EditRecords records = new EditRecords(ds);
        Instant applied = Instant.parse("2026-11-06T10:00:00Z");
        Instant approved = Instant.parse("2026-11-06T09:59:00Z");
        try (Connection c = ds.getConnection()) {
            records.overlay(c, new EditRecords.Overlay("chg-1", "$.NOTIONAL", "trade", "MX-1", 2, 1, LocalDate.of(2026, 11, 6), null,
                    EditRecords.ACTIVE, "asha", applied));
            records.owned(c, new EditRecords.Owned("trade", "MX-1", "$.COMMENT", "checked", "chg-2", "ravi", applied));
        }
        EditLayer layer = new EditLayer(records, true, () -> LocalDate.of(2026, 11, 6));
        Change one = new Change("chg-1", "trade:MX-1", "trade", "MX-1", LocalDate.of(2026, 11, 6), java.util.List.of(), null, "overlay", null, null,
                Map.of(), "typo", "asha", applied, 1, Map.of(), false, java.util.List.of(new Change.Approval("kim", approved)));
        layer.changes(id -> "chg-1".equals(id) ? java.util.Optional.of(one) : java.util.Optional.empty());
        String note = layer.note(EntityRef.of("trade", "MX-1"), null);
        assertThat(note).startsWith("2 fields edited here (overlays and owned values): ")
                .contains("chg-1 (NOTIONAL; by asha; approved by kim at 2026-11-06T09:59:00Z; applied 2026-11-06T10:00:00Z)")
                .contains("chg-2 (COMMENT; by ravi; applied 2026-11-06T10:00:00Z)");
        assertThat(note.substring(note.indexOf("chg-2"))).doesNotContain("approved by");    // a change the log no longer holds: no approvers named
    }
}
