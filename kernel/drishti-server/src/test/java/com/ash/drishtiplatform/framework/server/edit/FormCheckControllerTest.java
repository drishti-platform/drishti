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
package com.ash.drishtiplatform.framework.server.edit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * {@code POST /api/v1/forms/check} (RACHANA_REFERENCE.md section 10) for the workplan test pack's project desk: its real form through HTTP, a person who may not
 * open the form's kind refused, and one business "today" for the check and the draft save (the form expressions themselves are the framework's
 * FormCheckAnswerTest).
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        "drishti.packs.enabled=workplan",
        "drishti.business-date.today=2026-11-06",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/formcheck-${random.uuid}.db",
        "drishti.security.roles.planner.kinds[0]=*", "drishti.security.roles.planner.raw=true", "drishti.security.roles.planner.edit=true",
        "drishti.security.roles.outsider.kinds[0]=vendor"})
@AutoConfigureMockMvc
class FormCheckControllerTest {

    private final ObjectMapper json = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;

    @Test
    void theBookDesksFormIsCheckedThroughHttpAsTheCaller() throws Exception {
        String tia = "Bearer " + tokens.mint("tia", List.of("planner"), 300);
        String body = "{\"sutra\":\"project-desk\",\"panel\":\"trades\",\"values\":{\"estimate\":\"-5\"},\"step\":\"what\"}";
        String out = mvc.perform(post("/api/v1/forms/check").header("Authorization", tia).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode a = json.readTree(out);
        assertThat(a.path("issues").findValuesAsText("message")).anyMatch(m -> m.startsWith("Estimate is at least"));
        assertThat(a.path("typed").path("estimate").decimalValue()).isEqualByComparingTo("-5");
        mvc.perform(post("/api/v1/forms/check").header("Authorization", tia).contentType(MediaType.APPLICATION_JSON)
                .content("{\"sutra\":\"project-desk\",\"panel\":\"nope\",\"values\":{}}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/forms/check").header("Authorization", tia).contentType(MediaType.APPLICATION_JSON)
                .content("{\"sutra\":\"no-such-sutra\",\"panel\":\"trades\",\"values\":{}}")).andExpect(status().isNotFound());
    }

    @Test
    void aPersonWhoMayNotOpenTheFormsKindIsRefusedAndNoTokenIsRefused() throws Exception {
        String body = "{\"sutra\":\"project-desk\",\"panel\":\"trades\",\"values\":{}}";
        String out = "Bearer " + tokens.mint("olga", List.of("outsider"), 300);
        mvc.perform(post("/api/v1/forms/check").header("Authorization", out).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().is4xxClientError());
        mvc.perform(post("/api/v1/forms/check").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isUnauthorized());
    }

    /** One "today": the check as people type, the draft save and the edit handler read the business date, not the clock. */
    @Test
    void theCheckAndTheDraftSaveReadTheSameBusinessToday() throws Exception {
        String tia = "Bearer " + tokens.mint("tia", List.of("planner"), 300);
        for (String[] c : new String[][] {{"2026-11-05", "yes"}, {"2026-11-06", "no"}}) {
            String body = "{\"sutra\":\"project-desk\",\"panel\":\"trades\",\"values\":{\"due_date\":\"" + c[0] + "\"},\"step\":\"what\"}";
            JsonNode a = json.readTree(mvc.perform(post("/api/v1/forms/check").header("Authorization", tia).contentType(MediaType.APPLICATION_JSON)
                    .content(body)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
            assertThat(a.path("issues").findValuesAsText("message").stream().anyMatch(m -> m.contains("on or after 2026-11-06"))).as("check " + c[0])
                    .isEqualTo(c[1].equals("yes"));
            String draft = "{\"kind\":\"project-tasks\",\"id\":\"PRJ-ATLAS\",\"sutra\":\"project-desk\",\"panel\":\"trades\",\"mode\":\"new\","
                    + "\"records\":[{\"values\":{\"due_date\":\"" + c[0] + "\"}}]}";
            String got = mvc.perform(post("/api/v1/drafts").header("Authorization", tia).contentType(MediaType.APPLICATION_JSON).content(draft))
                    .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(got.contains("on or after 2026-11-06")).as("draft save " + c[0]).isEqualTo(c[1].equals("yes"));
        }
    }
}
