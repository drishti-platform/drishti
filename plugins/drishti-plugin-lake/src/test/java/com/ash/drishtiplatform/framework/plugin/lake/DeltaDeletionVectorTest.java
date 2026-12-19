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
package com.ash.drishtiplatform.framework.plugin.lake;

import com.ash.drishtiplatform.lake.read.LakeReader;
import com.ash.drishtiplatform.lake.read.TableSnapshot;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.lake.delta.NativeEngine;
import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A row deleted in place with a deletion vector (as Databricks or Spark delete) is gone for both engines, whose reads
 * of deletion vectors go through Kernel's file-system client; the version before the delete still has it, and a table
 * with deletion vectors switches column reads off.
 */
@Tag("kernel")
class DeltaDeletionVectorTest {

    static Path lake(String fixture) throws Exception {
        Path root = Files.createTempDirectory("drishti-dv");
        Path src = Path.of(TestRoots.module(), "src", "test", "resources", fixture);
        try (Stream<Path> files = Files.walk(src)) {
            for (Path f : files.toList()) {
                Path to = root.resolve(src.relativize(f).toString());
                if (Files.isDirectory(f)) {
                    Files.createDirectories(to);
                } else {
                    Files.copy(f, to);
                }
            }
        }
        return root;
    }

    @ParameterizedTest
    @ValueSource(strings = {"native"})
    void aRowDeletedWithADeletionVectorIsGone(String engine) throws Exception {
        Path root = lake("lake-layout");
        LocalDate day = LocalDate.of(2026, 9, 30);
        Thread.sleep(20);                                         // after the copied commits (their times are the copy's)
        Instant beforeDelete = Instant.now();
        Thread.sleep(20);                                         // the delete's commit is strictly later
        try (NativeEngine writer = NativeEngine.create(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime())) {
            DeletionVectorFixture.delete(writer, root.resolve("desk/trade"), day.toString(), "T-033");
        }
        LakeSourcePlugin p = LakeSourcePlugin.of("delta");
        p.start(DatedSourceContract.context(Map.of("layout.trade.search", "true", "layout.counterparty.search", "true", "root", root.toString(), "domain", "desk", "engine", engine,
                "layout.trade.columns", "mtm,book")));
        try {
            assertThat(p.fetch(EntityRef.of("trade", "T-033"), AsOf.of(day))).as("deleted on " + day).isEmpty();
            assertThat(p.fetch(EntityRef.of("trade", "T-034"), AsOf.of(day))).isPresent();      // its neighbours stay
            assertThat(p.fetch(EntityRef.of("trade", "T-032"), AsOf.of(day))).isPresent();
            assertThat(p.fetch(EntityRef.of("trade", "T-033"), AsOf.of(day.minusDays(1)))).isPresent();   // another day
            assertThat(p.fetch(EntityRef.of("trade", "T-033"), new AsOf(day, beforeDelete))).as("known before the delete").isPresent();
            assertThat(p.search("trade", "T-03", 50)).extracting(h -> h.ref().id()).as("type-ahead (DATA-16)")
                    .doesNotContain("T-033").contains("T-032", "T-034");
            assertThat(p.columnar("trade")).isEmpty();                                     // columns would still hold it
            assertThat(p.reverse(EntityRef.of("book", "BOOK-A"), "trade", AsOf.of(day))).extracting(EntityRef::id)
                    .doesNotContain("T-033").isNotEmpty();
        } finally {
            p.close();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"native"})
    void bothEnginesSeeTheSameRowsAfterADelete(String engine) throws Exception {
        Path root = lake("lake");
        try (NativeEngine writer = NativeEngine.create(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime())) {
            DeletionVectorFixture.delete(writer, root.resolve("desk/trade"), DatedSourceContract.D3.toString(), "T-2");
        }
        LakeSourcePlugin p = LakeSourcePlugin.of("delta");
        p.start(DatedSourceContract.context(Map.of("layout.trade.search", "true", "layout.counterparty.search", "true", "root", root.toString(), "domain", "desk", "engine", engine)));
        try {
            List<String> left = p.search("trade", "", 50).stream().map(h -> h.ref().id()).toList();
            assertThat(left).contains("T-1").doesNotContain("T-2");
            assertThat(p.fetch(EntityRef.of("trade", "T-2"), AsOf.of(DatedSourceContract.D3))).isEmpty();
            assertThat(p.fetch(EntityRef.of("trade", "T-1"), AsOf.of(DatedSourceContract.D3))).isPresent();
        } finally {
            p.close();
        }
    }

    /**
     * Type-ahead lists the newest day's ids from the id column alone; a row deleted with a deletion vector is still in
     * that column, so the id map applies the vector (DATA-16), with each engine.
     */
    @ParameterizedTest
    @ValueSource(strings = {"NATIVE"})
    void theIdMapLeavesOutDeletedRows(String engine) throws Exception {
        Path root = lake("lake-layout");
        LocalDate day = LocalDate.of(2026, 9, 30);
        try (NativeEngine writer = NativeEngine.create(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime())) {
            DeletionVectorFixture.delete(writer, root.resolve("desk/trade"), day.toString(), "T-033");
        }
        try (LakeReader lake = com.ash.drishtiplatform.framework.lakehost.LakeReads.open("delta", Map.of("root", root.toString(), "domain", "desk"))) {
            TableSnapshot l = lake.table("trade").snapshot(com.ash.drishtiplatform.lake.spi.AsOf.LATEST).orElseThrow();
            com.ash.drishtiplatform.lake.read.IdMap ids = l.ids(day);
            assertThat(ids.ids()).hasSize(39).doesNotContain("T-033").contains("T-032", "T-034");
            assertThat(ids.ids()).as("sorted").isSorted();
            java.util.Map<String, String> docs = new java.util.TreeMap<>();
            l.documents(day, docs::put);
            assertThat(java.util.Arrays.asList(ids.ids())).isEqualTo(List.copyOf(docs.keySet()));
            assertThat(l.document(day, ids.file("T-034"), "T-034")).isPresent();          // each id still finds its file
            assertThat(l.ids(day.minusDays(1)).ids()).hasSize(40).contains("T-033");
        }
    }

    /** Two deletes in a row from the same file: both rows are gone and the others are read once (not twice). */
    @ParameterizedTest
    @ValueSource(strings = {"native"})
    void twoSequentialDeletesFromOneFile(String engine) throws Exception {
        Path root = lake("lake-layout");
        LocalDate day = LocalDate.of(2026, 9, 30);
        try (NativeEngine writer = NativeEngine.create(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime())) {
            DeletionVectorFixture.delete(writer, root.resolve("desk/trade"), day.toString(), "T-033");
            DeletionVectorFixture.delete(writer, root.resolve("desk/trade"), day.toString(), "T-034");
        }
        try (LakeReader lake = com.ash.drishtiplatform.framework.lakehost.LakeReads.open("delta", Map.of("root", root.toString(), "domain", "desk"))) {
            TableSnapshot l = lake.table("trade").snapshot(com.ash.drishtiplatform.lake.spi.AsOf.LATEST).orElseThrow();
            assertThat(l.day(day).orElseThrow().files()).as("the day's files, each live once").hasSize(l.day(day.minusDays(1)).orElseThrow().files().size());
            java.util.Map<String, String> docs = new java.util.HashMap<>();
            l.documents(day, docs::put);
            assertThat(docs).hasSize(38).doesNotContainKeys("T-033", "T-034");
            assertThat(l.ids(day).ids()).hasSize(38).doesNotContain("T-033", "T-034");
        }
        LakeSourcePlugin p = LakeSourcePlugin.of("delta");
        p.start(DatedSourceContract.context(Map.of("layout.trade.search", "true", "layout.counterparty.search", "true", "root", root.toString(), "domain", "desk", "engine", engine)));
        try {
            assertThat(p.fetch(EntityRef.of("trade", "T-033"), AsOf.of(day))).isEmpty();
            assertThat(p.fetch(EntityRef.of("trade", "T-034"), AsOf.of(day))).isEmpty();
            assertThat(p.fetch(EntityRef.of("trade", "T-035"), AsOf.of(day))).isPresent();
            assertThat(p.search("trade", "", 100)).hasSize(38);
        } finally {
            p.close();
        }
    }
}
