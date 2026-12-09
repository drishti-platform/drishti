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

import com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * The switch ledger read before the server's context exists (i9b lane C, S-T5 at the database level): rows written by
 * {@link SwitchLedger} read back the same with plain JDBC, while the server holds the database open and after it closed it; a missing
 * file is an empty ledger and is not created; a reset row has no opinion; a database that cannot be read fails in words.
 */
@Tag("kernel")
class SwitchLedgerReaderTest {

    @TempDir
    Path tmp;

    @Test
    void rowsTheLedgerWritesReadBackTheSameWhileTheServerRunsAndAfterIt() {
        Path db = tmp.resolve("identity/drishti.db");
        List<SwitchLedger.Entry> made;
        ConfigurableApplicationContext ctx = LedgerContexts.open(db, tmp);
        try {
            SwitchLedger ledger = ctx.getBean(SwitchLedger.class);
            made = ledger.set(List.of(new SwitchLedger.Change(SwitchLedger.PACK, "alpha", false),
                    new SwitchLedger.Change(SwitchLedger.COMMAND, "FRTB", true)), "quarter end", "ann");
            SwitchSnapshot live = SwitchLedgerReader.read("jdbc:sqlite:" + db, "", "", "n-0123456789");
            assertThat(live.entries()).as("read while the server holds the database open (WAL)").hasSize(2);
            same(live, made);
        } finally {
            ctx.close();
        }
        SwitchSnapshot after = SwitchLedgerReader.read("jdbc:sqlite:" + db, "", "", "n-0123456789");
        assertThat(after.node()).isEqualTo("n-0123456789");
        assertThat(after.where()).isEqualTo(db.toString());
        same(after, made);
    }

    private static void same(SwitchSnapshot read, List<SwitchLedger.Entry> made) {
        for (SwitchLedger.Entry m : made) {
            SwitchSnapshot.Entry r = read.entries().stream().filter(e -> e.key().equals(m.key())).findFirst().orElseThrow();
            assertThat(r.on()).isEqualTo(m.on());
            assertThat(r.stamp()).isEqualTo(m.stamp());
            assertThat(r.origin()).isEqualTo(m.node());
            assertThat(r.actor()).isEqualTo("ann");
            assertThat(r.reason()).isEqualTo("quarter end");
            assertThat(r.at()).as("the time the change was made, to the millisecond the database keeps").isEqualTo(m.at().truncatedTo(ChronoUnit.MILLIS));
        }
    }

    @Test
    void aMissingFileIsAnEmptyLedgerAndIsNeverCreated() {
        Path db = tmp.resolve("fresh/identity/drishti.db");
        SwitchSnapshot s = SwitchLedgerReader.read("jdbc:sqlite:" + db, "", "", "n-0123456789");
        assertThat(s.entries()).isEmpty();
        assertThat(db).doesNotExist();
        assertThat(db.getParent()).doesNotExist();
    }

    @Test
    void aDatabaseWithoutTheTableIsAnEmptyLedgerAndIsNotWritten() throws Exception {
        Path db = tmp.resolve("other.db");
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db); Statement s = c.createStatement()) {
            s.execute("CREATE TABLE something (id INTEGER)");
        }
        long size = Files.size(db);
        assertThat(SwitchLedgerReader.read("jdbc:sqlite:" + db, "", "", "").entries()).isEmpty();
        assertThat(Files.size(db)).isEqualTo(size);
    }

    @Test
    void aResetRowHasNoOpinionAndOtherScopesAndNodesAreKept() throws Exception {
        Path db = tmp.resolve("identity/drishti.db");
        LedgerContexts.open(db, tmp).close();                                          // the schema, as the server makes it
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + db); Statement s = c.createStatement()) {
            long t = Instant.parse("2026-11-30T10:00:00Z").toEpochMilli();
            s.execute("INSERT INTO drishti_switch VALUES ('module:sample-pack:*','module','sample-pack','*',0,'','ann'," + (t << 16) + ",'n-a'," + t + ")");
            s.execute("INSERT INTO drishti_switch VALUES ('module:credit:*','module','credit','*',-1,'reset','ann'," + (t << 16) + ",'n-a'," + t + ")");
            s.execute("INSERT INTO drishti_switch VALUES ('engine:blas:n-0123456789','engine','blas','n-0123456789',0,'','ann',"
                    + (t << 16) + ",'n-a'," + t + ")");
            s.execute("INSERT INTO drishti_switch VALUES ('engine:blas:n-bbbbbbbbbb','engine','blas','n-bbbbbbbbbb',1,'','ann',"
                    + (t << 16) + ",'n-a'," + t + ")");
        }
        SwitchSnapshot s = SwitchLedgerReader.read("jdbc:sqlite:" + db, "", "", "n-0123456789");
        assertThat(s.module("sample-pack")).isFalse();
        assertThat(s.all(SwitchSnapshot.MODULE, "credit")).get().extracting(SwitchSnapshot.Entry::reset).isEqualTo(true);
        assertThat(s.module("credit")).isNull();
        assertThat(s.engine("blas")).as("this node's entry, not the other node's").isFalse();
        assertThat(s.entries()).hasSize(4);
    }

    @Test
    void aDatabaseThatCannotBeReadFailsInWordsAndNeverShowsThePassword() {
        assertThatThrownBy(() -> SwitchLedgerReader.read("jdbc:postgresql://127.0.0.1:1/drishti?password=hunter2", "drishti", "hunter2", "n-0123456789"))
                .isInstanceOf(SwitchLedgerReader.Unreadable.class)
                .hasMessageContaining("the switch ledger in jdbc:postgresql://127.0.0.1:1/drishti cannot be read")
                .hasMessageContaining("does not start on the switch files")
                .hasMessageNotContaining("hunter2");
    }

    @Test
    void theEnabledColumnReadsEveryWayADriverGivesIt() {
        assertThat(SwitchLedgerReader.enabled(1)).isTrue();
        assertThat(SwitchLedgerReader.enabled(0L)).isFalse();
        assertThat(SwitchLedgerReader.enabled(-1)).isNull();
        assertThat(SwitchLedgerReader.enabled(Boolean.FALSE)).isFalse();
        assertThat(SwitchLedgerReader.enabled("t")).isTrue();
        assertThat(SwitchLedgerReader.where("jdbc:postgresql://u:p@db:5432/x?ssl=true")).isEqualTo("jdbc:postgresql://db:5432/x");
    }
}
