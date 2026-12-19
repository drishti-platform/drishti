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

import com.ash.drishtiplatform.api.hot.Tier;
import com.ash.drishtiplatform.api.kernel.hot.HotFilter;
import com.ash.drishtiplatform.api.kernel.hot.HotStatus;
import com.ash.drishtiplatform.framework.server.ConnectorFixtures;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The window of a started server: a table of 22 business dates that was read hot before the restart is warm after it with nobody asking (the newest 5
 * resident, 15 mapped in all), a new date pushes the oldest out, and a date outside the window is read through the lake and leaves no file.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.connectors-dir=${drishti.test.dir}/connectors/hot-window", "drishti.rachana.hot-reload=false", "drishti.packs.enabled=finance",
        "drishti.loads.scheduler=false", "drishti.loads.dir=${drishti.test.dir}/loads-${random.uuid}", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.identity.iterations=1000", "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db",
        "drishti.hot.resident.mode=touch", "drishti.hot.freshness.interval=1h", "drishti.hot.warmup.at="})
class HotWindowServerTest {

    static {
        ConnectorFixtures.copy("hot-window");
    }

    @TempDir static Path tmp;

    @DynamicPropertySource
    static void lake(DynamicPropertyRegistry r) throws Exception {
        HotWindowLake.commit(tmp, tmp.resolve("lake"), HotWindowLake.NEWEST, 22);
        r.add("test-connectors.hotwindow.root", () -> tmp.resolve("lake").toString());
        Path hot = tmp.resolve("hot");
        Files.createDirectories(hot.resolve("lake/lake-hotwindow-trade/" + HotWindowLake.NEWEST));   // what the last run left: the table was read hot
        r.add("drishti.hot.dir", hot::toString);
    }

    @Autowired SourceRegistry sources;
    @Autowired HotMemoryConfiguration.HotNode hot;

    private void await(String what, BooleanSupplier done) throws InterruptedException {
        long end = System.nanoTime() + 30_000_000_000L;
        while (!done.getAsBoolean()) {
            assertThat(System.nanoTime()).as(() -> what + "; hot: " + entries() + "; the table holds " + HotWindowLake.plugin(sources).heldDates(HotWindowLake.KIND)).isLessThan(end);
            Thread.sleep(20);
        }
    }

    private List<HotStatus.Entry> entries() {
        return hot.service().status(HotFilter.ALL).entries().stream().filter(e -> e.target().equals("lake-hotwindow-trade") && !"ON_DISK".equals(e.state())).toList();
    }

    private List<LocalDate> dates(Tier tier) {
        return entries().stream().filter(e -> tier == null || e.tier() == tier).map(HotStatus.Entry::date).sorted(java.util.Comparator.reverseOrder()).toList();
    }

    private static List<LocalDate> newest(LocalDate from, int n) {
        return IntStream.range(0, n).mapToObj(from::minusDays).toList();
    }

    @Test
    void theNewestDatesAreWarmAfterTheStartAndAnOlderOneRollsOut() throws Exception {
        LocalDate d = HotWindowLake.NEWEST;
        await("the window is warm with no read", () -> dates(null).equals(newest(d, 15)) && dates(Tier.RESIDENT).equals(newest(d, 5)));
        HotStatus.Target t = hot.service().status(HotFilter.ALL).targets().stream().filter(x -> x.target().equals("lake-hotwindow-trade")).findFirst().orElseThrow();
        await("the warm-up has ended", () -> hot.service().status(HotFilter.ALL).targets().stream().anyMatch(x -> x.target().equals(t.target()) && x.lastFinish().isPresent()));
        assertThat(t.wanted()).isEqualTo(15);
        assertThat(HotWindowLake.hot(sources, d)).isTrue();
        assertThat(HotWindowLake.hot(sources, d.minusDays(14))).isTrue();
        assertThat(HotWindowLake.hot(sources, d.minusDays(15))).as("a date outside the window is read through the lake").isFalse();
        assertThat(hot.service().root().resolve("lake/lake-hotwindow-trade/" + d.minusDays(15))).as("and leaves no file").doesNotExist();

        HotWindowLake.commit(tmp, tmp.resolve("lake"), d.plusDays(1), 1);
        assertThat(sources.written(HotWindowLake.KIND)).as("the connector is told").isPositive();
        assertThat(HotWindowLake.plugin(sources).heldDates(HotWindowLake.KIND).orElseThrow()).contains(d.plusDays(1));
        await("the new date is in, the oldest is out", () -> dates(null).equals(newest(d.plusDays(1), 15)) && dates(Tier.RESIDENT).equals(newest(d.plusDays(1), 5)));
        assertThat(HotWindowLake.hot(sources, d.minusDays(14))).as("the date that rolled out").isFalse();
    }
}
