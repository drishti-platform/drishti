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

import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * The connector files of config/connectors.examples/postgres (and the lake file config/lakes.examples/postgres) turn each data domain's store (of the enabled packs) into a postgres lake connector. With no database at
 * the configured URL the connectors still start (they reconnect once it is up), report themselves down, and the
 * server runs. The packs are the stock ones that declare a store: core (reference-store) and market_data (market-store); the banking packs'
 * stores (risk, credit, collateral) left the framework with the banking module.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=core,market_data",
        "DRISHTI_PG_URL=jdbc:postgresql://127.0.0.1:1/nowhere", "DRISHTI_PG_PASSWORD=none"})
class StoreProfilesTest {

    @DynamicPropertySource
    static void connectorFiles(DynamicPropertyRegistry r) {
        r.add("drishti.sources.connectors-dir", () -> Path.of(TestRoots.repo(), "config", "connectors.examples", "postgres").toString());
        r.add("lake.lakes.dir", () -> Path.of(TestRoots.repo(), "config", "lakes.examples", "postgres").toString());
    }

    @Autowired SourceRegistry registry;

    @Test
    void eachDomainStoreBecomesAPostgresLakeConnector() {
        for (String store : new String[] {"reference-store", "market-store"}) {
            assertThat(registry.failures()).doesNotContainKey(store);
            assertThat(registry.plugin(store)).as(store).isPresent();
            // the lake's tables are opened once the database answers; reads meanwhile fail and health says so
            assertThat(com.ash.drishtiplatform.api.lifecycle.HealthView.line(registry.plugin(store).orElseThrow().health())).as(store).startsWith("DOWN");
        }
        assertThat(registry.plugin("demo")).isPresent();
    }
}
