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
import com.ash.drishti.module.runtime.ModuleBoot;
import com.ash.drishti.module.runtime.ModuleSet;
import com.ash.drishti.module.runtime.ModuleSetDocument;
import com.ash.drishti.module.runtime.ModuleSetStore;
import com.ash.drishti.module.runtime.ModuleSnapshots;
import com.ash.drishti.net.digest.Digest;
import com.ash.drishti.net.member.MemberState;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The cluster side of the module set (i9f MM07, KERNEL_AND_MODULES.md section 4.11.10): how a node follows the set documents the override store
 * replicates, how far it is, and what the node an administrator asked waits for. It never loads, unloads or writes a store: {@link ModuleSets}
 * stays the one caller of the swap and the one writer of documents, and a follower's pass is {@link ModuleSets#follow} (the one path,
 * {@code reconcile}).
 *
 * <ul>
 * <li><b>Learn.</b> {@link #changed()} (the override store's listener, for rows of scope {@code module}) sets a flag and hands one task to the
 * executor {@value #THREAD} (0 to 1 daemon thread, gone when idle): the gossip thread and a request thread never wait on a reconcile.</li>
 * <li><b>Converge.</b> The task runs passes while the flag is set; each builds from the rows held now (a queue of one: rows that arrive during
 * a pass are taken by the next, intermediate ones skipped) and records the rows' hash it read as {@code applied}.</li>
 * <li><b>Never give up, never spin.</b> A refused or failed pass is run again after 1, 2, 4 ... 30 s while {@code applied} differs from the
 * rows held; while this node waits for a package file, the module folders' listing is looked at every
 * {@code drishti.modules.stage-poll-seconds} and a pass runs only when it moved. Nothing is scheduled when the node is level.</li>
 * <li><b>Report.</b> {@code services["module-set"]} of the digest: {@code v=1;rows=..;applied=..;behind=..;late=..} (the capability "follows
 * the module set"); {@link #standing} reads the peers' texts and module rows into what the administrator is told.</li>
 * <li><b>Tell.</b> When a pass ends on another set than the last one told, this node's consoles get the {@code modules} event: the node asked
 * hears its own change by this path too (no event is sent from {@code add} or {@code remove}).</li>
 * </ul>
 */
public final class ModuleRollout implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ModuleRollout.class);

    /** The digest service's name. */
    public static final String SERVICE = "module-set";
    /** The version of the digest text this build writes: a member that publishes it follows the module set. */
    public static final int VERSION = 1;
    /** How long the node asked waits for the others at an add or a remove. */
    public static final String STAGE_SETTING = "drishti.modules.stage-seconds";
    /** How often a node waiting for a package file looks at its module folders. */
    public static final String POLL_SETTING = "drishti.modules.stage-poll-seconds";
    /** The executor's thread. */
    public static final String THREAD = "module-set-follow";
    static final Duration MAX_RETRY = Duration.ofSeconds(30);

    /** An add or a remove. */
    public enum Kind { ADD, REMOVE }

    /**
     * One other member, as this node knows it.
     *
     * @param node     its id
     * @param state    its membership state
     * @param version  its build
     * @param silentMs how long since it was last heard
     * @param digest   its last digest, or null when none was pulled
     */
    public record Peer(String node, MemberState state, String version, long silentMs, Digest digest) {
    }

    /**
     * Where one node stands on one change.
     *
     * @param node   the node
     * @param word   {@code agrees}, {@code waiting}, {@code waiting for the file}, {@code catching up}, {@code refused}, {@code down} or
     *               {@code not following}
     * @param waited whether the change waits for it
     * @param words  the sentence the administrator reads
     */
    public record NodeStanding(String node, String word, boolean waited, String words) {
        public boolean agrees() {
            return "agrees".equals(word);
        }
    }

    /**
     * Where a change stands on every member.
     *
     * @param kind    add or remove
     * @param module  the module
     * @param nodes   one row per other member
     * @param blocked a member that does not follow the set holds an add (Go refused)
     * @param refused a member refused the staged package
     */
    public record Standing(Kind kind, String module, List<NodeStanding> nodes, boolean blocked, boolean refused) {
        public Standing {
            nodes = List.copyOf(nodes);
        }

        /** Every member the change waits for agrees, and none holds it. */
        public boolean go() {
            return !blocked && !refused && nodes.stream().filter(NodeStanding::waited).allMatch(NodeStanding::agrees);
        }

        /** The members waited for that do not agree yet. */
        public List<NodeStanding> missing() {
            return nodes.stream().filter(n -> n.waited() && !n.agrees()).toList();
        }
    }

    /**
     * The text of {@code services["module-set"]}.
     *
     * @param version the text's version
     * @param rows    the hash of the module rows the node holds
     * @param applied the hash of the rows its last finished pass built from (empty: not yet, the start's reconcile has not ended)
     * @param behind  why it is not level (empty: nothing said)
     * @param late    the readers that did not follow its last change
     */
    public record SetState(int version, String rows, String applied, String behind, List<String> late) {
        public SetState {
            rows = rows == null ? "" : rows;
            applied = applied == null ? "" : applied;
            behind = behind == null ? "" : behind;
            late = late == null ? List.of() : List.copyOf(late);
        }

        /** Its pass built from the rows it holds. */
        public boolean level() {
            return !applied.isEmpty() && applied.equals(rows);
        }

        public String text() {
            return "v=" + version + ";rows=" + rows + ";applied=" + applied + ";behind=" + clean(behind) + ";late="
                    + String.join(",", late.stream().map(ModuleRollout::clean).toList());
        }

        /** The text read back; null when it is missing or of no version this build reads (the member does not follow the set). */
        public static SetState parse(String text) {
            if (text == null || text.isBlank()) {
                return null;
            }
            Map<String, String> f = new LinkedHashMap<>();
            for (String part : text.split(";")) {
                int eq = part.indexOf('=');
                if (eq > 0) {
                    f.put(part.substring(0, eq), part.substring(eq + 1));
                }
            }
            int v;
            try {
                v = Integer.parseInt(f.getOrDefault("v", ""));
            } catch (NumberFormatException e) {
                return null;
            }
            if (v < VERSION) {
                return null;
            }
            String late = f.getOrDefault("late", "");
            return new SetState(v, f.get("rows"), f.get("applied"), f.get("behind"), late.isEmpty() ? List.of() : List.of(late.split(",")));
        }
    }

    static String clean(String s) {
        return s == null ? "" : s.replace(';', ',').replace('=', ':').replace('\n', ' ');
    }

    // ---- the pure decision -----------------------------------------------------------------------------------------------------------

    /**
     * Where a change stands (one function for the add's and the remove's answer, {@code module status} and Admin -> Modules): each other member
     * that is alive or suspect and follows the set is waited for; a member declared dead or gone is not (it follows when it returns). A member
     * agrees on an add when it is level on the same rows as this node and reports the document's package {@code staged}, {@code loaded},
     * {@code not-placed} or {@code off}; on a remove when it is level on the same rows and has no loaded entry of the module. A member without
     * the capability holds an add (it would load whatever its own folders offer) and is not waited for by a remove.
     *
     * @param kind  add or remove
     * @param doc   the document of the change (its id and content hash)
     * @param rows  the hash of the module rows this node holds
     * @param peers every other member
     */
    public static Standing standing(Kind kind, ModuleSetDocument doc, String rows, List<Peer> peers) {
        String id = doc.id();
        List<NodeStanding> out = new ArrayList<>();
        boolean blocked = false;
        boolean refused = false;
        for (Peer p : peers) {
            if (p.state() == MemberState.DEAD || p.state() == MemberState.LEFT) {
                out.add(new NodeStanding(p.node(), "down", false, kind == Kind.ADD ? p.node() + " is down: it loads " + id + " when it comes back"
                        : p.node() + " is down and will unload " + id + " when it returns"));
                continue;
            }
            SetState s = p.digest() == null ? null : SetState.parse(p.digest().services().get(SERVICE));
            String silent = p.state() == MemberState.SUSPECT ? ": not heard for " + Math.max(1, p.silentMs() / 1000) + " s" : "";
            if (s == null) {
                String version = p.version() == null || p.version().isBlank() ? "an older build" : p.version();
                if (p.digest() == null) {
                    out.add(new NodeStanding(p.node(), "waiting", true, "waiting for " + p.node() + silent + ": it has not reported its modules yet"));
                } else if (kind == Kind.ADD) {
                    blocked = true;
                    out.add(new NodeStanding(p.node(), "not following", true, p.node() + " runs " + version + ", which does not follow the module set:"
                            + " upgrade it, or stop it (it loads whatever its own folders offer)"));
                } else {
                    out.add(new NodeStanding(p.node(), "not following", false, p.node() + " runs " + version + ", which does not follow the module set:"
                            + " it keeps " + id + " loaded until it is upgraded"));
                }
                continue;
            }
            if (!s.level() || !s.rows().equals(rows)) {
                out.add(new NodeStanding(p.node(), "catching up", true, "waiting for " + p.node() + silent + ": it is catching up with the module set"
                        + (s.behind().isEmpty() ? "" : " (" + s.behind() + ")")));
                continue;
            }
            Digest.ModuleEntry e = p.digest().modules().stream().filter(x -> id.equals(x.id())).findFirst().orElse(null);
            if (kind == Kind.REMOVE) {
                out.add(e == null || !"loaded".equals(e.state()) ? new NodeStanding(p.node(), "agrees", true, "unloaded on " + p.node())
                        : new NodeStanding(p.node(), "waiting", true, p.node() + ": " + id + " takes no new requests; it is unloading"));
                continue;
            }
            String state = e == null ? null : e.state();
            boolean hash = e != null && doc.contentHash().equals(e.contentHash());
            if (hash && Set.of("staged", "loaded", "not-placed", "off").contains(state)) {
                out.add(new NodeStanding(p.node(), "agrees", true, p.node() + ": " + ("staged".equals(state) ? "staged" : state)));
            } else if (e != null && ("refused".equals(state) || "stale".equals(state))) {
                refused = true;
                out.add(new NodeStanding(p.node(), "refused", true, p.node() + " refused it: " + problem(e, state)));
            } else if (e != null && FILE.equals(state)) {
                out.add(new NodeStanding(p.node(), FILE, true, p.node() + " is waiting for the file (content hash " + shortHash(doc.contentHash())
                        + "): copy the package into one of its module folders, then run module add " + id + " again" + other(e)));
            } else {
                out.add(new NodeStanding(p.node(), "waiting", true, "waiting for " + p.node() + silent + ": it has not staged " + id + " yet"));
            }
        }
        return new Standing(kind, id, out, blocked, refused);
    }

    /** The state word of a staged or active document whose package no folder of the node offers. */
    public static final String FILE = "waiting for the file";

    private static String problem(Digest.ModuleEntry e, String state) {
        return e.problems().stream().map(Digest.Problem::text).filter(t -> t != null && !t.isBlank()).findFirst().orElse(state);
    }

    private static String other(Digest.ModuleEntry e) {
        return e.problems().stream().map(Digest.Problem::text).filter(t -> t != null && t.contains(" offers ")).map(t -> "; " + t).findFirst().orElse("");
    }

    static String shortHash(String h) {
        return h == null || h.length() < 8 ? String.valueOf(h) : h.substring(0, 8);
    }

    /** The sentence of a change that did not go, from its standing: who holds it and why, each node once. */
    public static String words(Standing s, String version) {
        String id = s.module();
        List<String> held = s.nodes().stream().filter(n -> n.waited() && !n.agrees() || "not following".equals(n.word())).map(NodeStanding::words).toList();
        if (s.kind() == Kind.ADD) {
            if (s.refused()) {
                return id + " was not added: " + String.join("; ", s.nodes().stream().filter(n -> "refused".equals(n.word())).map(NodeStanding::words).toList())
                        + ". Nothing was loaded on any node";
            }
            if (s.blocked()) {
                return id + " was not added: " + String.join("; ", s.nodes().stream().filter(n -> "not following".equals(n.word())).map(NodeStanding::words).toList())
                        + ". Nothing was loaded on any node";
            }
            return id + (version == null || version.isBlank() ? "" : " " + version) + " is staged, not loaded anywhere. " + String.join("; ", held);
        }
        return id + " is leaving: " + String.join("; ", s.nodes().stream().map(NodeStanding::words).toList());
    }

    // ---- this node's state ----------------------------------------------------------------------------------------------------------

    /**
     * The staged and file-waiting rows of a snapshot (the digest's entries of ids a document names whose package is not loaded here): a staged
     * id with its package found ({@code staged}, the hash found), not found ({@link #FILE}, the document's hash, and what this node offers of the
     * id instead), or refused by the boot ({@code refused}, the boot's words); an active document naming a package no folder offers
     * ({@link #FILE}).
     */
    public static Map<String, Digest.ModuleEntry> documentRows(ModuleHomes.Snapshot snapshot) {
        Map<String, Digest.ModuleEntry> out = new TreeMap<>();
        ModuleSet set = snapshot == null ? null : ModuleSnapshots.set(snapshot).orElse(null);
        ModuleBoot.Result boot = snapshot == null ? null : ModuleSnapshots.boot(snapshot).orElse(null);
        if (set == null || boot == null) {
            return out;
        }
        List<ModuleSet.Offered> offered = ModuleSnapshots.offered(boot);
        for (String id : ids(set, offered, boot)) {
            ModuleSetDocument d = set.document(id).orElse(null);
            if (d == null || !d.namesPackage()) {
                continue;
            }
            boolean staged = set.state(id) == ModuleSet.Status.STAGED;
            boolean active = d.state() == ModuleSetDocument.State.ACTIVE && set.state(id) == ModuleSet.Status.INSTALLED && set.packageOf(id).isEmpty();
            if (!staged && !active) {
                continue;
            }
            ModuleSet.Offered found = offered.stream().filter(o -> o.id().equals(id) && o.contentHash().equals(d.contentHash())).findFirst().orElse(null);
            if (found != null && staged) {
                out.put(id, new Digest.ModuleEntry(id, found.version(), found.contentHash(), null, "staged", List.of(), List.of()));
            } else if (found == null && boot.refused().containsKey(id)) {
                out.put(id, new Digest.ModuleEntry(id, d.version(), d.contentHash(), null, "refused", List.of(),
                        List.of(new Digest.Problem("refused", "problem", boot.refused().get(id)))));
            } else if (found == null) {
                List<Digest.Problem> problems = new ArrayList<>();
                problems.add(new Digest.Problem("file", "problem", id + " " + d.version() + " is waiting for its file: no module folder here offers"
                        + " the package with content hash " + shortHash(d.contentHash())));
                offered.stream().filter(o -> o.id().equals(id)).findFirst().ifPresent(o -> problems.add(new Digest.Problem("file", "warning",
                        "this node offers " + id + " " + o.version() + " (" + shortHash(o.contentHash()) + "); the module set names " + d.version()
                                + " (" + shortHash(d.contentHash()) + ")")));
                out.put(id, new Digest.ModuleEntry(id, d.version(), d.contentHash(), null, FILE, List.of(), problems));
            }
        }
        return out;
    }

    private static Set<String> ids(ModuleSet set, List<ModuleSet.Offered> offered, ModuleBoot.Result boot) {
        Set<String> ids = new java.util.TreeSet<>(set.installed());
        offered.forEach(o -> ids.add(o.id()));
        ids.addAll(boot.refused().keySet());
        set.problems().forEach(p -> {
            if (p.startsWith("`") && p.indexOf('`', 1) > 1) {
                ids.add(p.substring(1, p.indexOf('`', 1)));
            }
        });
        return ids;
    }

    // ---- the follower -----------------------------------------------------------------------------------------------------------------

    /** The one path a pass runs ({@link ModuleSets#follow}), and what the digest says of it. */
    public interface Pass {
        /** One follower pass over the rows held now; throws when it is refused or fails (it is run again). */
        void pass(String why);

        /** Why the start could not apply the documents, or null. */
        default String startFailure() {
            return null;
        }

        /** The readers that did not follow the last change. */
        default List<String> lateReaders() {
            return List.of();
        }
    }

    /** What the follower reads and calls; each may be absent (a single server, a test). */
    public record Wiring(Supplier<? extends Pass> sets, Supplier<ModuleSetStore> store, Supplier<com.ash.drishti.server.net.NetService> net,
            Supplier<com.ash.drishti.server.net.DigestService> digests, Supplier<ModuleEvents> events,
            Supplier<com.ash.drishti.identity.AuditLog> audit, Supplier<List<Path>> folders) {
    }

    private final Wiring w;
    private final org.springframework.core.env.Environment env;
    private final ScheduledThreadPoolExecutor exec;
    private final AtomicBoolean dirty = new AtomicBoolean();
    private final AtomicBoolean queued = new AtomicBoolean();
    private final Object timers = new Object();
    private volatile boolean started;
    private volatile String applied = "";
    private volatile String behind = "";
    private volatile String told;
    private volatile Map<String, com.ash.drishti.kernel.api.ledger.StampedDocument> seen = Map.of();
    private int failures;
    private ScheduledFuture<?> retry;
    private ScheduledFuture<?> look;
    private String listing;
    private final java.util.concurrent.atomic.AtomicLong passes = new java.util.concurrent.atomic.AtomicLong();

    public ModuleRollout(org.springframework.core.env.Environment env, Wiring wiring) {
        this(env, wiring, Duration.ofSeconds(60));
    }

    ModuleRollout(org.springframework.core.env.Environment env, Wiring wiring, Duration idle) {
        this.env = env;
        this.w = wiring;
        this.exec = new ScheduledThreadPoolExecutor(1, r -> {
            Thread t = new Thread(r, THREAD);
            t.setDaemon(true);
            return t;
        });
        exec.setKeepAliveTime(Math.max(1, idle.toMillis()), TimeUnit.MILLISECONDS);
        exec.allowCoreThreadTimeOut(true);
        exec.setRemoveOnCancelPolicy(true);
    }

    /** The start's reconcile ended (this node's set is the rows it read then): passes run from now on; {@code applied} is set. */
    public void started(String rowsAtStart, boolean ok) {
        applied = ok ? rowsAtStart : "";
        behind = ok ? "" : "the start could not apply the module set documents";
        seen = newest();
        told = fingerprint();
        started = true;
        if (!ok || !rowsHash().equals(applied)) {
            changed();
        }
        announce();
    }

    /** The module rows moved (here or learned from a peer): one pass is queued, never run on the caller's thread. */
    public void changed() {
        dirty.set(true);
        if (queued.compareAndSet(false, true)) {
            exec.execute(this::run);
        }
    }

    private void run() {
        try {
            while (dirty.getAndSet(false)) {
                pass();
            }
        } finally {
            queued.set(false);
            if (dirty.get() && queued.compareAndSet(false, true)) {
                exec.execute(this::run);
            }
        }
    }

    /** One pass: the rows of now, the one path, the record, the tell, the digest. */
    void pass() {
        Pass sets = w.sets().get();
        if (!started || sets == null) {
            return;
        }
        passes.incrementAndGet();
        String rows = rowsHash();
        try {
            sets.pass("the module set changed");
            applied = rows;
            behind = "";
            synchronized (timers) {
                failures = 0;
                cancel(retry);
                retry = null;
            }
        } catch (RuntimeException | LinkageError e) {
            behind = e.getMessage() == null ? e.toString() : e.getMessage();
            LOG.warn("module set: this node did not follow the change yet: {}", behind);
            scheduleRetry();
        }
        superseded();
        tell();
        lookWhileWaiting();
        announce();
    }

    private void scheduleRetry() {
        synchronized (timers) {
            long s = Math.min(MAX_RETRY.toSeconds(), 1L << Math.min(5, failures));
            failures++;
            cancel(retry);
            retry = exec.schedule(() -> {
                if (!rowsHash().equals(applied) || !behind.isEmpty()) {
                    changed();
                }
            }, s, TimeUnit.SECONDS);
        }
    }

    /** While a document names a package no folder offers, the folders' listing is looked at (names, sizes, times; no hashing). */
    private void lookWhileWaiting() {
        boolean waiting = documentRows(ModuleHomes.snapshot().orElse(null)).values().stream().anyMatch(e -> FILE.equals(e.state()));
        synchronized (timers) {
            if (!waiting) {
                cancel(look);
                look = null;
                listing = null;
                return;
            }
            if (listing == null) {
                listing = listing();
            }
            if (look == null || look.isDone()) {
                long every = Math.max(1, env.getProperty(POLL_SETTING, Long.class, 5L));
                look = exec.scheduleWithFixedDelay(() -> {
                    String now = listing();
                    boolean moved;
                    synchronized (timers) {
                        moved = !now.equals(listing);
                        listing = now;
                    }
                    if (moved) {
                        changed();
                    }
                }, every, every, TimeUnit.SECONDS);
            }
        }
    }

    /** Whether the folders are being looked at for a file (a test). */
    boolean looking() {
        synchronized (timers) {
            return look != null && !look.isDone();
        }
    }

    /** Whether a retry is pending (a test). */
    boolean retrying() {
        synchronized (timers) {
            return retry != null && !retry.isDone();
        }
    }

    /** The passes run so far (a test). */
    long passes() {
        return passes.get();
    }

    /** Whether a pass is queued or running (a test). */
    boolean busy() {
        return queued.get();
    }

    private String listing() {
        List<Path> folders = w.folders() == null ? List.of() : w.folders().get();
        StringBuilder sb = new StringBuilder();
        for (Path f : folders == null ? List.<Path>of() : folders) {
            if (f == null || !Files.isDirectory(f)) {
                continue;
            }
            try (Stream<Path> s = Files.list(f)) {
                s.sorted().forEach(p -> {
                    try {
                        sb.append(p.getFileName()).append(' ').append(Files.size(p)).append(' ').append(Files.getLastModifiedTime(p).toMillis()).append('\n');
                    } catch (IOException e) {
                        sb.append(p.getFileName()).append(" ?\n");
                    }
                });
            } catch (IOException e) {
                sb.append(f).append(" unreadable\n");
            }
        }
        return sb.toString();
    }

    private static void cancel(ScheduledFuture<?> f) {
        if (f != null) {
            f.cancel(false);
        }
    }

    /** The consoles of this node are told when the set the snapshot holds is not the one last told: here, every node hears every change. */
    private void tell() {
        String now = fingerprint();
        String before = told;
        if (now == null || now.equals(before)) {
            return;
        }
        told = now;
        ModuleEvents ev = w.events() == null ? null : w.events().get();
        if (ev != null) {
            ev.publish(new ModuleEvents.Changed(null, List.of()));
        }
    }

    private static String fingerprint() {
        return ModuleHomes.snapshot().flatMap(ModuleSnapshots::set).map(ModuleSet::fingerprint).orElse(null);
    }

    /**
     * A row this node wrote replaced by a newer row of another node (two administrators at once, or both sides of a partition): one audit line
     * {@code module-superseded} on this node, whose change, by whom, from which node.
     */
    private void superseded() {
        Map<String, com.ash.drishti.kernel.api.ledger.StampedDocument> now = newest();
        Map<String, com.ash.drishti.kernel.api.ledger.StampedDocument> before = seen;
        seen = now;
        String self = selfId();
        com.ash.drishti.identity.AuditLog audit = w.audit() == null ? null : w.audit().get();
        if (self == null || audit == null) {
            return;
        }
        now.forEach((id, row) -> {
            com.ash.drishti.kernel.api.ledger.StampedDocument mine = before.get(id);
            if (mine != null && self.equals(mine.node()) && !self.equals(row.node()) && row.newerThan(mine)) {
                String text = "your " + what(mine) + " of " + id + " (" + time(mine.stamp()) + ", " + mine.node() + ") was replaced by the " + what(row)
                        + " by " + actor(row) + " on " + row.node() + " (" + time(row.stamp()) + ")";
                audit.record(actor(mine), "module-superseded", "module/" + id, text);
                LOG.info("module set: {}", text);
            }
        });
    }

    private static String what(com.ash.drishti.kernel.api.ledger.StampedDocument r) {
        if (r.removed()) {
            return ModuleSetStore.unset(r) ? "take-back" : "removal";
        }
        try {
            ModuleSetDocument d = ModuleSetDocument.read(r.document());
            return switch (d.state()) {
                case STAGED, ACTIVE -> "add";
                case LEAVING -> "removal";
            };
        } catch (IllegalArgumentException e) {
            return "change";
        }
    }

    private static String actor(com.ash.drishti.kernel.api.ledger.StampedDocument r) {
        if (r instanceof com.ash.drishti.identity.OverrideStore.Doc d && !d.actor().isBlank()) {
            return d.actor();
        }
        try {
            String a = r.removed() ? "" : ModuleSetDocument.read(r.document()).actor();
            return a.isBlank() ? "an administrator" : a;
        } catch (IllegalArgumentException e) {
            return "an administrator";
        }
    }

    private static String time(long stamp) {
        return java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss").withZone(java.time.ZoneId.systemDefault())
                .format(com.ash.drishti.identity.SwitchLedger.timeOf(stamp));
    }

    private Map<String, com.ash.drishti.kernel.api.ledger.StampedDocument> newest() {
        ModuleSetStore st = w.store() == null ? null : w.store().get();
        Map<String, com.ash.drishti.kernel.api.ledger.StampedDocument> out = new TreeMap<>();
        if (st != null) {
            for (com.ash.drishti.kernel.api.ledger.StampedDocument d : st.rows()) {
                com.ash.drishti.kernel.api.ledger.StampedDocument h = out.get(d.name());
                if (h == null || d.newerThan(h)) {
                    out.put(d.name(), d);
                }
            }
        }
        return out;
    }

    // ---- what the digest says -------------------------------------------------------------------------------------------------------

    /** The hash of the module rows held now. */
    public String rowsHash() {
        ModuleSetStore st = w.store() == null ? null : w.store().get();
        return st == null ? "" : st.rowsHash();
    }

    /** This node's text of {@code services["module-set"]}. */
    public SetState state() {
        Pass sets = w.sets() == null ? null : w.sets().get();
        String b = behind;
        if (b.isEmpty() && sets != null && sets.startFailure() != null) {
            b = sets.startFailure();
        }
        return new SetState(VERSION, rowsHash(), started ? applied : "", b, sets == null ? List.of() : sets.lateReaders());
    }

    /** Publishes the digest now (a pass ended: peers should know soon). */
    public void announce() {
        com.ash.drishti.server.net.DigestService d = w.digests() == null ? null : w.digests().get();
        if (d != null) {
            d.announce();
        }
    }

    /** Health's lines of the follower. */
    public Map<String, Object> figures() {
        SetState s = state();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("level", s.level());
        m.put("rows", s.rows());
        m.put("applied", s.applied());
        m.put("behind", s.behind());
        m.put("late", s.late());
        m.put("passes", passes.get());
        return m;
    }

    // ---- the members ----------------------------------------------------------------------------------------------------------------

    private String selfId() {
        com.ash.drishti.server.net.NetService n = w.net() == null ? null : w.net().get();
        return n == null || !n.running() ? null : n.nodeId();
    }

    /** Every other member with its last digest; empty on a single server. */
    public List<Peer> peers() {
        com.ash.drishti.server.net.NetService n = w.net() == null ? null : w.net().get();
        com.ash.drishti.server.net.DigestService d = w.digests() == null ? null : w.digests().get();
        if (n == null || !n.running() || n.node().isEmpty()) {
            return List.of();
        }
        Map<String, Digest> digests = d == null ? Map.of() : d.peers();
        long now = System.currentTimeMillis();
        List<Peer> out = new ArrayList<>();
        for (var k : n.node().get().table().others()) {
            var m = k.member();
            long heard = Math.max(k.beatAt(), k.heardAt());
            out.add(new Peer(m.nodeId(), m.state(), m.version(), heard <= 0 ? 0 : Math.max(0, now - heard), digests.get(m.nodeId())));
        }
        out.sort(java.util.Comparator.comparing(Peer::node));
        return out;
    }

    /** True when no other member is up: the node asked is alone (the cluster off, or every other member dead or gone). */
    public boolean alone() {
        return peers().stream().allMatch(p -> p.state() == MemberState.DEAD || p.state() == MemberState.LEFT);
    }

    /**
     * Waits, holding no lock, until the change can go on every member it waits for, a member refuses it or holds it, or the bound
     * ({@code drishti.modules.stage-seconds}) ends; answers the last standing. With no other member it answers at once.
     */
    public Standing await(Kind kind, ModuleSetDocument doc) throws InterruptedException {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(Math.max(0, env.getProperty(STAGE_SETTING, Long.class, 120L)));
        while (true) {
            Standing s = standing(kind, doc, rowsHash(), peers());
            if (s.go() || s.refused() || s.blocked() || System.nanoTime() >= end) {
                return s;
            }
            Thread.sleep(250);
        }
    }

    /** The current standing of a change, not waited for (module status, Admin -> Modules). */
    public Standing now(Kind kind, ModuleSetDocument doc) {
        return standing(kind, doc, rowsHash(), peers());
    }

    /** Whether the executor has a live thread (a test: none when level). */
    boolean threadAlive() {
        return exec.getPoolSize() > 0;
    }

    @Override
    public void close() {
        exec.shutdownNow();
    }

    static Optional<String> nonBlank(String s) {
        return s == null || s.isBlank() ? Optional.empty() : Optional.of(s);
    }
}
