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

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * The demo profile (docs/guides/ADMIN_GUIDE.md, "Two demo users"): the development administrator and two demo users are made on the
 * first start with their roles and packs, each user opens only its packs' kinds, and the default-password warning names them all.
 * The analyst's packs are the stock modules' (core, gleif, market_data, news-and-markets); the kind that tells the two users apart is
 * core's counterparty (the analyst's, not the market_data reader's).
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.profile=demo", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.security.enabled=true",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.packs.enabled=default",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/demousers-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class DemoUsersTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;

    private String as(String user, String... roles) {
        return "Bearer " + tokens.mint(user, List.of(roles), 300);
    }

    @Test
    void theDemoProfileSeedsTheAdministratorAndTwoUsersWithTheirRolesAndPacks() throws Exception {
        String admin = as("drishti-dev-admin", "admin");
        mvc.perform(get("/api/v1/admin/users").header("Authorization", admin))
                .andExpect(jsonPath("$[*].username").value(hasItems("drishti-dev-admin", "drishti-dev-analyst", "drishti-dev-market")));
        mvc.perform(get("/api/v1/admin/users/drishti-dev-analyst").header("Authorization", admin))
                .andExpect(jsonPath("$.roles").value(hasItem("data-analyst")))
                .andExpect(jsonPath("$.packs").value(hasItems("core", "market_data")));
        mvc.perform(get("/api/v1/admin/users/drishti-dev-market").header("Authorization", admin))
                .andExpect(jsonPath("$.roles").value(hasItem("market-data-reader")))
                .andExpect(jsonPath("$.packs.length()").value(1));
        mvc.perform(get("/api/v1/admin/role-definitions/market-data-reader").header("Authorization", admin))
                .andExpect(jsonPath("$.kinds").value(hasItem("fx-spot"))).andExpect(jsonPath("$.kinds").value(not(hasItem("counterparty"))));
        mvc.perform(get("/api/v1/admin/role-definitions/data-analyst").header("Authorization", admin))
                .andExpect(jsonPath("$.kinds").value(hasItems("counterparty", "fx-spot")));
        mvc.perform(get("/api/v1/admin/status").header("Authorization", admin))
                .andExpect(jsonPath("$.defaultAdminPasswordInUse").value(true))
                .andExpect(jsonPath("$.defaultPasswordUsers").value(hasItems("drishti-dev-admin", "drishti-dev-analyst", "drishti-dev-market")));
    }

    @Test
    void eachDemoUserOpensOnlyItsKinds() throws Exception {
        String market = as("drishti-dev-market", "market-data-reader");
        mvc.perform(get("/api/v1/views/counterparty/CP-HALCYON").header("Authorization", market)).andExpect(status().isForbidden());
        String analyst = as("drishti-dev-analyst", "data-analyst");
        MvcResult cp = mvc.perform(get("/api/v1/views/counterparty/CP-HALCYON").header("Authorization", analyst)).andReturn();
        org.junit.jupiter.api.Assertions.assertNotEquals(403, cp.getResponse().getStatus(), "drishti-dev-analyst opens counterparties");
    }
}
