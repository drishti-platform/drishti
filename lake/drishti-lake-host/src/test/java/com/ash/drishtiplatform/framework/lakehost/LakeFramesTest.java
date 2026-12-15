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

package com.ash.drishtiplatform.framework.lakehost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.lake.spi.ColumnType;
import com.ash.drishtiplatform.math.core.MathException;
import com.ash.drishtiplatform.math.frame.model.DataType;
import com.ash.drishtiplatform.math.frame.Expr;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import com.ash.drishtiplatform.math.frame.model.SortKey;
import com.ash.drishtiplatform.math.stats.descriptive.Moments;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The promoted columns of a lake date become frame columns: numbers without a copy, integers exactly, text and the id as strings, and the refusals in words. */
@Tag("kernel")
class LakeFramesTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 14);

    private static FakeSnapshot table(double[] qty) {
        Map<String, ColumnType> types = new LinkedHashMap<>();
        types.put("ID", ColumnType.STRING);
        types.put("PNL", ColumnType.DOUBLE);
        types.put("QTY", ColumnType.LONG);
        types.put("DESK", ColumnType.STRING);
        types.put("BOOKED", ColumnType.DATE);
        return new FakeSnapshot(DAY, types, new String[] {"t1", "t2", "t3"}, Map.of("PNL", new double[] {1.5, -2, 4}, "QTY", qty),
                Map.of("DESK", new String[] {"fx", "rates", null}));
    }

    @Test
    void numbersAreTheHandedOverArraysAndIntegersAreExact() {
        FakeSnapshot t = table(new double[] {10, 20, Double.NaN});
        Frame f = LakeFrames.of("trades", t.snapshot, DAY, java.util.List.of("ID", "PNL", "QTY", "DESK"), null);
        assertThat(f.names()).containsExactly("ID", "PNL", "QTY", "DESK");
        assertThat(f.column("ID").getString(2)).isEqualTo("t3");
        assertThat(f.column("PNL").type()).isEqualTo(DataType.FLOAT64);
        double[] handed = t.handed.get().numbers().get("PNL");
        handed[0] = 99;                                                    // the column reads the handed-over array itself: a view, not a copy
        assertThat(f.column("PNL").getDouble(0)).isEqualTo(99.0);
        assertThat(f.column("QTY").type()).isEqualTo(DataType.INT64);
        assertThat(f.column("QTY").getLong(1)).isEqualTo(20L);
        assertThat(f.column("QTY").isNull(2)).isTrue();                    // a lake null (NaN) in an integer column
        assertThat(f.column("DESK").getString(1)).isEqualTo("rates");
        assertThat(f.column("DESK").isNull(2)).isTrue();
    }

    @Test
    void anIntegerBeyondWhatADoubleCarriesIsRefusedWithTheColumnAndRow() {
        FakeSnapshot t = table(new double[] {10, 1.8e16, 3});
        assertThatThrownBy(() -> LakeFrames.of("trades", t.snapshot, DAY, java.util.List.of("QTY"), null)).isInstanceOf(MathException.class)
                .hasMessageContaining("column QTY row 1").hasMessageContaining("2^53");
        FakeSnapshot frac = table(new double[] {10, 2.5, 3});
        assertThatThrownBy(() -> LakeFrames.of("trades", frac.snapshot, DAY, java.util.List.of("QTY"), null)).isInstanceOf(MathException.class).hasMessageContaining("row 1");
    }

    @Test
    void otherTypesAndUnknownColumnsAndMissingDatesAreRefusedInWords() {
        FakeSnapshot t = table(new double[] {1, 2, 3});
        assertThatThrownBy(() -> LakeFrames.of("trades", t.snapshot, DAY, java.util.List.of("BOOKED"), null)).isInstanceOf(MathException.class)
                .hasMessageContaining("number and text columns in this release; BOOKED of the table trades is DATE");
        assertThatThrownBy(() -> LakeFrames.of("trades", t.snapshot, DAY, java.util.List.of("NOPE"), null)).isInstanceOf(MathException.class)
                .hasMessageContaining("NOPE is not a promoted column").hasMessageContaining("PNL, QTY, DESK, BOOKED");
        assertThatThrownBy(() -> LakeFrames.of("trades", t.snapshot, DAY.plusDays(1), java.util.List.of("PNL"), null)).isInstanceOf(MathException.class)
                .hasMessageContaining("table trades has no rows on 2026-12-15");
    }

    @Test
    void visibleRowsKeepThoseRowsInOrder() {
        FakeSnapshot t = table(new double[] {10, 20, 30});
        Frame f = LakeFrames.of("trades", t.snapshot, DAY, java.util.List.of("ID", "PNL"), new int[] {0, 2});
        assertThat(f.rows()).isEqualTo(2);
        assertThat(f.column("ID").getString(1)).isEqualTo("t3");
        assertThat(f.column("PNL").getDouble(1)).isEqualTo(4.0);
    }

    /** The tutorial in the developer guide: lake table, frame, group_by, then the maths on the result's view. */
    @Test
    void theTutorialSnippetPrintsItsNumbers() {
        FakeSnapshot t = table(new double[] {10, 20, 30});
        Frame trades = LakeFrames.of("trades", t.snapshot, DAY, java.util.List.of("PNL", "QTY"), null);
        Frame sums = LazyFrame.scan("trades", trades).groupBy("QTY").agg(Expr.col("PNL").sum().alias("PNL_SUM")).sort(SortKey.asc("QTY")).collect();
        double mean = Moments.mean(sums.column("PNL_SUM").vec());
        assertThat(sums.rows()).isEqualTo(3);
        assertThat(mean).isEqualTo(1.1666666666666667);
    }
}
