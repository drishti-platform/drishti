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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.ai.api.AiRuntime;
import com.ash.drishtiplatform.ai.api.PolicySettings;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zaxxer.hikari.HikariDataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * The direct profile of Ask (Sutra S3 d) with a scripted model on the OpenAI-compatible provider (a loopback stub inside the test, as {@link GenUiAskTest}): one answer
 * held to the answer schema per call, the compiler's problems sent back, at most three answers then the plain table, the DECLINED:/ASK: endings read from the
 * reasoning (their floor panel never drawn), the profile chosen by the model's capabilities under auto, and "switched off" without a usable card.
 */
@Tag("kernel")
class GenUiAskDirectTest {

    private static Runnable libraries;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String QUESTION = "show me the limits";
    private static final Map<String, Object> GOOD = Map.of("use", "finance/limit-table@1", "with",
            Map.of("rows", Map.of("from", "$.limit_use", "columns", Map.of("name", "LIMIT_NAME", "limit", "LIMIT_USD", "used", "USED_USD"))));
    private static final Map<String, Object> BAD = Map.of("use", "finance/limit-table@1", "with",
            Map.of("rows", Map.of("from", "$.limit_use", "columns", Map.of("name", "NO_SUCH_COLUMN", "limit", "LIMIT_USD", "used", "USED_USD"))));
    private static final Map<String, Object> FLOOR = Map.of("use", "core/data-table@1", "with",
            Map.of("rows", "$.limit_use", "columns", List.of(Map.of("label", "Limit", "bind", "@.LIMIT_NAME"))));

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

    private static final GenUiData DATA = who -> List.of(new GenUiData.Table("limit_use", "Limit use", "One row per limit.", "limit", false, true, "risk", true,
            List.of(new GenUiData.Col("LIMIT_NAME", "text", null, "the limit's name", false, null), new GenUiData.Col("LIMIT_USD", "number", "USD", "the limit", false, null),
                    new GenUiData.Col("USED_USD", "number", "USD", "what is used", false, null), new GenUiData.Col("OWNER", "text", null, "who owns it", false, null))));

    @BeforeAll
    static void offerTheLibrariesUsed() {
        libraries = GenUiTestLibraries.open();
    }

    @AfterAll
    static void restoreTheLibraries() {
        libraries.run();
    }

    @TempDir Path dir;
    private final List<AccessLog.Event> events = new CopyOnWriteArrayList<>();
    private HikariDataSource pool;
    private GenUiBoards boards;
    private GenUiAskTest.Scripted llm;

    @BeforeEach
    void start() throws Exception {
        llm = new GenUiAskTest.Scripted();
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

    private GenUiAsk ask(String capabilities, String profile, String cardText, int seed) throws Exception {
        Files.writeString(dir.resolve("local.yaml"), """
                type: openai_compatible
                base-url: %s
                timeout: 5s
                retries: 0
                live-models: false
                default-model: small
                models:
                  - name: small
                    id: small-model
                    capabilities: [%s]
                """.formatted(llm.url(), capabilities));
        PolicySettings policy = new PolicySettings(true, List.of(), true, 0, 0, 0, Map.of("genui", Set.of("analyst")), Map.of());
        AiRuntime ai = AiRuntime.open(new AiRuntime.Settings(true, dir, "local/small", policy, List.of(), k -> null, a -> { }, false, dir,
                com.ash.drishtiplatform.ai.api.McpGateway.Settings.defaults(), a -> { }, List.of(), List.of()));
        GenUiCatalogue catalogue = new GenUiCatalogue(GenUiSource.live(pk -> null));
        GenUiVisibility visibility = new GenUiVisibility(ALL);
        var compiler = com.ash.drishtiplatform.framework.rachana.LiveCompiler.of(com.ash.drishtiplatform.framework.rachana.DrishtiRachana.compiler());
        GenUiCheck check = new GenUiCheck(DATA, catalogue, visibility, compiler, 3);
        java.util.function.Consumer<AccessLog.Event> sink = events::add;
        GenUiAskCard toolCard = GenUiAskCard.load("", GenUiAskCard.checker(GenUiAskCard.tables(), catalogue, compiler));
        String cardPath = "";
        if (cardText != null) {
            Path card = dir.resolve("direct-card.md");
            Files.writeString(card, cardText);
            cardPath = card.toString();
        }
        return new GenUiAsk(ai.gateway().factory(Duration.ofSeconds(5)), catalogue, visibility, DATA, new GenUiTables(DATA, true), check, boards,
                new GenUiAudit(sink, sink, java.time.Instant::now), toolCard, GenUiAskDirect.Card.load(cardPath), new GenUiAsk.Settings(8, 3, "", profile, 5, 2, seed));
    }

    private GenUiAsk direct() throws Exception {
        return ask("chat, json-schema", "auto", "A test card. Begin reasoning with DECLINED: or ASK: when the view cannot be made.", 7);
    }

    private static Principal ann() {
        return new Principal("ann", List.of("analyst"));
    }

    private static com.fasterxml.jackson.databind.node.ObjectNode answer(String reasoning, Map<String, Object> panel) throws Exception {
        return GenUiAskTest.text(JSON.writeValueAsString(Map.of("reasoning", reasoning, "panels", List.of(panel))));
    }

    // ---- the tests ----------------------------------------------------------------------------------------------------------------

    @Test
    void aRefusedAnswerGoesBackWithTheFixAndTheCorrectedOneIsPublished() throws Exception {
        llm.then(answer("limit-table over limit_use", BAD)).then(answer("limit-table over limit_use", GOOD));
        GenUiAsk.Answer a = direct().ask(ann(), QUESTION);
        assertThat(a.outcome()).as(a.message()).isEqualTo("published");
        assertThat(a.rounds()).isEqualTo(2);
        assertThat(a.checks()).isEqualTo(2);
        assertThat(llm.requests).hasSize(2);
        JsonNode first = llm.requests.get(0);
        assertThat(first.has("tools")).as("no tool loop: one answer per call").isFalse();
        assertThat(first.get("seed").asInt()).isEqualTo(7);
        JsonNode schema = first.at("/response_format/json_schema/schema");
        assertThat(schema.at("/required").toString()).isEqualTo("[\"reasoning\",\"panels\"]");
        assertThat(schema.toString()).as("the offered ids are the schema's choices").contains("\"enum\":[\"finance/limit-table@1\"]");
        assertThat(schema.at("/properties/panels/items/anyOf").size()).as("at most the configured fragments").isBetween(1, 5);
        String system = first.at("/messages/0/content").asText();
        assertThat(system).startsWith("A test card.").contains("Offered fragments:").contains("- finance/limit-table@1");
        assertThat(system).as("a table parameter's own column names are listed").containsPattern("column (name|limit|used)");
        String user = first.at("/messages").get(first.at("/messages").size() - 1).at("/content").asText();
        assertThat(user).startsWith(QUESTION).contains("limit_use: LIMIT_NAME text").contains("LIMIT_USD number not additive");
        JsonNode second = llm.requests.get(1).at("/messages");
        String back = second.get(second.size() - 1).at("/content").asText();
        assertThat(back).startsWith("The compiler refused the answer:").contains("\"code\"").contains("\"range\"").contains("\"expected\"").contains("LIMIT_NAME");
        assertThat(second.get(second.size() - 2).at("/role").asText()).isEqualTo("assistant");
        GenUiBoards.Board b = boards.get("ann", a.board().id(), null).orElseThrow();
        assertThat(b.sutra()).contains("use: finance/limit-table@1").contains("limit_use: { table: limit_use }").contains("Answers the question: " + QUESTION);
        assertThat(b.question()).isEqualTo(QUESTION);
        assertThat(events.stream().filter(e -> "genui.ask".equals(e.action())).findFirst().orElseThrow().detail()).contains("profile=direct");
    }

    @Test
    void threeRefusedAnswersEndInThePlainTableAsTheToolLoopDoes() throws Exception {
        llm.then(answer("x", BAD)).then(answer("x", BAD)).then(answer("x", BAD)).then(answer("x", GOOD));
        GenUiAsk.Answer a = direct().ask(ann(), QUESTION);
        assertThat(a.outcome()).as(a.message()).isEqualTo("fallback");
        assertThat(a.checks()).isEqualTo(3);
        assertThat(llm.requests).as("never a fourth answer").hasSize(3);
        String sutra = boards.get("ann", a.board().id(), null).orElseThrow().sutra();
        assertThat(sutra).contains("core/data-table@1").contains("@.LIMIT_NAME");
        assertThat(a.message()).startsWith("Shown as a plain table");
    }

    @Test
    void anAnswerThatIsNotTheSchemasObjectIsSentBackAndCounted() throws Exception {
        llm.then(GenUiAskTest.text("Sure! 42.")).then(answer("ok", GOOD));
        GenUiAsk.Answer a = direct().ask(ann(), QUESTION);
        assertThat(a.outcome()).as(a.message()).isEqualTo("published");
        assertThat(a.checks()).isEqualTo(2);
        JsonNode m = llm.requests.get(1).at("/messages");
        assertThat(m.get(m.size() - 1).at("/content").asText()).startsWith("The answer is not the schema's object");
    }

    @Test
    void aDeclineOrAQuestionInTheReasoningEndsTheAskAndItsFloorPanelIsNeverDrawn() throws Exception {
        llm.then(answer("DECLINED: I won't add up LIMIT_USD across owners: it is not additive, so a total would be wrong.", FLOOR))
                .then(answer("ASK: Do you mean limit used or limit headroom?", FLOOR));
        GenUiAsk ask = direct();
        GenUiAsk.Answer d = ask.ask(ann(), "total limit over all owners");
        assertThat(d.outcome()).as(d.message()).isEqualTo("declined");
        assertThat(d.message()).startsWith("I won't add up LIMIT_USD");
        assertThat(d.checks()).as("an ending is not checked").isZero();
        GenUiAsk.Answer q = ask.ask(ann(), "limits");
        assertThat(q.outcome()).isEqualTo("ask");
        assertThat(q.message()).isEqualTo("Do you mean limit used or limit headroom?");
        assertThat(boards.list("ann")).isEmpty();
    }

    @Test
    void autoTakesTheDirectProfileOnlyForASchemaModelWithoutToolCalls() throws Exception {
        assertThat(direct().direct()).isTrue();
        assertThat(ask("chat, json-schema, tool-calls", "auto", "c DECLINED: ASK:", -1).direct()).isFalse();
        assertThat(ask("chat, tool-calls", "direct", "c DECLINED: ASK:", -1).direct()).as("set by hand").isTrue();
        assertThat(ask("chat, json-schema", "tools", "c DECLINED: ASK:", -1).direct()).isFalse();
        llm.then(answer("ok", GOOD));
        ask("chat, json-schema", "auto", "c DECLINED: ASK:", -1).ask(ann(), QUESTION);
        assertThat(llm.requests.get(0).has("seed")).as("-1: no seed sent").isFalse();
    }

    @Test
    void withNoUsableCardTheDirectProfileIsSwitchedOff() throws Exception {
        GenUiAsk none = ask("chat, json-schema", "direct", null, -1);
        assertThat(none.available()).isFalse();
        assertThat(none.ask(ann(), QUESTION).outcome()).isEqualTo("switched-off");
        GenUiAsk noEndings = ask("chat, json-schema", "direct", "A card that never says how to decline.", -1);
        assertThat(noEndings.available()).isFalse();
        assertThat(llm.requests).isEmpty();
        assertThat(GenUiAskDirect.Card.load(dir.resolve("missing.md").toString()).problem()).contains("could not be read");
        assertThat(direct().available()).isTrue();
    }

    @Test
    void aProfileOutsideTheThreeIsRefusedAtStart() {
        assertThatThrownBy(() -> new GenUiAsk.Settings(8, 3, "", "fast", 5, 3, -1)).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("auto");
        assertThat(new GenUiAsk.Settings(8, 3, "").profile()).isEqualTo("auto");
    }

    @Test
    void theMenuListsATableParametersOwnColumns() {
        String menu = GenUiAskDirect.menu(List.of(Map.of("id", "core/area-stack@1", "doc", Map.of("summary", "Stacked areas"),
                "params", Map.of("rows", Map.of("type", "table", "required", true, "doc", "One row per x",
                        "columns", Map.of("x", Map.of("doc", "The position along the bottom")))))));
        assertThat(menu).contains("rows (table, required): One row per x").contains("column x: The position along the bottom");
    }
}
