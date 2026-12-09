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

import com.ash.drishtiplatform.framework.ai.DefaultLlmPolicy;
import com.ash.drishtiplatform.framework.ai.LlmGateway;
import com.ash.drishtiplatform.framework.ai.LlmRegistry;
import com.ash.drishtiplatform.framework.ai.PolicySettings;
import com.ash.drishtiplatform.framework.ai.PromptMasker;
import com.ash.drishtiplatform.framework.ai.ProviderConfigLoader;
import com.ash.drishtiplatform.framework.ai.ProviderFactories;
import com.ash.drishtiplatform.framework.ai.llm.LLMFactory;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.ash.drishtiplatform.api.kernel.api.security.Principal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;
import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * The Ask loop (design D5, lane GK) with a scripted model on the OpenAI-compatible provider (as lane GL proved it): it converges, stops at three checks, stops at eight
 * rounds, falls back to the plain table, declines in words, asks back, refuses model-written rows, respects masks, honours the cost cap, is "switched off" without a
 * usable card or model, and records an audit event with no prompt text and no row.
 */
@Tag("kernel")
class GenUiAskTest {

    private static Runnable libraries;

    @org.junit.jupiter.api.BeforeAll
    static void offerTheLibrariesUsed() {
        libraries = GenUiTestLibraries.open();
    }

    @org.junit.jupiter.api.AfterAll
    static void restoreTheLibraries() {
        libraries.run();
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String QUESTION = "show me the limits";
    private static final String LIMITS = "rachana: 1.3\nsutra: limits-board\nversion: 1\ndoc:\n  summary: Limit use across the firm, breaches first.\n"
            + "  description: \"Answers the question: show me the limits\"\nlibraries: [finance@1]\ndata:\n  limit_use: { table: limit_use }\npanels:\n"
            + "  - use: finance/limit-table@1\n    with: { rows: { from: \"$.limit_use\", columns: { name: LIMIT_NAME, limit: LIMIT_USD, used: USED_USD } } }\n";
    private static final String ROWS = "rachana: 1.3\nsutra: rows-board\nversion: 1\ndoc:\n  summary: Made-up limits.\n  description: \"Answers the question: show me the limits\"\n"
            + "libraries: [core@1]\ndata:\n  limit_use: { rows: [{ LIMIT_NAME: Invented, LIMIT_USD: 1 }] }\npanels:\n  - use: core/data-table@1\n    with:\n"
            + "      title: Limits\n      rows: \"$.limit_use\"\n      columns: [{ label: Limit, bind: \"@.LIMIT_NAME\" }]\n";
    private static final String MASKED_FILTER = "rachana: 1.3\nsutra: owner-board\nversion: 1\ndoc:\n  summary: Limits of one owner.\n"
            + "  description: \"Answers the question: show me the limits of Rates\"\nlibraries: [core@1]\ndata:\n  limit_use: { table: limit_use }\npanels:\n"
            + "  - use: core/data-table@1\n    with:\n      title: Limits\n      rows: \"$.limit_use[?@.OWNER == 'Rates']\"\n      columns: [{ label: Limit, bind: \"@.LIMIT_NAME\" }]\n";

    private static final GenUiVisibility.Access ALL = new GenUiVisibility.Access() {
        @Override
        public boolean moduleOn(String module) {
            return true;
        }

        @Override
        public String moduleOfPack(String pack) {
            return null;
        }

        @Override
        public boolean packVisible(Principal who, String pack) {
            return true;
        }
    };

    /** ann and the like see limit_use whole; analyst2 sees OWNER masked; zed sees nothing. */
    private static final GenUiData DATA = who -> {
        if (who.user().equals("zed")) {
            return List.of();
        }
        boolean masked = who.user().equals("analyst2");
        return List.of(new GenUiData.Table("limit_use", "Limit use", "One row per limit.", "limit", false, true, "risk", true,
                List.of(new GenUiData.Col("LIMIT_NAME", "text", null, "the limit's name", false, null), new GenUiData.Col("LIMIT_USD", "number", "USD", "the limit", false, null),
                        new GenUiData.Col("USED_USD", "number", "USD", "what is used", false, null),
                        new GenUiData.Col("OWNER", "text", null, "who owns it", masked, null))));
    };

    /** A scripted OpenAI-compatible endpoint: each call takes the next step; when the script ends the model declines. */
    static final class Scripted implements AutoCloseable {
        final HttpServer server;
        final Deque<ObjectNode> steps = new ArrayDeque<>();
        final List<JsonNode> requests = new CopyOnWriteArrayList<>();
        final List<String> raw = new CopyOnWriteArrayList<>();
        /** When set, a reply waits until it is released (a slow model). */
        volatile java.util.concurrent.CountDownLatch gate;

        Scripted() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", x -> {
                String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                byte[] out;
                if (x.getRequestURI().getPath().endsWith("/chat/completions")) {
                    raw.add(body);
                    requests.add(JSON.readTree(body));
                    ObjectNode s = steps.poll();
                    java.util.concurrent.CountDownLatch g = gate;
                    if (g != null) {
                        try {
                            g.await(20, java.util.concurrent.TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                    out = JSON.writeValueAsBytes(s == null ? text("DECLINED: the script ended.") : s);
                } else {
                    out = "{\"data\":[]}".getBytes(StandardCharsets.UTF_8);
                }
                x.getResponseHeaders().add("Content-Type", "application/json");
                x.sendResponseHeaders(200, out.length);
                x.getResponseBody().write(out);
                x.close();
            });
            server.start();
        }

        String url() {
            return "http://127.0.0.1:" + server.getAddress().getPort();
        }

        Scripted then(ObjectNode step) {
            steps.add(step);
            return this;
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }

    static ObjectNode text(String t) {
        ObjectNode r = JSON.createObjectNode().put("id", "x").put("model", "bank-large");
        r.putArray("choices").addObject().put("index", 0).put("finish_reason", "stop").set("message", JSON.createObjectNode().put("role", "assistant").put("content", t));
        r.putObject("usage").put("prompt_tokens", 5).put("completion_tokens", 3);
        return r;
    }

    /** One round of tool calls: pairs of name and arguments (as a JSON object). */
    static ObjectNode tools(String... pairs) {
        ObjectNode msg = JSON.createObjectNode().put("role", "assistant");
        msg.putNull("content");
        ArrayNode calls = msg.putArray("tool_calls");
        for (int i = 0; i < pairs.length; i += 2) {
            calls.addObject().put("id", "c" + i).put("type", "function").set("function", JSON.createObjectNode().put("name", pairs[i]).put("arguments", pairs[i + 1]));
        }
        ObjectNode r = JSON.createObjectNode().put("id", "x").put("model", "bank-large");
        r.putArray("choices").addObject().put("index", 0).put("finish_reason", "tool_calls").set("message", msg);
        r.putObject("usage").put("prompt_tokens", 5).put("completion_tokens", 3);
        return r;
    }

    static String arg(String key, String value) {
        return JSON.createObjectNode().put(key, value).toString();
    }

    @TempDir Path dir;
    private final List<AccessLog.Event> events = new CopyOnWriteArrayList<>();
    private final List<com.ash.drishtiplatform.framework.ai.DefaultLlmPolicy.AuditRecord> modelAudit = new ArrayList<>();
    private HikariDataSource pool;
    private GenUiBoards boards;
    private Scripted llm;
    private volatile boolean auditFails;

    @BeforeEach
    void start() throws Exception {
        llm = new Scripted();
        pool = new HikariDataSource();
        pool.setJdbcUrl("jdbc:sqlite:" + dir.resolve("identity.db"));
        pool.setMaximumPoolSize(4);
        pool.addDataSourceProperty("busy_timeout", "10000");
        new ResourceDatabasePopulator(new ClassPathResource("db/schema-sqlite.sql")).execute(pool);
        boards = new GenUiBoards(pool, System::currentTimeMillis, 24, 50, 3);
    }

    @AfterEach
    void stop() {
        llm.close();
        pool.close();
    }

    private GenUiAsk ask(double costCap, GenUiAsk.Settings settings, GenUiAskCard card) throws Exception {
        Files.writeString(dir.resolve("bank.yaml"), """
                type: openai_compatible
                base-url: %s
                api-key: ${GK_KEY}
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
                """.formatted(llm.url()));
        Map<String, String> env = Map.of("GK_KEY", "k-123");
        LlmRegistry reg = new LlmRegistry(ProviderFactories.discover(List.of()), () -> ProviderConfigLoader.load(dir, env::get), "bank/ask");
        reg.reload();
        PolicySettings policy = new PolicySettings(true, List.of(), true, 0, 0, costCap, Map.of("genui", Set.of("analyst")), Map.of());
        DefaultLlmPolicy p = new DefaultLlmPolicy(policy, new PromptMasker(List.of(), List.of()), modelAudit::add, Clock.systemUTC());
        GenUiCatalogue catalogue = new GenUiCatalogue(GenUiSource.live(pk -> null));
        GenUiVisibility visibility = new GenUiVisibility(ALL);
        GenUiCheck check = new GenUiCheck(DATA, catalogue, visibility, com.ash.drishtiplatform.framework.rachana.LiveCompiler.of(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.compiler()), 3);
        java.util.function.Consumer<AccessLog.Event> sink = e -> {
            if (auditFails && "genui.publish".equals(e.action())) {
                throw new IllegalStateException("the log is down");
            }
            events.add(e);
        };
        GenUiAudit audit = new GenUiAudit(sink, sink, java.time.Instant::now);
        return new GenUiAsk(new LLMFactory(new LlmGateway(reg, p), Duration.ofSeconds(5)), catalogue, visibility, DATA, new GenUiTables(DATA, true), check, boards, audit, card,
                settings);
    }

    private GenUiAskCard card() {
        GenUiCatalogue catalogue = new GenUiCatalogue(GenUiSource.live(pk -> null));
        return GenUiAskCard.load("", GenUiAskCard.checker(GenUiAskCard.tables(), catalogue, com.ash.drishtiplatform.framework.rachana.LiveCompiler.of(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.compiler())));
    }

    private static Principal ann() {
        return new Principal("ann", List.of("analyst"));
    }

    private GenUiAsk ask() throws Exception {
        return ask(0, GenUiAsk.Settings.defaults(), card());
    }

    private static JsonNode lastToolResult(JsonNode request) {
        JsonNode m = request.get("messages");
        try {
            return JSON.readTree(m.get(m.size() - 1).get("content").asText());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // ---- the tests ----------------------------------------------------------------------------------------------------------------

    @Test
    void itConvergesAndPublishesTheCheckedSutraAsTheUsersOwnBoard() throws Exception {
        llm.then(tools("describe_data", arg("query", "limits"), "search_fragments", arg("query", "limits table"))).then(tools("check_sutra", arg("sutra", LIMITS)))
                .then(tools("publish_ui", JSON.createObjectNode().put("sutra", LIMITS).put("title", "Limits").put("note", "made up by the model").put("say", "The limits, breaches first.").toString()));
        GenUiAsk.Answer a = ask().ask(ann(), QUESTION);
        assertThat(a.outcome()).isEqualTo("published");
        assertThat(a.message()).isEqualTo("The limits, breaches first.");
        assertThat(a.rounds()).isEqualTo(3);
        assertThat(a.checks()).isEqualTo(1);
        GenUiBoards.Board b = boards.get("ann", a.board().id(), null).orElseThrow();
        assertThat(b.sutra()).isEqualTo(LIMITS);
        assertThat(b.question()).as("the person's own question, not the model's note").isEqualTo(QUESTION);
        assertThat(boards.get("bob", a.board().id(), null)).as("author only").isEmpty();
        // the first request: the card word for word as the system message, the question, the five tools
        JsonNode first = llm.requests.get(0);
        assertThat(first.get("messages").get(0).get("content").asText()).isEqualTo(card().text());
        assertThat(first.get("messages").get(1).get("content").asText()).contains(QUESTION);
        assertThat(first.get("tools")).hasSize(5);
        assertThat(first.path("stream").asBoolean(false)).isFalse();
        // each tool result carries the budget
        JsonNode r2 = lastToolResult(llm.requests.get(1));
        assertThat(r2.get("budget").get("rounds_left").asInt()).isEqualTo(7);
        assertThat(r2.get("budget").get("checks_left").asInt()).isEqualTo(3);
        assertThat(lastToolResult(llm.requests.get(2)).get("budget").get("checks_left").asInt()).isEqualTo(2);
    }

    @Test
    void theToolsAnswerAsTheSignedInUserAndNoRowGoesToTheModel() throws Exception {
        llm.then(tools("describe_data", arg("query", "limits"))).then(text("DECLINED: nothing."));
        ask().ask(new Principal("analyst2", List.of("analyst")), QUESTION);
        String result = llm.requests.get(1).get("messages").toString();
        assertThat(result).contains("limit_use").contains("\\\"masked\\\":true");
        assertThat(String.join("", llm.raw)).doesNotContain("Rates Desk");
        llm.requests.clear();
        llm.raw.clear();
        llm.then(tools("describe_data", arg("query", "limits"))).then(text("DECLINED: I can't show that from the data available to you: no limits."));
        GenUiAsk.Answer none = ask().ask(new Principal("zed", List.of("analyst")), QUESTION);
        assertThat(llm.requests.get(1).get("messages").toString()).as("zed has no table").contains("\\\"tables\\\":[]");
        assertThat(none.outcome()).isEqualTo("declined");
        assertThat(boards.list("zed")).isEmpty();
    }

    @Test
    void itStopsAtThreeFailedChecksAndDrawsThePlainTable() throws Exception {
        String bad = LIMITS.replace("LIMIT_NAME", "NO_SUCH_COLUMN");
        llm.then(tools("describe_data", arg("query", "limits"))).then(tools("check_sutra", arg("sutra", bad))).then(tools("check_sutra", arg("sutra", bad)))
                .then(tools("check_sutra", arg("sutra", bad))).then(text("FALLBACK: limit_use"));
        GenUiAsk.Answer a = ask().ask(ann(), QUESTION);
        assertThat(a.checks()).isEqualTo(3);
        assertThat(a.outcome()).isEqualTo("fallback");
        assertThat(llm.requests).hasSize(5);
        JsonNode third = lastToolResult(llm.requests.get(4));
        assertThat(third.get("stop").asBoolean()).isTrue();
        assertThat(third.toString()).contains("RGK-140");
        assertThat(llm.requests.get(4).has("tools")).as("the round after the stop has no tools: it must end in words").isFalse();
        String sutra = boards.get("ann", a.board().id(), null).orElseThrow().sutra();
        assertThat(sutra).contains("core/data-table@1").contains("@.LIMIT_NAME").contains("@.OWNER").doesNotContain("sum(").doesNotContain("group(");
        assertThat(a.message()).startsWith("Shown as a plain table");
    }

    @Test
    void aFourthCheckIsNeverRun() throws Exception {
        String bad = LIMITS.replace("LIMIT_NAME", "NO_SUCH_COLUMN");
        llm.then(tools("check_sutra", arg("sutra", bad))).then(tools("check_sutra", arg("sutra", bad))).then(tools("check_sutra", arg("sutra", bad)))
                .then(tools("check_sutra", arg("sutra", LIMITS))).then(text("DECLINED: stopped."));
        GenUiAsk.Answer a = ask().ask(ann(), QUESTION);
        assertThat(a.checks()).isEqualTo(3);
        assertThat(lastToolResult(llm.requests.get(4)).get("ok").asBoolean()).as("not even a good fourth text is checked").isFalse();
    }

    @Test
    void itStopsAtEightRoundsAndFallsBackToTheTableItDescribed() throws Exception {
        for (int i = 0; i < 12; i++) {
            llm.then(tools("describe_data", arg("query", "limits")));
        }
        GenUiAsk.Answer a = ask().ask(ann(), QUESTION);
        assertThat(llm.requests).hasSize(8);
        assertThat(llm.requests.get(7).has("tools")).as("the last round has no tools").isFalse();
        assertThat(a.rounds()).isEqualTo(8);
        assertThat(a.outcome()).isEqualTo("fallback");
        assertThat(boards.get("ann", a.board().id(), null).orElseThrow().tables()).containsExactly("limit_use");
    }

    @Test
    void theRoundLimitIsASetting() throws Exception {
        for (int i = 0; i < 5; i++) {
            llm.then(tools("describe_data", arg("query", "limits")));
        }
        assertThat(ask(0, new GenUiAsk.Settings(3, 3, ""), card()).ask(ann(), QUESTION).rounds()).isEqualTo(3);
        assertThat(llm.requests).hasSize(3);
    }

    @Test
    void anAnswerWithNoEndingIsDeclinedNeverShownRaw() throws Exception {
        llm.then(text("Sure! Here is a made up number: 42."));
        GenUiAsk.Answer a = ask().ask(ann(), QUESTION);
        assertThat(a.outcome()).isEqualTo("declined");
        assertThat(a.message()).isEqualTo(GenUiAsk.NOT_THERE).doesNotContain("42");
        assertThat(a.board()).isNull();
    }

    @Test
    void aFallbackToATableTheCallerWasNotOfferedIsDeclined() throws Exception {
        llm.then(text("FALLBACK: secret_table"));
        GenUiAsk.Answer a = ask().ask(ann(), QUESTION);
        assertThat(a.outcome()).isEqualTo("declined");
        assertThat(boards.list("ann")).isEmpty();
    }

    @Test
    void itDeclinesInWordsAndAsksBack() throws Exception {
        String why = "DECLINED: I won't add up VaR across desks: it is not additive, so a total would be wrong. I can show VaR for each desk side by side.";
        llm.then(text(why)).then(text("ASK: Do you mean limit used or limit headroom?"));
        GenUiAsk.Answer d = ask().ask(ann(), "total VaR over all desks");
        assertThat(d.outcome()).isEqualTo("declined");
        assertThat(d.message()).startsWith("I won't add up VaR");
        GenUiAsk.Answer q = ask().ask(ann(), "limits");
        assertThat(q.outcome()).isEqualTo("ask");
        assertThat(q.message()).isEqualTo("Do you mean limit used or limit headroom?");
        assertThat(boards.list("ann")).isEmpty();
    }

    @Test
    void rowsWrittenByTheModelAreRefusedAndNeverPublished() throws Exception {
        llm.then(tools("check_sutra", arg("sutra", ROWS))).then(tools("publish_ui", arg("sutra", ROWS))).then(text("DECLINED: gave up."));
        GenUiAsk.Answer a = ask().ask(ann(), QUESTION);
        assertThat(lastToolResult(llm.requests.get(1)).toString()).contains("RGK-110");
        assertThat(lastToolResult(llm.requests.get(2)).toString()).contains("RGK-171").doesNotContain("\"board\"");
        assertThat(a.outcome()).isEqualTo("declined");
        assertThat(boards.list("ann")).isEmpty();
    }

    @Test
    void aTextThatWasNeverCheckedIsNotPublished() throws Exception {
        llm.then(tools("publish_ui", arg("sutra", LIMITS))).then(text("DECLINED: gave up."));
        ask().ask(ann(), QUESTION);
        assertThat(lastToolResult(llm.requests.get(1)).toString()).contains("RGK-171");
        assertThat(boards.list("ann")).isEmpty();
    }

    @Test
    void aMaskedUserCannotFilterOnAMaskedColumnAndTheirPlainTableLeavesItOut() throws Exception {
        llm.then(tools("check_sutra", arg("sutra", MASKED_FILTER))).then(tools("check_sutra", arg("sutra", MASKED_FILTER))).then(tools("check_sutra", arg("sutra", MASKED_FILTER)))
                .then(text("FALLBACK: limit_use"));
        GenUiAsk.Answer a = ask().ask(new Principal("analyst2", List.of("analyst")), "limits of Rates");
        assertThat(lastToolResult(llm.requests.get(1)).toString()).contains("RCH-9161");
        assertThat(a.outcome()).isEqualTo("fallback");
        String sutra = boards.get("analyst2", a.board().id(), null).orElseThrow().sutra();
        assertThat(sutra).contains("@.LIMIT_NAME").doesNotContain("OWNER");
    }

    @Test
    void theCostCapRefusesInWordsAndTheLoopStops() throws Exception {
        llm.then(tools("describe_data", arg("query", "limits"))).then(tools("describe_data", arg("query", "limits")));
        GenUiAsk.Answer a = ask(0.01, GenUiAsk.Settings.defaults(), card()).ask(ann(), QUESTION);
        assertThat(a.outcome()).isEqualTo("refused");
        assertThat(a.message()).contains("daily cost limit").contains("ann");
        assertThat(llm.requests).hasSize(1);
        assertThat(boards.list("ann")).isEmpty();
    }

    @Test
    void aRoleOutsideTheFeatureIsRefusedInWords() throws Exception {
        GenUiAsk.Answer a = ask().ask(new Principal("cy", List.of("trader")), QUESTION);
        assertThat(a.outcome()).isEqualTo("refused");
        assertThat(a.message()).contains("genui").contains("roles");
        assertThat(llm.requests).isEmpty();
    }

    @Test
    void withoutAUsableCardOrAModelAskIsSwitchedOff() throws Exception {
        GenUiAskCard refused = GenUiAskCard.refused("example 1 does not check clean");
        GenUiAsk.Answer a = ask(0, GenUiAsk.Settings.defaults(), refused).ask(ann(), QUESTION);
        assertThat(a.outcome()).isEqualTo("switched-off");
        assertThat(a.message()).contains("switched off").contains("administrator").contains("server log").doesNotContain("example 1");
        assertThat(llm.requests).isEmpty();
        Files.delete(dir.resolve("bank.yaml"));
        LlmRegistry none = new LlmRegistry(ProviderFactories.discover(List.of()), () -> ProviderConfigLoader.load(dir, k -> null), "");
        none.reload();
        GenUiCatalogue catalogue = new GenUiCatalogue(GenUiSource.live(pk -> null));
        GenUiAsk off = new GenUiAsk(new LLMFactory(new LlmGateway(none, com.ash.drishtiplatform.framework.ai.LlmPolicy.none()), Duration.ofSeconds(5)), catalogue, new GenUiVisibility(ALL), DATA,
                new GenUiTables(DATA, true), null, boards, new GenUiAudit(events::add, events::add, java.time.Instant::now), card(), GenUiAsk.Settings.defaults());
        GenUiAsk.Answer b = off.ask(ann(), QUESTION);
        assertThat(b.outcome()).isEqualTo("switched-off");
        assertThat(b.message()).contains("switched off").contains("no chat model");
    }

    @Test
    void aUserHasOneQuestionInFlightAndTheSlotIsFreedAtTheEnd() throws Exception {
        llm.then(text("DECLINED: slow one."));
        java.util.concurrent.CountDownLatch gate = new java.util.concurrent.CountDownLatch(1);
        llm.gate = gate;
        GenUiAsk a = ask();
        java.util.concurrent.ExecutorService ex = java.util.concurrent.Executors.newSingleThreadExecutor();
        try {
            java.util.concurrent.Future<GenUiAsk.Answer> first = ex.submit(() -> a.ask(ann(), QUESTION));
            long until = System.currentTimeMillis() + 15_000;
            while (llm.requests.isEmpty() && System.currentTimeMillis() < until) {
                Thread.sleep(10);
            }
            assertThat(llm.requests).as("the first question is in the model's hands").hasSize(1);
            GenUiAsk.Answer second = a.ask(ann(), QUESTION);
            assertThat(second.outcome()).isEqualTo("refused");
            assertThat(second.message()).contains("one question at a time");
            assertThat(llm.requests).as("the second spent no model call").hasSize(1);
            gate.countDown();
            assertThat(first.get(20, java.util.concurrent.TimeUnit.SECONDS).outcome()).isEqualTo("declined");
            llm.gate = null;
            assertThat(a.ask(ann(), QUESTION).outcome()).as("the slot is free again").isNotEqualTo("refused");
        } finally {
            gate.countDown();
            ex.shutdownNow();
        }
    }

    @Test
    void theShippedPolicyLimitsAskPerUserPerMinute() throws Exception {
        Object root;
        try (java.io.InputStream in = getClass().getResourceAsStream("/application.yaml")) {
            root = new org.yaml.snakeyaml.Yaml().load(in);
        }
        Object v = root;
        for (String k : List.of("drishti", "ai", "policy", "features", "[genui]", "per-user-per-minute")) {
            v = v instanceof Map<?, ?> m ? m.get(k) : null;
        }
        assertThat(v).as("drishti.ai.policy.features.[genui].per-user-per-minute as shipped").isEqualTo(24);
    }

    @Test
    void theProbeAnswersOnlyWhenACardAndAModelAreThereAndARefusalShowsNoServerPath() throws Exception {
        assertThat(new GenUiAskController(ask(), "").available()).containsEntry("available", true);
        GenUiAsk badCard = ask(0, GenUiAsk.Settings.defaults(), GenUiAskCard.refused("example 1 does not check clean"));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new GenUiAskController(badCard, "").available()).isInstanceOf(GenUiException.class)
                .satisfies(e -> assertThat(((GenUiException) e).status()).isEqualTo(404));
        GenUiAskCard missing = GenUiAskCard.load(dir.resolve("secret-place").resolve("card.md").toString(), GenUiAskCard.checker(GenUiAskCard.tables(),
                new GenUiCatalogue(GenUiSource.live(pk -> null)), com.ash.drishtiplatform.framework.rachana.LiveCompiler.of(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.compiler())));
        GenUiAsk.Answer a = ask(0, GenUiAsk.Settings.defaults(), missing).ask(ann(), QUESTION);
        assertThat(a.outcome()).isEqualTo("switched-off");
        assertThat(a.message()).doesNotContain("secret-place").doesNotContain(dir.toString());
        Files.delete(dir.resolve("bank.yaml"));
        LlmRegistry none = new LlmRegistry(ProviderFactories.discover(List.of()), () -> ProviderConfigLoader.load(dir, k -> null), "");
        none.reload();
        GenUiCatalogue catalogue = new GenUiCatalogue(GenUiSource.live(pk -> null));
        GenUiAsk off = new GenUiAsk(new LLMFactory(new LlmGateway(none, com.ash.drishtiplatform.framework.ai.LlmPolicy.none()), Duration.ofSeconds(5)), catalogue, new GenUiVisibility(ALL), DATA,
                new GenUiTables(DATA, true), null, boards, new GenUiAudit(events::add, events::add, java.time.Instant::now), card(), GenUiAsk.Settings.defaults());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> new GenUiAskController(off, "").available()).isInstanceOf(GenUiException.class)
                .satisfies(e -> assertThat(((GenUiException) e).status()).isEqualTo(404));
    }

    @Test
    void oneAuditEventPerAnswerWithTheCardAndNoQuestionNoWordsNoRow() throws Exception {
        llm.then(tools("check_sutra", arg("sutra", LIMITS))).then(tools("publish_ui", arg("sutra", LIMITS))).then(text("unused"));
        GenUiAsk.Answer a = ask().ask(ann(), "show me the limits SECRET-QUESTION-WORDS");
        List<AccessLog.Event> asks = events.stream().filter(e -> e.action().equals("genui.ask")).toList();
        assertThat(asks).hasSize(1);
        AccessLog.Event e = asks.get(0);
        assertThat(e.user()).isEqualTo("ann");
        assertThat(e.entityId()).isEqualTo(a.board().id());
        assertThat(e.detail()).contains("outcome=published").contains("card=" + card().hash()).contains("model=bank/ask").contains("rounds=2").contains("checks=1")
                .contains("tokens=10/6").contains("cost=").contains("tables=limit_use");
        for (AccessLog.Event any : events) {
            assertThat(String.valueOf(any.detail())).doesNotContain("SECRET-QUESTION-WORDS").doesNotContain("Invented").doesNotContain("Rates");
        }
        assertThat(modelAudit).allSatisfy(m -> assertThat(m.feature()).isEqualTo("genui"));
    }

    @Test
    void aBoardCapRefusalIsSaidInWords() throws Exception {
        GenUiBoards tiny = new GenUiBoards(pool, System::currentTimeMillis, 24, 1, 3);
        boards = tiny;
        llm.then(tools("check_sutra", arg("sutra", LIMITS))).then(tools("publish_ui", arg("sutra", LIMITS)))
                .then(tools("check_sutra", arg("sutra", LIMITS))).then(tools("publish_ui", arg("sutra", LIMITS)));
        GenUiAsk ask = ask();
        assertThat(ask.ask(ann(), QUESTION).outcome()).isEqualTo("published");
        GenUiAsk.Answer second = ask.ask(ann(), QUESTION);
        assertThat(second.outcome()).isEqualTo("refused");
        assertThat(second.message()).contains("delete one first");
    }

    @Test
    void theModelsClosingWordsAreCutAtSixHundred() throws Exception {
        String long700 = "w".repeat(700);
        llm.then(tools("check_sutra", arg("sutra", LIMITS)))
                .then(tools("publish_ui", JSON.createObjectNode().put("sutra", LIMITS).put("say", long700).toString()));
        GenUiAsk.Answer a = ask().ask(ann(), QUESTION);
        assertThat(a.outcome()).isEqualTo("published");
        assertThat(a.message()).hasSize(600);
    }

    @Test
    void aPublishWhoseAuditEventFailsKeepsNoBoardAndEndsTheLoopWithTheRealReason() throws Exception {
        auditFails = true;
        llm.then(tools("check_sutra", arg("sutra", LIMITS))).then(tools("publish_ui", JSON.createObjectNode().put("sutra", LIMITS).toString()))
                .then(tools("publish_ui", JSON.createObjectNode().put("sutra", LIMITS).toString()));
        GenUiAsk.Answer a = ask().ask(ann(), QUESTION);
        assertThat(a.outcome()).isEqualTo("refused");
        assertThat(a.message()).contains("audit log").doesNotContain("arguments");
        assertThat(boards.list("ann")).as("no board without its event").isEmpty();
        assertThat(llm.requests).as("the model is not asked to publish again").hasSize(2);
    }
}
