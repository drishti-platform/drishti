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
package com.ash.drishtiplatform.framework.server.hot;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.BulkRead;
import com.ash.drishtiplatform.api.BulkRequest;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.engine.source.SourcesProperties;
import com.ash.drishtiplatform.framework.lakehost.DrishtiLake;
import com.ash.drishtiplatform.framework.server.loads.LoadService.Announcement;
import com.ash.drishtiplatform.framework.server.loads.LoadService;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * The hot memory of a started server over a real Delta table: a date read hot, data committed to the table, and the signal that tells this server.
 * The connector looks at its table's version once an hour here, so only the signal can bring the new data.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.packs.enabled=finance", "drishti.loads.scheduler=false",
        "drishti.loads.dir=${drishti.test.dir}/loads-${random.uuid}", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db", "drishti.hot.dir=${drishti.test.dir}/hot-${random.uuid}",
        "drishti.hot.resident.mode=touch", "drishti.hot.freshness.interval=1h"})
class HotLakeServerTest {

    private static final String KIND = "trade";
    private static final String CONNECTOR = "hotlake";
    private static final LocalDate D = LocalDate.of(2026, 9, 29);

    /** Shorter than the server's first timed check (30 s after its start), so only the signal can pass. */
    private static final int SIGNAL_SECONDS = 15;

    @Autowired SourceRegistry sources;
    @Autowired LoadService loads;
    @Autowired HotMemoryConfiguration.HotNode hot;

    @TempDir Path tmp;

    /** Commits one version of the date: {@code rows} entities whose column and vector both carry {@code version}. */
    private void commit(int version, int rows) throws Exception {
        Path in = Files.createDirectories(tmp.resolve("rows-" + version));
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < rows; i++) {
            lines.add("{\"domain\":\"hotdesk\",\"kind\":\"trade\",\"id\":\"T" + i + "\",\"date\":\"" + D + "\",\"doc\":\"{\\\"TRADE_ID\\\":\\\"T" + i + "\\\",\\\"QTY\\\":" + version
                    + ".0,\\\"SCEN\\\":[" + version + ".0," + version + ".0]}\",\"columns\":{\"QTY\":" + version + ".0}}");
        }
        Files.write(in.resolve(KIND + "." + D + ".jsonl"), lines, StandardCharsets.UTF_8);
        Path config = tmp.resolve("load-" + version + ".yaml");
        Files.writeString(config, "source:\n  files: '" + in + "/*'\n  format: loader-rows\n  promote: [QTY]\n  vectors: [SCEN]\ntarget:\n  format: delta\n  path: '"
                + tmp.resolve("lake/hotdesk/" + KIND) + "'\n  domain: hotdesk\n  kind: " + KIND + "\n  mode: replace-date\n");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int code = com.ash.drishtiplatform.lake.load.LakeLoad.run(DrishtiLake.runtime(), new String[] {"--config", config.toString()},
                new PrintStream(out, true, StandardCharsets.UTF_8));
        assertThat(code).as(out.toString(StandardCharsets.UTF_8)).isZero();
    }

    @BeforeEach
    void connector() throws Exception {
        commit(1, 3);
        sources.apply(CONNECTOR, new SourcesProperties.ConnectorSettings("delta", true, List.of(KIND), Map.of("root", tmp.resolve("lake").toString(), "domain", "hotdesk",
                "layout.trade.columns", "QTY", "layout.trade.vectors", "SCEN", "refresh-seconds", "3600")));
    }

    @AfterEach
    void gone() {
        sources.remove(CONNECTOR);
    }

    private SourcePlugin plugin() {
        return sources.plugins().stream().filter(p -> p.manifest().name().equals(CONNECTOR)).findFirst().orElseThrow();
    }

    /** The version the date is served in, hot: one and the same in every row's column and vector. */
    private double served() throws Exception {
        try (BulkRead b = plugin().bulk(new BulkRequest(KIND, AsOf.of(D), List.of("QTY"), List.of("SCEN"), null, null)).orElseThrow()) {
            assertThat(b.stamp()).as("read hot").isNotNull();
            assertThat(b.rows()).isEqualTo(3);
            double v = b.columns().numbers("QTY").get(0);
            for (int i = 0; i < b.rows(); i++) {
                assertThat(b.columns().numbers("QTY").get(i)).isEqualTo(v);
                assertThat(b.doubles("SCEN").value(i, 0)).isEqualTo(v);
            }
            return v;
        }
    }

    private CountDownLatch rebuilt() {
        CountDownLatch l = new CountDownLatch(1);
        hot.service().onRefreshed(ev -> {
            if (ev.date().equals(D) && ev.target().contains(CONNECTOR)) {
                l.countDown();
            }
        });
        return l;
    }

    @Test
    void aLoadAnnouncedRightAfterItsCommitIsServedWithoutWaitingForTheInterval() throws Exception {
        assertThat(served()).isEqualTo(1);                                // the connector now holds the table's version
        commit(2, 3);
        CountDownLatch rebuilt = rebuilt();
        loads.announce("finance", new Announcement(KIND, D.toString(), null, "ready", 3L, 0L, "test", "b-" + UUID.randomUUID(), null, null), "tester");
        assertThat(rebuilt.await(SIGNAL_SECONDS, TimeUnit.SECONDS)).as("the load event rebuilt the date").isTrue();
        assertThat(served()).isEqualTo(2);
    }

    @Test
    void dataThisServerWroteItselfIsServedWithoutWaitingForTheInterval() throws Exception {
        assertThat(served()).isEqualTo(1);
        commit(2, 3);
        CountDownLatch rebuilt = rebuilt();
        sources.written(KIND);
        assertThat(rebuilt.await(SIGNAL_SECONDS, TimeUnit.SECONDS)).as("the written signal rebuilt the date").isTrue();
        assertThat(served()).isEqualTo(2);
    }
}
