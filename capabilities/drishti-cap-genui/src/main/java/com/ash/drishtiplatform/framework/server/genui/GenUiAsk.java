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

import com.ash.drishtiplatform.ai.api.CallContext;
import com.ash.drishtiplatform.ai.api.LlmException;
import com.ash.drishtiplatform.ai.api.llm.Canonical.ChatMessage;
import com.ash.drishtiplatform.ai.api.llm.Canonical.ToolCall;
import com.ash.drishtiplatform.ai.api.llm.Canonical.ToolDefinition;
import com.ash.drishtiplatform.ai.api.llm.ChatCompletion;
import com.ash.drishtiplatform.ai.api.llm.ChatCompletionRequest;
import com.ash.drishtiplatform.ai.api.llm.LLMFactory;
import com.ash.drishtiplatform.ai.api.llm.LLMModel;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The Ask loop (design D5, lane GK): a person's question becomes a board, on the server, in Java, by calling the services the endpoints call (never HTTP to itself)
 * AS THE SIGNED-IN USER. The model is reached through {@link LLMFactory} with feature {@code genui}, so the AI policy's roles, masks, limits, cost cap and audit
 * apply; it sees names and shapes only (no row), is given the prompt card ({@link GenUiAskCard}) and five tools: {@code describe_data}, {@code search_fragments},
 * {@code get_fragment}, {@code check_sutra} and {@code publish_ui}. Bounded: at most {@code rounds} model turns (8) and {@code checks} checks (3); each tool
 * result carries {@code budget: {rounds_left, checks_left}}. The answer is one of four endings: a published board ({@code published}), {@code DECLINED:} in words,
 * {@code ASK:} a question back, or {@code FALLBACK: <table>} (also when the budget runs out), which the server draws itself as a plain table of a table the caller was
 * offered. A model never writes a row (the check refuses a data source that is not a table, RGK-110) and never reaches a second person: the board is the caller's own,
 * as any board of the set. The published question is the person's own, not the model's note. Nothing here is kept per user beyond the question in flight: all other state is in the call.
 */
public final class GenUiAsk {

    /** The limits of one ask (design D10) and the model to use ({@code ""}: the AI layer's default). */
    public record Settings(int rounds, int checks, String model) {
        public Settings {
            rounds = Math.max(2, rounds);
            checks = Math.max(1, checks);
            model = model == null ? "" : model.strip();
        }

        public static Settings defaults() {
            return new Settings(8, 3, "");
        }
    }

    /**
     * What an ask came to.
     *
     * @param outcome {@code published}, {@code fallback} (a plain table), {@code declined}, {@code ask}, {@code refused} (the policy or the model said no, in words) or
     *                {@code switched-off}
     */
    public record Answer(String outcome, String message, GenUiBoards.Board board, int rounds, int checks) {
        public Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("outcome", outcome);
            m.put("message", message);
            if (board != null) {
                m.put("board", board.id());
                m.put("version", board.version());
                m.put("tables", board.tables());
            }
            m.put("rounds", rounds);
            m.put("checks", checks);
            return m;
        }
    }

    static final String NOT_THERE = "I can't show that from the data available to you: the question could not be matched to a table.";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int RESULT_CHARS = 12_000;
    private static final Pattern PLAIN = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern TABLE_WORD = Pattern.compile("[A-Za-z_][A-Za-z0-9_.]*");

    private final LLMFactory factory;
    private final GenUiCatalogue catalogue;
    private final GenUiVisibility visibility;
    private final GenUiData data;
    private final GenUiTables tables;
    private final GenUiCheck check;
    private final GenUiBoards boards;
    private final GenUiAudit audit;
    private final GenUiAskCard card;
    private final Settings settings;
    private final List<ToolDefinition> tools = tools();

    public GenUiAsk(LLMFactory factory, GenUiCatalogue catalogue, GenUiVisibility visibility, GenUiData data, GenUiTables tables, GenUiCheck check, GenUiBoards boards,
            GenUiAudit audit, GenUiAskCard card, Settings settings) {
        this.factory = factory;
        this.catalogue = catalogue;
        this.visibility = visibility;
        this.data = data;
        this.tables = tables;
        this.check = check;
        this.boards = boards;
        this.audit = audit;
        this.card = card;
        this.settings = settings;
    }

    /** One run's own state: nothing outlives the call. */
    private static final class Run {
        int rounds;
        int checks;
        boolean stopped;
        int promptTokens;
        int completionTokens;
        double cost;
        String model = "";
        final Set<String> passed = new LinkedHashSet<>();
        final List<String> described = new ArrayList<>();
        String lastTable;
        GenUiBoards.Board board;
        String say = "";
        String refusal;
    }

    /** Users with a question in flight on this node (a transient set, emptied as each question ends: nothing outlives a call). */
    private final Set<String> inFlight = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * Whether Ask can answer on this server: its prompt card passed its checks and a chat model resolves. Server-wide facts only (never a person's), so the
     * console may keep the answer for the whole server.
     */
    public boolean available() {
        if (!card.usable()) {
            return false;
        }
        try {
            factory.gateway().registry().chat(settings.model().isBlank() ? null : settings.model());
            return true;
        } catch (LlmException e) {
            return false;
        }
    }

    /**
     * Asks for {@code who}: the loop, then one audit event whatever the ending. One question per user at a time on a node ({@code refused} for a second one: a
     * person's parallel questions would each spend up to eight model calls past every per-call limit).
     */
    public Answer ask(Principal who, String question) {
        String key = who.user().trim().toLowerCase(java.util.Locale.ROOT);
        if (!inFlight.add(key)) {                                       // atomic: only one of two simultaneous calls gets in
            return done(who, new Run(), "refused", "one question at a time: your previous question is still being answered; wait for it, then ask again.", question);
        }
        try {
            return loop(who, question);
        } finally {
            inFlight.remove(key);
        }
    }

    private Answer loop(Principal who, String question) {
        if (!card.usable()) {
            return done(who, new Run(), "switched-off", "Ask is switched off on this server: its prompt card was refused; an administrator finds the reason in the server log.", question);
        }
        LLMModel model;
        try {
            model = factory.model(settings.model(), "chat", new CallContext(who.user(), Set.copyOf(who.roles()), "genui"));
        } catch (LlmException e) {
            return done(who, new Run(), "switched-off", "Ask is switched off on this server: " + e.getMessage() + ".", question);
        }
        Run run = new Run();
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(card.text()));
        messages.add(ChatMessage.user("Question: " + flat(question)));
        while (run.rounds < settings.rounds()) {
            run.rounds++;
            boolean last = run.rounds == settings.rounds() || run.stopped;
            ChatCompletion c;
            try {
                c = model.chatCompletionsCreate(new ChatCompletionRequest("", messages, last ? null : tools, null, null, null, 0.0, null, null, 3000, null, null, null, null,
                        null, null, null, null, null));
            } catch (LlmException e) {
                return done(who, run, "refused", e.getMessage(), question);
            }
            if (c.usage() != null) {
                run.promptTokens += c.usage().promptTokens();
                run.completionTokens += c.usage().completionTokens();
            }
            if (c.drishti() != null) {
                run.cost += c.drishti().costUsd();
                run.model = c.drishti().qualifiedModel() == null ? "" : c.drishti().qualifiedModel();
            }
            List<ToolCall> calls = c.toolCalls();
            if (calls.isEmpty()) {
                return ending(who, run, c.text(), question);
            }
            messages.add(ChatMessage.assistant(c.text(), calls));
            for (ToolCall call : calls) {
                String result = tool(who, run, call, question);
                if (run.refusal != null) {
                    return done(who, run, "refused", run.refusal, question);
                }
                if (run.board != null) {
                    return done(who, run, "published", cut(run.say.isBlank() ? c.text() == null || c.text().isBlank() ? "Here is the view." : c.text().strip() : run.say, 600), question);
                }
                messages.add(ChatMessage.tool(call.id(), result));
            }
        }
        return fallback(who, run, run.lastTable != null ? run.lastTable : run.described.isEmpty() ? null : run.described.get(0), question);
    }

    // ---- the four endings --------------------------------------------------------------------------------------------------------

    private Answer ending(Principal who, Run run, String text, String question) {
        String t = text == null ? "" : text.strip();
        for (String line : t.split("\\R")) {
            String l = line.strip();
            if (l.startsWith("DECLINED:")) {
                return done(who, run, "declined", cut(t.substring(t.indexOf("DECLINED:") + 9).strip(), 600), question);
            }
            if (l.startsWith("ASK:")) {
                return done(who, run, "ask", cut(t.substring(t.indexOf("ASK:") + 4).strip(), 600), question);
            }
            if (l.startsWith("FALLBACK:")) {
                String word = l.substring(9).strip().replaceAll("^[`<'\"\\s]+|[`>'\".\\s]+$", "");
                return fallback(who, run, TABLE_WORD.matcher(word).matches() ? word : null, question);
            }
        }
        return done(who, run, "declined", NOT_THERE, question);              // none of the four endings: never shown raw
    }

    /** The plain table of a table the caller was offered (every unmasked column, no aggregate), published as a board; a table not offered is "not there". */
    private Answer fallback(Principal who, Run run, String table, String question) {
        GenUiData.Table t = table == null ? null : data.tables(who).stream().filter(x -> x.name().equals(table)).findFirst().orElse(null);
        String sutra = t == null ? null : floor(t, question);
        if (sutra != null) {
            Map<String, Object> r = check.verify(who, sutra);
            if (Boolean.TRUE.equals(r.get("ok"))) {
                try {
                    run.board = store(who, sutra, r, question);
                    return done(who, run, "fallback", "Shown as a plain table: " + t.title() + ".", question);
                } catch (GenUiException e) {
                    return done(who, run, "refused", e.getMessage(), question);
                }
            }
        }
        return done(who, run, "declined", NOT_THERE, question);
    }

    /** The floor Sutra of the card's example A over every unmasked column of a table (the shape of the eval runner's floor panels). */
    static String floor(GenUiData.Table t, String question) {
        if (!PLAIN.matcher(t.name()).matches()) {
            return null;
        }
        StringBuilder cols = new StringBuilder();
        int n = 0;
        for (GenUiData.Col c : t.columns()) {
            if (!c.masked() && PLAIN.matcher(c.name()).matches() && n++ < 40) {
                cols.append("        - { label: \"").append(c.name()).append("\", bind: \"@.").append(c.name()).append("\" }\n");
            }
        }
        if (n == 0) {
            return null;
        }
        String title = flat(t.title()).replace("\"", "'");
        return "rachana: " + com.ash.drishtiplatform.framework.rachana.DrishtiRachana.level() + "\nsutra: ask-plain-table\nversion: 1\ndoc:\n  summary: \"" + cut(title, 80) + " as supplied, one row a line.\"\n"
                + "  description: \"Answers the question: " + cut(flat(question).replace("\"", "'"), 200)
                + ". Shown as a plain table: every column as supplied by " + com.ash.drishtiplatform.framework.common.Branding.name("the server") + ", nothing computed on the view.\"\nlibraries: [core@1]\ndata:\n  " + t.name() + ": { table: "
                + t.name() + " }\npanels:\n  - use: core/data-table@1\n    with:\n      title: \"" + cut(title, 80) + "\"\n      rows: \"$." + t.name() + "\"\n      columns:\n" + cols;
    }

    private Answer done(Principal who, Run run, String outcome, String message, String question) {
        Answer a = new Answer(outcome, message, run.board, run.rounds, run.checks);
        audit.ask(who, outcome, run.board == null ? null : run.board.id(), "card=" + card.hash() + " model=" + run.model + " rounds=" + run.rounds + " checks=" + run.checks
                + " tokens=" + run.promptTokens + "/" + run.completionTokens + " cost=" + String.format(java.util.Locale.ROOT, "%.4f", run.cost)
                + (run.board == null ? "" : " tables=" + String.join(",", run.board.tables()) + " hash=" + run.board.hash()));
        return a;
    }

    // ---- the five tools, as the signed-in user ------------------------------------------------------------------------------------

    private String tool(Principal who, Run run, ToolCall call, String question) {
        Map<String, Object> out;
        try {
            JsonNode args = call.function().arguments() == null || call.function().arguments().isBlank() ? JSON.createObjectNode() : JSON.readTree(call.function().arguments());
            @SuppressWarnings("unchecked")
            Map<String, Object> a = args.isObject() ? JSON.convertValue(args, Map.class) : Map.of();
            out = switch (call.function().name()) {
                case "describe_data" -> describe(who, run, a);
                case "search_fragments" -> search(who, a);
                case "get_fragment" -> get(who, a);
                case "check_sutra" -> checkTool(who, run, a);
                case "publish_ui" -> publish(who, run, a, question);
                default -> error("DRS-400", "no tool called '" + call.function().name() + "'");
            };
        } catch (GenUiException e) {
            out = error(e.code(), e.getMessage());
        } catch (java.io.IOException | RuntimeException e) {
            out = error("DRS-400", "the arguments are not a JSON object of the tool's parameters");
        }
        out = new LinkedHashMap<>(out);
        out.put("budget", Map.of("rounds_left", settings.rounds() - run.rounds, "checks_left", Math.max(0, settings.checks() - run.checks)));
        try {
            String s = JSON.writeValueAsString(out);
            return s.length() > RESULT_CHARS ? s.substring(0, RESULT_CHARS) + "...truncated" : s;
        } catch (java.io.IOException e) {
            return "{\"error\":{\"code\":\"DRS-500\",\"message\":\"the result could not be written\"}}";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> describe(Principal who, Run run, Map<String, Object> a) {
        Map<String, Object> r = tables.list(who, str(a.get("query")), str(a.get("domain")), 10);
        for (Object t : (List<?>) r.get("tables")) {
            run.described.add(String.valueOf(((Map<String, Object>) t).get("name")));
        }
        return r;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> search(Principal who, Map<String, Object> a) {
        Map<String, Object> body = new LinkedHashMap<>(a);
        Object limit = body.get("limit");
        body.put("limit", limit instanceof Number n ? Math.min(5, Math.max(1, n.intValue())) : 5);
        Map<String, Object> found = catalogue.search(GenUiCatalogue.Query.of(body), visibility.of(who)).json();
        List<Map<String, Object>> slim = new ArrayList<>();
        for (Object o : (List<?>) found.get("results")) {
            Map<String, Object> r = (Map<String, Object>) o;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.get("id"));
            Map<String, Object> doc = r.get("doc") instanceof Map<?, ?> d ? (Map<String, Object>) d : Map.of();
            Map<String, Object> slimDoc = new LinkedHashMap<>();
            for (String k : List.of("summary", "use-when", "avoid-when")) {
                if (doc.get(k) != null) {
                    slimDoc.put(k, doc.get(k));
                }
            }
            m.put("doc", slimDoc);
            if (r.get("fit") != null) {
                m.put("fit", r.get("fit"));
            }
            m.put("use", r.get("use"));
            slim.add(m);
        }
        return Map.of("results", slim, "count", slim.size());
    }

    private Map<String, Object> get(Principal who, Map<String, Object> a) {
        String id = str(a.get("id"));
        int slash = id.indexOf('/');
        int at = id.lastIndexOf('@');
        if (slash <= 0) {
            throw GenUiException.bad("id is library/name@major, as search_fragments wrote it");
        }
        Integer major = null;
        String name = id.substring(slash + 1);
        if (at > slash) {
            name = id.substring(slash + 1, at);
            try {
                major = Integer.valueOf(id.substring(at + 1));
            } catch (NumberFormatException e) {
                throw GenUiException.bad("id is library/name@major");
            }
        }
        Map<String, Object> f = new LinkedHashMap<>(catalogue.get(id.substring(0, slash), name, major, GenUiFit.tables(a.get("tables")), visibility.ofCall(who))
                .orElseThrow(() -> GenUiException.notFound("fragment")));
        f.remove("source");
        return f;
    }

    private Map<String, Object> checkTool(Principal who, Run run, Map<String, Object> a) {
        if (run.checks >= settings.checks()) {
            run.stopped = true;
            return stopResult(run, "no check left");
        }
        run.checks++;
        String text = str(a.get("sutra"));
        Map<String, Object> r = new LinkedHashMap<>(check.verify(who, text));
        audit.check(who, "genui.ask.check", null, r);
        if (r.get("plan") instanceof Map<?, ?> p && p.get("tables") instanceof List<?> l && !l.isEmpty()) {
            run.lastTable = String.valueOf(l.get(0));
        }
        r.remove("engine");
        r.remove("attempt");
        if (Boolean.TRUE.equals(r.get("ok"))) {
            run.passed.add(String.valueOf(r.get("sutra_hash")));
        } else if (run.checks >= settings.checks()) {
            run.stopped = true;
            Map<String, Object> s = stopResult(run, run.checks + " checks failed");
            List<Object> problems = new ArrayList<>((List<?>) s.get("problems"));
            problems.addAll((List<?>) r.get("problems"));
            r.put("problems", problems);
            r.put("stop", true);
        }
        return r;
    }

    private static Map<String, Object> stopResult(Run run, String why) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("code", "RGK-140");
        p.put("severity", "error");
        p.put("message", why + "; stop: end with FALLBACK: <table>");
        p.put("path", "");
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("ok", false);
        r.put("stop", true);
        r.put("problems", List.of(p));
        return r;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> publish(Principal who, Run run, Map<String, Object> a, String question) {
        String text = str(a.get("sutra"));
        if (!run.passed.contains(com.ash.drishtiplatform.tools.codec.Hashes.sha256Hex(text))) {
            return error("RGK-171", "the text differs from the one that passed a check: publish the checked text unchanged, or check this one first");
        }
        Map<String, Object> r = check.verify(who, text);                      // again, as the caller, now (rights are read at each call)
        if (!Boolean.TRUE.equals(r.get("ok"))) {
            Map<String, Object> out = new LinkedHashMap<>(error("RGK-171", "the Sutra no longer passes the server's check"));
            out.put("problems", r.get("problems"));
            return out;
        }
        try {
            run.board = store(who, text, r, question);
        } catch (GenUiException e) {
            if (e.status() == 429 || e.status() == 500) {                     // the person's own board cap or a failed audit: said to the person, ends the loop, not worked around by the model
                run.refusal = e.getMessage();
            }
            throw e;
        }
        run.say = str(a.get("say"));
        return Map.of("board", run.board.id(), "version", run.board.version());
    }

    private GenUiBoards.Board store(Principal who, String sutra, Map<String, Object> verdict, String question) {
        @SuppressWarnings("unchecked")
        Map<String, Object> plan = (Map<String, Object>) verdict.get("plan");
        GenUiBoards.Draft d = new GenUiBoards.Draft(GenUiBoardController.name(sutra), sutra, String.valueOf(verdict.get("sutra_hash")), cut(flat(question), 400),
                strings(plan.get("tables")), strings(plan.get("fragments")), false);
        GenUiBoards.Board b = boards.create(who.user(), d);
        try {
            audit.publish(who, b);
        } catch (RuntimeException e) {
            boards.delete(who.user(), b.id());                                 // a board with no event is never kept
            throw GenUiException.notRecorded();
        }
        return b;
    }

    // ---- small things --------------------------------------------------------------------------------------------------------------

    private static Map<String, Object> error(String code, String message) {
        return Map.of("error", Map.of("code", code, "message", message));
    }

    private static List<String> strings(Object o) {
        return o instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    static String cut(String s, int max) {
        return s.length() > max ? s.substring(0, max) : s;
    }

    /** One line of plain words: control characters, angle brackets and backslashes out (a question is data, and a Sutra's text must pass the markup rule). */
    static String flat(String s) {
        return s == null ? "" : s.replaceAll("[\\p{Cntrl}<>\\\\]", " ").replaceAll("\\s+", " ").strip();
    }

    private static List<ToolDefinition> tools() {
        return List.of(
                ToolDefinition.of("describe_data", "The tables you may use: names, columns, types, which are masked or not additive, the contract in words. Never a row.",
                        "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{\"query\":{\"type\":\"string\",\"maxLength\":400},\"domain\":{\"type\":\"string\"}}}"),
                ToolDefinition.of("search_fragments", "Fragments matching the words and the shape of your tables, each with a ready use block.",
                        "{\"type\":\"object\",\"additionalProperties\":false,\"properties\":{\"query\":{\"type\":\"string\",\"maxLength\":400},\"tables\":{\"type\":\"object\"},"
                                + "\"category\":{\"type\":\"string\"},\"limit\":{\"type\":\"integer\",\"minimum\":1,\"maximum\":5}}}"),
                ToolDefinition.of("get_fragment", "One fragment's whole interface.",
                        "{\"type\":\"object\",\"additionalProperties\":false,\"required\":[\"id\"],\"properties\":{\"id\":{\"type\":\"string\"},\"tables\":{\"type\":\"object\"}}}"),
                ToolDefinition.of("check_sutra", "Check a Sutra as the user: problems at exact positions with the valid names, or ok.",
                        "{\"type\":\"object\",\"additionalProperties\":false,\"required\":[\"sutra\"],\"properties\":{\"sutra\":{\"type\":\"string\"}}}"),
                ToolDefinition.of("publish_ui", "Publish the checked Sutra as the user's board, exactly the text that passed.",
                        "{\"type\":\"object\",\"additionalProperties\":false,\"required\":[\"sutra\"],\"properties\":{\"sutra\":{\"type\":\"string\"},\"check_token\":{\"type\":\"string\"},"
                                + "\"title\":{\"type\":\"string\"},\"note\":{\"type\":\"string\"},\"say\":{\"type\":\"string\"}}}"));
    }
}
