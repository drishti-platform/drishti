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
package com.ash.drishtiplatform.framework.ai.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.ai.CallContext;
import com.ash.drishtiplatform.framework.ai.DefaultLlmPolicy;
import com.ash.drishtiplatform.framework.ai.FakeLlmServer;
import com.ash.drishtiplatform.framework.ai.LlmException;
import com.ash.drishtiplatform.framework.ai.LlmGateway;
import com.ash.drishtiplatform.framework.ai.LlmRegistry;
import com.ash.drishtiplatform.framework.ai.PolicySettings;
import com.ash.drishtiplatform.framework.ai.PromptMasker;
import com.ash.drishtiplatform.framework.ai.ProviderConfigLoader;
import com.ash.drishtiplatform.framework.ai.ProviderFactories;
import com.ash.drishtiplatform.framework.ai.llm.Canonical.ChatMessage;
import com.ash.drishtiplatform.framework.ai.llm.Canonical.FunctionDefinition;
import com.ash.drishtiplatform.framework.ai.llm.Canonical.ToolDefinition;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The model provider for Ask (GenUI lane GL, design G5): the OpenAI-compatible family end to end as the Ask loop will use it, from a provider file in the AI folder, through the
 * registry, the gateway with the policy (feature limits, the daily cost cap, the prompt mask, audit) and {@link LLMFactory}, to a fake OpenAI-compatible server on loopback.
 * Streaming is off. No real network, no real key.
 */
@Tag("kernel")
class AskModelContractTest {

    static final ObjectMapper JSON = new ObjectMapper();
    static final CallContext ANN = new CallContext("ann", Set.of("analyst"), "genui");

    @TempDir Path dir;

    private final List<DefaultLlmPolicy.AuditRecord> audit = new ArrayList<>();

    private LLMFactory factory(FakeLlmServer fake, PolicySettings policy, String extraYaml) throws Exception {
        Files.writeString(dir.resolve("bank.yaml"), """
                type: openai_compatible
                base-url: %s
                api-key: ${GL_KEY}
                timeout: 5s
                retries: 0
                live-models: false
                default-model: ask
                models:
                  - name: ask
                    id: bank-large
                    capabilities: [chat, tool-calls]
                    cost-per-1k-input: 1.0
                    cost-per-1k-output: 2.0
                """.formatted(fake.url()) + extraYaml);
        Map<String, String> env = Map.of("GL_KEY", "k-123");
        LlmRegistry reg = new LlmRegistry(ProviderFactories.discover(List.of()), () -> ProviderConfigLoader.load(dir, env::get), "bank/ask");
        reg.reload();
        assertThat(reg.fileErrors()).isEmpty();
        DefaultLlmPolicy p = new DefaultLlmPolicy(policy, new PromptMasker(List.of("ssn"), List.of()), audit::add, Clock.systemUTC());
        return new LLMFactory(new LlmGateway(reg, p), Duration.ofSeconds(5));
    }

    private static PolicySettings policy(double costCap, int perMinute) {
        return new PolicySettings(true, List.of(), true, 0, 0, costCap, Map.of("genui", Set.of("analyst")), Map.of("genui", perMinute));
    }

    private static ChatCompletionRequest ask(String text, List<ToolDefinition> tools) {
        return new ChatCompletionRequest("", List.of(ChatMessage.user(text)), tools, null, null, null, null, null, null, 200, null, null, null, null, null, null, null, null,
                null);
    }

    @Test
    void anAnswerGoesOutAsAnOpenAiRequestWithTheKeyAndComesBackWithUsageAndCost() throws Exception {
        try (FakeLlmServer fake = FakeLlmServer.start("openai")) {
            LLMFactory f = factory(fake, policy(0, 0), "");
            ChatCompletion c = f.model("", "chat", ANN).chatCompletionsCreate(ask("hello", null));
            assertThat(c.text()).isEqualTo("echo: hello");
            assertThat(c.finishReason()).isEqualTo("stop");
            assertThat(c.drishti().qualifiedModel()).isEqualTo("bank/ask");
            assertThat(c.usage().totalTokens()).isEqualTo(8);
            FakeLlmServer.Seen seen = fake.seen().get(0);
            assertThat(seen.method()).isEqualTo("POST");
            assertThat(seen.path()).endsWith("/chat/completions");
            assertThat(seen.header("Authorization")).isEqualTo("Bearer k-123");
            JsonNode body = JSON.readTree(seen.body());
            assertThat(body.get("model").asText()).isEqualTo("bank-large");
            assertThat(body.get("messages").get(0).get("content").asText()).isEqualTo("hello");
            assertThat(body.path("stream").asBoolean(false)).as("streaming is off").isFalse();
            assertThat(audit).singleElement().satisfies(a -> {
                assertThat(a.user()).isEqualTo("ann");
                assertThat(a.feature()).isEqualTo("genui");
                assertThat(a.outcome()).isEqualTo("ok");
                assertThat(a.cost()).isEqualTo(5 / 1000.0 * 1.0 + 3 / 1000.0 * 2.0);
            });
        }
    }

    @Test
    void aToolCallComesBackWithItsNameAndArguments() throws Exception {
        try (FakeLlmServer fake = FakeLlmServer.start("openai")) {
            LLMFactory f = factory(fake, policy(0, 0), "");
            var tools = List.of(new ToolDefinition("function", new FunctionDefinition("get_weather", "weather", "{\"type\":\"object\"}", null)));
            ChatCompletion c = f.model("bank/ask", "chat", ANN).chatCompletionsCreate(ask("the weather", tools));
            assertThat(c.finishReason()).isEqualTo("tool_calls");
            assertThat(c.toolCalls()).singleElement().satisfies(t -> {
                assertThat(t.function().name()).isEqualTo("get_weather");
                assertThat(t.function().arguments()).isEqualTo("{\"city\":\"Oslo\"}");
            });
            assertThat(JSON.readTree(fake.seen().get(0).body()).get("tools").get(0).get("function").get("name").asText()).isEqualTo("get_weather");
        }
    }

    @Test
    void serverFailuresNameTheCauseAndNeverCarryTheKeyOrTheBody() throws Exception {
        try (FakeLlmServer fake = FakeLlmServer.start("openai")) {
            LLMFactory f = factory(fake, policy(0, 0), "");
            LLMModel m = f.model("", "chat", ANN);
            assertThatThrownBy(() -> m.chatCompletionsCreate(ask("limit", null))).isInstanceOfSatisfying(LlmException.class,
                    e -> assertThat(e.kind()).isEqualTo(LlmException.Kind.RATE_LIMITED));
            assertThatThrownBy(() -> m.chatCompletionsCreate(ask("boom", null))).isInstanceOfSatisfying(LlmException.class, e -> {
                assertThat(e.kind()).isEqualTo(LlmException.Kind.FAILED);
                assertThat(e.getMessage()).doesNotContain("k-123").doesNotContain("boom");
            });
        }
    }

    @Test
    void aWrongKeyIsRefusedByTheServerAndSaidSo() throws Exception {
        try (FakeLlmServer fake = FakeLlmServer.start("openai")) {
            LLMFactory f = factory(fake, policy(0, 0), "");
            Files.writeString(dir.resolve("bank.yaml"), Files.readString(dir.resolve("bank.yaml")).replace("api-key: ${GL_KEY}", "api-key: ${GL_OTHER:wrong-key}"));
            f.gateway().registry().reload();
            assertThatThrownBy(() -> f.model("", "chat", ANN).chatCompletionsCreate(ask("hello", null))).isInstanceOfSatisfying(LlmException.class, e -> {
                assertThat(e.getMessage()).contains("HTTP 401").contains("check the api key").doesNotContain("wrong-key").doesNotContain("k-123");
            });
        }
    }

    @Test
    void aSlowEndpointTimesOutWithinTheCallersLimit() throws Exception {
        try (FakeLlmServer fake = FakeLlmServer.start("openai")) {
            LLMFactory f = factory(fake, policy(0, 0), "");
            LLMFactory quick = new LLMFactory(f.gateway(), Duration.ofMillis(300));
            long t0 = System.nanoTime();
            assertThatThrownBy(() -> quick.model("", "chat", ANN).chatCompletionsCreate(ask("slow", null))).isInstanceOfSatisfying(LlmException.class,
                    e -> assertThat(e.timeout()).isTrue());
            assertThat((System.nanoTime() - t0) / 1_000_000L).isLessThan(1500);
        }
    }

    @Test
    void theDailyCostCapRefusesTheNextCallInWordsAndNothingGoesOut() throws Exception {
        try (FakeLlmServer fake = FakeLlmServer.start("openai")) {
            LLMFactory f = factory(fake, policy(0.01, 0), "");           // one call costs 0.011
            LLMModel m = f.model("", "chat", ANN);
            m.chatCompletionsCreate(ask("hello", null));
            assertThatThrownBy(() -> m.chatCompletionsCreate(ask("hello again", null))).isInstanceOfSatisfying(LlmException.class, e -> {
                assertThat(e.kind()).isEqualTo(LlmException.Kind.RATE_LIMITED);
                assertThat(e.getMessage()).contains("daily cost limit").contains("0.01").contains("ann").doesNotContain("Exception");
            });
            assertThat(fake.seen()).hasSize(1);
            assertThat(audit).hasSize(1);
            // another person is not held back by Ann's spend
            f.model("", "chat", new CallContext("bob", Set.of("analyst"), "genui")).chatCompletionsCreate(ask("hello", null));
            assertThat(fake.seen()).hasSize(2);
        }
    }

    @Test
    void theFeatureLimitAndTheRolesRefuseInWords() throws Exception {
        try (FakeLlmServer fake = FakeLlmServer.start("openai")) {
            LLMFactory f = factory(fake, policy(0, 1), "");
            LLMModel m = f.model("", "chat", ANN);
            m.chatCompletionsCreate(ask("hello", null));
            assertThatThrownBy(() -> m.chatCompletionsCreate(ask("hello", null))).isInstanceOfSatisfying(LlmException.class,
                    e -> assertThat(e.getMessage()).startsWith("too many calls; try again in"));
            assertThatThrownBy(() -> f.model("", "chat", new CallContext("cy", Set.of("trader"), "genui")).chatCompletionsCreate(ask("hello", null)))
                    .isInstanceOfSatisfying(LlmException.class, e -> assertThat(e.getMessage()).isEqualTo("feature 'genui' is not open to your roles"));
            assertThat(fake.seen()).hasSize(1);
        }
    }

    @Test
    void aMaskedFieldNeverLeavesInThePrompt() throws Exception {
        try (FakeLlmServer fake = FakeLlmServer.start("openai")) {
            LLMFactory f = factory(fake, policy(0, 0), "");
            f.model("", "chat", ANN).chatCompletionsCreate(ask("show ssn: 123-45-6789 for the client", null));
            assertThat(fake.seen().get(0).body()).doesNotContain("123-45-6789");
        }
    }

    @Test
    void noProviderFileMeansNoModelAndTheFactoryOffersNone() throws Exception {
        LlmRegistry reg = new LlmRegistry(ProviderFactories.discover(List.of()), () -> ProviderConfigLoader.load(dir, k -> null), "");
        reg.reload();
        LLMFactory f = new LLMFactory(new LlmGateway(reg, com.ash.drishtiplatform.framework.ai.LlmPolicy.none()), Duration.ofSeconds(5));
        assertThat(f.providerNames()).isEmpty();
        assertThat(f.gateway().registry().models()).isEmpty();
    }
}
