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
package com.ash.drishtiplatform.framework.packs;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Reads {@code <dir>/<name>/pack.yaml} for each enabled pack, in the order given, and turns their content into
 * Drishti properties. A pack contributes: mnemonics, reference patterns and fields, link badges, roles, Sutra
 * directories, format and semantic-hint files, and sample directories for the demo source.
 *
 * <p>Packs inherit ({@code extends: [parent, …]}, see {@link PackLineage}): a child has everything its parents have,
 * and where two related packs define the same mnemonic, field, badge, role, route or connector, the more specific one
 * wins (the child over its parents, the rightmost parent over the others). Every such override is reported
 * ({@code drishti.packs.overrides}). Unrelated packs defining the same thing are still an error, and a kind always
 * belongs to exactly one pack.
 */
public final class PackLoader {

    /** Command words the console owns: no pack may define a mnemonic with one of these names, in any case (ARCHITECTURE.md §28 › Rūpaka: the original design and every phase as built, section 4). */
    public static final java.util.Set<String> RESERVED_WORDS = new java.util.TreeSet<>(java.util.Set.of("BI", "RUPAKA", "FORM", "FUNC", "WHAT", "DATAMAP", "DATA", "EXPORT", "ADMIN", "MODULE", "LOOKUP", "HELP",
            "HEALTH", "LOADS", "FEEDS", "ALERTS", "APPROVALS", "MODULES"));   // the last six: kernel pages by word (the console's PAGE_WORDS)

    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());
    /** The connector files of the site; a pack's template for a connector is only used when no file of that name exists. */
    private final ConnectorFiles connectorFiles;

    public PackLoader() {
        this(null);
    }

    /** A loader that leaves a pack's connector template out where the site has a connector file of that name. */
    public PackLoader(ConnectorFiles files) {
        this.connectorFiles = files;
    }
    private static final ObjectMapper JSON = new ObjectMapper();

    /**
     * The enabled packs and everything they require, dependencies first (a pack that {@code requires:} another
     * loads after it). A missing pack or a cycle stops this load with a clear message (the server's start
     * uses {@link #loadEach}, which leaves such a pack out and starts the others).
     */
    public List<Pack> load(Path dir, List<String> enabled) {
        return load(com.ash.drishtiplatform.framework.common.support.PackFolders.roots(dir), enabled);   // the folder and its domain folders
    }

    /**
     * As {@link #load(Path, List)}, looking for each pack in the folders in order: the first that has
     * {@code <name>/pack.yaml} wins (packs installed from a registry come before the shipped ones).
     */
    public List<Pack> load(List<Path> dirs, List<String> enabled) {
        return load(byFolders(dirs), enabled, null);
    }

    /**
     * The enabled packs and everything they require, dependencies first, each found by the resolution (docs/architecture/KERNEL_AND_MODULES.md
     * section 18.4): the site, the modules that are on, the kernel. A pack no layer has stops the load with the places looked in.
     */
    public List<Pack> load(com.ash.drishtiplatform.framework.common.resolution.ConfigResolution resolution, List<String> enabled) {
        return load(locator(resolution), enabled, resolution);
    }

    /**
     * The server's start: as {@link #load(com.ash.drishtiplatform.framework.common.resolution.ConfigResolution, List)}, but one pack never stops the others (owner
     * 2026-11-28: an error in any pack must not stop Drishti from booting). A pack that cannot be read (missing, a syntax error, a wrong
     * name, a cycle), whose parents cannot, or whose content clashes with the packs before it (a reserved or taken mnemonic, a name two packs
     * define) is left out, with its reason in {@code failed} (by pack name); every other pack loads as it would have.
     */
    public List<Pack> loadEach(com.ash.drishtiplatform.framework.common.resolution.ConfigResolution resolution, List<String> enabled, Map<String, String> failed) {
        return loadEach(locator(resolution), enabled, failed, resolution);
    }

    List<Pack> loadEach(java.util.function.Function<String, Path> locate, List<String> enabled, Map<String, String> failed,
            com.ash.drishtiplatform.framework.common.resolution.ConfigResolution resolution) {
        Map<String, Pack> done = new LinkedHashMap<>();
        for (String name : expand(locate, enabled, resolution)) {
            String n = name.trim();
            if (n.isEmpty() || done.containsKey(n) || failed.containsKey(n)) {
                continue;
            }
            Map<String, Pack> trial = new LinkedHashMap<>(done);
            try {
                visit(locate, n, trial, new java.util.ArrayDeque<>(), resolution);
                done = trial;
            } catch (RuntimeException e) {
                failed.put(n, reason(e));
            }
        }
        List<Pack> all = new ArrayList<>(done.values());
        try {
            properties(all);
            return all;
        } catch (RuntimeException clash) {
            // the packs together do not check out: add them one at a time, dependencies first, and leave out each one that breaks the set
        }
        List<Pack> kept = new ArrayList<>();
        for (Pack p : all) {
            String parent = p.parents().stream().map(String::trim).filter(failed::containsKey).findFirst().orElse(null);
            if (parent != null) {
                failed.put(p.name(), "requires pack '" + parent + "', which did not load");
                continue;
            }
            List<Pack> trial = new ArrayList<>(kept);
            trial.add(p);
            try {
                properties(trial);
                kept.add(p);
            } catch (RuntimeException e) {
                failed.put(p.name(), reason(e));
            }
        }
        return kept;
    }

    /**
     * The one rule for companion packs: a pack whose manifest says {@code includes: [a, b]} switches those packs on with it (the
     * {@code trading} pack brings its six source-system packs, where kind trade's routes and connectors live). A name written
     * {@code -name} is off: it is neither loaded nor brought in by an include. An include that cannot be read is reported by the load of
     * that name (Health: packsNotLoaded) and never stops the others.
     */
    List<String> expand(java.util.function.Function<String, Path> locate, List<String> enabled, com.ash.drishtiplatform.framework.common.resolution.ConfigResolution res) {
        java.util.Set<String> off = new java.util.LinkedHashSet<>();
        for (String name : enabled) {
            String n = name.trim();
            if (n.startsWith("-") && n.length() > 1) {
                off.add(n.substring(1).trim());
            }
        }
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        java.util.Deque<String> queue = new java.util.ArrayDeque<>();
        enabled.stream().map(String::trim).filter(n -> !n.isEmpty() && !n.startsWith("-")).forEach(queue::add);
        while (!queue.isEmpty()) {
            String n = queue.poll();
            if (off.contains(n) || !out.add(n)) {
                continue;
            }
            try {
                if (readAt(locate.apply(n), n, null, res).manifest().get("includes") instanceof List<?> inc) {
                    inc.forEach(x -> queue.add(String.valueOf(x).trim()));
                }
            } catch (RuntimeException e) {
                // unreadable: the load of this name reports it
            }
        }
        return new ArrayList<>(out);
    }

    private static String reason(RuntimeException e) {
        String m = e.getMessage();
        return m == null || m.isBlank() ? e.getClass().getSimpleName() : m;
    }

    /** Reads one pack the resolution finds; throws {@link IllegalStateException} when no layer has it. */
    public Pack readOne(com.ash.drishtiplatform.framework.common.resolution.ConfigResolution resolution, String name) {
        return readAt(locator(resolution).apply(name), name, null, resolution);
    }

    /** The pack folder of a name in a resolution, or a {@link IllegalStateException} naming the layers looked in (DRS-1041 / DRS-1043). */
    public static java.util.function.Function<String, Path> locator(com.ash.drishtiplatform.framework.common.resolution.ConfigResolution r) {
        return name -> {
            Path d = r.packDir(name);
            if (d != null) {
                return d;
            }
            String off = r.packs().off().get(name);
            throw new IllegalStateException(off != null
                    ? "pack '" + name + "' belongs to module " + off + ", which is off: switch it on in Admin -> Modules (DRS-1043)"
                    : "no pack '" + name + "': looked in the site's packs (" + r.settings().installedDir() + ", " + r.settings().siteDir()
                            + "), the modules that are on and the kernel's packs (" + r.settings().kernelDir() + ") (DRS-1041)");
        };
    }

    static java.util.function.Function<String, Path> byFolders(List<Path> dirs) {
        return name -> {
            com.ash.drishtiplatform.framework.common.support.PackFolders.requireOne(dirs, name);            // two domain folders of one root: refused, naming both
            Path dir = dirs.stream().filter(d -> Files.isRegularFile(d.resolve(name).normalize().resolve("pack.yaml"))).findFirst()
                    .orElse(dirs.get(dirs.size() - 1));
            return dir.resolve(name).normalize();
        };
    }

    private List<Pack> load(java.util.function.Function<String, Path> locate, List<String> enabled, com.ash.drishtiplatform.framework.common.resolution.ConfigResolution res) {
        Map<String, Pack> done = new LinkedHashMap<>();
        for (String name : expand(locate, enabled, res)) {
            String n = name.trim();
            if (!n.isEmpty()) {
                visit(locate, n, done, new java.util.ArrayDeque<>(), res);
            }
        }
        return new ArrayList<>(done.values());
    }

    /** The folders packs are looked for in: installed ones ({@code drishti.packs.installed-dir}) first, if it exists. */
    public static List<Path> dirs(String packsDir, String installedDir) {
        return dirs(packsDir, installedDir, null);
    }

    /**
     * The folders packs are looked for in, then the extra folders ({@code drishti.packs.extra-dirs}, comma-separated, such
     * as {@code examples/packs}): a pack there can be enabled by name and may extend the shipped packs, which win a name.
     */
    public static List<Path> dirs(String packsDir, String installedDir, String extraDirs) {
        List<Path> out = new ArrayList<>();
        if (installedDir != null && !installedDir.isBlank() && Files.isDirectory(Path.of(installedDir))) {
            out.addAll(com.ash.drishtiplatform.framework.common.support.PackFolders.roots(Path.of(installedDir).toAbsolutePath().normalize()));
        }
        out.addAll(com.ash.drishtiplatform.framework.common.support.PackFolders.roots(Path.of(packsDir).toAbsolutePath().normalize()));   // the packs folder and its domain folders
        if (extraDirs != null) {
            for (String e : extraDirs.split(",")) {
                Path x = e.isBlank() ? null : Path.of(e.trim()).toAbsolutePath().normalize();
                if (x != null && Files.isDirectory(x) && !out.contains(x)) {
                    out.addAll(com.ash.drishtiplatform.framework.common.support.PackFolders.roots(x));
                }
            }
        }
        return out;
    }

    /** Reads one pack from the first folder that has it; throws {@link IllegalStateException} when none does or the manifest is wrong. */
    public Pack readOne(List<Path> dirs, String name) {
        return readAt(byFolders(dirs).apply(name), name, null, null);
    }

    /** The names of the pack folders (those holding a {@code pack.yaml}) in the folders, the first folder winning a name. */
    public static List<String> folders(List<Path> dirs) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        for (Path d : dirs.stream().flatMap(x -> com.ash.drishtiplatform.framework.common.support.PackFolders.roots(x).stream()).distinct().toList()) {
            if (!Files.isDirectory(d)) {
                continue;
            }
            try (java.util.stream.Stream<Path> s = Files.list(d)) {
                s.filter(x -> Files.isRegularFile(x.resolve("pack.yaml"))).map(x -> x.getFileName().toString()).sorted().forEach(out::add);
            } catch (IOException e) {
                // an unreadable folder has no packs to offer
            }
        }
        return List.copyOf(out);
    }

    private void visit(java.util.function.Function<String, Path> locate, String name, Map<String, Pack> done, java.util.Deque<String> path,
            com.ash.drishtiplatform.framework.common.resolution.ConfigResolution res) {
        if (done.containsKey(name)) {
            return;
        }
        if (path.contains(name)) {
            throw new IllegalStateException("packs require each other in a cycle: " + String.join(" -> ", path) + " -> " + name);
        }
        path.addLast(name);
        String requiredBy = path.size() > 1 ? path.toArray(new String[0])[path.size() - 2] : null;
        Pack p = readAt(locate.apply(name), name, requiredBy, res);
        for (String r : p.parents()) {
            visit(locate, r.trim(), done, path, res);
        }
        path.removeLast();
        done.put(name, p);
    }

    private Pack readAt(Path packDir, String n, String requiredBy, com.ash.drishtiplatform.framework.common.resolution.ConfigResolution res) {
        Path manifest = packDir.resolve("pack.yaml");
        if (!Files.isRegularFile(manifest)) {
            throw new IllegalStateException("pack '" + n + "' not found at " + manifest
                    + (requiredBy == null ? "" : " (required by '" + requiredBy + "')"));
        }
        try {
            Map<String, Object> m = yaml.readValue(java.nio.file.Files.readAllBytes(manifest), new TypeReference<Map<String, Object>>() {});
            if (!n.equals(m.get("pack"))) {
                throw new IllegalStateException(manifest + " declares pack '" + m.get("pack") + "', expected '" + n + "'");
            }
            if (m.containsKey("bi")) {
                throw new IllegalStateException(n + "/pack.yaml: the key `bi:` is retired: use `rupaka:` (the same block, renamed)");
            }
            m = withModuleConnectors(manifest, n, m, res);
            return new Pack(n, String.valueOf(m.getOrDefault("version", "0")), String.valueOf(m.getOrDefault("title", n)),
                    String.valueOf(m.getOrDefault("description", "")), packDir.toAbsolutePath(), m);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            // a syntax error: say where (line and column) and which file, relative to the packs folder; waiting does not fix it
            var at = e.getLocation();
            String first = String.valueOf(e.getOriginalMessage()).lines().findFirst().orElse("");
            throw new IllegalStateException(n + "/pack.yaml has a syntax error" + (at == null || at.getLineNr() < 0 ? "" : " at line " + at.getLineNr() + ", column " + at.getColumnNr())
                    + ": " + first + "; fix the file and the pack is read again when it changes", e);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + manifest, e);
        }
    }

    /**
     * The manifest with the connector templates of the source modules that require the pack ({@link
     * com.ash.drishtiplatform.lake.config.ModuleConnectors}) among its own, where the pack does not declare that name: the template layer of a
     * source system's connectors (docs/guides/DATA_GUIDE.md, "Connector layers").
     */
    @SuppressWarnings("unchecked")
    static Map<String, Object> withModuleConnectors(Path manifest, String pack, Map<String, Object> m, com.ash.drishtiplatform.framework.common.resolution.ConfigResolution res) throws IOException {
        if (m.get("connectors") != null && !(m.get("connectors") instanceof Map<?, ?>)) {
            return m;                                                    // a list of names: no templates of its own, none added
        }
        List<String> kinds = new ArrayList<>();
        if (m.get("kinds") instanceof List<?> l) {
            l.forEach(k -> kinds.add(String.valueOf(k)));
        } else if (m.get("kinds") instanceof Map<?, ?> km) {
            km.keySet().forEach(k -> kinds.add(String.valueOf(k)));
        }
        // the resolution this load was given (a server's own), never another one in the same process
        Map<String, Map<String, Object>> mods = res != null ? res.templatesForKinds(kinds) : com.ash.drishtiplatform.lake.config.ModuleConnectors.forKinds(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime(), kinds);
        if (mods.isEmpty()) {
            return m;
        }
        Map<String, Object> conns = new LinkedHashMap<>(m.get("connectors") instanceof Map<?, ?> c ? (Map<String, Object>) c : Map.of());
        mods.forEach(conns::putIfAbsent);
        Map<String, Object> out = new LinkedHashMap<>(m);
        out.put("connectors", conns);
        return out;
    }

    /** The inheritance order of the given packs (they must include every pack they inherit from). */
    public static PackLineage lineage(List<Pack> packs) {
        Map<String, List<String>> parents = new LinkedHashMap<>();
        packs.forEach(p -> parents.put(p.name(), p.parents()));
        java.util.Set<String> inherited = new java.util.HashSet<>();
        parents.values().forEach(inherited::addAll);
        List<String> leaves = packs.stream().map(Pack::name).filter(n -> !inherited.contains(n)).toList();
        return new PackLineage(parents, leaves);
    }

    /** One definition of a named thing (a mnemonic, a role, …) by one pack: the properties it contributes. */
    private record Claim(String pack, Map<String, Object> props) {}

    /** Each kind's default connectors, in the packs' template order ({@code drishti.sources.defaults.<kind>}: a comma list). */
    public static final String DEFAULTS = "drishti.sources.defaults.";

    /** Flattened Spring properties for the given packs, lowest precedence. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> properties(List<Pack> packs) {
        PackLineage lineage = lineage(packs);
        List<String> order = lineage.order();                                  // most specific first
        List<Pack> general = new ArrayList<>(packs);
        general.sort(java.util.Comparator.comparingInt((Pack x) -> order.indexOf(x.name())).reversed());   // most general first
        Map<String, Object> p = new LinkedHashMap<>();
        Map<String, String> kindOwner = new LinkedHashMap<>();
        Map<String, Claim> claims = new LinkedHashMap<>();
        List<String> overrides = new ArrayList<>();
        int patterns = 0;
        int follows = 0;
        List<String> sutraDirs = new ArrayList<>();
        List<String> formats = new ArrayList<>();
        List<String> semantics = new ArrayList<>();
        List<String> samples = new ArrayList<>();
        Map<String, java.util.LinkedHashSet<String>> defaults = new java.util.TreeMap<>();
        for (Pack pack : general) {
            Map<String, Object> m = pack.manifest();
            List<Object> owned = (List<Object>) m.getOrDefault("kinds", List.of());
            for (int i = 0; i < owned.size(); i++) {
                claim(kindOwner, "kind " + owned.get(i), pack.name());         // a kind belongs to one pack: never overridden
                p.put("drishti.packs.kinds." + pack.name() + "[" + i + "]", owned.get(i));
            }
            for (Map.Entry<String, Object> e : map(m.get("mnemonics")).entrySet()) {
                if (RESERVED_WORDS.contains(e.getKey().toUpperCase(java.util.Locale.ROOT))) {
                    throw new IllegalStateException("pack '" + pack.name() + "' defines the mnemonic '" + e.getKey() + "', which is a reserved command word ("
                            + String.join(", ", RESERVED_WORDS) + "): choose another");
                }
                Map<String, Object> def = map(e.getValue());
                Map<String, Object> props = new LinkedHashMap<>();
                props.put("drishti.commands.mnemonics." + e.getKey() + ".kind", def.get("kind"));
                props.put("drishti.commands.mnemonics." + e.getKey() + ".label", def.getOrDefault("label", e.getKey()));
                offer(claims, overrides, lineage, "mnemonic " + e.getKey(), pack.name(), props);
            }
            Map<String, Object> graph = map(m.get("graph"));
            for (Object o : (List<Object>) graph.getOrDefault("id-patterns", List.of())) {
                Map<String, Object> ip = map(o);
                p.put("drishti.graph.id-patterns[" + patterns + "].pattern", ip.get("pattern"));
                p.put("drishti.graph.id-patterns[" + patterns + "].kind", ip.get("kind"));
                patterns++;
            }
            for (Map.Entry<String, Object> e : map(graph.get("fields")).entrySet()) {
                Map<String, Object> f = map(e.getValue());
                Object scope = f.get("scope");
                if (scope != null && !"all".equals(scope) && !"pack".equals(scope)) {
                    throw new IllegalStateException("pack '" + pack.name() + "': graph field " + e.getKey() + " has scope '" + scope
                            + "'; the scope is pack (this pack's kinds) or all (every kind, the default)");
                }
                // scope: pack is this pack's own claim and property, linking from its own kinds only: another pack's field of the same
                // name, scoped or not, stands beside it. A pack that owns no kinds has nothing to link from.
                boolean scoped = "pack".equals(scope);
                if (scoped && owned.isEmpty()) {
                    continue;
                }
                String base = "drishti.graph.fields." + e.getKey() + (scoped ? ".scoped." + pack.name() : "");
                Map<String, Object> props = new LinkedHashMap<>();
                props.put(base + ".kind", f.get("kind"));
                if (f.get("label") != null) {
                    props.put(base + ".label", f.get("label"));
                }
                if (scoped) {
                    for (int i = 0; i < owned.size(); i++) {
                        props.put(base + ".from[" + i + "]", owned.get(i));
                    }
                }
                offer(claims, overrides, lineage, "field " + e.getKey() + (scoped ? "@" + pack.name() : ""), pack.name(), props);
            }
            Map<String, Object> impact = map(graph.get("impact"));
            for (Object f : (List<Object>) impact.getOrDefault("follow", List.of())) {
                p.put("drishti.graph.impact.follow[" + follows++ + "]", f);
            }
            map(impact.get("measures")).forEach((kind, expr) -> p.put("drishti.graph.impact.measures." + kind, expr));   // general first: specific wins
            map(impact.get("formats")).forEach((kind, fmt) -> p.put("drishti.graph.impact.formats." + kind, fmt));
            map(graph.get("badges")).forEach((kind, expr) ->
                    offer(claims, overrides, lineage, "badge " + kind, pack.name(), Map.of("drishti.graph.badges." + kind, expr)));
            // columns: a kind's key fields, shown in pick lists (TRD MX-200000) and searches beside each entity
            for (Map.Entry<String, Object> e : map(m.get("columns")).entrySet()) {
                List<Object> cols = e.getValue() instanceof List<?> l ? (List<Object>) l : List.of();
                Map<String, Object> props = new LinkedHashMap<>();
                for (int i = 0; i < cols.size(); i++) {
                    props.put("drishti.search.columns." + e.getKey() + "[" + i + "]", String.valueOf(cols.get(i)));
                }
                offer(claims, overrides, lineage, "columns " + e.getKey(), pack.name(), props);
            }
            // pivot: the kinds whose search results and pick lists offer Pivot (the pivot screen) (true, or { fields, rows, columns,
            // values, filters, heat, chart }); kept as JSON, read and checked by the search engine (SearchProperties#pivotOf)
            for (Map.Entry<String, Object> e : map(m.get("pivot")).entrySet()) {
                Object v = e.getValue();
                if (!(v instanceof Boolean) && !(v instanceof Map<?, ?>)) {
                    throw new IllegalStateException("pack '" + pack.name() + "': pivot of " + e.getKey() + " is true, false or a mapping, not '" + v + "'");
                }
                String text;
                try {
                    text = v instanceof Boolean b ? b.toString() : JSON.writeValueAsString(v);
                } catch (IOException x) {
                    throw new UncheckedIOException(x);
                }
                offer(claims, overrides, lineage, "pivot " + e.getKey(), pack.name(), Map.of("drishti.search.pivot." + e.getKey(), text));
            }
            for (Map.Entry<String, Object> e : map(m.get("roles")).entrySet()) {
                Map<String, Object> r = map(e.getValue());
                Map<String, Object> props = new LinkedHashMap<>();
                List<Object> kinds = (List<Object>) r.getOrDefault("kinds", List.of());
                for (int i = 0; i < kinds.size(); i++) {
                    props.put("drishti.security.roles." + e.getKey() + ".kinds[" + i + "]", kinds.get(i));
                }
                for (String flag : new String[] {"raw", "author", "admin", "approve", "calc", "layout", "edit"}) {
                    if (r.get(flag) != null) {
                        props.put("drishti.security.roles." + e.getKey() + "." + flag, r.get(flag));
                    }
                }
                for (Map.Entry<String, Object> row : map(r.get("rows")).entrySet()) {                // a row rule by kind (KERNEL_AND_MODULES.md section 19.10)
                    props.put("drishti.security.roles." + e.getKey() + ".rows." + row.getKey(), row.getValue());
                }
                if (r.get("edit-systems") instanceof List<?> systems) {                              // the source systems whose records the role may write back to
                    for (int i = 0; i < systems.size(); i++) {
                        props.put("drishti.security.roles." + e.getKey() + ".edit-systems[" + i + "]", systems.get(i));
                    }
                }
                offer(claims, overrides, lineage, "role " + e.getKey(), pack.name(), props);
            }
            // connectors: the pack names site connectors. What it defines inline (and what its source modules bring) is the template
            // layer: in force as it is while the site has no file of that name, or only a generated file nobody edited; a site file in
            // force is merged over it in memory (ConnectorLayers) and its properties come from the connector files' source
            for (Map.Entry<String, Map<String, Object>> e : pack.connectorTemplates().entrySet()) {
                // the kinds a template names are the distribution's default binding of each (KERNEL_AND_MODULES.md section 5.5), whether
                // its file exists or not: the router reads them after the site's binding and the pack's route, never by the file
                ConnectorFiles.kindNames(e.getValue().get("kinds")).forEach(k -> defaults.computeIfAbsent(k, x -> new java.util.LinkedHashSet<>()).add(e.getKey()));
                if (connectorFiles != null && connectorFiles.exists(e.getKey()) && !ConnectorLayers.supersededFile(connectorFiles, e.getKey())) {
                    continue;
                }
                Map<String, Object> c = e.getValue();
                String base = "drishti.sources.connectors." + e.getKey();
                Map<String, Object> props = new LinkedHashMap<>();
                props.put(base + ".plugin", c.get("plugin"));
                if (c.get("enabled") != null) {
                    props.put(base + ".enabled", c.get("enabled"));
                }
                List<String> ck = ConnectorFiles.kindNames(c.get("kinds"));       // a reactive connector's kinds are a mapping (docs/connectors/types/reactive/README.md)
                for (int i = 0; i < ck.size(); i++) {
                    props.put(base + ".kinds[" + i + "]", ck.get(i));
                }
                flatten(base + ".settings.", map(c.get("settings")), props);
                String spec = ConnectorFiles.computeSetting(ConnectorFiles.computeOf(c));
                if (spec != null) {
                    props.put(base + ".settings." + ConnectorFiles.COMPUTE_SETTING, spec);
                }
                offer(claims, overrides, lineage, "connector " + e.getKey(), pack.name(), props);
            }
            // routes: which connector answers each of the pack's kinds (the query inside a pack picks the connector)
            for (Map.Entry<String, Object> e : map(m.get("routes")).entrySet()) {
                offer(claims, overrides, lineage, "route " + e.getKey(), pack.name(), Map.of("drishti.sources.routes." + e.getKey(), String.valueOf(e.getValue())));
            }
            addIfExists(sutraDirs, pack, m.getOrDefault("sutras", "sutras"));          // general first: a later directory may override a Sutra
            addIfExists(formats, pack, m.getOrDefault("formats", "config/formats.yaml")); // general first: later files win
            addIfExists(samples, pack, m.getOrDefault("samples", "samples"));
        }
        for (Pack pack : packs.stream().sorted(java.util.Comparator.comparingInt(x -> order.indexOf(x.name()))).toList()) {
            addIfExists(semantics, pack, pack.manifest().getOrDefault("semantics", "config/semantics.yaml"));   // specific first: first wins
        }
        claims.values().forEach(c -> p.putAll(c.props()));
        defaults.forEach((k, c) -> p.put(DEFAULTS + k, String.join(",", c)));
        indexed(p, "drishti.rachana.pack-dirs", sutraDirs);
        indexed(p, "drishti.rachana.pack-formats-files", formats);
        indexed(p, "drishti.inference.pack-semantics-files", semantics);
        aboutSources(p, packs, lineage, order);
        indexed(p, "drishti.packs.overrides", overrides);
        if (!samples.isEmpty()) {
            p.put("drishti.sources.plugins.demo.settings.dirs", String.join(",", samples));
        }
        p.put("drishti.packs.loaded", String.join(",", packs.stream().map(Pack::name).toList()));
        return p;
    }

    /**
     * Connector settings are flat strings; a pack may nest them for readability ({@code book-pnl: {from: trade}} is
     * {@code book-pnl.from: trade}). Lists become comma lists.
     */
    @SuppressWarnings("unchecked")
    public static void flatten(String prefix, Map<String, Object> settings, Map<String, Object> out) {
        settings.forEach((k, v) -> {
            if (v instanceof Map<?, ?> nested) {
                flatten(prefix + k + ".", (Map<String, Object>) nested, out);
            } else if (v instanceof List<?> list) {
                out.put(prefix + k, String.join(",", list.stream().map(String::valueOf).toList()));
            } else {
                out.put(prefix + k, String.valueOf(v));
            }
        });
    }

    /**
     * A pack defines {@code what}. Identical to what another pack defined: nothing to do. Different, from a related
     * pack: the more specific definition wins and the override is recorded. From an unrelated pack: an error.
     */
    private static void offer(Map<String, Claim> claims, List<String> overrides, PackLineage lineage, String what, String pack, Map<String, Object> props) {
        Claim prev = claims.get(what);
        if (prev == null) {
            claims.put(what, new Claim(pack, props));
            return;
        }
        if (prev.props().equals(props) || prev.pack().equals(pack)) {
            return;
        }
        String winner = lineage.winner(prev.pack(), pack);
        if (winner == null) {
            throw new IllegalStateException(what + " is defined by both pack '" + prev.pack() + "' and pack '" + pack
                    + "', which do not inherit from each other; declare it identically, or make one pack extend the other"
                    + (what.startsWith("field ") ? ", or give the field `scope: pack`" : ""));
        }
        String loser = winner.equals(pack) ? prev.pack() : pack;
        if (winner.equals(pack)) {
            claims.put(what, new Claim(pack, props));
        }
        overrides.add(what + ": " + winner + " overrides " + loser);
    }

    private static void claim(Map<String, String> owner, String what, String pack) {
        String prev = owner.putIfAbsent(what, pack);
        if (prev != null && !prev.equals(pack)) {
            throw new IllegalStateException(what + " is defined by both pack '" + prev + "' and pack '" + pack + "'");
        }
    }

    private static void addIfExists(List<String> into, Pack pack, Object rel) {
        Path path = pack.resolve(String.valueOf(rel));
        if (Files.exists(path)) {
            into.add(path.toString());
        }
    }

    /**
     * The about catalogue's view of the packs, most specific first: name, title, the about file (default {@code
     * config/about.yaml}) when it exists, the Sutra directory, the kinds the pack owns and the pack's lineage. A child's file
     * is read before its parents', so its entries win.
     */
    @SuppressWarnings("unchecked")
    private static void aboutSources(Map<String, Object> p, List<Pack> packs, PackLineage lineage, List<String> order) {
        List<Pack> specific = packs.stream().sorted(java.util.Comparator.comparingInt(x -> order.indexOf(x.name()))).toList();
        for (int i = 0; i < specific.size(); i++) {
            Pack pack = specific.get(i);
            String base = "drishti.about.packs[" + i + "].";
            p.put(base + "name", pack.name());
            if (pack.title() != null) {
                p.put(base + "title", pack.title());
            }
            Path file = pack.resolve(String.valueOf(pack.manifest().getOrDefault("about", "config/about.yaml")));
            if (Files.exists(file)) {
                p.put(base + "file", file.toString());
            }
            Path sutras = pack.resolve(String.valueOf(pack.manifest().getOrDefault("sutras", "sutras")));
            if (Files.exists(sutras)) {
                p.put(base + "sutra-dir", sutras.toString());
            }
            List<Object> owned = (List<Object>) pack.manifest().getOrDefault("kinds", List.of());
            indexed(p, base + "kinds", owned.stream().map(String::valueOf).toList());
            indexed(p, base + "lineage", lineage.linearisation(pack.name()));
        }
    }

    private static void indexed(Map<String, Object> p, String key, List<String> values) {
        for (int i = 0; i < values.size(); i++) {
            p.put(key + "[" + i + "]", values.get(i));
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }
}
