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
package com.ash.drishtiplatform.framework.server.genui;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** {@code drishti.genui.enabled} off (the default) on a whole server: the controller and the catalogue do not exist, the routes answer 404. */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.sources.plugins.demo.settings.ticking=false", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class GenUiSwitchOffTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired ApplicationContext ctx;

    @Test
    void byDefaultTheRoutesAreAbsent() throws Exception {
        assertThat(ctx.getBeanNamesForType(GenUiController.class)).isEmpty();
        assertThat(ctx.getBeanNamesForType(GenUiCatalogue.class)).isEmpty();
        assertThat(ctx.getBeanNamesForType(GenUiDataController.class)).isEmpty();
        assertThat(ctx.getBeanNamesForType(GenUiCheck.class)).isEmpty();
        assertThat(ctx.getBeanNamesForType(GenUiAsk.class)).isEmpty();
        assertThat(ctx.getBeanNamesForType(GenUiAskController.class)).isEmpty();
        String bearer = "Bearer " + tokens.mint("ana", List.of("trader"), 300);
        mvc.perform(post("/api/v1/genui/fragments/search").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/genui/fragments/finance/limit-table").header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/genui/tables").header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/genui/ask").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"limits\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/genui/check").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content("{\"sutra\":\"x\"}"))
                .andExpect(status().isNotFound());
    }
}
