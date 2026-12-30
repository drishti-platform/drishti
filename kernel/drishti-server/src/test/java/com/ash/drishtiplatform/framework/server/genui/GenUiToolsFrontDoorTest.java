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

import com.ash.drishtiplatform.framework.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * The tools' routes through the real front door (sign-in on, the AI layer off): the language card's facts (sutra only as shipped, AI off),
 * the elements routes refused while the elements layer is off (RGK-214), streaming refused with AI off (RGK-215) and an unknown stream
 * answered 404 RGK-195; nothing answered carries a row.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.genui.enabled=true",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.identity.iterations=1000",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/genui-tools-${random.uuid}.db"})
@AutoConfigureMockMvc
class GenUiToolsFrontDoorTest {

    static final ObjectMapper JSON = new ObjectMapper();

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier signer;

    private String person(String user, String role) {
        return "Bearer " + signer.mint(user, List.of(role), 300);
    }

    private JsonNode call(MockHttpServletRequestBuilder req, String bearer, Object body, int expect) throws Exception {
        req = req.header("Authorization", bearer);
        if (body != null) {
            req = req.contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body));
        }
        var res = mvc.perform(req).andReturn().getResponse();
        String out = res.getContentAsString(StandardCharsets.UTF_8);
        assertThat(res.getStatus()).as(req + " -> " + out).isEqualTo(expect);
        assertThat(out).as("no row in any answer").doesNotContain("\"rows\":[{");
        return out.isBlank() ? JSON.createObjectNode() : JSON.readTree(out);
    }

    @Test
    void theCardFactsTheElementsAndTheStreamsAnswerAsTheCaller() throws Exception {
        String maya = person("drishti-dev-admin", "admin");
        JsonNode card = call(get("/api/v1/genui/language"), maya, null, 200);
        assertThat(card.path("layers").toString()).isEqualTo("[\"sutra\"]");
        assertThat(card.path("kinds").size()).isZero();
        assertThat(card.path("ai").asText()).isEqualTo("off");
        assertThat(card.path("limits").path("pages").asInt()).isEqualTo(12);
        assertThat(card.path("limits").path("file_bytes").asInt()).as("review S15 R2: the card says the largest file").isPositive();
        assertThat(card.path("permissions").isArray()).isTrue();

        JsonNode search = call(get("/api/v1/genui/elements?query=chart"), maya, null, 200);
        assertThat(search.path("error").path("code").asText()).isEqualTo("RGK-214");
        call(get("/api/v1/genui/elements/el.chart"), maya, null, 404);

        JsonNode begin = call(post("/api/v1/genui/streams"), maya, Map.of("head", Map.of("rachana", "1.4", "sutra", "s", "version", 1)), 403);
        assertThat(begin.path("error").path("code").asText()).isEqualTo("RGK-215");
        JsonNode panel = call(post("/api/v1/genui/streams/sxxxxxxxxxxxx/panels"), maya, Map.of("panel", Map.of("id", "p")), 404);
        assertThat(panel.path("error").path("code").asText()).isEqualTo("RGK-195");
        call(post("/api/v1/genui/streams/sxxxxxxxxxxxx/end"), maya, Map.of(), 404);
    }
}
