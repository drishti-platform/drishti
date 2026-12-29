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

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * The server-made plan of a local-model application (S16-10, design 6 "local versus hosted"): a small model writes L1 only, one page at a time, over a plan the
 * SERVER makes from a recipe. The plan names pages (id, title, purpose in words, words for the fragment search), the caller's tables the request names and the
 * caller's actions each page may use, by name only: never a row, never a column the caller cannot see. Deterministic: the same request, tables and actions give
 * the same plan. The application document ({@code <name>.app.yaml}, Rachana level 1.10) is written here too, by the server, never by the model.
 */
final class GenUiLocalAppPlan {

    /** The most pages one application holds (design D10 extended: 12 pages). */
    static final int PAGES_MAX = 12;
    private static final Pattern RECIPE_ID = Pattern.compile("[a-z][a-z0-9-]{1,23}");
    private static final Pattern PAGE_ID = Pattern.compile("[a-z][a-z0-9-]{0,23}");
    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final String BUILT_IN = "/genui/local-app-recipes.yaml";

    private GenUiLocalAppPlan() {}

    /** One page of a recipe. */
    record PageRecipe(String id, String title, String purpose, String search, List<String> actions, boolean needsAction) {}

    /** One recipe: a page map the server chooses by the words of a request. */
    record Recipe(String id, String title, String doc, List<String> useWhen, List<PageRecipe> pages) {
        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("title", title);
            m.put("doc", doc);
            m.put("pages", pages.stream().map(PageRecipe::id).toList());
            return m;
        }
    }

    /** The recipes in force, or the reason they could not be read (then the local-model application is switched off). */
    record Recipes(List<Recipe> list, String problem) {
        boolean usable() {
            return problem == null && !list.isEmpty();
        }

        Recipe byId(String id) {
            return list.stream().filter(r -> r.id().equals(id)).findFirst().orElse(null);
        }

        /** The built-in recipes, or a site's file ({@code drishti.genui.local-app.recipes}) when {@code path} is not blank. */
        static Recipes load(String path) {
            try {
                if (path == null || path.isBlank()) {
                    try (InputStream in = GenUiLocalAppPlan.class.getResourceAsStream(BUILT_IN)) {
                        if (in == null) {
                            return new Recipes(List.of(), "the built-in recipes " + BUILT_IN + " are missing");
                        }
                        return parse(YAML.readValue(in, Object.class));
                    }
                }
                return parse(YAML.readValue(Files.readString(Path.of(path.strip())), Object.class));
            } catch (IOException | RuntimeException e) {
                return new Recipes(List.of(), "the recipes could not be read from " + (path == null || path.isBlank() ? BUILT_IN : path.strip()) + ": " + e.getMessage());
            }
        }

        /** The recipes of one parsed file, held to the file's rules; the first rule broken is the problem. */
        static Recipes parse(Object file) {
            List<Recipe> out = new ArrayList<>();
            if (!(file instanceof Map<?, ?> f) || !(f.get("recipes") instanceof List<?> rs) || rs.isEmpty()) {
                return new Recipes(List.of(), "a recipes file is a mapping with a non-empty list 'recipes'");
            }
            Set<String> ids = new LinkedHashSet<>();
            for (Object o : rs) {
                if (!(o instanceof Map<?, ?> r)) {
                    return new Recipes(List.of(), "a recipe is a mapping");
                }
                String id = str(r.get("id"));
                if (!RECIPE_ID.matcher(id).matches() || !ids.add(id)) {
                    return new Recipes(List.of(), "a recipe id matches [a-z][a-z0-9-]{1,23} and is written once: '" + id + "'");
                }
                if (!(r.get("pages") instanceof List<?> ps) || ps.isEmpty() || ps.size() > PAGES_MAX) {
                    return new Recipes(List.of(), "the recipe '" + id + "' has 1 to " + PAGES_MAX + " pages");
                }
                List<PageRecipe> pages = new ArrayList<>();
                Set<String> pageIds = new LinkedHashSet<>();
                for (Object po : ps) {
                    if (!(po instanceof Map<?, ?> p)) {
                        return new Recipes(List.of(), "a page of the recipe '" + id + "' is a mapping");
                    }
                    String pid = str(p.get("id"));
                    if (!PAGE_ID.matcher(pid).matches() || !pageIds.add(pid)) {
                        return new Recipes(List.of(), "a page id of the recipe '" + id + "' matches [a-z][a-z0-9-]{0,23} and is written once: '" + pid + "'");
                    }
                    String purpose = str(p.get("purpose")).strip();
                    if (purpose.isEmpty()) {
                        return new Recipes(List.of(), "the page '" + pid + "' of the recipe '" + id + "' has no purpose");
                    }
                    pages.add(new PageRecipe(pid, str(p.get("title")).isBlank() ? pid : str(p.get("title")).strip(), purpose, str(p.get("search")).strip(),
                            words(p.get("actions")), Boolean.TRUE.equals(p.get("needs-action"))));
                }
                out.add(new Recipe(id, str(r.get("title")).isBlank() ? id : str(r.get("title")).strip(), str(r.get("doc")).strip(), words(r.get("use-when")), List.copyOf(pages)));
            }
            return new Recipes(List.copyOf(out), null);
        }
    }

    /**
     * One page of the plan: its id, title, purpose and search words (the recipe's), the tables it is offered (the plan's) and the caller's actions it may name.
     */
    record Page(String id, String title, String purpose, String search, List<String> actions) {
        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", id);
            m.put("title", title);
            m.put("purpose", purpose);
            m.put("actions", actions);
            return m;
        }
    }

    /** The plan: the application's name and title, the recipe, the caller's tables it reads, its pages and the actions they use, by name only. */
    record Plan(String app, String title, String request, String recipe, List<GenUiData.Table> tables, List<Page> pages, List<String> actions) {
        Map<String, Object> json() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("app", app);
            m.put("title", title);
            m.put("recipe", recipe);
            m.put("tables", tables.stream().map(GenUiData.Table::name).toList());
            m.put("pages", pages.stream().map(Page::json).toList());
            m.put("actions", actions);
            return m;
        }

        /** The Sutra name of one page: {@code <app>-<page>}. */
        String sutra(Page p) {
            return app + "-" + p.id();
        }
    }

    /** The recipe a request's words pick: {@code wanted} when it names one, else the best score of its use-when words (ties: the first written; none: the first). */
    static Recipe choose(Recipes recipes, String request, String wanted) {
        if (wanted != null && !wanted.isBlank()) {
            return recipes.byId(wanted.strip());
        }
        Set<String> words = stems(request);
        Recipe best = recipes.list().get(0);
        int bestScore = 0;
        for (Recipe r : recipes.list()) {
            int score = (int) r.useWhen().stream().map(GenUiCatalogue::stem).filter(words::contains).count();
            if (score > bestScore) {
                best = r;
                bestScore = score;
            }
        }
        return best;
    }

    /**
     * The plan of {@code request} over the caller's {@code tables} (as the caller sees them) and the caller's {@code actions} (the action contracts the caller may
     * use), with the recipe chosen by {@link #choose}. The tables the request names most ({@link GenUiAskDirect#offered}), at most {@code tablesMax}; a page that needs
     * an action and is offered none is left out; at most {@code pagesMax} pages. Null when there is no table (the request cannot be matched).
     */
    static Plan plan(String request, Recipe recipe, List<GenUiData.Table> tables, List<String> actions, int tablesMax, int pagesMax) {
        List<GenUiData.Table> offered = GenUiAskDirect.offered(tables, request, Math.max(1, tablesMax));
        if (offered.isEmpty()) {
            return null;
        }
        List<Page> pages = new ArrayList<>();
        Set<String> used = new LinkedHashSet<>();
        for (PageRecipe pr : recipe.pages()) {
            if (pages.size() >= Math.min(PAGES_MAX, Math.max(1, pagesMax))) {
                break;
            }
            List<String> mine = new ArrayList<>();
            for (String a : actions == null ? List.<String>of() : actions) {
                String name = a.toLowerCase(Locale.ROOT);
                if (pr.actions().stream().anyMatch(w -> name.contains(w.toLowerCase(Locale.ROOT)))) {
                    mine.add(a);
                }
            }
            if (pr.needsAction() && mine.isEmpty()) {
                continue;
            }
            used.addAll(mine);
            pages.add(new Page(pr.id(), pr.title(), pr.purpose(), pr.search(), List.copyOf(mine)));
        }
        if (pages.isEmpty()) {
            return null;
        }
        String app = recipe.id() + "-" + com.ash.drishtiplatform.tools.codec.Hashes.sha256Hex(GenUiAsk.flat(request) + "|" + recipe.id()).substring(0, 8);
        String title = GenUiAsk.cut(GenUiAsk.flat(request).replace("\"", "'"), 80);
        return new Plan(app, title, GenUiAsk.flat(request), recipe.id(), offered, List.copyOf(pages), List.copyOf(used));
    }

    /**
     * The application document of a plan, written by the server (Rachana level 1.10, 2.18.1): the level, name, title, doc, start page, the pages that were
     * made ({@code made}: page id → the libraries its Sutra uses) each as {@code <app>-<page>@1}, the actions the plan uses and the libraries of the pages. Never a
     * panel.
     */
    static String appDocument(Plan plan, String level, Map<String, Set<String>> made) {
        StringBuilder out = new StringBuilder();
        out.append("rachana: ").append(level).append('\n');
        out.append("app: ").append(plan.app()).append('\n');
        out.append("version: 1\n");
        out.append("title: \"").append(plan.title()).append("\"\n");
        out.append("doc: { summary: \"An application made for the request: ").append(GenUiAsk.cut(plan.request().replace("\"", "'"), 200)).append("\" }\n");
        String start = plan.pages().stream().map(Page::id).filter(made::containsKey).findFirst().orElse(plan.pages().get(0).id());
        out.append("start: ").append(start).append('\n');
        out.append("pages:\n");
        Set<String> libraries = new TreeSet<>();
        for (Page p : plan.pages()) {
            if (made.containsKey(p.id())) {
                out.append("  ").append(p.id()).append(": { sutra: ").append(plan.sutra(p)).append("@1, title: \"").append(p.title().replace("\"", "'")).append("\" }\n");
                libraries.addAll(made.get(p.id()));
            }
        }
        if (!plan.actions().isEmpty()) {
            out.append("actions: [").append(String.join(", ", plan.actions())).append("]\n");
        }
        if (!libraries.isEmpty()) {
            out.append("libraries: [").append(String.join(", ", libraries)).append("]\n");
        }
        return out.toString();
    }

    /** Whether a Rachana level ({@code 1.10}, read as written: ten) holds applications (1.10 or later). */
    static boolean holdsApplications(String level) {
        String[] parts = (level == null ? "" : level.strip()).split("\\.");
        try {
            int major = Integer.parseInt(parts[0]);
            int minor = parts.length > 1 ? Integer.parseInt(parts[1]) : 0;
            return major > 1 || (major == 1 && minor >= 10);
        } catch (NumberFormatException e) {
            return false;
        }
    }

    static Set<String> stems(String text) {
        Set<String> words = new TreeSet<>();
        for (String w : (text == null ? "" : text).toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
            if (w.length() > 1) {
                words.add(GenUiCatalogue.stem(w));
            }
        }
        return words;
    }

    private static List<String> words(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            for (Object x : l) {
                if (x != null && !String.valueOf(x).isBlank()) {
                    out.add(String.valueOf(x).strip());
                }
            }
        }
        return List.copyOf(out);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
