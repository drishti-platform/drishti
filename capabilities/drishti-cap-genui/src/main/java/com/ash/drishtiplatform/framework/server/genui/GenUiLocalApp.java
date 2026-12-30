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
import com.ash.drishtiplatform.ai.api.llm.ChatCompletion;
import com.ash.drishtiplatform.ai.api.llm.ChatCompletionRequest;
import com.ash.drishtiplatform.ai.api.llm.LLMFactory;
import com.ash.drishtiplatform.ai.api.llm.LLMModel;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.rachana.AnswerSchema;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * A local-model application (S16-10; design 6 "local versus hosted"; memory local-sutra-model): a small model on an external model server writes an L1
 * application ONE PAGE AT A TIME over a plan the server makes ({@link GenUiLocalAppPlan}: a recipe, the caller's tables the request names, the caller's actions
 * by name). Each page is the direct profile of Ask applied to one page: the server retrieves the fragments for the page's purpose, the model writes one answer
 * held to the page's own answer schema (Rachana {@link AnswerSchema}, the one builder: the offered fragment ids, the plan's columns, and the page's actions as the
 * only choices of a fragment's {@code action} parameter), the check judges it, a refused answer goes back with its problems at most {@code repairs} times (2),
 * then the page is the plain table of the plan's first table. The server writes the application document; the model never does, and never writes a row.
 *
 * <p>OFF unless the ship rule passes ({@link GenUiShipRule}: the numbers of a held-out run for this very model) AND {@code drishti.genui.local-app.enabled} is true
 * AND the Rachana level holds applications (1.10). Experimental numbers make every draft say so. The draft is answered, not stored: keeping, proposing and
 * promoting it are the application store's (S15-7). L1 only: no {@code elements} profile, no code panel (design: L2 by numbers, never L3, on a small model).
 * Nothing outlives a call but the set of users with a request in flight.
 */
public final class GenUiLocalApp {

    /** What the model wrote and what it cost: the text of the answer, the model that answered, tokens and cost (0 when not known). */
    public record Reply(String text, String model, int promptTokens, int completionTokens, double cost) {}

    /** The model, held to a JSON schema per answer. */
    @FunctionalInterface
    public interface Writer {
        Reply write(List<ChatMessage> messages, String schema, Integer seed);
    }

    /** The fragments the catalogue's search finds for a query over the offered table shapes, each as {@code get} answers it, as {@code who} sees the catalogue. */
    @FunctionalInterface
    public interface Fragments {
        List<Map<String, Object>> find(Principal who, String query, Map<String, GenUiFit.Table> shapes, int limit);
    }

    /** The check of one page Sutra as {@code who}, given the application document it belongs to: the check's answer ({@code ok}, {@code problems}). */
    @FunctionalInterface
    public interface Check {
        Map<String, Object> verify(Principal who, String app, String page);
    }

    /** The action contracts {@code who} may use, by name (none until the action contracts are wired: then no page that needs an action is planned). */
    @FunctionalInterface
    public interface Actions {
        List<String> of(Principal who);
    }

    /**
     * The server's compile of the whole draft as {@code who} (review S15 R1 7.7: Rachana's {@code checkApp} over the application document and
     * every page, with the installed modules' action contracts; {@link GenUiAppCompiler}): the problems in words, empty when it compiles.
     */
    @FunctionalInterface
    public interface Compile {
        List<String> problems(Principal who, Map<String, String> files);
    }

    /** Opens the model for {@code who} (feature genui of the AI policy); throws {@link LlmException} when none resolves. */
    @FunctionalInterface
    public interface Opener {
        Writer open(Principal who);
    }

    /**
     * The settings ({@code drishti.genui.local-app.*}): the master switch (false), the model ({@code ""}: the AI layer's default), repairs per page (0..2), pages
     * per application (1..12), model answers per application (1..24), fragments offered per page, k-shot examples, the seed (-1: none), tables per plan,
     * the seconds one request may take in all (10..1800; past it no further model call is made and the pages left are plain tables) and the requests a
     * node makes at once (1..16; the next is refused in words).
     */
    public record Settings(boolean enabled, String model, int repairs, int pages, int rounds, int fragments, int shots, int seed, int tables, int deadlineSeconds,
            int concurrent) {
        public static final int DEADLINE_SECONDS = 300;
        public static final int CONCURRENT = 2;

        public Settings(boolean enabled, String model, int repairs, int pages, int rounds, int fragments, int shots, int seed, int tables) {
            this(enabled, model, repairs, pages, rounds, fragments, shots, seed, tables, DEADLINE_SECONDS, CONCURRENT);
        }

        public Settings {
            deadlineSeconds = Math.max(10, Math.min(1800, deadlineSeconds));
            concurrent = Math.max(1, Math.min(16, concurrent));
            model = model == null ? "" : model.strip();
            repairs = Math.max(0, Math.min(2, repairs));
            pages = Math.max(1, Math.min(GenUiLocalAppPlan.PAGES_MAX, pages));
            rounds = Math.max(1, Math.min(24, rounds));
            fragments = Math.max(1, Math.min(GenUiCatalogue.MAX_LIMIT, fragments));
            shots = Math.max(0, shots);
            tables = Math.max(1, Math.min(GenUiAskDirect.TABLES_MAX, tables));
        }

        public static Settings defaults() {
            return new Settings(false, "", 2, 12, 24, 5, 2, -1, 3);
        }
    }

    /** One page of a draft: its id, Sutra name and text, {@code written} (the model's, passed the check) or {@code fallback} (the plain table), tries, seconds and the offered fragment ids. */
    public record PageDraft(String id, String sutra, String text, String outcome, int tries, double seconds, List<String> fragments) {
        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("sutra", sutra);
            m.put("outcome", outcome);
            m.put("tries", tries);
            m.put("seconds", Math.round(seconds * 1000) / 1000.0);
            m.put("fragments", fragments);
            m.put("text", text);
            return m;
        }
    }

    /**
     * What a request came to.
     *
     * @param outcome {@code built} (an application document and at least one page, and the whole draft compiles on this server), {@code not-compiled} (the
     *                draft was written but the server's compile refuses it: the message names the problems), {@code declined}, {@code ask}, {@code refused} (the
     *                policy or the model said no, or the node is busy) or {@code switched-off}
     */
    public record Draft(String outcome, String message, boolean experimental, GenUiLocalAppPlan.Plan plan, String app, List<PageDraft> pages, int rounds, String model,
            String card) {
        public Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("outcome", outcome);
            m.put("message", message);
            m.put("experimental", experimental);
            if (plan != null) {
                m.put("plan", plan.json());
            }
            if (app != null) {
                m.put("app", app);
            }
            m.put("pages", pages.stream().map(PageDraft::json).toList());
            m.put("rounds", rounds);
            m.put("model", model);
            m.put("card", card);
            return m;
        }
    }

    static final String NOT_THERE = GenUiAsk.NOT_THERE;
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, Object> FLOOR_FRAGMENT = Map.of("id", "core/data-table@1", "libraries_line", "core@1");

    private final Settings settings;
    private final GenUiLocalAppPlan.Recipes recipes;
    private final GenUiAskDirect.Card card;
    private final GenUiShipRule.Verdict verdict;
    private final String level;
    private final GenUiData data;
    private final Fragments fragments;
    private final Check check;
    private final Actions actions;
    private final GenUiAudit audit;
    private final Opener opener;
    private final LongSupplier nanos;
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.atomic.AtomicInteger running = new java.util.concurrent.atomic.AtomicInteger();
    private final Compile compile;

    public GenUiLocalApp(Settings settings, GenUiLocalAppPlan.Recipes recipes, GenUiAskDirect.Card card, GenUiShipRule.Verdict verdict, String level, GenUiData data,
            Fragments fragments, Check check, Actions actions, GenUiAudit audit, Opener opener, LongSupplier nanos) {
        this(settings, recipes, card, verdict, level, data, fragments, check, actions, audit, opener, nanos, null);
    }

    /** @param compile the whole draft's compile ({@link Compile}); null only where no compiler is wired (tests of the page loop) */
    public GenUiLocalApp(Settings settings, GenUiLocalAppPlan.Recipes recipes, GenUiAskDirect.Card card, GenUiShipRule.Verdict verdict, String level, GenUiData data,
            Fragments fragments, Check check, Actions actions, GenUiAudit audit, Opener opener, LongSupplier nanos, Compile compile) {
        this.compile = compile;
        this.settings = settings;
        this.recipes = recipes;
        this.card = card;
        this.verdict = verdict;
        this.level = level;
        this.data = data;
        this.fragments = fragments;
        this.check = check;
        this.actions = actions == null ? who -> List.of() : actions;
        this.audit = audit;
        this.opener = opener;
        this.nanos = nanos == null ? System::nanoTime : nanos;
    }

    /** Why this server makes no local-model application, or null when it does: the switch, the level, the recipes, the card and the ship rule, in that order. Server-wide facts only. */
    public String off() {
        if (!settings.enabled()) {
            return "the local-model application is off (drishti.genui.local-app.enabled)";
        }
        if (!GenUiLocalAppPlan.holdsApplications(level)) {
            return "the Rachana level " + level + " holds no applications (1.10 or later)";
        }
        if (!recipes.usable()) {
            return recipes.problem() == null ? "no recipe" : recipes.problem();
        }
        if (!card.usable()) {
            return card.problem();
        }
        if (!verdict.offered()) {
            return "the ship rule: " + verdict.reason();
        }
        return null;
    }

    /** The server-wide state for the admin and the console: offered or not, why, the ship rule's verdict and numbers, the recipes. */
    public Map<String, Object> state() {
        Map<String, Object> m = new LinkedHashMap<>();
        String off = off();
        m.put("available", off == null);
        if (off != null) {
            m.put("reason", off);
        }
        m.put("ship_rule", Map.of("state", verdict.state(), "reason", verdict.reason(), "numbers", verdict.numbers()));
        m.put("experimental", off == null && verdict.experimental());
        m.put("recipes", recipes.list().stream().map(GenUiLocalAppPlan.Recipe::json).toList());
        return m;
    }

    /** One run's own state: nothing outlives the call. */
    private static final class Run {
        int rounds;
        int promptTokens;
        int completionTokens;
        double cost;
        String model = "";
        long deadline = Long.MAX_VALUE;
        boolean late;
    }

    /** Makes a draft application for {@code who} from {@code request}, with the recipe {@code recipe} ({@code null} or blank: chosen by the request's words). One request per user at a time on a node. */
    public Draft build(Principal who, String request, String recipe) {
        String key = who.user().trim().toLowerCase(Locale.ROOT);
        if (!inFlight.add(key)) {
            return done(who, new Run(), null, "refused", "one request at a time: your previous request is still being made; wait for it, then ask again.", null, List.of());
        }
        try {
            if (running.incrementAndGet() > settings.concurrent()) {
                return done(who, new Run(), null, "refused", "this server is making as many local-model applications as it allows at once"
                        + " (drishti.genui.local-app.concurrent); ask again shortly.", null, List.of());
            }
            return run(who, request, recipe);
        } finally {
            running.decrementAndGet();
            inFlight.remove(key);
        }
    }

    private Draft run(Principal who, String request, String wanted) {
        Run run = new Run();
        run.deadline = nanos.getAsLong() + settings.deadlineSeconds() * 1_000_000_000L;
        String off = off();
        if (off != null) {
            return done(who, run, null, "switched-off", "Local-model applications are switched off on this server: " + off + ".", null, List.of());
        }
        GenUiLocalAppPlan.Recipe recipe = GenUiLocalAppPlan.choose(recipes, request, wanted);
        if (recipe == null) {
            return done(who, run, null, "refused", "no recipe called '" + wanted.strip() + "'; the recipes are " + recipes.list().stream().map(GenUiLocalAppPlan.Recipe::id).toList() + ".", null,
                    List.of());
        }
        GenUiLocalAppPlan.Plan plan = GenUiLocalAppPlan.plan(request, recipe, data.tables(who), actions.of(who), settings.tables(), settings.pages());
        if (plan == null) {
            return done(who, run, null, "declined", NOT_THERE, null, List.of());
        }
        Writer writer;
        try {
            writer = opener.open(who);
        } catch (LlmException e) {
            return done(who, run, plan, "switched-off", "Local-model applications are switched off on this server: " + e.getMessage() + ".", null, List.of());
        }
        String planned = GenUiLocalAppPlan.appDocument(plan, level, allPages(plan));
        List<PageDraft> pages = new ArrayList<>();
        Map<String, Set<String>> made = new LinkedHashMap<>();
        for (GenUiLocalAppPlan.Page page : plan.pages()) {
            long start = nanos.getAsLong();
            PageResult r;
            try {
                r = page(who, run, writer, plan, page, planned);
            } catch (LlmException e) {
                return done(who, run, plan, "refused", e.getMessage(), null, pages);
            }
            if (r.ending != null && made.isEmpty()) {
                return done(who, run, plan, r.ending, r.words, null, List.of());   // the first page cannot be made: the request ends in words
            }
            PageDraft d = r.text != null ? new PageDraft(page.id(), plan.sutra(page), r.text, "written", r.tries, seconds(start), r.found)
                    : floor(who, plan, page, planned, r.tries, start, r.found);
            if (d != null) {
                pages.add(d);
                made.put(page.id(), r.text != null ? r.libraries : Set.of("core@1"));
            }
        }
        if (pages.isEmpty()) {
            return done(who, run, plan, "declined", NOT_THERE, null, List.of());
        }
        String app = GenUiLocalAppPlan.appDocument(plan, level, made);
        if (compile != null) {
            Map<String, String> files = new LinkedHashMap<>();
            files.put(plan.app() + ".app.yaml", app);
            for (PageDraft d : pages) {
                files.put("pages/" + d.sutra() + ".sutra.yaml", d.text());
            }
            List<String> problems = compile.problems(who, files);
            if (!problems.isEmpty()) {                                    // never "built" for a draft the server's compile refuses
                return done(who, run, plan, "not-compiled", "The draft does not compile as an application on this server: "
                        + String.join("; ", problems.subList(0, Math.min(3, problems.size()))) + (problems.size() > 3 ? " (and " + (problems.size() - 3) + " more)" : "")
                        + ".", null, pages);
            }
        }
        long fallbacks = pages.stream().filter(p -> "fallback".equals(p.outcome())).count();
        String message = "Made " + pages.size() + (pages.size() == 1 ? " page" : " pages") + (fallbacks == 0 ? "" : ", " + fallbacks + " shown as a plain table")
                + (run.late ? " (the request reached its time, drishti.genui.local-app.deadline-seconds: the pages left are plain tables)" : "")
                + (verdict.experimental() ? ". Experimental: " + verdict.reason() : "") + ".";
        return done(who, run, plan, "built", message, app, pages);
    }

    private static Map<String, Set<String>> allPages(GenUiLocalAppPlan.Plan plan) {
        Map<String, Set<String>> all = new LinkedHashMap<>();
        plan.pages().forEach(p -> all.put(p.id(), Set.of()));
        return all;
    }

    private double seconds(long start) {
        return (nanos.getAsLong() - start) / 1e9;
    }

    /** One page's answer: its Sutra and libraries when the check passed, an ending ({@code declined} or {@code ask}) with words, or neither (the floor follows). */
    private static final class PageResult {
        String text;
        Set<String> libraries = Set.of();
        String ending;
        String words;
        int tries;
        List<String> found = List.of();
    }

    /** One page: the offer, one answer held to the page's schema per call, the check, at most {@code repairs} more answers. */
    private PageResult page(Principal who, Run run, Writer writer, GenUiLocalAppPlan.Plan plan, GenUiLocalAppPlan.Page page, String planned) {
        PageResult out = new PageResult();
        if (nanos.getAsLong() >= run.deadline) {
            run.late = true;
            return out;                                                   // past the request's time: no model call, the floor
        }
        Map<String, GenUiFit.Table> shapes = new LinkedHashMap<>();
        Map<String, Object> schemaTables = new LinkedHashMap<>();
        for (GenUiData.Table t : plan.tables()) {
            shapes.put(t.name(), new GenUiFit.Table(t.columns().stream().map(c -> new GenUiFit.Col(c.name(), c.type())).toList(), false));
            schemaTables.put(t.name(), Map.of("columns", t.columns().stream().map(GenUiData.Col::name).toList()));
        }
        String query = GenUiAsk.cut(GenUiAsk.flat(plan.request() + " " + page.search()), GenUiCatalogue.MAX_QUERY);
        List<Map<String, Object>> found = fragments.find(who, query, shapes, settings.fragments());
        out.found = found.stream().map(f -> String.valueOf(f.get("id"))).toList();
        if (found.isEmpty()) {
            return out;                                                   // nothing to write with: the floor
        }
        String schema = schema(found, schemaTables, page.actions());
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(card.text() + "\n\n" + brief(plan, page) + "\n\nOffered fragments:\n" + GenUiAskDirect.menu(found)));
        messages.addAll(GenUiAskDirect.shots(found, settings.shots()));
        messages.add(ChatMessage.user(plan.request() + "\nWrite the page '" + page.title() + "': " + page.purpose() + "\n" + GenUiAskDirect.tablesText(plan.tables())));
        Integer seed = settings.seed() < 0 ? null : settings.seed();
        while (out.tries < 1 + settings.repairs() && run.rounds < settings.rounds()) {
            if (nanos.getAsLong() >= run.deadline) {
                run.late = true;
                break;
            }
            run.rounds++;
            out.tries++;
            Reply reply = writer.write(messages, schema, seed);
            spent(run, reply);
            String text = reply.text() == null ? "" : reply.text();
            Map<String, Object> said = GenUiAskDirect.read(text);
            if (said != null && !"".equals(said.get("ending"))) {
                String words = String.valueOf(said.get("words"));
                out.ending = String.valueOf(said.get("ending"));
                out.words = words.isBlank() ? NOT_THERE : GenUiAsk.cut(words, 600);
                return out;
            }
            @SuppressWarnings("unchecked")
            List<Object> panels = said == null ? null : (List<Object>) said.get("panels");
            String sutra = panels == null ? null : GenUiAskDirect.compose(level, plan.sutra(page), plan.app(), summary(page), "A page of the application '" + plan.title().replace("\"", "'")
                    + "': " + GenUiAsk.cut(page.purpose().replace("\"", "'"), 200), plan.tables(), found, panels);
            String back;
            if (sutra == null) {
                back = "The answer is not the schema's object: one JSON object {\"reasoning\": \"...\", \"panels\": [{\"use\": ..., \"with\": {...}}]}.\nSend the corrected answer.";
            } else {
                Map<String, Object> r = check.verify(who, planned, sutra);
                audit.check(who, "genui.local-app.check", null, r);
                if (Boolean.TRUE.equals(r.get("ok"))) {
                    out.text = sutra;
                    out.libraries = GenUiAskDirect.libraries(found, panels);
                    return out;
                }
                back = GenUiAskDirect.refusal(r);
            }
            messages.add(ChatMessage.assistant(text, null));
            messages.add(ChatMessage.user(back));
        }
        return out;
    }

    /** The page's own answer schema: Rachana's one builder over the page's offer, a fragment's {@code action} parameter held to the page's actions. */
    static String schema(List<Map<String, Object>> found, Map<String, Object> tables, List<String> actions) {
        List<Map<String, Object>> offered = new ArrayList<>();
        for (Map<String, Object> f : found) {
            Map<String, Object> o = GenUiAskDirect.offered(f);
            if (!actions.isEmpty() && o.get("params") instanceof Map<?, ?> ps && ps.get("action") instanceof Map<?, ?> a && a.get("options") == null) {
                @SuppressWarnings("unchecked")
                Map<String, Object> params = new LinkedHashMap<>((Map<String, Object>) ps);
                Map<String, Object> action = new LinkedHashMap<>();
                a.forEach((k, v) -> action.put(String.valueOf(k), v));
                action.put("options", List.copyOf(actions));
                params.put("action", action);
                o.put("params", params);
            }
            offered.add(o);
        }
        Map<String, Object> offer = new LinkedHashMap<>();
        offer.put("fragments", offered);
        offer.put("tables", tables);
        offer.put("formats", List.of());
        try {
            return JSON.writeValueAsString(AnswerSchema.build(offer));
        } catch (IOException e) {
            throw new IllegalStateException("the answer schema could not be written", e);
        }
    }

    /** What the model is told about the application and this page: the plan in words (names only) and the actions this page may name. */
    static String brief(GenUiLocalAppPlan.Plan plan, GenUiLocalAppPlan.Page page) {
        StringBuilder b = new StringBuilder("## This answer is one page of an application\n\n");
        b.append("The server planned an application \"").append(plan.title()).append("\" with the pages: ");
        List<String> list = new ArrayList<>();
        for (GenUiLocalAppPlan.Page p : plan.pages()) {
            list.add(p.id() + " (" + p.title() + ")");
        }
        b.append(String.join(", ", list)).append(".\n");
        b.append("Write only the page ").append(page.id()).append(" (").append(page.title()).append("): ").append(page.purpose()).append('\n');
        b.append("The server writes the application, its navigation and the other pages. Keep this page to what its purpose says.\n");
        if (page.actions().isEmpty()) {
            b.append("This page names no action.");
        } else {
            b.append("Actions this page may name, exactly as written: ").append(String.join(", ", page.actions())).append(". Never another.");
        }
        return b.toString();
    }

    private static String summary(GenUiLocalAppPlan.Page page) {
        return GenUiAsk.cut(page.title().replace("\"", "'") + ": " + page.purpose().replace("\"", "'"), 118);
    }

    /** The plain table of the plan's first table as this page (every unmasked column; the shape of Ask's floor), or null when it cannot be made or does not pass the check. */
    private PageDraft floor(Principal who, GenUiLocalAppPlan.Plan plan, GenUiLocalAppPlan.Page page, String planned, int tries, long start, List<String> found) {
        GenUiData.Table t = plan.tables().get(0);
        List<Object> columns = new ArrayList<>();
        for (GenUiData.Col c : t.columns()) {
            if (!c.masked() && c.name().matches("[A-Za-z_][A-Za-z0-9_]*") && columns.size() < 40) {
                Map<String, Object> col = new LinkedHashMap<>();
                col.put("label", c.name());
                col.put("bind", "@." + c.name());
                columns.add(col);
            }
        }
        if (columns.isEmpty() || !t.name().matches("[A-Za-z_][A-Za-z0-9_]*")) {
            return null;
        }
        Map<String, Object> with = new LinkedHashMap<>();
        with.put("title", GenUiAsk.cut(GenUiAsk.flat(t.title()).replace("\"", "'"), 80));
        with.put("rows", "$." + t.name());
        with.put("columns", columns);
        Map<String, Object> panel = new LinkedHashMap<>();
        panel.put("use", FLOOR_FRAGMENT.get("id"));
        panel.put("with", with);
        String sutra = GenUiAskDirect.compose(level, plan.sutra(page), plan.app(), summary(page), "A page of the application '" + plan.title().replace("\"", "'")
                + "', shown as a plain table: every column as supplied", List.of(t), List.of(FLOOR_FRAGMENT), List.of(panel));
        if (sutra == null || !Boolean.TRUE.equals(check.verify(who, planned, sutra).get("ok"))) {
            return null;
        }
        return new PageDraft(page.id(), plan.sutra(page), sutra, "fallback", tries, seconds(start), found);
    }

    private static void spent(Run run, Reply r) {
        run.promptTokens += r.promptTokens();
        run.completionTokens += r.completionTokens();
        run.cost += r.cost();
        if (r.model() != null && !r.model().isBlank()) {
            run.model = r.model();
        }
    }

    private Draft done(Principal who, Run run, GenUiLocalAppPlan.Plan plan, String outcome, String message, String app, List<PageDraft> pages) {
        Draft d = new Draft(outcome, message, verdict.experimental(), plan, app, List.copyOf(pages), run.rounds, run.model, card.hash());
        long written = pages.stream().filter(p -> "written".equals(p.outcome())).count();
        audit.localApp(who, outcome, "card=" + card.hash() + " model=" + run.model + " ship=" + verdict.state() + (plan == null ? "" : " recipe=" + plan.recipe() + " app=" + plan.app()
                + " tables=" + String.join(",", plan.tables().stream().map(GenUiData.Table::name).toList())) + " pages=" + written + "/" + (pages.size() - written)
                + " rounds=" + run.rounds + " tokens=" + run.promptTokens + "/" + run.completionTokens + " cost=" + String.format(Locale.ROOT, "%.4f", run.cost));
        return d;
    }

    // ---- production wiring ----------------------------------------------------------------------------------------------------------

    /** The opener over the AI layer: the configured model with feature {@code genui} as {@code who}, each answer held to the page schema ({@code response_format: json_schema}). */
    static Opener opener(LLMFactory factory, String model) {
        return who -> writer(factory.model(model, "chat", new CallContext(who.user(), Set.copyOf(who.roles()), "genui")));
    }

    static Writer writer(LLMModel model) {
        return (messages, schema, seed) -> {
            ChatCompletion c = model.chatCompletionsCreate(new ChatCompletionRequest("", messages, null, null, null,
                    new com.ash.drishtiplatform.ai.api.llm.Canonical.ResponseFormat("json_schema", schema), null, null, null, null, null, seed, null, null, null, null, null,
                    null, null));
            return new Reply(c.text(), c.drishti() == null || c.drishti().qualifiedModel() == null ? "" : c.drishti().qualifiedModel(),
                    c.usage() == null ? 0 : c.usage().promptTokens(), c.usage() == null ? 0 : c.usage().completionTokens(), c.drishti() == null ? 0 : c.drishti().costUsd());
        };
    }

    /** The fragments over the catalogue as {@code who} sees it: the search's hits, each as {@code get} answers it (as Ask's direct profile reads them). */
    static Fragments fragments(GenUiCatalogue catalogue, GenUiVisibility visibility) {
        return (who, query, shapes, limit) -> {
            List<Map<String, Object>> found = new ArrayList<>();
            Set<String> seen = new LinkedHashSet<>();
            for (Map<String, Object> hit : catalogue.search(new GenUiCatalogue.Query(query, shapes, "", "", limit), visibility.of(who)).results()) {
                catalogue.get(String.valueOf(hit.get("library")), String.valueOf(hit.get("name")), ((Number) hit.get("major")).intValue(), shapes, visibility.ofCall(who))
                        .filter(f -> seen.add(String.valueOf(f.get("id")))).ifPresent(found::add);
            }
            return found;
        };
    }
}
