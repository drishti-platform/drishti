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

    /** The verdict: ok, the problems, the folder that was read (null when it cannot stand), and for an ok folder its lock and version hash. */
    public record Result(boolean ok, List<GenUiAppFolder.Problem> problems, GenUiAppFolder.Folder folder, String lock, String hash, boolean compiled) {
        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("ok", ok);
            m.put("problems", problems.stream().map(GenUiAppFolder.Problem::toMap).toList());
            m.put("compiled", compiled);
            if (!compiled) {
                m.put("compiled_note", "the host's checks only: this server has no compiler of applications; a version that uses the elements or code layer"
                        + " is not proposed or approved here");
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

    /**
     * @param tables    the names of the tables offered to a person
     * @param actions   the actions offered to a person, pinned ({@link GenUiActions#pins})
     * @param hostKinds the host kinds this server knows → the hash of each manifest
     */
    public GenUiAppCheck(Function<Principal, Set<String>> tables, Function<Principal, Map<String, Map<String, String>>> actions,
            Supplier<Map<String, String>> hostKinds, GenUiLayers layers, Language language, GenUiAppFolder.Limits limits) {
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
        Map<String, String> kinds = hostKinds.get();
        GenUiAppFolder.Folder f = GenUiAppFolder.read(sent, limits, kinds.keySet(), problems);
        if (f == null) {
            return new Result(false, problems, null, null, null, false);
        }
        problems.addAll(layerProblems(f));
        problems.addAll(codeProblems(f));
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
        boolean compiled = language.available();
        if (compiled && problems.isEmpty()) {
            problems.addAll(language.check(who, f.files()));
        }
        if (!problems.isEmpty()) {
            return new Result(false, problems, f, null, null, compiled);
        }
        Map<String, String> kindPins = new TreeMap<>();
        for (String k : f.capability().kinds()) {
            kindPins.put(k, kinds.get(k));
        }
        String lock = GenUiAppFolder.lock(f, pins, kindPins, provenance == null ? Map.of() : provenance);
        return new Result(true, problems, f, lock, GenUiAppFolder.hash(f.files(), lock), compiled);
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

    /** Whether this server compiles applications (a {@link Language} is installed). */
    public boolean compiles() {
        return language.available();
    }

    /**
     * Why a stored version that uses the {@code elements} or {@code code} layer may not be proposed or approved now (gate GB, X1): this server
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
