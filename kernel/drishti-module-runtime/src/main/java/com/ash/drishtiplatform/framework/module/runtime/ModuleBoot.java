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

import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes;
import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes.Origin;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * Module boot (KERNEL_AND_MODULES.md sections 4.1, 4.2, 18.1): the one class that answers <i>which modules, from which file, unpacked
 * where</i>, before any Spring context exists. Every reader of a module's files asks its {@link Result}; nothing else lists the modules
 * folder or the cache.
 *
 * <ol>
 *   <li>Lists {@code <modulesHome>/*.dmod} (files only; source folders beside them are not read). A file must be named
 *       {@code <id>-<version>.dmod} after its own manifest, else it is refused in words.</li>
 *   <li>Two files of one id: both refused (<i>sample: two packages in &lt;folder&gt; (1.0.0, 1.1.0); remove one and restart</i>).</li>
 *   <li>The SHA-256 of the file addresses its unpacked copy, {@code <cacheRoot>/<id>/<version>-<first 16 hex>/}. Missing: unpacked through
 *       a {@code .part-<pid>} folder and one atomic move (a lost race uses the winner's folder). Present: checked against its
 *       {@code META-INF/DMOD.MF} (V2); a mismatch is deleted and unpacked again.</li>
 *   <li>{@code sweep} (the server only; the loader process and the command-line tools pass false): every cache folder no present
 *       {@code .dmod} owns is deleted, unless another node marked it in use ({@link #markInUse}); a folder that cannot be deleted is
 *       noted, never fatal.</li>
 *   <li>The first-party list is the file {@code <modulesHome>/first-party.yaml}, written by {@code drishti.py build modules}; without it
 *       every module is third-party.</li>
 *   <li>The development switch ({@code devFolders} non-empty): the candidates are those source folders only, each marked
 *       <i>development (unverified)</i>; no {@code .dmod} is read and the cache is not swept.</li>
 * </ol>
 *
 * <p>Each accepted module carries two hashes: the SHA-256 of its {@code .dmod} file names its cache folder only; the SHA-256 of its hash
 * list ({@code META-INF/DMOD.MF}) is its <i>content hash</i>, its identity (the same files give the same hash whatever the zip bytes or
 * file times). {@link Result#homes()} is the plain value of the result ({@link ModuleHomes}, in drishti-api) that the readers below this
 * module take; {@link #remember} publishes it. {@link #source} is the boot of a checkout's module folders (source mode).
 *
 * <p>The kernel's API ranges (V3) are checked here too, so a module built for another kernel is refused before anything of it unpacks.
 * The other checks (allowance, licence, data needs, resources) stay with {@link ModuleVerifier} when the module loads.
 *
 * <p>Folders of the deployment store this release removed ({@code installed}, {@code store}, {@code shipped}, {@code staging},
 * {@code tombstones} under {@code <data>/modules} or the modules folder, and {@code <data>/overrides/installed}) are never read and never
 * deleted: each is named once in {@link Result#leftovers()} as safe to delete.
 */
public final class ModuleBoot {

    /** The file of the first-party list in the modules folder. */
    public static final String FIRST_PARTY_FILE = "first-party.yaml";

    /** The folder of a checkout that holds the module source folders (source mode). */
    public static final String SOURCE_MODULES = ModuleHomes.SOURCE_MODULES;

    /** The setting of the modules folder ({@code <DRISHTI_HOME>/modules}), the folder the boot reads its packages from. */
    public static final String HOME_SETTING = "drishti.modules.home";

    /**
     * {@code drishti.modules.sources} (default false): the module source folders of the modules folder are the modules (read: manifests,
     * packs, console parts, data needs; not loaded as code), instead of any package. For the tests of the shipped files in a checkout, where
     * the module's own classes are already on the class path; the development switch ({@code drishti.modules.dev}) reads them the same way
     * and also loads them.
     */
    public static final String SOURCES_SETTING = "drishti.modules.sources";

    /** Whether the setting asks for source folders: {@code true}. */
    public static boolean sourcesAsked(String setting) {
        return "true".equalsIgnoreCase(setting == null ? "" : setting.strip());
    }

    /** Its environment variable. */
    public static final String HOME_ENV = "DRISHTI_MODULES_HOME";

    /** {@code drishti.modules.added} (default {@code <data>/modules/added}): the one module folder the server may write; read after the list. */
    public static final String ADDED_SETTING = "drishti.modules.added";

    /**
     * The modules folders a property lookup names ({@link #HOME_SETTING}: one folder or a comma-joined list of absolute folders, else
     * {@code <home>/modules}), in order; empty for {@code none}. The one place a tool or a command line asks for them (a server gets them
     * resolved at launch). A value of one folder is made absolute as it always was; with two or more, every entry must already be absolute.
     */
    public static List<Path> foldersOf(java.util.function.Function<String, String> property) {
        String v = property.apply(HOME_SETTING);
        String home = v == null || v.isBlank() ? com.ash.drishtiplatform.framework.common.support.Roots.named(HOME_SETTING, HOME_ENV, "modules").toString() : v.strip();
        return parseFolders(home);
    }

    /**
     * The modules folders of this process as its settings name them (the one reader of that setting, for the module host and the first-party
     * lists), empty when it names none (unset, blank or {@code none}). Not the launch roots' answer: those are resolved, absolute and
     * published; this takes a property function so a caller with a Spring environment or the system properties asks the same way.
     */
    public static List<Path> processHomes(java.util.function.Function<String, String> property) {
        String home = property.apply(HOME_SETTING);
        return home == null || home.isBlank() ? List.of() : parseFolders(home);
    }

    /** The first of {@link #foldersOf}, or null: for a caller that has one folder in mind (a single-folder tool). */
    public static Path folderOf(java.util.function.Function<String, String> property) {
        List<Path> all = foldersOf(property);
        return all.isEmpty() ? null : all.get(0);
    }

    /** The first of {@link #processHomes}, or null. */
    public static Path processHome(java.util.function.Function<String, String> property) {
        List<Path> all = processHomes(property);
        return all.isEmpty() ? null : all.get(0);
    }

    /** The added folder ({@link #ADDED_SETTING}) a property lookup names, absolute, or null when none is named or it says {@code none}. */
    public static Path addedOf(java.util.function.Function<String, String> property) {
        String v = property.apply(ADDED_SETTING);
        return v == null || v.isBlank() || ModuleHomes.NONE.equals(v.strip()) ? null : Path.of(v.strip()).toAbsolutePath().normalize();
    }

    /**
     * A folder setting's value as folders: split on commas, each entry stripped; {@code none} (alone) is no folder. One entry is made
     * absolute as it always was; two or more must each be absolute, a relative one is refused in words.
     */
    public static List<Path> parseFolders(String value) {
        if (value == null || value.isBlank() || ModuleHomes.NONE.equals(value.strip())) {
            return List.of();
        }
        List<String> parts = new ArrayList<>();
        for (String part : value.split(",")) {
            if (!part.isBlank()) {
                parts.add(part.strip());
            }
        }
        List<Path> out = new ArrayList<>();
        for (String part : parts) {
            Path p = Path.of(part);
            if (parts.size() > 1 && !com.ash.drishtiplatform.framework.common.support.Roots.isAbsolute(part)) {
                throw new IllegalArgumentException(HOME_SETTING + " names '" + part + "', a relative path, in a list of " + parts.size()
                        + " folders: give each folder as an absolute path (a list is never anchored)");
            }
            if (parts.size() > 1 && ModuleHomes.NONE.equals(part)) {
                throw new IllegalArgumentException(HOME_SETTING + " lists 'none' beside other folders: 'none' stands alone");
            }
            out.add(p.toAbsolutePath().normalize());
        }
        return List.copyOf(out);
    }

    /** The extension of a module package. */
    public static final String EXTENSION = ".dmod";

    /** How many hex digits of the package's SHA-256 name its cache folder. */
    public static final int HASH_DIGITS = 16;

    /** The folders of the removed deployment store: leftovers, never read. */
    public static final List<String> LEFTOVER_FOLDERS = List.of("installed", "store", "shipped", "staging", "tombstones");

    /** The words a leftover carries. */
    public static final String SAFE_TO_DELETE = "not read: safe to delete";

    /** The infix of an in-use marker beside a cache folder: {@code <version>-<hash16>.in-use-<node>}. */
    public static final String IN_USE = ".in-use-";

    /** An in-use marker younger than this keeps its cache folder from any sweep (another node on the same data folder runs it). */
    public static final Duration IN_USE_FRESH = Duration.ofMinutes(15);

    /** How often a running server refreshes its in-use markers ({@link #markInUse}); well inside {@link #IN_USE_FRESH}. */
    public static final Duration IN_USE_REFRESH = Duration.ofMinutes(5);

    /** The old store's module registry under {@code <data>/modules}: a leftover, never read. */
    public static final String OLD_REGISTRY = "registry.json";

    /**
     * One module the boot accepted.
     *
     * @param id       the module's id
     * @param version  its version
     * @param manifest its {@code module.yaml}
     * @param dir      the folder every reader uses: the cache folder, or the source folder under the development switch
     * @param file     the {@code .dmod} it came from; null under the development switch
     * @param sha256   the SHA-256 of that file, lower-case hex: it names the cache folder only; null under the development switch
     * @param contentHash the SHA-256 of the unpacked {@code META-INF/DMOD.MF}, lower-case hex: the module's identity (same files, same
     *                 hash, whatever the zip bytes or file times); null under the development switch
     * @param origin   first-party, third-party or development
     * @param why      the words behind the origin (Health)
     * @param folder   the modules folder the package was found in (the added folder for one added at run time); for a source folder, its parent
     */
    public record Module(String id, String version, DmodManifest manifest, Path dir, Path file, String sha256, String contentHash,
            Origin origin, String why, Path folder) {

        /** The first {@link ModuleBoot#HASH_DIGITS} hex digits of the package's hash (the cache folder's suffix), or null. */
        public String hash16() {
            return sha256 == null ? null : sha256.substring(0, HASH_DIGITS);
        }

        /** The candidate the loader and the verifier take. */
        public ModuleCandidate candidate() {
            return new ModuleCandidate(manifest, dir, file);
        }

        /** Its home: what the readers below this module see ({@link ModuleHomes}). */
        public ModuleHomes.Home home() {
            return new ModuleHomes.Home(id, version, dir, contentHash, origin);
        }
    }

    /**
     * What the boot found.
     *
     * @param modules    id → the module, sorted by id
     * @param refused    id (or the file name when no id reads) → the words
     * @param leftovers  folders of the removed deployment store, each with {@link #SAFE_TO_DELETE}
     * @param notes      everything else said: cache folders removed or held open, a missing first-party list, the development switch
     * @param firstParty the first-party list read from the modules folder ({@link FirstParty#none()} without one)
     * @param facts      the kernel facts given, with that first-party list: what {@link ModuleVerifier} takes for these modules
     * @param available  packages offered by the folders that the module set does not hold (shown, not loaded), in id order
     */
    public record Result(Map<String, Module> modules, Map<String, String> refused, Map<Path, String> leftovers, List<String> notes,
            FirstParty firstParty, KernelFacts facts, List<ModuleSet.Offered> available) {

        /** Copies every collection, so a result never changes after the boot. */
        public Result {
            modules = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(modules));
            refused = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(refused));
            leftovers = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(leftovers));
            notes = List.copyOf(notes);
            available = available == null ? List.of() : List.copyOf(available);
        }

        /** A result with nothing available beside its modules (every package offered is installed). */
        public Result(Map<String, Module> modules, Map<String, String> refused, Map<Path, String> leftovers, List<String> notes,
                FirstParty firstParty, KernelFacts facts) {
            this(modules, refused, leftovers, notes, firstParty, facts, List.of());
        }

        /** The module of an id, if it was accepted. */
        public Optional<Module> module(String id) {
            return Optional.ofNullable(modules.get(id));
        }

        /** The plain value of this result (id → folder, version, content hash, origin) for the readers below this module. */
        public ModuleHomes homes() {
            return ModuleHomes.of(modules.values().stream().map(Module::home).toList());
        }

        /** The candidates, in id order, for the loader. */
        public List<ModuleCandidate> candidates() {
            return modules.values().stream().map(Module::candidate).toList();
        }

        /** The report the server log and {@code drishti.py setup} print. */
        public String report() {
            StringBuilder b = new StringBuilder("Modules: ").append(modules.isEmpty() ? "none" : String.join(", ", modules.keySet()));
            modules.values().forEach(m -> b.append("\n  ").append(m.id()).append(' ').append(m.version()).append("  ")
                    .append(m.file() == null ? m.dir() : m.file().getFileName() + " " + m.hash16()).append("  ").append(m.origin().word()));
            refused.forEach((id, w) -> b.append("\n  refused ").append(id).append(": ").append(w));
            available.forEach(a -> b.append("\n  available ").append(a.id()).append(' ').append(a.version()).append(": ").append(availableWords(a.id())));
            leftovers.forEach((p, w) -> b.append("\n  leftover ").append(p).append(": ").append(w));
            notes.forEach(n -> b.append("\n  note: ").append(n));
            return b.toString();
        }
    }

    private ModuleBoot() {
    }

    /** The words beside an available package, in the start report and Health: what it is and the command that adds it. */
    public static String availableWords(String id) {
        return "offered, not in the module set; add it with python tools/drishti.py module add " + id;
    }

    /**
     * The boot result of this process's module snapshot now ({@link ModuleHomes#snapshot()}: the result, its homes and the module set are one
     * value); empty before the start. A reader that needs the homes too takes the snapshot once and reads both from it.
     */
    public static Optional<Result> current() {
        return ModuleHomes.snapshot().flatMap(s -> s.part(Result.class));
    }

    /**
     * Publishes the result as the start's snapshot of this process ({@link ModuleSnapshots#publishBoot}: its homes, the result and the module
     * set of no distribution, one value); the launcher of a process without overrides calls it once, right after {@link #boot}.
     */
    public static Result remember(Result r) {
        ModuleSnapshots.process().publishBoot(r, r.homes(), ModuleSnapshots.setOf(r, null, null, null));
        return r;
    }

    /**
     * Finds, verifies, unpacks and (when asked) sweeps, in one modules folder (the form every caller with one folder uses).
     *
     * @see #boot(List, Path, Path, boolean, KernelFacts, List)
     */
    public static Result boot(Path modulesHome, Path cacheRoot, boolean sweep, KernelFacts facts, List<Path> devFolders) {
        return boot(modulesHome == null ? List.of() : List.of(modulesHome), null, cacheRoot, sweep, facts, devFolders);
    }

    /**
     * Finds, verifies, unpacks and (when asked) sweeps. The folders are read in order, then the added folder; one id in two packages
     * (in one folder or two) refuses both, naming both files. Each folder's {@code first-party.yaml} vouches only for that folder's
     * packages; the added folder never has one (KERNEL_AND_MODULES.md section 9.1).
     *
     * @param homes       the modules folders ({@code drishti.modules.home}), in order; empty means no module
     * @param addedFolder the added folder ({@code drishti.modules.added}), read after the list when it holds a package; null for none
     * @param cacheRoot   the cache root ({@code <data>/cache/modules}); its grandparent is the data folder searched for leftovers
     * @param sweep       true only for the server: delete cache folders no present package owns
     * @param facts       this kernel's facts (the API versions for V3)
     * @param devFolders  under the development switch, the module source folders to use instead of any package; empty otherwise
     */
    public static Result boot(List<Path> homes, Path addedFolder, Path cacheRoot, boolean sweep, KernelFacts facts, List<Path> devFolders) {
        return boot(homes, addedFolder, cacheRoot, sweep, facts, devFolders, null);
    }

    /**
     * As above, with the module set's choice ({@code chosen}: id → the content hash a set document names, or null): where two packages offer
     * one id and the set names the content hash of one, that one is booted and the other is noted as available (KERNEL_AND_MODULES.md 8.3);
     * with no choice both are refused, as always. Null: no set document (the start, before the override store exists).
     */
    public static Result boot(List<Path> homes, Path addedFolder, Path cacheRoot, boolean sweep, KernelFacts facts, List<Path> devFolders,
            java.util.function.Function<String, String> chosen) {
        // the server always names the added folder (default <data>/modules/added): it counts only when it holds a package, so a
        // one-folder start answers exactly as it always did
        Path added = addedFolder != null && Files.isDirectory(addedFolder) && !packages(addedFolder).isEmpty() ? addedFolder : null;
        Map<String, Module> modules = new TreeMap<>();
        Map<String, String> refused = new LinkedHashMap<>();
        List<String> notes = new ArrayList<>();
        List<Path> folders = new ArrayList<>(homes);
        if (added != null && !folders.contains(added)) {
            folders.add(added);
        }
        if (folders.size() > 1) {
            notes.add("modules folders, in order: " + String.join(", ", folders.stream().map(f -> f.equals(added) ? f + " (added)" : f.toString()).toList()));
        }
        boolean dev = devFolders != null && !devFolders.isEmpty();
        Map<Path, List<Path>> filesOf = new LinkedHashMap<>();
        for (Path folder : folders) {
            filesOf.put(folder, dev ? List.of() : packages(folder));
        }
        FirstParty list = firstPartyOf(homes, filesOf, added != null, notes);
        KernelFacts withList = facts.withBuild(facts.kernelBuild(), list);
        Map<Path, String> leftovers = leftovers(folders, cacheRoot);
        if (dev) {
            development(devFolders, withList, modules, refused);
            notes.add("development switch on: modules come from their source folders; no .dmod is read; the cache is not swept");
            return new Result(modules, refused, leftovers, notes, list, withList);
        }
        Map<String, List<Found>> byId = new TreeMap<>();
        Set<Path> owned = new HashSet<>();
        List<ModuleSet.Offered> available = new ArrayList<>();
        for (Path folder : folders) {
            for (Path file : filesOf.get(folder)) {
                String name = file.getFileName().toString();
                try {
                    DmodManifest m = ModuleFiles.manifest(file);
                    String sha = ModuleFiles.sha256(file);
                    Path dir = cacheRoot.resolve(m.id()).resolve(m.version() + "-" + sha.substring(0, HASH_DIGITS));
                    owned.add(dir);
                    if (!name.equals(Dmod.fileName(m.id(), m.version()))) {
                        refused.put(m.id(), m.label() + ": the file " + name + " must be named " + Dmod.fileName(m.id(), m.version())
                                + " after its module.yaml; rename it and restart");
                        continue;
                    }
                    byId.computeIfAbsent(m.id(), k -> new ArrayList<>()).add(new Found(m, file, sha, dir, folder));
                } catch (ModuleRefusedException e) {
                    refused.put(name, e.getMessage());
                } catch (UncheckedIOException e) {
                    refused.put(name, name + ": " + e.getMessage());
                } catch (RuntimeException e) {                               // any other fault of one package refuses it, never the start
                    refused.put(name, name + ": " + e);
                }
            }
        }
        for (Map.Entry<String, List<Found>> byIdEntry : byId.entrySet()) {
            String id = byIdEntry.getKey();
            List<Found> found = byIdEntry.getValue();
            if (refused.containsKey(id)) {
                continue;                                              // a misnamed file of this id refuses the id: one file per id
            }
            String want = found.size() > 1 && chosen != null ? chosen.apply(id) : null;
            if (want != null) {
                List<Found> picked = found.stream().filter(f -> want.equals(contentHashOrNull(f.file()))).toList();
                if (picked.size() == 1) {
                    found.stream().filter(f -> f != picked.get(0)).forEach(f -> available.add(ModuleSet.Offered.of(f.manifest(), contentHashOrNull(f.file()))));
                    found = picked;
                }
            }
            if (found.size() > 1) {
                if (found.stream().map(Found::folder).distinct().count() == 1) {
                    refused.put(id, id + ": two packages in " + found.get(0).folder().toAbsolutePath() + " (" + String.join(", ", found.stream()
                            .map(f -> f.manifest().version()).sorted(VersionRange::compare).toList()) + "); remove one and restart");
                } else {                                                 // one id across folders: both refused, both files named
                    refused.put(id, id + ": two packages in different modules folders (" + String.join(", ", found.stream()
                            .map(f -> f.file().toAbsolutePath().toString()).toList()) + "); both are refused: remove one and restart");
                }
                continue;
            }
            Found f = found.get(0);
            try {
                String range = rangeRefusal(f.manifest(), withList);
                if (range != null) {
                    throw new ModuleRefusedException("V3", range);
                }
                cache(f, notes);
                FirstParty.Origin o = list.origin(f.manifest(), f.dir());
                modules.put(id, new Module(id, f.manifest().version(), f.manifest(), f.dir(), f.file(), f.sha256(),
                        FirstParty.listHash(f.dir()), o.firstParty() ? Origin.FIRST_PARTY : Origin.THIRD_PARTY, o.why(), f.folder()));
            } catch (ModuleRefusedException e) {
                refused.put(id, e.getMessage());
            } catch (UncheckedIOException e) {
                refused.put(id, f.manifest().label() + ": " + e.getMessage());
            } catch (RuntimeException e) {                               // any other fault of one module refuses it, never the start
                refused.put(id, f.manifest().label() + ": " + e);
            }
        }
        if (sweep) {
            notes.addAll(ModuleFiles.sweep(cacheRoot, owned));
        }
        return new Result(modules, refused, leftovers, notes, list, withList, available);
    }

    /**
     * Source mode (the i7a decision on {@code --root}): the module folders of a checkout, {@code <checkout>/modules/<id>/} with a
     * {@code module.yaml}, booted through the development path: every module of the checkout, each read where it lies, origin
     * development, no content hash; no {@code .dmod} is read, nothing is unpacked, nothing swept. It is what the command-line tools and the
     * tests mean by "the shipped files" of a checkout; servers under test and the drill boot packages.
     *
     * @param checkout the checkout's root folder
     * @param facts    this kernel's facts (the API versions for V3)
     */
    public static Result source(Path checkout, KernelFacts facts) {
        return boot(null, null, false, facts, sourceFolders(checkout));
    }

    /** The module folders of a checkout ({@code <checkout>/modules/<id>/} holding a {@code module.yaml}), sorted; the one listing of them. */
    public static List<Path> sourceFolders(Path checkout) {
        return ModuleHomes.folders(checkout.resolve(SOURCE_MODULES));
    }

    /**
     * Writes (or refreshes) this node's in-use marker beside the cache folder of every package of the result,
     * {@code <cache>/<id>/<version>-<hash16>.in-use-<node>}: while it is younger than {@link #IN_USE_FRESH} no sweep deletes the folder,
     * so nodes that share one data folder through a rolling upgrade never delete each other's modules. A running server calls it at start
     * and every {@link #IN_USE_REFRESH}; {@link #releaseInUse} at stop. Returns notes; never fails.
     */
    public static List<String> markInUse(Result r, String node) {
        List<String> notes = new ArrayList<>();
        r.modules().values().stream().filter(m -> m.file() != null)
                .forEach(m -> ModuleFiles.touch(inUseMarker(m.dir(), node), "node: " + node + "\npid: "
                        + ProcessHandle.current().pid() + "\n", notes));
        return notes;
    }

    /** Deletes this node's in-use markers of the result (the server's stop). Returns notes; never fails. */
    public static List<String> releaseInUse(Result r, String node) {
        List<String> notes = new ArrayList<>();
        r.modules().values().stream().filter(m -> m.file() != null).forEach(m -> ModuleFiles.delete(inUseMarker(m.dir(), node), notes));
        return notes;
    }

    /** The in-use marker of a cache folder for a node (characters a file name cannot hold become {@code _}). */
    public static Path inUseMarker(Path cacheDir, String node) {
        String safe = node == null || node.isBlank() ? "node" : node.replaceAll("[^A-Za-z0-9._-]", "_");
        return cacheDir.resolveSibling(cacheDir.getFileName() + IN_USE + safe);
    }

    /**
     * The words refusing a manifest built for API ranges this kernel does not satisfy (V3), naming the range and the kernel's number; null
     * when every range the kernel knows is satisfied.
     */
    public static String rangeRefusal(DmodManifest m, KernelFacts facts) {
        for (String r : DmodManifest.RANGES) {
            String have = facts.versions().get(r);
            if (have != null && !VersionRange.parse(m.ranges().get(r)).contains(have)) {
                return m.label() + ": built for " + rangeName(r) + " " + m.ranges().get(r) + "; this "
                        + ("plugin-api".equals(r) || "elements".equals(r) ? "console" : "kernel") + " has " + have;
            }
        }
        return null;
    }

    private static String rangeName(String range) {
        return switch (range) {
            case "kernel" -> "kernel API";
            case "plugin-api" -> "console plugin API";
            case "elements" -> "Elements API";
            case "contracts" -> "contract format";
            default -> range;
        };
    }

    /** A package's content hash read from its file, or null when it holds no hash list or does not read (refused later, in words). */
    private static String contentHashOrNull(Path file) {
        try {
            return ModuleFiles.contentHash(file);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** A package found in the modules folder, before it is accepted. */
    private record Found(DmodManifest manifest, Path file, String sha256, Path dir, Path folder) {
    }

    /** Makes sure the cache folder holds exactly the package: unpacks when missing; checks when present and unpacks again on a mismatch. */
    private static void cache(Found f, List<String> notes) {
        String label = f.manifest().label();
        if (Files.isDirectory(f.dir())) {
            try {
                Dmod.verify(f.dir(), f.file(), label);
                return;
            } catch (ModuleRefusedException changed) {
                List<String> held = new ArrayList<>();
                if (!ModuleFiles.delete(f.dir(), held)) {
                    notes.addAll(held);
                    throw new ModuleRefusedException("V2", label + ": its cache folder " + f.dir() + " no longer matches the package ("
                            + changed.getMessage() + ") and cannot be deleted; stop the process that holds it and restart");
                }
                notes.add("cache: " + label + ": " + changed.getMessage() + "; unpacked again from " + f.file().getFileName());
            }
        }
        notes.addAll(ModuleFiles.unpack(f.file(), f.dir()));
        Dmod.verify(f.dir(), f.file(), label);
    }

    /** The cache root under a data folder: {@code <data>/cache/modules}, where the packages are unpacked. */
    public static Path cacheRoot(Path data) {
        return data.resolve("cache/modules");
    }

    /** Whether the modules folder holds at least one package ({@code *.dmod}): what decides that the boot runs on packages. */
    public static boolean hasPackages(Path modulesHome) {
        return !packages(modulesHome).isEmpty();
    }

    /** Whether any of the folders holds a package. */
    public static boolean hasPackages(List<Path> modulesHomes) {
        return modulesHomes.stream().anyMatch(ModuleBoot::hasPackages);
    }

    /** The {@code .dmod} files of the modules folder, sorted; folders and other files are not read. */
    public static List<Path> packages(Path modulesHome) {
        if (modulesHome == null || !Files.isDirectory(modulesHome)) {
            return List.of();
        }
        return ModuleFiles.list(modulesHome).stream()
                .filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(EXTENSION)).toList();
    }

    /**
     * The first-party list of the boot: each folder's own {@code first-party.yaml}, kept for the ids that folder holds (so a list never
     * vouches for a package of another folder), joined; the added folder has none. With one folder it is that folder's list as it is.
     */
    private static FirstParty firstPartyOf(List<Path> homes, Map<Path, List<Path>> filesOf, boolean hasAdded, List<String> notes) {
        if (homes.size() <= 1 && !hasAdded) {
            return firstParty(homes.isEmpty() ? null : homes.get(0), false, notes);
        }
        List<FirstParty> lists = new ArrayList<>();
        for (Path home : homes) {
            Set<String> ids = new HashSet<>();
            for (Path file : filesOf.getOrDefault(home, List.of())) {
                try {
                    ids.add(ModuleFiles.manifest(file).id());
                } catch (RuntimeException e) {
                    // refused later, with its words
                }
            }
            lists.add(firstParty(home, homes.size() > 1, notes).only(ids));
        }
        return FirstParty.union(lists);
    }

    /** The first-party list of one modules folder, or none with a note (naming the folder when there are several). */
    private static FirstParty firstParty(Path modulesHome, boolean several, List<String> notes) {
        Path file = modulesHome == null ? null : modulesHome.resolve(FIRST_PARTY_FILE);
        String where = several ? " in the modules folder " + modulesHome : " in the modules folder";
        if (file == null || !Files.isRegularFile(file)) {
            notes.add("no " + FIRST_PARTY_FILE + where + ": every module loads as third-party (python tools/drishti.py build "
                    + "modules writes it)");
            return FirstParty.none();
        }
        try {
            return FirstParty.read(file);
        } catch (UncheckedIOException e) {
            notes.add(file + " does not read (" + e.getCause().getMessage() + "): every module loads as third-party");
            return FirstParty.none();
        }
    }

    /** The source folders of the development switch, each read as an exploded module. */
    private static void development(List<Path> folders, KernelFacts facts, Map<String, Module> modules, Map<String, String> refused) {
        Map<String, List<Module>> byId = new TreeMap<>();
        for (Path folder : folders) {
            String where = folder.getFileName() == null ? folder.toString() : folder.getFileName().toString();
            try (InputStream in = Files.newInputStream(folder.resolve(DmodManifest.FILE))) {
                DmodManifest m = DmodManifest.read(in, where);
                String range = rangeRefusal(m, facts);
                if (range != null) {
                    refused.put(m.id(), range);
                    continue;
                }
                byId.computeIfAbsent(m.id(), k -> new ArrayList<>()).add(new Module(m.id(), m.version(), m, folder, null, null, null,
                        Origin.DEVELOPMENT, ModuleVerifier.DEVELOPMENT, folder.getParent()));
            } catch (ModuleRefusedException e) {
                refused.put(where, e.getMessage());
            } catch (IOException e) {
                refused.put(where, folder + ": " + DmodManifest.FILE + " does not read: " + e.getMessage());
            } catch (RuntimeException e) {                               // any other fault of one folder refuses it, never the start
                refused.put(where, folder + ": " + e);
            }
        }
        byId.forEach((id, list) -> {
            if (list.size() > 1) {
                refused.put(id, id + ": two source folders (" + String.join(", ", list.stream().map(m -> m.dir().toString()).toList())
                        + "); remove one and restart");
            } else if (!refused.containsKey(id)) {
                modules.put(id, list.get(0));
            }
        });
    }

    /** The data folder: the cache root's grandparent ({@code <data>/cache/modules}), or null without a cache root. */
    private static Path dataFolder(Path cacheRoot) {
        return cacheRoot == null || cacheRoot.toAbsolutePath().getParent() == null ? null : cacheRoot.toAbsolutePath().getParent().getParent();
    }

    /** The folders of the removed deployment store, under the data folder's {@code modules} and the modules folder itself. */
    private static Map<Path, String> leftovers(List<Path> modulesHomes, Path cacheRoot) {
        Map<Path, String> out = new LinkedHashMap<>();
        List<Path> roots = new ArrayList<>();
        Path data = dataFolder(cacheRoot);
        if (data != null) {
            roots.add(data.resolve("modules"));
        }
        roots.addAll(modulesHomes);
        for (Path root : roots) {
            for (String name : LEFTOVER_FOLDERS) {
                Path p = root.resolve(name).toAbsolutePath().normalize();
                if (Files.isDirectory(p)) {
                    out.putIfAbsent(p, SAFE_TO_DELETE);
                }
            }
        }
        if (data != null && Files.isRegularFile(data.resolve("modules").resolve(OLD_REGISTRY))) {
            out.putIfAbsent(data.resolve("modules").resolve(OLD_REGISTRY).toAbsolutePath().normalize(), SAFE_TO_DELETE);
        }
        if (data != null && Files.isDirectory(data.resolve("overrides").resolve("installed"))) {
            out.putIfAbsent(data.resolve("overrides").resolve("installed").toAbsolutePath().normalize(), SAFE_TO_DELETE);
        }
        return out;
    }
}
