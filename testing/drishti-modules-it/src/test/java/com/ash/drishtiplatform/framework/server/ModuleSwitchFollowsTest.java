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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.common.resolution.ConfigResolution;
import com.ash.drishtiplatform.framework.identity.SwitchLedger;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.registry.AccessRegistry;
import com.ash.drishtiplatform.framework.server.lifecycle.ResolutionFollower;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * A module switched at run time (KERNEL_AND_MODULES.md section 18.7, inventory 8.6): one rebuild of the resolution, and the packs, the
 * connector templates and the inbox rules follow. Off: the module's packs unload, its templates and rules leave the resolution; on again: they
 * come back. The switches are entries of the switch ledger, as Admin records them. On the stock modules: external_data (world-economy) and
 * news_and_events (official-news, whose pack declares the connector officialnews-store). No stock module ships inbox rules (the
 * trading_systems module that did is the banking application's now), so the rules' part is not asserted here: the resolution rebuilds them
 * by the same switch as the templates.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.packs.enabled=official-news,world-economy", "drishti.modules.dir=${drishti.test.dir}/module-switches-${random.uuid}"})
class ModuleSwitchFollowsTest {

    @Autowired PackRegistry packs;
    @Autowired AccessRegistry access;
    @Autowired SwitchLedger ledger;

    /** A module switched for the cluster, as Admin records it: an entry of the switch ledger (decision S1), never a file. */
    private void switchModule(String id, boolean on) {
        ledger.set(List.of(new SwitchLedger.Change(SwitchLedger.MODULE, id, on)), "test", "test");
    }
    @Autowired ResolutionFollower follower;

    private List<String> names() {
        return packs.packs().stream().map(Pack::name).toList();
    }

    private static void until(String what, BooleanSupplier ok) throws InterruptedException {
        Instant end = Instant.now().plus(Duration.ofSeconds(120));
        while (!ok.getAsBoolean()) {
            if (Instant.now().isAfter(end)) {
                throw new AssertionError("timed out waiting for " + what);
            }
            Thread.sleep(50);
        }
    }

    /**
     * This server's own resolution (PackPaths: each Spring context keeps its own; the process-wide current one follows only the first server
     * of the JVM, so in a test fork holding other servers it is never this one's).
     */
    private ConfigResolution resolution() {
        return packs.resolution();
    }

    /** The connectors the loaded packs declare (a source system's connector lives in its pack, which follows its module). */
    private java.util.Set<String> connectors() {
        return packs.packs().stream().flatMap(p -> p.connectorTemplates().keySet().stream()).collect(java.util.stream.Collectors.toSet());
    }

    @Test
    void aModuleSwitchedOffIsGoneEverywhereAndSwitchedOnComesBack() throws Exception {
        assertThat(names()).contains("official-news", "world-economy");
        assertThat(connectors()).contains("officialnews-store", "macro-store");

        switchModule("external_data", false);
        // the packs unload from the server's new resolution, which is held a moment apart: wait for both
        until("world-economy to unload", () -> !names().contains("world-economy")
                && resolution().packs().off().containsKey("world-economy"));
        assertThat(names()).contains("official-news");                                        // nothing else moves
        assertThat(connectors()).contains("officialnews-store").doesNotContain("macro-store");

        switchModule("news_and_events", false);                                 // the module: its packs' connectors go with it
        until("the news_and_events packs and connectors to leave", () -> !names().contains("official-news")
                && !connectors().contains("officialnews-store"));

        switchModule("external_data", true);
        switchModule("news_and_events", true);
        until("world-economy back", () -> names().contains("world-economy") && connectors().contains("macro-store"));
        until("news_and_events back", () -> names().contains("official-news") && connectors().contains("officialnews-store"));
        assertThat(follower.followed()).isPositive();
    }
}
