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

import com.ash.drishtiplatform.framework.testkit.EngineFaultJar;
import com.ash.drishtiplatform.api.engine.Batch;
import com.ash.drishtiplatform.api.engine.BatchSink;
import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.InputTable;
import com.ash.drishtiplatform.api.engine.Scan;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.TableFiles;
import com.ash.drishtiplatform.api.engine.TableSchema;
import com.ash.drishtiplatform.api.engine.host.HostControl;
import com.ash.drishtiplatform.api.engine.host.arrow.ArrowTableFiles;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * G-D1 (i9c gate, EngineContext.tableFiles of API 0.1.3): the host gives each instance table files whose reservation is held on a
 * DIRECT-MEMORY budget the host names ({@code drishti.engine-lib.table-files-mb}), never on the instance's heap slice. A 20-column frame
 * reserves 65,536 x 20 x 64 = 80 MB, more than any heap floor of the engines pool; the buffers come from the allocators the host passes
 * (in the server: children of {@code ArrowMemory}), and a call the budget cannot hold is {@code ENG-5002} in words.
 */
@Tag("kernel")
class TableFilesHostedTest {

    static final long MB = 1L << 20;
    static final int COLUMNS = 20;

    static List<ColumnSchema> frame() {
        List<ColumnSchema> cols = new ArrayList<>();
        for (int c = 0; c < COLUMNS; c++) {
            cols.add(ColumnSchema.of("c" + c, "number", true));
        }
        return cols;
    }

    /** 1,000 rows of {@link #COLUMNS} numbers; {@code gate} (when given) holds the scan until released so two calls are in flight together. */
    record Frame(CountDownLatch inside, CountDownLatch gate) implements InputTable {
        public String name() { return "frame"; }
        public boolean present() { return true; }
        public Set<String> columns() { return frame().stream().map(ColumnSchema::name).collect(java.util.stream.Collectors.toSet()); }
        public String stamp() { return "s"; }
        public long rows() { return 1000; }
        public void vectors(com.ash.drishtiplatform.api.engine.VectorScan scan, com.ash.drishtiplatform.api.engine.VectorSink sink) { throw new UnsupportedOperationException(); }
        public boolean offers(com.ash.drishtiplatform.api.engine.GroupScan scan) { return false; }
        public void groups(com.ash.drishtiplatform.api.engine.GroupScan scan, BatchSink sink) { throw new UnsupportedOperationException(); }
        public void scan(Scan scan, BatchSink sink) throws EngineException {
            if (inside != null) {
                inside.countDown();
                try {
                    gate.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            sink.batch(new Batch() {
                public int rows() { return 1000; }
                public double[] numbers(String c) { double[] a = new double[1000]; for (int k = 0; k < a.length; k++) { a[k] = k * 0.5; } return a; }
                public String[] texts(String c) { throw new UnsupportedOperationException(); }
                public long[] integers(String c) { throw new UnsupportedOperationException(); }
                public boolean[] flags(String c) { throw new UnsupportedOperationException(); }
                public boolean isNull(String c, int k) { return false; }
            });
        }
    }

    static EngineHost host(Path root, AtomicInteger children, long tableBytes) throws Exception {
        EngineHost host = EngineSlicesTest.host(root, 40 * MB, "        memory-share: 0.1\n", "        memory-share: 0.1\n");
        ArrowTableFiles.Root arrow = new ArrowTableFiles.Root(512 * MB);
        host.tableFiles((name, limit) -> {
            children.incrementAndGet();
            return arrow.child(name, limit);
        }, tableBytes);
        return host;
    }

    @Test
    void aTwentyColumnFrameRoundTripsOnTheDirectBudgetAndNeverTouchesTheHeapSlice(@TempDir Path root) throws Exception {
        AtomicInteger children = new AtomicInteger();
        EngineHost host = host(root, children, 256 * MB);
        try {
            host.start();
            HostedEngine faulty = host.require(EngineFaultJar.FAULTY);
            TableFiles files = faulty.context().tableFiles();
            assertThat(files).as("the host names table files for the instance").isNotSameAs(TableFiles.NONE);
            assertThat(host.tableFilesMaximum()).isEqualTo(256 * MB);
            Path file = faulty.context().workDir().resolve("frame.arrow");

            TableFiles.Written w = files.write(new Frame(null, null), frame(), file, 10_000, HostControl.open());
            assertThat(w.rows()).isEqualTo(1000);
            Table back = files.read(file, new TableSchema("frame", frame(), List.of(), List.of()), 10_000, HostControl.open());
            assertThat(back.rows()).isEqualTo(1000);
            assertThat(children.get()).as("every buffer came from the allocators the host passed").isGreaterThanOrEqualTo(2);
            assertThat(EngineSlicesTest.used(faulty)).as("not one byte on the instance's heap slice").isZero();
            assertThat(host.tableFilesBytes()).as("the reservation is back").isZero();
        } finally {
            host.close();
        }
    }

    @Test
    void twoFramesAtOnceFitTheBudgetAndAThirdIsRefusedInWords(@TempDir Path root) throws Exception {
        EngineHost host = host(root, new AtomicInteger(), 200 * MB);   // two calls of 80 MB, never three
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            host.start();
            TableFiles files = host.require(EngineFaultJar.FAULTY).context().tableFiles();
            Path dir = host.require(EngineFaultJar.FAULTY).context().workDir();
            CountDownLatch inside = new CountDownLatch(2);
            CountDownLatch gate = new CountDownLatch(1);
            List<Future<?>> held = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                int n = i;
                held.add(pool.submit(() -> files.write(new Frame(inside, gate), frame(), dir.resolve("f" + n + ".arrow"), 10_000, HostControl.open())));
            }
            assertThat(inside.await(30, TimeUnit.SECONDS)).isTrue();
            assertThat(host.tableFilesBytes()).as("two calls of 80 MB held on the direct budget").isGreaterThanOrEqualTo(160 * MB);
            assertThatThrownBy(() -> files.write(new Frame(null, null), frame(), dir.resolve("f3.arrow"), 10_000, HostControl.open()))
                    .isInstanceOfSatisfying(EngineException.class, e -> assertThat(e.code()).isEqualTo("ENG-5002"));
            gate.countDown();
            for (Future<?> f : held) {
                f.get(30, TimeUnit.SECONDS);
            }
            assertThat(host.tableFilesBytes()).isZero();
        } finally {
            pool.shutdownNow();
            host.close();
        }
    }
}
