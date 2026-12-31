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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxData;
import com.ash.drishtiplatform.framework.server.genui.sandbox.SandboxReads;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A code panel's windows are cut from one staged table per version of the read (gate GB, bridge condition 1), proven on 10K rows. */
@Tag("kernel")
class GenUiSandboxReadsTest {

    static final int ROWS = 10_000;

    final AtomicInteger staged = new AtomicInteger();
    final AtomicLong now = new AtomicLong(1_000);
    String dataVersion = "v1";

    final SandboxReads.Source<String> source = new SandboxReads.Source<>() {
        @Override
        public String version(String who, String table) {
            return dataVersion == null ? null : table + "|" + dataVersion + "|" + who;
        }

        @Override
        public SandboxReads.Staged read(String who, String table) {
            staged.incrementAndGet();
            List<List<Object>> rows = new ArrayList<>(ROWS);
            for (int i = 0; i < ROWS; i++) {
                rows.add(List.of(i, who + "-" + i));
            }
            return new SandboxReads.Staged(List.of("n", "who"), rows);
        }
    };

    @Test
    void oneStagingServesEveryWindowOfOnePersonAndVersion() {
        SandboxReads reads = new SandboxReads(16, 30_000, 100_000, now::get);
        for (int start = 0; start < ROWS; start += 500) {
            SandboxData.Rows w = reads.window(source, "ana", "limits", start, 500);
            assertThat(w.total()).isEqualTo(ROWS);
            assertThat(w.rows()).hasSize(500);
            assertThat(w.rows().get(0)).containsEntry("n", start).containsEntry("who", "ana-" + start);
        }
        assertThat(staged.get()).as("twenty windows, one staging").isEqualTo(1);
        assertThat(reads.window(source, "ana", "limits", ROWS - 10, 500).rows()).as("the last window is short").hasSize(10);
        assertThat(reads.window(source, "ana", "limits", ROWS + 5, 500).rows()).isEmpty();

        assertThat(reads.window(source, "ben", "limits", 0, 1).rows().get(0)).as("another person is staged as themselves").containsEntry("who", "ben-0");
        assertThat(staged.get()).isEqualTo(2);
        dataVersion = "v2";
        reads.window(source, "ana", "limits", 0, 1);
        assertThat(staged.get()).as("a new data version is a new staging").isEqualTo(3);
        now.addAndGet(30_001);
        reads.window(source, "ana", "limits", 0, 1);
        assertThat(staged.get()).as("an entry lives at most its time").isEqualTo(4);
        dataVersion = null;
        reads.window(source, "ana", "limits", 0, 1);
        reads.window(source, "ana", "limits", 1, 1);
        assertThat(staged.get()).as("a version that cannot be known: staged every time").isEqualTo(6);
    }

    @Test
    void entriesAreBoundedAndATableTooLargeIsRefusedNeverCut() {
        SandboxReads reads = new SandboxReads(2, 30_000, 100_000, now::get);
        reads.window(source, "a", "t", 0, 1);
        reads.window(source, "b", "t", 0, 1);
        reads.window(source, "c", "t", 0, 1);
        assertThat(reads.kept()).isEqualTo(2);
        SandboxReads small = new SandboxReads(2, 30_000, ROWS - 1, now::get);
        assertThatThrownBy(() -> small.window(source, "a", "t", 0, 1)).isInstanceOf(SandboxData.Refused.class).hasMessageContaining("max-rows")
                .satisfies(e -> assertThat(((SandboxData.Refused) e).code()).isEqualTo("BR-413"));
        assertThat(small.kept()).isZero();
    }

    @Test
    void theStagedTablesHoldARowBudgetTogetherTheOldestGoingFirst() {
        SandboxReads reads = new SandboxReads(16, 30_000, 20_000, 25_000, now::get);       // a total-rows budget per node
        reads.window(source, "a", "t", 0, 1);
        reads.window(source, "b", "t", 0, 1);
        assertThat(reads.kept()).isEqualTo(2);
        assertThat(reads.keptRows()).isEqualTo(2L * ROWS);
        reads.window(source, "c", "t", 0, 1);
        assertThat(reads.kept()).as("three tables of 10K pass 25K: the oldest goes").isEqualTo(2);
        assertThat(reads.keptRows()).isLessThanOrEqualTo(25_000);
        reads.window(source, "c", "t", 0, 1);
        reads.window(source, "b", "t", 0, 1);
        assertThat(staged.get()).as("the two newest are still kept").isEqualTo(3);
        reads.window(source, "a", "t", 0, 1);
        assertThat(staged.get()).as("the oldest was dropped").isEqualTo(4);
        SandboxReads tight = new SandboxReads(16, 30_000, 20_000, ROWS - 1, now::get);
        tight.window(source, "a", "t", 0, 1);
        assertThat(tight.kept()).as("a table past the whole budget is answered, never kept").isZero();
        assertThat(tight.keptRows()).isZero();
    }

    @Test
    void twoFirstReadsOfOneKeyStageOnce() throws Exception {
        java.util.concurrent.CountDownLatch inside = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        SandboxReads.Source<String> slow = new SandboxReads.Source<>() {
            @Override
            public String version(String who, String table) {
                return table + "|" + who;
            }

            @Override
            public SandboxReads.Staged read(String who, String table) {
                staged.incrementAndGet();
                inside.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return new SandboxReads.Staged(List.of("n"), List.of(List.of(1), List.of(2)));
            }
        };
        SandboxReads reads = new SandboxReads(16, 30_000, 20_000, 100_000, now::get);
        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            java.util.concurrent.Future<SandboxData.Rows> first = pool.submit(() -> reads.window(slow, "ana", "t", 0, 10));
            inside.await();
            java.util.concurrent.Future<SandboxData.Rows> second = pool.submit(() -> reads.window(slow, "ana", "t", 0, 10));
            Thread.sleep(100);                                   // the second is waiting on the first's staging
            release.countDown();
            assertThat(first.get().total()).isEqualTo(2);
            assertThat(second.get().total()).isEqualTo(2);
        } finally {
            pool.shutdownNow();
        }
        assertThat(staged.get()).as("one staging for two first reads").isEqualTo(1);
    }

    @Test
    void aRefusedStagingIsSharedAndNotKept() {
        SandboxReads small = new SandboxReads(16, 30_000, ROWS - 1, 100_000, now::get);
        assertThatThrownBy(() -> small.window(source, "a", "t", 0, 1)).isInstanceOf(SandboxData.Refused.class);
        assertThatThrownBy(() -> small.window(source, "a", "t", 0, 1)).as("asked again, not remembered as staging").isInstanceOf(SandboxData.Refused.class);
        assertThat(staged.get()).isEqualTo(2);
    }
}
