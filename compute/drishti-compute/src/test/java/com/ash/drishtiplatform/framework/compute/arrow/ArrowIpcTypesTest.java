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
package com.ash.drishtiplatform.framework.compute.arrow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.BitSet;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The three types of the function path (date32, timestamp[us, UTC], decimal128) through the compute transport's codec: Java to a file, to
 * pyarrow, back to a file, to Java; with nulls, an empty table, and a timestamp in another zone refused in words.
 */
@Tag("kernel")
class ArrowIpcTypesTest {

    @TempDir
    Path dir;

    static ArrowTable sample() {
        BitSet nulls = new BitSet();
        nulls.set(1);
        return new ArrowTable(List.of(
                new ArrowTable.Column("D", ArrowTable.Type.DATE32, 1, new int[] {0, 0, 19_000, -1}, nulls),
                new ArrowTable.Column("T", ArrowTable.Type.TIMESTAMP_US, 1, new long[] {0, 0, 1_700_000_000_123_456L, -5L}, nulls),
                new ArrowTable.Column("M", ArrowTable.Type.DECIMAL128, 20, new BigDecimal[] {new BigDecimal("1.50"), new BigDecimal("0.00"),
                        new BigDecimal("12345678901234567.89"), new BigDecimal("-0.01")}, nulls, 2),
                new ArrowTable.Column("N", ArrowTable.Type.INT64, 1, new long[] {1, 2, 3, 4}, null)));
    }

    private static String python() {
        String p = System.getenv("DRISHTI_PYTHON");
        assertThat(p).as("DRISHTI_PYTHON names the Python interpreter of the tests").isNotBlank();
        return p;
    }

    private void pyarrow(String code, Path... args) throws Exception {
        List<String> cmd = new java.util.ArrayList<>(List.of(python(), "-I", "-B", "-c", code));
        for (Path a : args) {
            cmd.add(a.toString());
        }
        Process p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String out = new String(p.getInputStream().readAllBytes());
        assertThat(p.waitFor(60, TimeUnit.SECONDS)).isTrue();
        assertThat(p.exitValue()).as(out).isZero();
    }

    @Test
    void everyTypeRoundTripsThroughPyarrow() throws Exception {
        ArrowTable t = sample();
        Path a = dir.resolve("a.arrows");
        Path b = dir.resolve("b.arrows");
        ArrowIpc.write(t, a);
        pyarrow("import sys, pyarrow as pa\n"
                + "t = pa.ipc.open_stream(sys.argv[1]).read_all()\n"
                + "assert str(t.schema.field('D').type) == 'date32[day]', t.schema\n"
                + "assert str(t.schema.field('T').type) == 'timestamp[us, tz=UTC]', t.schema\n"
                + "assert str(t.schema.field('M').type) == 'decimal128(20, 2)', t.schema\n"
                + "assert t.column('M').to_pylist()[2] == __import__('decimal').Decimal('12345678901234567.89')\n"
                + "assert t.column('D').null_count == 1 and t.column('M').null_count == 1\n"
                + "with pa.ipc.new_stream(sys.argv[2], t.schema) as w: w.write_table(t)\n", a, b);
        ArrowTable back = ArrowIpc.read(b);
        assertThat(back.toRows()).isEqualTo(t.toRows());
        assertThat(back.column("M").width()).isEqualTo(20);
        assertThat(back.column("M").scale()).isEqualTo(2);
        assertThat(back.column("T").value(2)).isEqualTo(1_700_000_000_123_456L);
        assertThat(back.column("D").value(1)).isNull();
    }

    @Test
    void anEmptyTableKeepsItsTypes() throws Exception {
        ArrowTable empty = sample().slice(0, 0);
        ArrowTable back = ArrowIpc.read(ArrowIpc.toBytes(empty));
        assertThat(back.rows()).isZero();
        assertThat(back.columns().stream().map(ArrowTable.Column::type).toList())
                .containsExactly(ArrowTable.Type.DATE32, ArrowTable.Type.TIMESTAMP_US, ArrowTable.Type.DECIMAL128, ArrowTable.Type.INT64);
    }

    @Test
    void sliceAndConcatKeepTheNewTypes() {
        ArrowTable t = sample();
        ArrowTable joined = ArrowTable.concat(List.of(t.slice(0, 2), t.slice(2, 4)));
        assertThat(joined.toRows()).isEqualTo(t.toRows());
        assertThat(joined.column("M").scale()).isEqualTo(2);
    }

    @Test
    void aTimestampInAnotherZoneIsRefusedInWords() throws Exception {
        Path a = dir.resolve("zone.arrows");
        pyarrow("import sys, pyarrow as pa\n"
                + "t = pa.table({'T': pa.array([1, 2], pa.timestamp('us', tz='America/New_York'))})\n"
                + "with pa.ipc.new_stream(sys.argv[1], t.schema) as w: w.write_table(t)\n", a);
        assertThatThrownBy(() -> ArrowIpc.read(a)).isInstanceOf(IOException.class).hasMessageContaining("UTC only");
    }

    @Test
    void aDecimalThatNeedsRoundingIsRefusedInWords() {
        ArrowTable t = new ArrowTable(List.of(new ArrowTable.Column("M", ArrowTable.Type.DECIMAL128, 10, new BigDecimal[] {new BigDecimal("1.234")}, null, 2)));
        assertThatThrownBy(() -> ArrowIpc.toBytes(t)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("without rounding");
    }
}
