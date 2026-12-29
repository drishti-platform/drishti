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
package com.ash.drishtiplatform.framework.module.runtime;

import com.ash.drishtiplatform.framework.common.ReleaseNames;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The Python a module declares (the manifest's {@code python:} section, KERNEL_AND_MODULES.md section 3.3): the least Python version, its
 * package folders, the pure-Python wheels it vendors, and the libraries the node's own Python must have ({@code host-requires}). Nothing is
 * installed from a network and nothing native is allowed: a wheel is {@code py3-none-any} and holds no compiled code. A module's Python
 * engines are named by {@code engines.python} of the manifest ({@link DmodManifest#pythonEngines}); {@code engines:} and {@code pool:} here are the OLD
 * form: optional, frozen, read with one log line, removed in {@link ReleaseNames#OLD_FORMS_REMOVED_IN} (docs/architecture/KERNEL_AND_MODULES.md).
 *
 * <pre>
 * python:
 *   version: "3.10"                       # the least Python it runs on
 *   path: [python]                        # folders of the package put on the module's worker path (default python)
 *   wheels: python/wheels                 # the vendored wheels folder (default python/wheels; absent: none)
 *   requires: ["tabulate==0.9.0"]         # each needs a wheel in the folder
 *   host-requires: {numpy: ">=2.0"}       # the node's own Python must have these (never installed by Drishti)
 *   engines: [helix_py.variants:VariantEngine]    # OLD form, optional, frozen, removed later: name it in engines.python
 *   pool: {workers: {min: 0, max: 2}, mode: auto, timeout: 30s}    # OLD form, only with engines
 * </pre>
 *
 * @param version  the least Python version ({@code 3.10})
 * @param path     package folders, relative to the module
 * @param wheels   the wheels folder, relative to the module
 * @param requires the declared requirements ({@code name} or {@code name==version})
 * @param engines  the OLD form's engine entry points ({@code module:Class}); empty (the way of every new module)
 * @param pool     the OLD form's pool settings as compute.yaml writes them (empty: the defaults)
 * @param hostRequires libraries the node's own Python must already have: distribution name to version condition ({@code >=2.0,<3}); never installed
 * @param threads  {@code python.pool.threads}: the cap of threads of native libraries (OMP, OpenBLAS, MKL, NumExpr, Polars) in a worker, default 1
 */
public record PythonPart(String version, List<String> path, String wheels, List<String> requires, List<String> engines, Map<String, Object> pool,
        Map<String, String> hostRequires, int threads) {

    /** A part without host libraries and with the default one thread of native libraries. */
    public PythonPart(String version, List<String> path, String wheels, List<String> requires, List<String> engines, Map<String, Object> pool) {
        this(version, path, wheels, requires, engines, pool, Map.of(), 1);
    }

    /** The conditions of {@code python.host-requires}: clauses of {@code >= > == < <=} and a version, joined by commas. */
    private static final Pattern CONDITION = Pattern.compile("(?:(?:>=|<=|==|>|<)\\s*[0-9][A-Za-z0-9.+!-]*)(?:\\s*,\\s*(?:>=|<=|==|>|<)\\s*[0-9][A-Za-z0-9.+!-]*)*");

    private static final Pattern ENGINE = Pattern.compile("([A-Za-z_][A-Za-z0-9_.]*):([A-Za-z_][A-Za-z0-9_]*)");
    private static final Pattern REQUIRE = Pattern.compile("([A-Za-z0-9][A-Za-z0-9._-]*)\\s*(?:==\\s*([A-Za-z0-9._+!-]+))?");
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]*");
    private static final List<String> NATIVE = List.of(".so", ".pyd", ".dll", ".dylib", ".exe", ".bat", ".cmd", ".msi", ".com", ".jnilib");

    /** The Python part of a manifest, or empty when it declares none. Refuses a section that does not read. */
    public static Optional<PythonPart> of(DmodManifest m) {
        if (!(m.section("python") instanceof Map<?, ?>)) {
            return Optional.empty();
        }
        Map<String, Object> p = DmodManifest.map(m.section("python"));
        String version = DmodManifest.str(p.get("version"));
        if (version == null || !version.matches("3\\.\\d{1,2}")) {
            throw new ModuleRefusedException("V1", m.label() + ": `python.version` is the least Python version, in quotes, such as \"3.10\" (found " + version + ")");
        }
        List<String> path = DmodManifest.strings(p.get("path"));
        List<String> engines = DmodManifest.strings(p.get("engines"));
        if (engines.isEmpty() && p.get("pool") != null && !DmodManifest.map(p.get("pool")).isEmpty()) {
            throw new ModuleRefusedException("V1", m.label() + ": `python.pool` is the setting of the old worker pool, which only `python.engines` starts (a frozen form, "
                    + "removed in " + ReleaseNames.OLD_FORMS_REMOVED_IN + "): a Python engine is named in `engines.python`, and its settings are the options of its engines/<id>.yaml; remove `python.pool`");
        }
        String wheels = DmodManifest.str(p.get("wheels"));
        List<String> requires = DmodManifest.strings(p.get("requires"));
        Map<String, Object> pool = DmodManifest.map(p.get("pool"));
        return Optional.of(new PythonPart(version, path.isEmpty() ? List.of("python") : path, wheels == null ? "python/wheels" : wheels,
                requires, engines, pool, hostRequires(m, p.get("host-requires"), requires), threads(m, pool)));
    }

    private static Map<String, String> hostRequires(DmodManifest m, Object o, List<String> requires) {
        if (o == null) {
            return Map.of();
        }
        if (!(o instanceof Map<?, ?>)) {
            throw new ModuleRefusedException("V1", m.label() + ": `python.host-requires` is a map of library name to version condition, such as numpy: \">=2.0\"");
        }
        Set<String> vendored = new HashSet<>();
        for (String r : requires) {
            Matcher mm = REQUIRE.matcher(r.strip());
            if (mm.matches()) {
                vendored.add(normalise(mm.group(1)));
            }
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : DmodManifest.map(o).entrySet()) {
            String name = e.getKey().strip();
            String cond = DmodManifest.str(e.getValue());
            if (!NAME.matcher(name).matches()) {
                throw new ModuleRefusedException("V1", m.label() + ": `python.host-requires` names '" + name + "', which is not a library name");
            }
            if (cond == null || !CONDITION.matcher(cond).matches()) {
                throw new ModuleRefusedException("V1", m.label() + ": `python.host-requires." + name + "` is a condition such as \">=2.0\" or \">=2.0,<3\" (found " + e.getValue() + ")");
            }
            if (vendored.contains(normalise(name))) {
                throw new ModuleRefusedException("V1", m.label() + ": " + name + " is in both `python.requires` (vendored) and `python.host-requires` (the node's): name it in one");
            }
            if (out.put(name, cond.replaceAll("\\s+", "")) != null) {
                throw new ModuleRefusedException("V1", m.label() + ": `python.host-requires` names " + name + " twice");
            }
        }
        return Collections.unmodifiableMap(out);
    }

    private static int threads(DmodManifest m, Map<String, Object> pool) {
        Object t = pool.get("threads");
        if (t == null) {
            return 1;
        }
        try {
            int n = Integer.parseInt(String.valueOf(t).strip());
            if (n >= 1 && n <= 1024) {
                return n;
            }
        } catch (NumberFormatException e) {
            // reported below
        }
        throw new ModuleRefusedException("V1", m.label() + ": `python.pool.threads` is a whole number from 1 to 1024 (found " + t + ")");
    }

    /** True when the section uses the old form ({@code python.engines}): frozen, removed in {@link ReleaseNames#OLD_FORMS_REMOVED_IN}. */
    public boolean oldForm() {
        return !engines.isEmpty();
    }

    /** The log line of the old form, once per install ({@code python.engines} is read, not extended). */
    public static String oldFormNote(String moduleId) {
        return "module " + moduleId + ": python.engines is an old form, removed in " + ReleaseNames.OLD_FORMS_REMOVED_IN + ": name the engine in engines.python (with engines/descriptors/<id>.engine.yaml and engines/<id>.yaml)";
    }

    /**
     * The refusal of an engine named twice: in {@code python.engines} and in an engine JAR the package ships ({@code engines/*.jar}), in words; null
     * when it is one way or the other. {@code files} are the package's files, package-relative.
     */
    public String bothWays(String label, List<String> files) {
        List<String> jars = files.stream().map(f -> f.replace('\\', '/')).filter(f -> f.startsWith("engines/") && f.indexOf('/', 8) < 0
                && f.toLowerCase(Locale.ROOT).endsWith(".jar")).sorted().toList();
        if (engines.isEmpty() || jars.isEmpty()) {
            return null;
        }
        return label + ": " + engines + " is named in `python.engines` and the package also ships the engine JAR " + String.join(", ", jars)
                + ": an engine is one way or the other; ship every engine in the JAR and remove `python.engines` (and `python.pool`)";
    }

    /** The worker pool's name for a module: {@code m-<id>}, lower case (an underscore stays, so {@code a_b} and {@code a-b} are two pools). */
    public static String poolName(String moduleId) {
        return "m-" + moduleId.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]+", "-");
    }

    /** The normalised distribution name (PEP 503): lower case, runs of {@code - _ .} as one hyphen. */
    static String normalise(String name) {
        return name.toLowerCase(Locale.ROOT).replaceAll("[-_.]+", "-");
    }

    /**
     * What is wrong with the Python the package ships, in words (empty: nothing): the folders exist, every entry point's module file is in
     * a package folder and defines the class, every declared requirement has a pure-Python wheel of that version in the wheels folder, no
     * wheel is native or carries compiled code, and no file of the Python folders is an executable.
     */
    public List<String> problems(Path dir) {
        List<String> out = new ArrayList<>();
        List<Path> roots = new ArrayList<>();
        for (String f : path) {
            Path r = dir.resolve(f).normalize();
            if (!r.startsWith(dir) || !Files.isDirectory(r)) {
                out.add("python.path names " + f + ", which is not a folder of the package");
            } else {
                roots.add(r);
            }
        }
        for (String e : engines) {
            engineProblem("python.engines", e, roots, out);
        }
        for (Path r : roots) {
            try (Stream<Path> s = Files.walk(r)) {
                for (Path f : s.filter(Files::isRegularFile).toList()) {
                    String n = f.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (NATIVE.stream().anyMatch(n::endsWith)) {
                        out.add(dir.relativize(f).toString().replace('\\', '/') + " is compiled or executable code; a module's Python is pure Python");
                    }
                }
            } catch (IOException x) {
                out.add("the python folder " + dir.relativize(r) + " does not read");
            }
        }
        wheelProblems(dir, out);
        return out;
    }

    /** What is wrong with one {@code engines.python} row's class, in words, or null: its module file is in a Python folder and defines the class. */
    public String entryProblem(Path dir, String entry) {
        List<String> out = new ArrayList<>();
        engineProblem("engines.python", entry, path.stream().map(f -> dir.resolve(f).normalize()).toList(), out);
        return out.isEmpty() ? null : out.get(0);
    }

    private static void engineProblem(String key, String e, List<Path> roots, List<String> out) {
        Matcher mm = ENGINE.matcher(e);
        if (!mm.matches()) {
            out.add(key + ": '" + e + "' is not module:Class");
            return;
        }
        String rel = mm.group(1).replace('.', '/');
        Path file = null;
        for (Path r : roots) {
            for (Path c : List.of(r.resolve(rel + ".py"), r.resolve(rel).resolve("__init__.py"))) {
                if (Files.isRegularFile(c) && file == null) {
                    file = c;
                }
            }
        }
        if (file == null) {
            out.add(key + ": " + e + " has no module " + mm.group(1) + " (a .py file or a package) in the python folders");
            return;
        }
        try {
            String text = Files.readString(file);
            if (!Pattern.compile("(?m)^class\\s+" + Pattern.quote(mm.group(2)) + "\\b").matcher(text).find()) {
                out.add(key + ": " + file.getFileName() + " defines no class " + mm.group(2));
            }
        } catch (IOException | RuntimeException x) {
            out.add(key + ": " + file.getFileName() + " does not read");
        }
    }

    /** The wheels folder's files (empty when there is none). */
    public List<Path> wheelFiles(Path dir) {
        Path w = dir.resolve(wheels).normalize();
        if (!w.startsWith(dir) || !Files.isDirectory(w)) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(w)) {
            return s.filter(Files::isRegularFile).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private void wheelProblems(Path dir, List<String> out) {
        List<String[]> have = new ArrayList<>();                    // normalised name, version
        for (Path f : wheelFiles(dir)) {
            String n = f.getFileName().toString();
            String rel = dir.relativize(f).toString().replace('\\', '/');
            if (!n.toLowerCase(Locale.ROOT).endsWith(".whl")) {
                out.add(rel + " is in the wheels folder but is not a wheel");
                continue;
            }
            String[] parts = n.substring(0, n.length() - 4).split("-");
            if (parts.length < 5) {
                out.add(rel + " is not a wheel file name (name-version-python-abi-platform.whl)");
                continue;
            }
            if (!parts[parts.length - 1].equals("any") || !parts[parts.length - 2].equals("none")) {
                out.add(rel + " is not a pure-Python wheel (py3-none-any); a module carries no native code");
                continue;
            }
            try (ZipFile z = new ZipFile(f.toFile())) {
                for (Enumeration<? extends ZipEntry> en = z.entries(); en.hasMoreElements(); ) {
                    String e = en.nextElement().getName().toLowerCase(Locale.ROOT);
                    if (NATIVE.stream().anyMatch(e::endsWith)) {
                        out.add(rel + " holds " + e + ", which is compiled or executable code");
                        break;
                    }
                }
            } catch (IOException e) {
                out.add(rel + " is not a readable wheel");
                continue;
            }
            have.add(new String[] {normalise(parts[0]), parts[1]});
        }
        for (String r : requires) {
            Matcher mm = REQUIRE.matcher(r.strip());
            if (!mm.matches()) {
                out.add("python.requires: '" + r + "' is not name or name==version (no network install happens: each needs a wheel in " + wheels + ")");
                continue;
            }
            String name = normalise(mm.group(1));
            String ver = mm.group(2);
            if (have.stream().noneMatch(h -> h[0].equals(name) && (ver == null || h[1].equals(ver)))) {
                out.add("python.requires: " + r.strip() + " has no wheel in " + wheels + " (a module carries its dependencies; nothing is installed from a network)");
            }
        }
    }
}
