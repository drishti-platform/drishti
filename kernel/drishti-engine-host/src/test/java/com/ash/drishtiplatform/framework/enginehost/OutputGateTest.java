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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.api.engine.Columns;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.Stamp;
import com.ash.drishtiplatform.api.engine.Status;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.TableSchema;
import com.ash.drishtiplatform.api.engine.Tables;
import com.ash.drishtiplatform.api.engine.host.AnswerSpill;
import com.ash.drishtiplatform.api.engine.host.KeptImages;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** E-D: the output gate over tables read in place: masked columns through arrays and through {@code columns()}, the row rule cell by cell. */
@Tag("kernel")
class OutputGateTest {

    private static final TableSchema SCHEMA = new TableSchema("t", List.of(ColumnSchema.of("TXT", "string", true), ColumnSchema.of("INT", "integer", true),
            ColumnSchema.of("NUM", "number", true), ColumnSchema.of("FLG", "boolean", false), ColumnSchema.of("LST", "list", true)), List.of(), List.of());

    private static Table table(int rows) {
        String[] txt = new String[rows];
        long[] ints = new long[rows];
        double[] nums = new double[rows];
        boolean[] flags = new boolean[rows];
        double[][] lists = new double[rows][];
        for (int r = 0; r < rows; r++) {
            txt[r] = "K" + (r % 5);
            ints[r] = r + 1L;
            nums[r] = r + 0.5;
            flags[r] = r % 2 == 0;
            lists[r] = new double[] {r, r + 1};
        }
        Map<String, Object> cols = new LinkedHashMap<>();
        cols.put("TXT", txt);
        cols.put("INT", ints);
        cols.put("NUM", nums);
        cols.put("FLG", flags);
        cols.put("LST", lists);
        return Tables.of(SCHEMA).columns(cols).build();
    }

    private static Table spilled(Path dir, Table t) {
        Answer a = new Answer(Status.COMPLETE, List.of(t), List.of(), new Stamp("e", "1", "d", "o", new TreeMap<>(), "r" + t.rows(), 0), List.of());
        Answer k = new AnswerSpill(dir, KeptImages.Mapper.JDK, 1).keep(a);
        assertThat(AnswerSpill.spilled(k)).isTrue();
        return k.tables().get(0);
    }

    @Test
    void aMaskedColumnOfASpilledTableReadsNullNaNZeroFalseAndNullThroughColumnsAndThroughTheArrays(@TempDir Path dir) {
        Table in = spilled(dir, table(100));
        Table masked = new OutputGate.Masked(in, Set.of("TXT", "INT", "NUM", "FLG", "LST"));
        assertThat(masked.inPlace()).as("the mask says what the table says").isTrue();
        Columns c = masked.columns();
        for (int r = 0; r < 100; r += 7) {
            assertThat(c.text("TXT", r)).isNull();
            assertThat(c.flag("FLG", r)).isFalse();
            assertThat(c.list("LST", r)).isNull();
            assertThat(c.isNull("NUM", r)).isTrue();
            assertThat(c.isNull("INT", r)).isTrue();
        }
        assertThat(c.numbers("NUM").get(3)).isNaN();
        assertThat(c.integers("INT").get(3)).isZero();
        assertThat(masked.texts("TXT")).containsOnlyNulls();
        assertThat(java.util.Arrays.stream(masked.numbers("NUM")).allMatch(Double::isNaN)).isTrue();
        assertThat(masked.numbers("NUM")).hasSize(100);
        assertThat(masked.integers("INT")).containsOnly(0L);
        assertThat(masked.flags("FLG")).containsOnly(false);
        assertThat(java.util.Arrays.stream(masked.lists("LST")).allMatch(java.util.Objects::isNull)).isTrue();
        Table some = new OutputGate.Masked(in, Set.of("NUM"));
        assertThat(some.columns().numbers("NUM").get(1)).isNaN();
        assertThat(some.columns().integers("INT").get(1)).as("an unmasked column reads as it is").isEqualTo(2L);
        assertThat(some.columns().text("TXT", 1)).isEqualTo("K1");
    }

    @Test
    void theRowRuleReadsATextColumnCellByCellWithoutAnArrayOfAHundredThousandStrings(@TempDir Path dir) throws Exception {
        int rows = 100_000;
        String[] same = new String[rows];
        java.util.Arrays.fill(same, "A");
        TableSchema schema = new TableSchema("big", List.of(ColumnSchema.of("GROUP", "string", false)), List.of(), List.of());
        Table in = spilled(dir, Tables.of(schema).columns(Map.of("GROUP", same)).build());
        RowRule rule = Fixtures.eq("GROUP", "A");
        OutputGate.checkRows("e", in, "GROUP", "GROUP", rule);                          // warm
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long before = bean.getThreadAllocatedBytes(Thread.currentThread().threadId());
        OutputGate.checkRows("e", in, "GROUP", "GROUP", rule);
        long allocated = bean.getThreadAllocatedBytes(Thread.currentThread().threadId()) - before;
        assertThat(allocated).as("bytes allocated by one pass over a spilled table of 100,000 rows").isLessThan(1 << 20);
        assertThatThrownBy(() -> OutputGate.checkRows("e", in, "GROUP", "GROUP", Fixtures.eq("GROUP", "B")))
                .isInstanceOfSatisfying(EngineException.class, e -> assertThat(e.code()).isEqualTo("ENG-4005"));
    }
}
