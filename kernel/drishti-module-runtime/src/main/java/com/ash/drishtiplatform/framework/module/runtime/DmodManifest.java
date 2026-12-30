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

import com.ash.drishtiplatform.api.kernel.preview.ActionContract;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * A module's manifest, {@code module.yaml} (KERNEL_AND_MODULES.md section 3.3), with every field of the design. The fields the runtime acts
 * on are typed; the declarative sections other kernel parts read (compute, python, packs, lenses, feeds, BI, docs, settings, events,
 * parts, health) are kept as read, under {@link #section(String)}. Reading checks V1: the format, the required fields, readable versions
 * and ranges, and no field the design does not know ({@code taint} is the kernel's, never the publisher's).
 *
 * @param format      the manifest format, 1
 * @param id          lower-case id: the folder, the class-loader name, the events prefix
 * @param version     the module's version
 * @param title       words for Admin, About and Help
 * @param about       one line of what it brings
 * @param domain      the domain it serves
 * @param publisher   {@code name}, {@code id}, {@code contact}
 * @param licence     {@code feature} and {@code limits}
 * @param ranges      the API ranges it was built for: {@code kernel}, {@code rachana}, {@code contracts}, {@code plugin-api}, {@code elements}
 * @param requires    the modules it needs (or uses when present: {@code optional})
 * @param conflicts   modules it cannot run beside
 * @param kinds       {@code provides.kinds}: the kinds it owns, by pack
 * @param java        its Java part, or null for a module without code
 * @param api         its REST namespace
 * @param console     its console part ({@code plugin}, {@code handlers}, {@code elements})
 * @param memoryMb    {@code resources.memory-mb}, 0 when not declared
 * @param sections    every other field, as read
 */
public record DmodManifest(int format, String id, String version, String title, String about, String domain, Map<String, String> publisher,
        Licence licence, Map<String, String> ranges, List<Requirement> requires, List<String> conflicts, Map<String, List<String>> kinds,
        JavaPart java, ApiPart api, Map<String, Object> console, long memoryMb, Map<String, Object> sections) {

    /** The manifest's name in a package. */
    public static final String FILE = "module.yaml";

    /** The API ranges every manifest declares (V1 requires them; V3 checks those the host knows). */
    public static final List<String> RANGES = List.of("kernel", "rachana", "contracts", "plugin-api", "elements");

    /** Every top-level field the design knows. */
    public static final Set<String> FIELDS = Set.of("format", "id", "version", "title", "about", "domain", "publisher", "licence", "kernel",
            "rachana", "contracts", "plugin-api", "elements", "requires", "conflicts", "provides", "java", "compute", "python", "packs", "data",
            "api", "console", "functions", "lenses", "home", "feeds", "rupaka", "docs", "settings", "events", "parts", "resources", "health", "blotters",
            "taint", "origin", "kernel-internals", "kernel-build", "dataload", "connectors", "mappings", "sections", "cli", "landing", "family",
            "standalone", "language", "libraries", "engines", "actions", "apps", "acceptance", "notices");

    /** Why a module's {@code reads:} (drishti-api's reads.schema.json) is refused: only the kernel publishes reads in this release. */
    public static final String READS_LATER = "`reads` of a module come with level 1.13: in this release only the kernel publishes reads";

    /** The languages a module's code is written in ({@code language:}); {@code none} is a module of content only. */
    public static final Set<String> LANGUAGES = Set.of("java", "python", "none");

    /** The kinds of data a module's sources can be ({@code data.sources}). */
    public static final Set<String> DATA_SOURCES = Set.of("public", "customer", "synthetic");

    private static final Pattern LANDING = Pattern.compile("(home|route|sutra):([A-Za-z0-9][A-Za-z0-9_.-]{0,63})");
    private static final Pattern FAMILY = Pattern.compile("[a-z][a-z0-9-]{0,39}");

    /** The licence part: the feature that unlocks the module and the limits it understands. */
    public record Licence(String feature, List<String> limits) {
    }

    /** One dependency: a module id, the range it needs, and whether it is optional. */
    public record Requirement(String id, VersionRange range, boolean optional) {
    }

    /**
     * The Java part.
     *
     * @param jars    the module's own jar files under {@code java/} (one or more: a service jar, a compute jar ...)
     * @param lib     third-party jars under the package's {@code lib/}, on the module's class path after its own
     * @param entry   the module's entry class (made a bean of its context), or null
     * @param spring  its configuration classes, registered in its child context
     * @param exports packages other modules may see (none by default)
     * @param nativeCode true when a jar bundles native code
     */
    public record JavaPart(List<String> jars, List<String> lib, String entry, List<String> spring, List<String> exports, boolean nativeCode) {

        public JavaPart {
            jars = List.copyOf(jars);
            lib = lib == null ? List.of() : List.copyOf(lib);
        }

        /** Every jar of the module's class path, relative to the package: {@code java/<jar>} for its own, then {@code lib/<jar>}. */
        public List<String> classPath() {
            List<String> out = new ArrayList<>();
            jars.forEach(j -> out.add("java/" + j));
            lib.forEach(l -> out.add("lib/" + l));
            return out;
        }
    }

    /** The REST part: the namespace ({@code /api/v1/<prefix>/}) and token scopes. */
    public record ApiPart(String prefix, Object tokens) {
    }

    private static final ObjectMapper YAML = new ObjectMapper(new YAMLFactory());

    /** One field outside the typed ones, as read (null when absent). */
    public Object section(String name) {
        return sections.get(name);
    }

    /** True when the manifest says {@code origin: first-party} (a claim: {@link FirstParty} verifies it). */
    public boolean firstPartyClaim() {
        return "first-party".equals(str(sections.get("origin")));
    }

    /** The kernel packages the module declares it still reaches ({@code kernel-internals:}), empty for none. */
    public List<String> kernelInternals() {
        return strings(sections.get("kernel-internals"));
    }

    /** The command-line files the module declares ({@code cli:}, each a path inside the module that registers its groups with drishti.py), empty for none. */
    public List<String> cliFiles() {
        return strings(sections.get("cli"));
    }

    /** The one kernel build a module with an allowance was built for ({@code kernel-build:}), or null. */
    public String kernelBuild() {
        return str(sections.get("kernel-build"));
    }

    /** {@code <id> <version>}, the way refusals name a module. */
    /** The engine JARs the module ships ({@code engines.jars}: file names in {@code engines/}), empty for none. */
    public List<String> engineJars() {
        return strings(map(sections.get("engines")).get("jars"));
    }

    /**
     * One Python engine of {@code engines.python}: the module ships its class, a descriptor {@code engines/descriptors/<id>.engine.yaml} and its settings
     * {@code engines/<id>.yaml}, and no Java.
     *
     * @param id    the engine's id
     * @param entry its class, {@code package.module:Class}, in the module's Python folders
     */
    public record PythonEngine(String id, String entry) {
    }

    /** The Python engines the module declares ({@code engines.python}), in the order it names them; empty for none. */
    public List<PythonEngine> pythonEngines() {
        List<PythonEngine> out = new ArrayList<>();
        if (map(sections.get("engines")).get("python") instanceof List<?> rows) {
            for (Object r : rows) {
                out.add(new PythonEngine(str(map(r).get("id")), str(map(r).get("entry"))));
            }
        }
        return List.copyOf(out);
    }

    private static final Pattern ENGINE_ID = Pattern.compile("[a-z][a-z0-9-]{0,63}");
    private static final Pattern ENGINE_ENTRY = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)*:[A-Za-z_][A-Za-z0-9_]*");

    /**
     * {@code engines:} is {@code {jars: [name.jar, ...]}} (the module's engine JARs by file name, as {@code java.jars} names the module's own),
     * {@code {python: [{id, entry}, ...]}} (its Python engines, no JAR), or both.
     */
    private static void engineJarsKey(Map<String, Object> m, String label) {
        Object e = m.get("engines");
        if (e == null) {
            return;
        }
        if (!(e instanceof Map<?, ?>) || map(e).keySet().stream().anyMatch(k -> !k.equals("jars") && !k.equals("python"))) {
            throw new ModuleRefusedException("V1", label + ": `engines` is {jars: [name.jar, ...]}, the engine JARs the module ships in engines/, or {python: [{id: ID, entry: package.module:Class}]}, its Python engines (the settings of an engine are its engines/<id>.yaml)");
        }
        boolean python = map(e).containsKey("python");
        if (python) {
            pythonRows(m, map(e).get("python"), label);
        }
        List<String> jars = strings(map(e).get("jars"));
        if (jars.isEmpty() && (!python || map(e).containsKey("jars"))) {
            throw new ModuleRefusedException("V1", label + ": `engines.jars` names at least one jar (file names in engines/)");
        }
        for (String j : jars) {
            if (j.contains("/") || j.contains("\\") || j.contains("..") || !j.endsWith(".jar")) {
                throw new ModuleRefusedException("V1", label + ": `engines.jars` names " + j + ", which is not a jar file name (file names in engines/)");
            }
        }
    }

    private static void pythonRows(Map<String, Object> m, Object rows, String label) {
        String form = label + ": `engines.python` is a list of {id: ID, entry: package.module:Class}";
        if (!(rows instanceof List<?> l) || l.isEmpty()) {
            throw new ModuleRefusedException("V1", form + " with at least one row");
        }
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (Object r : l) {
            String id = r instanceof Map<?, ?> ? str(map(r).get("id")) : null;
            String entry = r instanceof Map<?, ?> ? str(map(r).get("entry")) : null;
            if (id == null || entry == null || map(r).size() != 2) {
                throw new ModuleRefusedException("V1", form + " (found " + r + ")");
            }
            if (!ENGINE_ID.matcher(id).matches()) {
                throw new ModuleRefusedException("V1", label + ": `engines.python` names the id '" + id + "': an engine id is lower-case letters, digits and hyphens, a letter first");
            }
            if (!ENGINE_ENTRY.matcher(entry).matches()) {
                throw new ModuleRefusedException("V1", label + ": `engines.python` " + id + ": the entry '" + entry + "' is not package.module:Class");
            }
            if (!ids.add(id)) {
                throw new ModuleRefusedException("V1", label + ": `engines.python` names " + id + " twice");
            }
        }
        if (!(m.get("python") instanceof Map<?, ?>)) {
            throw new ModuleRefusedException("V1", label + ": `engines.python` needs the `python:` section (the least Python version and what the node's Python must have)");
        }
        if (map(m.get("python")).get("engines") != null) {
            throw new ModuleRefusedException("V1", label + ": its engines are named in `engines.python` and in `python.engines` (the old form): name them in `engines.python` only");
        }
    }

    /** The Python compute the module ships, or empty (a V1 refusal when the section does not read). */
    public java.util.Optional<PythonPart> python() {
        return PythonPart.of(this);
    }

    public String label() {
        return id + " " + version;
    }

    /** Reads a manifest; refuses (V1) with the field that is wrong. */
    public static DmodManifest read(InputStream in, String where) {
        Map<String, Object> m;
        try {
            Object raw = YAML.readValue(in, Object.class);
            if (!(raw instanceof Map<?, ?>)) {
                throw new ModuleRefusedException("V1", where + ": module.yaml is not a map of fields");
            }
            m = cast(raw);
        } catch (IOException e) {
            throw new ModuleRefusedException("V1", where + ": module.yaml does not read: " + firstLine(e.getMessage()), e);
        }
        String label = where + ": module.yaml";
        for (String k : m.keySet()) {
            if ("required".equals(k)) {
                throw new ModuleRefusedException("V1", label + ": `required` is set by the application that lists the module, not by the module");
            }
            if ("bi".equals(k)) {
                throw new ModuleRefusedException("V1", label + ": the field `bi` is retired: use `rupaka` (its folders: [rupaka]; the module's folder bi/ is now rupaka/ and its tables/ moves to the module's own tables/)");
            }
            if ("reads".equals(k)) {
                throw new ModuleRefusedException("V1", label + ": " + READS_LATER);
            }
            if (!FIELDS.contains(k)) {
                throw new ModuleRefusedException("V1", label + ": unknown field `" + k + "`");
            }
        }
        if (m.containsKey("taint")) {
            throw new ModuleRefusedException("V1", label + ": `taint` is set by the kernel, never by the publisher");
        }
        if (!"1".equals(str(m.get("format")))) {
            throw new ModuleRefusedException("V1", label + ": `format` must be 1 (found " + m.get("format") + ")");
        }
        String id = req(m, "id", label);
        if (!ModuleIds.isValid(id)) {
            throw new ModuleRefusedException("V1", label + ": `id` must be " + ModuleIds.MESSAGE + " (found " + id + ")");
        }
        label = id + ": module.yaml";
        String version = req(m, "version", label);
        if (!VersionRange.isVersion(version)) {
            throw new ModuleRefusedException("V1", label + ": `version` is not a version (" + version + ")");
        }
        label = id + " " + version + ": module.yaml";
        for (String f : List.of("title", "about", "domain")) {
            req(m, f, label);
        }
        Map<String, Object> pub = map(m.get("publisher"));
        if (pub.isEmpty() || str(pub.get("name")) == null || str(pub.get("id")) == null) {
            throw new ModuleRefusedException("V1", label + ": `publisher` needs a name and an id");
        }
        Map<String, Object> lic = map(m.get("licence"));
        if (str(lic.get("feature")) == null) {
            throw new ModuleRefusedException("V1", label + ": `licence.feature` missing");
        }
        Map<String, String> ranges = new LinkedHashMap<>();
        for (String r : RANGES) {
            String v = req(m, r, label);
            try {
                VersionRange.parse(v);
            } catch (IllegalArgumentException e) {
                throw new ModuleRefusedException("V1", label + ": `" + r + "` is not a version range (" + v + ")");
            }
            ranges.put(r, v);
        }
        List<Requirement> requires = requirements(m.get("requires"), label);
        Map<String, List<String>> kinds = new LinkedHashMap<>();                       // in the file's order: the claims list them so (Admin -> Modules)
        map(map(m.get("provides")).get("kinds")).forEach((pack, l) -> kinds.put(pack, strings(l)));
        JavaPart java = null;
        if (m.get("java") != null) {
            Map<String, Object> j = map(m.get("java"));
            java = new JavaPart(strings(j.get("jars")), strings(j.get("lib")), str(j.get("entry")), strings(j.get("spring")), strings(j.get("exports")),
                    Boolean.TRUE.equals(j.get("native")) || "true".equals(str(j.get("native"))));
        }
        ApiPart api = null;
        if (m.get("api") != null) {
            Map<String, Object> a = map(m.get("api"));
            String prefix = str(a.get("prefix"));
            if (prefix == null || !ModuleIds.isValidPrefix(prefix)) {
                throw new ModuleRefusedException("V1", label + ": `api.prefix` must be a plain path such as `" + id + "` (found " + prefix + ")");
            }
            if (a.get("aliases") != null) {
                throw new ModuleRefusedException("V1", label + ": `api.aliases` is retired (nothing serves an alias): remove it and use `api.prefix` " + prefix);
            }
            api = new ApiPart(prefix, a.get("tokens"));
        }
        long memory = 0;
        Object mem = map(m.get("resources")).get("memory-mb");
        if (mem != null) {
            try {
                memory = Long.parseLong(str(mem));
            } catch (NumberFormatException e) {
                throw new ModuleRefusedException("V1", label + ": `resources.memory-mb` is not a number (" + mem + ")");
            }
        }
        String origin = str(m.get("origin"));
        if (origin != null && !origin.equals("first-party") && !origin.equals("third-party")) {
            throw new ModuleRefusedException("V1", label + ": `origin` is first-party or third-party (found " + origin + ")");
        }
        catalogueKeys(m, id, label);
        feedsKey(m, label);
        engineJarsKey(m, label);
        actionsKey(m, label);
        noticesKey(m, label);
        appsKey(m, label);
        Map<String, Object> rest = new LinkedHashMap<>();
        for (String k : List.of("compute", "python", "packs", "data", "functions", "lenses", "home", "feeds", "rupaka", "docs", "settings", "blotters",
                "events", "parts", "resources", "health", "origin", "kernel-internals", "kernel-build", "dataload", "connectors", "mappings", "sections", "cli",
                "landing", "family", "standalone", "language", "libraries", "engines", "actions", "apps", "acceptance", "notices")) {
            if (m.containsKey(k)) {
                rest.put(k, m.get(k));
            }
        }
        Map<String, String> publisher = new LinkedHashMap<>();
        pub.forEach((k, v) -> { if (str(v) != null) { publisher.put(k, str(v)); } });
        return new DmodManifest(1, id, version, str(m.get("title")), str(m.get("about")), str(m.get("domain")), Map.copyOf(publisher),
                new Licence(str(lic.get("feature")), strings(lic.get("limits"))), Map.copyOf(ranges), requires, strings(m.get("conflicts")),
                Collections.unmodifiableMap(kinds), java, api, map(m.get("console")), memory, Collections.unmodifiableMap(rest));
    }

    /** V1 for {@code actions:}: each action as drishti-api's schema says ({@link ActionContract#listOf}); the server checks each against its form. */
    private static void actionsKey(Map<String, Object> m, String label) {
        if (!m.containsKey("actions")) {
            return;
        }
        try {
            ActionContract.listOf(m.get("actions"), label);
        } catch (IllegalArgumentException e) {
            throw new ModuleRefusedException("V1", e.getMessage());
        }
    }

    /** The actions the module offers ({@code actions:}), none when it names none. */
    public List<ActionContract> actions() {
        return ActionContract.listOf(sections.get("actions"), label());
    }

    /** V1 for {@code notices:}: each notice kind as drishti-api's schema says ({@link com.ash.drishtiplatform.api.kernel.preview.NoticeContract#listOf}). */
    private static void noticesKey(Map<String, Object> m, String label) {
        if (!m.containsKey("notices")) {
            return;
        }
        try {
            com.ash.drishtiplatform.api.kernel.preview.NoticeContract.listOf(m.get("notices"), label);
        } catch (IllegalArgumentException e) {
            throw new ModuleRefusedException("V1", e.getMessage());
        }
    }

    /** The notice kinds the module may raise ({@code notices:}), none when it names none. */
    public List<com.ash.drishtiplatform.api.kernel.preview.NoticeContract> notices() {
        return com.ash.drishtiplatform.api.kernel.preview.NoticeContract.listOf(sections.get("notices"), label());
    }

    /** The name of a promoted application (drishti-api {@code spec/module/apps.schema.json}): the application's own name, its folder under {@code apps/}. */
    public static final Pattern APP_NAME = Pattern.compile("[a-z][a-z0-9-]{1,63}");

    /** V1 for {@code apps:}: a list of distinct application names, each a folder {@code apps/<name>/} of the module (the loader checks the folder). */
    private static void appsKey(Map<String, Object> m, String label) {
        if (!m.containsKey("apps")) {
            return;
        }
        if (!(m.get("apps") instanceof List<?> l)) {
            throw new ModuleRefusedException("V1", label + ": apps: is a list of application names (folders apps/<name>/)");
        }
        if (l.size() > 64) {
            throw new ModuleRefusedException("V1", label + ": apps: names " + l.size() + " applications; a module ships at most 64");
        }
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Object o : l) {
            String n = o == null ? "" : String.valueOf(o).strip();
            if (!APP_NAME.matcher(n).matches()) {
                throw new ModuleRefusedException("V1", label + ": apps: '" + n + "' is not an application name (lower-case letters, digits and -, 2 to 64)");
            }
            if (!seen.add(n)) {
                throw new ModuleRefusedException("V1", label + ": apps: names '" + n + "' twice");
            }
        }
    }

    /** The promoted applications the module ships ({@code apps:}), each the folder {@code apps/<name>/}; none when it names none. */
    public List<String> apps() {
        return sections.get("apps") instanceof List<?> l ? l.stream().map(o -> String.valueOf(o).strip()).toList() : List.of();
    }

    /** V1 for the keys the module catalogue reads: {@code landing}, {@code family}, {@code standalone}, {@code language}, {@code data.sources}. */
    private static void catalogueKeys(Map<String, Object> m, String id, String label) {
        String landing = str(m.get("landing"));
        if (m.containsKey("landing") && (landing == null || !LANDING.matcher(landing).matches())) {
            throw new ModuleRefusedException("V1", label + ": `landing` is home:<id>, route:<id> or sutra:<kind> (found " + m.get("landing") + ")");
        }
        String family = str(m.get("family"));
        if (m.containsKey("family") && (family == null || !FAMILY.matcher(family).matches())) {
            throw new ModuleRefusedException("V1", label + ": `family` is one lower-case word, such as energy or cross-domain (found " + m.get("family") + ")");
        }
        Object standalone = m.get("standalone");
        if (m.containsKey("standalone") && !(standalone instanceof Boolean)) {
            throw new ModuleRefusedException("V1", label + ": `standalone` is true or false (found " + standalone + ")");
        }
        String language = str(m.get("language"));
        if (m.containsKey("language") && (language == null || !LANGUAGES.contains(language))) {
            throw new ModuleRefusedException("V1", label + ": `language` is java, python or none (found " + m.get("language") + ")");
        }
        if (language != null && id.endsWith("_py") && !"python".equals(language)) {
            throw new ModuleRefusedException("V1", label + ": a module whose id ends in _py is written in Python: `language` must be python (found " + language + ")");
        }
        if ("python".equals(language) && !id.endsWith("_py")) {
            throw new ModuleRefusedException("V1", label + ": `language: python` belongs to an id ending in _py (found " + id + ")");
        }
        librariesKey(m, label);
        acceptanceKey(m, label);
        Object sources = map(m.get("data")).get("sources");
        if (sources != null) {
            if (!(sources instanceof List<?> l) || l.isEmpty()) {
                throw new ModuleRefusedException("V1", label + ": `data.sources` is a list of public, customer or synthetic");
            }
            for (Object o : l) {
                if (str(o) == null || !DATA_SOURCES.contains(str(o))) {
                    throw new ModuleRefusedException("V1", label + ": `data.sources` holds public, customer or synthetic (found " + o + ")");
                }
            }
        }
    }

    /**
     * V1 for {@code acceptance}: {@code {proofs: [{kind, query | data | computed, expect}]}}, the module's declared acceptance proofs that
     * {@code drishti.py doctor --acceptance} runs (one per kind it provides); each proof is a map naming its {@code kind}.
     */
    private static void acceptanceKey(Map<String, Object> m, String label) {
        if (!m.containsKey("acceptance")) {
            return;
        }
        if (!(m.get("acceptance") instanceof Map<?, ?> a)) {
            throw new ModuleRefusedException("V1", label + ": `acceptance` is a map: {proofs: [{kind, query, expect}, ...]}");
        }
        for (Object k : a.keySet()) {
            if (!"proofs".equals(k)) {
                throw new ModuleRefusedException("V1", label + ": `acceptance` holds only `proofs` (found " + k + ")");
            }
        }
        Object proofs = a.get("proofs");
        if (proofs != null && !(proofs instanceof List<?>)) {
            throw new ModuleRefusedException("V1", label + ": `acceptance.proofs` is a list of proofs, each {kind, query | data | computed, expect}");
        }
        for (Object o : proofs == null ? List.of() : (List<?>) proofs) {
            if (!(o instanceof Map<?, ?> p) || str(p.get("kind")) == null) {
                throw new ModuleRefusedException("V1", label + ": every `acceptance.proofs` entry is a map naming its `kind` (found " + o + ")");
            }
        }
    }

    private static final Pattern LIBRARY_NAME = Pattern.compile("^[a-z][a-z0-9-]*(@[0-9]+)?$");

    /** V1 for {@code libraries}: a list of fragment library names, each {@code name} or {@code name@major}. */
    private static void librariesKey(Map<String, Object> m, String label) {
        if (!m.containsKey("libraries")) {
            return;
        }
        if (!(m.get("libraries") instanceof List<?> l)) {
            throw new ModuleRefusedException("V1", label + ": `libraries` is a list of fragment library names, such as [finance@1, liquidity]");
        }
        for (Object o : l) {
            if (!(o instanceof String x) || !LIBRARY_NAME.matcher(x).matches()) {
                throw new ModuleRefusedException("V1", label + ": `libraries` entry '" + o + "' is not a library name (name or name@major)");
            }
        }
    }

    private static final Pattern FEED_TIME = Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");

    /**
     * The module's one scheduled refresh of its computed kinds ({@code feeds.refresh}).
     *
     * @param at      the time of day, {@code HH:MM} (24-hour), in the site's business-date zone
     * @param days    {@code daily} or {@code weekdays}
     * @param kinds   the computed kinds it refreshes; empty means all the module's
     * @param enabled false leaves the timer unarmed
     */
    public record FeedRefresh(String at, String days, List<String> kinds, boolean enabled) {
        public FeedRefresh {
            kinds = kinds == null ? List.of() : List.copyOf(kinds);
        }
    }

    /** V1 for {@code feeds}: a map with only {@code refresh}, whose keys are {@code schedule {at, days}}, {@code kinds} and {@code enabled}. */
    private static void feedsKey(Map<String, Object> m, String label) {
        if (!m.containsKey("feeds")) {
            return;
        }
        if (!(m.get("feeds") instanceof Map<?, ?> feeds)) {
            throw new ModuleRefusedException("V1", label + ": `feeds` is a map with one entry, `refresh`");
        }
        for (Object k : feeds.keySet()) {
            if (!"refresh".equals(String.valueOf(k))) {
                throw new ModuleRefusedException("V1", label + ": `feeds` holds only `refresh` (found " + k + ")");
            }
        }
        if (feeds.containsKey("refresh")) {
            parseRefresh(feeds.get("refresh"), label);
        }
    }

    private static FeedRefresh parseRefresh(Object raw, String label) {
        if (!(raw instanceof Map<?, ?> r)) {
            throw new ModuleRefusedException("V1", label + ": `feeds.refresh` is a map of schedule, kinds and enabled");
        }
        for (Object k : r.keySet()) {
            if (!List.of("schedule", "kinds", "enabled").contains(String.valueOf(k))) {
                throw new ModuleRefusedException("V1", label + ": `feeds.refresh` has schedule, kinds and enabled only (found " + k + ")");
            }
        }
        if (!(r.get("schedule") instanceof Map<?, ?> sch)) {
            throw new ModuleRefusedException("V1", label + ": `feeds.refresh.schedule` is { at: \"HH:MM\", days: daily | weekdays }");
        }
        for (Object k : sch.keySet()) {
            if (!"at".equals(String.valueOf(k)) && !"days".equals(String.valueOf(k))) {
                throw new ModuleRefusedException("V1", label + ": `feeds.refresh.schedule` has at and days only (found " + k + ")");
            }
        }
        String at = str(sch.get("at"));
        if (at == null || !FEED_TIME.matcher(at).matches()) {
            throw new ModuleRefusedException("V1", label + ": `feeds.refresh.schedule.at` is a 24-hour time HH:MM, such as \"06:30\" (found " + sch.get("at") + ")");
        }
        String days = sch.containsKey("days") ? str(sch.get("days")) : "daily";
        if (!"daily".equals(days) && !"weekdays".equals(days)) {
            throw new ModuleRefusedException("V1", label + ": `feeds.refresh.schedule.days` is daily or weekdays (found " + sch.get("days") + ")");
        }
        List<String> kinds = List.of();
        Object k = r.get("kinds");
        if (r.containsKey("kinds") && !"all".equals(k)) {
            if (!(k instanceof List<?> l) || l.isEmpty() || l.stream().anyMatch(x -> str(x) == null)) {
                throw new ModuleRefusedException("V1", label + ": `feeds.refresh.kinds` is all or a non-empty list of kinds");
            }
            kinds = l.stream().map(DmodManifest::str).toList();
        }
        Object enabled = r.get("enabled");
        if (r.containsKey("enabled") && !(enabled instanceof Boolean)) {
            throw new ModuleRefusedException("V1", label + ": `feeds.refresh.enabled` is true or false (found " + enabled + ")");
        }
        return new FeedRefresh(at, days, kinds, !Boolean.FALSE.equals(enabled));
    }

    /** The module's scheduled refresh ({@code feeds.refresh}), or null when it declares none. */
    public FeedRefresh feedRefresh() {
        return sections.get("feeds") instanceof Map<?, ?> f && f.containsKey("refresh") ? parseRefresh(f.get("refresh"), label()) : null;
    }

    /** The landing target ({@code home:<id>}, {@code route:<id>} or {@code sutra:<kind>}), or null when the manifest declares none. */
    public String landing() {
        return str(sections.get("landing"));
    }

    /** The catalogue family ({@code family:}), or null. */
    public String family() {
        return str(sections.get("family"));
    }

    /** {@code standalone:}: true when the module is useful alone, false for an add-on that needs another module, null when not declared. */
    public Boolean standalone() {
        return sections.get("standalone") instanceof Boolean b ? b : null;
    }

    /** {@code language:} (java, python or none), or null when not declared. */
    public String language() {
        return str(sections.get("language"));
    }

    /** {@code data.sources}: public, customer and/or synthetic; empty when not declared. */
    public List<String> dataSources() {
        return strings(map(sections.get("data")).get("sources"));
    }

    /** The language the package really has: python when it ships a {@code python:} part, java when it ships a {@code java:} part, else none. */
    public String languageOfPackage() {
        return sections.get("python") instanceof Map<?, ?> ? "python" : java != null ? "java" : "none";
    }

    private static List<Requirement> requirements(Object o, String label) {
        List<Requirement> out = new ArrayList<>();
        Map<String, Object> r = map(o);
        Map<String, Object> optional = map(r.get("optional"));
        for (Map.Entry<String, Object> e : r.entrySet()) {
            if (!"optional".equals(e.getKey())) {
                out.add(requirement(e.getKey(), e.getValue(), false, label));
            }
        }
        optional.forEach((k, v) -> out.add(requirement(k, v, true, label)));
        return List.copyOf(out);
    }

    private static Requirement requirement(String id, Object range, boolean optional, String label) {
        try {
            return new Requirement(id, VersionRange.parse(str(range)), optional);
        } catch (IllegalArgumentException e) {
            throw new ModuleRefusedException("V1", label + ": `requires." + id + "` is not a version range (" + range + ")");
        }
    }

    private static String req(Map<String, Object> m, String field, String label) {
        String v = str(m.get(field));
        if (v == null) {
            throw new ModuleRefusedException("V1", label + ": `" + field + "` missing");
        }
        return v;
    }

    static String str(Object o) {
        return o == null || String.valueOf(o).isBlank() ? null : String.valueOf(o).strip();
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> cast(Object o) {
        return (Map<String, Object>) o;
    }

    static Map<String, Object> map(Object o) {
        if (o instanceof Map<?, ?> m) {
            Map<String, Object> out = new LinkedHashMap<>();
            m.forEach((k, v) -> out.put(String.valueOf(k), v));
            return out;
        }
        return Map.of();
    }

    static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            l.stream().map(DmodManifest::str).filter(s -> s != null).forEach(out::add);
        } else if (str(o) != null) {
            out.add(str(o));
        }
        return List.copyOf(out);
    }

    private static String firstLine(String s) {
        return s == null ? "" : s.lines().findFirst().orElse("");
    }
}
