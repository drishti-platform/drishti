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
import com.ash.drishti.identity.SwitchLedger;
import com.ash.drishti.kernel.api.ledger.StampedDocument;
import com.ash.drishti.module.runtime.ModuleBoot;
import com.ash.drishti.module.runtime.ModuleSet;
import com.ash.drishti.module.runtime.ModuleSetDocument;
import com.ash.drishti.module.runtime.ModuleSetStore;
import com.ash.drishti.module.runtime.ModuleSnapshots;
import com.ash.drishti.packs.EngineFileSources;
import com.ash.drishti.packs.LaunchRoots;
import com.ash.drishti.packs.ModuleSetPlan;
import com.ash.drishti.registry.ModuleGrants;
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
 * {@link ModuleSetPlan#build} (the start's own function) from the plan of the start and the set documents of the override store, swaps it
 * in, waits for the readers' listeners (bounded: {@code drishti.modules.notify-seconds}), then brings the node's loaded modules to it
 * ({@link ModuleNode#apply}). The start's one reconcile ({@link #reconcile}) is the same code, so a restart installs what a hot add installed.
 *
 * <p>One change at a time on a node: a second waits for the first, bounded, then is refused in words. A swap that lost to another writer is
 * built again over the newer snapshot (twice at most). Refusals, in words, with nothing changed: removing a module another installed module
 * requires, or a {@code required: true} module of the distribution; a module whose engine is preparing a snapshot (a job); requests still
 * inside the module's API when the grace ({@code drishti.modules.unload.grace-seconds}) is over. In-flight work: the remove closes the
 * module's gate first (new requests: {@code 404 DRS-1025}, "being removed"), the requests already inside finish within the grace, then the
 * module is unloaded; nothing is cut off half way. An add whose module does not load (claims, a requirement, a retired setting, its own
 * start) is taken back: the document is withdrawn, the snapshot rebuilt, a copied file deleted.
 */
public final class ModuleSets implements ModuleSetService {

    private static final Logger LOG = LoggerFactory.getLogger(ModuleSets.class);

    /** The bound of the listeners after a swap. */
    public static final String NOTIFY_SETTING = "drishti.modules.notify-seconds";
    /** The grace of the requests inside a module being removed. */
    public static final String GRACE_SETTING = "drishti.modules.unload.grace-seconds";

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

    private final ConfigurableEnvironment env;
    private final Supplier<ModuleNode> node;
    private final Supplier<ModuleSetStore> store;
    private final ModuleTraffic traffic;
    private final Supplier<com.ash.drishti.enginehost.EngineHost> engines;
    private final Supplier<SwitchLedger> ledger;
    private final Supplier<ModuleEvents> events;
    private final ReentrantLock lock = new ReentrantLock();
    private volatile Last last;

    public ModuleSets(ConfigurableEnvironment env, Supplier<ModuleNode> node, Supplier<ModuleSetStore> store, ModuleTraffic traffic,
            Supplier<com.ash.drishti.enginehost.EngineHost> engines, Supplier<SwitchLedger> ledger, Supplier<ModuleEvents> events) {
        this.env = env;
        this.node = node;
        this.store = store;
        this.traffic = traffic;
        this.engines = engines == null ? () -> null : engines;
        this.ledger = ledger == null ? () -> null : ledger;
        this.events = events == null ? () -> null : events;
    }

    @Override
    public boolean available() {
        return ModuleSetPlan.plan(env) != null && store.get() != null && node.get() != null && node.get().runtime() != null;
    }

    /** The last change on this node (Health), or null. */
    public Last last() {
        return last;
    }

    // ---- the one path: build, swap, wait, apply -------------------------------------------------------------------------------------

    /**
     * Brings this node to the module set now: builds the next snapshot from the plan and the documents, swaps it in when it differs (one more
     * try over a newer snapshot when another writer was first), waits for the listeners (bounded), then loads and unloads. At the start
     * ({@code start}: before any module is loaded) a store with no set document changes nothing, so nothing is built twice.
     */
    public Reconciled reconcile(String why, boolean start) {
        locked(why);
        try {
            return reconcileLocked(why, start);
        } finally {
            lock.unlock();
        }
    }

    private Reconciled reconcileLocked(String why, boolean start) {
        ModuleNode n = requireNode();
        ModuleSetPlan.Plan plan = ModuleSetPlan.plan(env);
        List<StampedDocument> rows = rows();
        ModuleSnapshots w = ModuleSnapshots.process();
        if (plan == null || start && rows.isEmpty()) {
            ModuleHomes.Snapshot s = w.current().orElse(null);
            return record(why, new Reconciled(s == null ? 0 : s.version(), false, List.of(), n.apply(s)));
        }
        for (int attempt = 0; ; attempt++) {
            ModuleHomes.Snapshot s = w.current().orElseThrow(() -> new DrishtiException(ErrorCode.MODULE_PART_UNAVAILABLE,
                    "this server holds no module snapshot: it did not boot modules"));
            ModuleSetPlan.Next next = ModuleSetPlan.build(plan, rows, false);
            if (same(s, next)) {
                return record(why, new Reconciled(s.version(), false, List.of(), n.apply(s)));
            }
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
            List<String> late = await(swapped.notified());
            return record(why, new Reconciled(swapped.after().version(), true, late, n.apply(swapped.after())));
        }
    }

    private static boolean same(ModuleHomes.Snapshot s, ModuleSetPlan.Next next) {
        String held = ModuleSnapshots.set(s).map(ModuleSet::fingerprint).orElse(null);
        String built = next.set() == null ? null : next.set().fingerprint();
        return s.homes().equals(next.homes()) && Objects.equals(held, built);
    }

    private List<String> await(CompletableFuture<List<String>> told) {
        long bound = env.getProperty(NOTIFY_SETTING, Long.class, 30L);
        try {
            return told.get(bound, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            return List.of("(the readers did not all follow within " + bound + " s; they follow when they finish)");
        } catch (ExecutionException e) {
            return List.of("(the readers stopped: " + e.getCause() + ")");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of("(interrupted while the readers followed)");
        }
    }

    private Reconciled record(String why, Reconciled r) {
        last = new Last(why, r.version(), r.late(), r.applied().refused(), r.applied().leaked(), Instant.now().toString());
        if (!r.late().isEmpty()) {
            LOG.warn("module set: {}: these readers failed or were late: {}", why, r.late());
        }
        return r;
    }

    // ---- add ---------------------------------------------------------------------------------------------------------------------

    @Override
    public Outcome add(Add r, String actor) {
        String id = r.module() == null ? null : r.module().strip().toLowerCase(Locale.ROOT);
        locked("add " + id);
        Path placed = null;
        try {
            ModuleSetStore st = requireStore();
            ModuleSetPlan.Plan plan = requirePlan();
            if (r.file() != null && !r.file().isBlank()) {
                placed = place(plan, Path.of(r.file().strip()));            // A2: a file outside the folders is copied into the added folder
            }
            ModuleSet now = ModuleHomes.snapshot().flatMap(ModuleSnapshots::set).orElse(null);
            if (now != null && now.state(id) == ModuleSet.Status.INSTALLED) {
                throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " is already installed; remove it first to add another build");
            }
            // the package: available to the set, or (no distribution named: every offered package is installed) the one the folders now offer
            ModuleSetPlan.Next preview = ModuleSetPlan.build(plan, rows(), false);
            ModuleSet.Offered pkg = preview.set() == null ? null : preview.set().available().stream().filter(o -> o.id().equals(id)).findFirst()
                    .or(() -> preview.set().packageOf(id)).orElse(null);
            if (pkg == null) {
                throw new DrishtiException(ErrorCode.MODULE_OFF, "no module folder of this server offers a package of '" + id + "'"
                        + (preview.boot() != null && preview.boot().refused().containsKey(id) ? ": " + preview.boot().refused().get(id) : ""));
            }
            st.put(new ModuleSetDocument(id, pkg.version(), pkg.contentHash(), "", ModuleSetDocument.State.ACTIVE, r.entitle(), r.reason(), actor),
                    r.reason(), actor);
            Reconciled done = reconcileLocked("add " + id, false);
            String refused = done.applied().refused().get(id);
            if (refused == null) {
                refused = retired(id);
            }
            if (refused != null) {                                       // taken back: nothing of it stays
                st.remove(id, "the add was refused: " + refused, actor);
                reconcileLocked("take back the add of " + id, false);
                throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not added: " + refused);
            }
            entitle(id, r.entitle(), r.reason(), actor);
            tell(id);
            String state = node.get().runtime().loaded(id).isPresent() ? "loaded" : node.get().serving(id).orElse(false) ? "placed elsewhere" : "off here";
            return new Outcome("add", id, pkg.version(), "active", id + " " + pkg.version() + " is installed (" + state + " on " + node.get().nodeId()
                    + ", snapshot v" + done.version() + ")" + late(done));
        } catch (RuntimeException e) {
            deleteQuietly(placed);                                       // not added: a file this add copied goes with it
            throw e;
        } finally {
            lock.unlock();
        }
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

    /** A retired setting name a site still sets for the module (the start refuses those; an add is refused the same): the words, or null. */
    private String retired(String id) {
        Optional<Path> dir = ModuleHomes.current().flatMap(h -> h.dir(id));
        if (dir.isEmpty()) {
            return null;
        }
        List<String> lines = com.ash.drishti.packs.module.ModuleSettingsEnvironmentPostProcessor.retired(env, dir.get());
        return lines.isEmpty() ? null : String.join("; ", lines);
    }

    /**
     * Who may use the module at once (owner decision 1: administrators only unless the add says otherwise), as rows of the switch ledger,
     * only when the module has no role row yet: {@code admins} is {@code role:*} off, {@code everyone} {@code role:*} on, roles one row each.
     */
    private void entitle(String id, String entitle, String reason, String actor) {
        SwitchLedger l = ledger.get();
        if (l == null) {
            return;
        }
        boolean rows = l.entries().stream().anyMatch(e -> SwitchLedger.MODULE.equals(e.scope()) && id.equals(e.name()) && e.grantee() != null
                && e.grantee().startsWith(ModuleGrants.ROLE));
        if (rows) {
            return;
        }
        String who = entitle == null || entitle.isBlank() ? "admins" : entitle.strip();
        List<SwitchLedger.Change> changes = new ArrayList<>();
        switch (who) {
            case "admins" -> changes.add(new SwitchLedger.Change(SwitchLedger.MODULE, id, ModuleGrants.grantee("*"), false));
            case "everyone" -> changes.add(new SwitchLedger.Change(SwitchLedger.MODULE, id, ModuleGrants.grantee("*"), true));
            default -> {
                for (String role : who.split(",")) {
                    if (!role.isBlank()) {
                        changes.add(new SwitchLedger.Change(SwitchLedger.MODULE, id, ModuleGrants.grantee(role.strip()), true));
                    }
                }
            }
        }
        l.set(changes, reason == null || reason.isBlank() ? "module add" : reason, actor);
    }

    // ---- remove ------------------------------------------------------------------------------------------------------------------

    @Override
    public Outcome remove(Remove r, String actor) {
        String id = r.module() == null ? "" : r.module().strip().toLowerCase(Locale.ROOT);
        locked("remove " + id);
        try {
            ModuleSetStore st = requireStore();
            ModuleSetPlan.Plan plan = requirePlan();
            ModuleHomes.Snapshot s = ModuleHomes.snapshot().orElse(null);
            ModuleSet set = s == null ? null : ModuleSnapshots.set(s).orElse(null);
            ModuleBoot.Result boot = s == null ? null : ModuleSnapshots.boot(s).orElse(null);
            if (set == null || set.state(id) != ModuleSet.Status.INSTALLED || boot == null || boot.module(id).isEmpty()) {
                throw new DrishtiException(ErrorCode.MODULE_OFF, "no module '" + id + "' is installed here");
            }
            refuseRemoval(id, plan, boot);
            ModuleBoot.Module m = boot.module(id).orElseThrow();
            Duration grace = Duration.ofSeconds(env.getProperty(GRACE_SETTING, Long.class, 30L));
            traffic.close(id);                                           // R3: new requests answer 404 DRS-1025, being removed
            try {
                if (!traffic.drain(id, grace)) {                         // R4: the requests already inside finish within the grace
                    int inside = traffic.inside(id);
                    throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not removed: " + inside + (inside == 1 ? " request is" : " requests are")
                            + " still running in it after " + grace.toSeconds() + " s; nothing was removed: try again when they have finished");
                }
                st.remove(id, r.reason(), actor);
                Reconciled done = reconcileLocked("remove " + id, false);   // R5: swapped out, then unloaded hot
                if (node.get().runtime().loaded(id).isPresent()) {
                    throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " left the module set but stays loaded here: "
                            + done.applied().refused().getOrDefault(id, "see Health"));
                }
                if (m.file() != null && plan.added() != null && m.file().toAbsolutePath().normalize().getParent()
                        .equals(plan.added().toAbsolutePath().normalize())) {
                    deleteQuietly(m.file());                             // R6: a package in the added folder goes; one in an operator's folder stays (available)
                }
                tell(id);
                String leak = done.applied().leaked().get(id);
                return new Outcome("remove", id, m.version(), "removed", id + " " + m.version() + " is removed (snapshot v" + done.version() + ")"
                        + (leak == null ? "" : "; its classes stay in memory until " + node.get().nodeId() + " restarts: " + leak) + late(done));
            } finally {
                traffic.open(id);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not removed: interrupted while its requests finished");
        } finally {
            lock.unlock();
        }
    }

    /** R1: what keeps the module in, in words: the distribution fixes it, an installed module requires it, one of its engines runs a job. */
    private void refuseRemoval(String id, ModuleSetPlan.Plan plan, ModuleBoot.Result boot) {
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
        com.ash.drishti.enginehost.EngineHost host = engines.get();
        Optional<Path> dir = ModuleHomes.current().flatMap(h -> h.dir(id));
        if (host != null && dir.isPresent()) {
            for (String e : EngineFileSources.engines(dir.get())) {
                List<Map<String, String>> busy = host.engine(e).map(com.ash.drishti.enginehost.HostedEngine::preparingNow).orElse(List.of());
                if (!busy.isEmpty()) {
                    throw new DrishtiException(ErrorCode.LIFECYCLE_REFUSED, id + " was not removed: its engine " + e + " is running a job (preparing "
                            + busy.get(0).get("snapshot") + " since " + busy.get(0).get("since") + "); wait for it to finish, or stop the engine in Admin -> Engines");
                }
            }
        }
    }

    // ---- helpers -----------------------------------------------------------------------------------------------------------------

    private void locked(String what) {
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

    private void tell(String id) {
        ModuleEvents ev = events.get();
        if (ev != null) {
            ev.publish(new ModuleEvents.Changed(null, List.of(id)));    // every open console draws its module lists again
        }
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

    /** Health's row of the module set service: the last change, its late readers, refusals and leaks. */
    public Map<String, Object> figures() {
        Map<String, Object> m = new LinkedHashMap<>();
        Last l = last;
        m.put("available", available());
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
