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
package com.ash.drishtiplatform.framework.server.compute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Admin → Compute → Functions over HTTP: the rows with every column, the two writes (switch on again, check packages again) with a reason,
 * administrators only, each audited. The function source is a test's (a function switched off until cleared).
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.security.roles.reader.kinds[0]=curve"})
@AutoConfigureMockMvc
@Import(FunctionsTestBeans.class)
class ComputeFunctionsAdminTest {

    private static final String REF = "probe-pack/stuck@2";
    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired AuditLog audit;
    @Autowired FunctionsTestBeans.Stuck stuck;

    private String as(String role) {
        return "Bearer " + tokens.mint("u-" + role, List.of(role), 300);
    }

    private static final String CLEAR = "/api/v1/admin/compute/functions/clear";
    private static final String RECHECK = "/api/v1/admin/compute/functions/recheck";

    @Test
    void theOverviewListsEveryFunctionWithAllTheColumns() throws Exception {
        stuck.off.set(true);
        JsonNode o = new ObjectMapper().readTree(mvc.perform(get("/api/v1/admin/compute").header("Authorization", as("admin"))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        JsonNode row = null;
        for (JsonNode f : o.get("functions")) {
            if (REF.equals(f.get("ref").asText())) {
                row = f;
            }
        }
        assertThat(row).as("the row of " + REF + " in " + o.get("functions")).isNotNull();
        for (String col : new String[] {"ref", "owner", "source", "version", "pool", "state", "reason", "pure", "mergeable", "result", "calls", "failures", "retries",
                "p50", "p95", "lastError", "lastErrorAt", "lastCallAt", "switchedOff"}) {
            assertThat(row.has(col)).as(col).isTrue();
        }
        assertThat(row.get("source").asText()).isEqualTo("python");
        assertThat(row.get("version").asText()).isEqualTo("2");
        assertThat(row.get("pool").asText()).isEqualTo("fn-probe-pack-functions");
        assertThat(row.get("state").asText()).isEqualTo("OFF");
        assertThat(row.get("switchedOff").asBoolean()).isTrue();
    }

    @Test
    void clearNeedsAReasonAndAKnownSwitchedOffFunctionAndAnAdministrator() throws Exception {
        stuck.off.set(true);
        mvc.perform(post(CLEAR).header("Authorization", as("admin")).contentType(MediaType.APPLICATION_JSON).content("{\"ref\":\"" + REF + "\",\"reason\":\" \"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail", containsString("a reason is required")));
        mvc.perform(post(CLEAR).header("Authorization", as("admin")).contentType(MediaType.APPLICATION_JSON).content("{\"ref\":\"probe-pack/none@1\",\"reason\":\"x\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.detail", containsString("probe-pack/none@1 is not switched off")));
        mvc.perform(post(CLEAR).header("Authorization", as("reader")).contentType(MediaType.APPLICATION_JSON).content("{\"ref\":\"" + REF + "\",\"reason\":\"x\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post(RECHECK).header("Authorization", as("reader")).contentType(MediaType.APPLICATION_JSON).content("{\"pack\":\"probe-pack\",\"reason\":\"x\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/admin/compute").header("Authorization", as("reader"))).andExpect(status().isForbidden());
    }

    @Test
    void clearingASwitchedOffFunctionSwitchesItOnAndIsAudited() throws Exception {
        stuck.off.set(true);
        mvc.perform(post(CLEAR).header("Authorization", as("admin")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"ref\":\"" + REF + "\",\"reason\":\"the wheel was fixed\"}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.ref").value(REF)).andExpect(jsonPath("$.state").value("AVAILABLE")).andExpect(jsonPath("$.switchedOff").value(false));
        assertThat(audit.recent(50, REF)).extracting(AuditLog.Event::action).contains("function-clear");
        mvc.perform(post(CLEAR).header("Authorization", as("admin")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"ref\":\"" + REF + "\",\"reason\":\"again\"}")).andExpect(status().isNotFound());
    }

    @Test
    void aPackWithNoFunctionsHasNothingToCheckAgain() throws Exception {
        mvc.perform(post(RECHECK).header("Authorization", as("admin")).contentType(MediaType.APPLICATION_JSON).content("{\"pack\":\"no-such-pack\",\"reason\":\"x\"}"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.detail", containsString("no-such-pack has no functions")));
        mvc.perform(post(RECHECK).header("Authorization", as("admin")).contentType(MediaType.APPLICATION_JSON).content("{\"pack\":\"no-such-pack\"}"))
                .andExpect(status().isBadRequest());
    }
}
