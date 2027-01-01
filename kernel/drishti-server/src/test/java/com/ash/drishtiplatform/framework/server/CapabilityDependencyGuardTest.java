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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.lake.tck.TestRoots;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The guard between capability groups (i9f W02; spec docs: i9f-w01-split-spec 1.1, 1.2). Every package of the server belongs to one capability
 * module ({@code guards/capability-modules.yaml}); a main class may name classes of its own module and of the modules it may depend on, and no
 * other. Every naming counts, by {@code import} or by full name in the code, one per class per line, comments skipped.
 *
 * <p>The baseline {@code guards/capability-dependency.baseline} lists today's upward references as {@code file source>target count}. It only
 * shrinks: a pair above its baseline is NEW (fix it, never add it), a pair below it is STALE (lower the baseline: {@code -Dguard.write=true}).
 * W03 and W04 close the references and lower the baseline in the same commit. The count is 115 on the spec's grouping.
 *
 * <p>A source scanner, not bytecode, so that the guard needs no build output and sees full names; bean wiring by type alone is invisible
 * to it and is the review's job.
 */
@Tag("kernel")
class CapabilityDependencyGuardTest {

    /** The count of upward references today; the baseline file's total must equal it and only goes down. */
    static final int CEILING = 0;

    private static final Pattern REF = Pattern.compile("com\\.ash\\.drishtiplatform\\.framework\\.server((?:\\.[a-z]\\w*)*)\\.([A-Z]\\w*|\\*)");
    private static final Pattern MODULE_LINE = Pattern.compile("^\\s{2}([a-z_-]+): \\{ packages: \\[([^\\]]*)], depends: \\[([^\\]]*)] }\\s*$");

    private static Path resource(String name) {
        return Path.of(TestRoots.module(), "src", "test", "resources", "guards", name);
    }

    private static List<String> items(String csv) {
        return csv.isBlank() ? List.of() : List.of(csv.trim().split("\\s*,\\s*"));
    }

    /** package -> module, and module -> modules it may use. */
    private record Spec(Map<String, String> packageToModule, Map<String, Set<String>> allowed) {}

    private static Spec spec() throws IOException {
        Map<String, String> p2m = new LinkedHashMap<>();
        Map<String, Set<String>> allowed = new LinkedHashMap<>();
        for (String l : Files.readAllLines(resource("capability-modules.yaml"), StandardCharsets.UTF_8)) {
            Matcher m = MODULE_LINE.matcher(l);
            if (!m.matches()) {
                continue;
            }
            for (String p : items(m.group(2))) {
                assertThat(p2m.put(p, m.group(1))).as("package %s listed twice", p).isNull();
            }
            allowed.put(m.group(1), new HashSet<>(items(m.group(3))));
        }
        return new Spec(p2m, allowed);
    }

    /**
     * The module of a package (dotted, relative to the server package: {@code model.mq}): a module lists whole top-level packages ({@code items}) or sub-packages of
     * one ({@code model.mq}, the model capability's share of it); the longest listed prefix wins.
     */
    static String moduleOf(Spec spec, String pkg) {
        String best = null;
        for (String listed : spec.packageToModule().keySet()) {
            if ((pkg.equals(listed) || pkg.startsWith(listed + ".")) && (best == null || listed.length() > best.length())) {
                best = listed;
            }
        }
        return best == null ? null : spec.packageToModule().get(best);
    }

    /** "file source>target" to count, for every reference that goes to a module the source may not use. */
    static Map<String, Integer> upwardReferences(Spec spec) throws IOException {
        Map<String, Integer> out = new TreeMap<>();
        List<Path> files = ServerSources.files();
        for (Path f : files) {
            String rel = ServerSources.relative(f);
            String pkg = rel.contains("/") ? rel.substring(0, rel.lastIndexOf('/')).replace('/', '.') : "ROOT";
            String source = moduleOf(spec, pkg);
            assertThat(source).as("package %s (%s) is in no capability module", pkg, rel).isNotNull();
            boolean inComment = false;
            int n = 0;
            for (String l : Files.readAllLines(f, StandardCharsets.UTF_8)) {
                n++;
                String s = l.strip();
                if (inComment) {
                    inComment = !s.contains("*/");
                    continue;
                }
                if (s.startsWith("/*")) {
                    inComment = !s.contains("*/");
                    continue;
                }
                if (s.startsWith("//") || s.startsWith("package ") || s.startsWith("*")) {
                    continue;
                }
                String code = l.contains("://") ? l : l.split("//", 2)[0];
                Set<String> seen = new HashSet<>();
                Matcher m = REF.matcher(code);
                while (m.find()) {
                    String sub = m.group(1).isEmpty() ? "" : m.group(1).substring(1);
                    String tpkg = sub.isEmpty() ? "ROOT" : sub;
                    if (!seen.add(tpkg + "|" + m.group(2))) {
                        continue;
                    }
                    String target = moduleOf(spec, tpkg);
                    assertThat(target).as("%s:%d names package %s, which is in no capability module", rel, n, tpkg).isNotNull();
                    if (!target.equals(source) && !spec.allowed().get(source).contains(target)) {
                        out.merge(rel + " " + source + ">" + target, 1, Integer::sum);
                    }
                }
            }
        }
        return out;
    }

    private static Map<String, Integer> baseline() throws IOException {
        Map<String, Integer> b = new TreeMap<>();
        for (String l : Files.readAllLines(resource("capability-dependency.baseline"), StandardCharsets.UTF_8)) {
            if (l.isBlank() || l.startsWith("#")) {
                continue;
            }
            int i = l.lastIndexOf(' ');
            b.put(l.substring(0, i), Integer.parseInt(l.substring(i + 1)));
        }
        return b;
    }

    @Test
    void theModuleGraphIsAnAcyclicDag() throws IOException {
        Spec spec = spec();
        assertThat(spec.allowed()).hasSize(19);
        for (String m : spec.allowed().keySet()) {
            assertThat(spec.allowed().get(m)).as("%s depends on a module that is not listed", m).isSubsetOf(spec.allowed().keySet());
            assertThat(reach(spec, m, new HashSet<>())).as("%s reaches itself: a cycle", m).doesNotContain(m);
        }
    }

    private static Set<String> reach(Spec spec, String m, Set<String> seen) {
        for (String d : spec.allowed().get(m)) {
            if (seen.add(d)) {
                reach(spec, d, seen);
            }
        }
        return seen;
    }

    @Test
    void everyPackageOfTheServerIsInAModule() throws IOException {
        Spec spec = spec();
        Set<String> dirs = new HashSet<>(ServerSources.packageDirs());
        // a first-level folder is covered by its own name or by every sub-package a module lists (analytics holds only analytics.host; model.mq and its kin are the model's)
        dirs.removeIf(d -> spec.packageToModule().keySet().stream().anyMatch(k -> k.equals(d) || k.startsWith(d + ".")));
        assertThat(dirs).as("a package directory with no capability module (add it to capability-modules.yaml)").isEmpty();
    }

    /**
     * Drishti Jobs (kernel/drishti-jobs) sits beneath every capability: its pom names no capability module and its sources name no server
     * class. The facts it needs come in through its ports, implemented where they live.
     */
    @Test
    void jobsDependOnNoCapability() throws IOException {
        Path jobs = Path.of(TestRoots.repo(), "kernel", "drishti-jobs");
        assertThat(Files.readString(jobs.resolve("pom.xml"), StandardCharsets.UTF_8)).as("kernel/drishti-jobs/pom.xml").doesNotContain("drishti-cap-")
                .doesNotContain("<artifactId>drishti-server</artifactId>");
        try (java.util.stream.Stream<Path> files = Files.walk(jobs.resolve("src").resolve("main").resolve("java"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                assertThat(Files.readString(f, StandardCharsets.UTF_8)).as("%s names a server class", jobs.relativize(f))
                        .doesNotContain("com.ash.drishtiplatform.framework.server.");
            }
        }
    }

    @Test
    void upwardReferencesOnlyShrink() throws IOException {
        Map<String, Integer> now = upwardReferences(spec());
        if (Boolean.getBoolean("guard.write")) {
            List<String> lines = new ArrayList<>(List.of("# Upward references between capability modules (CapabilityDependencyGuardTest): file source>target count. Only shrinks."));
            now.forEach((k, v) -> lines.add(k + " " + v));
            Files.write(resource("capability-dependency.baseline"), lines, StandardCharsets.UTF_8);
        }
        Map<String, Integer> base = baseline();
        List<String> problems = new ArrayList<>();
        Set<String> keys = new java.util.TreeSet<>(now.keySet());
        keys.addAll(base.keySet());
        for (String k : keys) {
            int a = now.getOrDefault(k, 0);
            int b = base.getOrDefault(k, 0);
            if (a > b) {
                problems.add("NEW: " + k + " is " + a + ", the baseline " + b + " (fix it, never add it)");
            } else if (a < b) {
                problems.add("STALE: " + k + " is " + a + ", the baseline " + b + " (lower it in capability-dependency.baseline)");
            }
        }
        assertThat(problems).isEmpty();
        int total = now.values().stream().mapToInt(Integer::intValue).sum();
        assertThat(total).as("the ceiling %d only goes down; lower CEILING with the baseline", CEILING).isLessThanOrEqualTo(CEILING);
        assertThat(total).as("CEILING is stale: lower it to the baseline total").isEqualTo(CEILING);
    }
}
