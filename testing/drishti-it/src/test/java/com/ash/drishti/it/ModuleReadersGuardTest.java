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
package com.ash.drishti.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The reader inventory of the live module snapshot (i9f MM05b, KERNEL_AND_MODULES.md sections 4.2 and 18.1): every place of the shipped Java
 * and Python that reads the module set or the module homes (the holder, the boot result, the property {@code drishti.module.homes}, the
 * properties {@code drishti.module.dir.<id>}, and their environment forms) and every caller of the per-call functions over them whose caller may
 * keep a start's answer (the second tier: {@code Distributions.homes}, {@code PackPaths.resolve / resolution / scan / moduleDirs},
 * {@code ModuleManifests.read}, {@code LaunchRoots.overrides}) is declared in {@code guards/module-readers.txt} with one word:
 *
 * <ul>
 *   <li>{@code per-call}: takes the snapshot once per call or request and keeps nothing past it;</li>
 *   <li>{@code versioned}: keeps derived state keyed by the snapshot's version and rebuilds when it moved;</li>
 *   <li>{@code boot-only}: reads once at a start, on purpose, with the reason (a command line, a child process, the start's own report), or
 *   keeps a start's answer until MM06 makes it live (the reason says so: that list is MM06's work list);</li>
 *   <li>{@code writer}: publishes or swaps the snapshot (the boot and {@code ModuleSnapshots}, nothing else).</li>
 * </ul>
 *
 * A hit not in the list fails, naming the file and the rule; a listed line no longer found fails as stale; a {@code per-call} or
 * {@code versioned} hit that is a field's initializer (a value kept from the start) fails. A new reader is declared here, in review.
 */
@Tag("kernel")
class ModuleReadersGuardTest {

    static final String LIST = "testing/drishti-it/src/test/resources/guards/module-readers.txt";

    static final Set<String> WORDS = Set.of("per-call", "versioned", "boot-only", "writer");
    static final String CONSOLE_FOLDER = "drishti-console";

    /** The holder itself: its own uses are the mechanism, not readers. */
    static final Set<String> HOLDER = Set.of("kernel/drishti-api/src/main/java/com/ash/drishti/api/resolution/ModuleHomes.java");

    static final Map<String, Pattern> JAVA = new LinkedHashMap<>();
    static final Map<String, Pattern> PYTHON = new LinkedHashMap<>();

    static {
        JAVA.put("ModuleHomes.current", Pattern.compile("\\bModuleHomes\\s*\\.\\s*current\\s*\\("));
        JAVA.put("ModuleHomes.snapshot", Pattern.compile("\\bModuleHomes\\s*\\.\\s*(?:snapshot|version)\\s*\\("));
        JAVA.put("ModuleHomes.of", Pattern.compile("\\bModuleHomes\\s*\\.\\s*of\\s*\\("));
        JAVA.put("ModuleHomes.fromProperty", Pattern.compile("\\bModuleHomes\\s*\\.\\s*(?:fromProperty|resolve)\\s*\\("));
        JAVA.put("ModuleBoot.current", Pattern.compile("\\bModuleBoot\\s*\\.\\s*current\\s*\\("));
        JAVA.put("ModuleSnapshots.read", Pattern.compile("\\bModuleSnapshots\\s*\\.\\s*(?:current|set|boot)\\s*\\("));
        JAVA.put("write", Pattern.compile("\\bModuleHomes\\s*\\.\\s*(?:publish|HOLDER)\\b|\\bModuleSnapshots\\s*\\.\\s*(?:process|publishBoot)\\s*\\(|\\bModuleBoot\\s*\\.\\s*remember\\s*\\("));
        // the second tier (i9f MM05b review, fix 3): declared per-call or versioned functions whose CALLER may keep the answer of the start
        JAVA.put("Distributions.homes", Pattern.compile("\\bDistributions\\s*\\.\\s*homes\\s*\\("));
        JAVA.put("PackPaths.resolve", Pattern.compile("\\bPackPaths\\s*\\.\\s*resolve\\s*\\("));
        JAVA.put("PackPaths.resolution", Pattern.compile("\\bPackPaths\\s*\\.\\s*resolution\\s*\\("));
        JAVA.put("PackPaths.scan", Pattern.compile("\\bPackPaths\\s*\\.\\s*scan\\s*\\("));
        JAVA.put("PackPaths.moduleDirs", Pattern.compile("\\bPackPaths\\s*\\.\\s*moduleDirs\\s*\\("));
        JAVA.put("ModuleManifests.read", Pattern.compile("\\bModuleManifests\\s*\\.\\s*read\\s*\\("));
        JAVA.put("LaunchRoots.overrides", Pattern.compile("\\bLaunchRoots\\s*\\.\\s*overrides\\s*\\("));
        JAVA.put("property", Pattern.compile("\\bModuleHomes\\s*\\.\\s*(?:PROPERTY|DIR_PROPERTY)\\b|\"drishti\\.module\\.(?:homes|dir\\.)"));
        JAVA.put("environment", Pattern.compile("DRISHTI_MODULE_(?:HOMES|DIR)"));
        PYTHON.put("property", Pattern.compile("drishti\\.module\\.(?:homes|dir\\.)"));
        PYTHON.put("environment", Pattern.compile("DRISHTI_MODULE_(?:HOMES|DIR)"));
    }

    /**
     * A value kept from the start in a field: a field's initializer ({@code [modifiers] Type name = ...ModuleHomes.current()...} at a
     * class's level), or an assignment to a field ({@code this.name = ...PackPaths.resolve(env)...}, a constructor's or a bean's). A start's
     * answer kept in a local a lambda captures, or passed into another object, is not seen: those are found in review and listed boot-only.
     */
    static final Pattern FIELD = Pattern.compile("^\\s*(?:(?:private|protected|public|static|final)\\s+)+[\\w.<>\\[\\], ?]+\\s+\\w+\\s*=|^\\s*this\\s*\\.\\s*\\w+\\s*=");

    record Hit(String line, int firstLine, List<String> code) {}

    /** {@code path : kind xN} for every hit of the shipped sources, with the code lines it was found on. */
    static Map<String, Hit> found() {
        Map<String, Hit> out = new TreeMap<>();
        for (GuardSources.Source s : GuardSources.main(r -> !HOLDER.contains(r))) {
            collect(out, s.rel(), s.code(), JAVA);
        }
        for (GuardSources.Source s : GuardSources.text(".py", ModuleReadersGuardTest::shippedPython)) {
            collect(out, s.rel(), s.code().replaceAll("(?m)#.*$", ""), PYTHON);
        }
        return out;
    }

    static boolean shippedPython(String rel) {
        String name = rel.substring(rel.lastIndexOf('/') + 1);
        return (rel.startsWith("tools/") || rel.startsWith(CONSOLE_FOLDER + "/") || rel.startsWith("modules/")) && !rel.contains("/tests/")
                && !rel.contains("/test/") && !name.startsWith("test_") && !name.equals("conftest.py");
    }

    private static void collect(Map<String, Hit> out, String rel, String code, Map<String, Pattern> kinds) {
        String[] lines = code.split("\n", -1);
        for (Map.Entry<String, Pattern> k : kinds.entrySet()) {
            Matcher m = k.getValue().matcher(code);
            int n = 0;
            int first = -1;
            List<String> at = new ArrayList<>();
            while (m.find()) {
                n++;
                int line = (int) code.substring(0, m.start()).chars().filter(c -> c == '\n').count();
                first = first < 0 ? line + 1 : first;
                at.add(lines[line]);
            }
            if (n > 0) {
                String key = rel + " : " + k.getKey() + " x" + n;
                out.put(key, new Hit(key, first, at));
            }
        }
    }

    /** The list: {@code path : kind xN = word: reason}. */
    static Map<String, String> declared() {
        Map<String, String> out = new TreeMap<>();
        Path file = RepositoryFiles.root().resolve(LIST);
        List<String> lines;
        try {
            lines = Files.exists(file) ? Files.readAllLines(file) : List.of();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            int eq = line.indexOf(" = ");
            assertThat(eq).as(LIST + ": '" + line + "' is not 'path : kind xN = word: reason'").isPositive();
            out.put(line.substring(0, eq).strip(), line.substring(eq + 3).strip());
        }
        return out;
    }

    @Test
    void everyReaderOfTheModuleSetIsDeclaredWithItsWord() {
        Map<String, Hit> found = found();
        Map<String, String> declared = declared();
        List<String> problems = new ArrayList<>();
        for (Hit h : found.values()) {
            String said = declared.get(h.line());
            if (said == null) {
                problems.add("NEW reader " + h.line() + " (line " + h.firstLine() + "): declare it in " + LIST
                        + " with per-call, versioned, boot-only (and why) or writer; a reader asks the holder per call (KERNEL_AND_MODULES.md 18.1)");
                continue;
            }
            String word = said.contains(":") ? said.substring(0, said.indexOf(':')).strip() : said.strip();
            String why = said.contains(":") ? said.substring(said.indexOf(':') + 1).strip() : "";
            if (!WORDS.contains(word)) {
                problems.add(h.line() + ": '" + word + "' is not one of " + new TreeSet<>(WORDS));
            } else if ((word.equals("boot-only") || word.equals("writer")) && why.isEmpty()) {
                problems.add(h.line() + ": a " + word + " reader says why");
            } else if ((word.equals("per-call") || word.equals("versioned")) && h.code().stream().anyMatch(c -> FIELD.matcher(c).find())) {
                problems.add(h.line() + " is declared " + word + " but a field keeps the value from the start: ask the holder per call");
            }
        }
        for (String line : declared.keySet()) {
            if (!found.containsKey(line)) {
                problems.add("STALE " + line + " is declared but no longer found: delete the line (or correct its count)");
            }
        }
        assertThat(problems).as("the module readers (" + LIST + ")").isEmpty();
    }

    /** Only the boot and {@code ModuleSnapshots} write the snapshot: one writer. */
    @Test
    void onlyTheBootAndModuleSnapshotsWrite() {
        Set<String> writers = new TreeSet<>();
        found().keySet().stream().filter(k -> k.contains(" : write x")).forEach(k -> writers.add(k.substring(0, k.indexOf(" : "))));
        assertThat(writers).as("the writers of the module snapshot").allMatch(w -> w.endsWith("/module/runtime/ModuleSnapshots.java")
                || w.endsWith("/module/runtime/ModuleBoot.java") || w.endsWith("/packs/LaunchRoots.java") || w.endsWith("/packs/LiveModuleProperties.java")
                || w.endsWith("/server/modules/ModuleSets.java"));                // the one caller of swap (i9f MM06: add, remove, the start's reconcile)
    }
}
