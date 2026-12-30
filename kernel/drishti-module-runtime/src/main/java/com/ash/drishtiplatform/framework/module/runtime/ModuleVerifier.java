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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The checks of one module on its own (KERNEL_AND_MODULES.md section 4.3): V1 the manifest (read by {@link DmodManifest}, plus id and
 * version equal to the folders), V2 the hash list, the package rules of section 3.1 (no executables, no kernel-API classes bundled, native
 * code only when declared and allowed), V3 the API ranges, V5 the licence, V7 the data needs, V8 the resources. V4 (dependencies) needs
 * every module and is {@link DependencyResolver}'s; V6 (claims) needs what is loaded and is {@link Claims}'. Each refuses with
 * {@link ModuleRefusedException}; what passes may leave Health notes.
 */
public final class ModuleVerifier {

    private static final Set<String> EXECUTABLES = Set.of(".exe", ".so", ".dll", ".dylib", ".bat", ".cmd", ".com", ".msi");
    private static final String KERNEL_API_PATH = "com/ash/drishtiplatform/api/kernel/";

    private final KernelFacts facts;

    public ModuleVerifier(KernelFacts facts) {
        this.facts = facts;
    }

    /** The note a module of development mode carries in Health. */
    /** The start of a note naming a library the module carries that the kernel ships (its copy is not used; section 4.4). */
    public static final String LIBRARY_WARNING = "warning: library: ";

    public static final String DEVELOPMENT = "development (unverified): an exploded folder loaded in development mode, not a verified .dmod";

    private java.util.function.Predicate<ModuleCandidate> development = c -> false;

    /** Which candidates are exploded development folders (drishti.modules.dev): no folder naming, no hash list; marked in Health. */
    public ModuleVerifier development(java.util.function.Predicate<ModuleCandidate> d) {
        this.development = d == null ? c -> false : d;
        return this;
    }

    /** Runs V1 (folders), V2, the package rules, V3, V5, V7 and V8; returns the Health notes. */
    public List<String> verify(ModuleCandidate c) {
        DmodManifest m = c.manifest();
        String label = m.label();
        List<String> notes = new ArrayList<>();
        boolean dev = development.test(c);
        if (dev) {
            notes.add(DEVELOPMENT);
        }
        // V1: the folder is named after the module: <id>/<version> (the tools), or <id>/<version>-<hash> (the boot's cache)
        Path parent = c.dir().getParent();
        String folder = c.dir().getFileName().toString();
        if (!dev && (parent == null || !m.id().equals(parent.getFileName().toString())
                || !(folder.equals(m.version()) || folder.startsWith(m.version() + "-")))) {
            throw new ModuleRefusedException("V1", label + ": module.yaml's id and version must name its folder <id>/<version> (found "
                    + (parent == null ? "" : parent.getFileName() + "/") + folder + ")");
        }
        // V2: hashes (signature from release j)
        if (!dev) {
            notes.addAll(Dmod.verify(c.dir(), c.dmod(), label));
        }
        // the origin (first-party only when the shipped list verifies it) and the kernel-internals allowance with its exact build
        FirstParty.Origin origin = facts.firstParty().origin(m, dev ? null : c.dir());
        notes.add(0, origin.line());
        FirstParty.allowance(m, origin, facts.kernelBuild());
        packageRules(c, notes);
        // the kernel's libraries always win (section 4.4): a module's own copy of one is never used, so it is named
        facts.libraries().warnings(c).forEach(w -> notes.add(LIBRARY_WARNING + w));
        // V3: the API ranges this host knows
        for (String r : DmodManifest.RANGES) {
            String have = facts.versions().get(r);
            if (have != null && !VersionRange.parse(m.ranges().get(r)).contains(have)) {
                throw new ModuleRefusedException("V3", label + ": built for " + name(r) + " " + m.ranges().get(r) + "; this "
                        + ("plugin-api".equals(r) || "elements".equals(r) ? "console" : "kernel") + " has " + have);
            }
        }
        // V5: licence
        if (!facts.licensed().test(m.licence().feature())) {
            throw new ModuleRefusedException("V5", label + ": the licence does not include " + m.licence().feature());
        }
        dataNeeds(c);
        c.functionsFile();                                       // V6: the command catalogue reads and knows its sections
        language(c);
        // V8: resources
        if (facts.budgetMb() > 0 && m.memoryMb() > facts.budgetMb()) {
            String words = label + ": needs " + m.memoryMb() + " MB; " + facts.budgetMb() + " MB in the module budget";
            if (facts.strictResources()) {
                throw new ModuleRefusedException("V8", words);
            }
            notes.add("warning: " + words);
        }
        return notes;
    }

    private static String name(String range) {
        return switch (range) {
            case "kernel" -> "kernel API";
            case "plugin-api" -> "console plugin API";
            case "elements" -> "Elements API";
            case "contracts" -> "contract format";
            default -> range;
        };
    }

    /** Each {@code engines.python} row has its class, its descriptor and its settings in the package, and no descriptor is there that no row names. */
    static void pythonEngines(ModuleCandidate c, List<String> files) {
        DmodManifest m = c.manifest();
        java.util.Set<String> want = new java.util.HashSet<>();
        for (DmodManifest.PythonEngine e : m.pythonEngines()) {
            String descriptor = "engines/descriptors/" + e.id() + ".engine.yaml";
            want.add(descriptor);
            if (!files.contains(descriptor)) {
                throw new ModuleRefusedException("V1", m.label() + ": `engines.python` names " + e.id() + ", whose descriptor " + descriptor + " is not in the package");
            }
            if (!files.contains("engines/" + e.id() + ".yaml")) {
                throw new ModuleRefusedException("V1", m.label() + ": `engines.python` names " + e.id() + ", whose settings engines/" + e.id() + ".yaml are not in the package");
            }
            Object id = c.yaml(descriptor, "V1").get("id");
            if (!e.id().equals(id)) {
                throw new ModuleRefusedException("V1", m.label() + ": " + descriptor + " declares the id " + id);
            }
            String wrong = m.python().orElseThrow().entryProblem(c.dir(), e.entry());
            if (wrong != null) {
                throw new ModuleRefusedException("V2", m.label() + ": " + wrong);
            }
        }
        for (String f : files) {
            if (f.startsWith("engines/descriptors/") && !want.contains(f)) {
                throw new ModuleRefusedException("V1", m.label() + ": " + f + " is in the package but no row of `engines.python` in module.yaml names it");
            }
        }
    }

    /** Section 3.1: no executables; jars only under java/; no kernel-API classes in them; native code only when declared and allowed. */
    private void packageRules(ModuleCandidate c, List<String> notes) {
        DmodManifest m = c.manifest();
        String label = m.label();
        List<String> files;
        try {
            files = Dmod.files(c.dir());
        } catch (IOException e) {
            throw new ModuleRefusedException("V2", label + ": the module folder does not read", e);
        }
        for (String f : files) {
            String lower = f.toLowerCase(Locale.ROOT);
            for (String x : EXECUTABLES) {
                if (lower.endsWith(x)) {
                    throw new ModuleRefusedException("V2", label + ": " + f + " is an executable; a module runs on Java and the kernel's Python only");
                }
            }
        }
        for (String f : m.cliFiles()) {                      // the command-line files the module declares (cli:) are in the package, under cli/
            Path p = c.dir().resolve(f).normalize();
            if (!f.startsWith("cli/") || !f.endsWith(".py") || !p.startsWith(c.dir()) || !Files.isRegularFile(p)) {
                throw new ModuleRefusedException("V2", label + ": cli names " + f + ", which is not a .py file under cli/ in the package");
            }
        }
        m.python().ifPresent(py -> {
            List<String> bad = py.problems(c.dir());
            if (!bad.isEmpty()) {
                throw new ModuleRefusedException("V2", label + ": " + String.join("; ", bad));
            }
        });
        m.python().ifPresent(py -> {
            String both = py.bothWays(label, files);
            if (both != null) {
                throw new ModuleRefusedException("V1", both);
            }
        });
        appFolders(label, m.apps(), files);
        List<String> engineJars = m.engineJars();
        for (String f : files) {
            if (f.startsWith("engines/") && f.indexOf('/', 8) < 0 && f.toLowerCase(Locale.ROOT).endsWith(".jar") && !engineJars.contains(f.substring(8))) {
                throw new ModuleRefusedException("V1", label + ": " + f + " is in the package but module.yaml does not name it (`engines: {jars: [" + f.substring(8) + "]}`)");
            }
        }
        for (String j : engineJars) {
            if (!Files.isRegularFile(c.dir().resolve("engines").resolve(j).normalize())) {
                throw new ModuleRefusedException("V1", label + ": `engines.jars` names " + j + ", which is not in engines/");
            }
        }
        pythonEngines(c, files);
        List<String> jars = m.java() == null ? List.of() : m.java().classPath();
        for (String f : files) {
            if ((f.startsWith("java/") || f.startsWith("lib/")) && f.toLowerCase(Locale.ROOT).endsWith(".jar") && !jars.contains(f)) {
                throw new ModuleRefusedException("V1", label + ": " + f + " is in the package but module.yaml does not name it (java.jars for the "
                        + "module's own jars under java/, java.lib for third-party ones under lib/)");
            }
        }
        for (String j : jars) {
            Path p = c.dir().resolve(j).normalize();
            if (!p.startsWith(c.dir()) || !Files.isRegularFile(p)) {
                throw new ModuleRefusedException("V1", label + ": " + (j.startsWith("lib/") ? "java.lib names " + j.substring(4) + ", which is not in lib/"
                        : "java.jars names " + j.substring(5) + ", which is not in java/"));
            }
            boolean nativeCode = false;
            try (ZipFile z = new ZipFile(p.toFile())) {
                for (Enumeration<? extends ZipEntry> en = z.entries(); en.hasMoreElements(); ) {
                    String n = en.nextElement().getName();
                    if (n.startsWith(KERNEL_API_PATH) || n.startsWith("com/ash/drishtiplatform/api/")) {
                        throw new ModuleRefusedException("V2", label + ": " + j + " bundles kernel API classes (" + n
                                + "); the kernel provides them");
                    }
                    String ln = n.toLowerCase(Locale.ROOT);
                    nativeCode |= ln.endsWith(".so") || ln.endsWith(".dll") || ln.endsWith(".dylib") || ln.endsWith(".jnilib");
                }
            } catch (IOException e) {
                throw new ModuleRefusedException("V2", label + ": " + j + " is not a jar", e);
            }
            if (nativeCode && !m.java().nativeCode()) {
                throw new ModuleRefusedException("V2", label + ": " + j + " bundles native code but module.yaml does not declare java.native");
            }
            if (nativeCode && !facts.allowNative()) {
                throw new ModuleRefusedException("V2", label + ": " + j + " bundles native code, which this site forbids");
            }
        }
    }

    /** {@code language:} says what the package really holds (python part, java part, neither). */
    /**
     * The promoted applications ({@code apps:}): each name has its folder {@code apps/<name>/} with the application document and its lock, and
     * every folder under {@code apps/} is named. The application itself (its files, its lock against the installed contracts) is judged by the
     * GenUI capability when it serves it: a refused application never refuses the module.
     */
    static void appFolders(String label, List<String> apps, List<String> files) {
        for (String a : apps) {
            for (String need : List.of("apps/" + a + "/" + a + ".app.yaml", "apps/" + a + "/app.lock", "apps/" + a + "/review.json")) {
                if (!files.contains(need)) {
                    throw new ModuleRefusedException("V1", label + ": `apps` names " + a + ", but " + need + " is not in the package");
                }
            }
        }
        for (String f : files) {
            if (f.startsWith("apps/")) {
                int slash = f.indexOf('/', 5);
                String name = slash < 0 ? f.substring(5) : f.substring(5, slash);
                if (slash < 0 || !apps.contains(name)) {
                    throw new ModuleRefusedException("V1", label + ": " + f + " is in the package but module.yaml does not name it (`apps: [" + name + "]`)");
                }
            }
        }
    }

    static void language(ModuleCandidate c) {
        DmodManifest m = c.manifest();
        if (m.language() != null && !m.language().equals(m.languageOfPackage())) {
            throw new ModuleRefusedException("V1", m.label() + ": `language: " + m.language() + "` but the package holds "
                    + ("none".equals(m.languageOfPackage()) ? "no code (no java: or python: part)" : m.languageOfPackage() + " code"));
        }
    }

    /** V7: the needs file parses; every need names a kind and a readable contract range; with known kinds, a required need is satisfiable. */
    private void dataNeeds(ModuleCandidate c) {
        DmodManifest m = c.manifest();
        Map<String, Object> data = DmodManifest.map(m.section("data"));
        String file = DmodManifest.str(data.get("needs"));
        if (file == null) {
            return;
        }
        Object needs = c.yaml(file, "V7").get("needs");
        if (!(needs instanceof List<?> list)) {
            throw new ModuleRefusedException("V7", m.label() + ": " + file + " has no `needs:` list");
        }
        Set<String> provided = new java.util.HashSet<>();
        m.kinds().values().forEach(provided::addAll);
        for (Object o : list) {
            Map<String, Object> n = DmodManifest.map(o);
            String kind = DmodManifest.str(n.get("kind"));
            if (kind == null) {
                throw new ModuleRefusedException("V7", m.label() + ": " + file + ": a need without a kind");
            }
            String contract = DmodManifest.str(n.get("contract"));
            try {
                VersionRange.parse(contract);
            } catch (IllegalArgumentException e) {
                throw new ModuleRefusedException("V7", m.label() + ": " + file + ": the contract range of " + kind + " does not read (" + contract + ")");
            }
            boolean optional = Boolean.TRUE.equals(n.get("optional")) || "false".equals(DmodManifest.str(n.get("required")));
            if (facts.knownKinds() != null && !optional && !provided.contains(kind) && !facts.knownKinds().contains(kind)) {
                throw new ModuleRefusedException("V7", m.label() + ": needs kind " + kind + ", which no module or the kernel provides");
            }
        }
    }
}
