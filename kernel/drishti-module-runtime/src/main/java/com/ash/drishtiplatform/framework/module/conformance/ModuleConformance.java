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
package com.ash.drishtiplatform.framework.module.conformance;

import com.ash.drishtiplatform.framework.module.runtime.DeclaredDoors;
import com.ash.drishtiplatform.framework.module.runtime.Dmod;
import com.ash.drishtiplatform.framework.module.runtime.FirstParty;
import com.ash.drishtiplatform.framework.module.runtime.ModuleCandidate;
import com.ash.drishtiplatform.framework.module.runtime.ModuleFolder;
import com.ash.drishtiplatform.framework.module.runtime.ModuleHost;
import com.ash.drishtiplatform.framework.module.runtime.ModuleRefusedException;
import com.ash.drishtiplatform.framework.module.runtime.DmodManifest;
import com.ash.drishtiplatform.framework.module.runtime.KernelFacts;
import com.ash.drishtiplatform.framework.module.runtime.ModuleHealth;
import com.ash.drishtiplatform.framework.module.runtime.ModuleRuntime;
import com.ash.drishtiplatform.framework.module.runtime.RouteTable;
import com.ash.drishtiplatform.framework.module.runtime.VersionRange;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The conformance suite of section 8.6: nineteen checks, C1 to C19, run on a packed {@code .dmod} (and, for C10, the project's sources).
 * C1-C10, C12 and C15 read the files; C11, C13 and C14 load the module into the module runtime (load, route, unload). Every failure is a sentence
 * that names the file and says what to do. Signing (and the publisher key's refusal of a module that has not passed) comes in release j.
 */
public final class ModuleConformance {

    /** A check's outcome. */
    public enum Status { PASS, FAIL }

    /** One check: its id (C1-C19), its title, its outcome and the problems in plain words. */
    public record Check(String id, String title, Status status, List<String> problems) {

        /** One line for the build log. */
        public String line() {
            return id + " " + title + ": " + (status == Status.PASS ? "passed" : "FAILED\n    - " + String.join("\n    - ", problems));
        }
    }

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());
    private static final String KERNEL = "com/ash/drishtiplatform/framework/";
    private static final String KERNEL_API = "com/ash/drishtiplatform/api/kernel/";
    /** The entity types the kernel API's signatures use (EntityRef, EntityDocument, AsOf): part of the kernel API. */
    private static final String ENTITY_API = "com/ash/drishtiplatform/api/";
    private static final Set<String> TEXT = Set.of("yaml", "yml", "md", "html", "js", "css", "json", "txt", "py", "jsonl", "csv", "properties");
    private static final Pattern BESPOKE = Pattern.compile("<(table|canvas|svg)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern JS_IMPORT = Pattern.compile("(?:import\\s[^'\"]*?from\\s*|import\\s*\\(?\\s*)['\"]([^'\"]+)['\"]");
    private static final Pattern COLOUR = Pattern.compile("#[0-9a-fA-F]{3,8}\\b|\\b(?:rgba?|hsla?)\\s*\\(|!important|"
            + ":\\s*[^;{}]*\\b(?:red|green|blue|black|white|gray|grey|orange|yellow|purple|pink|brown|navy|teal|silver)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern INLINE_SCRIPT = Pattern.compile("<script(?![^>]*\\bsrc=)[^>]*>\\s*\\S", Pattern.CASE_INSENSITIVE);
    private static final Pattern UNSAFE = Pattern.compile("\\son[a-z]+\\s*=|javascript:|\\beval\\s*\\(|new\\s+Function\\s*\\(|"
            + "(?:src|href)\\s*=\\s*['\"]?https?://", Pattern.CASE_INSENSITIVE);
    private static final Pattern SECRET = Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----|\\bAKIA[0-9A-Z]{16}\\b|\\bjdbc:");
    private static final Pattern CONNECTOR_KEY = Pattern.compile(
            "(?:^|[\\s{,])(?:plugin|connector|connectors|bootstrap-servers|password|secret|token|api-key)\\s*:", Pattern.MULTILINE);
    private static final Pattern MD_LINK = Pattern.compile("!?\\[[^\\]]*\\]\\(([^)\\s#]+)(?:#[^)]*)?\\)");
    private static final Set<String> MUTABLE = Set.of("Ljava/util/Map;", "Ljava/util/HashMap;", "Ljava/util/List;", "Ljava/util/ArrayList;",
            "Ljava/util/Set;", "Ljava/util/HashSet;", "Ljava/util/concurrent/ConcurrentHashMap;", "Ljava/util/concurrent/ConcurrentMap;",
            "Ljava/util/LinkedHashMap;", "Ljava/util/TreeMap;", "Ljava/util/Deque;", "Ljava/util/ArrayDeque;", "Ljava/util/Queue;");

    private ModuleConformance() {
    }

    /**
     * Runs C1-C19 on a package. {@code project} is the module project's folder (C10 reads its Java sources; null: only the package's
     * scripts and styles are read); {@code work} an empty folder for the runtime's checks.
     */
    public static List<Check> run(Path dmod, Path project, Path work) {
        return run(dmod, project, work, KernelFacts.ofKernel());
    }

    /**
     * Runs C1-C19 for a kernel: its build and first-party list decide whether a kernel-internals allowance is honoured (C1) and the
     * runtime checks load the module as that kernel would.
     */
    public static List<Check> run(Path dmod, Path project, Path work, KernelFacts facts) {
        return run(dmod, project, work, facts, List.of());
    }

    /** As above, with the packages of the modules it requires installed beside it for the runtime checks ({@code --with}). */
    public static List<Check> run(Path dmod, Path project, Path work, KernelFacts facts, List<Path> with) {
        return run(dmod, project, work, facts, with, List.of());
    }

    /**
     * As above, with the folders the required modules are looked for in ({@code --modules-path}: the list form of the modules-home setting;
     * each folder's {@code .dmod} files, those one folder down, and those in a {@code target/dmod} there). A required module found in none of
     * {@code with}, {@code modulesPath} and the package's own folder is a failure that names it.
     */
    public static List<Check> run(Path dmod, Path project, Path work, KernelFacts facts, List<Path> with, List<Path> modulesPath) {
        Path dir;
        DmodManifest m;
        try {
            dir = work.resolve("unpacked");
            ModuleFolder.delete(dir);
            Dmod.unpack(dmod, dir);
            m = ModuleFolder.manifest(dir);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        List<String> files = files(dir);
        List<Check> out = new ArrayList<>();
        out.add(check("C1", "No kernel internals", noKernelInternals(dir, m, facts)));
        out.add(check("C2", "No bespoke UI", noBespokeUi(dir, files)));
        out.add(check("C3", "Theme tokens only", themeTokens(dir, files)));
        out.add(check("C4", "drishti_ asset prefix", assetPrefix(files)));
        out.add(check("C5", "CSP-clean", cspClean(dir, files)));
        out.add(check("C6", "Routes namespaced", routesNamespaced(dir, m, files)));
        out.add(check("C7", "Help, guide, tutorial present", docsPresent(dir, m, files)));
        out.add(check("C8", "Data contracts present", contractsPresent(dir, m, files)));
        out.add(check("C9", "No secrets, no connectors, pure Python", noSecrets(dir, files, m)));
        out.add(check("C10", "Licence headers", licenceHeaders(dir, files, project)));
        out.addAll(runtimeChecks(dmod, m, work, facts, with, modulesPath, dir));
        out.add(11, check("C12", "Two people at once", twoPeople(dir, m)));
        List<ClassFiles.Info> classes = classes(dir, m);
        out.add(check("C15", "No thread of its own", threads(classes)));
        out.add(check("C16", "Leaves nothing behind", leavesNothing(classes)));
        out.add(check("C17", "Landing resolves", landing(dir, m, files, facts)));
        out.add(check("C18", "Feed refresh resolves", feedRefresh(dir, m, files)));
        out.add(check("C19", "Doors open", doors(dir, m, files)));
        return out;
    }

    /** True when every check passed. */
    public static boolean passed(List<Check> checks) {
        return checks.stream().allMatch(c -> c.status() == Status.PASS);
    }

    private static Check check(String id, String title, List<String> problems) {
        return new Check(id, title, problems.isEmpty() ? Status.PASS : Status.FAIL, List.copyOf(problems));
    }

    // ---- C1 and C12: the classes ----------------------------------------------------------------------------------------------------

    private static List<ClassFiles.Info> classes(Path dir, DmodManifest m) {
        List<ClassFiles.Info> out = new ArrayList<>();
        if (m.java() == null) {
            return out;
        }
        for (String jar : m.java().classPath()) {
            try (ZipFile z = new ZipFile(dir.resolve(jar).toFile())) {
                for (Enumeration<? extends ZipEntry> en = z.entries(); en.hasMoreElements(); ) {
                    ZipEntry e = en.nextElement();
                    if (e.getName().endsWith(".class") && !e.getName().endsWith("module-info.class")) {
                        try (InputStream in = z.getInputStream(e)) {
                            out.add(ClassFiles.read(in.readAllBytes()));
                        }
                    }
                }
            } catch (IOException e) {
                throw new UncheckedIOException(jar + " does not read", e);
            }
        }
        return out;
    }

    private static List<String> noKernelInternals(Path dir, DmodManifest m, KernelFacts facts) {
        List<String> allowance;
        try {
            allowance = FirstParty.allowance(m, facts.firstParty().origin(m, dir), facts.kernelBuild());
        } catch (ModuleRefusedException e) {
            return List.of(e.getMessage());
        }
        List<ClassFiles.Info> classes = classes(dir, m);
        Set<String> own = new TreeSet<>();
        classes.forEach(c -> own.add(pkg(c.name())));
        List<String> out = new ArrayList<>();
        for (ClassFiles.Info c : classes) {
            for (String t : c.types()) {
                if (t.startsWith(KERNEL) && !t.startsWith(KERNEL_API) && !t.startsWith(ENTITY_API) && !own.contains(pkg(t))
                        && !FirstParty.allowed(allowance, t.replace('/', '.'))) {
                    out.add(c.name().replace('/', '.') + " uses " + t.replace('/', '.') + ", a kernel internal: a module may use only "
                            + "drishti-kernel-api (com.ash.drishtiplatform.api.kernel) and its own classes" + (allowance.isEmpty() ? ""
                            : ", and this one its declared kernel-internals allowance"));
                }
            }
        }
        return out;
    }

    /** What a module's class may not refer to: its threads come from {@code ModuleExecutors} (the kernel's named, bounded, stopped executors). */
    private static final List<String> THREAD_MAKERS = List.of("java/lang/Thread.<init>", "java/lang/Thread.ofPlatform", "java/lang/Thread.ofVirtual",
            "java/lang/Thread.startVirtualThread", "java/util/concurrent/ForkJoinPool.commonPool");

    /** C15: a class that makes a thread itself (finding naming the class and the reference); the threads are the kernel's. */
    static List<String> threads(List<ClassFiles.Info> classes) {
        List<String> out = new ArrayList<>();
        for (ClassFiles.Info c : classes) {
            for (String ref : c.members()) {
                String what = null;
                if (THREAD_MAKERS.contains(ref)) {
                    what = ref.substring(ref.lastIndexOf('/') + 1);
                } else if (ref.startsWith("java/util/concurrent/Executors.")) {
                    what = "Executors." + ref.substring(ref.indexOf('.') + 1);
                } else if (ref.endsWith(".parallelStream")) {
                    what = "parallelStream";
                }
                if (what != null) {
                    out.add(c.name().replace('/', '.') + " refers to " + what + ": a module makes no thread of its own; take named executors from "
                            + "com.ash.drishtiplatform.api.kernel.services.ModuleExecutors (a bean of its context)");
                }
            }
        }
        return out;
    }

    /** What a module's class may not reach: something the JVM keeps after its class loader is dropped (it would hold the loader's classes). */
    private static final Map<String, String> LEAVES = Map.of(
            "java/lang/Runtime.addShutdownHook", "a shutdown hook (it outlives the module)",
            "java/sql/DriverManager.registerDriver", "a JDBC driver registration (the driver manager keeps it)",
            "java/lang/System.setProperty", "a JVM-wide system property",
            "java/lang/System.setProperties", "the JVM-wide system properties",
            "javax/management/MBeanServer.registerMBean", "an MBean registration",
            "java/lang/management/ManagementFactory.getPlatformMBeanServer", "the platform MBean server");

    /**
     * C16: a class that parks something in a JDK-wide place leaks its class loader when the module is removed: a shutdown hook, a JDBC
     * driver, a system property, an MBean, java.util.logging (its handlers and levels), or a {@code ThreadLocal} that is set and never removed.
     */
    static List<String> leavesNothing(List<ClassFiles.Info> classes) {
        List<String> out = new ArrayList<>();
        for (ClassFiles.Info c : classes) {
            String cls = c.name().replace('/', '.');
            boolean tlSet = false;
            boolean tlRemove = false;
            boolean logging = false;
            for (String ref : c.members()) {
                String what = LEAVES.get(ref);
                if (what != null) {
                    out.add(cls + " refers to " + ref.substring(ref.lastIndexOf('/') + 1) + ": " + what + "; a module leaves nothing behind in the JVM "
                            + "(its class loader could not be freed): keep the state in beans of its context, which the kernel closes");
                }
                tlSet |= ref.equals("java/lang/ThreadLocal.set") || ref.equals("java/lang/ThreadLocal.withInitial")
                        || ref.equals("java/lang/InheritableThreadLocal.set");
                tlRemove |= ref.equals("java/lang/ThreadLocal.remove") || ref.equals("java/lang/InheritableThreadLocal.remove");
                logging |= ref.startsWith("java/util/logging/");
            }
            if (tlSet && !tlRemove) {
                out.add(cls + " sets a ThreadLocal and never removes it: the kernel's threads would keep the module's classes; call remove() in a finally");
            }
            if (logging) {
                out.add(cls + " uses java.util.logging, whose handlers and levels the JVM keeps: log through SLF4J, as the kernel does");
            }
        }
        return out;
    }

    private static final Pattern LANDING = Pattern.compile("(home|route|sutra):(.+)");

    /**
     * C17: {@code landing:} names something of the module's own package: {@code home:<id>} a Home it ships (its {@code home:} section, or
     * {@code homes/<id>.home.yaml}), {@code route:<id>} a route of its console plugin, {@code sutra:<kind>} a kind it provides. Pointing into
     * another module or the kernel, or at nothing, is a finding. From the kernel API 1.0 a manifest with none is a finding.
     */
    static List<String> landing(Path dir, DmodManifest m, List<String> files, KernelFacts facts) {
        String landing = m.landing();
        if (landing == null) {
            String api = facts.versions().get("kernel");
            return api != null && VersionRange.parse(">=1.0").contains(api)
                    ? List.of("module.yaml has no `landing:`: every module has a landing page (landing: \"home:" + m.id() + "\")") : List.of();
        }
        Matcher t = LANDING.matcher(landing);
        if (!t.matches()) {
            return List.of("module.yaml: `landing: " + landing + "` is home:<id>, route:<id> or sutra:<kind>");
        }
        String id = t.group(2);
        switch (t.group(1)) {
            case "home" -> {
                Map<String, Object> home = map(m.section("home"));
                String file = str(home.get("file"));
                boolean declared = id.equals(str(home.get("home"))) && file != null && files.contains(file);
                if (!declared && !files.contains("homes/" + id + ".home.yaml")) {
                    return List.of("module.yaml: `landing: " + landing + "`: the package has no Home " + id + " (a `home:` section naming homes/<file>, or homes/"
                            + id + ".home.yaml); a landing points into the module's own package, never into another module or the kernel");
                }
            }
            case "route" -> {
                String plugin = str(map(m.console()).get("plugin"));
                boolean found = false;
                if (plugin != null && files.contains(plugin)) {
                    Object routes = yaml(dir, plugin).get("routes");
                    found = routes instanceof List<?> l && l.stream().anyMatch(r -> id.equals(str(map(r).get("id"))));
                }
                if (!found) {
                    return List.of("module.yaml: `landing: " + landing + "`: its console plugin (" + plugin + ") has no route " + id);
                }
            }
            default -> {
                if (m.kinds().values().stream().noneMatch(k -> k.contains(id))) {
                    return List.of("module.yaml: `landing: " + landing + "`: the module provides no kind " + id + " (provides.kinds)");
                }
            }
        }
        return List.of();
    }

    /**
     * C19 (static half of the module doors check): every door the package declares has an address ({@link DeclaredDoors}: the landing, the Home,
     * each lens, menu entry, card, word and playground), no two menu entries (or cards) share a label, and a menu entry or card to a record
     * says {@code open: first|latest} rather than a literal id; a literal id is right only with {@code sample: true}, and then the module's
     * shipped data ({@code data/}) holds it.
     */
    static List<String> doors(Path dir, DmodManifest m, List<String> files) {
        ModuleCandidate c = new ModuleCandidate(m, dir, null);
        List<String> out = new ArrayList<>(DeclaredDoors.sharedLabels(c));   // refused here; still opens at run time for released packages
        for (DeclaredDoors.Door d : DeclaredDoors.of(c)) {
            if (d.missing()) {
                out.add(d.kind() + " " + d.id() + ": " + d.problem() + (d.fix() == null ? "" : " (" + d.fix() + ")"));
            } else if (d.literal() != null && !d.sample()) {
                out.add(d.kind() + " " + d.id() + ": opens the record " + d.literal() + " by a literal id, right only for the sample data of one day: write `open: first`"
                        + " or `open: latest` (the server picks the record), or mark it `sample: true`");
            } else if (d.literal() != null && !inSampleData(dir, files, d.literal())) {
                out.add(d.kind() + " " + d.id() + ": `sample: true`, but the module's data/ holds no record " + d.literal());
            }
        }
        return out;
    }

    /** Whether a text or gzip file under {@code data/} holds {@code id} (the sample data a {@code sample: true} entry points into). */
    private static boolean inSampleData(Path dir, List<String> files, String id) {
        byte[] want = id.getBytes(StandardCharsets.UTF_8);
        for (String f : files) {
            if (!f.startsWith("data/")) {
                continue;
            }
            try (InputStream raw = Files.newInputStream(dir.resolve(f));
                    InputStream in = f.endsWith(".gz") ? new java.util.zip.GZIPInputStream(raw) : raw) {
                if (contains(in.readNBytes(64 << 20), want)) {
                    return true;
                }
            } catch (IOException e) {
                // a file that does not read holds nothing
            }
        }
        return false;
    }

    private static boolean contains(byte[] hay, byte[] needle) {
        outer:
        for (int i = 0; i + needle.length <= hay.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (hay[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    /**
     * C18: {@code feeds.refresh} (when the module has one) names kinds the module provides ({@code provides.kinds}) and an engine of this package
     * produces ({@code functions.yaml} {@code engines[].kind}, Java or Python); a module with a refresh and no engine is a finding. The time
     * and the other keys are V1's, at the read.
     */
    static List<String> feedRefresh(Path dir, DmodManifest m, List<String> files) {
        DmodManifest.FeedRefresh r = m.feedRefresh();
        if (r == null) {
            return List.of();
        }
        List<String> produced = new ArrayList<>();
        if (files.contains("functions.yaml")) {
            Object rows = yaml(dir, "functions.yaml").get("engines");
            if (rows instanceof List<?> l) {
                l.forEach(e -> {
                    String k = str(map(e).get("kind"));
                    if (k != null) {
                        produced.add(k);
                    }
                });
            }
        }
        if (produced.isEmpty()) {
            return List.of("module.yaml: `feeds.refresh` recomputes the module's computed kinds, and this package has no engine producing one "
                    + "(functions.yaml `engines:` rows with a `kind`); remove `feeds.refresh` or add the engines");
        }
        List<String> out = new ArrayList<>();
        java.util.Set<String> provided = new java.util.LinkedHashSet<>();
        m.kinds().values().forEach(provided::addAll);
        for (String k : r.kinds()) {
            if (!provided.contains(k)) {
                out.add("module.yaml: `feeds.refresh.kinds` names " + k + ", which the module does not provide (provides.kinds)");
            } else if (!produced.contains(k)) {
                out.add("module.yaml: `feeds.refresh.kinds` names " + k + ", which no engine of this package produces (functions.yaml engines)");
            }
        }
        return out;
    }

    private static List<String> twoPeople(Path dir, DmodManifest m) {
        List<String> out = new ArrayList<>();
        for (ClassFiles.Info c : classes(dir, m)) {
            for (ClassFiles.StaticField f : c.statics()) {
                if (!f.engineWide() && (!f.isFinal() || (MUTABLE.contains(f.descriptor()) && !f.unmodifiable()))) {
                    out.add(c.name().replace('/', '.') + "." + f.name() + " is " + (f.isFinal() ? "a static collection" : "a static field that is "
                            + "not final") + ": every person using the module at once would share it; keep a person's data in the request "
                            + "or in a bean the kernel scopes, make constants final and unmodifiable (List.of, Map.copyOf, Collections.unmodifiableMap), "
                            + "and mark state that is one value for the whole engine @EngineWide with the reason");
                }
            }
        }
        return out;
    }

    private static String pkg(String internalName) {
        int i = internalName.lastIndexOf('/');
        return i < 0 ? "" : internalName.substring(0, i);
    }

    // ---- C2 to C10: the files --------------------------------------------------------------------------------------------------------

    private static List<String> noBespokeUi(Path dir, List<String> files) {
        List<String> out = new ArrayList<>();
        for (String f : files) {
            if (!f.startsWith("console/") && !f.startsWith("elements/")) {
                continue;
            }
            String text = text(dir, f);
            if (f.endsWith(".html") && BESPOKE.matcher(text).find()) {
                out.add(f + " draws its own " + group(BESPOKE, text) + ": use the kernel's layouts and the Elements macros (grid, chart) "
                        + "instead of hand-made widgets");
            }
            if (f.endsWith(".js")) {
                Matcher i = JS_IMPORT.matcher(text);
                while (i.find()) {
                    String spec = i.group(1);
                    if (!spec.startsWith("@drishti/elements-") && !spec.startsWith("./") && !spec.startsWith("../")) {
                        out.add(f + " imports " + spec + ": a module's scripts import only the Elements public entry points "
                                + "(@drishti/elements-*) and its own files");
                    }
                }
            }
        }
        return out;
    }

    private static List<String> themeTokens(Path dir, List<String> files) {
        List<String> out = new ArrayList<>();
        for (String f : files) {
            if (f.endsWith(".css")) {
                String css = text(dir, f).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("var\\([^)]*\\)", "var()");
                Matcher c = COLOUR.matcher(css);
                if (c.find()) {
                    out.add(f + " has " + c.group().trim() + ": colours, spacing, fonts and radii come from the theme tokens (var(--...)), "
                            + "and nothing overrides the kernel's classes with !important");
                }
            }
        }
        return out;
    }

    private static List<String> assetPrefix(List<String> files) {
        List<String> out = new ArrayList<>();
        for (String f : files) {
            boolean asset = f.startsWith("console/static/") || f.startsWith("elements/");
            if (!asset) {
                continue;
            }
            String name = f.substring(f.lastIndexOf('/') + 1);
            if (f.contains("/vendor/")) {
                out.add(f + " is a vendored library: a module brings none (the console's vendored set serves every module)");
            } else if (!name.startsWith("drishti_") && !"README.md".equals(name)) {
                out.add(f + " must be named drishti_" + name + " (every static file and Elements file of ours starts with drishti_)");
            }
        }
        return out;
    }

    private static List<String> cspClean(Path dir, List<String> files) {
        List<String> out = new ArrayList<>();
        for (String f : files) {
            if (f.endsWith(".html") || f.endsWith(".js")) {
                String text = text(dir, f);
                if (f.endsWith(".html") && INLINE_SCRIPT.matcher(text).find()) {
                    out.add(f + " has an inline <script>: put the script in a drishti_ file under console/static/ (the console's CSP "
                            + "refuses inline scripts)");
                }
                Matcher u = UNSAFE.matcher(text);
                if (u.find()) {
                    out.add(f + " has " + u.group().trim() + ": no on*= handlers, javascript: URLs, eval, new Function or remote origins "
                            + "(the console's CSP refuses them)");
                }
            }
        }
        return out;
    }

    private static List<String> routesNamespaced(Path dir, DmodManifest m, List<String> files) {
        List<String> out = new ArrayList<>();
        for (String f : files) {
            if (f.startsWith("console/") && (f.endsWith(".jar") || f.endsWith(".class"))) {
                out.add(f + ": a module's console part holds no code that registers routes; declare every route in plugin.yaml");
            }
        }
        String plugin = str(m.console() == null ? null : m.console().get("plugin"));
        if (plugin == null) {
            return out;
        }
        Map<String, Object> p = yaml(dir, plugin);
        if (!"2".equals(String.valueOf(p.get("format")))) {
            out.add(plugin + " must be format: 2 (routes declared, under /m/" + m.id() + "/)");
        }
        Set<String> ids = new TreeSet<>();
        if (p.get("routes") instanceof List<?> routes) {
            for (Object o : routes) {
                Map<String, Object> r = map(o);
                String id = str(r.get("id"));
                String path = str(r.get("path"));
                if (id == null || !ids.add(id)) {
                    out.add(plugin + ": every route needs an id of its own (" + id + ")");
                }
                if (path == null || !path.startsWith("/") || path.contains("..") || path.startsWith("/m/")) {
                    out.add(plugin + ": route " + id + " has path " + path + "; give the path inside the module (it is served under /m/"
                            + m.id() + "/)");
                }
                String page = str(r.get("page"));
                if (page != null && !Files.isRegularFile(dir.resolve(Path.of(plugin).getParent() == null ? "" : Path.of(plugin).getParent().toString())
                        .resolve("pages").resolve(page))) {
                    out.add(plugin + ": route " + id + " shows page " + page + ", which is not in console/pages/");
                }
            }
        }
        return out;
    }

    private static List<String> docsPresent(Path dir, DmodManifest m, List<String> files) {
        List<String> out = new ArrayList<>();
        Map<String, Object> docs = map(m.section("docs"));
        String readme = str(docs.getOrDefault("readme", "docs/README.md"));
        if (!files.contains(readme)) {
            out.add(readme + " is missing: every module has a README with front matter (the README standard)");
        } else if (!text(dir, readme).startsWith("---")) {
            out.add(readme + " has no front matter (start it with --- and the module's title, domain and summary)");
        }
        String help = str(docs.get("help"));
        if (help == null || !files.contains(help)) {
            out.add("module.yaml docs.help names no Help file in the package (" + help + "): give the module's Help section");
        }
        for (String kind : List.of("guides", "tutorials")) {
            List<String> named = strings(docs.get(kind));
            if (named.isEmpty()) {
                out.add("module.yaml docs." + kind + " is empty: one guide and one tutorial per feature (the docs rule)");
            }
            for (String f : named) {
                if (!files.contains(f)) {
                    out.add("docs." + kind + " names " + f + ", which is not in the package");
                }
            }
        }
        for (String f : files) {
            if (f.startsWith("docs/") && f.endsWith(".md")) {
                Matcher l = MD_LINK.matcher(text(dir, f));
                while (l.find()) {
                    String target = l.group(1);
                    if (!target.contains("://") && !target.startsWith("mailto:")
                            && !Files.exists(dir.resolve(f).getParent().resolve(target).normalize())) {
                        out.add(f + " links to " + target + ", which is not in the package");
                    }
                }
            }
        }
        return out;
    }

    private static List<String> contractsPresent(Path dir, DmodManifest m, List<String> files) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, List<String>> e : m.kinds().entrySet()) {
            for (String kind : e.getValue()) {
                String f = "packs/" + e.getKey() + "/contracts/" + kind + ".yaml";
                String named = "packs/" + e.getKey() + "/contracts/" + kind + ".contract.yaml";   // a pack's own contract file (docs/contracts)
                if (!files.contains(f) && files.contains(named)) {
                    f = named;
                }
                if (!files.contains(f)) {
                    out.add("kind " + kind + " has no contract: write " + f + " (contract-format: 1, a binding-hint, no storage)");
                    continue;
                }
                Map<String, Object> c = yaml(dir, f);
                boolean packContract = kind.equals(str(c.get("kind"))) && c.get("version") != null;   // the pack's contract format, kind and version
                if (!"1".equals(String.valueOf(c.get("contract-format"))) && !packContract) {
                    out.add(f + " must say contract-format: 1 (or be the pack's contract of kind " + kind + " with its version)");
                }
                if (c.get("binding-hint") == null) {
                    out.add(f + " has no binding-hint: (tell the data administrator what usually serves this kind)");
                }
                if (c.containsKey("storage")) {
                    out.add(f + " names storage: a module declares what it needs, the site binds where it lives (config/bindings.yaml)");
                }
            }
        }
        String needs = str(map(m.section("data")).get("needs"));
        if (needs != null && files.contains(needs) && yaml(dir, needs).get("needs") instanceof List<?> list) {
            for (Object o : list) {
                if (str(map(o).get("contract")) == null) {
                    out.add(needs + ": need " + map(o).get("kind") + " names no contract range (e.g. contract: \">=1.0 <2\")");
                }
            }
        }
        return out;
    }

    private static List<String> noSecrets(Path dir, List<String> files, DmodManifest m) {
        List<String> out = new ArrayList<>();
        // the module's Python (section 3.3, python:): its entry points exist, its declared requirements are vendored as pure-Python wheels
        // and nothing in it is compiled or an executable; nothing is installed from a network
        try {
            m.python().ifPresent(py -> out.addAll(py.problems(dir)));
        } catch (ModuleRefusedException e) {
            out.add(e.getMessage());
        }
        // a source module's connector templates (module.yaml connectors: {folder}): connectors are allowed there, but every host, user and
        // secret is the site's: a ${...} placeholder, never a value
        String folder = str(map(m.section("connectors")).get("folder"));
        String templates = folder == null ? null : folder.endsWith("/") ? folder : folder + "/";
        // a pack carries the same two as a source module, by the pack's own rules: its examples to copy (packs/<pack>/connectors/examples/,
        // as ModuleTemplates reads them) and the inbox rules its manifest names (pack.yaml dataload:)
        Set<String> rules = new TreeSet<>();
        String dataload = str(m.section("dataload"));
        if (dataload != null) {
            rules.add(dataload);
        }
        for (String f : files) {
            if (PACK_MANIFEST.matcher(f).matches()) {
                try {
                    String r = str(yaml(dir, f).get("dataload"));
                    if (r != null) {
                        rules.add(f.substring(0, f.lastIndexOf('/') + 1) + r);
                    }
                } catch (IllegalArgumentException e) {
                    // a manifest that does not read as YAML is reported below (packManifest)
                }
            }
        }
        for (String f : files) {
            if (!isText(f) || f.startsWith("META-INF/")) {
                continue;
            }
            String text = text(dir, f);
            boolean example = PACK_EXAMPLE.matcher(f).matches();
            if ((example || templates != null && f.startsWith(templates)) && (f.endsWith(".yaml") || f.endsWith(".yml"))) {
                Matcher t = SECRET.matcher(text);
                if (t.find()) {
                    out.add(f + " has \"" + t.group().trim() + "\": a connector template keeps no secret; the site's secret store does");
                }
                out.addAll(templateValues(dir, f));
                continue;
            }
            Matcher s = SECRET.matcher(text);
            if (PACK_MANIFEST.matcher(f).matches()) {
                // a pack's connector templates (pack.yaml connectors:) travel with it, as a source module's connectors/ do: the read-only
                // templates the site's files are merged over (KERNEL_AND_MODULES.md section 18.5); every host, user and secret in them is
                // a ${...} placeholder, and the rest of the manifest names no connector
                if (s.find()) {
                    out.add(f + " has \"" + s.group().trim() + "\": a connector template keeps no secret; the site's secret store does");
                }
                out.addAll(packManifest(dir, f, text));
                continue;
            }
            // the connector keys are read in YAML only, and not in module.yaml (its console.plugin names the module's plugin file): as keys of
            // the parsed document, so a sentence that says "the prices connector: off as shipped" is not one
            // a source module's connector templates and inbox rules (connectors/, dataload.yaml) name connectors by design: the site copies
            // a template to its connector folder; secrets are still refused in them
            boolean tpl = rules.contains(f);
            boolean yaml = !tpl && !DmodManifest.FILE.equals(f) && (f.endsWith(".yaml") || f.endsWith(".yml"));
            String found = s.find() ? s.group() : yaml ? connectorKey(dir, f, text) : null;
            if (found != null) {
                out.add(f + " has \"" + found.trim() + "\": a module carries no connector, host, user name, password, key or token; the "
                        + "site binds the module's kinds to its own connectors and keeps secrets in the kernel's secret store");
            }
        }
        return out;
    }

    /** Keys of a connector template whose values are the site's (hosts, users, secrets): each must be a {@code ${...}} placeholder. */
    private static final Set<String> SITE_KEYS = Set.of("bootstrap-servers", "host", "hosts", "url", "uri", "endpoint", "user", "username",
            "password", "secret", "token", "api-key");

    /** A pack's manifest inside a package ({@code packs/<pack>/pack.yaml}, or a worked example's own pack: {@code examples/<name>/pack.yaml}). */
    private static final Pattern PACK_MANIFEST = Pattern.compile("(?:packs|examples)/[^/]+/pack\\.ya?ml");

    /** A pack's connector examples to copy ({@code packs/<pack>/connectors/examples/}): connector templates, as a source module's are. */
    private static final Pattern PACK_EXAMPLE = Pattern.compile("packs/[^/]+/connectors/examples/.+");

    /** A pack manifest: its {@code connectors:} templates keep the site's values as placeholders; nothing else in it names a connector. */
    private static List<String> packManifest(Path dir, String f, String text) {
        Object doc;
        try {
            doc = YAML.readValue(java.nio.file.Files.readAllBytes(dir.resolve(f)), Object.class);
        } catch (IOException e) {
            Matcher k = CONNECTOR_KEY.matcher(text);
            return k.find() ? List.of(f + " has \"" + k.group().trim() + "\" and does not read as YAML: " + e.getMessage()) : List.of();
        }
        List<String> out = new ArrayList<>();
        if (!(doc instanceof Map<?, ?> m)) {
            return out;
        }
        Map<Object, Object> rest = new java.util.LinkedHashMap<>(m);
        Object templates = rest.remove("connectors");
        if (templates != null) {
            out.addAll(templateValues(f, templates));
        }
        String found = firstConnectorKey(rest);
        if (found != null) {
            out.add(f + " has \"" + found.trim() + "\" outside its connectors: section: a module carries no connector, host, user name, "
                    + "password, key or token but its connector templates; the site binds the module's kinds to its own connectors");
        }
        return out;
    }

    private static List<String> templateValues(Path dir, String f) {
        Object doc;
        try {
            doc = YAML.readValue(java.nio.file.Files.readAllBytes(dir.resolve(f)), Object.class);
        } catch (IOException e) {
            return List.of(f + ": the connector template does not read as YAML: " + e.getMessage());
        }
        return templateValues(f, doc);
    }

    private static List<String> templateValues(String f, Object doc) {
        List<String> out = new ArrayList<>();
        java.util.ArrayDeque<Object> todo = new java.util.ArrayDeque<>();
        todo.add(doc);
        while (!todo.isEmpty()) {
            Object o = todo.poll();
            if (o instanceof Map<?, ?> mm) {
                mm.forEach((k, v) -> {
                    if (SITE_KEYS.contains(String.valueOf(k)) && !(v instanceof String s && s.contains("${"))) {
                        out.add(f + ": `" + k + "` is the site's: write a ${...} placeholder (with a default if any), never a value");
                    }
                    if (v != null) {
                        todo.add(v);
                    }
                });
            } else if (o instanceof List<?> l) {
                l.stream().filter(java.util.Objects::nonNull).forEach(todo::add);
            }
        }
        return out;
    }

    /** The first connector key of a YAML file ({@code connector:}), read as a key of the document; unreadable YAML is read as text. */
    private static String connectorKey(Path dir, String f, String text) {
        Object doc;
        try {
            doc = YAML.readValue(java.nio.file.Files.readAllBytes(dir.resolve(f)), Object.class);
        } catch (IOException e) {
            Matcher k = CONNECTOR_KEY.matcher(text);
            return k.find() ? k.group() : null;
        }
        return firstConnectorKey(doc);
    }

    /** The first connector key of a parsed YAML document, or null. */
    private static String firstConnectorKey(Object doc) {
        java.util.ArrayDeque<Object> todo = new java.util.ArrayDeque<>();
        if (doc != null) {
            todo.add(doc);
        }
        while (!todo.isEmpty()) {
            Object o = todo.pop();
            if (o instanceof Map<?, ?> m) {
                for (Map.Entry<?, ?> e : m.entrySet()) {
                    Matcher k = CONNECTOR_KEY.matcher(" " + e.getKey() + ":");
                    if (k.find()) {
                        return k.group();
                    }
                    if (e.getValue() != null) {
                        todo.add(e.getValue());
                    }
                }
            } else if (o instanceof List<?> l) {
                l.stream().filter(java.util.Objects::nonNull).forEach(todo::add);
            }
        }
        return null;
    }

    private static List<String> licenceHeaders(Path dir, List<String> files, Path project) {
        List<String> out = new ArrayList<>();
        for (String f : files) {
            if (f.endsWith(".js") || f.endsWith(".css") || f.endsWith(".py")) {
                if (!head(text(dir, f)).contains("Copyright")) {
                    out.add(f + " has no licence header: start it with the publisher's copyright comment");
                }
            }
        }
        if (project != null) {
            List<Path> roots = new ArrayList<>(List.of(project.resolve("src/main/java"), project.resolve("src/test/java")));   // a Maven project
            if (Files.isDirectory(project.resolve("java"))) {        // a module's folder: each of its Maven projects under java/
                try (Stream<Path> s = Files.list(project.resolve("java"))) {
                    s.filter(Files::isDirectory).sorted().forEach(d -> roots.addAll(List.of(d.resolve("src/main/java"), d.resolve("src/test/java"))));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
            for (Path root : roots) {
                if (!Files.isDirectory(root)) {
                    continue;
                }
                try (Stream<Path> s = Files.walk(root)) {
                    for (Path p : s.filter(x -> x.toString().endsWith(".java")).toList()) {
                        if (!head(Files.readString(p, StandardCharsets.UTF_8)).contains("Copyright")) {
                            out.add(project.relativize(p) + " has no licence header: start it with the publisher's copyright comment");
                        }
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }
        return out;
    }

    // ---- C11, C13, C14: the module in the runtime ------------------------------------------------------------------------------

    private static List<Check> runtimeChecks(Path dmod, DmodManifest m, Path work, KernelFacts facts, List<Path> with, List<Path> modulesPath, Path dir) {
        List<String> answer = new ArrayList<>();
        List<String> off = new ArrayList<>();
        List<String> absent = new ArrayList<>();
        try {
            // C11 and C13: load, every word answers through a route; switched off, every route answers 404
            Installed set = install(dmod, m, work.resolve("run-off"), with, modulesPath);
            List<Path> modules = set.dirs();
            if (!set.missing().isEmpty()) {                       // a required module nobody offered: a failure that names it, in all three checks
                answer.addAll(set.missing());
                off.add("not run: " + set.missing().get(0));
                absent.add("not run: " + set.missing().get(0));
            }
            try (ModuleRuntime rt = runtime(facts)) {
                if (!set.missing().isEmpty()) {
                    // nothing to load: the words above say what to supply
                } else if (load(rt, modules, m, answer)) {
                    Map<String, RouteTable.Route> byWord = new LinkedHashMap<>();
                    rt.routes().snapshot().of(m.id()).forEach(r -> {
                        if (r.function() != null) {
                            byWord.put(r.function().toUpperCase(Locale.ROOT), r);
                        }
                    });
                    for (String w : commandWords(dir, m, answer)) {
                        RouteTable.Route r = byWord.get(w);
                        if (r == null) {
                            answer.add("function " + w + " has no route: give one route in plugin.yaml `function: " + w + "`");
                        } else if (status(rt, r) != 200) {
                            answer.add("function " + w + " answers " + status(rt, r) + " at " + r.path());
                        }
                    }
                    answer.addAll(workedLines(dir, m, rt));
                    ModuleRuntime.UnloadReport rep = rt.unload(m.id(), true);
                    off.addAll(rep.failures());
                    for (RouteTable.Route r : rt.routes().snapshot().of(m.id())) {
                        if (status(rt, r) != 404) {
                            off.add("switched off, " + r.path() + " answers " + status(rt, r) + " (it must answer 404)");
                        }
                    }
                    if (rt.loaded(m.id()).isPresent()) {
                        off.add("switched off, the module is still loaded");
                    }
                } else {
                    off.add("the module did not load (see C11)");
                }
            }
            if (!set.missing().isEmpty()) {
                return List.of(check("C11", "Functions answer", answer), check("C13", "Off means gone", off), check("C14", "Absent everywhere", absent));
            }
            // C14: stopped for good, every surface gone: nothing contributed is left and the class loader is collected
            modules = install(dmod, m, work.resolve("run-remove"), with, modulesPath).dirs();
            try (ModuleRuntime rt = runtime(facts)) {
                if (load(rt, modules, m, absent)) {
                    ModuleRuntime.UnloadReport rep = rt.unload(m.id(), true);
                    absent.addAll(rep.failures());
                    if (!rt.contributions().of(m.id()).isEmpty()) {
                        absent.add("stopped, these contributions are left: " + rt.contributions().of(m.id()));
                    }
                    if (rt.loaded(m.id()).isPresent()) {
                        absent.add("stopped, the module is still loaded");
                    }
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        List<Check> out = new ArrayList<>();
        out.add(check("C11", "Functions answer", answer));
        out.add(check("C13", "Off means gone", off));
        out.add(check("C14", "Absent everywhere", absent));
        return out;
    }

    /**
     * The module set of the runtime checks, by the distribution's rule (a module brings the modules it requires, transitively): the
     * module, then every module its manifest requires (not optional), found among the {@code --with} packages and the packages in the
     * checked package's own folder. A required module found nowhere is left out, so the runtime refuses the module with its reason.
     */
    private static Installed install(Path dmod, DmodManifest m, Path run, List<Path> with, List<Path> modulesPath) throws IOException {
        ModuleFolder.delete(run);
        Path modules = run.resolve("modules");
        Map<String, List<Path>> offered = offered(dmod, run, with, modulesPath);
        List<Path> dirs = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        Set<String> done = new java.util.HashSet<>(List.of(m.id()));
        java.util.ArrayDeque<DmodManifest> todo = new java.util.ArrayDeque<>(List.of(m));
        while (!todo.isEmpty()) {
            for (DmodManifest.Requirement r : todo.removeFirst().requires()) {
                if (r.optional() || !done.add(r.id())) {
                    continue;
                }
                boolean found = false;
                List<String> versions = new ArrayList<>();
                for (Path p : offered.getOrDefault(r.id(), List.of())) {
                    DmodManifest rm = peek(p, run);
                    versions.add(rm.version());
                    if (r.range().contains(rm.version())) {
                        Path at = modules.resolve(rm.id()).resolve(rm.version());
                        Dmod.unpack(p, at);
                        dirs.add(at);
                        todo.add(rm);
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    missing.add("required module " + r.id() + " " + r.range() + " is not available: " + (versions.isEmpty() ? "no package of it was found"
                            : "found only version " + String.join(", ", versions)) + "; give it with --with <" + r.id() + ".dmod> or put its folder on "
                            + "--modules-path (the SDK parent pom passes the repository's target/dmod and the install's modules folder)");
                }
            }
        }
        Path at = modules.resolve(m.id()).resolve(m.version());
        Dmod.unpack(dmod, at);
        dirs.add(at);
        return new Installed(dirs, missing);
    }

    /** The module set of a runtime check: the unpacked folders, and a sentence for each required module nobody offered. */
    private record Installed(List<Path> dirs, List<String> missing) {
    }

    /** The packages a required module may come from, by id: the {@code --with} ones first, then those beside the checked package. */
    private static Map<String, List<Path>> offered(Path dmod, Path run, List<Path> with, List<Path> modulesPath) throws IOException {
        List<Path> all = new ArrayList<>(with);
        for (Path folder : modulesPath) {
            for (Path p : packagesIn(folder)) {
                if (!p.toAbsolutePath().equals(dmod.toAbsolutePath()) && !all.contains(p)) {
                    all.add(p);
                }
            }
        }
        Path folder = dmod.toAbsolutePath().getParent();
        if (folder != null && Files.isDirectory(folder)) {
            try (Stream<Path> s = Files.list(folder)) {
                s.filter(p -> p.getFileName().toString().endsWith(".dmod") && !p.equals(dmod.toAbsolutePath())).sorted().forEach(all::add);
            }
        }
        Map<String, List<Path>> out = new LinkedHashMap<>();
        for (Path p : all) {
            out.computeIfAbsent(peek(p, run).id(), k -> new ArrayList<>()).add(p);
        }
        return out;
    }

    /** The packages a {@code --modules-path} folder offers: its {@code .dmod} files, those one folder down and those in a {@code target/dmod} there. */
    static List<Path> packagesIn(Path folder) throws IOException {
        List<Path> out = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return out;
        }
        List<Path> where = new ArrayList<>(List.of(folder));
        try (Stream<Path> s = Files.list(folder)) {
            s.filter(Files::isDirectory).sorted().forEach(d -> {
                where.add(d);
                where.add(d.resolve("target").resolve("dmod"));
            });
        }
        for (Path d : where) {
            if (Files.isDirectory(d)) {
                try (Stream<Path> s = Files.list(d)) {
                    s.filter(p -> p.getFileName().toString().endsWith(".dmod") && Files.isRegularFile(p)).sorted().forEach(out::add);
                }
            }
        }
        return out;
    }

    private static DmodManifest peek(Path dmod, Path run) throws IOException {
        Path peek = run.resolve("peek");
        try {
            Dmod.unpack(dmod, peek);
            return ModuleFolder.manifest(peek);
        } finally {
            ModuleFolder.delete(peek);
        }
    }

    private static ModuleRuntime runtime(KernelFacts facts) {
        return new ModuleRuntime(facts, null, ModuleConformance.class.getClassLoader(), HARNESS);
    }

    /** The harness's {@code Kernel}: there is no person of a request here, and no lens file; every service refuses (the cache is the kernel's own). */
    private static final com.ash.drishtiplatform.api.kernel.services.Kernel NO_KERNEL = refusing(com.ash.drishtiplatform.api.kernel.services.Kernel.class, true);

    @SuppressWarnings("unchecked")
    private static <T> T refusing(Class<T> type, boolean services) {
        return (T) java.lang.reflect.Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> "the harness's " + type.getSimpleName();
                };
            }
            if (services && "cache".equals(method.getName())) {
                return new com.ash.drishtiplatform.framework.module.runtime.KernelPersonCache<>((Integer) args[0], (Long) args[1]);
            }
            if ("of".equals(method.getName()) && args != null && args.length == 2 && args[1] instanceof Class<?> view) {
                return refusing(view, false);                         // a module's view of another's operations: every call refuses
            }
            if ("available".equals(method.getName())) {
                return false;
            }
            if (services && method.getReturnType().isInterface() && !"person".equals(method.getName())) {
                return refusing(method.getReturnType(), false);
            }
            throw new IllegalStateException("the conformance harness serves no request: there is no person to call as");
        });
    }

    /**
     * The harness's host: it has no kernel beans, so a module with a kernel-internals allowance (whose beans take the kernel's) is made
     * with every bean lazy: its configuration is read, its routes and contributions go through the runtime, and its loader must unload.
     */
    private static final ModuleHost HARNESS = new ModuleHost() {
        @Override
        public void preparing(ModuleCandidate candidate, org.springframework.context.support.GenericApplicationContext context) {
            // the kernel's typed API: no request is ever in hand here, so every call is refused
            context.registerBean(com.ash.drishtiplatform.api.kernel.services.Kernel.class, () -> NO_KERNEL);
            // its named threads: the harness makes them daemon and drops them with the context (the server's own are the kernel's)
            context.registerBean("drishtiModuleExecutors", HarnessExecutors.class, HarnessExecutors::new, bd -> bd.setDestroyMethodName("close"));
            if (!candidate.manifest().kernelInternals().isEmpty()) {
                context.addBeanFactoryPostProcessor(bf -> {
                    for (String n : bf.getBeanDefinitionNames()) {
                        bf.getBeanDefinition(n).setLazyInit(true);
                    }
                });
            }
        }
    };

    /** The harness's {@link com.ash.drishtiplatform.api.kernel.services.ModuleExecutors}: daemon threads, shut down when the module's context closes. */
    static final class HarnessExecutors implements com.ash.drishtiplatform.api.kernel.services.ModuleExecutors, AutoCloseable {
        private final List<java.util.concurrent.ExecutorService> made = new java.util.concurrent.CopyOnWriteArrayList<>();

        private java.util.concurrent.ThreadFactory named(String name) {
            return r -> Thread.ofPlatform().daemon().name("harness-" + name).unstarted(r);
        }

        @Override
        public java.util.concurrent.ExecutorService pool(String name, int threads) {
            java.util.concurrent.ExecutorService e = java.util.concurrent.Executors.newFixedThreadPool(Math.max(1, threads), named(name));
            made.add(e);
            return e;
        }

        @Override
        public java.util.concurrent.ExecutorService perTask(String name) {
            java.util.concurrent.ExecutorService e = java.util.concurrent.Executors.newThreadPerTaskExecutor(named(name));
            made.add(e);
            return e;
        }

        @Override
        public java.util.concurrent.ScheduledExecutorService scheduler(String name) {
            java.util.concurrent.ScheduledExecutorService e = java.util.concurrent.Executors.newScheduledThreadPool(1, named(name));
            made.add(e);
            return e;
        }

        @Override
        public java.util.concurrent.ForkJoinPool forkJoin(String name, int parallelism) {
            java.util.concurrent.ForkJoinPool e = new java.util.concurrent.ForkJoinPool(Math.max(1, parallelism));
            made.add(e);
            return e;
        }

        @Override
        public void close() {
            made.forEach(java.util.concurrent.ExecutorService::shutdownNow);
        }
    }

    private static boolean load(ModuleRuntime rt, List<Path> modules, DmodManifest m, List<String> problems) {
        List<ModuleHealth> rows = rt.start(modules, id -> true);
        ModuleHealth h = rows.stream().filter(r -> r.id().equals(m.id())).findFirst().orElse(null);
        if (h == null || h.state() != ModuleHealth.State.LOADED) {
            problems.add("the module runtime did not load it: " + (h == null ? "not found" : h.line()));
            return false;
        }
        return true;
    }

    private static int status(ModuleRuntime rt, RouteTable.Route r) {
        String path = r.path().replaceAll("\\{[^}]+}", "x");
        return rt.routes().lookup(path).map(RouteTable.Match::status).orElse(404);
    }

    /** The command words of C11: from {@code functions.yaml} (or the inline list); a catalogue that does not read is a finding. */
    private static List<String> commandWords(Path dir, DmodManifest m, List<String> problems) {
        try {
            return new ModuleCandidate(m, dir, null).words();
        } catch (ModuleRefusedException e) {
            problems.add(e.getMessage());
            return List.of();
        }
    }

    /**
     * C11, the worked lines: every {@code calc} and {@code engines} row of the catalogue has a {@code worked} line; a {@code calc} line is run
     * against the module's {@link com.ash.drishtiplatform.api.kernel.function.FunctionProvider}s and must give its result. (An engine's line is
     * checked for its form only: a Python engine runs in the kernel's pool, which the harness does not have.)
     */
    private static List<String> workedLines(Path dir, DmodManifest m, ModuleRuntime rt) {
        List<String> out = new ArrayList<>();
        com.ash.drishtiplatform.framework.module.runtime.FunctionsFile f;
        try {
            f = new ModuleCandidate(m, dir, null).functionsFile().orElse(null);
        } catch (ModuleRefusedException e) {
            return out;                                           // reported by commandWords
        }
        if (f == null) {
            return out;
        }
        Map<String, com.ash.drishtiplatform.api.kernel.function.FunctionProvider.Provided> provided = providedFunctions(rt, m, out);
        for (String section : List.of("calc", "engines")) {
            for (Map<String, Object> row : f.rows(section)) {
                String name = str(row.get("name"));
                String line = str(row.get("worked"));
                if (line == null) {
                    out.add("functions.yaml " + section + " " + name + " has no `worked` line: give one example with its result, name(arguments) = result");
                    continue;
                }
                WorkedLine w;
                try {
                    w = WorkedLine.parse(line);
                } catch (IllegalArgumentException e) {
                    out.add("functions.yaml " + section + " " + name + ": the worked line `" + line + "` " + e.getMessage());
                    continue;
                }
                if ("engines".equals(section)) {
                    continue;
                }
                var fn = provided.get(w.name());
                if (fn == null) {
                    out.add("functions.yaml calc " + name + ": the worked line calls " + w.name() + ", which no FunctionProvider of the module provides");
                    continue;
                }
                try {
                    Object got = fn.body().apply(w.args());
                    if (!w.matches(got)) {
                        out.add("functions.yaml calc " + name + ": the worked line `" + line + "` gives " + got);
                    }
                } catch (RuntimeException e) {
                    out.add("functions.yaml calc " + name + ": the worked line `" + line + "` throws " + e);
                }
            }
        }
        return out;
    }

    private static Map<String, com.ash.drishtiplatform.api.kernel.function.FunctionProvider.Provided> providedFunctions(ModuleRuntime rt, DmodManifest m, List<String> problems) {
        Map<String, com.ash.drishtiplatform.api.kernel.function.FunctionProvider.Provided> out = new LinkedHashMap<>();
        var loaded = rt.loaded(m.id());
        if (loaded.isEmpty() || loaded.get().context() == null) {
            return out;
        }
        List<com.ash.drishtiplatform.api.kernel.function.FunctionProvider> providers = new ArrayList<>();
        try {
            providers.addAll(loaded.get().context().getBeansOfType(com.ash.drishtiplatform.api.kernel.function.FunctionProvider.class).values());
            java.util.ServiceLoader.load(com.ash.drishtiplatform.api.kernel.function.FunctionProvider.class, loaded.get().loader()).forEach(providers::add);
        } catch (RuntimeException | LinkageError e) {
            problems.add("the module's FunctionProviders do not start: " + e);
        }
        for (var p : providers) {
            p.functions().forEach(fn -> out.putIfAbsent(fn.name().toLowerCase(Locale.ROOT), fn));
        }
        return out;
    }

    // ---- helpers --------------------------------------------------------------------------------------------------------------------

    private static List<String> files(Path dir) {
        try {
            return Dmod.files(dir).stream().filter(f -> !inBuildOutput(dir, f)).toList();   // a package made before the packer left build output out
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** A file under a Maven {@code target/} folder (beside a pom.xml): build output, not the module's. */
    private static boolean inBuildOutput(Path dir, String f) {
        String[] part = f.split("/");
        Path at = dir;
        for (int i = 0; i < part.length - 1; i++) {
            if (com.ash.drishtiplatform.framework.module.runtime.ModulePack.isBuildOutput(at, part[i])) {
                return true;
            }
            at = at.resolve(part[i]);
        }
        return false;
    }

    private static boolean isText(String f) {
        int dot = f.lastIndexOf('.');
        return dot >= 0 && TEXT.contains(f.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    private static String text(Path dir, String f) {
        try {
            return Files.readString(dir.resolve(f), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String head(String text) {
        return text.lines().limit(20).reduce("", (a, b) -> a + b + "\n");
    }

    private static String group(Pattern p, String text) {
        Matcher m = p.matcher(text);
        return m.find() ? m.group() + ">" : "";
    }

    private static Map<String, Object> yaml(Path dir, String f) {
        try {
            Object o = YAML.readValue(java.nio.file.Files.readAllBytes(dir.resolve(f)), Object.class);
            return map(o);
        } catch (IOException e) {
            throw new IllegalArgumentException(f + " does not read as YAML: " + e.getMessage().lines().findFirst().orElse(""), e);
        }
    }

    private static String str(Object o) {
        return o == null ? null : String.valueOf(o);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            l.forEach(x -> out.add(String.valueOf(x)));
        } else if (o != null) {
            out.add(String.valueOf(o));
        }
        return out;
    }
}
