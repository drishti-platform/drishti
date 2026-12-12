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
package com.ash.drishtiplatform.framework.server.pivot;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.analytics.preview.PivotProvider;
import com.ash.drishtiplatform.engines.analytics.sql.DuckDbExecutor;
import com.ash.drishtiplatform.engines.analytics.sql.TabularSource;
import com.ash.drishtiplatform.framework.server.analytics.host.pivot.StagedRows;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Staged tables are named by SHA-256 over scope, source and version and are reused only for the key they were staged for (G3 F1): two people whose
 * keys collide in a 32-bit {@code String.hashCode} (the names here are crafted to) never read each other's rows.
 */
@Tag("kernel")
class StagedRowsCollisionTest {

    private static final List<PivotProvider.Field> FIELDS = List.of(new PivotProvider.Field("V", "string", "v", "", ""));

    @Test
    void craftedHashCodeCollisionsGetDifferentNames() {
        // "Aa" and "BB" (and so "personal:1:Aa|x" style keys built on them) share String.hashCode
        String a = "personal:2:Aa|table:personal:sales|v1";
        String b = "personal:2:BB|table:personal:sales|v1";
        assertThat(a.hashCode()).isEqualTo(b.hashCode());
        assertThat(StagedRows.name("vt_", a)).isNotEqualTo(StagedRows.name("vt_", b)).startsWith("vt_").hasSize(3 + 32).matches("vt_[0-9a-f]{32}");
        assertThat(StagedRows.name("vt_", a)).isEqualTo(StagedRows.name("vt_", a));
    }

    @Test
    void aStagedTableIsReusedOnlyForItsOwnKey() {
        DuckDbExecutor e = new DuckDbExecutor(DuckDbExecutor.Settings.small());
        try {
            StagedRows staged = new StagedRows(8);
            String name = "vt_forced_same_name";
            TabularSource.Relation alice = staged.relation(e, name, "personal:5:alice|sales|v1", FIELDS, List.of(0), List.of(List.of("ALICE-ROW")));
            assertThat(rows(e, alice)).containsExactly("ALICE-ROW");
            // the same key reuses what is staged: its rows are not read again
            staged.relation(e, name, "personal:5:alice|sales|v1", FIELDS, List.of(0), () -> {
                throw new AssertionError("the same key must reuse the staged table");
            });
            // another key under the same name (a crafted collision) is staged afresh, never served alice's rows
            TabularSource.Relation bob = staged.relation(e, name, "personal:3:bob|sales|v1", FIELDS, List.of(0), List.of(List.of("BOB-ROW")));
            assertThat(rows(e, bob)).containsExactly("BOB-ROW");
        } finally {
            e.close();
        }
    }

    private static List<String> rows(DuckDbExecutor e, TabularSource.Relation r) {
        return e.query("SELECT \"V\" FROM " + r.from() + " ORDER BY 1", List.of(), rs -> {
            java.util.ArrayList<String> out = new java.util.ArrayList<>();
            while (rs.next()) {
                out.add(rs.getString(1));
            }
            return out;
        });
    }
}
