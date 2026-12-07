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
package com.ash.drishti.server.modules;

import com.ash.drishti.api.resolution.ModuleHomes;
import com.ash.drishti.module.runtime.Contributions;
import com.ash.drishti.module.runtime.DmodManifest;
import com.ash.drishti.module.runtime.FirstParty;
import com.ash.drishti.module.runtime.KernelFacts;
import com.ash.drishti.module.runtime.LoadedModule;
import com.ash.drishti.module.runtime.ModuleBoot;
import com.ash.drishti.module.runtime.ModuleCandidate;
import com.ash.drishti.module.runtime.ModuleDiscovery;
import com.ash.drishti.module.runtime.ModuleHealth;
import com.ash.drishti.module.runtime.ModuleHost;
import com.ash.drishti.module.runtime.ModuleRuntime;
import com.ash.drishti.module.runtime.RouteTable;
import com.ash.drishti.module.runtime.placement.ModuleParts;
import com.ash.drishti.net.digest.Digest;
import com.ash.drishti.server.modules.host.ApiMounts;
import com.ash.drishti.server.placement.PlacementHost;
import com.ash.drishti.server.placement.PlacementService;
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
 * This node's modules (KERNEL_AND_MODULES.md sections 4.1 and 4.2): the one {@link ModuleRuntime} of the server, loaded at start from the
 * modules the module boot accepted ({@link ModuleBoot#current}: the {@code .dmod} files beside the server, or under the development switch
 * their source folders). Nothing is deployed, upgraded or removed while the server runs: a module is a file and a restart. A node that
 * holds no part of a module keeps only its entry: placement forwards the module's requests to the node that does.
 *
 * <p>The reads here are over the boot result: the entries (every module of the boot, on or off), what saved work needs, a console path's
 * module, the console folders, this node's status and its {@link #identity() identity} in the cluster's digest (each module's content
 * hash, origin, switch, parts placed here and problems, with {@link #modulesFingerprint() the boot's fingerprint}), which Admin → Modules
 * compares across the nodes.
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
    private final com.ash.drishti.server.modules.host.ModuleWiring wiring;
    private final Map<String, Entry> registry = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, Path> consoleDirs = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.locks.ReentrantLock lock = new java.util.concurrent.locks.ReentrantLock();
    private ModuleRuntime runtime;
    /** The snapshot version this node started its modules from: a module missing from a later snapshot was swapped out. */
    private volatile long startVersion = Long.MAX_VALUE;
    private volatile Predicate<String> siteSwitch = id -> true;
    private volatile Supplier<String> developmentRefusal = () -> null;
    private volatile boolean loadSources;

    /**
     * @param facts   what this host is (the boot's facts, with its first-party list)
     * @param wiring  the kernel's part of a loaded module (the registration bridge and its entry), or null for none
     */
    public ModuleNode(KernelFacts facts, PlacementService placement, ApiMounts mounts, com.ash.drishti.server.modules.host.ModuleWiring wiring) {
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

    /** Tells placement of every module the boot accepted and loads those placed here. */
    public ModuleNode start(ApplicationContext parent) {
        lock.lock();
        try {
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
                }
            };
            ModuleHomes.Snapshot snapshot = ModuleHomes.snapshot().orElse(null);   // one value: the boot result and its homes of one moment
            ModuleBoot.Result boot = snapshot == null ? null : snapshot.part(ModuleBoot.Result.class).orElse(null);
            List<ModuleCandidate> candidates = new ArrayList<>();           // the modules to load
            java.util.Set<String> development = new java.util.HashSet<>();  // the ones read from source folders
            ModuleHomes homes = snapshot == null ? ModuleHomes.none() : snapshot.homes();
            startVersion = snapshot == null ? 0 : snapshot.version();
            if (boot != null) {
                String refused = developmentRefusal.get();
                for (ModuleBoot.Module m : boot.modules().values()) {
                    boolean on = siteSwitch.test(m.id());
                    ModuleCandidate c = m.candidate();
                    registry.put(m.id(), entryOf(c, on ? State.ACTIVE : State.OFF));   // every module of the boot is known here
                    homes.dir(m.id()).ifPresent(d -> consoleDirs.put(m.id(), d));
                    if (m.origin() == ModuleHomes.Origin.DEVELOPMENT) {
                        development.add(m.id());
                        if (!loadSources) {
                            continue;                                      // source mode: known (manifests, packs, console), not loaded as code
                        }
                        if (refused != null) {
                            LOG.error("the module {} is a source folder (the development switch), which is refused: {}; only verified .dmod packages load",
                                    m.id(), refused);
                            continue;
                        }
                    } else if (on) {
                        try {
                            placement.declare(ModuleParts.of(c.manifest()));
                        } catch (RuntimeException ex) {
                            LOG.warn("module {}: its parts are not known to placement: {}", m.id(), ex.getMessage());
                        }
                    }
                    candidates.add(c);
                }
                LOG.info("modules from the boot: {}", candidates.stream().map(c -> c.id() + " " + c.manifest().version()).toList());
            }
            runtime = new ModuleRuntime(facts, parent, ModuleNode.class.getClassLoader(), host)
                    .development(c -> development.contains(c.id()))
                    .libraries(com.ash.drishti.common.SharedLib.get().any() ? com.ash.drishti.common.SharedLib.get().loader() : null);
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
            runtime.start(new ModuleDiscovery.Found(List.copyOf(candidates), Map.of()), siteSwitch);
            return this;
        } finally {
            lock.unlock();
        }
    }

    /** This node's id (placement's: the cluster's node id, {@code local} on a single server). */
    public String nodeId() {
        return placement.self();
    }

    /** The extension types a loaded module's beans are connected through (empty without the kernel's wiring). */
    public List<String> bridged() {
        return wiring == null ? List.of() : wiring.types();
    }

    /** The module call guard (docs/architecture/MICROKERNEL.md section 3), or null without the kernel's wiring. */
    public com.ash.drishti.server.modules.host.ModuleCallGuard guard() {
        return wiring == null ? null : wiring.guard();
    }

    public ModuleRuntime runtime() {
        return runtime;
    }

    /** A loaded module's started entries ({@code DrishtiModule}), for the lifecycle board's health; none when it is not loaded here. */
    public List<com.ash.drishti.kernel.api.module.DrishtiModule> entries(String id) {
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
            claims = com.ash.drishti.module.runtime.Claims.of(c, List.of());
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
        out.put("lib", com.ash.drishti.common.SharedLib.get().info());      // Admin → Modules: the shared lib jars, marked lib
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
            if (snapshot != null && snapshot.version() > startVersion && homes.home(e.id()).isEmpty()) {
                continue;                                                 // swapped out of the snapshot since this node started: not here
            }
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
                    if (n.startsWith(com.ash.drishti.module.runtime.ModuleVerifier.LIBRARY_WARNING)) {
                        problems.add(new Digest.Problem("library", "warning", n.substring(com.ash.drishti.module.runtime.ModuleVerifier.LIBRARY_WARNING.length())));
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
        for (ModuleHomes.Home h : homes.homes().values()) {               // installed by a swap, not loaded here yet (MM06 loads it): off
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
