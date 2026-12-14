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
package com.ash.drishtiplatform.framework.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourceRouter;
import com.ash.drishtiplatform.framework.engine.source.SourcesProperties;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.framework.plugin.delta.AerospikeSourcePlugin;
import com.ash.drishtiplatform.framework.plugin.delta.DeltaSourcePlugin;
import com.ash.drishtiplatform.lake.load.LakeLoad;
import com.ash.drishtiplatform.lake.tck.DbContainers;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The router window (DATA_LAKE_GUIDE.md section 2.9): Aerospike keeps the recent days and Delta the rest. Two connectors serve one kind, the Aerospike
 * one first in read order; a day the Aerospike lake does not hold answers empty and the router asks the next source (the coverage of
 * {@code SourceRouter}), so an old day is read from Delta and a recent one from Aerospike.
 */
@Tag("containers")
class RouterWindowContainerTest {

    static final LocalDate OLD = LocalDate.of(2026, 11, 2);
    static final LocalDate RECENT = LocalDate.of(2026, 11, 3);

    @TempDir
    Path tmp;

    private void load(String format, String root, LocalDate day, String note) throws Exception {
        Path drop = Files.createDirectories(tmp.resolve("drop-" + format + "-" + day));
        Files.write(drop.resolve("trade." + day + ".jsonl"), List.of("{\"TRADE_ID\":\"T1\",\"NOTE\":\"" + note + "\"}"));
        Path cfg = tmp.resolve("load-" + format + "-" + day + ".yaml");
        Files.writeString(cfg, "source:\n  files: '" + drop + "/*.jsonl'\n  id: TRADE_ID\n  promote: [TRADE_ID]\n"
                + "target:\n  format: " + format + "\n  path: '" + root + "/trading/trade'\n  domain: trading\n  kind: trade\n");
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        int code = LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", cfg.toString(), "-q"}, new PrintStream(said, true, StandardCharsets.UTF_8));
        assertThat(code).as(said.toString(StandardCharsets.UTF_8)).isZero();
    }

    /** One entity read: a source that does not hold the day answers empty and the router asks the next (a whole-kind read takes the first source only). */
    private String note(SourceRouter router, LocalDate day) throws Exception {
        return router.fetch(new EntityRef("trade", "T1"), AsOf.of(day)).get(30, java.util.concurrent.TimeUnit.SECONDS).data().get("NOTE").asText();
    }

    @Test
    void anOldDayComesFromDeltaARecentOneFromAerospike() throws Exception {
        DbContainers.Endpoint e = DbContainers.aerospike();
        String asRoot = "aerospike://" + e.host() + ":" + e.port() + "/" + DbContainers.AEROSPIKE_NAMESPACE;
        String deltaRoot = Files.createDirectories(tmp.resolve("lake-delta")).toString();
        load("delta", deltaRoot, OLD, "delta-old");
        load("delta", deltaRoot, RECENT, "delta-recent");
        load("aerospike", asRoot, RECENT, "aerospike-recent");              // the window: only the recent day lives in Aerospike
        Map<String, Map<String, String>> connectors = new LinkedHashMap<>();
        for (String[] c : new String[][] {{"trade-hot", asRoot}, {"trade-cold", deltaRoot}}) {
            Map<String, String> m = new LinkedHashMap<>();
            m.put("root", c[1]);
            m.put("domain", "trading");
            m.put("source-name", c[0]);
            m.put("id-map-disk.dir", tmp.resolve("cache-" + c[0] + "/idmaps").toString());
            m.put("doc-disk-cache.dir", tmp.resolve("cache-" + c[0] + "/docs").toString());
            connectors.put(c[0], m);
        }
        var cfg = new LinkedHashMap<String, SourcesProperties.ConnectorSettings>();
        cfg.put("trade-hot", new SourcesProperties.ConnectorSettings("aerospike", true, List.of("trade"), connectors.get("trade-hot")));
        cfg.put("trade-cold", new SourcesProperties.ConnectorSettings("delta", true, List.of("trade"), connectors.get("trade-cold")));
        var props = new SourcesProperties(Map.of(), null, Map.of(), Duration.ofSeconds(5), null, cfg, tmp.toString(), null, null, null);
        SourceRegistry registry = new SourceRegistry(List.of(new DeltaSourcePlugin(), new AerospikeSourcePlugin()), props, new JsonCodec());
        SourceRouter router = new SourceRouter(registry, props, Executors.newVirtualThreadPerTaskExecutor());
        router.bind(Map.of("trade", List.of("trade-hot", "trade-cold")));
        assertThat(note(router, RECENT)).as("the recent day is in the window").isEqualTo("aerospike-recent");
        assertThat(note(router, OLD)).as("the old day left the window: Delta answers").isEqualTo("delta-old");
    }
}
