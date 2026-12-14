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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;

/** One generic rule of the health answer: a figure whose value lists {@code degraded} reasons makes the whole status DEGRADED; an empty list or no such key changes nothing. */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.security.roles.reader.kinds[0]=curve"})
@AutoConfigureMockMvc
@Import(FunctionsTestBeans.class)
class HealthFunctionsFigureTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired FunctionsTestBeans.Figure figure;

    private String admin() {
        return "Bearer " + tokens.mint("u-admin", List.of("admin"), 300);
    }

    @AfterEach
    void reset() {
        figure.value = Map.of();
    }

    @Test
    void aFigureWithDegradedReasonsMakesTheAnswerDegraded() throws Exception {
        figure.value = Map.of("degraded", List.of("pk/a@1: nonexistent-dist is not installed"));
        mvc.perform(get("/api/v1/admin/health").header("Authorization", admin())).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DEGRADED"))
                .andExpect(jsonPath("$.functionsTestFigure.degraded[0]").value("pk/a@1: nonexistent-dist is not installed"));
    }

    @Test
    void anEmptyListOrNoKeyLeavesTheStatusAlone() throws Exception {
        figure.value = Map.of("degraded", List.of());
        String with = mvc.perform(get("/api/v1/admin/health").header("Authorization", admin())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        figure.value = Map.of("other", "x");
        String without = mvc.perform(get("/api/v1/admin/health").header("Authorization", admin())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        com.fasterxml.jackson.databind.ObjectMapper m = new com.fasterxml.jackson.databind.ObjectMapper();
        org.assertj.core.api.Assertions.assertThat(m.readTree(with).get("status").asText()).isEqualTo(m.readTree(without).get("status").asText());
        figure.value = Map.of("degraded", List.of("x"));
        String bad = m.readTree(mvc.perform(get("/api/v1/admin/health").header("Authorization", admin())).andReturn().getResponse().getContentAsString()).get("status").asText();
        org.assertj.core.api.Assertions.assertThat(bad).isEqualTo("DEGRADED");
    }

    @Test
    void theFunctionsFigureIsThereAndNotDegradedWhileComputeIsOff() throws Exception {
        mvc.perform(get("/api/v1/admin/health").header("Authorization", admin())).andExpect(status().isOk()).andExpect(jsonPath("$.functions.compute").value("off"))
                .andExpect(jsonPath("$.functions.degraded").isEmpty());
    }
}
