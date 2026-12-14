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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.api.engine.Columns;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.TestCompute;
import java.nio.DoubleBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A pack function's answer is mapped in place: batches read without heap growth, passed on as a lease, deleted on close, swept after a crash. */
@Tag("kernel")
class MappedResultTest {

    @TempDir
    Path dir;

    private static FunctionCall ramp(long n) {
        return new FunctionCall("mapped-pack/ramp@1", Map.of(), Map.of("n", n), MappedFixture.ME, null);
    }

    private static double sum(List<Columns> batches) {
        double s = 0;
        for (Columns c : batches) {
            DoubleBuffer b = c.numbers("X");
            while (b.hasRemaining()) {
                s += b.get();
            }
        }
        return s;
    }

    @Test
    void aResultOfThreeBatchesIsReadWithoutCopyingItToTheHeap() throws Exception {
        try (MappedFixture fx = new MappedFixture(dir, 4, "standard")) {
            long n = 150_000;
            try (FunctionResult r = fx.catalogue.call(ramp(n))) {
                List<Columns> batches = r.columns("result");
                assertThat(batches).hasSize(3);
                assertThat(batches.stream().mapToInt(Columns::rows).sum()).isEqualTo((int) n);
                double expect = (double) n * (n - 1) / 2;
                assertThat(sum(batches)).isEqualTo(expect);                       // warm: classes loaded
                com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
                long before = mx.getThreadAllocatedBytes(Thread.currentThread().getId());
                double again = sum(batches);
                long grown = mx.getThreadAllocatedBytes(Thread.currentThread().getId()) - before;
                assertThat(again).isEqualTo(expect);
                assertThat(grown).as("heap allocated reading 1.2 MB of numbers").isLessThan(1 << 20);
            }
        }
    }

    @Test
    void closingDeletesTheFolderAndAViewReadAfterwardsIsRefused() throws Exception {
        try (MappedFixture fx = new MappedFixture(dir, 4, "standard")) {
            FunctionResult r = fx.catalogue.call(ramp(10));
            Path folder = r.input("result").file().getParent();
            Columns c = r.columns("result").get(0);
            assertThat(folder).isDirectory();
            assertThat(c.numbers("X").get(9)).isEqualTo(9.0);
            r.close();
            assertThat(folder).doesNotExist();
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> c.numbers("X")).hasMessageContaining("ENG-5024");
            r.close();                                                              // twice is harmless
        }
    }

    @Test
    void aFolderLeftByAKilledServerIsSweptAtStart() throws Exception {
        assumeTrue(TestCompute.python() != null, "no Python 3.10+ with pyarrow (DRISHTI_PYTHON)");
        String yaml = TestCompute.onePool("p", 1, 1, "fork", null);
        var settings = TestCompute.settings(dir.resolve("data"), yaml);
        Path left = Files.createDirectories(settings.root().resolve("results").resolve("req-left-behind"));
        Files.writeString(left.resolve("result.arrow"), "x");
        try (ComputeService s = TestCompute.service(settings, dir.resolve("config"))) {
            assertThat(left).doesNotExist();
            assertThat(s.resultsRoot()).isEqualTo(settings.root().resolve("results"));
        }
    }
}
