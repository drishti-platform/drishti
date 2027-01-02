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
    /** The instances {@link #seenBy} built, by what they allow; dropped at every change of instance or of the blocks, at most {@link #WITHOUT_KEPT}. */
    private static final Map<Allowed, Rachana> WITHOUT = new LinkedHashMap<>();
    /** Counts the changes of instance and of the blocks (under {@link #LOCK}): {@link #seenBy} asks its tests outside the lock and checks this after. */
    private static long generation;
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
    private static final java.util.regex.Pattern OFF_SAID = java.util.regex.Pattern.compile(
            "the function '([^']+)' is off: its module '([^']*)' is not running on this server");
    private static final java.util.regex.Pattern LISTED = java.util.regex.Pattern.compile("(known: |expected one of )([^\\n\\]]*)");
    private static final java.util.regex.Pattern DID_YOU_MEAN = java.util.regex.Pattern.compile("; did you mean ([A-Za-z0-9_.]+)\\?");
    private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[A-Za-z0-9_.]+");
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
            try {
                return BLOCKS.load(blockDirs());
            } finally {
                blocksChanged();
            }
        }
    }

    /** {@code owner} has closed: its folders no longer count, and the library is read again from the others' (if any). */
    public static void releaseBlocks(Object owner) {
        synchronized (BLOCK_DIRS) {
            if (BLOCK_DIRS.remove(owner) != null && !BLOCK_DIRS.isEmpty()) {
                BLOCKS.load(blockDirs());
                blocksChanged();
            }
        }
    }

    /** The blocks changed: an instance for one caller allows the packs it was built with only, so none is kept past this. */
    private static void blocksChanged() {
        synchronized (LOCK) {
            generation++;
            WITHOUT.clear();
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
        generation++;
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
        return drs(p, module -> true);
    }

    /** {@link #drs(com.ash.drishtiplatform.rachana.SutraProblem)} for one caller: a stopped module is named as off only when {@code entitled} says so. */
    public static com.ash.drishtiplatform.rachana.SutraProblem drs(com.ash.drishtiplatform.rachana.SutraProblem p, java.util.function.Predicate<String> entitled) {
        return drs(p, entitled, module -> true);
    }

    /**
     * {@link #drs(com.ash.drishtiplatform.rachana.SutraProblem, java.util.function.Predicate)} for one caller who {@code uses} only some
     * modules: the lists in the words ({@link #seenWords}) name no function or host kind of a module they may not use.
     */
    public static com.ash.drishtiplatform.rachana.SutraProblem drs(com.ash.drishtiplatform.rachana.SutraProblem p, java.util.function.Predicate<String> entitled,
            java.util.function.Predicate<String> uses) {
        if (p == null) {
            return null;
        }
        String words = seenWords(offWords(p.message(), entitled), uses);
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
        return offWords(message, module -> true);
    }

    /**
     * A refusal's words as one caller reads them, the one place a stopped module is named: "unknown function 'f'" of a stopped module's
     * function is said as "the module is off" when the caller is {@code entitled} to that module (modules just work), and words already saying
     * a module is off are said as the plain unknown function to anyone who is not: a module they are not entitled to is never named to them.
     */
    public static String offWords(String message, java.util.function.Predicate<String> entitled) {
        if (message == null) {
            return null;
        }
        java.util.regex.Matcher o = OFF_SAID.matcher(message);
        StringBuilder plain = new StringBuilder();
        while (o.find()) {
            o.appendReplacement(plain, java.util.regex.Matcher.quoteReplacement(entitled.test(o.group(2)) ? o.group() : "unknown function '" + o.group(1) + "'"));
        }
        o.appendTail(plain);
        if (OFF.isEmpty()) {
            return plain.toString();
        }
        java.util.regex.Matcher m = UNKNOWN.matcher(plain.toString());
        StringBuilder out = new StringBuilder();
        while (m.find()) {
            String module = OFF.get(m.group(1));
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(module == null || !entitled.test(module) ? m.group()
                    : "the function '" + m.group(1) + "' is off: its module '" + module + "' is not running on this server"));
        }
        m.appendTail(out);
        return out.toString();
    }

    /** The problems with their codes mapped. */
    public static List<com.ash.drishtiplatform.rachana.SutraProblem> drs(List<com.ash.drishtiplatform.rachana.SutraProblem> problems) {
        return drs(problems, module -> true);
    }

    /** The problems with their codes mapped, as one caller reads them ({@link #offWords(String, java.util.function.Predicate)}). */
    public static List<com.ash.drishtiplatform.rachana.SutraProblem> drs(List<com.ash.drishtiplatform.rachana.SutraProblem> problems,
            java.util.function.Predicate<String> entitled) {
        return drs(problems, entitled, module -> true);
    }

    /** The problems as one caller reads them: off words by {@code entitled}, lists by {@code uses} ({@link #seenWords}). */
    public static List<com.ash.drishtiplatform.rachana.SutraProblem> drs(List<com.ash.drishtiplatform.rachana.SutraProblem> problems,
            java.util.function.Predicate<String> entitled, java.util.function.Predicate<String> uses) {
        return problems == null ? null : problems.stream().map(p -> drs(p, entitled, uses)).toList();
    }

    /**
     * A refusal's words with the names it lists ("; known: a, b", "expected one of a, b", "; did you mean a?") cut to what the caller may
     * use: a function or host kind of a started module they may not use ({@code uses} false) is left out, as a name that does not exist.
     */
    public static String seenWords(String message, java.util.function.Predicate<String> uses) {
        if (message == null || !LISTED.matcher(message).find() && !DID_YOU_MEAN.matcher(message).find()) {
            return message;                                                  // nothing listed: nothing to cut
        }
        java.util.Set<String> hidden = new java.util.HashSet<>();
        synchronized (LOCK) {
            MODULES.forEach((k, d) -> {
                FunctionProvider p = d.peek();
                if (p != null && !uses.test(moduleOfKey(k))) {
                    p.functions().forEach(f -> hidden.add(plainName(f.name())));
                }
            });
            KIND_MODULES.forEach((kind, module) -> {
                if (!uses.test(module)) {
                    hidden.add(plainName(kind));
                }
            });
        }
        if (hidden.isEmpty()) {
            return message;
        }
        java.util.regex.Matcher d = DID_YOU_MEAN.matcher(message);
        StringBuilder out = new StringBuilder();
        while (d.find()) {
            d.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(hidden.contains(plainName(d.group(1))) ? "" : d.group()));
        }
        d.appendTail(out);
        java.util.regex.Matcher m = LISTED.matcher(out.toString());
        StringBuilder cut = new StringBuilder();
        while (m.find()) {
            List<String> kept = new ArrayList<>();
            String rest = "";
            String[] items = m.group(2).split(", ", -1);
            for (int i = 0; i < items.length; i++) {
                java.util.regex.Matcher n = NAME.matcher(items[i]);
                String name = n.lookingAt() ? n.group() : items[i];
                if (i == items.length - 1) {
                    rest = items[i].substring(name.length());         // what follows the list (" at 3", "]", ")")
                }
                if (!hidden.contains(plainName(name))) {
                    kept.add(name);
                }
            }
            m.appendReplacement(cut, java.util.regex.Matcher.quoteReplacement(m.group(1) + String.join(", ", kept) + rest));
        }
        m.appendTail(cut);
        return cut.toString();
    }

    /** A name as the engine may spell it (lower_snake or lowerCamel): lower case without underscores. */
    private static String plainName(String name) {
        return name.replace("_", "").toLowerCase(java.util.Locale.ROOT);
    }

    /** The module that declared the host kind {@code kind}, or null when no started module declares it. */
    public static String moduleOfHostKind(String kind) {
        synchronized (LOCK) {
            return KIND_MODULES.get(kind);
        }
    }

    /**
     * What one caller may use, asked of each name: a started module (its functions and host kinds), a Rachana library, a pack (the first part
     * of a pack fragment's name, {@code <pack>/<name>}). The kit's and the site's fragments (no pack) are everyone's.
     */
    public record Seen(java.util.function.Predicate<String> module, java.util.function.Predicate<String> library, java.util.function.Predicate<String> pack) {
    }

    /**
     * What an instance for one caller allows, in code-point order (the key of {@link #WITHOUT}): the started modules, listed libraries and
     * loaded packs their tests accepted. A name not among them (one that appeared since) is not in the instance.
     */
    private record Allowed(java.util.SortedSet<String> modules, java.util.SortedSet<String> libraries, java.util.SortedSet<String> packs) {
    }

    /**
     * The instance now as one caller may use it: as if the modules they may not use had never started (none of their functions, none of their
     * host kinds), with no Rachana library and no pack fragment they may not see. A check made for the caller compiles with this one, so a
     * name they may not use is unknown to them exactly as a name that does not exist (no answer tells the two apart), and a fragment they may
     * use never expands with one they may not.
     *
     * <p>The names are read under the instance's lock, the caller's tests are asked outside it (they may ask the access registry, which takes
     * its own locks), and the lock is taken again to use the answer: when the instance or the blocks changed meanwhile the names are read once
     * more; when they changed again, this call gets an instance of what it asked about only (a module started since is not in it), not kept.
     * Instances are built from the allowed names only, never from a caller's test, so one serves every caller allowed the same names; the
     * instance now when nothing is refused. Libraries that cannot be listed are offered to no caller who is refused anything.
     */
    public static Rachana seenBy(Seen seen) {
        for (int attempt = 0; ; attempt++) {
            long asked;
            java.util.SortedSet<String> modules = new java.util.TreeSet<>();
            java.util.SortedSet<String> packs = new java.util.TreeSet<>();
            com.ash.drishtiplatform.rachana.lib.LibrarySet libs;
            synchronized (LOCK) {
                asked = generation;
                MODULES.keySet().forEach(k -> modules.add(moduleOfKey(k)));
                modules.addAll(KIND_MODULES.values());
                for (com.ash.drishtiplatform.rachana.parse.SutraBlocks.Block b : BLOCKS.blocks()) {
                    String pack = packOf(b.name());
                    if (pack != null) {
                        packs.add(pack);
                    }
                }
                libs = libraries;
            }
            java.util.SortedSet<String> names = new java.util.TreeSet<>();
            boolean listed = true;
            try {
                libs.resolver().list().forEach(r -> names.add(r.name()));
            } catch (RuntimeException e) {
                listed = false;
            }
            Allowed a = new Allowed(only(modules, seen.module()), only(names, seen.library()), only(packs, seen.pack()));
            boolean everything = listed && a.modules().size() == modules.size() && a.libraries().size() == names.size() && a.packs().size() == packs.size();
            synchronized (LOCK) {
                boolean same = asked == generation;
                if (!same && attempt == 0) {
                    continue;
                }
                if (same && everything) {
                    return current();
                }
                if (!same) {
                    return build(a);
                }
                Rachana r = WITHOUT.get(a);
                if (r == null) {
                    if (WITHOUT.size() >= WITHOUT_KEPT) {
                        WITHOUT.clear();
                    }
                    r = build(a);
                    WITHOUT.put(a, r);
                }
                return r;
            }
        }
    }

    private static java.util.SortedSet<String> only(java.util.SortedSet<String> names, java.util.function.Predicate<String> test) {
        java.util.SortedSet<String> out = new java.util.TreeSet<>();
        for (String n : names) {
            if (test.test(n)) {
                out.add(n);
            }
        }
        return java.util.Collections.unmodifiableSortedSet(out);
    }

    /** The pack of a fragment name {@code <pack>/<name>}, or null (the kit's and the site's). */
    private static String packOf(String blockName) {
        int slash = blockName == null ? -1 : blockName.indexOf('/');
        return slash > 0 ? blockName.substring(0, slash) : null;
    }

    private static String moduleOfKey(String key) {
        return key.substring(0, key.indexOf('\u001f'));
    }

    /** The block library as a caller sees it: a pack fragment of a pack they may not see is not found (read live, so a pack loaded later is judged too). */
    public static com.ash.drishtiplatform.rachana.parse.FragmentResolver blocksSeen(java.util.function.Predicate<String> pack) {
        java.util.function.Predicate<String> mine = name -> {
            String p = packOf(name);
            return p == null || pack.test(p);
        };
        return new com.ash.drishtiplatform.rachana.parse.FragmentResolver() {
            @Override
            public java.util.Optional<com.ash.drishtiplatform.rachana.parse.SutraBlocks.Block> find(String ref) {
                return BLOCKS.find(ref).filter(blk -> mine.test(blk.name()));
            }

            @Override
            public Collection<String> names() {
                return BLOCKS.names().stream().filter(n -> mine.test(n) && BLOCKS.find(n).map(blk -> mine.test(blk.name())).orElse(true)).toList();
            }

            @Override
            public java.util.Optional<String> contract(com.ash.drishtiplatform.rachana.parse.SutraBlocks.Block fragment, String name) {
                return BLOCKS.contract(fragment, name);
            }
        };
    }

    /** The libraries as a caller sees them: one they may not see resolves nowhere, as a library that is not installed; the lock is the same. */
    private static com.ash.drishtiplatform.rachana.lib.LibrarySet librariesSeen(com.ash.drishtiplatform.rachana.lib.LibrarySet set,
            java.util.function.Predicate<String> library) {
        com.ash.drishtiplatform.rachana.lib.LibraryResolver all = set.resolver();
        com.ash.drishtiplatform.rachana.lib.LibrarySet seen = com.ash.drishtiplatform.rachana.lib.LibrarySet.of(new com.ash.drishtiplatform.rachana.lib.LibraryResolver() {
            @Override
            public java.util.Optional<com.ash.drishtiplatform.rachana.lib.LibraryBundle> resolve(String name, String version) {
                return library.test(name) ? all.resolve(name, version) : java.util.Optional.empty();
            }

            @Override
            public List<com.ash.drishtiplatform.rachana.lib.LibraryRef> list() {
                return all.list().stream().filter(r -> library.test(r.name())).toList();
            }
        });
        return set.lock() == null ? seen : seen.locked(set.lock());
    }

    private static Rachana build() {
        return build(null);
    }

    /** An instance of what {@code a} allows (null: everything, the instance now); built from names only, so one serves every caller allowed them. */
    private static Rachana build(Allowed a) {
        boolean all = a == null;
        List<FunctionProvider> providers = new ArrayList<>();
        for (FunctionProvider p : ServiceLoader.load(FunctionProvider.class)) {
            providers.add(p);
        }
        MODULES.forEach((k, d) -> {
            if (all || a.modules().contains(moduleOfKey(k))) {
                providers.add(d.peek());
            }
        });
        Profile.Builder b = Entities.addTo(Profile.named("drishti"), () -> kinds.get(), BLOCKS)
                .functions(providers.toArray(FunctionProvider[]::new))
                .calendars(spec -> BusinessCalendar.of(spec));
        if (!all) {
            b.fragments(blocksSeen(p -> a.packs().contains(p)));
        }
        HOST_KINDS.forEach((name, k) -> {                            // the modules' host kinds (level 1.4: a 1.3 host parses none of them)
            String module = KIND_MODULES.get(name);
            if (all || module == null || a.modules().contains(module)) {
                b.hostKind(k);
            }
        });
        Profile drishti = b.build();
        return Rachana.at(LEVEL, options, Profile.core(), drishti).libraries(all ? libraries : librariesSeen(libraries, l -> a.libraries().contains(l)));   // the host names its level once; a Sutra uses fragments of its own level only
    }
}
