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
package com.ash.drishtiplatform.framework.server.bi.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import com.ash.drishtiplatform.framework.server.analytics.host.query.Layers;
import com.ash.drishtiplatform.framework.server.analytics.host.query.QueryProperties;

/**
 * An empty dated partition is valid only while the source can vouch for it: a source that cannot name its data version gives no
 * proof that the empty date stayed empty, so it is built again, not filed as valid for ever (i9c item 11 f).
 */
@Tag("kernel")
class LayersEmptyPartitionTest {

    @TempDir
    Path store;

    private Path emptyPartition(LocalDate d, String version) throws Exception {
        Path dir = store.resolve("table");
        Path pd = Files.createDirectories(dir.resolve("date=" + d));
        Files.write(pd.resolve("part.parquet"), new byte[1]);
        Files.writeString(pd.resolve("meta.json"), "{\"signature\":\"s\",\"rows\":0,\"buildId\":\"b\",\"file\":\"part.parquet\""
                + (version == null ? "" : ",\"sourceVersion\":\"" + version + "\"") + "}");
        return dir;
    }

    private Layers layers() {
        return new Layers(null, null, QueryProperties.defaults(store.toString()), Clock.systemUTC());
    }

    @Test
    void anEmptyPartitionWithoutAVersionIsBuiltAgain() throws Exception {
        LocalDate d = LocalDate.of(2026, 9, 1);
        assertThat(layers().valid(emptyPartition(d, null), d, "s", null)).isNull();
    }

    @Test
    void anEmptyPartitionTheSourceVouchesForStaysValid() throws Exception {
        LocalDate d = LocalDate.of(2026, 9, 1);
        assertThat(layers().valid(emptyPartition(d, "v1"), d, "s", "v1")).isNotNull();
    }

    @Test
    void aPartitionWithRowsWithoutAVersionStaysValid() throws Exception {
        LocalDate d = LocalDate.of(2026, 9, 1);
        Path dir = emptyPartition(d, null);
        Files.writeString(dir.resolve("date=" + d).resolve("meta.json"),
                "{\"signature\":\"s\",\"rows\":5,\"buildId\":\"b\",\"file\":\"part.parquet\"}");
        assertThat(layers().valid(dir, d, "s", null)).isNotNull();
    }
}
