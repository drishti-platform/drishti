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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.lakehost.LakeRowsLoad;
import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import com.ash.drishtiplatform.lake.config.ConnectorLake;
import com.ash.drishtiplatform.lake.config.Lakes;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The store is per table (i12 storage T3): a {@code plugin: lake} connector over a table that is Iceberg inside a Delta lake reads it as
 * Iceberg, a connector over tables of two stores is refused in words (one connector per store).
 */
@Tag("kernel")
class LakeConnectorStoreOfTableTest {

    static final LocalDate DAY = LocalDate.of(2026, 10, 21);

    @TempDir
    Path tmp;

    private Lakes lakes(Path root) throws Exception {
        Path dir = Files.createDirectories(tmp.resolve("lakes"));
        Files.writeString(dir.resolve("main.yaml"), "lake: main\nformat: delta\nroot: " + root + "\ntables:\n  risk.trade: {format: iceberg}\n  risk.pnl: {}\n");
        return Lakes.read(dir, System::getenv);
    }

    @Test
    void aConnectorOverAnIcebergTableInADeltaLakeReadsIceberg() throws Exception {
        Path root = tmp.resolve("lake");
        LakeRowsLoad.load("iceberg", root.resolve("risk").resolve("trade").toString(), "risk", "trade", DAY, "append",
                List.of(new LakeRowsLoad.Row("T-1", "{\"id\":\"T-1\",\"value\":7}", Map.of("value", 7))), List.of("value"), List.of(), Map.of(), Map.of());
        Lakes lakes = lakes(root);
        Map<String, String> settings = new HashMap<>(ConnectorLake.expand("c", "lake", List.of("trade"), Map.of("lake", "main"), () -> lakes, x -> { }));
        assertThat(settings).containsEntry("format", "iceberg");
        assertThat(Files.isDirectory(root.resolve("risk").resolve("trade").resolve("metadata"))).as("the table is Iceberg on disk").isTrue();
        settings.putAll(Map.of("source-name", "mixed", "engine", "native", "doc-cache-mb", "0", "refresh-seconds", "600", "warm-dates", "0"));
        LakeSourcePlugin p = new LakeSourcePlugin();
        p.start(DatedSourceContract.context(settings));
        try {
            assertThat(p.fetch(EntityRef.of("trade", "T-1"), AsOf.of(DAY)).orElseThrow().data().get("value").asDouble()).isEqualTo(7.0);
        } finally {
            p.close();
        }
    }

    @Test
    void aConnectorOverTwoStoresIsRefusedInWords() throws Exception {
        Lakes lakes = lakes(tmp.resolve("lake"));
        assertThatThrownBy(() -> ConnectorLake.expand("both", "lake", List.of("trade", "pnl"), Map.of("lake", "main"), () -> lakes, x -> { }))
                .hasMessageContaining("reads tables of two stores").hasMessageContaining("one connector per store");
        assertThat(ConnectorLake.expand("p", "lake", List.of("pnl"), Map.of("lake", "main"), () -> lakes, x -> { })).containsEntry("format", "delta");
    }
}
