/*
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>. All rights reserved. Proprietary: see LICENSE.
 */
package com.ash.drishtiplatform.framework.rachana;

import com.ash.drishtiplatform.rachana.el.BusinessCalendar;
import com.ash.drishtiplatform.rachana.Rachana;
import com.ash.drishtiplatform.rachana.RachanaOptions;
import com.ash.drishtiplatform.rachana.el.ElCompiler;
import com.ash.drishtiplatform.rachana.el.FunctionProvider;
import com.ash.drishtiplatform.rachana.parse.BlockLibrary;
import com.ash.drishtiplatform.rachana.parse.SutraParser;
import com.ash.drishtiplatform.rachana.profile.Entities;
import com.ash.drishtiplatform.rachana.profile.Profile;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.function.Supplier;

/**
 * The holder of Drishti's one {@link Rachana} instance: Core plus the {@code drishti} profile (SPLIT_PLAN 8.3c, 8.3d, 8.3i). The profile adds what
 * Drishti's Sutras say and Core does not: {@code match} and {@code domain}, the panel kinds {@code links} and {@code provenance}, the
 * {@code kind} source form and form write-back ({@link Entities#addTo}), the UI kit's and packs' fragments (the one {@link BlockLibrary}), the
 * engine's functions (every {@link FunctionProvider}: the pivot engine's through {@link ServiceLoader}, a started module's through
 * {@link #addFunctions}) and the business calendars. The instance is immutable: starting or stopping a module builds a new one and swaps it in, so
 * a reader holds whatever {@link #current()} gave it. A compiler taken from an older instance does not see a later module's functions: take
 * {@link #compiler()} when compiling.
 */
public final class DrishtiRachana {

    /**
     * The language level of this server: the newest level the pinned Rachana reads ({@code Grammar.DEFAULT_LEVEL}, never a literal: the owner's rule is the
     * latest level everywhere). A Sutra keeps the level it declares: the packs' older Sutras read with the rules of their own level, a newer Sutra
     * may use the newer constructs.
     */
    public static final String LEVEL = com.ash.drishtiplatform.rachana.profile.Grammar.DEFAULT_LEVEL;

    private static final Object LOCK = new Object();
    private static final BlockLibrary BLOCKS = new BlockLibrary();
    /**
     * The started modules' functions by module id and function names, the latest registration in use: two servers in one JVM (a test's two
     * contexts) that both start a module never provide its functions twice, and one stopping leaves the other's in place.
     */
    private static final Map<String, java.util.Deque<FunctionProvider>> MODULES = new LinkedHashMap<>();
    /** The host kinds the started modules declare (Rachana level 1.4, SPEC 2.11.12: {@code bi.report}), by kind name; the newest declaration wins. */
    private static final Map<String, com.ash.drishtiplatform.rachana.model.HostKind> HOST_KINDS = new LinkedHashMap<>();
    /** The module that declared each of {@link #HOST_KINDS}, by kind name. */
    private static final Map<String, String> KIND_MODULES = new LinkedHashMap<>();
    /** The instances {@link #without} built, by the modules they leave out; dropped at every change of instance, at most {@link #WITHOUT_KEPT}. */
    private static final Map<java.util.Set<String>, Rachana> WITHOUT = new LinkedHashMap<>();
    private static final int WITHOUT_KEPT = 64;
    private static volatile RachanaOptions options = RachanaOptions.DEFAULTS;
    private static volatile Supplier<? extends Collection<String>> kinds = List::of;
    private static volatile Rachana current;
    /** The Rachana libraries ({@link DrishtiLibraries}): the bundled ones unless {@link #libraries} says otherwise. */
    private static volatile com.ash.drishtiplatform.rachana.lib.LibrarySet libraries = DrishtiLibraries.of(null);
    private static final List<com.ash.drishtiplatform.rachana.format.Formats> SERVED = new ArrayList<>();
    /** What {@link LiveCompiler#follow} built, dropped at every change of instance (held weakly: a closed context's go with it). */
    private static final java.util.Set<LiveCompiler.Follower<?>> FOLLOWERS = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    /** The functions of a module that was stopped, by name: the module's id (a Sutra calling one is told the module is off). */
    private static final Map<String, String> OFF = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.regex.Pattern UNKNOWN = java.util.regex.Pattern.compile("unknown function '([^']+)'(; known: [^\\n]*)?");

    private DrishtiRachana() {
    }

    /** The block library (the UI kit, pack and site fragments, and what started modules contribute). */
    public static BlockLibrary blocks() {
        return BLOCKS;
    }

    /** The block folders of each Sutra registry of this JVM, in the order they first loaded (see {@link #loadBlocks}). */
    private static final Map<Object, List<java.nio.file.Path>> BLOCK_DIRS = new LinkedHashMap<>();

    /**
     * Reads the blocks of {@code owner}'s folders (most general first) into {@link #blocks()}, together with the folders every other
     * registry of this JVM named: the library is one per JVM, so one server's reload never drops the blocks another server in the same
     * JVM reads (a test's two contexts, an in-JVM cluster). With one registry, as in a server, it is exactly that registry's folders.
     */
    public static List<com.ash.drishtiplatform.rachana.SutraProblem> loadBlocks(Object owner, List<java.nio.file.Path> dirs) {
        synchronized (BLOCK_DIRS) {
            BLOCK_DIRS.put(owner, List.copyOf(dirs));
            return BLOCKS.load(blockDirs());
        }
    }

    /** {@code owner} has closed: its folders no longer count, and the library is read again from the others' (if any). */
    public static void releaseBlocks(Object owner) {
        synchronized (BLOCK_DIRS) {
            if (BLOCK_DIRS.remove(owner) != null && !BLOCK_DIRS.isEmpty()) {
                BLOCKS.load(blockDirs());
            }
        }
    }

    private static List<java.nio.file.Path> blockDirs() {
        java.util.LinkedHashSet<java.nio.file.Path> all = new java.util.LinkedHashSet<>();
        BLOCK_DIRS.values().forEach(all::addAll);
        return List.copyOf(all);
    }

    /** The instance now: Core, the {@code drishti} profile, the functions registered so far. */
    public static Rachana current() {
        Rachana r = current;
        if (r == null) {
            synchronized (LOCK) {
                if (current == null) {
                    current = build();
                }
                r = current;
            }
        }
        return r;
    }

    /** A parser that reads Drishti's Sutras ({@code match}, {@code links}, ... accepted; blocks resolved through {@link #blocks()}). */
    public static SutraParser parser() {
        return current().parser();
    }

    /**
     * The compiler of the instance now (engine and module functions included). A reader that keeps a compiler takes {@link LiveCompiler}
     * instead, never this one's result.
     */
    public static ElCompiler compiler() {
        return current().compiler();
    }

    /**
     * The format table the server's readers hold (the Spring bean): the instance's live table ({@code Formats.live}). A pack reload swaps
     * its contents in place ({@link #reloadFormats}), so every holder sees the new names at its next read.
     */
    public static com.ash.drishtiplatform.rachana.format.Formats formats() {
        com.ash.drishtiplatform.rachana.format.Formats f = current().formats();
        synchronized (LOCK) {
            if (SERVED.stream().noneMatch(x -> x == f)) {
                SERVED.add(f);
            }
        }
        return f;
    }

    /**
     * The packs' formats files changed ({@code drishti.rachana.pack-formats-files}): every table handed out and the instance's own read
     * the bundled table, these files and the site file again; a later instance (a module started) reads the same files. Checked first: a
     * file that does not read refuses the reload and nothing changes.
     */
    public static Runnable prepareFormats(List<String> packFiles) {
        List<String> files = packFiles == null ? List.of() : List.copyOf(packFiles);
        com.ash.drishtiplatform.rachana.format.Formats.load(options.formatsFile(), files);         // throws before anything changes
        return () -> {
            synchronized (LOCK) {
                options = options.withFormats(options.formatsFile(), files);
                List<com.ash.drishtiplatform.rachana.format.Formats> tables = new ArrayList<>(SERVED);
                Rachana r = current;
                if (r != null && tables.stream().noneMatch(x -> x == r.formats())) {
                    tables.add(r.formats());
                }
                tables.forEach(t -> t.reload(files));
            }
        };
    }

    /** The settings (cache size, limits, the site's formats file, the packs' formats files), then a new instance. */
    public static void configure(RachanaOptions o, Supplier<? extends Collection<String>> servedKinds) {
        synchronized (LOCK) {
            options = o == null ? RachanaOptions.DEFAULTS : o;
            if (servedKinds != null) {
                kinds = servedKinds;
            }
            changed();
        }
    }

    /**
     * The process-wide settings now (options, served kinds) as an action that puts them back: a second context started in
     * the same JVM (the {@code sutra} command run in-process, as a test does) configures this class for itself, and its settings name its
     * own scratch folder, removed when it ends; the action leaves the first context's instance as it was.
     */
    public static Runnable keep() {
        synchronized (LOCK) {
            RachanaOptions o = options;
            Supplier<? extends Collection<String>> k = kinds;
            com.ash.drishtiplatform.rachana.lib.LibrarySet libs = libraries;
            return () -> {
                synchronized (LOCK) {
                    options = o;
                    kinds = k;
                    libraries = libs;
                    changed();
                }
            };
        }
    }

    /**
     * The Rachana libraries Sutras may declare ({@code libraries: [core@1]}, {@code use: core/record-card@1}): one resolver chain, the lock
     * that pins it ({@link DrishtiLibraries#of}); a new instance. Problems of a library (not found {@code DRS-2110}, not in the lock or
     * another major {@code DRS-2111}, invalid {@code DRS-2112}, not the pinned bytes {@code DRS-2113}) are reported where a Sutra uses it.
     */
    public static void libraries(com.ash.drishtiplatform.rachana.lib.LibrarySet set) {
        synchronized (LOCK) {
            libraries = set == null ? DrishtiLibraries.of(null) : set;
            changed();
        }
    }

    /** The libraries now (for the palette and the checks). */
    public static com.ash.drishtiplatform.rachana.lib.LibrarySet libraries() {
        return libraries;
    }

    /** The entity kinds this server serves (the schema's {@code match.kind} list); read each time a schema is built, so no new instance. */
    public static void servedKinds(Supplier<? extends Collection<String>> servedKinds) {
        kinds = servedKinds == null ? List::of : servedKinds;
    }

    /** From {@link RachanaProperties}: no setting is renamed. */
    public static RachanaOptions optionsOf(RachanaProperties props) {
        return RachanaOptions.DEFAULTS.withExpressionCacheSize(props.expressionCacheSize()).withExpressionLimits(props.expressionLimits())
                .withFormats(props.formatsFile(), props.packFormatsFiles());
    }

    /** The server's language level. */
    public static String level() {
        return LEVEL;
    }

    /**
     * The functions the platform and the started modules add to Sutra expressions ({@link #addFunctions}), by name, each with who provides it
     * ({@code call}: "the function catalogue"). BI's own expression catalogue does not hold them.
     */
    public static Map<String, String> hostFunctions() {
        Map<String, String> out = new java.util.TreeMap<>();
        synchronized (LOCK) {
            MODULES.values().forEach(d -> {
                FunctionProvider p = d.peek();
                if (p != null) {
                    p.functions().forEach(f -> out.putIfAbsent(f.name(), p.source()));
                }
            });
        }
        return out;
    }

    /**
     * A started module's functions join Core's table; the returned action takes them out (a stop), and a Sutra that still calls one is told
     * the module is off ({@link #drs(com.ash.drishtiplatform.rachana.SutraProblem)}).
     */
    public static Runnable addFunctions(String module, FunctionProvider provider) {
        List<String> names = provider.functions().stream().map(FunctionProvider.Provided::name).toList();
        String key = module + "\u001f" + String.join(",", names);
        synchronized (LOCK) {
            MODULES.computeIfAbsent(key, k -> new java.util.ArrayDeque<>()).push(provider);
            names.forEach(OFF::remove);
            changed();
        }
        return () -> {
            synchronized (LOCK) {
                java.util.Deque<FunctionProvider> d = MODULES.get(key);
                if (d != null) {
                    d.removeIf(x -> x == provider);
                    if (d.isEmpty()) {
                        MODULES.remove(key);
                        names.forEach(n -> OFF.put(n, module));
                    }
                }
                changed();
            }
        };
    }

    /**
     * A started module's host kinds join the {@code drishti} profile ({@code Profile.Builder.hostKind(HostKind.of(manifest))}, SPEC 2.11.12): each
     * manifest is a kind's declaration ({@code kind: <module>.<name>}, label, options, events, alt, doc), checked by Core; a kind must be named
     * after the module that declares it. The returned action takes them out again (a stop).
     *
     * @throws IllegalArgumentException a manifest Core refuses, or a kind not named {@code <module>.<name>}
     */
    public static Runnable addHostKinds(String module, List<? extends Map<String, ?>> manifests) {
        List<com.ash.drishtiplatform.rachana.model.HostKind> kinds = new ArrayList<>();
        for (Map<String, ?> m : manifests == null ? List.<Map<String, ?>>of() : manifests) {
            com.ash.drishtiplatform.rachana.model.HostKind k = com.ash.drishtiplatform.rachana.model.HostKind.of(m);
            if (!k.kind().startsWith(module + ".")) {
                throw new IllegalArgumentException("module " + module + " declares host kind '" + k.kind() + "': a module's kinds are named " + module + ".<name>");
            }
            kinds.add(k);
        }
        if (kinds.isEmpty()) {
            return () -> {};
        }
        synchronized (LOCK) {
            kinds.forEach(k -> {
                HOST_KINDS.put(k.kind(), k);
                KIND_MODULES.put(k.kind(), module);
            });
            changed();
        }
        hostKindsChanged();                                   // outside the lock: a registry reloading takes its own
        return () -> {
            synchronized (LOCK) {
                kinds.forEach(k -> {
                    if (HOST_KINDS.remove(k.kind(), k)) {
                        KIND_MODULES.remove(k.kind());
                    }
                });
                changed();
            }
            hostKindsChanged();
        };
    }

    private static final java.util.List<Runnable> KIND_LISTENERS = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * Calls {@code listener} after host kinds join or leave the profile (a registry that read its stored Sutras before the kinds joined reads them
     * again: a Sutra that places {@code bi.report} parses only once the kind is known). The returned action takes the listener away.
     */
    public static Runnable onHostKindsChanged(Runnable listener) {
        KIND_LISTENERS.add(listener);
        return () -> KIND_LISTENERS.remove(listener);
    }

    private static void hostKindsChanged() {
        KIND_LISTENERS.forEach(Runnable::run);
    }

    /** The host kinds the started modules declare, in the order they joined. */
    public static List<com.ash.drishtiplatform.rachana.model.HostKind> hostKinds() {
        synchronized (LOCK) {
            return List.copyOf(HOST_KINDS.values());
        }
    }

    /** Registers what {@link LiveCompiler#follow} built, to be dropped at the next change of instance. */
    static void follow(LiveCompiler.Follower<?> f) {
        synchronized (LOCK) {
            FOLLOWERS.add(f);
        }
    }

    /** The instance changes (under the lock): the next reader builds the new one; nothing built on the older one is kept. */
    private static void changed() {
        current = null;
        WITHOUT.clear();
        FOLLOWERS.forEach(LiveCompiler.Follower::forget);
    }

    /** Forgets everything (a test starting clean): no module functions, default settings, an empty block library. */
    public static void reset() {
        synchronized (LOCK) {
            MODULES.clear();
            HOST_KINDS.clear();
            KIND_MODULES.clear();
            OFF.clear();
            SERVED.clear();
            options = RachanaOptions.DEFAULTS;
            kinds = List::of;
            libraries = DrishtiLibraries.of(null);
            changed();
        }
    }

    /** Core's {@code RCH-} code as Drishti's {@code DRS-} one (the same number): the API edge's mapping (SPLIT_PLAN 8.3e, A1). */
    public static String drs(String code) {
        return code != null && code.startsWith("RCH-") ? "DRS-" + code.substring(4) : code;
    }

    /**
     * A problem with its code mapped by {@link #drs(String)}, and a call of a stopped module's function said as that: the module is off here
     * ({@link #offWords(String)}).
     */
    public static com.ash.drishtiplatform.rachana.SutraProblem drs(com.ash.drishtiplatform.rachana.SutraProblem p) {
        if (p == null) {
            return null;
        }
        String words = offWords(p.message());
        return (p.code() == null || !p.code().startsWith("RCH-")) && words.equals(p.message()) ? p
                : new com.ash.drishtiplatform.rachana.SutraProblem(drs(p.code()), p.severity(), words, p.location(), p.path(), p.range());
    }

    /**
     * An edit's outcome with each problem's code mapped by {@link #drs(String)}: the design operations ({@code /builder/edit}, a Design's
     * ops and its rebase) answer Drishti's {@code DRS-} codes as every other Sutra check does.
     */
    public static com.ash.drishtiplatform.rachana.design.ops.OpResult drs(com.ash.drishtiplatform.rachana.design.ops.OpResult r) {
        if (r == null || r.problems().stream().noneMatch(p -> p.code() != null && p.code().startsWith("RCH-"))) {
            return r;
        }
        List<com.ash.drishtiplatform.rachana.design.ops.OpProblem> mapped = r.problems().stream()
                .map(p -> new com.ash.drishtiplatform.rachana.design.ops.OpProblem(p.op(), p.name(), drs(p.code()), p.message(), p.line())).toList();
        return new com.ash.drishtiplatform.rachana.design.ops.OpResult(r.yaml(), mapped, r.applied());
    }

    /** A refusal's words with "unknown function 'f'" of a stopped module's function said as "the module is off". */
    public static String offWords(String message) {
        if (message == null || OFF.isEmpty()) {
            return message;
        }
        java.util.regex.Matcher m = UNKNOWN.matcher(message);
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String module = OFF.get(m.group(1));
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(module == null ? m.group()
                    : "the function '" + m.group(1) + "' is off: its module '" + module + "' is not running on this server"));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** The problems with their codes mapped. */
    public static List<com.ash.drishtiplatform.rachana.SutraProblem> drs(List<com.ash.drishtiplatform.rachana.SutraProblem> problems) {
        return problems == null ? null : problems.stream().map(DrishtiRachana::drs).toList();
    }

    /** The ids of the started modules that add functions or host kinds to the instance, in code-point order. */
    public static java.util.SortedSet<String> startedModules() {
        java.util.SortedSet<String> out = new java.util.TreeSet<>();
        synchronized (LOCK) {
            MODULES.keySet().forEach(k -> out.add(moduleOfKey(k)));
            out.addAll(KIND_MODULES.values());
        }
        return out;
    }

    /**
     * The instance now as it would be had {@code modules} never started: none of their functions, none of their host kinds. A check made for a
     * caller who is not entitled to a module compiles with this one, so the module's names are unknown to that caller exactly as the names of a
     * module that is not installed (no answer tells the two apart). Built once per set of modules and kept until the instance changes.
     */
    public static Rachana without(java.util.Collection<String> modules) {
        java.util.Set<String> out = modules == null ? java.util.Set.of() : new java.util.TreeSet<>(modules);
        out.retainAll(startedModules());
        if (out.isEmpty()) {
            return current();
        }
        synchronized (LOCK) {
            Rachana r = WITHOUT.get(out);
            if (r == null) {
                if (WITHOUT.size() >= WITHOUT_KEPT) {
                    WITHOUT.clear();
                }
                r = build(out);
                WITHOUT.put(java.util.Set.copyOf(out), r);
            }
            return r;
        }
    }

    private static String moduleOfKey(String key) {
        return key.substring(0, key.indexOf('\u001f'));
    }

    private static Rachana build() {
        return build(java.util.Set.of());
    }

    private static Rachana build(java.util.Set<String> leftOut) {
        List<FunctionProvider> providers = new ArrayList<>();
        for (FunctionProvider p : ServiceLoader.load(FunctionProvider.class)) {
            providers.add(p);
        }
        MODULES.forEach((k, d) -> {
            if (!leftOut.contains(moduleOfKey(k))) {
                providers.add(d.peek());
            }
        });
        Profile.Builder b = Entities.addTo(Profile.named("drishti"), () -> kinds.get(), BLOCKS)
                .functions(providers.toArray(FunctionProvider[]::new))
                .calendars(spec -> BusinessCalendar.of(spec));
        HOST_KINDS.forEach((name, k) -> {                            // the modules' host kinds (level 1.4: a 1.3 host parses none of them)
            String module = KIND_MODULES.get(name);
            if (module == null || !leftOut.contains(module)) {
                b.hostKind(k);
            }
        });
        Profile drishti = b.build();
        return Rachana.at(LEVEL, options, Profile.core(), drishti).libraries(libraries);   // the host names its level once; a Sutra uses fragments of its own level only
    }
}
