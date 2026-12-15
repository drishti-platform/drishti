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
package com.ash.drishtiplatform.framework.server.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.EngineHostSettings;
import com.ash.drishtiplatform.framework.enginehost.KindContracts;
import com.ash.drishtiplatform.framework.enginehost.Outputs;
import com.ash.drishtiplatform.framework.enginehost.PackUses;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/** The kept images in the disk budget, on Health and in the metrics (i11 V1): the folder, the figure {@code engine-images} and the series, over a host with one engine. */
@Tag("kernel")
class EngineImagesWiringTest {

    private static EngineHost host(Path root) throws Exception {
        Files.createDirectories(root.resolve("lib/engines"));
        Path config = Files.createDirectories(root.resolve("config/engines"));
        Files.writeString(config.resolve("second.yaml"), "drishti:\n  engines:\n    second:\n      enabled: true\n");
        EngineHostSettings s = EngineHostSettings.of(k -> null, root, root.resolve("config"), root.resolve("data"));
        EngineHost host = new EngineHost(s, EngineImagesWiringTest.class.getClassLoader(), new EngineHost.Ports(null, KindContracts.NONE, PackUses.NONE,
                text -> null, new Outputs(null), null, java.util.Set.of(), java.util.function.Function.identity(), id -> false, null));
        host.start();
        return host;
    }

    private static <T> ObjectProvider<T> provider(Class<T> type, T bean) {
        StaticListableBeanFactory f = new StaticListableBeanFactory();
        if (bean != null) {
            f.addBean("b", bean);
        }
        return f.getBeanProvider(type);
    }

    @Test
    void theFolderIsTheHostsKeptRootWithTheHostsLimitAndNothingWithoutAHost(@TempDir Path root) throws Exception {
        try (EngineHost host = host(root)) {
            host.keptLimitBytes(5L << 20);
            EngineImagesFolder f = new EngineImagesFolder(provider(EngineHost.class, host));
            assertThat(f.name()).isEqualTo("engines (kept images)");
            assertThat(f.path()).isEqualTo(root.resolve("data/cache/engine-images"));
            assertThat(f.limitBytes()).isEqualTo(5L << 20);
            assertThat(f.usedBytes()).isZero();
            assertThat(f.free(0)).isZero();
        }
        EngineImagesFolder none = new EngineImagesFolder(provider(EngineHost.class, null));
        assertThat(none.limitBytes()).isZero();
        assertThat(none.usedBytes()).isZero();
        assertThat(none.free(0)).isZero();
    }

    @Test
    @SuppressWarnings("unchecked")
    void healthShowsTheQueueTheDirAndNoDegradationWhenTheQueueIsQuiet(@TempDir Path root) throws Exception {
        try (EngineHost host = host(root)) {
            EngineImagesHealth h = new EngineImagesHealth(provider(EngineHost.class, host));
            assertThat(h.key()).isEqualTo("engine-images");
            Map<String, Object> v = (Map<String, Object>) h.value();
            assertThat(v).containsKeys("keptDir", "keptLimitBytes", "keptBytes", "builds", "engines", "legacyRemoved", "notes", "degraded");
            assertThat((List<?>) v.get("degraded")).isEmpty();
            assertThat((Map<String, Object>) v.get("builds")).containsKeys("limit", "running", "waiting", "counts");
        }
        Map<String, Object> none = (Map<String, Object>) new EngineImagesHealth(provider(EngineHost.class, null)).value();
        assertThat((List<?>) none.get("degraded")).isEmpty();
    }

    @Test
    void theBuildSeriesAreRegisteredAndReadWithoutError(@TempDir Path root) throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        try (EngineHost host = host(root)) {
            EngineBuildMetrics m = new EngineBuildMetrics(provider(io.micrometer.core.instrument.MeterRegistry.class, registry), provider(EngineHost.class, host));
            m.refresh();
            for (String name : List.of("drishti.engines.builds.running", "drishti.engines.builds.waiting", "drishti.engines.builds.limit",
                    "drishti.engines.builds.completed", "drishti.engines.builds.failed", "drishti.engines.builds.skips", "drishti.engines.builds.abandoned",
                    "drishti.engines.builds.wait.seconds", "drishti.engines.builds.build.seconds")) {
                assertThat(registry.find(name).meters()).as(name).isNotEmpty();
            }
            assertThat(registry.get("drishti.engines.builds.limit").gauge().value()).isGreaterThanOrEqualTo(1);
            registry.getMeters().forEach(x -> x.measure().forEach(y -> y.getValue()));
        }
    }
}
