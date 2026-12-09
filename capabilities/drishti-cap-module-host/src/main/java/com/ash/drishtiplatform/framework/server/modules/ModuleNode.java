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
package com.ash.drishtiplatform.framework.server.modules;

import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes;
import com.ash.drishtiplatform.framework.module.runtime.Contributions;
import com.ash.drishtiplatform.framework.module.runtime.DmodManifest;
import com.ash.drishtiplatform.framework.module.runtime.FirstParty;
import com.ash.drishtiplatform.framework.module.runtime.KernelFacts;
import com.ash.drishtiplatform.framework.module.runtime.LoadedModule;
import com.ash.drishtiplatform.framework.module.runtime.ModuleBoot;
import com.ash.drishtiplatform.framework.module.runtime.ModuleCandidate;
import com.ash.drishtiplatform.framework.module.runtime.ModuleDiscovery;
import com.ash.drishtiplatform.framework.module.runtime.ModuleHealth;
import com.ash.drishtiplatform.framework.module.runtime.ModuleHost;
import com.ash.drishtiplatform.framework.module.runtime.ModuleRuntime;
import com.ash.drishtiplatform.framework.module.runtime.RouteTable;
import com.ash.drishtiplatform.framework.module.runtime.placement.ModuleParts;
import com.ash.drishtiplatform.framework.net.digest.Digest;
import com.ash.drishtiplatform.framework.server.modules.host.ApiMounts;
import com.ash.drishtiplatform.framework.server.placement.PlacementHost;
import com.ash.drishtiplatform.framework.server.placement.PlacementService;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;

/**
 * This node's modules (KERNEL_AND_MODULES.md sections 4.1, 4.2 and 4.9): the one {@link ModuleRuntime} of the server, brought to the module
 * snapshot by {@link #apply} (the start, and each add or remove of the module set service: one code), loading what the snapshot's boot
 * result holds and unloading hot what it no longer holds. A node that holds no part of a module keeps only its entry: placement forwards the
 * module's requests to the node that does.
 *
 * <p>The reads here are over the snapshot of the call: the entries (every module of the snapshot, on or off), what saved work needs, a
 * console path's module, the console folders, this node's status and its {@link #identity() identity} in the cluster's digest (each module's
 * content hash, origin, switch, parts placed here and problems, with {@link #modulesFingerprint() the snapshot's fingerprint}), which
 * Admin → Modules compares across the nodes.
 */
public final class ModuleNode implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ModuleNode.class);

    /** A module's state on this node: switched on or off. */
    public enum State { ACTIVE, OFF }

    /**
     * One module of this server's boot.
     *
     * @param claims   the names it owns (API prefix, functions, kinds, lenses), so saved work that uses one says it needs the module
     * @param routes   its console route paths ({@code /m/<id>/…})
     * @param manifest its {@code module.yaml}
     */
    public record Entry(String id, String version, State state, String title, String prefix, List<String> claims, List<String> routes,
            String manifest) {
    }

    private final KernelFacts facts;
    private final PlacementService placement;
    private final ApiMounts mounts;
    private final com.ash.drishtiplatform.framework.server.modules.host.ModuleWiring wiring;
    private final Map<String, Entry> registry = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Path> consoleDirs = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.locks.ReentrantLock lock = new java.util.concurrent.locks.ReentrantLock();
    private volatile ModuleRuntime runtime;
    /** The modules read from source folders (the development switch). */
    private final java.util.Set<String> development = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Leaked class loaders by module id on this node (the three-strike rule). */
    private final Map<String, Integer> leaks = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile Predicate<String> siteSwitch = id -> true;
    private volatile Supplier<String> developmentRefusal = () -> null;
    private volatile boolean loadSources;
    /** Told after each {@link #apply} (the access registry reads which modules are loaded again: a module is entitled only once loaded). */
    private volatile Runnable applied = () -> { };
    /** How long a change waits for this node's lock before it is refused in words (i9f MM06 fix 7: never an unbounded wait). */
    private volatile java.time.Duration lockBound = java.time.Duration.ofSeconds(60);

    /**
     * @param facts   what this host is (the boot's facts, with its first-party list)
     * @param wiring  the kernel's part of a loaded module (the registration bridge and its entry), or null for none
     */
    public ModuleNode(KernelFacts facts, PlacementService placement, ApiMounts mounts, com.ash.drishtiplatform.framework.server.modules.host.ModuleWiring wiring) {
        this.facts = facts;
        this.placement = placement;
        this.mounts = mounts;
        this.wiring = wiring;
    }

    /**
     * The site's switch of each module ({@code config/modules/<id>.yaml} {@code enabled}, {@code drishti.modules.<id>.enabled}): a module
     * switched off there is not loaded (Health: off, administrator).
     */
    public ModuleNode siteSwitch(Predicate<String> on) {
        this.siteSwitch = on == null ? id -> true : on;
        return this;
    }

    /**
     * The development switch: modules read from source folders are loaded as code only when {@code load} (a developer's own server); in
     * source mode they are known (manifests, packs) and not loaded. {@code refusal} says why loading is refused here (a cluster,
     * production), or null when allowed.
     */
    public ModuleNode development(boolean load, Supplier<String> refusal) {
        this.loadSources = load;
        this.developmentRefusal = refusal == null ? () -> null : refusal;
        return this;
    }

    /** What runs after each {@link #apply} (the access registry's refresh); its fault is logged, never the apply's. */
    public ModuleNode onApplied(Runnable r) {
        this.applied = r == null ? () -> { } : r;
        return this;
    }

    /** The bound of a wait for this node's lock (default 60 s). */
    public ModuleNode lockBound(java.time.Duration bound) {
        this.lockBound = bound == null || bound.isNegative() || bound.isZero() ? java.time.Duration.ofSeconds(60) : bound;
        return this;
    }

    /**
     * What one {@link #apply} did on this node.
     *
     * @param loaded   the modules it loaded
     * @param unloaded the modules it unloaded (their routes, contributions, context and class loader gone)
     * @param refused  module id to the words of a module that came and did not load here
     * @param leaked   module id to the leak check's words, for a module whose class loader was not collected (memory held until a restart)
     * @param pending  the leak checks of the unloads, not run yet: {@link #checkLeaks} runs them once no lock is held (fix U4)
     */
    public record Applied(List<String> loaded, List<String> unloaded, Map<String, String> refused, Map<String, String> leaked,
            List<com.ash.drishtiplatform.framework.module.runtime.LeakCheck> pending) {
        public Applied {
            loaded = List.copyOf(loaded);
            unloaded = List.copyOf(unloaded);
            refused = Map.copyOf(refused);
            leaked = Map.copyOf(leaked);
            pending = pending == null ? List.of() : List.copyOf(pending);
        }

        public Applied(List<String> loaded, List<String> unloaded, Map<String, String> refused, Map<String, String> leaked) {
            this(loaded, unloaded, refused, leaked, List.of());
        }
    }

    /**
     * Runs the leak checks an {@link #apply} left (i9f MM06 fix U4), with no lock of the node or the module set held: each may take seconds
     * of collections. A leak counts a strike ({@value #LEAK_STRIKES} refuse the id until a restart); a check that could not run (the JVM
     * ignores {@code System.gc()}) counts none. Answers the applied result with the leaks filled in.
     */
    public Applied checkLeaks(Applied a) {
        if (a == null || a.pending().isEmpty()) {
            return a;
        }
        if (lock.isHeldByCurrentThread()) {
            throw new IllegalStateException("the leak checks run with the module node's lock released");
        }
        Map<String, String> leaked = new TreeMap<>(a.leaked());
        for (com.ash.drishtiplatform.framework.module.runtime.LeakCheck c : a.pending()) {
            Boolean free = c.verdict(30);
            if (Boolean.FALSE.equals(free)) {
                int n = leaks.merge(c.module(), 1, Integer::sum);
                leaked.put(c.module(), c.words() + " (leak " + n + " of " + LEAK_STRIKES + " on this node: restart it to free the memory)");
                LOG.warn("module {}: {}", c.module(), leaked.get(c.module()));
            } else if (free == null) {
                LOG.info("module {}: its class loader was not checked for a leak: this JVM ignores System.gc() (-XX:+DisableExplicitGC)", c.module());
            }
        }
        return new Applied(a.loaded(), a.unloaded(), a.refused(), leaked, List.of());
    }

    private void lockBounded() {
        try {
            if (!lock.tryLock(lockBound.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("the module node of " + nodeIdOrLocal() + " was busy for " + lockBound.toSeconds()
                        + " s with another change of its modules: nothing was changed by this one, try again");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while waiting for the module node", e);
        }
    }

    private String nodeIdOrLocal() {
        try {
            return placement == null ? "this node" : placement.self();
        } catch (RuntimeException e) {
            return "this node";
        }
    }

    /** After this many leaked class loaders of one id, a further hot load of it on this node is refused (module model 2.4). */
    public static final int LEAK_STRIKES = 3;

    /** Tells placement of every module of the snapshot now and loads those placed here: {@link #open} then {@link #apply}. */
    public ModuleNode start(ApplicationContext parent) {
        open(parent);
        apply(ModuleHomes.snapshot().orElse(null));
        return this;
    }

    /** Makes this node's one module runtime (nothing is loaded yet: {@link #apply} loads). Idempotent. */
    public ModuleNode open(ApplicationContext parent) {
        lockBounded();
        try {
            if (runtime != null) {
                return this;
            }
            PlacementHost ph = new PlacementHost(placement);
            ModuleHost host = new ModuleHost() {
                @Override
                public boolean placedHere(DmodManifest manifest) {
                    return ph.placedHere(manifest);
                }

                @Override
                public void preparing(ModuleCandidate candidate, org.springframework.context.support.GenericApplicationContext context) {
                    if (wiring != null) {
                        wiring.preparing(candidate, context);
                    }
                }

                @Override
                public void started(LoadedModule module, Contributions contributions) {
                    ph.started(module, contributions);
                    if (wiring != null) {
                        wiring.started(module, contributions);
                    }
                    if (mounts != null) {
                        mounts.mount(module, contributions);
                    }
                }

                @Override
                public void stopping(LoadedModule module) {
                    if (wiring != null) {
                        wiring.stopping(module);
                    }
                }

                @Override
                public void event(String name, String module) {
                    LOG.info("{}: {}", name, module);
                    ph.event(name, module);                               // module.removed: placement forgets it (fix U2)
                }
            };
            runtime = new ModuleRuntime(facts, parent, ModuleNode.class.getClassLoader(), host)
                    .development(c -> development.contains(c.id()))
                    .libraries(com.ash.drishtiplatform.framework.common.SharedLib.get().any() ? com.ash.drishtiplatform.framework.common.SharedLib.get().loader() : null);
            if (wiring != null) {
                ModuleRuntime rt = runtime;
                wiring.guard().listen((id, words) -> {
                    if (words == null) {
                        rt.recovered(id);
                    } else {
                        rt.failed(id, words);
                    }
                });
            }
            placement.firstParty(id -> origin(id).map(FirstParty.Origin::firstParty).orElse(false));
            return this;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Brings this node's loaded modules to a snapshot (i9f MM06; the start and every add or remove, one code): the modules the snapshot's boot
     * result no longer holds are unloaded hot (dependants first: routes off, contributions withdrawn, context closed, class loader dropped and
     * checked), forgotten and taken out of the listing; the modules it holds that are not loaded are verified against the loaded set and loaded
     * (each placed here, switched on, its requirements loaded). A module whose loader leaked {@value #LEAK_STRIKES} times on this node is not
     * loaded again until a restart. Null: no snapshot (nothing to load).
     */
    public Applied apply(ModuleHomes.Snapshot snapshot) {
        return apply(snapshot, id -> true, true);
    }

    /**
     * As {@link #apply(ModuleHomes.Snapshot)}, with two limits: {@code admit} says which modules of the snapshot may load (a start whose module
     * set documents could not be read admits only the distribution's own, fix E3); {@code unload} false keeps every leaving module loaded
     * (reported as refused: the readers of the change had not all followed, fix D4). The leak checks of the unloads are left in the answer's
     * {@code pending} for {@link #checkLeaks}, run once no lock is held.
     */
    public Applied apply(ModuleHomes.Snapshot snapshot, Predicate<String> admit, boolean unload) {
        lockBounded();
        try {
            if (runtime == null) {
                throw new IllegalStateException("the module node is not open yet");
            }
            ModuleBoot.Result boot = snapshot == null ? null : snapshot.part(ModuleBoot.Result.class).orElse(null);
            ModuleHomes homes = snapshot == null ? ModuleHomes.none() : snapshot.homes();
            java.util.Set<String> want = boot == null ? java.util.Set.of() : boot.modules().keySet();
            List<String> unloaded = new ArrayList<>();
            Map<String, String> leaked = new TreeMap<>();
            Map<String, String> refused = new TreeMap<>();
            List<com.ash.drishtiplatform.framework.module.runtime.LeakCheck> pending = new ArrayList<>();
            List<String> leaving = new ArrayList<>(registry.keySet().stream().filter(id -> !want.contains(id)).sorted().toList());
            if (!unload) {
                leaving.stream().filter(id -> runtime.loaded(id).isPresent()).forEach(id -> refused.put(id, id
                        + " stays loaded: the readers of this change had not all followed it, so nothing was unloaded under them"));
                leaving.removeIf(id -> runtime.loaded(id).isPresent());
            }
            boolean progressed = true;
            while (!leaving.isEmpty() && progressed) {                   // dependants first: a module another loaded one requires waits for it
                progressed = false;
                for (String id : List.copyOf(leaving)) {
                    if (runtime.loaded(id).isPresent()) {
                        ModuleRuntime.UnloadReport rep;
                        try {
                            rep = runtime.unloadLater(id);
                        } catch (IllegalStateException required) {
                            continue;
                        }
                        if (rep.pending() != null) {
                            pending.add(rep.pending());                  // run by checkLeaks, with no lock held (fix U4)
                        }
                        unloaded.add(id);
                    }
                    runtime.forget(id);
                    registry.remove(id);
                    consoleDirs.remove(id);
                    development.remove(id);
                    leaving.remove(id);
                    progressed = true;
                }
            }
            leaving.forEach(id -> refused.put(id, id + " stays loaded: a loaded module requires it"));
            List<String> before = List.copyOf(runtime.loadedIds());
            if (boot != null) {
                runtime.facts(boot.facts());                             // the first-party lists of the folders as this snapshot read them
                String refusal = developmentRefusal.get();
                List<ModuleCandidate> candidates = new ArrayList<>();
                for (ModuleBoot.Module m : boot.modules().values()) {
                    boolean on = siteSwitch.test(m.id());
                    ModuleCandidate c = m.candidate();
                    boolean fresh = !registry.containsKey(m.id());
                    registry.put(m.id(), entryOf(c, on ? State.ACTIVE : State.OFF));   // every module of the snapshot is known here
                    homes.dir(m.id()).ifPresent(d -> consoleDirs.put(m.id(), d));
                    if (m.origin() == ModuleHomes.Origin.DEVELOPMENT) {
                        development.add(m.id());
                        if (!loadSources) {
                            continue;                                      // source mode: known (manifests, packs, console), not loaded as code
                        }
                        if (refusal != null) {
                            LOG.error("the module {} is a source folder (the development switch), which is refused: {}; only verified .dmod packages load",
                                    m.id(), refusal);
                            continue;
                        }
                    } else if (on && fresh) {
                        try {
                            placement.declare(ModuleParts.of(c.manifest()));
                        } catch (RuntimeException ex) {
                            LOG.warn("module {}: its parts are not known to placement: {}", m.id(), ex.getMessage());
                        }
                    }
                    if (!admit.test(m.id()) && runtime.loaded(m.id()).isEmpty()) {
                        refused.put(m.id(), m.id() + " is not loaded: the module set documents of this node could not be read, so only the"
                                + " distribution's own modules load until they are (Health, moduleSet)");
                        continue;
                    }
                    if (leaks.getOrDefault(m.id(), 0) >= LEAK_STRIKES && runtime.loaded(m.id()).isEmpty()) {
                        refused.put(m.id(), m.id() + ": its class loader leaked " + LEAK_STRIKES + " times on " + placement.self()
                                + "; restart " + placement.self() + ", then add it");
                        continue;
                    }
                    candidates.add(c);
                }
                runtime.start(new ModuleDiscovery.Found(List.copyOf(candidates), Map.of()), siteSwitch);
                LOG.info("modules of snapshot v{}: {}", snapshot.version(), candidates.stream().map(c -> c.id() + " " + c.manifest().version()).toList());
            }
            List<String> loaded = runtime.loadedIds().stream().filter(id -> !before.contains(id)).sorted().toList();
            for (String id : want) {
                if (!before.contains(id) && !loaded.contains(id)) {
                    runtime.health(id).filter(h -> h.state() == ModuleHealth.State.REFUSED || h.state() == ModuleHealth.State.OFF)
                            .ifPresent(h -> refused.putIfAbsent(id, h.reason() == null ? h.state().name().toLowerCase(Locale.ROOT) : h.reason()));
                }
            }
            try {
                applied.run();                                           // the registry sees what is loaded now: entitled only once loaded
            } catch (RuntimeException e) {
                LOG.warn("module node: the reader of the loaded modules failed after a change: {}", e.toString());
            }
            return new Applied(loaded, unloaded, refused, leaked, pending);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Whether this node serves a module it manages: loaded here (or failed, the guard answers), or placed on another node (forwarded); empty
     * for a module this node does not manage (a built-in one, a source folder not loaded as code, one it never held).
     */
    public Optional<Boolean> serving(String id) {
        ModuleRuntime rt = runtime;
        if (rt == null || !registry.containsKey(id)) {
            return Optional.empty();
        }
        return rt.health(id).map(h -> switch (h.state()) {
            case LOADED, FAILED, NOT_PLACED -> true;
            default -> false;
        });
    }

    /** The leaks of this node by module (a removed module whose class loader was not collected): Health says restart recommended. */
    public Map<String, Integer> leaks() {
        return Map.copyOf(leaks);
    }

    /** This node's id (placement's: the cluster's node id, {@code local} on a single server). */
    public String nodeId() {
        return placement.self();
    }

    /** The extension types a loaded module's beans are connected through (empty without the kernel's wiring). */
    public List<String> bridged() {
        return wiring == null ? List.of() : wiring.types();
    }

    /** Spec R4: a leaving module's jobs and Python runs are cancelled (cooperative at once, {@code bound} in all); in words. */
    public List<String> cancelWork(String id, java.time.Duration bound) {
        return wiring == null || runtime == null || runtime.loaded(id).isEmpty() ? List.of() : wiring.cancelWork(id, bound);
    }

    /** The modules loaded on this node now. */
    public List<String> loadedIds() {
        ModuleRuntime rt = runtime;
        return rt == null ? List.of() : List.copyOf(rt.loadedIds());
    }

    /** The module call guard (docs/architecture/MICROKERNEL.md section 3), or null without the kernel's wiring. */
    public com.ash.drishtiplatform.framework.server.modules.host.ModuleCallGuard guard() {
        return wiring == null ? null : wiring.guard();
    }

    public ModuleRuntime runtime() {
        return runtime;
    }

    /** A loaded module's started entries ({@code DrishtiModule}), for the lifecycle board's health; none when it is not loaded here. */
    public List<com.ash.drishtiplatform.api.kernel.module.DrishtiModule> entries(String id) {
        return wiring == null ? List.of() : wiring.entries(id);
    }

    /** True when any module of this boot is read from a source folder (the development switch). */
    public boolean developmentMode() {
        ModuleHomes h = ModuleHomes.current().orElse(null);
        return h != null && h.homes().values().stream().anyMatch(x -> x.origin() == ModuleHomes.Origin.DEVELOPMENT);
    }

    /** The route table of this node (the console's route answer asks it). */
    public RouteTable.Snapshot routes() {
        return runtime.routes().snapshot();
    }

    /** A module's verified origin here ({@code first-party} only when the first-party list verifies it). */
    public Optional<FirstParty.Origin> origin(String id) {
        return runtime == null ? Optional.empty() : runtime.origin(id);
    }

    /**
     * The folder a console takes the module's console part from ({@code module.yaml}, {@code console/}, {@code elements/}, {@code docs/}):
     * its boot folder (the site's overrides laid over it), when the module is on, is that version and has a {@code console/plugin.yaml};
     * null otherwise.
     */
    public Path consoleFolder(String id, String version) {
        Entry e = registry.get(id);
        Path dir = consoleDirs.get(id);
        if (e == null || e.state() != State.ACTIVE || !e.version().equals(version) || dir == null
                || !Files.isRegularFile(dir.resolve("console").resolve("plugin.yaml"))) {
            return null;
        }
        return dir;
    }

    /** Whether the module's boot folder has a console part. */
    public boolean hasConsole(String id) {
        Path dir = consoleDirs.get(id);
        return dir != null && Files.isRegularFile(dir.resolve("console").resolve("plugin.yaml"));
    }

    /** The entry of a module's manifest folder: its names (claims), console routes and manifest. */
    private static Entry entryOf(ModuleCandidate c, State state) {
        DmodManifest m = c.manifest();
        List<String> routes = new ArrayList<>();
        List<String> claims;
        try {
            Object plugin = m.console() == null ? null : m.console().get("plugin");
            if (plugin != null && c.yaml(String.valueOf(plugin), "V1").get("routes") instanceof List<?> list) {
                for (Object o : list) {
                    if (o instanceof Map<?, ?> r && r.get("path") != null) {
                        routes.add("/m/" + m.id() + r.get("path"));
                    }
                }
            }
            claims = com.ash.drishtiplatform.framework.module.runtime.Claims.of(c, List.of());
        } catch (RuntimeException ex) {
            claims = List.of();
        }
        String manifest;
        try {
            manifest = Files.readString(c.dir().resolve(DmodManifest.FILE));
        } catch (java.io.IOException e) {
            manifest = null;
        }
        return new Entry(m.id(), m.version(), state, m.title(), m.api() == null ? null : m.api().prefix(), claims, routes, manifest);
    }

    public Optional<Entry> entry(String id) {
        return Optional.ofNullable(registry.get(id));
    }

    public List<Entry> entries() {
        return new TreeMap<>(registry).values().stream().toList();
    }

    /** A word that changes whenever a module of the boot comes, goes, changes version or state (the console follows it). */
    public String fingerprint() {
        StringBuilder print = new StringBuilder();
        ModuleHomes homes = ModuleHomes.current().orElse(ModuleHomes.none());
        entries().forEach(e -> print.append(e.id()).append('@').append(e.version()).append(':').append(e.state()).append(':')
                .append(contentHash(homes, e.id())).append('|'));
        return Integer.toHexString(print.toString().hashCode());
    }

    /** The content hash of a module's package (SHA-256 of its DMOD.MF), null for a development folder. */
    public String contentHash(String id) {
        return contentHash(ModuleHomes.current().orElse(ModuleHomes.none()), id);
    }

    private static String contentHash(ModuleHomes homes, String id) {
        return homes.home(id).map(ModuleHomes.Home::contentHash).orElse(null);
    }

    /** The entry whose API prefix is {@code prefix}. */
    public Optional<Entry> byPrefix(String prefix) {
        return registry.values().stream().filter(e -> prefix.equals(e.prefix())).findFirst();
    }

    /** The entry that owns a console path ({@code /m/<id>/…}). */
    public Optional<Entry> byPath(String path) {
        if (path == null || !path.startsWith("/m/")) {
            return Optional.empty();
        }
        String rest = path.substring(3);
        String id = rest.contains("/") ? rest.substring(0, rest.indexOf('/')) : rest;
        return Optional.ofNullable(registry.get(id));
    }

    // ---- saved work: needs module X ------------------------------------------------------------------------------------------------

    /**
     * The modules a saved artefact needs that are not on here (switched off, or not installed: a module this boot never accepted is
     * unknown, so a name it once owned is not found), from its stored text: an API path ({@code /api/v1/<prefix>/}), a console path
     * ({@code /m/<id>/}), a function word or a kind a module of this boot owns. Nothing is rewritten.
     */
    public List<Map<String, Object>> needs(String text) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return out;
        }
        for (Entry e : entries()) {
            if (e.state() == State.ACTIVE) {
                continue;
            }
            if (uses(e, text)) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("module", e.id());
                m.put("title", e.title());
                m.put("state", e.state().name().toLowerCase(Locale.ROOT));
                m.put("words", "needs module " + e.id() + " (off)");
                out.add(m);
            }
        }
        return out;
    }

    static boolean uses(Entry e, String text) {
        if (e.prefix() != null && text.contains("/api/v1/" + e.prefix() + "/")) {
            return true;
        }
        if (text.contains("/m/" + e.id() + "/")) {
            return true;
        }
        for (String claim : e.claims()) {
            int sp = claim.indexOf(' ');
            String kind = sp < 0 ? "" : claim.substring(0, sp);
            String name = sp < 0 ? claim : claim.substring(sp + 1);
            if ((kind.equals("function") || kind.equals("kind")) && !name.isBlank()
                    && Pattern.compile("(?<![A-Za-z0-9_-])" + Pattern.quote(name) + "(?![A-Za-z0-9_-])").matcher(text).find()) {
                return true;
            }
        }
        return false;
    }

    // ---- this node's view ----------------------------------------------------------------------------------------------------------

    /** What this node holds: each module of the boot with the version loaded here and its Health row. */
    public Map<String, Object> status() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("node", placement.self());
        List<Map<String, Object>> mods = new ArrayList<>();
        Map<String, ModuleHealth> health = new LinkedHashMap<>();
        runtime.health().forEach(h -> health.put(h.id(), h));
        ModuleHomes homes = ModuleHomes.current().orElse(ModuleHomes.none());
        for (Entry e : entries()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", e.id());
            m.put("version", e.version());
            m.put("state", e.state().name().toLowerCase(Locale.ROOT));
            m.put("loaded", runtime.loaded(e.id()).map(x -> x.manifest().version()).orElse(null));
            ModuleHealth h = health.get(e.id());
            m.put("health", h == null ? null : h.state().name());
            m.put("reason", h == null ? null : h.reason());
            m.put("origin", origin(e.id()).map(FirstParty.Origin::word).orElse(null));
            m.put("originWhy", origin(e.id()).map(FirstParty.Origin::why).orElse(null));
            m.put("routes", runtime.routes().snapshot().of(e.id()).size());
            m.put("contentHash", homes.home(e.id()).map(ModuleHomes.Home::contentHash).orElse(null));
            m.put("contributions", runtime.contributions().of(e.id()).stream().map(c -> c.surface() + " " + c.name()).toList());
            m.put("guard", guard() == null ? List.of() : guard().describe(e.id()));
            mods.add(m);
        }
        out.put("modules", mods);
        out.put("routeTable", runtime.routes().snapshot().version());
        out.put("lib", com.ash.drishtiplatform.framework.common.SharedLib.get().info());      // Admin → Modules: the shared lib jars, marked lib
        out.put("development", developmentMode());
        out.put("bridge", bridged());
        return out;
    }

    // ---- the cluster's digest -----------------------------------------------------------------------------------------------------

    /**
     * The fingerprint of the modules this node booted ({@link ModuleHomes#fingerprint()}): equal on two nodes exactly when they booted the
     * same modules at the same versions with the same content.
     */
    public String modulesFingerprint() {
        return ModuleHomes.current().orElse(ModuleHomes.none()).fingerprint();
    }

    /**
     * This node's modules as its digest carries them (KERNEL_AND_MODULES.md section 4.2.1): every module of the boot with its content
     * hash, origin, state here, the parts placed on this node and its problems, and every package the boot refused; in id order.
     */
    public List<Digest.ModuleEntry> identity() {
        ModuleHomes.Snapshot snapshot = ModuleHomes.snapshot().orElse(null);   // one value for the whole answer: homes and boot of one moment
        ModuleHomes homes = snapshot == null ? ModuleHomes.none() : snapshot.homes();
        Map<String, Digest.ModuleEntry> out = new TreeMap<>();
        (snapshot == null ? Optional.<ModuleBoot.Result>empty() : snapshot.part(ModuleBoot.Result.class)).ifPresent(b -> b.refused()
                .forEach((id, words) -> out.put(id, new Digest.ModuleEntry(id, null, null, null, stale(words) ? "stale" : "refused", List.of(),
                        List.of(new Digest.Problem(stale(words) ? "stale" : "refused", "problem", words))))));
        Map<String, List<String>> parts = partsHere();
        java.util.Set<String> known = new java.util.HashSet<>();
        for (Entry e : entries()) {
            known.add(e.id());
            ModuleHealth h = runtime == null ? null : runtime.health(e.id()).orElse(null);
            ModuleHomes.Home home = homes.home(e.id()).orElse(null);
            List<Digest.Problem> problems = new ArrayList<>();
            String state = e.state() == State.ACTIVE ? "on" : "off";
            if (h != null) {
                state = switch (h.state()) {
                    case LOADED -> "loaded";
                    case OFF -> "off";
                    case NOT_PLACED -> "not-placed";
                    case LEAVING -> "leaving";
                    case REFUSED -> stale(h.reason()) ? "stale" : "refused";
                    case FAILED -> "failed";
                };
                if (h.state() == ModuleHealth.State.REFUSED) {
                    problems.add(new Digest.Problem("V4".equals(h.check()) ? "need" : "PY".equals(h.check()) ? "python" : state, "problem", h.reason()));
                } else if (h.state() == ModuleHealth.State.OFF && h.reason() != null && h.reason().contains("requires")) {
                    problems.add(new Digest.Problem("need", "problem", e.id() + ": " + h.reason()));
                }
                if (h.state() == ModuleHealth.State.FAILED) {
                    problems.add(new Digest.Problem("failed", "problem", e.id() + ": " + h.reason()));
                }
                for (String n : h.notes()) {
                    if (n.startsWith(com.ash.drishtiplatform.framework.module.runtime.ModuleVerifier.LIBRARY_WARNING)) {
                        problems.add(new Digest.Problem("library", "warning", n.substring(com.ash.drishtiplatform.framework.module.runtime.ModuleVerifier.LIBRARY_WARNING.length())));
                    } else if (n.startsWith("warning: ")) {
                        problems.add(new Digest.Problem("resource", "warning", n.substring("warning: ".length())));
                    }
                }
            }
            String origin = home == null ? origin(e.id()).map(FirstParty.Origin::word).orElse(null)
                    : home.origin() == ModuleHomes.Origin.DEVELOPMENT ? "development" : home.origin().word();
            if ("development".equals(origin)) {
                problems.add(new Digest.Problem("development", "warning", e.id() + ": " + ModuleHomes.Origin.DEVELOPMENT.word()
                        + ": read from its source folder, not a verified .dmod"));
            }
            out.put(e.id(), new Digest.ModuleEntry(e.id(), e.version(), home == null ? null : home.contentHash(), origin, state,
                    parts.getOrDefault(e.id(), List.of()), problems, wiring == null ? Map.of() : wiring.hostLibraries(e.id())));
        }
        for (ModuleHomes.Home h : homes.homes().values()) {               // swapped in, not applied here yet (the add loads it next): off
            if (!known.contains(h.id()) && !out.containsKey(h.id())) {
                out.put(h.id(), new Digest.ModuleEntry(h.id(), h.version(), h.contentHash(), h.origin() == ModuleHomes.Origin.DEVELOPMENT
                        ? "development" : h.origin().word(), "off", List.of(), List.of(), Map.of()));
            }
        }
        return List.copyOf(out.values());
    }

    /** True when a refusal says the package was built for another kernel (its API ranges or its kernel build): a stale package. */
    static boolean stale(String words) {
        return words != null && words.contains(": built for ");
    }

    /** Module id → the parts of it placed on this node (an in-process module: its in-process parts). */
    private Map<String, List<String>> partsHere() {
        Map<String, List<String>> out = new TreeMap<>();
        try {
            String me = placement.self();
            placement.matrix().parts().stream().filter(p -> p.placed().contains(me) || "in-process".equals(p.status()))
                    .forEach(p -> out.computeIfAbsent(p.module(), k -> new ArrayList<>()).add(p.part()));
        } catch (RuntimeException ex) {
            LOG.debug("the parts placed here are not known: {}", ex.toString());
        }
        return out;
    }

    @Override
    public void close() {
        if (runtime != null) {
            runtime.close();
        }
        if (wiring != null) {
            wiring.guard().close();
        }
    }
}
