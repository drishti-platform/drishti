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
package com.ash.drishtiplatform.framework.common.resolution;

import com.ash.drishtiplatform.framework.common.resolution.PackResolver.Layer;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.FileVisitOption;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Where every module resource is (KERNEL_AND_MODULES.md section 18.3, "Module resources"): the definition and settings files of the kinds
 * {@code module-layout.yaml} declares ({@code resources:}: lenses, homes, feeds, tables, bi, reports, lakes, engines, acceptance), resolved with the
 * packs' waterfall. Three layers:
 * <ol>
 *   <li><b>the site</b>: the kind's site folder ({@code config/lenses}, its setting, e.g. {@code drishti.lenses-dir});</li>
 *   <li><b>the modules that are on</b>: {@code <module>/<folder>} in the folder the module boot gave each ({@link ModuleHomes}), the same
 *   door as packs; a module that is off brings no file ({@link Result#off});</li>
 *   <li><b>the kernel</b>: the release's own folder of the kind, when its readers read one apart from the site's (the same folder is read
 *   once, as the site's).</li>
 * </ol>
 * <b>The tie rule.</b> A file's name is its file name. For a {@code unique} kind (the definition files) a name is held by one layer only:
 * the same name in a second layer is a problem naming both paths (DRS-1044) and the shipped file (the module's, the kernel's) is read; a
 * site changes a module's file only through the override folder (section 18.10). The same name twice in one layer is a problem too, and
 * neither is read. For a {@code merge} kind (the engine files) every layer's file is read, the module's default first, then the site's,
 * key over key. The {@link Result#upgrade() upgrade report} names each site copy of a module's file: identical (safe to delete) or
 * different (move it to the override folder).
 *
 * <p>Pure: files are only listed and compared, never written. A reader keeps its own parsing; it is handed files in place of a folder.
 */
public final class ModuleResources {

    /** How the layers of a kind combine. */
    public enum Rule {
        /** A name is held by one layer: a definition file. */
        UNIQUE,
        /** Every layer's file is read, the module's default first, then the site's, key over key: a settings file. */
        MERGE
    }

    /**
     * Where one layer of a kind is when no one says.
     *
     * @param settings the settings that name it, the first set wins
     * @param fallback {@code config:<sub>} (the release's configuration folder) or {@code site:<sub>} (the site folder)
     */
    public record Folder(List<String> settings, String fallback) {
    }

    /**
     * One kind, as {@code module-layout.yaml} declares it.
     *
     * @param name   the kind ({@code lenses})
     * @param module its folder inside a module ({@code lenses}, {@code bi/tables})
     * @param site   the site's folder
     * @param kernel the release's folder apart from the site's, or null
     * @param files  the globs of its files, on the path under the layer's folder
     * @param rule   unique or merge
     */
    public record Kind(String name, String module, Folder site, Folder kernel, List<String> files, Rule rule) {

        /** Whether a path under a layer's folder ({@code sample/main.yaml}) is one of this kind's files. */
        public boolean matches(String rel) {
            Path p = Path.of(rel);
            return matchers().stream().anyMatch(m -> m.matches(p));
        }

        private List<PathMatcher> matchers() {
            return files.stream().map(g -> FileSystems.getDefault().getPathMatcher("glob:" + g)).toList();
        }

        /** How deep a layer's folder is walked: the deepest glob's segments, any depth for {@code **}. */
        int depth() {
            return files.stream().mapToInt(g -> g.contains("**") ? Integer.MAX_VALUE : g.split("/").length).max().orElse(1);
        }
    }

    /** The kinds, in the order {@code module-layout.yaml} lists them. */
    public static final List<Kind> KINDS = ModuleLayout.RESOURCES.stream().map(ModuleResources::kind).toList();

    /**
     * Where a kind's site and kernel folders are, absolute.
     *
     * @param site   the site's folder (null: the kind has none here)
     * @param kernel the release's folder apart from the site's (null: none, or the same as the site's)
     */
    public record Dirs(Path site, Path kernel) {
    }

    /**
     * One file, found.
     *
     * @param kind   its kind
     * @param name   its name (its file name)
     * @param layer  the layer it came from
     * @param module its module (null for the site and the kernel)
     * @param path   the file (absolute)
     * @param rel    its path under the layer's folder ({@code sample/main.yaml})
     */
    public record Located(String kind, String name, Layer layer, String module, Path path, String rel) {

        /** In words for Admin: {@code site}, {@code module:sample}, {@code kernel}. */
        public String origin() {
            return layer == Layer.MODULE ? "module:" + module : layer.name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * A name held by two layers of a unique kind.
     *
     * @param read    the file read (the shipped one)
     * @param skipped the file not read (the site's, or a module's of a kernel file's name)
     */
    public record Clash(Located read, Located skipped) {
    }

    /**
     * The answer.
     *
     * @param read     per kind, the files read: a unique kind's in name order; a merge kind's in reading order, per name the module's
     *                 default first, then the site's
     * @param off      per kind, a file of a module that is off: name to that module
     * @param clashes  every name held by two layers of a unique kind
     * @param problems what is wrong, each naming the paths
     * @param dirs     the site and kernel folders the answer was made from
     */
    public record Result(Map<String, List<Located>> read, Map<String, Map<String, String>> off, List<Clash> clashes, List<String> problems,
            Map<String, Dirs> dirs) {

        /** Nothing found: no kind has a folder. */
        public static Result empty() {
            return new Result(Map.of(), Map.of(), List.of(), List.of(), Map.of());
        }

        /** Every file of a kind read, in order (see {@link Result}). */
        public List<Located> all(String kind) {
            return read.getOrDefault(kind, List.of());
        }

        /** The file of a name read for a kind: a unique kind's one, a merge kind's last (the site's when it has one). */
        public Optional<Located> find(String kind, String name) {
            List<Located> l = layers(kind, name);
            return l.isEmpty() ? Optional.empty() : Optional.of(l.get(l.size() - 1));
        }

        /** Every file of a name read for a kind, in reading order (one for a unique kind). */
        public List<Located> layers(String kind, String name) {
            return all(kind).stream().filter(l -> l.name().equals(name)).toList();
        }

        /** Where a kind's name comes from, in words, for Admin and the command line. */
        public String why(String kind, String name) {
            List<Located> l = layers(kind, name);
            StringBuilder b = new StringBuilder(kind + " " + name + ": ");
            if (l.isEmpty()) {
                String m = off.getOrDefault(kind, Map.of()).get(name);
                if (m != null) {
                    return b.append("its module ").append(m).append(" is off").toString();
                }
                Dirs d = dirs.get(kind);
                return b.append("not found (looked in the site ").append(d == null ? "-" : d.site()).append(", the modules that are on")
                        .append(d == null || d.kernel() == null ? "" : ", the kernel " + d.kernel()).append(")").toString();
            }
            b.append(String.join(", then ", l.stream().map(x -> "read from " + x.origin() + " at " + x.path()).toList()));
            for (Clash c : clashes) {
                if (c.read().kind().equals(kind) && c.read().name().equals(name)) {
                    b.append("; ").append(c.skipped().origin()).append("'s copy at ").append(c.skipped().path()).append(" is not read (DRS-1044)");
                }
            }
            return b.toString();
        }

        /**
         * The upgrade report: one line per site copy of a module's file (a site edited a file in place before the module held it), {@code
         * identical: safe to delete} or {@code different: move to the override folder} with the path it takes there.
         */
        public List<String> upgrade() {
            List<String> out = new ArrayList<>();
            for (Clash c : clashes) {
                if (c.skipped().layer() != Layer.SITE) {
                    continue;
                }
                Located r = c.read();
                boolean same = same(r.path(), c.skipped().path());
                if (r.layer() == Layer.MODULE) {
                    Kind k = kind(r.kind()).orElseThrow();
                    out.add(c.skipped().path() + ": " + (same ? "identical: safe to delete (the module " + r.module() + " ships it at " + r.path() + ")"
                            : "different: move to the override folder as " + r.module() + "/" + k.module() + "/" + r.rel()
                            + " (drishti.overrides.dir), then delete it; the module's " + r.path() + " is read until then"));
                } else {
                    out.add(c.skipped().path() + ": " + (same ? "identical: safe to delete (the release ships it at " + r.path() + ")"
                            : "different: the release's " + r.path() + " is read; rename yours to add it as a file of its own"));
                }
            }
            return out;
        }
    }

    private ModuleResources() {
    }

    /**
     * The text of a file that merges: the one layer's own text, as it is; several layers (module default, then the site's), key over key, the
     * later layer's value over the earlier's, a mapping into a mapping (the merge rule of the {@code engines} kind).
     */
    public static String merged(List<Path> layers) throws java.io.IOException {
        if (layers.size() == 1) {
            return Files.readString(layers.get(0), java.nio.charset.StandardCharsets.UTF_8);
        }
        com.fasterxml.jackson.databind.ObjectMapper yaml = new com.fasterxml.jackson.databind.ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory());
        Map<String, Object> out = new LinkedHashMap<>();
        for (Path p : layers) {
            mergeInto(out, yaml.readValue(Files.readString(p, java.nio.charset.StandardCharsets.UTF_8), Map.class));
        }
        return yaml.writeValueAsString(out);
    }

    @SuppressWarnings("unchecked")
    private static void mergeInto(Map<String, Object> base, Map<?, ?> over) {
        if (over == null) {
            return;
        }
        over.forEach((k, v) -> {
            String key = String.valueOf(k);
            if (v instanceof Map<?, ?> vm && base.get(key) instanceof Map<?, ?> bm) {
                Map<String, Object> copy = new LinkedHashMap<>((Map<String, Object>) bm);
                mergeInto(copy, vm);
                base.put(key, copy);
            } else {
                base.put(key, v);
            }
        });
    }

    /** A kind by name. */
    public static Optional<Kind> kind(String name) {
        return KINDS.stream().filter(k -> k.name().equals(name)).findFirst();
    }

    /**
     * The site and kernel folders of every kind, from a process's or a server's settings (null when not set): each layer's first setting
     * that is set, else its fallback under {@code drishti.config.dir} ({@code config:}) or {@code drishti.site.dir} ({@code site:}, the
     * configuration folder when no site folder is named).
     */
    public static Map<String, Dirs> dirs(Function<String, String> property) {
        String config = set(property.apply(com.ash.drishtiplatform.framework.common.support.Roots.CONFIG));
        String site = set(property.apply(com.ash.drishtiplatform.framework.common.support.Roots.SITE));
        Function<String, Path> configDir = sub -> config != null ? abs(config).resolve(sub) : rooted(() -> com.ash.drishtiplatform.framework.common.support.Roots.config(sub));
        Function<String, Path> siteDir = sub -> site != null ? abs(site).resolve(sub) : config != null ? abs(config).resolve(sub)
                : rooted(() -> com.ash.drishtiplatform.framework.common.support.Roots.site(sub));
        Map<String, Dirs> out = new LinkedHashMap<>();
        for (Kind k : KINDS) {
            Path s = folder(k.site(), property, configDir, siteDir);
            Path kr = k.kernel() == null ? null : folder(k.kernel(), property, configDir, siteDir);
            out.put(k.name(), new Dirs(s, kr == null || kr.equals(s) ? null : kr));
        }
        return out;
    }

    /** The folders of a checkout or a site whose configuration folder is {@code config} (the developer layout: the site is that folder). */
    public static Map<String, Dirs> dirsOf(Path config) {
        Path c = config.toAbsolutePath().normalize();
        return dirs(k -> com.ash.drishtiplatform.framework.common.support.Roots.CONFIG.equals(k) || com.ash.drishtiplatform.framework.common.support.Roots.SITE.equals(k) ? c.toString() : null);
    }

    /**
     * Resolves every kind.
     *
     * @param dirs    the site and kernel folders, by kind (a kind with none is resolved from the modules only)
     * @param modules every module found (the boot's), by id
     * @param active  whether a module is on
     */
    public static Result resolve(Map<String, Dirs> dirs, Map<String, PackResolver.Module> modules, Predicate<String> active) {
        return resolve(dirs, modules, active, null);
    }

    /** As above for the kinds named only ({@code null}: every kind): the folders of those kinds are looked at now. */
    public static Result resolve(Map<String, Dirs> dirs, Map<String, PackResolver.Module> modules, Predicate<String> active, java.util.Set<String> only) {
        Map<String, List<Located>> read = new LinkedHashMap<>();
        Map<String, Map<String, String>> off = new LinkedHashMap<>();
        List<Clash> clashes = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        for (Kind k : KINDS) {
            if (only != null && !only.contains(k.name())) {
                continue;
            }
            Dirs d = dirs.getOrDefault(k.name(), new Dirs(null, null));
            Map<String, Located> site = layer(k, list(k, d.site()), Layer.SITE, null, "the site", problems);
            Map<String, Located> kernel = layer(k, list(k, d.kernel()), Layer.KERNEL, null, "the kernel", problems);
            Map<String, List<Located>> found = new TreeMap<>();
            Map<String, String> kindOff = new TreeMap<>();
            for (PackResolver.Module m : modules.values()) {
                Path folder = m.home().resolve(k.module()).normalize();
                if (!folder.startsWith(m.home())) {
                    problems.add("the module " + m.id() + ": its " + k.name() + " folder " + k.module() + " is outside the module's folder " + m.home());
                    continue;
                }
                for (Map.Entry<String, Path> f : list(k, folder).entrySet()) {
                    Located l = new Located(k.name(), Path.of(f.getKey()).getFileName().toString(), Layer.MODULE, m.id(), f.getValue(), f.getKey());
                    if (active.test(m.id())) {
                        found.computeIfAbsent(l.name(), x -> new ArrayList<>()).add(l);
                    } else {
                        kindOff.putIfAbsent(l.name(), m.id());
                    }
                }
            }
            Map<String, Located> mods = new TreeMap<>();
            found.forEach((name, at) -> {
                if (at.size() > 1) {
                    problems.add(twice(k, name, "the modules", at));
                } else {
                    mods.put(name, at.get(0));
                }
            });
            List<Located> out = new ArrayList<>();
            if (k.rule() == Rule.MERGE) {
                java.util.Set<String> names = new java.util.TreeSet<>();
                names.addAll(kernel.keySet());
                names.addAll(mods.keySet());
                names.addAll(site.keySet());
                for (String n : names) {
                    Stream.of(kernel.get(n), mods.get(n), site.get(n)).filter(java.util.Objects::nonNull).forEach(out::add);
                }
            } else {
                Map<String, Located> shipped = new TreeMap<>(kernel);
                for (Located m : mods.values()) {
                    Located had = shipped.get(m.name());
                    if (had == null) {
                        shipped.put(m.name(), m);
                    } else {
                        clashes.add(new Clash(had, m));
                        problems.add(clash(k, m, had));
                    }
                }
                for (Located s : site.values()) {
                    Located had = shipped.get(s.name());
                    if (had == null) {
                        shipped.put(s.name(), s);
                    } else {
                        clashes.add(new Clash(had, s));
                        problems.add(clash(k, s, had));
                    }
                }
                out.addAll(shipped.values());
            }
            java.util.Set<String> readNames = new java.util.HashSet<>(out.stream().map(Located::name).toList());
            kindOff.keySet().removeIf(readNames::contains);
            read.put(k.name(), List.copyOf(out));
            off.put(k.name(), kindOff);
        }
        return new Result(read, off, List.copyOf(clashes), List.copyOf(problems), Map.copyOf(dirs));
    }

    private static Map<String, Located> layer(Kind k, Map<String, Path> files, Layer layer, String module, String where, List<String> problems) {
        Map<String, List<Located>> found = new TreeMap<>();
        files.forEach((rel, p) -> {
            Located l = new Located(k.name(), Path.of(rel).getFileName().toString(), layer, module, p, rel);
            found.computeIfAbsent(l.name(), x -> new ArrayList<>()).add(l);
        });
        Map<String, Located> out = new TreeMap<>();
        found.forEach((name, at) -> {
            if (at.size() > 1) {
                problems.add(twice(k, name, where, at));
            } else {
                out.put(name, at.get(0));
            }
        });
        return out;
    }

    private static String twice(Kind k, String name, String where, List<Located> at) {
        return "DRS-1044: the " + k.name() + " file '" + name + "' is in two places of " + where + ": "
                + String.join(" and ", at.stream().map(l -> l.path() + (l.module() == null ? "" : " (module " + l.module() + ")")).toList())
                + "; neither is read (keep one, rename or remove the other)";
    }

    private static String clash(Kind k, Located mine, Located shipped) {
        String whose = mine.layer() == Layer.SITE ? "the site's" : "the module " + mine.module() + "'s";
        String theirs = shipped.layer() == Layer.KERNEL ? "the kernel's" : "the module " + shipped.module() + "'s";
        String how = shipped.layer() == Layer.MODULE && mine.layer() == Layer.SITE
                ? "to change it, put the change in the override folder as " + shipped.module() + "/" + k.module() + "/" + shipped.rel()
                        + " (drishti.overrides.dir), then delete the site's copy"
                : "rename it to add it as a file of its own";
        return "DRS-1044: " + whose + " " + k.name() + " file " + mine.path() + " has the name of " + theirs + " file " + shipped.path()
                + ": " + theirs + " is read and " + whose + " is not; " + how;
    }

    /** A layer folder's files of a kind: path under the folder ({@code /}-separated) to the file, in path order; none for no folder. */
    static Map<String, Path> list(Kind k, Path dir) {
        Map<String, Path> out = new TreeMap<>();
        if (dir == null || !Files.isDirectory(dir)) {
            return out;
        }
        // a linked folder is followed (a site whose folder, or one module's folder in it, is a link to the shipped files)
        try (Stream<Path> s = Files.walk(dir, k.depth(), FileVisitOption.FOLLOW_LINKS)) {
            for (Path f : s.filter(Files::isRegularFile).toList()) {
                String rel = dir.relativize(f).toString().replace('\\', '/');
                if (k.matches(rel)) {
                    out.put(rel, f.toAbsolutePath().normalize());
                }
            }
        } catch (IOException | java.io.UncheckedIOException e) {
            return out;                                                // an unreadable folder has nothing to offer
        }
        return out;
    }

    private static boolean same(Path a, Path b) {
        try {
            return Files.mismatch(a, b) == -1L;
        } catch (IOException e) {
            return false;
        }
    }

    private static Kind kind(Map<?, ?> m) {
        String name = String.valueOf(m.get("kind"));
        Object files = m.get("files");
        return new Kind(name, String.valueOf(m.get("module")), folder(m.get("site"), name), m.get("kernel") == null ? null : folder(m.get("kernel"), name),
                files instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of(),
                "merge".equals(String.valueOf(m.get("rule"))) ? Rule.MERGE : Rule.UNIQUE);
    }

    private static Folder folder(Object o, String kind) {
        if (!(o instanceof Map<?, ?> m) || m.get("default") == null) {
            throw new IllegalStateException("module-layout.yaml: the resource kind " + kind + " has a layer with no default");
        }
        List<String> settings = m.get("settings") instanceof List<?> l ? l.stream().map(String::valueOf).toList() : List.of();
        return new Folder(settings, String.valueOf(m.get("default")));
    }

    private static Path folder(Folder f, Function<String, String> property, Function<String, Path> configDir, Function<String, Path> siteDir) {
        for (String s : f.settings()) {
            String v = set(property.apply(s));
            if (v != null) {
                return abs(v);
            }
        }
        String[] parts = f.fallback().split(":", 2);
        return "site".equals(parts[0]) ? siteDir.apply(parts[1]) : configDir.apply(parts[1]);
    }

    private static String set(String v) {
        return v == null || v.isBlank() || v.contains("${") ? null : v.strip();
    }

    private static Path abs(String v) {
        Path p = Path.of(v);
        if (!p.isAbsolute()) {
            try {
                return com.ash.drishtiplatform.framework.common.support.Roots.anchored(v).toAbsolutePath().normalize();
            } catch (RuntimeException e) {
                return p.toAbsolutePath().normalize();
            }
        }
        return p.normalize();
    }

    private static Path rooted(java.util.function.Supplier<String> s) {
        try {
            return abs(s.get());
        } catch (RuntimeException e) {
            return null;                                               // no install folder named: the kind has no such folder here
        }
    }

    /** The kinds' names, for messages. */
    public static List<String> names() {
        return KINDS.stream().map(Kind::name).toList();
    }
}
