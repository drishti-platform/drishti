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

import com.ash.drishtiplatform.ai.api.LlmException;
import com.ash.drishtiplatform.ai.api.llm.Canonical.ChatMessage;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.identity.AccessLog;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The local-model application (S16-10) on a FAKE model: no model server, no network, no Rachana compiler (the check is a fake that passes a page holding the word
 * GOOD). Off by default and off until the ship rule passes; the server's plan from a recipe; one page at a time, each held to its own answer schema; at most two
 * repairs, then the plain table; the endings; the application document written by the server; the audit without the request.
 */
@Tag("kernel")
class GenUiLocalAppTest {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String LEVEL = "1.10";
    private static final String REQUEST = "show every limit and the breakdown of limit use";

    private static final GenUiData DATA = who -> List.of(
            new GenUiData.Table("limit_use", "Limit use", "One row per limit.", "limit", false, true, "risk", true,
                    List.of(new GenUiData.Col("LIMIT_NAME", "text", null, "the limit's name", false, null), new GenUiData.Col("LIMIT_USD", "number", "USD", "the limit", false, true),
                            new GenUiData.Col("USED_USD", "number", "USD", "what is used", false, true), new GenUiData.Col("OWNER", "text", null, "who owns it", true, null))),
            new GenUiData.Table("weather", "Weather", "One row per city.", "city", false, false, null, false,
                    List.of(new GenUiData.Col("CITY", "text", null, null, false, null))));

    private static final Map<String, Object> TABLE_FRAGMENT = fragment("finance/limit-table@1", "finance@1",
            Map.of("rows", Map.of("type", "table", "required", true), "title", Map.of("type", "text", "required", false)));
    private static final Map<String, Object> FORM_FRAGMENT = fragment("core/action-form@1", "core@1",
            Map.of("action", Map.of("type", "text", "required", true), "title", Map.of("type", "text", "required", false)));

    private static Map<String, Object> fragment(String id, String line, Map<String, Object> params) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("id", id);
        f.put("libraries_line", line);
        f.put("params", params);
        f.put("doc", Map.of("summary", "a fragment for tests", "example", Map.of("use", id, "with", Map.of("title", "Example"))));
        return f;
    }

    @TempDir Path dir;
    private final List<AccessLog.Event> events = new CopyOnWriteArrayList<>();
    private final List<List<ChatMessage>> asked = new ArrayList<>();
    private final List<String> schemas = new ArrayList<>();
    private final List<String> checked = new ArrayList<>();
    private final Deque<String> answers = new ArrayDeque<>();
    private final AtomicInteger opened = new AtomicInteger();
    private final AtomicLong clock = new AtomicLong();
    /** The whole draft's compile (a fake: the problems it is told to give); null as most tests: no compiler wired. */
    private GenUiLocalApp.Compile compile;
    private final List<Map<String, String>> compiled = new ArrayList<>();

    /** The fake model: the scripted answers in order, each call recorded; time moves 1.5 s per answer. */
    private GenUiLocalApp.Writer writer() {
        return (messages, schema, seed) -> {
            asked.add(List.copyOf(messages));
            schemas.add(schema);
            clock.addAndGet(1_500_000_000L);
            return new GenUiLocalApp.Reply(answers.isEmpty() ? "{}" : answers.poll(), "local/fake-model", 100, 20, 0);
        };
    }

    private static String panels(String title) throws Exception {
        return JSON.writeValueAsString(Map.of("reasoning", "limit-table over limit_use",
                "panels", List.of(Map.of("use", "finance/limit-table@1", "with", Map.of("rows", "$.limit_use", "title", title)))));
    }

    private static String ending(String reasoning) throws Exception {
        return JSON.writeValueAsString(Map.of("reasoning", reasoning, "panels", List.of(Map.of("use", "finance/limit-table@1", "with", Map.of("rows", "$.limit_use")))));
    }

    private GenUiLocalApp app(GenUiLocalApp.Settings settings, GenUiShipRule.Verdict verdict, String level, List<String> actions) throws Exception {
        Path card = dir.resolve("card.md");
        Files.writeString(card, "A test card. Begin reasoning with DECLINED: or ASK: when the view cannot be made.");
        GenUiLocalApp.Check check = (who, appDocument, page) -> {
            checked.add(page);
            return page.contains("GOOD") || page.contains("core/data-table@1") ? Map.of("ok", true)
                    : Map.of("ok", false, "problems", List.of(Map.of("severity", "error", "code", "RCH-9152", "message", "unknown name", "fix", "write LIMIT_NAME")));
        };
        java.util.function.Consumer<AccessLog.Event> sink = events::add;
        return new GenUiLocalApp(settings, GenUiLocalAppPlan.Recipes.load(""), GenUiAskDirect.Card.load(card.toString()), verdict, level, DATA,
                (who, query, shapes, limit) -> List.of(TABLE_FRAGMENT, FORM_FRAGMENT), check, who -> actions, new GenUiAudit(sink, sink, java.time.Instant::now),
                who -> {
                    opened.incrementAndGet();
                    return writer();
                }, clock::get, compile);
    }

    private static GenUiLocalApp.Settings on() {
        return new GenUiLocalApp.Settings(true, "", 2, 12, 24, 5, 1, 7, 3);
    }

    private static GenUiShipRule.Verdict passed() {
        return new GenUiShipRule.Verdict("on", "passed", Map.of());
    }

    private static Principal ann() {
        return new Principal("ann", List.of("analyst"));
    }

    // ---- off unless ------------------------------------------------------------------------------------------------------------------

    @Test
    void offByDefaultAndNoModelIsOpened() throws Exception {
        GenUiLocalApp a = app(GenUiLocalApp.Settings.defaults(), passed(), LEVEL, List.of());
        assertThat(a.off()).contains("drishti.genui.local-app.enabled");
        GenUiLocalApp.Draft d = a.build(ann(), REQUEST, null);
        assertThat(d.outcome()).isEqualTo("switched-off");
        assertThat(opened).hasValue(0);
        assertThat(a.state()).containsEntry("available", false);
    }

    @Test
    void offUntilTheShipRulePassesAndOffBelowLevel110() throws Exception {
        GenUiLocalApp a = app(on(), GenUiShipRule.Verdict.off("no ship-rule numbers"), LEVEL, List.of());
        assertThat(a.build(ann(), REQUEST, null).message()).contains("the ship rule: no ship-rule numbers");
        assertThat(app(on(), passed(), "1.9", List.of()).off()).contains("1.9 holds no applications");
        assertThat(opened).hasValue(0);
    }

    // ---- one page at a time over the server's plan -----------------------------------------------------------------------------------

    @Test
    void eachPageIsOneAnswerHeldToItsOwnSchemaAndTheServerWritesTheApplication() throws Exception {
        answers.add(panels("GOOD list"));
        answers.add(panels("GOOD breakdown"));
        GenUiLocalApp.Draft d = app(on(), passed(), LEVEL, List.of()).build(ann(), REQUEST, null);
        assertThat(d.outcome()).as(d.message()).isEqualTo("built");
        assertThat(d.plan().recipe()).as("'every', 'breakdown' pick the recipe").isEqualTo("list-and-breakdown");
        assertThat(d.plan().tables()).extracting(GenUiData.Table::name).containsExactly("limit_use");
        assertThat(d.pages()).extracting(GenUiLocalApp.PageDraft::id).containsExactly("list", "breakdown");
        assertThat(d.pages()).allMatch(p -> p.outcome().equals("written") && p.tries() == 1 && p.seconds() == 1.5);
        assertThat(asked).as("one model answer per page").hasSize(2);
        String system = asked.get(1).get(0).content();
        assertThat(system).startsWith("A test card.").contains("Write only the page breakdown (Breakdown)").contains("list (List), breakdown (Breakdown)")
                .contains("This page names no action.").contains("Offered fragments:");
        String user = asked.get(1).get(asked.get(1).size() - 1).content();
        assertThat(user).startsWith(REQUEST).contains("Write the page 'Breakdown'").contains("limit_use: LIMIT_NAME text").contains("OWNER text masked")
                .doesNotContain("weather");
        JsonNode schema = JSON.readTree(schemas.get(0));
        assertThat(schema.at("/required").toString()).isEqualTo("[\"reasoning\",\"panels\"]");
        assertThat(schema.toString()).contains("\"enum\":[\"finance/limit-table@1\"]").doesNotContain("CITY");
        String app = d.app();
        assertThat(app).startsWith("rachana: 1.10\napp: " + d.plan().app() + "\n").contains("start: list")
                .contains("  list: { sutra: " + d.plan().app() + "-list@1, title: \"List\" }").contains("libraries: [finance@1]").doesNotContain("panels");
        String page = d.pages().get(0).text();
        assertThat(page).startsWith("rachana: 1.10\nsutra: " + d.plan().app() + "-list\nversion: 1\napp: " + d.plan().app() + "\n")
                .contains("limit_use: { table: limit_use }").contains("use: finance/limit-table@1").contains("libraries: [finance@1]");
        assertThat(d.json()).containsKeys("outcome", "plan", "app", "pages", "rounds", "model", "card");
    }

    @Test
    void aRefusedPageGoesBackAtMostTwiceThenIsThePlainTable() throws Exception {
        answers.add(panels("BAD"));
        answers.add(panels("BAD"));
        answers.add(panels("BAD"));
        answers.add(panels("GOOD breakdown"));
        GenUiLocalApp.Draft d = app(on(), passed(), LEVEL, List.of()).build(ann(), REQUEST, "list-and-breakdown");
        assertThat(d.outcome()).isEqualTo("built");
        GenUiLocalApp.PageDraft list = d.pages().get(0);
        assertThat(list.outcome()).isEqualTo("fallback");
        assertThat(list.tries()).as("one answer and two repairs").isEqualTo(3);
        assertThat(list.text()).contains("use: core/data-table@1").contains("- label: LIMIT_NAME\n      bind: '@.LIMIT_NAME'").doesNotContain("OWNER").contains("app: " + d.plan().app());
        List<ChatMessage> second = asked.get(1);
        assertThat(second.get(second.size() - 1).content()).startsWith("The compiler refused the answer:").contains("RCH-9152").contains("write LIMIT_NAME");
        assertThat(second.get(second.size() - 2).role()).isEqualTo("assistant");
        assertThat(d.pages().get(1).outcome()).isEqualTo("written");
        assertThat(d.message()).contains("Made 2 pages, 1 shown as a plain table");
        assertThat(d.app()).contains("libraries: [core@1, finance@1]");
    }

    @Test
    void aDeclineOnTheFirstPageEndsTheRequestOnALaterPageOnlyThatPage() throws Exception {
        answers.add(ending("DECLINED: I can't show that from the data available to you."));
        GenUiLocalApp.Draft d = app(on(), passed(), LEVEL, List.of()).build(ann(), REQUEST, "list-and-breakdown");
        assertThat(d.outcome()).isEqualTo("declined");
        assertThat(d.message()).isEqualTo("I can't show that from the data available to you.");
        assertThat(asked).hasSize(1);
        assertThat(d.app()).isNull();

        asked.clear();
        answers.add(panels("GOOD list"));
        answers.add(ending("ASK: Do you mean used or limit?"));
        GenUiLocalApp.Draft d2 = app(on(), passed(), LEVEL, List.of()).build(ann(), REQUEST, "list-and-breakdown");
        assertThat(d2.outcome()).isEqualTo("built");
        assertThat(d2.pages()).extracting(GenUiLocalApp.PageDraft::outcome).containsExactly("written", "fallback");
        assertThat(asked).as("an ending is never repaired").hasSize(2);
    }

    @Test
    void aRequestNoTableAnswersIsDeclinedWithoutAModelCall() throws Exception {
        GenUiData none = who -> List.of();
        Path card = dir.resolve("card.md");
        Files.writeString(card, "card DECLINED: ASK:");
        GenUiLocalApp a = new GenUiLocalApp(on(), GenUiLocalAppPlan.Recipes.load(""), GenUiAskDirect.Card.load(card.toString()), passed(), LEVEL, none,
                (who, q, s, l) -> List.of(), (who, ap, p) -> Map.of("ok", true), null, new GenUiAudit(e -> { }, e -> { }, java.time.Instant::now), who -> writer(), clock::get);
        assertThat(a.build(ann(), REQUEST, null).outcome()).isEqualTo("declined");
        assertThat(asked).isEmpty();
    }

    // ---- recipes and actions -------------------------------------------------------------------------------------------------------------

    @Test
    void actionPagesArePlannedOnlyWithTheCallersActionsAndTheSchemaHoldsThem() throws Exception {
        GenUiLocalAppPlan.Recipes recipes = GenUiLocalAppPlan.Recipes.load("");
        GenUiLocalAppPlan.Recipe pa = recipes.byId("propose-approve");
        GenUiLocalAppPlan.Plan bare = GenUiLocalAppPlan.plan("propose a limit change", pa, DATA.tables(ann()), List.of(), 3, 12);
        assertThat(bare.pages()).extracting(GenUiLocalAppPlan.Page::id).as("no action: no form, no approvals").containsExactly("list");
        GenUiLocalAppPlan.Plan full = GenUiLocalAppPlan.plan("propose a limit change", pa, DATA.tables(ann()), List.of("limits.propose-action", "limits.approve", "limits.reject"), 3, 12);
        assertThat(full.pages()).extracting(GenUiLocalAppPlan.Page::id).containsExactly("list", "propose", "approve");
        assertThat(full.pages().get(1).actions()).containsExactly("limits.propose-action");
        assertThat(full.pages().get(2).actions()).containsExactly("limits.approve", "limits.reject");
        assertThat(full.actions()).containsExactly("limits.propose-action", "limits.approve", "limits.reject");
        assertThat(GenUiLocalAppPlan.choose(recipes, "propose a limit change and approve it", null).id()).isEqualTo("propose-approve");
        assertThat(GenUiLocalAppPlan.choose(recipes, "watch the trend of limit use daily", null).id()).isEqualTo("monitor");
        assertThat(GenUiLocalAppPlan.choose(recipes, "zzz", null).id()).as("none matches: the first recipe").isEqualTo("overview");
        assertThat(GenUiLocalAppPlan.plan("x", pa, DATA.tables(ann()), List.of(), 3, 12).app()).isEqualTo(GenUiLocalAppPlan.plan("x", pa, DATA.tables(ann()), List.of(), 3, 12).app())
                .matches("propose-approve-[0-9a-f]{8}");

        String schema = GenUiLocalApp.schema(List.of(FORM_FRAGMENT), Map.of("limit_use", Map.of("columns", List.of("LIMIT_NAME"))), List.of("limits.approve", "limits.reject"));
        assertThat(JSON.readTree(schema).at("/properties/panels/items/properties/with/properties/action/enum").toString()).isEqualTo("[\"limits.approve\",\"limits.reject\"]");

        answers.add(panels("GOOD list"));
        answers.add(panels("GOOD propose"));
        answers.add(panels("GOOD approve"));
        GenUiLocalApp.Draft d = app(on(), passed(), LEVEL, List.of("limits.propose-action", "limits.approve")).build(ann(), "propose a limit change and approve it", null);
        assertThat(d.app()).contains("actions: [limits.propose-action, limits.approve]");
        assertThat(asked.get(1).get(0).content()).contains("Actions this page may name, exactly as written: limits.propose-action. Never another.");
    }

    @Test
    void anUnknownRecipeIsRefusedAndABrokenRecipesFileSwitchesOff() throws Exception {
        assertThat(app(on(), passed(), LEVEL, List.of()).build(ann(), REQUEST, "nope").outcome()).isEqualTo("refused");
        assertThat(GenUiLocalAppPlan.Recipes.load("").list()).extracting(GenUiLocalAppPlan.Recipe::id)
                .containsExactly("overview", "list-and-breakdown", "monitor", "propose-approve", "compare");
        Path bad = dir.resolve("recipes.yaml");
        Files.writeString(bad, "recipes:\n  - id: Bad Id\n    pages: [{id: a, purpose: x}]\n");
        assertThat(GenUiLocalAppPlan.Recipes.load(bad.toString()).problem()).contains("a recipe id matches");
        Files.writeString(bad, "recipes:\n  - id: one\n    pages: [{id: a}]\n");
        assertThat(GenUiLocalAppPlan.Recipes.load(bad.toString()).problem()).contains("has no purpose");
        assertThat(GenUiLocalAppPlan.Recipes.load(dir.resolve("missing.yaml").toString()).usable()).isFalse();
    }

    // ---- budgets, experimental, audit -------------------------------------------------------------------------------------------------

    @Test
    void theRoundsBudgetBoundsTheWholeApplication() throws Exception {
        for (int i = 0; i < 9; i++) {
            answers.add(panels("BAD"));
        }
        GenUiLocalApp.Draft d = app(new GenUiLocalApp.Settings(true, "", 2, 12, 4, 5, 1, -1, 3), passed(), LEVEL, List.of()).build(ann(), "watch limit use", "monitor");
        assertThat(asked).as("at most four answers for the whole application").hasSize(4);
        assertThat(d.rounds()).isEqualTo(4);
        assertThat(d.pages()).extracting(GenUiLocalApp.PageDraft::outcome).containsOnly("fallback");
        assertThat(d.pages()).hasSize(3);
    }

    @Test
    void experimentalNumbersMarkEveryDraftAndTheAuditHoldsNoRequestText() throws Exception {
        answers.add(panels("GOOD"));
        GenUiLocalApp.Draft d = app(on(), new GenUiShipRule.Verdict("experimental", "offered as experimental; 70.0 % compile", Map.of()), LEVEL, List.of())
                .build(ann(), "an overview of limit use", "overview");
        assertThat(d.experimental()).isTrue();
        assertThat(d.message()).contains("Experimental: offered as experimental");
        AccessLog.Event e = events.stream().filter(x -> "genui.local-app".equals(x.action())).findFirst().orElseThrow();
        assertThat(e.detail()).contains("outcome=built").contains("ship=experimental").contains("recipe=overview").contains("pages=1/0").contains("model=local/fake-model")
                .doesNotContain("overview of limit use");
        assertThat(events.stream().filter(x -> "genui.local-app.check".equals(x.action())).count()).isEqualTo(1);
    }

    @Test
    void aModelThatCannotBeOpenedSwitchesOffAndAModelErrorRefuses() throws Exception {
        Path card = dir.resolve("card.md");
        Files.writeString(card, "card DECLINED: ASK:");
        GenUiLocalApp noModel = new GenUiLocalApp(on(), GenUiLocalAppPlan.Recipes.load(""), GenUiAskDirect.Card.load(card.toString()), passed(), LEVEL, DATA,
                (who, q, s, l) -> List.of(TABLE_FRAGMENT), (who, ap, p) -> Map.of("ok", true), null, new GenUiAudit(e -> { }, e -> { }, java.time.Instant::now), who -> {
                    throw new LlmException(LlmException.Kind.CONFIG, "no chat model is configured");
                }, clock::get);
        assertThat(noModel.build(ann(), REQUEST, null).outcome()).isEqualTo("switched-off");
        GenUiLocalApp failing = new GenUiLocalApp(on(), GenUiLocalAppPlan.Recipes.load(""), GenUiAskDirect.Card.load(card.toString()), passed(), LEVEL, DATA,
                (who, q, s, l) -> List.of(TABLE_FRAGMENT), (who, ap, p) -> Map.of("ok", true), null, new GenUiAudit(e -> { }, e -> { }, java.time.Instant::now),
                who -> (m, s, seed) -> {
                    throw new LlmException(LlmException.Kind.TIMEOUT, "the model server did not answer in time");
                }, clock::get);
        GenUiLocalApp.Draft d = failing.build(ann(), REQUEST, null);
        assertThat(d.outcome()).isEqualTo("refused");
        assertThat(d.message()).contains("did not answer in time");
    }

    // ---- whole-draft compile and the task count -----------------------------------------------------------------------------------------

    @Test
    void builtOnlyWhenTheWholeDraftCompilesOnTheServer() throws Exception {
        compile = (who, files) -> {
            compiled.add(Map.copyOf(files));
            return files.values().stream().anyMatch(t -> t.contains("GOOD breakdown")) ? List.of("RCH-2203 pages/x.sutra.yaml: an unknown action") : List.of();
        };
        answers.add(panels("GOOD list"));
        answers.add(panels("GOOD breakdown"));
        GenUiLocalApp.Draft d = app(on(), passed(), LEVEL, List.of()).build(ann(), REQUEST, null);
        assertThat(d.outcome()).isEqualTo("not-compiled");
        assertThat(d.message()).contains("RCH-2203").contains("does not compile");
        assertThat(d.app()).as("no application is answered for a draft that does not compile").isNull();
        Map<String, String> files = compiled.get(0);
        assertThat(files).containsKey(d.plan().app() + ".app.yaml").containsKey("pages/" + d.plan().app() + "-list.sutra.yaml")
                .containsKey("pages/" + d.plan().app() + "-breakdown.sutra.yaml");
        answers.add(panels("GOOD list"));
        answers.add(panels("GOOD other"));
        assertThat(app(on(), passed(), LEVEL, List.of()).build(ann(), REQUEST, null).outcome()).isEqualTo("built");
    }

    @Test
    void aRequestStopsCallingTheModelAtItsDeadline() throws Exception {
        answers.add(panels("BAD"));
        answers.add(panels("BAD"));
        answers.add(panels("BAD"));
        GenUiLocalApp.Settings tight = new GenUiLocalApp.Settings(true, "", 2, 12, 24, 5, 1, 7, 3, 10, 2);
        app(tight, passed(), LEVEL, List.of());                          // writes the card
        clock.set(0);
        GenUiLocalApp.Writer slow = writer();
        GenUiLocalApp.Draft d = new GenUiLocalApp(tight, GenUiLocalAppPlan.Recipes.load(""), GenUiAskDirect.Card.load(dir.resolve("card.md").toString()), passed(), LEVEL,
                DATA, (who, q, sh, l) -> List.of(TABLE_FRAGMENT), (who, ap, pg) -> pg.contains("core/data-table@1") ? Map.of("ok", true) : Map.of("ok", false, "problems", List.of()), null,
                new GenUiAudit(e -> { }, e -> { }, java.time.Instant::now), who -> (m, sc, seed) -> {
                    clock.addAndGet(6_000_000_000L);                         // each answer takes 6 s; the request has 10 s
                    return slow.write(m, sc, seed);
                }, clock::get).build(ann(), REQUEST, null);
        assertThat(d.outcome()).isEqualTo("built");
        assertThat(asked).as("two answers reach the 10 s deadline; no third call").hasSize(2);
        assertThat(d.pages()).allMatch(p -> p.outcome().equals("fallback"));
        assertThat(d.message()).contains("deadline-seconds");
        assertThat(new GenUiLocalApp.Settings(true, "", 2, 12, 24, 5, 1, 7, 3).deadlineSeconds()).isEqualTo(300);
        assertThat(new GenUiLocalApp.Settings(true, "", 2, 12, 24, 5, 1, 7, 3, 1, 99).concurrent()).as("clamped").isEqualTo(16);
    }

    @Test
    void aNodeMakesAtMostItsConcurrentRequests() throws Exception {
        Files.writeString(dir.resolve("card.md"), "card DECLINED: ASK:");
        GenUiLocalApp.Settings one = new GenUiLocalApp.Settings(true, "", 0, 12, 24, 5, 1, 7, 3, 300, 1);
        java.util.concurrent.atomic.AtomicReference<GenUiLocalApp> self = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<GenUiLocalApp.Draft> second = new java.util.concurrent.atomic.AtomicReference<>();
        String good = panels("GOOD");
        GenUiLocalApp a = new GenUiLocalApp(one, GenUiLocalAppPlan.Recipes.load(""), GenUiAskDirect.Card.load(dir.resolve("card.md").toString()), passed(), LEVEL, DATA,
                (who, q, sh, l) -> List.of(TABLE_FRAGMENT), (who, ap, pg) -> Map.of("ok", true), null, new GenUiAudit(e -> { }, e -> { }, java.time.Instant::now),
                who -> (m, sc, seed) -> {
                    if (second.get() == null) {                                // while ann's request runs, ben asks on the same node
                        second.set(self.get().build(new Principal("ben", List.of("analyst")), REQUEST, null));
                    }
                    return new GenUiLocalApp.Reply(good, "local/fake-model", 1, 1, 0);
                }, clock::get);
        self.set(a);
        assertThat(a.build(ann(), REQUEST, null).outcome()).isEqualTo("built");
        assertThat(second.get().outcome()).isEqualTo("refused");
        assertThat(second.get().message()).contains("drishti.genui.local-app.concurrent");
        assertThat(a.build(new Principal("ben", List.of("analyst")), REQUEST, null).outcome()).as("the slot is free again").isEqualTo("built");
    }
}
