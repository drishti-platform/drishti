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
package com.ash.drishtiplatform.framework.server.lifecycle;

import com.ash.drishtiplatform.tools.codec.Hashes;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.framework.engine.command.CommandsProperties;
import com.ash.drishtiplatform.framework.engine.command.Mnemonics;
import com.ash.drishtiplatform.framework.identity.AuditLog;
import com.ash.drishtiplatform.framework.packs.ConnectorFiles;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackEnvironmentPostProcessor;
import com.ash.drishtiplatform.framework.packs.PackLoader;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import com.ash.drishtiplatform.framework.packs.SamplePolicy;
import com.ash.drishtiplatform.framework.rachana.SutraRegistry;
import com.ash.drishtiplatform.framework.server.connectors.ConnectorManager;
import com.ash.drishtiplatform.framework.server.node.DirectoryWatcher;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Keeps the running packs in step with the packs folder, without a restart. It watches the folder (file events with a
 * polling safety net, {@code drishti.packs.watch}: auto | poll | off), and an administrator's Load and Unload (and a
 * deploy or registry change) come through the same {@link #reconcile} path:
 * <ul>
 *   <li>a <b>new pack folder</b> is checked together with the loaded packs, then loaded: kinds, mnemonics, Sutras and
 *   connector templates (the template layer, merged in memory with the site files: ConnectorLayers) take effect at once;</li>
 *   <li>a <b>changed</b> {@code pack.yaml}, {@code about.yaml}, Sutra or sample is checked again and swapped in; a bad edit
 *   keeps the last good version and the problem is shown in Admin &rarr; Packs and on the Health page;</li>
 *   <li>a <b>deleted</b> pack is unloaded: connectors only it used stop, and open views of its kinds say the pack was
 *   removed. A pack another loaded pack extends is never unloaded; that is reported instead.</li>
 * </ul>
 * Bursts of file changes are debounced, one reload runs at a time, and every change is audited. Roles, graph and search
 * settings, formats, semantic hints, About pages, kind routes and sample-data folders follow too: each is a
 * {@link com.ash.drishtiplatform.framework.common.LiveSettings} that builds its new state first (a refusal changes nothing) and then swaps it in,
 * so nothing needs a restart.
 */
public final class PackReloader implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(PackReloader.class);
    private static final int MAX_FILES = 50_000;

    /** What one reconcile did: pack names loaded, reloaded and unloaded; problems by pack; and settings that need a restart. */
    public record Result(List<String> loaded, List<String> reloaded, List<String> unloaded, Map<String, String> problems, List<String> restartFor) {
        public boolean changed() {
            return !loaded.isEmpty() || !reloaded.isEmpty() || !unloaded.isEmpty();
        }
    }

    private final ConfigurableEnvironment env;
    private final PackRegistry registry;
    private final ConnectorManager connectors;
    private final SutraRegistry sutras;
    private final Mnemonics mnemonics;
    private final PackOverlay overlay;
    private final AuditLog audit;
    private final SamplePolicy samples;
    /** Everything built from settings that packs contribute; asked, in one reload at a time, to follow a change. */
    private final java.util.function.Supplier<List<com.ash.drishtiplatform.framework.common.LiveSettings>> live;
    /** The folders packs are read from, fixed when the server starts (a later change to the environment must not move them). */
    private final String packsDir;
    private final String installedDir;
    private final String watchMode;
    private final long pollMs;
    private final long debounceMs;
    private final ReentrantLock lock = new ReentrantLock();
    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());
    /** Pack folders as last seen (name to fingerprint), and the connectors held back because the packs that used them left. */
    private volatile Map<String, String> seen = Map.of();
    private final Set<String> goneConnectors = new LinkedHashSet<>();
    /** New folders that appeared while running and are not loaded (yet): tried again at every change. */
    private final Set<String> candidates = new LinkedHashSet<>();
    /**
     * Packs shut down through their lifecycle (docs/architecture/LIFECYCLE.md section 3) while the site's list or the overlay names them: left
     * out of every reconcile on this node until they are started again. In memory: the next start of the server follows the site's list.
     */
    private final Set<String> stopped = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Told after every reconcile that changed the running packs, with who changed them (the pack lifecycle follows). */
    private final List<java.util.function.Consumer<String>> changeListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final List<DirectoryWatcher> watchers = new ArrayList<>();
    private volatile String lastRun = "";
    /** Packs that are refused or kept at their last version are looked at again on this schedule even when no file changed. */
    private final com.ash.drishtiplatform.tools.concurrent.RetryBoard retry;
    private String retryContext = "";

    public PackReloader(ConfigurableEnvironment env, PackRegistry registry, ConnectorManager connectors, SutraRegistry sutras, Mnemonics mnemonics,
            PackOverlay overlay, AuditLog audit, SamplePolicy samples) {
        this(env, registry, connectors, sutras, mnemonics, overlay, audit, samples, List::of);
    }

    public PackReloader(ConfigurableEnvironment env, PackRegistry registry, ConnectorManager connectors, SutraRegistry sutras, Mnemonics mnemonics,
            PackOverlay overlay, AuditLog audit, SamplePolicy samples, java.util.function.Supplier<List<com.ash.drishtiplatform.framework.common.LiveSettings>> live) {
        this.live = live;
        this.env = env;
        this.registry = registry;
        this.connectors = connectors;
        this.sutras = sutras;
        this.mnemonics = mnemonics;
        this.overlay = overlay;
        this.audit = audit;
        this.samples = samples;
        this.packsDir = com.ash.drishtiplatform.framework.packs.PackPaths.packsDir(env);
        this.installedDir = com.ash.drishtiplatform.framework.packs.PackPaths.installedDir(env);
        this.watchMode = env.getProperty("drishti.packs.watch", "auto").strip().toLowerCase(java.util.Locale.ROOT);
        if (!Set.of("auto", "poll", "off").contains(watchMode)) {
            throw new IllegalArgumentException("drishti.packs.watch must be auto, poll or off, not " + watchMode);
        }
        this.pollMs = duration(env.getProperty("drishti.packs.poll", "5s")).toMillis();
        this.debounceMs = duration(env.getProperty("drishti.packs.reload-debounce", "750ms")).toMillis();
        this.seen = fingerprints();
        this.retry = new com.ash.drishtiplatform.tools.concurrent.RetryBoard("pack", com.ash.drishtiplatform.tools.concurrent.RetryPolicy.of("drishti.retry", env::getProperty, "packs"));
        this.retry.listener(new com.ash.drishtiplatform.tools.concurrent.RetryBoard.Listener() {
            @Override
            public void failed(String area, String key, com.ash.drishtiplatform.tools.concurrent.RetryTracker.Status s, boolean logged) {
                if (logged) {
                    audit.record("system", "pack-retry-failed", key, "attempt " + s.attempt() + ": " + s.lastError());
                }
            }

            @Override
            public void recovered(String area, String key, int failures, String lastError) {
                audit.record("system", "pack-recovered", key, "loaded after " + failures + " failed attempt(s); it was: " + lastError);
            }
        });
    }

    private static Duration duration(String text) {
        return org.springframework.boot.convert.DurationStyle.detectAndParse(text);
    }

    // -- watching --------------------------------------------------------------------------------------------------

    /**
     * The server's modules have loaded ({@code ModuleHostConfiguration#startModules}): their packs' folders are in place (a module from the
     * distribution is unpacked into its installed folder at that moment, new files with new times). What the folders hold now is what
     * the running packs were read from, so it is the starting point the watch compares with, and the watch starts here, never before:
     * a fingerprint taken while the modules were still to come made the first look reload every module pack although nothing had changed.
     */
    public void modulesLoaded() {
        lock.lock();
        try {
            seen = fingerprints();
        } finally {
            lock.unlock();
        }
        start();
    }

    /**
     * The module set changed (i9f MM06, a listener of the module snapshot): the packs of an added module load and those of a removed one
     * unload, their settings join or leave the packs' property source, exactly as a change of the folders does; nothing is written to the
     * administrator's overlay (a module's packs come and go with the module). The folders watched follow. Bounded: a reload that is running
     * is waited for at most {@code bound}, else the change is refused in words (Health names this reader late).
     */
    public Result modulesChanged(String actor, Duration bound) {
        try {
            if (!lock.tryLock(bound.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)) {
                throw new IllegalStateException("a pack reload ran longer than " + bound.toSeconds() + " s: the packs follow the module set at the next look");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted while a pack reload ran", e);
        }
        try {
            Result r = reconcile(actor, "the module set changed", Set.of(), false);
            seen = fingerprints();
            if (!watchers.isEmpty()) {                                   // a new module's pack folders are watched, a removed one's are not
                close();
                start();
            }
            return r;
        } finally {
            lock.unlock();
        }
    }

    /** Starts watching the packs folders according to {@code drishti.packs.watch} (the server: {@link #modulesLoaded}). */
    public void start() {
        if (!watchers.isEmpty()) {
            return;
        }
        for (Path root : roots()) {
            DirectoryWatcher w = new DirectoryWatcher(root, watchMode, pollMs, this::check, "drishti-packs-watch");
            w.start();
            watchers.add(w);
        }
    }

    /** {@code WATCHING}, {@code POLLING}, {@code OFF} or {@code STOPPED: reason}, for Health. */
    public String watchState() {
        return watchers.isEmpty() ? "OFF" : watchers.get(0).state();
    }

    public String lastRun() {
        return lastRun;
    }

    @Override
    public void close() {
        watchers.forEach(DirectoryWatcher::close);
        watchers.clear();
    }

    /** The folders watched: every folder a pack was found in, and the site's, the deployed and the kernel's packs folders. */
    private List<Path> roots() {
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution r = dirs();
        java.util.LinkedHashSet<Path> out = new java.util.LinkedHashSet<>();
        out.add(r.settings().siteDir());
        out.add(r.settings().installedDir());
        out.add(r.settings().kernelDir());
        r.packs().packs().values().forEach(l -> out.add(l.dir().getParent()));
        return new ArrayList<>(out);
    }

    /** The resolution, read again: modules come and go, folders appear (KERNEL_AND_MODULES.md section 18.7). */
    private com.ash.drishtiplatform.framework.common.resolution.ConfigResolution dirs() {
        return com.ash.drishtiplatform.framework.packs.PackPaths.resolve(env);
    }

    /** One look at the folders: acts only when something differs from what was last seen, after the change has settled. */
    public void check() {
        if (!lock.tryLock()) {
            return;                                                  // a reload is running; the next look sees what is left
        }
        lookLocked();
    }

    /** The same look, asked for by an Admin action: it waits for a reload that is running, so the answer it gives never misses the change. */
    public void checkNow() {
        lock.lock();
        lookLocked();
    }

    private void lookLocked() {
        try {
            Map<String, String> now = fingerprints();
            if (now.equals(seen)) {
                retryRefused();
                return;
            }
            for (int i = 0; i < 40; i++) {                           // debounce: wait until the folders stop changing
                Thread.sleep(debounceMs);
                Map<String, String> again = fingerprints();
                if (again.equals(now)) {
                    break;
                }
                now = again;
            }
            Map<String, String> before = seen;
            final Map<String, String> settled = now;
            seen = settled;
            Set<String> changed = new LinkedHashSet<>();
            settled.forEach((n, f) -> {
                if (!f.equals(before.get(n))) {
                    changed.add(n);
                    if (!before.containsKey(n) && !loadedNames().contains(n)) {
                        candidates.add(n);                           // a new folder: load it with the others
                    }
                }
            });
            before.keySet().stream().filter(n -> !settled.containsKey(n)).forEach(changed::add);
            candidates.removeIf(n -> !settled.containsKey(n));
            Result r = reconcile("watcher", "pack folder changed", changed, true);
            if (r.changed() || !r.problems().isEmpty()) {
                LOG.info("packs reloaded: loaded {}, reloaded {}, unloaded {}, problems {}", r.loaded(), r.reloaded(), r.unloaded(), r.problems());
            }
            syncRetry(true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            lock.unlock();
        }
    }

    // -- retrying what was refused ---------------------------------------------------------------------------------

    /**
     * Nothing changed in the pack folders, but a pack may still be refused (a conflict with another pack, a missing {@code extends},
     * a missing connector, a failed validation) for a reason that lies elsewhere and has since gone. Called with the lock held:
     * when a refused pack's retry is due, or anything it depends on changed (the connector files, the sample-pack switch, the
     * administrator's overlay), everything is evaluated again with the usual rules.
     */
    private void retryRefused() {
        syncRetry(false);
        String ctx = context();
        if (!ctx.equals(retryContext)) {
            retryContext = ctx;
            retry.retryAllNow();
        }
        if (retry.policy().enabled() && !retry.due().isEmpty()) {
            Result r = reconcile("retry", "automatic retry of refused packs", Set.of(), true);
            if (r.changed()) {
                LOG.info("packs retried: loaded {}, reloaded {}, unloaded {}", r.loaded(), r.reloaded(), r.unloaded());
            }
            syncRetry(true);
        }
    }

    /** Brings the retry board in line with the registry's problems; {@code ran} says a reconcile has just looked at them again. */
    private void syncRetry(boolean ran) {
        Map<String, String> problems = Map.copyOf(registry.problems());
        problems.forEach((n, m) -> {
            if (!retry.failing(n) || ran) {
                retry.failed(n, m, com.ash.drishtiplatform.tools.concurrent.RetryPolicy.looksPermanent(m));
            }
        });
        retry.statuses().keySet().stream().filter(n -> !problems.containsKey(n)).forEach(retry::succeeded);
    }

    /** What a refused pack may be waiting for: connector files, the sample-pack switch and the overlay. */
    private String context() {
        StringBuilder sb = new StringBuilder();
        sb.append(samples.hidden()).append('|').append(overlay.added()).append('|');
        try (Stream<Path> s = Files.list(connectors.files().dir())) {
            s.sorted().forEach(f -> {
                try {
                    sb.append(f.getFileName()).append(':').append(Files.size(f)).append(':').append(Files.getLastModifiedTime(f).toMillis()).append(';');
                } catch (IOException e) {
                    sb.append(f.getFileName()).append(";");
                }
            });
        } catch (IOException e) {
            sb.append("-");
        }
        return sb.toString();
    }

    /** For Admin and Health: each refused pack with its attempt, seconds to the next retry and last error. */
    public Map<String, Map<String, Object>> retryStatus() {
        Map<String, Map<String, Object>> out = new TreeMap<>();
        java.time.Instant now = java.time.Instant.now();
        retry.statuses().forEach((k, v) -> out.put(k, com.ash.drishtiplatform.tools.concurrent.RetryBoard.describe(v, now)));
        return out;
    }

    /** Admin "Retry now": looks at every refused pack again at once. Audited by the caller's actor. */
    public Result retryNow(String actor) {
        lock.lock();
        try {
            syncRetry(false);
            int n = retry.retryAllNow();
            audit.record(actor, "pack-retry-now", "packs", n + " refused pack(s) retried");
            Result r = reconcile(actor, "retry now", Set.of(), true);
            syncRetry(true);
            return r;
        } finally {
            lock.unlock();
        }
    }

    // -- the path every change takes -------------------------------------------------------------------------------

    private Set<String> loadedNames() {
        Set<String> out = new LinkedHashSet<>();
        registry.packs().forEach(p -> out.add(p.name()));
        return out;
    }

    /** The packs that should be loaded: the site's list, the administrator's overlay and new folders, minus hidden samples. */
    private List<String> desired(PackLoader loader, com.ash.drishtiplatform.framework.common.resolution.ConfigResolution dirs) {
        LinkedHashSet<String> names = new LinkedHashSet<>(java.util.Arrays.stream(com.ash.drishtiplatform.framework.packs.PackPaths.enabled(env).split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toList());
        names.addAll(overlay.added());
        names.addAll(candidates);
        dirs.packs().packs().values().stream().filter(l -> l.layer() == com.ash.drishtiplatform.framework.common.resolution.PackResolver.Layer.MODULE)
                .forEach(l -> names.add(l.name()));                   // the packs of the modules the ledger says on: back when a module is switched on
        names.removeAll(stopped);                                    // shut down through the lifecycle: not loaded until started again
        com.ash.drishtiplatform.framework.packs.edition.Edition edition = com.ash.drishtiplatform.framework.packs.edition.Editions.of(env);
        names.removeIf(n -> !edition.packAllowed(n));              // an allow-only edition: a new folder of another pack is not loaded
        names.removeIf(n -> dirs.packs().off().containsKey(n));      // a pack of a module that is off: not loaded, and unloaded when it goes off
        return samples.select(dirs, List.copyOf(names), loader);
    }

    /**
     * Brings the running packs to what the folders hold now, as far as it is valid: the entry for Admin &rarr; Packs Load
     * and Unload, the pack deploy and the registry as well as the watcher. One at a time; blocks until it can run.
     */
    public Result reconcile(String actor, String why, Set<String> changedFolders) {
        lock.lock();
        try {
            return reconcile(actor, why, changedFolders, true);
        } finally {
            lock.unlock();
        }
    }

    private Result reconcile(String actor, String why, Set<String> changedFolders, boolean persistNew) {
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution dirs = dirs();
        ConnectorFiles files = connectors.files();
        PackLoader loader = new PackLoader(files);
        Map<String, Pack> current = new LinkedHashMap<>();
        registry.packs().forEach(p -> current.put(p.name(), p));
        Map<String, String> problems = new LinkedHashMap<>();
        List<String> want = desired(loader, dirs);
        Map<String, Pack> read = new LinkedHashMap<>();
        Set<String> deleted = new LinkedHashSet<>();
        for (String n : want) {
            collect(loader, dirs, n, null, read, problems, current, deleted, new java.util.ArrayDeque<>());
        }
        // a pack that is gone from disk but another wanted pack still extends stays, as last loaded
        List<Pack> candidate = order(read);
        Set<String> touched = new LinkedHashSet<>(changedFolders);
        current.forEach((n, p) -> {
            Pack r = read.get(n);
            if (r != null && !r.manifest().equals(p.manifest())) {
                touched.add(n);
            }
        });
        List<Pack> accepted = validated(loader, candidate, current, touched, problems);
        // what changed against what runs
        Map<String, Pack> next = new LinkedHashMap<>();
        accepted.forEach(p -> next.put(p.name(), p));
        List<String> loaded = new ArrayList<>();
        List<String> reloaded = new ArrayList<>();
        List<String> unloaded = new ArrayList<>();
        next.forEach((n, p) -> {
            if (!current.containsKey(n)) {
                loaded.add(n);
            } else if (p != current.get(n) && (touched.contains(n) || !current.get(n).dir().equals(p.dir()))) {
                reloaded.add(n);
            }
        });
        current.keySet().stream().filter(n -> !next.containsKey(n)).forEach(unloaded::add);
        // sample packs that cannot be seen must also not hold on to a stale problem; a problem of a pack no longer wanted is dropped
        Map<String, String> earlier = Map.copyOf(registry.problems());
        registry.problems().putAll(problems);                        // never cleared first: a reader in between (Health) saw no problem at all
        registry.problems().keySet().retainAll(problems.keySet());
        problems.forEach((n, m) -> {
            if (!m.equals(earlier.get(n))) {
                audit.record(actor, "pack-problem", n, m);
            }
        });
        if (loaded.isEmpty() && reloaded.isEmpty() && unloaded.isEmpty()) {
            lastRun = java.time.Instant.now().toString();
            candidates.removeIf(n -> !problems.containsKey(n));
            return new Result(loaded, reloaded, unloaded, problems, List.of());
        }
        List<String> restartFor;
        try {
            restartFor = apply(loader, dirs, files, accepted, current, loaded, unloaded);
        } catch (SettingsRefused e) {
            problems.put("(all)", "the packs' settings cannot be used: " + e.getMessage() + "; nothing was changed");
            registry.problems().put("(all)", problems.get("(all)"));
            audit.record(actor, "pack-problem", "(all)", problems.get("(all)"));
            lastRun = java.time.Instant.now().toString();
            return new Result(List.of(), List.of(), List.of(), problems, List.of());
        }
        persistLoaded(persistNew ? loaded : List.of(), unloaded);   // a pack no layer has leaves the overlay whoever unloaded it; only the watcher's own loads are added
        candidates.removeIf(n -> next.containsKey(n) || !problems.containsKey(n));
        changeListeners.forEach(l -> {
            try {
                l.accept(actor);
            } catch (RuntimeException e) {
                LOG.warn("a listener of pack changes failed: {}", e.toString());
            }
        });
        loaded.forEach(n -> audit.record(actor, "pack-loaded", n, why));
        reloaded.forEach(n -> audit.record(actor, "pack-reloaded", n, why));
        unloaded.forEach(n -> audit.record(actor, "pack-unloaded", n, why));
        lastRun = java.time.Instant.now().toString();
        return new Result(loaded, reloaded, unloaded, problems, restartFor);
    }

    /** Reads {@code name} and, first, the packs it extends. A pack that cannot be read keeps its last good version. */
    private void collect(PackLoader loader, com.ash.drishtiplatform.framework.common.resolution.ConfigResolution dirs, String name, String neededBy, Map<String, Pack> read, Map<String, String> problems,
            Map<String, Pack> current, Set<String> deleted, java.util.Deque<String> path) {
        if (read.containsKey(name) || path.contains(name)) {
            return;
        }
        path.addLast(name);
        Pack p;
        boolean onDisk = dirs.packDir(name) != null;
        try {
            if (!onDisk) {
                throw new IllegalStateException("the pack folder is gone");
            }
            p = loader.readOne(dirs, name);
            checkFiles(p);
        } catch (RuntimeException e) {
            Pack last = current.get(name);
            if (!onDisk) {
                deleted.add(name);
                if (neededBy == null) {
                    if (current.containsKey(name) && java.util.Arrays.stream(com.ash.drishtiplatform.framework.packs.PackPaths.enabled(env).split(",")).map(String::trim).anyMatch(name::equals)) {
                        problems.put(name, "its folder was removed and it was unloaded, but drishti.packs.enabled still names it: the server will not start until that is changed");
                    } else if (!current.containsKey(name)) {
                        // wanted (the site's list, the overlay) and never loaded: no layer has it. Said as the start said it (Health:
                        // packsNotLoaded), at every reconcile: dropping it here lost the start's report at the first retry or watch run
                        problems.put(name, notLoaded(missing(dirs, name)));
                    }
                    path.removeLast();
                    return;                                          // unload: nothing wanted keeps it
                }
                problems.put(name, "its folder was removed, but '" + neededBy + "' extends it; kept as last loaded until '" + neededBy + "' is unloaded");
            } else if (last != null) {
                problems.put(name, describe(e) + " (the last good version keeps running)");
            } else {
                problems.put(name, notLoaded(describe(e)));
                path.removeLast();
                return;
            }
            if (last == null) {
                path.removeLast();
                return;
            }
            p = last;
        }
        for (String parent : p.parents()) {
            collect(loader, dirs, parent.trim(), name, read, problems, current, deleted, path);
        }
        path.removeLast();
        read.put(name, p);
    }

    /** The words of a pack no layer has: the loader's own (the places looked in, DRS-1041; a pack of a module that is off, DRS-1043). */
    private static String missing(com.ash.drishtiplatform.framework.common.resolution.ConfigResolution dirs, String name) {
        try {
            return "no pack '" + name + "' in any layer (found at " + com.ash.drishtiplatform.framework.packs.PackLoader.locator(dirs).apply(name) + " since)";
        } catch (RuntimeException e) {
            return describe(e);
        }
    }

    /** The problem with " (not loaded)" after it, unless it already says the pack is not loaded ("... which is not loaded"). */
    private static String notLoaded(String problem) {
        return problem.endsWith("not loaded") ? problem : problem + " (not loaded)";
    }

    private static String describe(Throwable e) {
        String m = e.getMessage();
        return m == null || m.isBlank() ? e.getClass().getSimpleName() : m;
    }

    /** The files a pack points at must read: its about, formats and semantics files are YAML. */
    private void checkFiles(Pack p) {
        for (String key : new String[] {"about", "formats", "semantics"}) {
            Object rel = p.manifest().get(key);
            if (rel == null && !"about".equals(key)) {
                rel = "formats".equals(key) ? "config/formats.yaml" : "config/semantics.yaml";
            } else if (rel == null) {
                rel = "config/about.yaml";
            }
            Path f = p.resolve(String.valueOf(rel));
            if (Files.isRegularFile(f)) {
                try {
                    yaml.readTree(java.nio.file.Files.readAllBytes(f));
                } catch (IOException e) {
                    throw new IllegalStateException(p.dir().relativize(f) + " is not valid YAML: " + firstLine(e.getMessage()));
                }
            }
        }
    }

    private static String firstLine(String s) {
        return s == null ? "" : s.lines().findFirst().orElse("");
    }

    /** Dependencies first, each pack once (the loader's own order for a set of packs it already read). */
    private static List<Pack> order(Map<String, Pack> read) {
        List<Pack> out = new ArrayList<>();
        Set<String> done = new LinkedHashSet<>();
        for (String n : read.keySet()) {
            visit(n, read, done, out);
        }
        return out;
    }

    private static void visit(String n, Map<String, Pack> read, Set<String> done, List<Pack> out) {
        Pack p = read.get(n);
        if (p == null || !done.add(n)) {
            return;
        }
        for (String parent : p.parents()) {
            visit(parent.trim(), read, done, out);
        }
        out.add(p);
    }

    /**
     * Checks the packs together (what the server does at start). When they do not fit, the packs that changed go back
     * to their last good version (or are left out when they are new), one at a time, so one bad pack does not hold up the rest.
     */
    private List<Pack> validated(PackLoader loader, List<Pack> candidate, Map<String, Pack> current, Set<String> touched, Map<String, String> problems) {
        String error = problem(loader, candidate);
        if (error == null) {
            return candidate;
        }
        List<String> suspects = candidate.stream().map(Pack::name).filter(n -> touched.contains(n) || !current.containsKey(n)).toList();
        for (String n : suspects.reversed()) {                       // the most specific first: a pack before the packs it extends
            List<Pack> without = revert(candidate, current, Set.of(n));
            if (problem(loader, without) == null) {
                problems.put(n, (current.containsKey(n) ? error + " (the last good version keeps running)" : notLoaded(error)));
                return without;
            }
        }
        Set<String> out = new LinkedHashSet<>(suspects);
        List<Pack> all = revert(candidate, current, out);
        String again = problem(loader, all);
        if (again == null) {
            // several packs clash with what runs (a site's pack against every pack of a module): one at a time none fits, all together none is
            // kept. An innocent pack (one beside a clashing core) must not pay for them: each is put back in turn when the rest still fits
            for (String n : suspects) {
                Set<String> without = new LinkedHashSet<>(out);
                without.remove(n);
                List<Pack> trial = revert(candidate, current, without);
                if (problem(loader, trial) == null && trial.stream().anyMatch(q -> q.name().equals(n))) {
                    out = without;
                    all = trial;
                }
            }
        }
        for (String n : out) {
            // each pack left out is told its own reason: its clash with the packs kept, never the first clash of the whole set (another pair's)
            String own = error;
            if (again == null) {
                Set<String> others = new LinkedHashSet<>(out);
                others.remove(n);
                String alone = problem(loader, revert(candidate, current, others));
                own = alone == null ? error : alone;
            }
            problems.put(n, (current.containsKey(n) ? own + " (the last good version keeps running)" : notLoaded(own)));
        }
        if (again == null) {
            return all;
        }
        suspects.forEach(n -> problems.putIfAbsent(n, (current.containsKey(n) ? error + " (the last good version keeps running)" : notLoaded(error))));
        problems.put("(all)", "the packs on disk do not fit together: " + again + "; nothing was changed");
        return new ArrayList<>(current.values());
    }

    private static List<Pack> revert(List<Pack> candidate, Map<String, Pack> current, Set<String> names) {
        List<Pack> out = new ArrayList<>();
        Set<String> removedNew = new LinkedHashSet<>();
        for (Pack p : candidate) {
            if (!names.contains(p.name())) {
                out.add(p);
            } else if (current.containsKey(p.name())) {
                out.add(current.get(p.name()));
            } else {
                removedNew.add(p.name());
            }
        }
        // a new pack left out takes with it the packs that extend it and are also new
        boolean again = true;
        while (again) {
            again = false;
            for (java.util.Iterator<Pack> it = out.iterator(); it.hasNext(); ) {
                Pack p = it.next();
                if (!current.containsKey(p.name()) && p.parents().stream().anyMatch(removedNew::contains)) {
                    removedNew.add(p.name());
                    it.remove();
                    again = true;
                }
            }
        }
        return out;
    }

    private static String problem(PackLoader loader, List<Pack> packs) {
        try {
            loader.properties(packs);
            Set<String> have = new LinkedHashSet<>();
            packs.forEach(p -> have.add(p.name()));
            for (Pack p : packs) {
                for (String parent : p.parents()) {
                    if (!have.contains(parent)) {
                        return "'" + p.name() + "' extends '" + parent + "', which is not loaded";
                    }
                }
            }
            return null;
        } catch (RuntimeException e) {
            return describe(e);
        }
    }

    /** Makes the accepted set the running one, including every setting packs contribute (see {@link com.ash.drishtiplatform.framework.common.LiveSettings}). Always returns an empty list: nothing needs a restart. */
    private List<String> apply(PackLoader loader, com.ash.drishtiplatform.framework.common.resolution.ConfigResolution dirs, ConnectorFiles files, List<Pack> packs, Map<String, Pack> current,
            List<String> loaded, List<String> unloaded) {
        Map<String, Object> oldProps = env.getPropertySources().get(PackEnvironmentPostProcessor.SOURCE) instanceof MapPropertySource m
                ? new LinkedHashMap<>(m.getSource()) : Map.of();
        List<Runnable> commits = prepareLive(loader.properties(packs));      // nothing has changed yet: a refusal here leaves everything as it was
        // the connectors' template layer is the packs' (and their source modules') own: nothing is written (ConnectorLayers)
        Map<String, Object> props = loader.properties(packs);
        replaceSource(PackEnvironmentPostProcessor.SOURCE, props);
        // mnemonics: recompute every code a pack ever contributed from the environment, so a site setting keeps winning
        Set<String> codes = new LinkedHashSet<>();
        Stream.of(oldProps.keySet(), props.keySet()).flatMap(Set::stream).filter(k -> k.startsWith("drishti.commands.mnemonics.") && k.endsWith(".kind"))
                .forEach(k -> codes.add(k.substring("drishti.commands.mnemonics.".length(), k.length() - ".kind".length())));
        Map<String, CommandsProperties.Mnemonic> table = new TreeMap<>(mnemonics.all());
        for (String code : codes) {
            table.remove(code.toUpperCase(java.util.Locale.ROOT));
            String kind = env.getProperty("drishti.commands.mnemonics." + code + ".kind");
            if (kind != null) {
                table.put(code, new CommandsProperties.Mnemonic(kind, env.getProperty("drishti.commands.mnemonics." + code + ".label", code)));
            }
        }
        mnemonics.replace(table);
        // Sutras
        List<String> sutraDirs = indexed(props, "drishti.rachana.pack-dirs");
        sutras.setPackDirs(sutraDirs);
        // the registry (kinds, python, packs shown everywhere), then the connectors
        registry.replace(packs);
        Set<String> refs = new LinkedHashSet<>();
        packs.forEach(p -> refs.addAll(p.connectorRefs()));
        current.values().stream().filter(p -> unloaded.contains(p.name())).forEach(p -> goneConnectors.addAll(p.connectorRefs()));
        goneConnectors.removeAll(refs);
        Set<String> held = new LinkedHashSet<>(goneConnectors);
        if (samples.hidden()) {
            held.addAll(SamplePolicy.sampleOnlyConnectors(dirs, loader));
            held.removeAll(refs);
        }
        connectors.suppress(held);
        commits.forEach(Runnable::run);          // roles, links, search, formats, hints, About, routes, sample folders; the view caches last
        return List.of();                       // nothing needs a restart any more: every setting packs contribute is followed live
    }

    /** Thrown when a change to what packs contribute cannot be used; raised before anything is changed. */
    private static final class SettingsRefused extends RuntimeException {
        SettingsRefused(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Asks every {@link com.ash.drishtiplatform.framework.common.LiveSettings} bean to build its new state against a candidate environment (the
     * current one with {@code props} as the packs' settings). All of them accept or the reload is refused.
     */
    private List<Runnable> prepareLive(Map<String, Object> props) {
        List<com.ash.drishtiplatform.framework.common.LiveSettings> beans = new ArrayList<>(live.get());
        if (beans.isEmpty()) {
            return List.of();
        }
        beans.sort(java.util.Comparator.comparingInt(b -> b instanceof com.ash.drishtiplatform.framework.engine.ViewPipeline ? 1 : 0));    // caches are dropped last
        org.springframework.core.env.StandardEnvironment candidate = new org.springframework.core.env.StandardEnvironment();
        org.springframework.core.env.MutablePropertySources ms = candidate.getPropertySources();
        new ArrayList<>(ms.stream().toList()).forEach(ps -> ms.remove(ps.getName()));
        env.getPropertySources().forEach(ps -> {
            if (!PackEnvironmentPostProcessor.SOURCE.equals(ps.getName()) && !"configurationProperties".equals(ps.getName())) {
                ms.addLast(ps);
            }
        });
        ms.addLast(new MapPropertySource(PackEnvironmentPostProcessor.SOURCE, props));
        List<Runnable> commits = new ArrayList<>();
        for (com.ash.drishtiplatform.framework.common.LiveSettings l : beans) {
            try {
                commits.add(l.prepare(candidate));
            } catch (RuntimeException e) {
                throw new SettingsRefused(l.getClass().getSimpleName() + ": " + describe(e), e);
            }
        }
        return commits;
    }

    private static List<String> indexed(Map<String, Object> props, String key) {
        List<String> out = new ArrayList<>();
        for (int i = 0; props.containsKey(key + "[" + i + "]"); i++) {
            out.add(String.valueOf(props.get(key + "[" + i + "]")));
        }
        return out;
    }

    private void replaceSource(String name, Map<String, Object> props) {
        MapPropertySource ps = new MapPropertySource(name, props);
        if (env.getPropertySources().contains(name)) {
            env.getPropertySources().replace(name, ps);
        } else {
            env.getPropertySources().addLast(ps);
        }
    }

    /** New folders and unloaded packs are remembered across restarts the way Admin &rarr; Packs Load and Unload do. */
    private void persistLoaded(List<String> loaded, List<String> unloaded) {
        Set<String> configured = new LinkedHashSet<>(java.util.Arrays.stream(com.ash.drishtiplatform.framework.packs.PackPaths.enabled(env).split(","))
                .map(String::trim).filter(s -> !s.isEmpty()).toList());
        List<String> added = new ArrayList<>(overlay.added());
        boolean change = false;
        com.ash.drishtiplatform.framework.common.resolution.ConfigResolution dirs = dirs();   // only a pack no layer has is forgotten; a hidden sample comes back with the mode
        for (String n : loaded) {
            var found = dirs.packs().packs().get(n);
            boolean ofAModule = found != null && found.layer() == com.ash.drishtiplatform.framework.common.resolution.PackResolver.Layer.MODULE;   // a module's pack goes with its module, never into the administrator's overlay
            if (!ofAModule && !configured.contains(n) && !added.contains(n)) {
                added.add(n);
                change = true;
            }
        }
        change |= added.removeIf(n -> unloaded.contains(n) && dirs.packDir(n) == null);
        if (change) {
            overlay.write(added);
        }
    }

    // -- the pack lifecycle's actions (docs/architecture/LIFECYCLE.md section 3) -------------------------------------------------------

    /** Hears every change of the running packs, with who made it. */
    public void onChange(java.util.function.Consumer<String> l) {
        changeListeners.add(l);
    }

    /**
     * {@code init}: reads {@code name} and checks it together with the running packs (what a load would check), changing nothing. Throws an
     * {@link IllegalStateException} with the words of what is wrong.
     */
    public Pack check(String name) {
        lock.lock();
        try {
            com.ash.drishtiplatform.framework.common.resolution.ConfigResolution dirs = dirs();
            PackLoader loader = new PackLoader(connectors.files());
            com.ash.drishtiplatform.framework.packs.edition.Editions.of(env).requirePack(name);
            Pack p = loader.readOne(dirs, name);
            checkFiles(p);
            Map<String, Pack> set = new LinkedHashMap<>();
            registry.packs().forEach(x -> set.put(x.name(), x));
            set.put(name, p);
            String bad = problem(loader, order(set));
            if (bad != null) {
                throw new IllegalStateException(bad);
            }
            return p;
        } finally {
            lock.unlock();
        }
    }

    /** {@code start}: the pack registered and served, whether the site's list, the overlay or neither names it. */
    public Result startPack(String name, String actor) {
        lock.lock();
        try {
            boolean wasStopped = stopped.remove(name);
            boolean listed = java.util.Arrays.stream(com.ash.drishtiplatform.framework.packs.PackPaths.enabled(env).split(",")).map(String::trim).anyMatch(name::equals)
                    || overlay.added().contains(name);
            if (!listed) {
                return load(name, actor);
            }
            Result r = reconcile(actor, "started from Admin -> Packs", Set.of(name), false);
            if (!loadedNames().contains(name)) {
                if (wasStopped) {
                    stopped.add(name);
                }
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "cannot start '" + name + "': " + r.problems().getOrDefault(name, String.valueOf(r.problems())));
            }
            return r;
        } finally {
            lock.unlock();
        }
    }

    /** {@code shutdown}: the pack unregistered on this node, whoever listed it (the site's list wins again at the next server start). */
    public Result stopPack(String name, String actor) {
        lock.lock();
        try {
            if (!loadedNames().contains(name)) {
                return new Result(List.of(), List.of(), List.of(), Map.of(), List.of());
            }
            if (overlay.added().contains(name)) {
                return unload(name, actor);
            }
            stopped.add(name);
            Result r = reconcile(actor, "shut down from Admin -> Packs", Set.of(name), false);
            if (!r.unloaded().contains(name)) {
                stopped.remove(name);
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "cannot shut down '" + name + "': " + r.problems());
            }
            return r;
        } finally {
            lock.unlock();
        }
    }

    /** The packs shut down through the lifecycle on this node. */
    public Set<String> stopped() {
        return Set.copyOf(stopped);
    }

    // -- Admin: Load and Unload ------------------------------------------------------------------------------------

    /**
     * Loads {@code name} (on disk, not loaded) now. Throws if it cannot be used, leaving everything as it was.
     */
    public Result load(String name, String actor) {
        lock.lock();
        try {
            if (loadedNames().contains(name)) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "'" + name + "' is already loaded");
            }
            com.ash.drishtiplatform.framework.packs.edition.Editions.of(env).requirePack(name);          // DRS-1017: not in an allow-only edition
            List<String> before = overlay.added();
            List<String> added = new ArrayList<>(before);
            added.add(name);
            overlay.write(added);
            Result r;
            try {
                r = reconcile(actor, "loaded from Admin -> Packs", Set.of(name), false);
            } catch (RuntimeException e) {
                overlay.write(before);
                throw e;
            }
            if (!r.loaded().contains(name)) {
                overlay.write(before);
                String why = r.problems().getOrDefault(name, r.problems().isEmpty() ? "the pack could not be found"
                        : String.join("; ", r.problems().values()));
                registry.problems().remove(name);
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "cannot load '" + name + "': " + why);
            }
            return r;
        } finally {
            lock.unlock();
        }
    }

    /**
     * A site's content module started (deployed, or switched on): its packs, which {@link com.ash.drishtiplatform.framework.packs.PackPaths#extraDirs}
     * now finds in the module's installed folder, load at once unless loaded already. Returns the ones loaded now.
     */
    public List<String> loadModulePacks(String module, List<String> names) {
        List<String> now = new ArrayList<>();
        for (String n : names) {
            if (!loadedNames().contains(n)) {
                load(n, "module " + module);
                now.add(n);
            }
        }
        return now;
    }

    /** Unloads a pack an administrator loaded; refuses while another loaded pack extends it. */
    public Result unload(String name, String actor) {
        lock.lock();
        try {
            List<String> needs = registry.packs().stream().filter(p -> !p.name().equals(name) && p.parents().contains(name)).map(Pack::name).toList();
            if (!needs.isEmpty()) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "cannot unload '" + name + "': " + needs + " extend it; unload those first");
            }
            List<String> before = overlay.added();
            List<String> added = new ArrayList<>(before);
            if (!added.remove(name)) {
                throw new DrishtiException(ErrorCode.BAD_REQUEST,
                        "'" + name + "' was not loaded from Admin -> Packs; it is in the site configuration (drishti.packs.enabled)");
            }
            overlay.write(added);
            candidates.remove(name);
            Result r = reconcile(actor, "unloaded from Admin -> Packs", Set.of(name), false);
            if (!r.unloaded().contains(name)) {
                overlay.write(before);
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "cannot unload '" + name + "': " + r.problems());
            }
            return r;
        } finally {
            lock.unlock();
        }
    }

    /**
     * After a loaded pack's files were replaced (a deploy, a registry upgrade or rollback): re-reads it and swaps it in. If it
     * cannot be used, {@code undo} puts the files back and this throws; the running pack is untouched either way.
     */
    public Result refresh(String name, String actor, String action, Runnable undo) {
        lock.lock();
        try {
            Result r = reconcile(actor, action, Set.of(name), false);
            String bad = r.problems().get(name);
            if (bad != null) {
                undo.run();
                seen = fingerprints();
                reconcile(actor, action + " undone", Set.of(name), false);
                throw new DrishtiException(ErrorCode.BAD_REQUEST, "cannot use '" + name + "': " + bad);
            }
            seen = fingerprints();
            return r;
        } finally {
            lock.unlock();
        }
    }

    // -- fingerprints ----------------------------------------------------------------------------------------------

    /** The pack folders as last seen (what the watch compares with). */
    Map<String, String> seen() {
        return seen;
    }

    /** For each pack folder (one holding pack.yaml): a digest of every file's path, size and modification time. */
    Map<String, String> fingerprints() {
        Map<String, String> out = new TreeMap<>();
        dirs().packs().packs().forEach((n, l) -> out.put(n, fingerprint(l.dir())));
        return out;
    }

    /**
     * A file or folder no pack change is made of: under {@code .git} or {@code __pycache__} (Python writes the latter when a pack's script
     * runs). Matched by path element, never by a "/" in the text: on Windows the separator is "\\" and a text match let every run of a
     * pack script look like an edit of the pack.
     */
    static boolean ignored(Path relative) {
        for (Path e : relative) {
            String n = e.toString();
            if (n.equals(".git") || n.equals("__pycache__")) {
                return true;
            }
        }
        return false;
    }

    private static String fingerprint(Path pack) {
        try {
            MessageDigest md = Hashes.digest("SHA-1");
            int[] count = {0};
            try (Stream<Path> s = Files.walk(pack, 8)) {
                s.filter(p -> !ignored(pack.relativize(p))).sorted().forEach(p -> {
                    if (++count[0] > MAX_FILES) {
                        return;
                    }
                    try {
                        var a = Files.readAttributes(p, java.nio.file.attribute.BasicFileAttributes.class);
                        md.update((pack.relativize(p) + "|" + a.size() + "|" + a.lastModifiedTime().toMillis() + "\n").getBytes(StandardCharsets.UTF_8));
                    } catch (IOException e) {
                        md.update(("?" + p + "\n").getBytes(StandardCharsets.UTF_8));
                    }
                });
            }
            return HexFormat.of().formatHex(md.digest());
        } catch (IOException e) {
            return "unreadable";
        }
    }
}
