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
package com.ash.drishti.server.explain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ash.drishti.server.security.TokenVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Ask about this page end to end against an in-process fake model endpoint (never a real model): the request the endpoint
 * receives, the per-pack switch, the masks, the limits and the failure modes. {@code values: shown} is set here so the masking
 * proof has something to protect.
 */
@SpringBootTest(properties = {"drishti.rachana.hot-reload=false", "drishti.sources.plugins.demo.settings.ticking=false",
        // the variant pages are the retired example genomics pack's (examples/packs, a fixture): the genomics module, which serves variant from its own
        // VCF reader, is switched off as a site that runs that pack would
        "drishti.modules.genomics.enabled=false",
        "drishti.packs.enabled=market-risk,genomics-fixture,trading",
        "drishti.security.enabled=true", "drishti.security.secret=test-secret-that-is-at-least-32-bytes-long",
        "drishti.security.redact=PNL,LIMIT,significance",
        "drishti.security.roles.masked.kinds[0]=*", "drishti.security.roles.masked.raw=false",
        "drishti.security.roles.full.kinds[0]=*", "drishti.security.roles.full.raw=true",
        "drishti.explain.ask.enabled=true", "drishti.explain.ask.packs[0]=market-risk", "drishti.explain.ask.values=shown",
        "drishti.explain.ask.model=fake/fake-model", "drishti.ai.enabled=true", "drishti.explain.ask.timeout=1s",
        "drishti.explain.ask.per-user-per-minute=3", "drishti.explain.ask.max-answer-chars=60",
        "drishti.identity.database-url=jdbc:sqlite:${drishti.test.dir}/ask-${random.uuid}/identity.db"})
@Tag("module")
@Tag("module-banking")
@AutoConfigureMockMvc
class AskEndToEndTest {

    static final FakeModel MODEL = new FakeModel();

    /** Ask's model: a provider file of the AI layer (docs/guides/ADMIN_GUIDE.md) pointing at the fake endpoint. */
    @DynamicPropertySource
    static void provider(DynamicPropertyRegistry r) throws java.io.IOException {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("ask-ai");
        java.nio.file.Files.writeString(dir.resolve("fake.yaml"), "type: openai\nbase-url: " + MODEL.url("") + "\ncompletions-path: /v1/chat/completions\n"
                + "api-key: ${ASK_TEST_KEY:-test-key-123}\ntimeout: 1s\nmodels:\n  - name: fake-model\n    id: fake-model\n");
        r.add("drishti.ai.dir", dir::toString);
    }

    @AfterAll
    static void stop() {
        MODEL.close();
    }

    @Autowired MockMvc mvc;
    @Autowired TokenVerifier tokens;
    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach
    void reset() {
        MODEL.mode = FakeModel.Mode.OK;
        MODEL.reply = "It is a value-at-risk result.";
        MODEL.requests.clear();
        MODEL.calls.set(0);
    }

    private String as(String user, String role) {
        return "Bearer " + tokens.mint(user, List.of(role), 300);
    }

    private ResultActions ask(String user, String role, String path, String question) throws Exception {
        return mvc.perform(post("/api/v1/views/" + path + "/ask").header("Authorization", as(user, role)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("question", question))));
    }

    private JsonNode explain(String user, String role, String path) throws Exception {
        return json.readTree(mvc.perform(get("/api/v1/views/" + path + "/explain").header("Authorization", as(user, role))).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void aQuestionGoesThroughTheFakeEndpointAndTheAnswerComesBack() throws Exception {
        ask("ann", "full", "stress-result/STR-GFC2008-RATES", "What is this page?").andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("It is a value-at-risk result."))
                .andExpect(jsonPath("$.sources[0]").value("this page's context"));
        assertThat(MODEL.calls.get()).isEqualTo(1);
        FakeModel.Seen s = MODEL.last();
        assertThat(s.authorization()).isEqualTo("Bearer test-key-123");
        JsonNode body = json.readTree(s.body());
        assertThat(body.path("model").asText()).isEqualTo("fake-model");
        assertThat(body.path("max_tokens").asInt()).isEqualTo(400);
        assertThat(body.has("tools")).isFalse();                                  // the model has no tools
        assertThat(body.path("messages").path(0).path("role").asText()).isEqualTo("system");
        String user = body.path("messages").path(1).path("content").asText();
        assertThat(user).contains("What is this page?").contains("<<<BEGIN UNTRUSTED page-context").contains("<<<BEGIN UNTRUSTED glossary").contains("Profit and loss");
        assertThat(user).doesNotContain("test-key-123");                           // the key is a header, never in the text
    }

    @Test
    void theAnswerIsCutToTheConfiguredLength() throws Exception {
        MODEL.reply = "word ".repeat(100);
        String a = json.readTree(ask("bob", "full", "stress-result/STR-GFC2008-RATES", "q").andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("answer").asText();
        assertThat(a.length()).isLessThanOrEqualTo(60);
    }

    @Test
    void aMaskedFieldsValueNeverReachesTheEndpointForACallerWhoCannotSeeIt() throws Exception {
        String fullText = explain("fran", "full", "stress-result/STR-GFC2008-RATES").path("about").path("text").asText();
        String maskedText = explain("mia", "masked", "stress-result/STR-GFC2008-RATES").path("about").path("text").asText();
        assertThat(fullText).isNotBlank().isNotEqualTo(maskedText);
        assertThat(maskedText).contains("•••");
        ask("mia", "masked", "stress-result/STR-GFC2008-RATES", "How big is VaR?").andExpect(status().isOk());
        String user = json.readTree(MODEL.last().body()).path("messages").path(1).path("content").asText();
        assertThat(user).contains("•••");                          // the mask is what the model saw
        assertThat(fullText).contains("73.6m");                                   // the figure an unmasked caller sees
        assertThat(user).doesNotContain("73.6m").doesNotContain("67.5m");           // ... and the masked caller's prompt has neither it nor what derives from it
    }

    @Test
    void aPackThatHasNotOptedInGetsDrs4007AndNoCall() throws Exception {
        ask("gil", "full", "variant/VRNT-APOE-E4", "What is this?").andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("DRS-4007"));
        assertThat(MODEL.calls.get()).isZero();
    }

    @Test
    void theExplainAnswerSaysWhetherTheBoxMayBeDrawn() throws Exception {
        assertThat(explain("hal", "full", "stress-result/STR-GFC2008-RATES").path("ask").path("enabled").asBoolean()).isTrue();
        assertThat(explain("hal", "full", "variant/VRNT-APOE-E4").path("ask").path("enabled").asBoolean()).isFalse();
    }

    @Test
    void anEmptyOrOverlongQuestionIsRefusedBeforeAnyCall() throws Exception {
        ask("ivy", "full", "stress-result/STR-GFC2008-RATES", "   ").andExpect(status().isBadRequest());
        ask("ivy", "full", "stress-result/STR-GFC2008-RATES", "x".repeat(501)).andExpect(status().isBadRequest());
        assertThat(MODEL.calls.get()).isZero();
    }

    @Test
    void overTheRatePerUserIsDrs4009ButAnotherUserIsUnaffected() throws Exception {
        for (int i = 0; i < 3; i++) {
            ask("rate-user", "full", "stress-result/STR-GFC2008-RATES", "q" + i).andExpect(status().isOk());
        }
        ask("rate-user", "full", "stress-result/STR-GFC2008-RATES", "one too many").andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("DRS-4009"));
        assertThat(MODEL.calls.get()).isEqualTo(3);
        ask("other-user", "full", "stress-result/STR-GFC2008-RATES", "q").andExpect(status().isOk());
    }

    @Test
    void aFailingEndpointIsDrs4008AndTheExplainPageStillWorks() throws Exception {
        MODEL.mode = FakeModel.Mode.ERROR;
        ask("jo", "full", "stress-result/STR-GFC2008-RATES", "q").andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("DRS-4008"));
        MODEL.mode = FakeModel.Mode.GARBAGE;
        ask("jo", "full", "stress-result/STR-GFC2008-RATES", "q").andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("DRS-4008"));
        assertThat(explain("jo", "full", "stress-result/STR-GFC2008-RATES").path("about").path("text").asText()).isNotBlank();   // the offline layers are unaffected
    }

    @Test
    void aSlowEndpointIsDrs4008With504() throws Exception {
        MODEL.mode = FakeModel.Mode.SLOW;
        ask("kay", "full", "stress-result/STR-GFC2008-RATES", "q").andExpect(status().isGatewayTimeout()).andExpect(jsonPath("$.code").value("DRS-4008"));
    }

    @Test
    void theAnthropicShapeIsSpokenToo() throws Exception {
        var anthropic = new com.ash.drishti.ai.ProviderConfig("ask", "anthropic", true, MODEL.url(""), "k-9", Duration.ofSeconds(5), 0, "ask",
                Map.of("messages-path", "/v1/messages", "anthropic-version", "2023-06-01"),
                List.of(new com.ash.drishti.ai.ProviderConfig.ModelConfig("ask", "fake-claude", "chat", null, null, java.util.Set.of(), 0, 0)));
        var reg = new com.ash.drishti.ai.LlmRegistry(com.ash.drishti.ai.ProviderFactories.discover(List.of()),
                () -> new com.ash.drishti.ai.ProviderConfigLoader.Loaded(List.of(anthropic), java.util.Map.of()), "");
        reg.reload();
        String text = new com.ash.drishti.ai.LlmGateway(reg, com.ash.drishti.ai.LlmPolicy.none()).chat(
                new com.ash.drishti.ai.CallContext("u", java.util.Set.of(), "ask"),
                com.ash.drishti.ai.ChatRequest.of("ask/ask", "SYS", "USER", 50, Duration.ofSeconds(5))).text();
        assertThat(text).isEqualTo("It is a value-at-risk result.");
        FakeModel.Seen s = MODEL.last();
        assertThat(s.apiKey()).isEqualTo("k-9");
        assertThat(s.version()).isEqualTo("2023-06-01");
        JsonNode body = json.readTree(s.body());
        assertThat(body.path("system").asText()).isEqualTo("SYS");
        assertThat(body.path("messages").path(0).path("content").asText()).isEqualTo("USER");
        assertThat(body.path("max_tokens").asInt()).isEqualTo(50);
        assertThat(body.has("tools")).isFalse();
    }
}
