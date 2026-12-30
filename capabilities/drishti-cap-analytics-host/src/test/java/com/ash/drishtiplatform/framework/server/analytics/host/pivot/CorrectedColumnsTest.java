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
package com.ash.drishtiplatform.framework.server.analytics.host.pivot;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.engines.analytics.sql.DuckDbExecutor;
import com.ash.drishtiplatform.framework.engine.source.Overrides;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Review 4.2: write-back's corrections laid over the pivot's direct lake route keep every column's type (a date stays a date, a boolean a
 * boolean, a BIGINT or DECIMAL total its own type) and are joined as one values table, so many corrected records do not grow the SQL by a
 * branch per record per column.
 */
@Tag("kernel")
class CorrectedColumnsTest {

    @TempDir
    Path dir;
    private DuckDbExecutor duck;
    private String from;

    private static final List<CorrectedColumns.Col> COLS = List.of(new CorrectedColumns.Col("TRADE_ID", "id"),
            new CorrectedColumns.Col("NOTIONAL", "NOTIONAL"), new CorrectedColumns.Col("AMOUNT", "AMOUNT"), new CorrectedColumns.Col("TRADE_DATE", "TRADE_DATE"),
            new CorrectedColumns.Col("ACTIVE", "ACTIVE"), new CorrectedColumns.Col("BOOK", "BOOK"));

    @BeforeEach
    void files() {
        duck = new DuckDbExecutor(new DuckDbExecutor.Settings(1, 1, 256, null));
        Path file = dir.resolve("part-0.parquet");
        duck.execute("COPY (SELECT 'T' || i AS id, CAST(i * 100 AS BIGINT) AS NOTIONAL, CAST(i * 1.25 AS DECIMAL(18,2)) AS AMOUNT, "
                + "DATE '2026-12-01' + CAST(i AS INTEGER) AS TRADE_DATE, i % 2 = 0 AS ACTIVE, 'RATES' AS BOOK FROM range(1, 2001) t(i)) TO '"
                + file.toString().replace("'", "''") + "' (FORMAT PARQUET)");
        from = "read_parquet(['" + file.toString().replace("'", "''") + "'], union_by_name = true)";
    }

    @AfterEach
    void close() {
        if (duck != null) {
            duck.close();
        }
    }

    private Map<String, Object> row(String sql, String id) {
        return duck.query("SELECT \"NOTIONAL\", typeof(\"NOTIONAL\"), CAST(\"AMOUNT\" AS VARCHAR), typeof(\"AMOUNT\"), CAST(\"TRADE_DATE\" AS VARCHAR), "
                + "typeof(\"TRADE_DATE\"), \"ACTIVE\", typeof(\"ACTIVE\"), \"BOOK\" FROM " + sql + " r WHERE \"TRADE_ID\" = ?", List.of(id), rs -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    if (rs.next()) {
                        m.put("NOTIONAL", rs.getObject(1));
                        m.put("NOTIONAL_TYPE", rs.getString(2));
                        m.put("AMOUNT", rs.getString(3));
                        m.put("AMOUNT_TYPE", rs.getString(4));
                        m.put("TRADE_DATE", rs.getString(5));
                        m.put("TRADE_DATE_TYPE", rs.getString(6));
                        m.put("ACTIVE", rs.getObject(7));
                        m.put("ACTIVE_TYPE", rs.getString(8));
                        m.put("BOOK", rs.getString(9));
                    }
                    return m;
                });
    }

    private String relation(Overrides laid) {
        List<CorrectedColumns.Col> fixed = CorrectedColumns.corrected(COLS, "TRADE_ID", laid);
        return CorrectedColumns.select(COLS, "TRADE_ID", "id", from, laid, CorrectedColumns.types(duck, fixed, from));
    }

    @Test
    void everyCorrectedColumnKeepsItsTypeAndOnlyTheCorrectedRecordChanges() {
        Map<String, Map<String, Object>> v = new HashMap<>();
        v.put("T2", Map.of("NOTIONAL", 250.0, "AMOUNT", 12.5, "TRADE_DATE", "2026-12-25", "ACTIVE", false, "BOOK", "CREDIT"));
        Map<String, Object> nulls = new HashMap<>();
        nulls.put("AMOUNT", null);                                        // a correction to no value
        v.put("T3", nulls);
        String sql = relation(new Overrides(v, new TreeSet<>(Set.of("chg-1")), "2-x"));

        Map<String, Object> t2 = row(sql, "T2");
        assertThat(t2).containsEntry("NOTIONAL_TYPE", "BIGINT").containsEntry("AMOUNT_TYPE", "DECIMAL(18,2)").containsEntry("TRADE_DATE_TYPE", "DATE")
                .containsEntry("ACTIVE_TYPE", "BOOLEAN");
        assertThat(((Number) t2.get("NOTIONAL")).longValue()).isEqualTo(250L);
        assertThat(t2).containsEntry("AMOUNT", "12.50").containsEntry("TRADE_DATE", "2026-12-25").containsEntry("ACTIVE", false).containsEntry("BOOK", "CREDIT");

        Map<String, Object> t3 = row(sql, "T3");
        assertThat(t3.get("AMOUNT")).isNull();
        assertThat(((Number) t3.get("NOTIONAL")).longValue()).isEqualTo(300L);       // not corrected: the source's value
        Map<String, Object> t4 = row(sql, "T4");
        assertThat(t4).containsEntry("AMOUNT", "5.00").containsEntry("TRADE_DATE", "2026-12-05").containsEntry("ACTIVE", true).containsEntry("BOOK", "RATES");

        // the same types with no correction at all
        Map<String, Object> plain = row(relation(Overrides.NONE), "T2");
        assertThat(plain).containsEntry("NOTIONAL_TYPE", "BIGINT").containsEntry("AMOUNT_TYPE", "DECIMAL(18,2)").containsEntry("TRADE_DATE_TYPE", "DATE")
                .containsEntry("ACTIVE_TYPE", "BOOLEAN");
        long rows = duck.query("SELECT count(*) FROM " + sql + " r", List.of(), rs -> rs.next() ? rs.getLong(1) : -1L);
        assertThat(rows).as("the join adds or drops no row").isEqualTo(2000L);
    }

    @Test
    void manyCorrectedRecordsAreOneJoinedValuesTableNotABranchEach() {
        Map<String, Map<String, Object>> v = new HashMap<>();
        for (int i = 1; i <= 1500; i++) {
            v.put("T" + i, Map.of("NOTIONAL", (double) i));
        }
        String sql = relation(new Overrides(v, new TreeSet<>(Set.of("chg-2")), "1500-y"));
        assertThat(sql).doesNotContain("WHEN 'T").contains("LEFT JOIN (VALUES ");
        long total = duck.query("SELECT sum(\"NOTIONAL\") FROM " + sql + " r", List.of(), rs -> rs.next() ? rs.getLong(1) : -1L);
        long expected = 0;
        for (int i = 1; i <= 2000; i++) {
            expected += i <= 1500 ? i : i * 100L;
        }
        assertThat(total).isEqualTo(expected);
    }
}
