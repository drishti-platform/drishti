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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/** {@code drishti.genui.enabled=true} on a whole server: the routes answer to a signed-in user only; the bundled library fragments are found. */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.genui.enabled=true", "drishti.security.enabled=true",
        "drishti.rachana.libraries.bundled-names=core,ai,ops,finance",
        "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.sources.plugins.demo.settings.ticking=false", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/identity-${random.uuid}/identity.db"})
@AutoConfigureMockMvc
class GenUiSwitchOnTest {

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired GenUiCatalogue catalogue;
    @Autowired com.ash.drishtiplatform.framework.server.security.PackAccess packs;
    @Autowired GenUiVisibility visibility;
    @Autowired org.springframework.context.ApplicationContext ctx;

    @Test
    void switchedOnTheRoutesAnswerToASignedInUserOnly() throws Exception {
        mvc.perform(post("/api/v1/genui/fragments/search").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/genui/fragments/finance/limit-table")).andExpect(status().isUnauthorized());
        String bearer = "Bearer " + tokens.mint("ana", List.of("trader"), 300);
        var out = mvc.perform(post("/api/v1/genui/fragments/search").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"query\":\"limits\"}")).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(out).contains("finance/limit-table@1");
        mvc.perform(get("/api/v1/genui/fragments/finance/limit-table").header("Authorization", bearer)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/genui/fragments/finance/nothing").header("Authorization", bearer)).andExpect(status().isNotFound());
        assertThat(catalogue.size()).isGreaterThan(20);
        // GenUI on, AI off (the default): the Ask loop and its route do not exist
        assertThat(ctx.getBeanNamesForType(GenUiAsk.class)).isEmpty();
        mvc.perform(post("/api/v1/genui/ask").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"limits\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/genui/ask").header("Authorization", bearer)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/genui/tables")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/genui/check").contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isUnauthorized());
        var tables = mvc.perform(get("/api/v1/genui/tables").header("Authorization", bearer)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(tables).startsWith("{\"tables\":[");
        mvc.perform(get("/api/v1/genui/tables/no_such_table").header("Authorization", bearer)).andExpect(status().isNotFound());
        // a read token (a read-post) may check; the text is compiled as the caller, a table nobody offered is refused with the caller's own names
        var checked = mvc.perform(post("/api/v1/genui/check").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"sutra\":\"rachana: 1.2\\nsutra: s\\nversion: 1\\ndata:\\n  t: { table: no_such_table }\\npanels: []\\n\"}")).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(checked).contains("\"ok\":false").contains("RGK-111");
    }

    @Test
    void thePacksOfTheRunningServerFollowTheirSwitch() throws Exception {
        String bearer = "Bearer " + tokens.mint("ana", List.of("*"), 300);
        var all = new com.fasterxml.jackson.databind.ObjectMapper().readTree(mvc.perform(post("/api/v1/genui/fragments/search")
                .header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON).content("{\"limit\":25,\"library\":\"kit\"}"))
                .andReturn().getResponse().getContentAsString());
        assertThat(all.get("count").asInt()).as("the UI kit's fragments are offered as library kit").isGreaterThan(0);
        // the running server's own switches, read through the rule the controller uses (no installed pack ships a fragment folder here)
        var ana = new com.ash.drishtiplatform.api.kernel.api.security.Principal("ana", List.of("*"));
        var rule = visibility.of(ana);
        var text = "fragment: f\nversion: 1\n";
        var inPack = new GenUiCatalogue.Entry(new GenUiSource.Raw("finance", "f", 1, "pack", "finance", null, "", "finance/f@1", java.util.Map.of(), text));
        var inAbsentPack = new GenUiCatalogue.Entry(new GenUiSource.Raw("nosuch", "f", 1, "pack", "nosuch", null, "", "nosuch/f@1", java.util.Map.of(), text));
        var inAbsentModule = new GenUiCatalogue.Entry(new GenUiSource.Raw("finance", "f", 1, "module", "finance", "no-such-module", "", "finance/f@1", java.util.Map.of(), text));
        assertThat(rule.test(inPack)).isTrue();
        assertThat(rule.test(inAbsentPack)).as("a pack that is not installed").isFalse();
        assertThat(rule.test(inAbsentModule)).as("a module that is not here").isFalse();
        packs.setEnabled("finance", false, "test");
        try {
            assertThat(rule.test(inPack)).as("the pack is switched off for everyone").isFalse();
        } finally {
            packs.setEnabled("finance", true, "test");
        }
        assertThat(rule.test(inPack)).isTrue();
    }
}
