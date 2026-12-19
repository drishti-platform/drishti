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

import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.framework.server.ConnectorFixtures;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** {@code drishti.hot.enabled=false} on a started server: every read goes through the lake, right, and no hot file is written. */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.hot.enabled=false", "drishti.sources.connectors-dir=${drishti.test.dir}/connectors/hot-window", "drishti.rachana.hot-reload=false", "drishti.packs.enabled=finance",
        "drishti.loads.scheduler=false", "drishti.loads.dir=${drishti.test.dir}/loads-${random.uuid}", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.identity.iterations=1000", "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db",
        "drishti.hot.resident.mode=touch", "drishti.hot.freshness.interval=1h", "drishti.hot.warmup.at="})
class HotSwitchedOffServerTest {

    static {
        ConnectorFixtures.copy("hot-window");
    }

    @TempDir static Path tmp;

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        HotWindowLake.commit(tmp, tmp.resolve("lake"), HotWindowLake.NEWEST, 2);
        r.add("test-connectors.hotwindow.root", () -> tmp.resolve("lake").toString());
        r.add("drishti.hot.dir", () -> tmp.resolve("hot").toString());
    }

    @Autowired SourceRegistry sources;
    @Autowired HotMemoryConfiguration.HotNode hot;

    @Test
    void everyReadIsColdAndNoFileIsWritten() throws Exception {
        assertThat(HotWindowLake.hot(sources, HotWindowLake.NEWEST)).isFalse();
        assertThat(HotWindowLake.hot(sources, HotWindowLake.NEWEST.minusDays(1))).isFalse();
        assertThat(hot.service().status(HotFilter.ALL).entries()).isEmpty();
        try (var files = Files.walk(tmp.resolve("hot"))) {
            assertThat(files.filter(f -> f.toString().endsWith(".hot"))).isEmpty();
        }
        assertThat(String.join(" ", hot.service().health().reasons())).contains("every read is COLD");
    }
}
