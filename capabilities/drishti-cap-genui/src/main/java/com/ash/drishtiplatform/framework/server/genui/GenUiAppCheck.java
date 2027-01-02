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

import com.ash.drishtiplatform.api.kernel.security.Principal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The server's check of an application folder as one person: the folder stands ({@link GenUiAppFolder#read}), every layer it uses is usable on
 * this server now ({@code drishti.genui.layers}, {@code RGK-214}, ruling R1-4: the refusal lives here and in the tools' language card), every
 * table it reads is offered to the person ({@code RGK-111}), every action it lists is offered to them ({@code RGK-203}), and the language is
 * right where this server has the Rachana compiler of the application's level ({@link Language}). A folder that passes gets its lock and its
 * version hash. The answer names problems, names and hashes only: never a row, never a compiled view.
 */
public final class GenUiAppCheck {

    /** The Rachana compiler's whole-application check ({@code checkApp}), where this server has the level. */
    /**
     * The ladder of a code panel ({@code RGK-212}, LEVEL-1.12 2.20.9): Rachana's {@code check_code} report's {@code ladder} for the panel's
     * stored bundle against its stored declaration, or null when the bundle interacts, is not stored here, does not pass the check, or no
     * checker is installed (what is not known is never refused). Read from the report, never decided a second time.
     */
    @FunctionalInterface
    public interface Ladder {
        String of(Map<String, String> files, String pageFile, String panel, String bundle);

        Ladder NONE = (files, pageFile, panel, bundle) -> null;
    }

    public interface Language {
        /** Whether the compiler of applications is present (false: the host's checks only, and the answer says so). */
        boolean available();

        /** The language problems of the folder for the person (each with its file). */
        List<GenUiAppFolder.Problem> check(Principal who, Map<String, String> files);

        /** No compiler of applications on this server yet: the host's checks only. */
        Language NONE = new Language() {
            @Override
            public boolean available() {
                return false;
            }

            @Override
            public List<GenUiAppFolder.Problem> check(Principal who, Map<String, String> files) {
                return List.of();
            }
        };
    }

    /**
     * The verdict: ok, the problems, the folder that was read (null when it cannot stand), and for an ok folder its lock and version hash.
     * {@code compiled} is true only when the compiler ran on this folder; {@code compiler} whether this server has one.
     */
    public record Result(boolean ok, List<GenUiAppFolder.Problem> problems, GenUiAppFolder.Folder folder, String lock, String hash, boolean compiled,
            boolean compiler) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ok", ok);
            m.put("problems", problems.stream().map(GenUiAppFolder.Problem::toMap).toList());
            m.put("compiled", compiled);
            if (!compiled && !compiler) {
                m.put("compiled_note", "the host's checks only: this server has no compiler of applications; a version that uses the elements or code layer"
                        + " is not proposed or approved here");
            } else if (!compiled) {
                m.put("compiled_note", "not compiled: the host's checks found the problems above first; fix them and check again");
            }
            if (folder != null) {
                m.put("capability", folder.capability().toMap());
            }
            if (hash != null) {
                m.put("version", hash);
                m.put("lock", lock);
            }
            return m;
        }
    }

    private final Function<Principal, Set<String>> tables;
    private final Function<Principal, Map<String, Map<String, String>>> actions;
    private final Supplier<Map<String, String>> hostKinds;
    private final GenUiLayers layers;
    private final Language language;
    private final GenUiAppFolder.Limits limits;
    private final GenUiElementsSource elements;
    private volatile Ladder ladder = Ladder.NONE;
    private volatile Supplier<Map<String, List<String>>> secrets = Map::of;
    private volatile java.util.function.Predicate<String> storable = com.ash.drishtiplatform.framework.identity.RoleDefinition::isPermission;
    private volatile java.util.function.BiPredicate<Principal, String> kindSeen = (who, kind) -> true;

    /**
     * @param tables    the names of the tables offered to a person
     * @param actions   the actions offered to a person, pinned ({@link GenUiActions#pins})
     * @param hostKinds the host kinds this server knows → the hash of each manifest
     */
    /** The test of a permission name a role can store (default: the role catalogue's own, {@code RoleDefinition.isPermission}). */
    public GenUiAppCheck storable(java.util.function.Predicate<String> s) {
        this.storable = s == null ? com.ash.drishtiplatform.framework.identity.RoleDefinition::isPermission : s;
        return this;
    }

    /**
     * Which host kinds a person's check knows (default: all): a kind of a module they may not use ({@link GenUiVisibility#usesHostKind}) is,
     * for their check, a kind this server does not have.
     */
    public GenUiAppCheck kindSeen(java.util.function.BiPredicate<Principal, String> seen) {
        this.kindSeen = seen == null ? (who, kind) -> true : seen;
        return this;
    }

    /** The secret inputs of each action that has any ({@link GenUiActions#secretInputs}), for RGK-230 ({@link GenUiSecretInputRule}). */
    public GenUiAppCheck secrets(Supplier<Map<String, List<String>>> s) {
        this.secrets = s == null ? Map::of : s;
        return this;
    }

    /** Installs the ladder of code panels (the server's configuration, once the bundle store and the checker are there); null: none. */
    public GenUiAppCheck ladder(Ladder l) {
        this.ladder = l == null ? Ladder.NONE : l;
        return this;
    }

    public GenUiAppCheck(Function<Principal, Set<String>> tables, Function<Principal, Map<String, Map<String, String>>> actions,
            Supplier<Map<String, String>> hostKinds, GenUiLayers layers, Language language, GenUiAppFolder.Limits limits) {
        this(tables, actions, hostKinds, layers, language, limits, null);
    }

    /** @param elements the Elements kinds this server offers (its one source), for RGK-211; null: not judged by the check */
    public GenUiAppCheck(Function<Principal, Set<String>> tables, Function<Principal, Map<String, Map<String, String>>> actions,
            Supplier<Map<String, String>> hostKinds, GenUiLayers layers, Language language, GenUiAppFolder.Limits limits, GenUiElementsSource elements) {
        this.elements = elements;
        this.tables = tables;
        this.actions = actions;
        this.hostKinds = hostKinds;
        this.layers = layers;
        this.language = language == null ? Language.NONE : language;
        this.limits = limits;
    }

    public GenUiLayers layers() {
        return layers;
    }

    public GenUiAppFolder.Limits limits() {
        return limits;
    }

    /** The whole check of a sent folder as {@code who}, with the lock written from {@code provenance}. */
    public Result check(Principal who, Map<String, String> sent, Map<String, String> provenance) {
        List<GenUiAppFolder.Problem> problems = new ArrayList<>();
        Map<String, String> kinds = new TreeMap<>(hostKinds.get());
        kinds.keySet().removeIf(k -> !kindSeen.test(who, k));
        GenUiAppFolder.Folder f = GenUiAppFolder.read(sent, limits, kinds.keySet(), problems);
        if (f == null) {
            return new Result(false, problems, null, null, null, false, language.available());
        }
        problems.addAll(layerProblems(f));
        problems.addAll(pageProblems(f, kinds.keySet()));
        Map<String, List<String>> secret = secrets.get();
        for (Map.Entry<String, Object> page : f.roots().entrySet()) {
            if (!page.getKey().startsWith("tests/")) {
                problems.addAll(GenUiSecretInputRule.check(page.getKey(), page.getValue(), secret));
            }
        }
        problems.addAll(codeProblems(f));
        problems.addAll(requiresProblems(f));
        Set<String> mine = tables.apply(who);
        for (String t : f.capability().tables()) {
            if (!mine.contains(t)) {
                problems.add(new GenUiAppFolder.Problem("RGK-111", "table '" + t + "' was not offered to you", where(f, t), ""));
            }
        }
        Map<String, Map<String, String>> offered = actions.apply(who);
        Map<String, Map<String, String>> pins = new TreeMap<>();
        for (String a : f.capability().actions()) {
            if (offered.containsKey(a)) {
                pins.put(a, offered.get(a));
            } else {
                problems.add(new GenUiAppFolder.Problem("RGK-203", "action '" + a + "' is not offered to you (describe_actions lists the ones you may use)",
                        appFile(f), "/actions"));
            }
        }
        boolean compiler = language.available();
        boolean compiled = false;
        if (compiler && problems.isEmpty()) {
            problems.addAll(language.check(who, f.files()));
            compiled = true;
        }
        if (problems.isEmpty()) {
            problems.addAll(ladderProblems(f));
        }
        if (!problems.isEmpty()) {
            return new Result(false, problems, f, null, null, compiled, compiler);
        }
        Map<String, String> kindPins = new TreeMap<>();
        for (String k : f.capability().kinds()) {
            kindPins.put(k, kinds.get(k));
        }
        String lock = GenUiAppFolder.lock(f, pins, kindPins, provenance == null ? Map.of() : provenance);
        return new Result(true, problems, f, lock, GenUiAppFolder.hash(f.files(), lock), compiled, compiler);
    }

    /** A layer a file uses that cannot be used on this server now, one problem per file and layer, with the reason. */
    public List<GenUiAppFolder.Problem> layerProblems(GenUiAppFolder.Folder f) {
        List<GenUiAppFolder.Problem> out = new ArrayList<>();
        for (Map.Entry<String, Object> e : f.roots().entrySet()) {
            for (Map.Entry<String, String> r : layers.refused(GenUiLayers.used(e.getValue())).entrySet()) {
                out.add(new GenUiAppFolder.Problem("RGK-214", "this page uses the " + r.getKey() + " layer: " + r.getValue(), e.getKey(), ""));
            }
        }
        return out;
    }

    /**
     * The generated path's rules on every page and the application document ({@link GenUiAppPageRules}): RGK-130, RGK-134,
     * RGK-135 with an application's page routes allowed, RGK-211 and the ladder RGK-210 while the elements layer is usable. Scenario files are not
     * Sutras and are not judged here.
     */
    List<GenUiAppFolder.Problem> pageProblems(GenUiAppFolder.Folder f, Set<String> hostKinds) {
        boolean usable = layers.why(GenUiLayers.ELEMENTS) == null;
        List<String> offered = elements == null ? null : elements.offered();
        List<GenUiAppFolder.Problem> out = new ArrayList<>();
        for (String file : f.roots().keySet()) {
            if (!file.startsWith("tests/")) {
                out.addAll(GenUiAppPageRules.check(file, f.files().get(file), offered, usable, hostKinds));
            }
        }
        return out;
    }

    /**
     * The review rules of code panels (design 5.4): each carries a written {@code why:} the reviewer reads ({@code RGK-213}) and names its bundle;
     * at most {@code drishti.genui.code.panels-per-page} of them a page ({@code RGK-202}).
     */
    List<GenUiAppFolder.Problem> codeProblems(GenUiAppFolder.Folder f) {
        List<GenUiAppFolder.Problem> out = new ArrayList<>();
        Map<String, Integer> perPage = new TreeMap<>();
        for (GenUiAppFolder.CodePanel c : f.capability().code()) {
            perPage.merge(c.file(), 1, Integer::sum);
            if (c.why().isBlank()) {
                out.add(new GenUiAppFolder.Problem("RGK-213", "code panel '" + c.panel() + "' has no why: say what no element offers (the reviewer reads it)", c.file(), ""));
            }
            if (c.bundle().isBlank()) {
                out.add(new GenUiAppFolder.Problem("RGK-213", "code panel '" + c.panel() + "' names no bundle", c.file(), ""));
            }
        }
        perPage.forEach((file, n) -> {
            if (n > limits.codePanels()) {
                out.add(new GenUiAppFolder.Problem("RGK-202", n + " code panels; at most " + limits.codePanels() + " a page (drishti.genui.code.panels-per-page)", file, ""));
            }
        });
        return out;
    }

    /**
     * A {@code requires} name no role can store: only an administrator would ever open the application or page, a
     * gate nobody can be given. The application's names are {@code RCH-2140}, a page's {@code RCH-2141}.
     */
    List<GenUiAppFolder.Problem> requiresProblems(GenUiAppFolder.Folder f) {
        List<GenUiAppFolder.Problem> out = new ArrayList<>();
        String app = appFile(f);
        for (String r : f.capability().requires()) {
            if (!storable.test(r)) {
                out.add(new GenUiAppFolder.Problem("RCH-2140", "requires: '" + r + "' is a permission no role can hold on this server (Admin -> Roles lists the ones it can)",
                        app, "/requires"));
            }
        }
        for (GenUiAppFolder.Page p : f.capability().pages()) {
            if (p.requires() != null && !storable.test(p.requires())) {
                out.add(new GenUiAppFolder.Problem("RCH-2141", "page '" + p.id() + "': requires: '" + p.requires() + "' is a permission no role can hold on this server",
                        app, "/pages/" + p.id() + "/requires"));
            }
        }
        return out;
    }

    /**
     * {@code RGK-212} on each code panel whose stored bundle draws without interaction ({@link Ladder}: the words of Rachana's report). Only
     * once every other check passed, since the stored declaration comes from the compile.
     */
    List<GenUiAppFolder.Problem> ladderProblems(GenUiAppFolder.Folder f) {
        List<GenUiAppFolder.Problem> out = new ArrayList<>();
        for (GenUiAppFolder.CodePanel c : f.capability().code()) {
            String words;
            try {
                words = ladder.of(f.files(), c.file(), c.panel(), c.bundle());
            } catch (RuntimeException e) {
                words = null;                                       // the ladder is a nudge: a failure to decide it is never a refusal
            }
            if (words != null) {
                out.add(new GenUiAppFolder.Problem("RGK-212", "code panel '" + c.panel() + "': " + words, c.file(), ""));
            }
        }
        return out;
    }

    /** Whether this server compiles applications (a {@link Language} is installed). */
    public boolean compiles() {
        return language.available();
    }

    /**
     * Why a stored version that uses the {@code elements} or {@code code} layer may not be proposed or approved now: this server
     * has no compiler of applications, or the compile refuses it (judged again at each step, as the person deciding). Empty: it compiles.
     */
    public List<GenUiAppFolder.Problem> compileProblemsOf(Principal who, Map<String, String> files) {
        if (!language.available()) {
            return List.of(new GenUiAppFolder.Problem("RGK-214", "this server has no compiler of applications: a version that uses the elements or code layer"
                    + " is proposed and approved only where it compiles", "", ""));
        }
        Map<String, String> plain = new TreeMap<>(files);
        plain.remove(GenUiAppFolder.LOCK);
        return language.check(who, plain);
    }

    /** The layers problems of stored files (an approval judges the layers again: a site may have switched one off since the proposal). */
    public List<GenUiAppFolder.Problem> layerProblemsOf(Map<String, String> files) {
        List<GenUiAppFolder.Problem> problems = new ArrayList<>();
        GenUiAppFolder.Folder f = GenUiAppFolder.read(files, limits, hostKinds.get().keySet(), problems);
        return f == null ? problems : layerProblems(f);
    }

    /**
     * The layer problems of one page and its application document as this server judges them now: a view asks this at every
     * draw, so a layer switched off since the approval stops the page's panels of that layer. Only the two files are read: a page the caller may
     * not see is never needed. A file that is not readable YAML is a problem too.
     */
    public List<GenUiAppFolder.Problem> layerProblemsOfPage(Map<String, String> files, String pageFile) {
        List<GenUiAppFolder.Problem> out = new ArrayList<>();
        List<String> judged = new ArrayList<>();
        files.keySet().stream().filter(k -> !k.contains("/") && k.endsWith(".app.yaml")).forEach(judged::add);
        judged.add(pageFile);
        for (String file : judged) {
            String text = files.get(file);
            if (text == null) {
                continue;
            }
            Object root;
            try {
                root = GenUiYaml.load(text);
            } catch (RuntimeException e) {
                out.add(new GenUiAppFolder.Problem("RCH-2001", "'" + file + "' is not readable YAML", file, ""));
                continue;
            }
            for (Map.Entry<String, String> r : layers.refused(GenUiLayers.used(root)).entrySet()) {
                out.add(new GenUiAppFolder.Problem("RGK-214", "this page uses the " + r.getKey() + " layer: " + r.getValue(), file, ""));
            }
        }
        return out;
    }

    private static String appFile(GenUiAppFolder.Folder f) {
        return f.capability().name() + ".app.yaml";
    }

    /** The first page file that reads the table (for the problem's file). */
    private static String where(GenUiAppFolder.Folder f, String table) {
        for (Map.Entry<String, String> e : f.files().entrySet()) {
            if (e.getKey().startsWith("pages/") && e.getValue().contains(table)) {
                return e.getKey();
            }
        }
        return appFile(f);
    }

    static Set<String> names(List<GenUiData.Table> tables) {
        Set<String> out = new TreeSet<>();
        tables.forEach(t -> out.add(t.name()));
        return out;
    }
}
