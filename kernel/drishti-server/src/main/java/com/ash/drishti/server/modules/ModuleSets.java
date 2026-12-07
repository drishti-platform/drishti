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

import com.ash.drishti.api.error.DrishtiException;
import com.ash.drishti.api.error.ErrorCode;
import com.ash.drishti.api.resolution.ModuleHomes;
import com.ash.drishti.kernel.api.ledger.StampedDocument;
import com.ash.drishti.module.runtime.DmodManifest;
import com.ash.drishti.module.runtime.ModuleBoot;
import com.ash.drishti.module.runtime.ModuleSet;
import com.ash.drishti.module.runtime.ModuleSetDocument;
import com.ash.drishti.module.runtime.ModuleSetStore;
import com.ash.drishti.module.runtime.ModuleSnapshots;
import com.ash.drishti.net.digest.Digest;
import com.ash.drishti.packs.EngineFileSources;
import com.ash.drishti.packs.LaunchRoots;
import com.ash.drishti.packs.ModuleSetPlan;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * The module set service of one node (i9f MM06, KERNEL_AND_MODULES.md section 4.9; module model 2.2 and 2.3): a module is added to or removed
 * from the running installation, no restart. The ONE caller of the snapshot's swap: every change builds the whole next snapshot through
 * {@link ModuleSetPlan#build} (the start's own function) from the plan of the start and the set documents of the override store, with the
 * packages the node runs pinned (a newer file of another module is not half adopted), then runs the one path of {@link #reconcile}: the
 * modules the next snapshot no longer holds have their gate closed, their streams closed with a <em>module removed</em> event and their work
 * drained (bounded: {@code drishti.modules.unload.grace-seconds}), the snapshot is swapped in, the readers' listeners are waited for (bounded:
 * {@code drishti.modules.notify-seconds}; nothing is unloaded while one still runs), the leaving modules' jobs and Python runs are cancelled
 * ({@code drishti.modules.unload.cancel-seconds}), then the node is brought to it ({@link ModuleNode#apply}). The start's reconcile, a hot
 * add, a hot remove and (MM07) a follower's reconcile are this one code, so a restart installs what a hot add installed. The class loaders'
 * leak checks run after the change, with no lock held.
 *
 * <p>One change at a time on a node: a second waits for the first, bounded, then is refused in words; a change reached from inside a change
 * (a module's start code calling back) is refused. Refusals, in words, with nothing changed: an add whose module would not boot, whose
 * requirements are not in the set, or that the start would refuse (a retired setting or module, a production-off setting): checked before
 * anything is written; removing a module another installed module requires, or a {@code required: true} module of the distribution; a
 * module whose engine is preparing a snapshot; work still inside a leaving module at the grace. After the document is written, any fault
 * takes the change back: the row that was there before is written back (never a withdrawn row in its place), the snapshot rebuilt, the
 * entitlement rows the add opened written off, and a copied file deleted only when its module is not installed.
 */
public final class ModuleSets implements ModuleSetService, AutoCloseable, ModuleRollout.Pass {

    private static final Logger LOG = LoggerFactory.getLogger(ModuleSets.class);

    /** The bound of the listeners after a swap. */
    public static final String NOTIFY_SETTING = "drishti.modules.notify-seconds";
    /** The grace of the work inside a module being removed. */
    public static final String GRACE_SETTING = "drishti.modules.unload.grace-seconds";
    /** The bound of the cooperative cancel of a leaving module's jobs (spec R4: 60 s). */
    public static final String CANCEL_SETTING = "drishti.modules.unload.cancel-seconds";

    /** A failed start reconcile is tried again this often, at most {@link #START_TRIES} times. */
    static final Duration START_RETRY = Duration.ofSeconds(30);
    static final int START_TRIES = 20;

    /**
     * What one reconcile did.
     *
     * @param version the snapshot version it ended on
     * @param swapped whether the snapshot changed
     * @param late    the listeners that failed or did not finish within the bound (named; empty: all followed)
     * @param applied what the node loaded and unloaded
     */
    public record Reconciled(long version, boolean swapped, List<String> late, ModuleNode.Applied applied) {
    }

    /** The last change, for Health. */
    public record Last(String what, long version, List<String> late, Map<String, String> refused, Map<String, String> leaked, String at) {
    }

    /** The node results of one change, whose leak checks run once the change lock is released. */
    private static final class Pending {
        final List<ModuleNode.Applied> applied = new ArrayList<>();
    }

    private record Await(List<String> late, boolean followed) {
    }

    /** A row not stored: the document an add would write, for the build that checks it first (it wins over every stored row). */
    private record Draft(String scope, String name, String document, boolean removed, long stamp, String node) implements StampedDocument {
    }

    private final ConfigurableEnvironment env;
    private final Supplier<ModuleNode> node;
    private final Supplier<ModuleSetStore> store;
    private final ModuleTraffic traffic;
    private final Supplier<com.ash.drishti.enginehost.EngineHost> engines;
    private final Supplier<ModuleAccessRows> access;
    private final Supplier<ModuleRollout> rollout;
    /** Packages of the added folder of modules a change unloaded, until their removed row is held (then deleted) or they are added again. */
    private final Map<String, Path> leftFiles = new java.util.concurrent.ConcurrentHashMap<>();
    private final ReentrantLock lock = new ReentrantLock();
    private volatile Last last;
    /** The listeners that failed at the last change (named): told again before the next one (fix D4). */
    private volatile List<String> lateNames = List.of();
    /** Why the start could not apply the module set documents (Health), or null. */
    private volatile String startFailure;
    private volatile Thread startRetry;

    public ModuleSets(ConfigurableEnvironment env, Supplier<ModuleNode> node, Supplier<ModuleSetStore> store, ModuleTraffic traffic,
            Supplier<com.ash.drishti.enginehost.EngineHost> engines, Supplier<ModuleAccessRows> access, Supplier<ModuleRollout> rollout) {
        this.env = env;
        this.node = node;
        this.store = store;
        this.traffic = traffic;
        this.engines = engines == null ? () -> null : engines;
        this.access = access == null ? () -> null : access;
        this.rollout = rollout == null ? () -> null : rollout;
    }

    @Override
    public boolean available() {
        return ModuleSetPlan.plan(env) != null && store.get() != null && node.get() != null && node.get().runtime() != null;
    }

    /** The last change on this node (Health), or null. */
    public Last last() {
        return last;
    }

    // ---- the start ---------------------------------------------------------------------------------------------------------------

    /**
     * The start's one reconcile (once the override store is up). When it fails (the documents could not be read, a build fault) the node does
     * not fall back to every offered package: it loads only the distribution's {@code required} modules (fail closed: a module an
     * administrator removed must not run again because a read failed, fix E3), Health says why, and the reconcile is tried again every
     * {@value #START_TRIES} times at most, {@link #START_RETRY} apart, until it succeeds.
     */
    public void start() {
        String rows = rowsHash();
        try {
            reconcile("the start", true);
            startFailure = null;
            started(rows, true);
        } catch (RuntimeException | LinkageError e) {
            startFailure = "the module set documents were not applied at the start (" + e + "): only the distribution's required modules are"
                    + " loaded until they are; tried again every " + START_RETRY.toSeconds() + " s";
            LOG.error("module set: {}", startFailure);
            failClosed();
            Thread t = Thread.ofPlatform().daemon(true).name("drishti-module-set-start").unstarted(this::retryStart);
            startRetry = t;
            t.start();
            started(rows, false);
        }
    }

    /** The fail-closed load of a start whose documents could not be applied: the distribution's required modules only. */
    void failClosed() {
        ModuleNode n = node.get();
        if (n == null || n.runtime() == null) {
            return;
        }
        ModuleSetPlan.Plan plan = ModuleSetPlan.plan(env);
        java.util.Set<String> keep = plan == null ? java.util.Set.of() : java.util.Set.copyOf(plan.base().required());
        ModuleNode.Applied a = n.apply(ModuleHomes.snapshot().orElse(null), keep::contains, true);
        n.checkLeaks(a);
    }

    /** Why the start could not apply the module set documents, or null. */
    @Override
    public String startFailure() {
        return startFailure;
    }

    private void retryStart() {
        for (int i = 0; i < START_TRIES && startFailure != null; i++) {
            try {
                Thread.sleep(START_RETRY.toMillis());
                String rows = rowsHash();
                reconcile("the start, again", false);
                startFailure = null;
                started(rows, true);
                LOG.info("module set: the documents were applied after the start failed to");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (RuntimeException | LinkageError e) {
                startFailure = "the module set documents were not applied at the start, nor at " + (i + 1) + " tries since (" + e + ")";
                LOG.warn("module set: {}", startFailure);
            }
        }
    }

    @Override
    public void close() {
        Thread t = startRetry;
        if (t != null) {
            t.interrupt();
        }
    }

    // ---- the one path: build, gate and drain, swap, wait, cancel, apply ---------------------------------------------------------------

    /**
     * Brings this node to the module set now: builds the next snapshot from the plan and the documents (the running packages pinned), and when
     * it differs: closes the gate of each module it unloads and drains it, swaps it in (one more try over a newer snapshot when another writer
     * was first), waits for the listeners, cancels the leaving modules' jobs, then loads and unloads. At the start ({@code start}: before any
     * module is loaded) a store with no set document changes nothing, so nothing is built twice. MM07's follower path is this method.
     */
    public Reconciled reconcile(String why, boolean start) {
        Pending p = new Pending();
        locked(why);
        Reconciled r;
        try {
            r = reconcileLocked(why, start, null, p);
        } finally {
            lock.unlock();
            finish(p);
        }
        return withLeaks(r, p);
    }

    private Reconciled reconcileLocked(String why, boolean start, String changing, Pending p) {
        return reconcileLocked(why, start, changing, p, false);
    }

    /**
     * {@code follower} (i9f MM07: the pass of a node that did not make the change): a module the set dropped whose work does not drain within the
     * grace, or whose readers had not all followed, keeps its gate closed (the pass counts as not done and runs again); the gate opens again only
     * when the set holds the module again. On the node asked, a refusal reopens every gate (the change is taken back).
     */
    private Reconciled reconcileLocked(String why, boolean start, String changing, Pending p, boolean follower) {
        ModuleNode n = requireNode();
        ModuleSetPlan.Plan plan = ModuleSetPlan.plan(env);
        List<StampedDocument> rows = rows();
        ModuleSnapshots w = ModuleSnapshots.process();
        if (plan == null || start && rows.isEmpty()) {
            ModuleHomes.Snapshot s = w.current().orElse(null);
            return record(why, new Reconciled(s == null ? 0 : s.version(), false, List.of(), applied(p, n.apply(s))));
        }
        retellLate();
        for (int attempt = 0; ; attempt++) {
            ModuleHomes.Snapshot s = w.current().orElseThrow(() -> new DrishtiException(ErrorCode.MODULE_PART_UNAVAILABLE,
                    "this server holds no module snapshot: it did not boot modules"));
            ModuleSetPlan.Next next = ModuleSetPlan.build(plan, rows, false, pins(s, changing));
            if (same(s, next)) {
                // review F2: the snapshot already left a module still loaded (its readers were late at a change): the unload is gated too
                java.util.Set<String> held = ModuleSnapshots.boot(s).map(b -> b.modules().keySet()).orElse(java.util.Set.of());
                held.stream().filter(traffic::closed).forEach(traffic::open);   // a gate a follower kept closed, of a module the set holds again
                List<String> leaving = n.loadedIds().stream().filter(id -> !held.contains(id)).sorted().toList();
                gate(why, leaving, follower);
                remember(s, leaving);
                try {
                    cancelWork(n, leaving, true);
                    return record(why, new Reconciled(s.version(), false, List.of(), applied(p, n.apply(s))));
                } finally {
                    reopen(n, leaving, follower);
                }
            }
            java.util.Set<String> want = next.boot() == null ? java.util.Set.of() : next.boot().modules().keySet();
            want.stream().filter(traffic::closed).forEach(traffic::open);
            List<String> leaving = n.loadedIds().stream().filter(id -> !want.contains(id)).sorted().toList();
            gate(why, leaving, follower);                            // fix D2: every unload of every path is gated and drained here
            remember(s, leaving);
            try {
                ModuleHomes.Swapped swapped;
                try {
                    swapped = w.swap(s.version(), next.homes(), next.boot(), next.set());
                } catch (ModuleHomes.SwapRefused lost) {
                    if (attempt >= 2) {
                        throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, "the module set kept changing under this change (" + why + "): "
                                + lost.getMessage() + "; nothing was changed by it, try again");
                    }
                    LOG.info("module set: {} lost to v{}; built again over it", why, lost.lostTo());
                    continue;
                }
                LaunchRoots.overrides(env, next.overrides());
                LOG.info("module set: {}: snapshot v{} -> v{}\n{}", why, s.version(), swapped.after().version(), next.report());
                Await a = await(swapped.notified(), !leaving.isEmpty());
                cancelWork(n, leaving, a.followed());
                return record(why, new Reconciled(swapped.after().version(), true, a.late(),
                        applied(p, n.apply(swapped.after(), id -> true, a.followed()))));
            } finally {
                reopen(n, leaving, follower);
            }
        }
    }

    /** The packages of the added folder of the modules this change unloads, deleted once their removed row is held. */
    private void remember(ModuleHomes.Snapshot s, List<String> leaving) {
        ModuleSetPlan.Plan plan = ModuleSetPlan.plan(env);
        for (String id : leaving) {
            ModuleSnapshots.boot(s).flatMap(b -> b.module(id)).map(ModuleBoot.Module::file).filter(f -> plan != null && inAdded(plan, f))
                    .ifPresent(f -> leftFiles.put(id, f));
        }
    }

    /** The gates of the leaving modules after a change: all open again, except a follower's of a module still loaded (the set dropped it). */
    private void reopen(ModuleNode n, List<String> leaving, boolean follower) {
        for (String id : leaving) {
            if (!follower || !n.loadedIds().contains(id)) {
                traffic.open(id);
            }
        }
    }

    /** Spec R4: the jobs and Python runs of the leaving modules are cancelled, bounded, once the readers followed. */
    private void cancelWork(ModuleNode n, List<String> leaving, boolean followed) {
        if (!followed) {
            return;
        }
        Duration cancel = Duration.ofSeconds(env.getProperty(CANCEL_SETTING, Long.class, 60L));
        for (String id : leaving) {
            n.cancelWork(id, cancel).forEach(words -> LOG.warn("module {}: {}", id, words));
        }
    }

    /** The packages this node runs, pinned for the next build (fix E1), except the one being added or removed. */
    private static Map<String, ModuleBoot.Module> pins(ModuleHomes.Snapshot s, String changing) {
        Map<String, ModuleBoot.Module> out = new TreeMap<>(ModuleSnapshots.boot(s).map(ModuleBoot.Result::modules).orElse(Map.of()));
        if (changing != null) {
            out.remove(changing);
        }
        return out;
    }

    /**
     * R3 and R4 for every module a change unloads: its gate closes (new requests and calls answer {@code 404 DRS-1025}), its streams end with
     * a <em>module removed</em> event, the work already inside finishes within the grace, and none of its engines is preparing a snapshot.
     * Refused in words with every gate open again and nothing changed when one of these does not hold.
     */
    private void gate(String why, List<String> leaving, boolean follower) {
        if (leaving.isEmpty()) {
            return;
        }
        Duration grace = Duration.ofSeconds(env.getProperty(GRACE_SETTING, Long.class, 30L));
        leaving.forEach(traffic::close);
        try {
            for (String id : leaving) {
                int closed = traffic.closeStreams(id, "the module '" + id + "' is being removed from this server");
                if (closed > 0) {
                    LOG.info("module {}: {} stream(s) closed with the module removed event", id, closed);
                }
            }
            long end = System.nanoTime() + grace.toNanos();
            for (String id : leaving) {
                if (!traffic.drain(id, Duration.ofNanos(Math.max(0, end - System.nanoTime())))) {
                    throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not removed (" + why + "): " + traffic.words(id)
                            + " still running in it after " + grace.toSeconds() + " s; nothing was removed: try again when they have finished");
                }
            }
            for (String id : leaving) {
                refuseBusyEngine(id);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (!follower) {
                leaving.forEach(traffic::open);
            }
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, why + " was refused: interrupted while the work inside finished");
        } catch (RuntimeException e) {
            if (!follower) {
                leaving.forEach(traffic::open);
            }
            throw e;
        }
    }

    /** A leaving module's engine that is preparing a snapshot (a job) refuses the change; checked with the gate closed, so none starts after. */
    private void refuseBusyEngine(String id) {
        com.ash.drishti.enginehost.EngineHost host = engines.get();
        Optional<Path> dir = ModuleHomes.current().flatMap(h -> h.dir(id));
        if (host == null || dir.isEmpty()) {
            return;
        }
        for (String e : EngineFileSources.engines(dir.get())) {
            List<Map<String, String>> busy = host.engine(e).map(com.ash.drishti.enginehost.HostedEngine::preparingNow).orElse(List.of());
            if (!busy.isEmpty()) {
                throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not removed: its engine " + e + " is running a job (preparing "
                        + busy.get(0).get("snapshot") + " since " + busy.get(0).get("since") + "); wait for it to finish, or stop the engine in Admin -> Engines");
            }
        }
    }

    private static boolean same(ModuleHomes.Snapshot s, ModuleSetPlan.Next next) {
        String held = ModuleSnapshots.set(s).map(ModuleSet::fingerprint).orElse(null);
        String built = next.set() == null ? null : next.set().fingerprint();
        return s.homes().equals(next.homes()) && Objects.equals(held, built);
    }

    /**
     * Waits for the listeners of a swap (fix D4). Within {@code drishti.modules.notify-seconds} they are on time; when a module leaves, the
     * wait goes on up to the bound of every listener (each waits at most that long for its own lock), since nothing may be unloaded while
     * the packs or the engines still follow; past that, {@code followed} is false and nothing is unloaded by this change.
     */
    private Await await(CompletableFuture<List<String>> told, boolean leaving) {
        long bound = env.getProperty(NOTIFY_SETTING, Long.class, 30L);
        try {
            return followed(told.get(bound, TimeUnit.SECONDS));
        } catch (TimeoutException e) {
            if (!leaving) {
                return new Await(List.of("(the readers did not all follow within " + bound + " s; they follow when they finish)"), true);
            }
            long more = bound * Math.max(1, ModuleSnapshots.process().holder().listeners().size());
            try {
                Await a = followed(told.get(more, TimeUnit.SECONDS));
                List<String> late = new ArrayList<>(a.late());
                late.add("(the readers followed only after more than " + bound + " s)");
                return new Await(late, true);
            } catch (TimeoutException again) {
                return new Await(List.of("(the readers did not all follow within " + (bound + more) + " s: no module was unloaded under them)"), false);
            } catch (ExecutionException x) {
                return new Await(List.of("(the readers stopped: " + x.getCause() + ")"), true);
            } catch (InterruptedException x) {
                Thread.currentThread().interrupt();
                return new Await(List.of("(interrupted while the readers followed: no module was unloaded)"), false);
            }
        } catch (ExecutionException e) {
            return new Await(List.of("(the readers stopped: " + e.getCause() + ")"), true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Await(List.of("(interrupted while the readers followed: no module was unloaded)"), false);
        }
    }

    private Await followed(List<String> failed) {
        lateNames = List.copyOf(failed);
        return new Await(failed, true);
    }

    /** The listeners that failed at the last change are told again over the snapshot now, before the next change (fix D4), bounded. */
    private void retellLate() {
        List<String> names = lateNames;
        if (names.isEmpty()) {
            return;
        }
        try {
            List<String> still = ModuleSnapshots.process().holder().retell(names).get(env.getProperty(NOTIFY_SETTING, Long.class, 30L), TimeUnit.SECONDS);
            LOG.info("module set: the readers {} were told again; {}", names, still.isEmpty() ? "all followed" : "these failed again: " + still);
            lateNames = List.copyOf(still);
        } catch (TimeoutException | ExecutionException e) {
            LOG.warn("module set: the readers {} told again did not finish: {}", names, e.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Tells the listeners that failed at the last change again now (Admin, a test); answers those that failed again. */
    public List<String> retryReaders() {
        locked("tell the readers again");
        try {
            retellLate();
            return lateNames;
        } finally {
            lock.unlock();
        }
    }

    private static ModuleNode.Applied applied(Pending p, ModuleNode.Applied a) {
        p.applied.add(a);
        return a;
    }

    private Reconciled record(String why, Reconciled r) {
        last = new Last(why, r.version(), r.late(), r.applied().refused(), r.applied().leaked(), Instant.now().toString());
        if (!r.late().isEmpty()) {
            LOG.warn("module set: {}: these readers failed or were late: {}", why, r.late());
        }
        return r;
    }

    /** Runs the leak checks of a change once its lock is released (fix U4) and records what leaked. */
    private Map<String, String> finish(Pending p) {
        ModuleNode n = node.get();
        Map<String, String> leaked = new TreeMap<>();
        if (n == null) {
            return leaked;
        }
        for (ModuleNode.Applied a : p.applied) {
            leaked.putAll(n.checkLeaks(a).leaked());
        }
        p.applied.clear();
        p.applied.add(new ModuleNode.Applied(List.of(), List.of(), Map.of(), leaked));
        Last l = last;
        if (l != null && !leaked.isEmpty()) {
            Map<String, String> all = new TreeMap<>(l.leaked());
            all.putAll(leaked);
            last = new Last(l.what(), l.version(), l.late(), l.refused(), all, l.at());
        }
        return leaked;
    }

    private static Map<String, String> leaks(Pending p) {
        return p.applied.isEmpty() ? Map.of() : p.applied.get(p.applied.size() - 1).leaked();
    }

    private static Reconciled withLeaks(Reconciled r, Pending p) {
        Map<String, String> leaked = new TreeMap<>(r.applied().leaked());
        leaked.putAll(leaks(p));
        ModuleNode.Applied a = r.applied();
        return new Reconciled(r.version(), r.swapped(), r.late(), new ModuleNode.Applied(a.loaded(), a.unloaded(), a.refused(), leaked));
    }

    // ---- add: staged, the wait, Go (i9f MM07: one path for one node and many) ------------------------------------------------------------

    /**
     * What the first step of an add did, under the change lock: the staged document it wrote (or found: a resume), the row before it, the file
     * it copied; {@code done} when the add ended there (a package that names no content hash goes straight to Go).
     */
    private record Staged(ModuleSetDocument doc, StampedDocument row, StampedDocument before, Path placed, boolean resumed, Outcome done) {
    }

    /**
     * Adds a module (KERNEL_AND_MODULES.md section 4.11.10): under the change lock the checks, the file placed, the document {@code staged}
     * (content hash and file SHA-256) and a reconcile here; then, holding no lock, the wait until every member that is up and follows the set
     * has staged the package ({@code drishti.modules.stage-seconds}); then Go under the lock again: the staged row must be unchanged, the access
     * rows are written (only here, once), the document becomes {@code active}, reconcile. A member that refuses the staged package takes the add
     * back; a wait that runs out answers {@code staged} in words (nothing loaded anywhere); {@code module add <id>} again resumes at the wait.
     * With no other member the wait answers at once.
     */
    @Override
    public Outcome add(Add r, String actor) {
        String id = r.module() == null ? null : r.module().strip().toLowerCase(Locale.ROOT);
        Staged s = change("add " + id, new Pending(), p -> stageLocked(r, id, actor, p));
        if (s.done() != null) {
            return s.done();
        }
        ModuleRollout ro = rollout();
        if (ro != null && !ro.alone()) {
            ModuleRollout.Standing standing;
            try {
                standing = ro.await(ModuleRollout.Kind.ADD, s.doc());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return new Outcome("add", id, s.doc().version(), "staged", id + " " + s.doc().version() + " is staged, not loaded anywhere: the wait"
                        + " was interrupted; run module add " + id + " again to go on");
            }
            if (standing.refused() || standing.blocked()) {
                String words = ModuleRollout.words(standing, s.doc().version());
                change("take back the staged add of " + id, new Pending(), p -> {
                    takeBackStaged(id, s, words, actor, p);
                    return null;
                });
                throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, words);
            }
            if (!standing.go()) {
                LOG.info("module set: {}", ModuleRollout.words(standing, s.doc().version()));
                return new Outcome("add", id, s.doc().version(), "staged", ModuleRollout.words(standing, s.doc().version()));
            }
        }
        return change("add " + id, new Pending(), p -> goLocked(r, id, actor, s, p));
    }

    private Staged stageLocked(Add r, String id, String actor, Pending p) {
        Path placed = null;
        boolean wrote = false;
        StampedDocument before = null;
        ModuleSetStore st = null;
        try {
            st = requireStore();
            ModuleSetPlan.Plan plan = requirePlan();
            StampedDocument held = st.row(id).orElse(null);
            ModuleSetDocument heldDoc = document(held);
            if (heldDoc != null && heldDoc.state() == ModuleSetDocument.State.LEAVING) {
                throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " is leaving the module set: finish the removal first (module remove "
                        + id + "), then add it");
            }
            if (heldDoc != null && heldDoc.state() == ModuleSetDocument.State.STAGED) {
                if (r.file() != null && !r.file().isBlank()) {
                    throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " " + heldDoc.version() + " is staged already (content hash "
                            + ModuleRollout.shortHash(heldDoc.contentHash()) + "): run module add " + id + " by its id to go on, or module remove "
                            + id + " to withdraw it");
                }
                LOG.info("module set: the staged add of {} is resumed by {}", id, actor);
                return new Staged(heldDoc, held, null, null, true, null);       // a resume: nothing written, the wait again
            }
            if (r.file() != null && !r.file().isBlank()) {
                placed = place(plan, Path.of(r.file().strip()));            // A2: a file outside the folders is copied into the added folder
            }
            ModuleHomes.Snapshot s = ModuleHomes.snapshot().orElse(null);
            ModuleSet now = s == null ? null : ModuleSnapshots.set(s).orElse(null);
            if (now != null && now.state(id) == ModuleSet.Status.INSTALLED && (heldDoc == null || heldDoc.state() == ModuleSetDocument.State.ACTIVE)) {
                throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " is already installed; remove it first to add another build");
            }
            // the package: available to the set, or (no distribution named: every offered package is installed) the one the folders now offer
            List<StampedDocument> rows = rows();
            ModuleSetPlan.Next preview = ModuleSetPlan.build(plan, rows, false, pins(s, id));
            ModuleSet.Offered pkg = preview.set() == null ? null : preview.set().available().stream().filter(o -> o.id().equals(id)).findFirst()
                    .or(() -> preview.set().packageOf(id)).orElse(null);
            if (pkg == null) {
                throw new DrishtiException(ErrorCode.MODULE_OFF, "no module folder of this server offers a package of '" + id + "'"
                        + (preview.boot() != null && preview.boot().refused().containsKey(id) ? ": " + preview.boot().refused().get(id) : ""));
            }
            ModuleSetDocument active = new ModuleSetDocument(id, pkg.version(), pkg.contentHash(), "", ModuleSetDocument.State.ACTIVE, r.entitle(), r.reason(), actor);
            ModuleSetPlan.Next dry = dry(plan, rows, active, s);
            precheck(id, dry);                                               // E2: what the start would refuse is refused before anything is written
            String sha = dry.boot().module(id).map(ModuleBoot.Module::sha256).filter(x -> x != null && x.matches("[0-9a-f]{64}")).orElse("");
            ModuleRollout ro = rollout();
            if (ro != null) {                                                // a member that does not follow the set holds an add: before any write
                ModuleRollout.Standing standing = ro.now(ModuleRollout.Kind.ADD, active);
                if (standing.blocked()) {
                    throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, ModuleRollout.words(standing, pkg.version()));
                }
            }
            if (pkg.contentHash().isEmpty()) {                               // a source folder names no package: no staging, Go at once
                return new Staged(active, held, held, placed, false, goLocked(r, id, actor, new Staged(active, held, held, placed, false, null), p));
            }
            ModuleSetDocument staged = new ModuleSetDocument(id, pkg.version(), pkg.contentHash(), sha, ModuleSetDocument.State.STAGED, r.entitle(),
                    r.reason(), actor);
            before = held;
            StampedDocument written = st.put(staged, r.reason(), actor);
            wrote = true;
            Reconciled done = reconcileLocked("stage " + id, false, id, p);   // verified and unpacked here; in a named distribution nothing loads
            String refused = done.applied().refused().get(id);
            Digest.ModuleEntry mine = ModuleRollout.documentRows(ModuleHomes.snapshot().orElse(null)).get(id);
            if (refused == null && mine != null && "refused".equals(mine.state())) {
                refused = mine.problems().isEmpty() ? "refused" : mine.problems().get(0).text();
            }
            if (refused != null) {
                throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not added: " + refused);
            }
            return new Staged(staged, written, before, placed, false, null);
        } catch (RuntimeException | Error e) {
            takeBackAdd(id, st, wrote, before, List.of(), placed, actor, p, e);
            throw e;
        }
    }

    /** The build of the set with {@code doc} as the newest row of its module (a draft, not stored): what the start would make of it. */
    private static ModuleSetPlan.Next dry(ModuleSetPlan.Plan plan, List<StampedDocument> rows, ModuleSetDocument doc, ModuleHomes.Snapshot s) {
        List<StampedDocument> withDoc = new ArrayList<>(rows);
        withDoc.add(new Draft(StampedDocument.MODULE_SCOPE, doc.id(), doc.toJson(), false, Long.MAX_VALUE, "~"));
        return ModuleSetPlan.build(plan, withDoc, false, pins(s, doc.id()));
    }

    /** Go: the staged row unchanged, the access rows (the one writer, only here), the document active, the reconcile here. */
    private Outcome goLocked(Add r, String id, String actor, Staged s, Pending p) {
        ModuleSetStore st = requireStore();
        StampedDocument row = st.row(id).orElse(null);
        if (!sameRow(row, s.row())) {
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not added: its module set document was changed meanwhile by "
                    + actorOf(row) + " on " + (row == null || row.node().isBlank() ? "this node" : row.node()) + "; nothing more was done by this add");
        }
        ModuleSetDocument staged = s.doc();
        List<ModuleAccessRows.Written> opened = List.of();
        boolean wrote = false;
        try {
            ModuleSetPlan.Plan plan = requirePlan();
            ModuleSetDocument active = new ModuleSetDocument(id, staged.version(), staged.contentHash(), staged.sha256(), ModuleSetDocument.State.ACTIVE,
                    staged.entitle(), staged.reason(), staged.actor());
            List<String> requires = precheck(id, dry(plan, rows(), active, ModuleHomes.snapshot().orElse(null)));
            // S1: who may use it is written before the document is active, by this node only (owner decision 1: administrators only unless the add
            // says otherwise); a node that loads it before the rows reach it serves it to administrators only (the registry's rule)
            ModuleAccessRows rowsWriter = access.get();
            boolean kept = false;
            if (rowsWriter != null && rowsWriter.available()) {
                kept = rowsWriter.hasRoleRows(id);
                opened = rowsWriter.entitleAdded(id, staged.entitle(), staged.reason().isBlank() ? r.reason() : staged.reason(), actor, requires);
            }
            st.put(active, r.reason(), actor);
            wrote = true;
            Reconciled done = reconcileLocked("add " + id, false, id, p);
            String refused = done.applied().refused().get(id);
            ModuleNode n = node.get();
            if (refused != null) {
                if (alone()) {
                    throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not added: " + refused);
                }
                // after Go nobody withdraws: this node reports the drift, the others serve
                return new Outcome("add", id, staged.version(), "active", id + " " + staged.version() + " is installed. " + n.nodeId() + " could not load"
                        + " it: " + refused + ". The other nodes serve it; fix " + n.nodeId() + ", or remove the module");
            }
            String state = n.runtime().loaded(id).isPresent() ? "loaded" : n.serving(id).orElse(false) ? "placed elsewhere" : "off here";
            ModuleRollout ro = rollout();
            String others = ro == null ? "" : drift(ro.now(ModuleRollout.Kind.ADD, active));
            return new Outcome("add", id, staged.version(), "active", id + " " + staged.version() + " is installed (" + state + " on " + n.nodeId()
                    + ", snapshot v" + done.version() + ")" + late(done) + (kept ? keptWords(id, staged.entitle()) : "") + others);
        } catch (RuntimeException | Error e) {
            if (alone()) {
                takeBackAdd(id, st, true, s.resumed() ? null : s.before(), opened, s.placed(), actor, p, e);
            } else if (!wrote && !opened.isEmpty()) {
                try {
                    access.get().takeBack(id, opened, "the add was refused: " + e.getMessage(), actor);
                } catch (RuntimeException x) {
                    LOG.error("module set: the grants the add of {} wrote could not be written off: {}", id, x.toString());
                }
            }
            throw e;
        }
    }

    /** The other members that do not agree yet after Go (they load it when they follow; a down one when it returns), in words, or nothing. */
    private static String drift(ModuleRollout.Standing s) {
        List<String> words = s.nodes().stream().filter(x -> !x.agrees()).map(ModuleRollout.NodeStanding::words).toList();
        return words.isEmpty() ? "" : "; " + String.join("; ", words);
    }

    /** A member refused the staged package, or holds the add: the staged row this add wrote goes back to the row before it (nothing loaded). */
    private void takeBackStaged(String id, Staged s, String words, String actor, Pending p) {
        ModuleSetStore st = requireStore();
        if (!sameRow(st.row(id).orElse(null), s.row())) {
            LOG.info("module set: the staged add of {} was changed meanwhile; not taken back by this add", id);
            return;
        }
        takeBackAdd(id, st, true, s.resumed() ? null : s.before(), List.of(), s.placed(), actor, p, new IllegalStateException(words));
    }

    /**
     * Fix R1 to R3: an add that failed after its first write leaves nothing: the module's row as it was (its earlier document, its withdrawn
     * row, or "no document"), the snapshot rebuilt from it (the module unloaded through the gate when it loaded), the grants the add wrote
     * written off, and a file it copied deleted only when the module is not installed after all. A fault of the take-back itself is logged and
     * kept for Health; the add's own refusal is what the caller hears.
     */
    private void takeBackAdd(String id, ModuleSetStore st, boolean wrote, StampedDocument before, List<ModuleAccessRows.Written> opened, Path placed,
            String actor, Pending p, Throwable why) {
        String words = "the add was refused: " + (why.getMessage() == null ? why.toString() : why.getMessage());
        // a file this add copied is moved aside first: with no distribution named, a package in a folder is in the set by itself, so the
        // rebuild must not see it; a loaded module runs from its unpacked folder, never from the file
        Path aside = placed == null ? null : moveAside(placed);
        if (wrote || aside != null) {
            try {
                if (wrote) {
                    st.restore(id, before, words, actor);
                }
                reconcileLocked("take back the add of " + id, false, id, p);
            } catch (RuntimeException | LinkageError e) {
                LOG.error("module set: the add of {} could not be taken back cleanly: {}", id, e.toString());
                last = new Last("take back the add of " + id, last == null ? 0 : last.version(), List.of("(the take-back failed: " + e + ")"),
                        Map.of(id, words), Map.of(), Instant.now().toString());
            }
        }
        boolean installed = ModuleHomes.snapshot().flatMap(ModuleSnapshots::set).map(x -> x.state(id) == ModuleSet.Status.INSTALLED).orElse(false);
        ModuleNode n = node.get();
        boolean loaded = n != null && n.runtime() != null && n.runtime().loaded(id).isPresent();
        if (!opened.isEmpty() && !loaded && !installed) {
            try {
                access.get().takeBack(id, opened, words, actor);
            } catch (RuntimeException e) {
                LOG.error("module set: the grants the add of {} wrote could not be written off: {}", id, e.toString());
            }
        }
        if (aside != null) {
            if (loaded || installed) {
                moveBack(aside, placed);                                 // fix R2: the package of a module still loaded is never deleted
            } else {
                deleteQuietly(aside);                                    // not added: a file this add copied goes with it
            }
        }
    }

    /** Moves a copied package aside (a name that is not a package), or null when it is not there. */
    private static Path moveAside(Path placed) {
        Path aside = placed.resolveSibling(placed.getFileName() + ".taken-back");
        try {
            return Files.exists(placed) ? Files.move(placed, aside, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE) : null;
        } catch (IOException e) {
            LOG.warn("module set: {} could not be moved aside: {}", placed, e.toString());
            return null;
        }
    }

    private static void moveBack(Path aside, Path placed) {
        try {
            Files.move(aside, placed, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            LOG.error("module set: {} could not be put back as {}: {}", aside, placed, e.toString());
        }
    }

    /**
     * What the start refuses, for the module of an add, from the build of the set with its document: it boots (a package that verifies,
     * named after its manifest), what it requires is in the set, and no retired setting, retired module or production-off setting of its
     * manifest is set by the site. Answers the ids it requires (its grants follow them).
     */
    private List<String> precheck(String id, ModuleSetPlan.Next dry) {
        ModuleBoot.Module m = dry.boot() == null ? null : dry.boot().module(id).orElse(null);
        List<String> problems = dry.set() == null ? List.of() : dry.set().problems().stream().filter(x -> x.startsWith("`" + id + "`")).toList();
        if (m == null) {
            String why = dry.boot() != null && dry.boot().refused().containsKey(id) ? dry.boot().refused().get(id)
                    : problems.isEmpty() ? "it is not in the module set this add would make" : String.join(" ", problems);
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not added: " + why + " Nothing was changed.");
        }
        if (!problems.isEmpty()) {
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not added: " + String.join(" ", problems) + " Nothing was changed.");
        }
        Path dir = dry.homes().dir(id).orElse(m.dir());
        List<String> lines = new ArrayList<>(com.ash.drishti.packs.module.ModuleSettingsEnvironmentPostProcessor.refusalsOf(env, dir));
        lines.addAll(com.ash.drishti.server.profile.ProductionProfile.moduleRefusals(env,
                com.ash.drishti.packs.module.ModuleSettingsEnvironmentPostProcessor.productionOff(dir)));
        if (!lines.isEmpty()) {
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not added: the start would refuse it: " + String.join("; ", lines)
                    + ". Nothing was changed.");
        }
        return m.manifest().requires().stream().filter(q -> !q.optional()).map(DmodManifest.Requirement::id).toList();
    }

    /** Copies a {@code .dmod} named by path into the added folder (through a {@code .part} file), unless a module folder holds it already. */
    private static Path place(ModuleSetPlan.Plan plan, Path file) {
        Path abs = file.toAbsolutePath().normalize();
        for (Path folder : plan.homes()) {
            if (abs.getParent() != null && abs.getParent().equals(folder.toAbsolutePath().normalize())) {
                return null;                                              // offered where it lies: nothing to copy
            }
        }
        if (plan.added() == null) {
            throw new DrishtiException(ErrorCode.MODULE_PART_UNAVAILABLE, "this server has no added-modules folder (" + ModuleBoot.ADDED_SETTING
                    + "): put the file into a modules folder and add it by its id");
        }
        Path added = plan.added().toAbsolutePath().normalize();
        if (abs.getParent() != null && abs.getParent().equals(added)) {
            return null;
        }
        Path target = added.resolve(abs.getFileName().toString());
        if (Files.exists(target)) {
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, target + " is there already: add it by its id, or remove that module first");
        }
        try {
            Files.createDirectories(added);
            Path part = added.resolve(abs.getFileName() + ".part");
            Files.copy(abs, part, StandardCopyOption.REPLACE_EXISTING);
            Files.move(part, target, StandardCopyOption.ATOMIC_MOVE);
            return target;
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.MODULE_PART_UNAVAILABLE, abs + " could not be copied into " + added + ": " + e.getMessage());
        }
    }

    // ---- remove: leaving, the wait, the removed row ---------------------------------------------------------------------------------

    /** What the first step of a remove did, under the change lock: the leaving document it wrote (or found: a resume) and the row before it. */
    private record Leaving(ModuleSetDocument doc, StampedDocument row, StampedDocument before, Outcome done) {
    }

    /**
     * Removes a module (KERNEL_AND_MODULES.md section 4.11.10): under the change lock R1's checks, the document {@code leaving} and this node's
     * own gate, drain and unload (refused in words with the row written back, as on one server); then, holding no lock, the wait until no member
     * that is up and follows the set has it loaded ({@code drishti.modules.stage-seconds}); then the removed row, and a package of the added
     * folder deleted. A member that is down unloads it when it returns (the answer names it). {@code module remove} of a staged id withdraws the
     * staged add; of a leaving id resumes its wait.
     */
    @Override
    public Outcome remove(Remove r, String actor) {
        String id = r.module() == null ? "" : r.module().strip().toLowerCase(Locale.ROOT);
        Pending first = new Pending();
        Leaving l = change("remove " + id, first, p -> leaveLocked(r, id, actor, p));
        Map<String, String> leaked = new TreeMap<>(leaks(first));
        Outcome o = l.done();
        if (o == null) {
            ModuleRollout ro = rollout();
            ModuleRollout.Standing standing = null;
            if (ro != null && !ro.alone()) {
                try {
                    standing = ro.await(ModuleRollout.Kind.REMOVE, l.doc());
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return new Outcome("remove", id, l.doc().version(), "leaving", id + " is leaving: the wait was interrupted; run module remove " + id
                            + " again to finish it");
                }
            }
            ModuleRollout.Standing waited = standing;
            Pending second = new Pending();
            o = change("remove " + id, second, p -> finishRemoveLocked(r, id, actor, l, waited, p));
            leaked.putAll(leaks(second));
        }
        String leak = leaked.get(id);
        return leak == null ? o : new Outcome(o.action(), o.module(), o.version(), o.state(), o.message() + "; its classes stay in memory until "
                + node.get().nodeId() + " restarts: " + leak);
    }

    private Leaving leaveLocked(Remove r, String id, String actor, Pending p) {
        ModuleSetStore st = requireStore();
        ModuleSetPlan.Plan plan = requirePlan();
        StampedDocument held = st.row(id).orElse(null);
        ModuleSetDocument heldDoc = document(held);
        if (heldDoc != null && heldDoc.state() == ModuleSetDocument.State.STAGED) {
            return new Leaving(heldDoc, held, held, withdrawStaged(r, id, actor, heldDoc, held, plan, p));
        }
        if (heldDoc != null && heldDoc.state() == ModuleSetDocument.State.LEAVING) {
            LOG.info("module set: the removal of {} is resumed by {}", id, actor);
            return new Leaving(heldDoc, held, null, null);
        }
        ModuleHomes.Snapshot s = ModuleHomes.snapshot().orElse(null);
        ModuleSet set = s == null ? null : ModuleSnapshots.set(s).orElse(null);
        ModuleBoot.Result boot = s == null ? null : ModuleSnapshots.boot(s).orElse(null);
        if (set == null || set.state(id) != ModuleSet.Status.INSTALLED || boot == null || boot.module(id).isEmpty()) {
            throw new DrishtiException(ErrorCode.MODULE_OFF, "no module '" + id + "' is installed here");
        }
        refuseRemoval(id, plan, boot);
        ModuleBoot.Module m = boot.module(id).orElseThrow();
        ModuleSetDocument leaving = new ModuleSetDocument(id, m.version(), m.contentHash() == null ? "" : m.contentHash(),
                m.sha256() == null || !m.sha256().matches("[0-9a-f]{64}") ? "" : m.sha256(), ModuleSetDocument.State.LEAVING,
                heldDoc == null ? "" : heldDoc.entitle(), r.reason(), actor);
        StampedDocument written = st.put(leaving, r.reason(), actor);
        try {
            Reconciled done = reconcileLocked("remove " + id, false, id, p);   // R3 to R5: gated, drained, swapped out, unloaded hot
            if (node.get().runtime().loaded(id).isPresent()) {
                throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not removed: it stays loaded here ("
                        + done.applied().refused().getOrDefault(id, "see Health") + "); its row was written back");
            }
            return new Leaving(leaving, written, held, null);
        } catch (RuntimeException | Error e) {
            // fix R4, the way back: the row as it was, and the node brought to it again (a module unloaded half way is loaded again)
            try {
                st.restore(id, held, "the remove was refused: " + e.getMessage(), actor);
                reconcileLocked("take back the remove of " + id, false, id, p);
            } catch (RuntimeException | LinkageError x) {
                LOG.error("module set: the remove of {} could not be taken back cleanly: {}", id, x.toString());
            }
            throw e;
        }
    }

    /** {@code module remove} of a staged id: the staged add is withdrawn (a removed row), nothing was loaded; a package it copied goes. */
    private Outcome withdrawStaged(Remove r, String id, String actor, ModuleSetDocument staged, StampedDocument held, ModuleSetPlan.Plan plan, Pending p) {
        Path file = dry(plan, rows(), new ModuleSetDocument(id, staged.version(), staged.contentHash(), staged.sha256(), ModuleSetDocument.State.ACTIVE,
                staged.entitle(), staged.reason(), staged.actor()), ModuleHomes.snapshot().orElse(null)).boot().module(id).map(ModuleBoot.Module::file).orElse(null);
        st().remove(id, r.reason(), actor);
        Reconciled done = reconcileLocked("withdraw the staged add of " + id, false, id, p);
        if (file != null && inAdded(plan, file) && node.get().runtime().loaded(id).isEmpty()) {
            deleteQuietly(file);
        }
        dropRemovedPackages(plan);
        return new Outcome("remove", id, staged.version(), "removed", id + " " + staged.version() + " was staged and is withdrawn: nothing was loaded"
                + " on any node (snapshot v" + done.version() + ")");
    }

    /** The removed row, once the members followed the leaving one or the wait ran out; the package of the added folder deleted here. */
    private Outcome finishRemoveLocked(Remove r, String id, String actor, Leaving l, ModuleRollout.Standing waited, Pending p) {
        ModuleSetStore st = requireStore();
        StampedDocument row = st.row(id).orElse(null);
        if (!sameRow(row, l.row())) {
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not removed: its module set document was changed meanwhile by "
                    + actorOf(row) + " on " + (row == null || row.node().isBlank() ? "this node" : row.node()) + "; nothing more was done by this remove");
        }
        st.remove(id, r.reason(), actor);
        Reconciled done = reconcileLocked("remove " + id, false, id, p);
        dropRemovedPackages(requirePlan());
        String others = waited == null ? "" : waited.nodes().stream().filter(x -> !x.agrees()).map(ModuleRollout.NodeStanding::words)
                .reduce("", (a, b) -> a + "; " + b);
        return new Outcome("remove", id, l.doc().version(), "removed", id + " " + l.doc().version() + " is removed (snapshot v" + done.version() + ")"
                + late(done) + others);
    }

    // ---- the follower (i9f MM07) ----------------------------------------------------------------------------------------------------

    /**
     * A follower's pass ({@link ModuleRollout}): the one path over the rows held now, gate and drain kept closed for a module the set dropped
     * whose work is still inside (the pass counts as not done and is run again); then the packages of the added folder of modules whose removed
     * row this node now holds are deleted. Writes no document, no access row and no audit line.
     */
    @Override
    public void pass(String why) {
        follow(why);
    }

    public Reconciled follow(String why) {
        Pending p = new Pending();
        locked(why);
        Reconciled r;
        try {
            r = reconcileLocked(why, false, null, p, true);
            ModuleSetPlan.Plan plan = ModuleSetPlan.plan(env);
            if (plan != null) {
                dropRemovedPackages(plan);
            }
            if (!r.applied().refused().isEmpty()) {
                List<String> stay = r.applied().refused().keySet().stream().filter(id -> node.get().runtime().loaded(id).isPresent()
                        && !ModuleSnapshots.boot(ModuleHomes.snapshot().orElse(null)).map(b -> b.modules().containsKey(id)).orElse(false)).toList();
                if (!stay.isEmpty()) {
                    throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, String.join(", ", stay) + " stays loaded here: the readers of the change"
                            + " had not all followed it; its gate stays closed and the unload is tried again");
                }
            }
        } finally {
            lock.unlock();
            finish(p);
        }
        return withLeaks(r, p);
    }

    /**
     * Packages in the added folder of modules a change unloaded (remembered at the unload): deleted once this node holds the module's removed row
     * and the module is not loaded; forgotten when the module is in the set again. Never on {@code leaving}.
     */
    private void dropRemovedPackages(ModuleSetPlan.Plan plan) {
        ModuleSetStore st = store.get();
        if (st == null) {
            return;
        }
        for (Map.Entry<String, Path> e : List.copyOf(leftFiles.entrySet())) {
            String id = e.getKey();
            StampedDocument row = st.row(id).orElse(null);
            ModuleSetDocument d = document(row);
            if (d != null && d.state() != ModuleSetDocument.State.LEAVING) {
                leftFiles.remove(id);                                    // in the set again: the file stays
            } else if (row != null && row.removed() && !ModuleSetStore.unset(row) && node.get().runtime().loaded(id).isEmpty()) {
                if (inAdded(plan, e.getValue())) {
                    deleteQuietly(e.getValue());                         // R6: a package in the added folder goes; one in an operator's folder stays
                }
                leftFiles.remove(id);
            }
        }
    }

    private static boolean inAdded(ModuleSetPlan.Plan plan, Path file) {
        return file != null && plan.added() != null && file.toAbsolutePath().normalize().getParent() != null
                && file.toAbsolutePath().normalize().getParent().equals(plan.added().toAbsolutePath().normalize());
    }

    /** R1: what keeps the module in, in words: the distribution fixes it, or an installed module requires it. */
    private static void refuseRemoval(String id, ModuleSetPlan.Plan plan, ModuleBoot.Result boot) {
        if (plan.base().required().contains(id)) {
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " is required by the distribution " + plan.base().name()
                    + " (required: true): it cannot be removed");
        }
        List<String> by = boot.modules().values().stream().filter(o -> !o.id().equals(id))
                .filter(o -> o.manifest().requires().stream().anyMatch(q -> !q.optional() && q.id().equals(id))).map(ModuleBoot.Module::id).sorted().toList();
        if (!by.isEmpty()) {
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " is required by " + String.join(", ", by) + ": remove "
                    + (by.size() == 1 ? "that module" : "those modules") + " first");
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------------------------------------

    private void locked(String what) {
        if (lock.isHeldByCurrentThread()) {                              // a module's start code reached back here: never a half-applied change
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, "a change of the module set is under way on this thread; " + what
                    + " was not started (a module's own code cannot change the module set)");
        }
        try {
            if (!lock.tryLock(env.getProperty(GRACE_SETTING, Long.class, 30L) + env.getProperty(NOTIFY_SETTING, Long.class, 30L), TimeUnit.SECONDS)) {
                throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, "another change of the module set is running on this node; " + what
                        + " was not started: try again when it has finished");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, what + " was not started: interrupted");
        }
    }

    private List<StampedDocument> rows() {
        ModuleSetStore st = store.get();
        return st == null ? List.of() : st.rows();
    }

    private ModuleSetStore requireStore() {
        ModuleSetStore st = store.get();
        if (st == null) {
            throw new DrishtiException(ErrorCode.MODULE_PART_UNAVAILABLE, "this server has no override store, so the module set cannot be changed");
        }
        return st;
    }

    private ModuleSetPlan.Plan requirePlan() {
        ModuleSetPlan.Plan p = ModuleSetPlan.plan(env);
        if (p == null) {
            throw new DrishtiException(ErrorCode.MODULE_PART_UNAVAILABLE, "this server did not boot modules, so the module set cannot be changed");
        }
        return p;
    }

    private ModuleNode requireNode() {
        ModuleNode n = node.get();
        if (n == null || n.runtime() == null) {
            throw new DrishtiException(ErrorCode.MODULE_PART_UNAVAILABLE, "this server's module node is not running");
        }
        return n;
    }

    /** Runs {@code body} under the change lock; the leak checks of what it applied run once the lock is released. */
    private <T> T change(String what, Pending p, java.util.function.Function<Pending, T> body) {
        locked(what);
        try {
            return body.apply(p);
        } finally {
            lock.unlock();
            finish(p);
        }
    }

    private ModuleRollout rollout() {
        return rollout.get();
    }

    /** True when no other member is up (a single server, or every other member dead or gone); a rollout that cannot tell is alone. */
    private boolean alone() {
        try {
            ModuleRollout ro = rollout.get();
            return ro == null || ro.alone();
        } catch (RuntimeException e) {
            return true;
        }
    }

    private ModuleSetStore st() {
        return requireStore();
    }

    /** The document of a row, or null (no row, a withdrawn or unset row, a document that does not read). */
    static ModuleSetDocument document(StampedDocument row) {
        if (row == null || row.removed()) {
            return null;
        }
        try {
            return ModuleSetDocument.read(row.document());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** The same stored row: both none, or the same stamp and node. */
    static boolean sameRow(StampedDocument a, StampedDocument b) {
        return a == null ? b == null : b != null && a.stamp() == b.stamp() && a.node().equals(b.node());
    }

    /** Who wrote a row, for the words. */
    static String actorOf(StampedDocument row) {
        if (row instanceof com.ash.drishti.identity.OverrideStore.Doc d && !d.actor().isBlank()) {
            return d.actor();
        }
        ModuleSetDocument d = document(row);
        return d == null || d.actor().isBlank() ? "another administrator" : d.actor();
    }

    /** The readers that did not follow the last change (named), for the digest. */
    @Override
    public List<String> lateReaders() {
        return lateNames;
    }

    /** The start's reconcile ended (or failed closed): the follower starts from the rows it read before. */
    private void started(String rows, boolean ok) {
        try {
            ModuleRollout ro = rollout.get();
            if (ro != null) {
                ro.started(rows, ok);
            }
        } catch (RuntimeException e) {
            LOG.warn("module set: the follower was not told the start ended: {}", e.toString());
        }
    }

    private String rowsHash() {
        ModuleSetStore st = store.get();
        return st == null ? "" : st.rowsHash();
    }

    /** The add's words when the module had access rows already (review 4.2): they were kept, and the add's entitlement was not written. */
    static String keptWords(String id, String entitle) {
        String asked = entitle == null || entitle.isBlank() ? "admins" : entitle.strip();
        return "; the access rows of an earlier install of " + id + " were kept, so this add's entitlement (" + asked + ") was not written:"
                + " change who may use it in Admin -> Modules -> Access";
    }

    private static String late(Reconciled r) {
        return r.late().isEmpty() ? "" : "; these readers did not follow the change (Health): " + String.join(", ", r.late());
    }

    private static void deleteQuietly(Path p) {
        if (p == null) {
            return;
        }
        try {
            Files.deleteIfExists(p);
        } catch (IOException e) {
            LOG.warn("module set: {} could not be deleted: {}", p, e.toString());
        }
    }

    /** Health's row of the module set service: the last change, its late readers, refusals and leaks, and a start that failed closed. */
    public Map<String, Object> figures() {
        Map<String, Object> m = new LinkedHashMap<>();
        Last l = last;
        m.put("available", available());
        if (startFailure != null) {
            m.put("startFailed", startFailure);
        }
        if (l != null) {
            m.put("last", l.what());
            m.put("version", l.version());
            m.put("at", l.at());
            m.put("lateReaders", l.late());
            m.put("refused", l.refused());
            m.put("leaked", l.leaked());
        }
        ModuleNode n = node.get();
        Map<String, Integer> leaks = n == null ? Map.of() : n.leaks();
        m.put("restartRecommended", !leaks.isEmpty());
        if (!leaks.isEmpty()) {
            m.put("why", "class loaders of removed modules were not collected (" + leaks + "): their memory is held until this node restarts");
        }
        ModuleSet set = ModuleHomes.snapshot().flatMap(ModuleSnapshots::set).orElse(null);
        m.put("available packages", set == null ? List.of() : set.available().stream()
                .map(o -> "available " + o.id() + " " + o.version() + ": " + ModuleBoot.availableWords(o.id())).toList());
        return m;
    }
}
