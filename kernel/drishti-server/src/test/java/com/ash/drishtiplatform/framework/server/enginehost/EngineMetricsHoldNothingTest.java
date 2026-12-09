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
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.framework.enginehost.KindContracts;
import com.ash.drishtiplatform.framework.enginehost.Outputs;
import com.ash.drishtiplatform.framework.enginehost.PackUses;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * An engine's series hold neither the engine nor the host: the registry outlives its context in the process (logback's and Spring
 * Boot's holders keep registries), so a function that captured the engine kept the engine, its data port and through it the context.
 */
@Tag("kernel")
class EngineMetricsHoldNothingTest {

    @Test
    void theRegistryKeepsNeitherTheEngineNorTheHost(@TempDir Path root) throws Exception {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        WeakReference<?>[] refs = register(root, registry);
        assertThat(registry.getMeters()).as("the engine's series are registered").isNotEmpty();
        long end = System.currentTimeMillis() + 10_000;
        while ((refs[0].get() != null || refs[1].get() != null) && System.currentTimeMillis() < end) {
            System.gc();
            Thread.sleep(50);
        }
        assertThat(refs[0].get()).as("the engine, with the registry alive").isNull();
        assertThat(refs[1].get()).as("the host, with the registry alive").isNull();
        registry.getMeters().forEach(m -> m.measure().forEach(x -> x.getValue()));   // a gone engine reads as no value, never an error
    }

    /** A host with one engine file and no JAR (a module's engine, not installed), its series registered; the host closed and dropped. */
    private static WeakReference<?>[] register(Path root, SimpleMeterRegistry registry) throws Exception {
        Files.createDirectories(root.resolve("lib/engines"));
        Path config = Files.createDirectories(root.resolve("config/engines"));
        Files.writeString(config.resolve("ccr.yaml"), "drishti:\n  engines:\n    ccr:\n      enabled: true\n");
        EngineHostSettings s = EngineHostSettings.of(k -> null, root, root.resolve("config"), root.resolve("data"));
        EngineHost host = new EngineHost(s, EngineMetricsHoldNothingTest.class.getClassLoader(), new EngineHost.Ports(null, KindContracts.NONE, PackUses.NONE,
                text -> null, new Outputs(null), null, java.util.Set.of(), java.util.function.Function.identity(), id -> false, null));
        host.start();
        assertThat(host.engines()).as("the not-installed engine is listed").isNotEmpty();
        HostedEngine h = host.engines().iterator().next();
        EngineHostConfiguration.metrics(registry, host, h);
        WeakReference<?>[] refs = {new WeakReference<>(h), new WeakReference<>(host)};
        host.close();
        return refs;
    }
}
