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
package com.ash.drishti.server;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishti.server.security.TokenVerifier;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/** The health page's data: connectors with their traffic, packs with their Sutras and connectors, live figures; admins only. */
@Tag("module")
@Tag("module-banking")
@SpringBootTest(properties = {"drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=finance",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long"})
@AutoConfigureMockMvc
class HealthApiTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired com.ash.drishti.server.api.PoolMetrics pools;
    @Autowired io.micrometer.core.instrument.MeterRegistry meters;

    private String as(String role) {
        return "Bearer " + tokens.mint("u-" + role, List.of(role), 60);
    }

    @Test
    void reportsConnectorsPacksAndLiveForAdminsOnly() throws Exception {
        mvc.perform(get("/api/v1/views/trade/IRS-48213").header("Authorization", as("admin"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.provenance.updatedAt").exists())          // how old the data is
                .andExpect(jsonPath("$.provenance.stale").value(false));
        mvc.perform(get("/api/v1/views/trade/NOPE-1").header("Authorization", as("admin")));
        mvc.perform(get("/api/v1/admin/health").header("Authorization", as("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").exists())
                .andExpect(jsonPath("$.sutras.hotReload").value(org.hamcrest.Matchers.oneOf("WATCHING", "POLLING")))         // GRAM-02: a stopped watcher shows here
                .andExpect(jsonPath("$.sources[?(@.name=='demo')].status").value(hasItem("UP")))
                .andExpect(jsonPath("$.sources[?(@.name=='demo')].lastUpdate").value(hasItem(org.hamcrest.Matchers.notNullValue())))
                .andExpect(jsonPath("$.sources[?(@.name=='demo')].stale").value(hasItem(false)))
                .andExpect(jsonPath("$.sources[?(@.name=='demo')].reads.found").value(hasItem(greaterThan(0))))
                .andExpect(jsonPath("$.sources[?(@.name=='demo')].reads.notHeld").value(hasItem(greaterThan(0))))
                .andExpect(jsonPath("$.sources[?(@.name=='demo')].reads.p99Ms").exists())
                .andExpect(jsonPath("$.packs[?(@.name=='finance')].sutras").value(hasItem(greaterThan(0))))
                .andExpect(jsonPath("$.packs[?(@.name=='finance')].connectors[*]").value(hasItem("finance-lake")))
                // the test machine has no finance lake: its connector is down, so the pack and the whole are degraded
                .andExpect(jsonPath("$.packs[?(@.name=='finance')].status").value(hasItem("DEGRADED")))
                .andExpect(jsonPath("$.status").value("DEGRADED"))
                .andExpect(jsonPath("$.server.heapMaxMb").value(greaterThan(0)))
                // what a long run exhausts (the 2.9.6 direct-memory exhaustion): direct and mapped memory, open files
                .andExpect(jsonPath("$.server.directMaxBytes").isNumber())
                .andExpect(jsonPath("$.server.directUsedBytes").exists())
                .andExpect(jsonPath("$.server.directPercent").exists())
                .andExpect(jsonPath("$.server.directWarning").isBoolean())
                .andExpect(jsonPath("$.server.mappedUsedBytes").exists())
                .andExpect(jsonPath("$.tmp.jvmTmpdirPassed").value(true))           // surefire passes -Djava.io.tmpdir=: no warning on the page
                .andExpect(jsonPath("$.tmp.jvmTmpdirWarning").value(""))
                .andExpect(jsonPath("$.live.streams").exists());
        mvc.perform(get("/api/v1/admin/health").header("Authorization", as("trader"))).andExpect(status().isForbidden());
    }

    @Test
    void reportsTheIdentityDatabasePoolAndEverySourceCarriesAPoolField() throws Exception {
        mvc.perform(get("/api/v1/admin/health").header("Authorization", as("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.identityPool.exempt").value(true))                        // the default identity database is SQLite: embedded
                .andExpect(jsonPath("$.identityPool.max").value(8))
                .andExpect(jsonPath("$.identityPool.inUse").exists())
                .andExpect(jsonPath("$.identityPool.waiting").exists())
                .andExpect(jsonPath("$.identityPool.longestBorrowMillis").exists())
                .andExpect(jsonPath("$.poolsAttention").isEmpty())
                .andExpect(jsonPath("$.sources[?(@.name=='demo')].pool").value(hasItem(org.hamcrest.Matchers.nullValue())));   // the demo source holds no database
        pools.refresh();                                                                        // the gauges, one series per connector
        org.assertj.core.api.Assertions.assertThat(meters.find("drishti.db.pool.max").tag("connector", "identity").gauge().value()).isEqualTo(8);
        org.assertj.core.api.Assertions.assertThat(meters.find("drishti.db.pool.in_use").tag("connector", "identity").gauge()).isNotNull();
    }

    /** 2.9.7 (O7): Health, Disk: every folder Drishti fills against its cap, and the disk's free space against the guard. */
    @Test
    void reportsTheDiskFoldersAndTheGuard() throws Exception {
        mvc.perform(get("/api/v1/admin/health").header("Authorization", as("admin"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.disk.freeBytes").isNumber()).andExpect(jsonPath("$.disk.guardBytes").isNumber())
                .andExpect(jsonPath("$.disk.state").exists())
                .andExpect(jsonPath("$.disk.folders[*].name").value(org.hamcrest.Matchers.hasItems("var/hot", "ccr/hot", "bi-store", "dumps")))
                .andExpect(jsonPath("$.disk.folders[?(@.name == 'var/hot')].limitBytes").value(org.hamcrest.Matchers.everyItem(
                        org.hamcrest.Matchers.greaterThan(0L))));
    }

    @Test
    void thePublicAboutNeedsNoSignInAndSaysNothingAboutTheData() throws Exception {
        mvc.perform(get("/public/about")).andExpect(status().isOk())
                .andExpect(jsonPath("$.version").exists())
                .andExpect(jsonPath("$.signIn.password").value(true))
                .andExpect(jsonPath("$.packs").doesNotExist())
                .andExpect(jsonPath("$.sources").doesNotExist());
    }
}
