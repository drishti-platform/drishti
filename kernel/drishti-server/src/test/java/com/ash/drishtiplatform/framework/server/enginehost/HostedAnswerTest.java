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
package com.ash.drishtiplatform.framework.server.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.api.kernel.api.services.EngineColumn;
import com.ash.drishtiplatform.api.kernel.api.services.EngineTable;
import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.api.engine.Stamp;
import com.ash.drishtiplatform.api.engine.Status;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.TableSchema;
import com.ash.drishtiplatform.api.engine.Tables;
import com.ash.drishtiplatform.api.engine.host.AnswerSpill;
import com.ash.drishtiplatform.api.engine.host.KeptImages;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** E-D: the kernel API's reading of an answer over a table read in place equals its reading over the same table on the heap. */
@Tag("kernel")
class HostedAnswerTest {

    private static final int ROWS = 300;
    private static final TableSchema SCHEMA = new TableSchema("t", List.of(ColumnSchema.of("CODE", "string", true), ColumnSchema.of("ID", "string", false),
            ColumnSchema.of("INT", "integer", true), ColumnSchema.of("NUM", "number", true), ColumnSchema.of("FLG", "boolean", false),
            ColumnSchema.of("LST", "list", true)), List.of(), List.of());

    /** Every carrier, a dictionary-coded text column (ten codes over 300 rows), a plain one, and a null in every seventh row of the nullable ones. */
    private static Table heap() {
        List<Object[]> rows = new ArrayList<>();
        for (int r = 0; r < ROWS; r++) {
            boolean no = r % 7 == 3;
            rows.add(new Object[] {no ? null : "C" + (r % 10), "id" + r, no ? null : (Object) (r * 3L), no ? null : (Object) (r + 0.25),
                    r % 2 == 0, no ? null : new double[] {r, r / 2.0, -r}});
        }
        var b = Tables.of(SCHEMA);
        rows.forEach(b::row);
        return b.build();
    }

    private static HostedEngine.Answered answered(Table t) {
        Answer a = new Answer(Status.COMPLETE, List.of(t), List.of(), new Stamp("e", "1", "d", "o", new TreeMap<>(), "q", 0), List.of());
        return new HostedEngine.Answered(a, null, null, "", null);
    }

    @Test
    void readsASpilledTableInPlaceAsItReadsTheHeapTable(@TempDir Path dir) {
        Table onHeap = heap();
        Answer a = new Answer(Status.COMPLETE, List.of(onHeap), List.of(), new Stamp("e", "1", "d", "o", new TreeMap<>(), "q", 0), List.of());
        Answer k = new AnswerSpill(dir, KeptImages.Mapper.JDK, 1).keep(a);
        assertThat(AnswerSpill.spilled(k)).isTrue();
        EngineTable expected = new HostedAnswer(answered(onHeap)).table("t");
        EngineTable actual = new HostedAnswer(new HostedEngine.Answered(k, null, null, "", null)).table("t");
        assertThat(actual.rows()).isEqualTo(expected.rows());
        assertThat(actual.columns()).isEqualTo(expected.columns());
        for (String c : expected.columns()) {
            EngineColumn ec = expected.column(c);
            EngineColumn ac = actual.column(c);
            for (int r = 0; r < ROWS; r++) {
                String at = c + " row " + r;
                assertThat(actual.isNull(c, r)).as(at + " null").isEqualTo(expected.isNull(c, r));
                if (!c.equals("LST")) {                               // the text of a list cell is an array's identity string: no equal text
                    assertThat(actual.text(c, r)).as(at + " text").isEqualTo(expected.text(c, r));
                    assertThat(ac.text(r)).isEqualTo(ec.text(r));
                }
                assertThat(Double.valueOf(actual.number(c, r))).as(at + " number").isEqualTo(Double.valueOf(expected.number(c, r)));
                assertThat(actual.integer(c, r)).as(at + " integer").isEqualTo(expected.integer(c, r));
                assertThat(actual.flag(c, r)).as(at + " flag").isEqualTo(expected.flag(c, r));
                assertThat(actual.list(c, r)).as(at + " list").isEqualTo(expected.list(c, r));
                Object want = expected.value(c, r);
                Object got = actual.value(c, r);
                if (want instanceof double[] w) {
                    assertThat((double[]) got).as(at + " value").isEqualTo(w);
                } else {
                    assertThat(got).as(at + " value").isEqualTo(want);
                }
                assertThat(Double.valueOf(ac.number(r))).isEqualTo(Double.valueOf(ec.number(r)));
                assertThat(ac.integer(r)).isEqualTo(ec.integer(r));
                assertThat(ac.list(r)).isEqualTo(ec.list(r));
            }
        }
        assertThat(actual.find("ID", "id17")).isEqualTo(17).isEqualTo(expected.find("ID", "id17"));
        assertThat(actual.find("ID", "none")).isEqualTo(-1);
    }

    @Test
    void theCarrierRulesAreTheOnesOfTheArrays(@TempDir Path dir) {
        Answer a = new Answer(Status.COMPLETE, List.of(heap()), List.of(), new Stamp("e", "1", "d", "o", new TreeMap<>(), "q2", 0), List.of());
        for (Answer on : List.of(a, new AnswerSpill(dir, KeptImages.Mapper.JDK, 1).keep(a))) {
            EngineTable t = new HostedAnswer(new HostedEngine.Answered(on, null, null, "", null)).table("t");
            assertThat(t.number("INT", 2)).as("a number of an integer column").isEqualTo(6.0);
            assertThat(t.number("INT", 3)).as("and of its null").isNaN();
            assertThat(t.integer("NUM", 2)).as("an integer of a number column").isEqualTo(2L);
            assertThat(t.text("INT", 2)).as("a text of a non-text cell").isEqualTo("6");
            assertThat(t.text("INT", 3)).isNull();
            assertThat(t.flag("INT", 2)).isFalse();
            assertThat(t.flag("FLG", 2)).isTrue();
            assertThat(t.number("ID", 2)).isNaN();
            assertThat(t.list("INT", 2)).isNull();
            double[] one = t.list("LST", 2);
            assertThat(one).containsExactly(2, 1, -2);
            assertThat(t.list("LST", 2)).as("a fresh array each call").isNotSameAs(one).isEqualTo(one);
            one[0] = 99;
            assertThat(t.list("LST", 2)[0]).isEqualTo(2);
        }
    }
}
