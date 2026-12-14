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
package com.ash.drishtiplatform.framework.compute.functions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.api.engine.Columns;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import com.ash.drishtiplatform.framework.compute.vector.MappedMatrix;
import java.nio.DoubleBuffer;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A pack function over a leased file, with real workers: the sum equals the host's own MappedMatrix bit for bit, in a standard pool and in
 * a strict (Landlock) one; masked callers, undeclared maps, wrong widths and row subsets are refused in words; a result is chained into the next call.
 */
@Tag("kernel")
class PythonFunctionsMappedTest {

    private static final int ROWS = 10_000;
    private static final int WIDTH = 509;
    @TempDir
    Path dir;

    private static boolean linux() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("linux");
    }

    private static double[] hostSum(Path file, int rows, int width) throws Exception {
        try (MappedMatrix m = MappedMatrix.open(file, 0, rows, width, MappedMatrix.Type.FLOAT64, 0)) {
            double[] acc = new double[width];
            m.addRangeInto(acc, 0, rows);
            return acc;
        }
    }

    private static FunctionCall call(String ref, String name, MappedInput in, boolean masked, boolean rowRule) {
        return new FunctionCall(ref, Map.of(), Map.of(), MappedFixture.ME, null, null, Map.of(name, in), masked, rowRule);
    }

    @ParameterizedTest
    @ValueSource(strings = {"standard", "strict"})
    void aLeasedMatrixSumEqualsTheHostsOwnBitForBit(String isolation) throws Exception {
        assumeTrue(!"strict".equals(isolation) || linux(), "the strict sandbox is Linux only");
        try (MappedFixture fx = new MappedFixture(dir, WIDTH, isolation)) {
            Path file = MappedFixture.matrix(dir.resolve("pnl.bin"), ROWS, WIDTH);
            FunctionInfo info = fx.catalogue.info("mapped-pack/matrix-sum@1").orElseThrow();
            assertThat(info.state()).as(String.valueOf(info.reason())).isEqualTo(FunctionInfo.State.AVAILABLE);
            double[] expect = hostSum(file, ROWS, WIDTH);
            try (FunctionResult r = fx.catalogue.call(call("mapped-pack/matrix-sum@1", "m", MappedInput.matrix(file, 0, ROWS, WIDTH), false, false))) {
                List<Columns> cols = r.columns("result");
                assertThat(cols).hasSize(1);
                DoubleBuffer got = cols.get(0).listValues("ACC");
                assertThat(got.remaining()).isEqualTo(WIDTH);
                for (int j = 0; j < WIDTH; j++) {
                    assertThat(Double.doubleToLongBits(got.get(j))).as("column " + j).isEqualTo(Double.doubleToLongBits(expect[j]));
                }
                assertThat(cols.get(0).integers("ROWS").get(0)).isEqualTo(ROWS);
            }
        }
    }

    @Test
    void aRangeAndAnIndexReadOnlyTheirRows() throws Exception {
        try (MappedFixture fx = new MappedFixture(dir, WIDTH, "standard")) {
            Path file = MappedFixture.matrix(dir.resolve("pnl.bin"), 1000, WIDTH);
            MappedInput whole = MappedInput.matrix(file, 0, 1000, WIDTH);
            try (FunctionResult r = fx.catalogue.call(call("mapped-pack/matrix-sum@1", "m", whole.rows(100, 200), false, false))) {
                assertThat(r.columns("result").get(0).integers("ROWS").get(0)).isEqualTo(100);
            }
            IntBuffer ix = IntBuffer.wrap(new int[] {3, 4, 500, 999});
            try (FunctionResult r = fx.catalogue.call(call("mapped-pack/matrix-sum@1", "m", whole.select(ix), false, false))) {
                assertThat(r.columns("result").get(0).integers("ROWS").get(0)).isEqualTo(4);
            }
        }
    }

    @Test
    void aResultIsPassedOnAsTheNextCallsLeaseAndClosingDeletesItsFolder() throws Exception {
        try (MappedFixture fx = new MappedFixture(dir, WIDTH, "standard")) {
            Path file = MappedFixture.matrix(dir.resolve("pnl.bin"), 500, WIDTH);
            double expect = 0;
            for (double d : hostSum(file, 500, WIDTH)) {
                expect += d;
            }
            Path folder;
            try (FunctionResult first = fx.catalogue.call(call("mapped-pack/matrix-sum@1", "m", MappedInput.matrix(file, 0, 500, WIDTH), false, false))) {
                MappedInput next = first.input("result");
                folder = next.file().getParent();
                assertThat(folder).isDirectory();
                try (FunctionResult second = fx.catalogue.call(call("mapped-pack/acc-total@1", "r", next, false, false))) {
                    double total = second.columns("result").get(0).numbers("TOTAL").get(0);
                    assertThat(total).isCloseTo(expect, org.assertj.core.api.Assertions.within(1e-6));      // pyarrow's sum adds in another order than the host's loop
                }
            }
            assertThat(folder).doesNotExist();
        }
    }

    @Test
    void theCopyFormOfAMappedResultStillWorks() throws Exception {
        try (MappedFixture fx = new MappedFixture(dir, WIDTH, "standard")) {
            Path file = MappedFixture.matrix(dir.resolve("pnl.bin"), 50, WIDTH);
            try (FunctionResult r = fx.catalogue.call(call("mapped-pack/matrix-sum@1", "m", MappedInput.matrix(file, 0, 50, WIDTH), false, false))) {
                assertThat(r.tables().get("result").rows()).isEqualTo(1);
            }
        }
    }

    @Test
    void refusalsAreInWords() throws Exception {
        try (MappedFixture fx = new MappedFixture(dir, WIDTH, "standard")) {
            Path file = MappedFixture.matrix(dir.resolve("pnl.bin"), 100, WIDTH);
            MappedInput m = MappedInput.matrix(file, 0, 100, WIDTH);
            assertThatThrownBy(() -> fx.catalogue.call(call("mapped-pack/matrix-sum@1", "m", m, true, false))).isInstanceOf(EngineException.class)
                    .hasMessageContaining("a masked view is handed over as a copy");
            Path narrow = MappedFixture.matrix(dir.resolve("narrow.bin"), 100, WIDTH - 1);
            assertThatThrownBy(() -> fx.catalogue.call(call("mapped-pack/matrix-sum@1", "m", MappedInput.matrix(narrow, 0, 100, WIDTH - 1), false, false)))
                    .isInstanceOf(EngineException.class).hasMessageContaining("list_float64[" + (WIDTH - 1) + "]").extracting(e -> ((EngineException) e).code())
                    .isEqualTo("PYT-4003");
            assertThatThrownBy(() -> fx.catalogue.call(call("mapped-pack/ramp@1", "n", m, false, false))).isInstanceOf(EngineException.class)
                    .hasMessageContaining("has no input n");
            assertThatThrownBy(() -> fx.catalogue.call(call("mapped-pack/matrix-sum@1", "m", MappedInput.matrix(dir.resolve("gone.bin"), 0, 5, WIDTH), false, false)))
                    .isInstanceOf(EngineException.class).hasMessageContaining("cannot be read");
            Path small = MappedFixture.matrix(dir.resolve("small.bin"), 2, WIDTH);
            assertThatThrownBy(() -> fx.catalogue.call(call("mapped-pack/matrix-sum@1", "m", MappedInput.matrix(small, 0, 100, WIDTH), false, false)))
                    .isInstanceOf(EngineException.class).hasMessageContaining("does not fit its file");
            assertThatThrownBy(() -> fx.catalogue.call(call("mapped-pack/matrix-sum@1", "m", m.rows(0, 5).select(IntBuffer.wrap(new int[] {1})), false, false)))
                    .isInstanceOf(EngineException.class).hasMessageContaining("a row range or a row index, not both");
        }
    }

    @Test
    void aRowSubsetIsNotHandedOverWholeToCtxMapped() throws Exception {
        try (MappedFixture fx = new MappedFixture(dir, WIDTH, "standard")) {
            Path file = MappedFixture.matrix(dir.resolve("pnl.bin"), 100, WIDTH);
            MappedInput m = MappedInput.matrix(file, 0, 100, WIDTH);
            try (FunctionResult r = fx.catalogue.call(call("mapped-pack/whole-rows@1", "m", m.rows(10, 20), false, false))) {
                assertThat(r.columns("result").get(0).integers("ROWS").get(0)).isEqualTo(10);     // a range lease answers its slice
            }
            assertThatThrownBy(() -> fx.catalogue.call(call("mapped-pack/whole-rows@1", "m", m.select(IntBuffer.wrap(new int[] {1, 2})), false, true)))
                    .isInstanceOf(EngineException.class).hasMessageContaining("is this viewer's row subset; the whole table is not handed over");
        }
    }

    @Test
    void theHostReadsTheFilesIdentityAfreshForEveryCall() throws Exception {
        try (MappedFixture fx = new MappedFixture(dir, WIDTH, "standard")) {
            Path file = MappedFixture.matrix(dir.resolve("pnl.bin"), 100, WIDTH);
            MappedInput m = MappedInput.matrix(file, 0, 100, WIDTH);
            try (FunctionResult r = fx.catalogue.call(call("mapped-pack/matrix-sum@1", "m", m, false, false))) {
                assertThat(r.columns("result")).isNotNull();
            }
            Files.setLastModifiedTime(file, java.nio.file.attribute.FileTime.from(Instant.parse("2020-01-01T00:00:00Z")));
            try (FunctionResult r = fx.catalogue.call(call("mapped-pack/matrix-sum@1", "m", m, false, false))) {
                assertThat(r.columns("result")).isNotNull();                                       // the host reads the file's identity afresh for every call
            }
        }
    }
}
