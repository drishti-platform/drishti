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

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.framework.testkit.DatedSourceContract;
import com.ash.drishtiplatform.lake.load.LakeLoad;
import com.ash.drishtiplatform.lake.tck.DbContainers;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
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
 * The {@code postgres} plugin (a PostgreSQL lake read like Delta and Iceberg, DATA_LAKE_GUIDE.md section 2.8): a document is fetched from a schema the one loader
 * wrote, and the table's data version changes when the day is loaded again (the blotter and the caches follow it), without a restart.
 */
@Tag("containers")
class PostgresSourcePluginContainerTest {

    static final LocalDate DAY = LocalDate.of(2026, 11, 3);

    @TempDir
    Path tmp;

    private void load(String root, String note) throws Exception {
        Path drop = Files.createDirectories(tmp.resolve("drop"));
        Files.write(drop.resolve("trade." + DAY + ".jsonl"), List.of("{\"TRADE_ID\":\"T1\",\"NOTE\":\"" + note + "\",\"DESK\":\"FX\"}"));
        Path cfg = tmp.resolve("load-" + note + ".yaml");
        Files.writeString(cfg, "source:\n  files: '" + drop + "/*.jsonl'\n  id: TRADE_ID\n  promote: [DESK]\n"
                + "target:\n  format: postgres\n  path: '" + root + "/trading/trade'\n  domain: trading\n  kind: trade\n  mode: replace-date\n");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        int code = LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", cfg.toString(), "-q"}, new PrintStream(said, true, StandardCharsets.UTF_8));
        assertThat(code).as(said.toString(StandardCharsets.UTF_8)).isZero();
    }

    @Test
    void aDocumentIsReadFromTheSchemaAndAReloadChangesTheDataVersion() throws Exception {
        String root = "postgresql://" + DbContainers.postgresJdbcUrl().substring("jdbc:postgresql://".length()) + "/" + DbContainers.uniqueName("srcplugin");
        Map<String, String> env = Map.of("postgres.user", DbContainers.PG_USER, "postgres.password-env", "SRC_PG_PASSWORD", "SRC_PG_PASSWORD", DbContainers.PG_PASSWORD);
        DrishtiLake.use(DrishtiLake.build(env::get, env::keySet));
        LakeSourcePlugin p = LakeSourcePlugin.of("postgres");
        try {
            load(root, "first");
            Map<String, String> s = new HashMap<>(Map.of("root", root, "domain", "trading", "source-name", "trade-store", "kinds", "trade",
                    "id-map-disk.dir", tmp.resolve("cache/idmaps").toString(), "doc-disk-cache.dir", tmp.resolve("cache/docs").toString()));
            p.start(DatedSourceContract.context(s));
            assertThat(LakeSourcePlugin.of("postgres").manifest().name()).as("the id a connector file names").isEqualTo("postgres");
            assertThat(p.fetch(EntityRef.of("trade", "T1"), AsOf.of(DAY)).orElseThrow().data().get("NOTE").asText()).isEqualTo("first");
            String before = p.dataVersion("trade", DAY).orElseThrow();
            load(root, "second");
            p.refreshVersions();
            assertThat(p.dataVersion("trade", DAY).orElseThrow()).as("the version of a reloaded day").isNotEqualTo(before);
            assertThat(p.fetch(EntityRef.of("trade", "T1"), AsOf.of(DAY)).orElseThrow().data().get("NOTE").asText()).isEqualTo("second");
        } finally {
            p.close();
            DrishtiLake.use(null);
        }
    }
}
