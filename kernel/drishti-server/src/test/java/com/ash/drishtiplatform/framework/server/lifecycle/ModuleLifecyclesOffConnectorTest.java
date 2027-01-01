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
package com.ash.drishtiplatform.framework.server.lifecycle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.framework.common.lifecycle.DependencyGraph;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.module.runtime.ModuleRuntime;
import com.ash.drishtiplatform.framework.packs.PackLifecycles;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A module's health counts its connectors that should run: one its settings switch off (off as shipped, or by an administrator) is a
 * choice, not a fault, and leaves the module UP; one that should run and is down still makes it DEGRADED.
 */
@Tag("kernel")
class ModuleLifecyclesOffConnectorTest {

    private static ModuleLifecycles module(String connectorState, Health connectorHealth) {
        ModuleRuntime runtime = mock(ModuleRuntime.class);
        when(runtime.loadedIds()).thenReturn(Set.of("news_x"));
        PackLifecycles packs = mock(PackLifecycles.class);
        when(packs.graph()).thenReturn(DependencyGraph.builder().node("module:news_x").node("connector:lookup_x")
                .depends("module:news_x", "connector:lookup_x", DependencyGraph.Edge.CONTAINS, false).build());
        SourceRegistry sources = mock(SourceRegistry.class);
        when(sources.connectorStatuses()).thenReturn(Map.of("lookup_x", new SourceRegistry.ConnectorStatus(connectorState, null, Instant.now())));
        when(sources.health("lookup_x")).thenReturn(connectorHealth);
        ModuleLifecycles m = new ModuleLifecycles(() -> runtime, packs, sources);
        m.sync("test");
        return m;
    }

    @Test
    void aConnectorItsSettingsSwitchOffLeavesItsModuleUp() {
        Health h = module("DISABLED", Health.down(Instant.now(), "disabled")).health("news_x");
        assertThat(h.state()).as(h.reasons().toString()).isEqualTo(Health.State.UP);
    }

    @Test
    void aPackThatUsesAConnectorItsSettingsSwitchOffHearsNothingOfIt() {
        SourceRegistry sources = mock(SourceRegistry.class);
        when(sources.connectorStatuses()).thenReturn(Map.of("off_x", new SourceRegistry.ConnectorStatus("DISABLED", null, Instant.now()),
                "down_x", new SourceRegistry.ConnectorStatus("FAILED", "no route to host", Instant.now())));
        when(sources.health("off_x")).thenReturn(Health.down(Instant.now(), "disabled"));
        when(sources.health("down_x")).thenReturn(Health.down(Instant.now(), "failed: no route to host"));
        assertThat(ModuleLifecycles.partHealth(sources).apply("off_x")).as("nothing to say: read as UP by the pack's roll-up").isNull();
        assertThat(ModuleLifecycles.partHealth(sources).apply("down_x").state()).isEqualTo(Health.State.DOWN);
    }

    @Test
    void aConnectorThatShouldRunAndIsDownStillDegradesItsModule() {
        Health h = module("FAILED", Health.down(Instant.now(), "failed: no route to host")).health("news_x");
        assertThat(h.state()).isEqualTo(Health.State.DEGRADED);
        assertThat(h.reasons().toString()).contains("connector:lookup_x");
    }
}
