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

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.BulkRead;
import com.ash.drishtiplatform.api.SourceContext;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Freshness per store (i12 H13): the hot entry of a date is keyed by that date's own day stamp, whatever the store holds it in. After a load changes
 * one date, the next lease of THAT date builds a new file and reads the new rows; the leases of the other dates keep their file (no rebuild, the
 * same bytes). Delta, Iceberg and the files store here; PostgreSQL and Aerospike run the same fixture in the container tests.
 */
@Tag("kernel")
class LakeHotFreshnessTest {

    static final List<LocalDate> DATES = List.of(LakeSourceParityTest.D1, LakeSourceParityTest.D2, LakeSourceParityTest.D3);

    @ParameterizedTest
    @ValueSource(strings = {"delta", "iceberg", "files"})
    void aLoadOnOneDateRebuildsOnlyThatDatesHotFile(String store) throws Exception {
        Path root = Files.createTempDirectory("hot-fresh-" + store);
        LakeSourcePlugin p = LakeSourceParityTest.build(store, store, root.resolve("lake").toString());
        SourceContext original = p.context;
        LakeHotBulkTest.TestHot hot = new LakeHotBulkTest.TestHot(Files.createDirectories(root.resolve("hot")));
        LakeHotBulkTest.useHot(p, original, hot);
        try {
            Map<LocalDate, Integer> rows = new java.util.TreeMap<>();
            Map<LocalDate, byte[]> bytes = new java.util.TreeMap<>();
            Map<LocalDate, Path> files = new java.util.TreeMap<>();
            for (LocalDate d : DATES) {
                try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(d)).orElseThrow()) {
                    rows.put(d, b.rows());
                }
                files.put(d, hot.files.entrySet().stream().filter(e -> e.getKey().endsWith(" " + d)).map(Map.Entry::getValue).findFirst().orElseThrow());
                bytes.put(d, Files.readAllBytes(files.get(d)));
            }
            assertThat(hot.builds.get()).isEqualTo(3);
            assertThat(rows.get(LakeSourceParityTest.D1)).as("the fixture's first date holds 4 positions").isEqualTo(4);

            LakeSourceParityTest.load(store, root.resolve("lake") + "/desk/" + LakeSourceParityTest.KIND, Map.of(LakeSourceParityTest.D1, List.of(1, 2, 3)));
            p.refreshVersions();

            try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(LakeSourceParityTest.D1)).orElseThrow()) {
                assertThat(b.rows()).as(store + ": the loaded date reads the new rows through the hot memory").isEqualTo(3);
            }
            assertThat(hot.builds.get()).as(store + ": one rebuild, for the changed date").isEqualTo(4);
            for (LocalDate d : List.of(LakeSourceParityTest.D2, LakeSourceParityTest.D3)) {
                try (BulkRead b = p.bulk(LakeHotBulkTest.ASK.at(d)).orElseThrow()) {
                    assertThat(b.rows()).isEqualTo(rows.get(d));
                }
                assertThat(Files.readAllBytes(files.get(d))).as(store + " " + d + ": its hot file is untouched").isEqualTo(bytes.get(d));
            }
            assertThat(hot.builds.get()).as(store + ": the unchanged dates keep their files, no rebuild").isEqualTo(4);
        } finally {
            p.context = original;
            p.close();
        }
    }
}
