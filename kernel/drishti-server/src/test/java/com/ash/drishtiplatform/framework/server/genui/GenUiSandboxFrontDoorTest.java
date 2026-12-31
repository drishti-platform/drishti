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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

/**
 * The code sandbox's routes on the real server (L3 contract 1.0, 4.1, 4.4, 4.5; addendum A2 Q3): the four calls need a session (401 without);
 * the frame path is the one path the token filter lets through without identity, GET only and exactly {@code frame/<token>}; the frame route
 * itself refuses a request that carries a cookie or is not a cross-site iframe load, in plain text with the code alone; a cross-site call to
 * the bridge is refused; the code layer asks this sandbox service (its reason, not "no sandbox service"), and the health row says the same.
 * The Elements release vendored here holds the sandbox files (drishti-sandbox), so the sandbox is available: a frame token that is not one it
 * minted is refused at the token, and a mount for a panel the person is not offered is refused as such.
 */
@Tag("kernel")
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false", "drishti.packs.enabled=workplan",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long", "drishti.genui.enabled=true",
        "drishti.genui.layers=sutra,code", "drishti.genui.sandbox.origin=https://sbx.example.test", "drishti.genui.sandbox.console.origin=https://console.example.test",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/genui-sandbox-${random.uuid}.db",
        "drishti.security.roles.reader.kinds[0]=*", "drishti.security.roles.reader.raw=false"})
@AutoConfigureMockMvc
class GenUiSandboxFrontDoorTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final String FRAME = "/api/v1/genui/sandbox/frame/eyJ2IjoxfQ.c2ln";

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    @Autowired GenUiLayers layers;
    @Autowired List<HealthIndicator> health;

    String bearer() {
        return "Bearer " + tokens.mint("rae", List.of("reader"), 300);
    }

    MockHttpServletResponse call(RequestBuilder r) throws Exception {
        return mvc.perform(r).andReturn().getResponse();
    }

    JsonNode json(MockHttpServletResponse r) throws Exception {
        return JSON.readTree(r.getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void theFourCallsNeedASessionAndStatusSaysWhy() throws Exception {
        assertThat(call(get("/api/v1/genui/sandbox/status")).getStatus()).isEqualTo(401);
        for (String p : List.of("mount", "bridge", "confirm", "bundles")) {
            assertThat(call(post("/api/v1/genui/sandbox/" + p).contentType(MediaType.APPLICATION_JSON).content("{}")).getStatus()).as(p).isEqualTo(401);
        }
        MockHttpServletResponse st = call(get("/api/v1/genui/sandbox/status").header("Authorization", bearer()));
        assertThat(st.getStatus()).isEqualTo(200);
        JsonNode s = json(st);
        assertThat(s.path("ok").asBoolean()).as(s.toString()).isTrue();
        assertThat(s.path("origin").asText()).isEqualTo("https://sbx.example.test");
        assertThat(s.path("contract").asText()).isEqualTo("1.0");
        assertThat(s.path("browsers").toString()).isEqualTo("[{\"family\":\"chromium\",\"min\":156},{\"family\":\"firefox\",\"min\":157}]");
        assertThat(layers.why("code")).as("the code layer asks this sandbox service, which is available").isNull();
        assertThat(health.stream().map(h -> h.health().getDetails().get("genui.sandbox")).filter(java.util.Objects::nonNull).toList()).hasSize(1);
    }

    @Test
    void theFramePathAloneCarriesNoIdentityAndRefusesInPlainText() throws Exception {
        MockHttpServletResponse bare = call(get(FRAME));
        assertThat(bare.getStatus()).as("through the token filter, refused by the route: not a cross-site iframe load").isEqualTo(403);
        assertThat(bare.getContentAsString()).isEqualTo("FRAME-403");
        assertThat(bare.getContentType()).startsWith("text/plain");
        assertThat(bare.getHeader("Set-Cookie")).isNull();
        MockHttpServletResponse facts = call(get(FRAME).header("X-Drishti-Frame-Site", "cross-site").header("X-Drishti-Frame-Dest", "iframe")
                .header("X-Drishti-Frame-Cookie", "0").header("X-Drishti-Frame-Auth", "0"));
        assertThat(facts.getStatus()).as("a token the sandbox did not mint is refused at the token").isEqualTo(403);
        assertThat(facts.getContentAsString()).isEqualTo("FRAME-401");
        assertThat(facts.getContentType()).startsWith("text/plain");
        MockHttpServletResponse cookie = call(get(FRAME).header("X-Drishti-Frame-Site", "cross-site").header("X-Drishti-Frame-Dest", "iframe")
                .header("X-Drishti-Frame-Cookie", "0").header("X-Drishti-Frame-Auth", "0").header("Cookie", "JSESSIONID=1"));
        assertThat(cookie.getContentAsString()).isEqualTo("FRAME-403");
        MockHttpServletResponse auth = call(get(FRAME).header("X-Drishti-Frame-Site", "cross-site").header("X-Drishti-Frame-Dest", "iframe")
                .header("X-Drishti-Frame-Cookie", "0").header("X-Drishti-Frame-Auth", "0").header("Authorization", bearer()));
        assertThat(auth.getContentAsString()).as("a frame request never carries identity").isEqualTo("FRAME-403");
        assertThat(call(post(FRAME)).getStatus()).as("only GET is let through").isEqualTo(401);
        assertThat(call(get(FRAME + "/more")).getStatus()).as("only exactly frame/<token>").isEqualTo(401);
        assertThat(call(get("/api/v1/genui/sandbox/framex/abc")).getStatus()).isEqualTo(401);
        assertThat(call(get("/api/v1/genui/sandbox/status/../frame/x")).getStatus()).as("a non-canonical path never reaches a decision").isIn(400, 401, 404);
    }

    @Test
    void theBridgeAnswersNoCrossSiteCall() throws Exception {
        MockHttpServletResponse cross = call(post("/api/v1/genui/sandbox/bridge").header("Authorization", bearer()).header("Sec-Fetch-Site", "cross-site")
                .contentType(MediaType.APPLICATION_JSON).content("{\"call\":\"read\"}"));
        assertThat(cross.getStatus()).isEqualTo(200);
        assertThat(json(cross).path("code").asText()).isEqualTo("BR-403");
        MockHttpServletResponse plain = call(post("/api/v1/genui/sandbox/bridge").header("Authorization", bearer()).contentType(MediaType.TEXT_PLAIN).content("{}"));
        assertThat(json(plain).path("code").asText()).isEqualTo("BR-400");
        MockHttpServletResponse down = call(post("/api/v1/genui/sandbox/confirm").header("Authorization", bearer()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + "x".repeat(43) + "\",\"decision\":\"approve\"}"));
        assertThat(json(down).path("code").asText()).isEqualTo("BR-410");
        MockHttpServletResponse mount = call(post("/api/v1/genui/sandbox/mount").header("Authorization", bearer()).header("X-Drishti-Page-Origin", "https://console.example.test")
                .contentType(MediaType.APPLICATION_JSON).content("{\"app\":\"a\",\"version\":\"0123456789abcdef\",\"page\":\"p\",\"panel\":\"c\"}"));
        assertThat(json(mount).path("ok").asBoolean()).isFalse();
        assertThat(json(mount).path("code").asText()).as("a panel the person is not offered never mounts").isEqualTo("SBX-107");
    }
}
