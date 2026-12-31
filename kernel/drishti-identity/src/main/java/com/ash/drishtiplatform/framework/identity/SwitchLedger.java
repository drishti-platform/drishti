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
package com.ash.drishtiplatform.framework.identity;

import com.ash.drishtiplatform.tools.codec.Hashes;
import com.ash.drishtiplatform.framework.identity.db.IdentityRepositories;
import com.ash.drishtiplatform.framework.identity.db.SwitchEntity;
import com.ash.drishtiplatform.framework.identity.db.SwitchLogEntity;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The administrators' switches (docs/guides/ADMIN_GUIDE.md): which commands and packs are on or off, kept in the Drishti database, which is
 * the system of record ({@code drishti_switch}, every change in {@code drishti_switch_log}). Drishti*net only spreads it: each node
 * gossips {@link #hash()}, and a node whose hash differs from a peer's pulls the peer's {@link #entries()} and {@link #merge}s them.
 *
 * <p>Each entry carries a hybrid-logical-clock {@code stamp} and the {@code node} that made it; the newer by (stamp, node) wins, so every
 * node reaches the same state whatever order it hears the changes in. A change, made here or learned, is written to this node's database
 * before the snapshot every check reads moves; then the listeners are told (caches, open consoles). Reads are lock-free; writes are
 * serialised by a {@link ReentrantLock} (they do I/O).
 *
 * <p>Ready for grants per role: the key is (scope, name, grantee), {@code *} being everyone, so a command × role grant is another row.
 */
public final class SwitchLedger {

    public static final String COMMAND = "command";
    public static final String PACK = "pack";
    /** A connector's {@code writes:} switched on by an administrator (ADMIN_GUIDE.md › The design and its reasons, section 12): off unless an entry says on. */
    public static final String WRITES = "connector-writes";
    /** A module on or off for the whole cluster (i9b lane C, decision S1). */
    public static final String MODULE = com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot.MODULE;
    /** An engine on or off: for one node (the grantee is its node key) or for every node (i9b lane C, decision S1). */
    public static final String ENGINE = com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot.ENGINE;
    /** A connector on or off for the whole cluster (i9b lane C, decision S1): its file is never rewritten. */
    public static final String CONNECTOR = com.ash.drishtiplatform.framework.common.resolution.SwitchSnapshot.CONNECTOR;
    /** A scheduled job paused for the whole cluster (Drishti Jobs): off while paused; the name is the job's id. */
    public static final String JOB = "job";
    private static final java.util.Set<String> SCOPES = java.util.Set.of(COMMAND, PACK, WRITES, MODULE, ENGINE, CONNECTOR, JOB);
    public static final String EVERYONE = "*";

    /**
     * One switch's newest state.
     *
     * @param scope {@link #COMMAND}, {@link #PACK}, {@link #WRITES}, {@link #MODULE}, {@link #ENGINE}, {@link #CONNECTOR} or {@link #JOB}
     * @param name the command's mnemonic ({@code FRTB}), the pack's, module's, engine's or connector's name
     * @param grantee {@link #EVERYONE}, a node key (an engine switched for one node), or a role once grants per role exist
     * @param on true when it is on
     * @param reason why it was changed (the audit log keeps it)
     * @param actor who changed it
     * @param stamp the hybrid-logical-clock stamp of the change
     * @param node the node it was made on
     * @param at when it was made, on that node's clock
     */
    public record Entry(String scope, String name, String grantee, boolean on, String reason, String actor, long stamp, String node, Instant at) {

        public Entry {
            name = com.ash.drishtiplatform.framework.common.support.ModuleIdMap.name(scope, name);                       // a module row that still names a hyphen id (before i9f) reads as the new id
            grantee = grantee == null || grantee.isBlank() ? EVERYONE : grantee;
            reason = reason == null ? "" : reason;
            actor = actor == null ? "" : actor;
            node = node == null ? "" : node;
        }

        public String key() {
            return key(scope, name, grantee);
        }

        public static String key(String scope, String name, String grantee) {
            return scope + ":" + com.ash.drishtiplatform.framework.common.support.ModuleIdMap.name(scope, name) + ":" + (grantee == null || grantee.isBlank() ? EVERYONE : grantee);
        }

        /** The merge rule: the higher stamp wins; at the same stamp the greater node id, so every node picks the same entry. */
        public boolean newerThan(Entry o) {
            return o == null || stamp > o.stamp || stamp == o.stamp && node.compareTo(o.node) > 0;
        }
    }

    /** One change as asked for: {@code scope}, {@code name}, the grantee ({@link #EVERYONE} or a node key), on or off. */
    public record Change(String scope, String name, String grantee, boolean on) {

        public Change {
            name = com.ash.drishtiplatform.framework.common.support.ModuleIdMap.name(scope, name);
            grantee = grantee == null || grantee.isBlank() ? EVERYONE : grantee;
        }

        /** A change for everyone. */
        public Change(String scope, String name, boolean on) {
            this(scope, name, EVERYONE, on);
        }
    }

    private final IdentityRepositories.Switches rows;
    private final IdentityRepositories.SwitchLog log;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final ReentrantLock writes = new ReentrantLock();
    private final AtomicLong hlc = new AtomicLong();
    private final AtomicLong version = new AtomicLong();
    private final List<Consumer<List<Entry>>> listeners = new CopyOnWriteArrayList<>();
    private volatile Supplier<String> node;
    private volatile Map<String, Entry> snapshot = Map.of();
    private volatile String hash = "";
    /** The Admin-edited documents that travel with the switches: one gossiped hash, one pull (a connector's override). */
    private volatile OverrideStore companion;

    public SwitchLedger(IdentityRepositories.Switches rows, IdentityRepositories.SwitchLog log, TransactionTemplate tx, String node, Clock clock) {
        this.rows = rows;
        this.log = log;
        this.tx = tx;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        String n = node == null ? "" : node;
        this.node = () -> n;
        reload();
    }

    /** The id this node stamps its changes with (the Drishti*net node id once the server knows it). */
    public void node(Supplier<String> id) {
        Supplier<String> fallback = node;
        this.node = () -> {
            String s = id == null ? null : id.get();
            return s == null || s.isBlank() ? fallback.get() : s;
        };
    }

    public String node() {
        return node.get();
    }

    /** Told, after the database and the snapshot moved, of the entries that changed (made here or learned). */
    public void onChange(Consumer<List<Entry>> l) {
        listeners.add(l);
    }

    /** Re-reads the database (another server sharing it may have written): what is newer is told to the listeners. */
    public void refresh() {
        List<Entry> moved;
        writes.lock();
        try {
            Map<String, Entry> before = snapshot;
            Map<String, Entry> now = read();
            moved = now.values().stream().filter(e -> {
                Entry b = before.get(e.key());
                return b == null || b.stamp() != e.stamp() || !b.node().equals(e.node()) || b.on() != e.on();
            }).toList();
            if (!moved.isEmpty() || now.size() != before.size()) {
                install(now);
            }
        } finally {
            writes.unlock();
        }
        tell(moved);
    }

    private void reload() {
        install(read());
    }

    private Map<String, Entry> read() {
        Map<String, Entry> m = new TreeMap<>();
        List<SwitchEntity> renamed = new ArrayList<>();
        for (SwitchEntity e : tx.execute(s -> rows.findAll())) {
            Entry x = new Entry(e.scope, e.name, e.grantee, e.enabled, e.reason, e.actor, e.stamp, e.node, e.updatedAt);
            if (!x.name().equals(e.name)) {
                renamed.add(e);
            }
            if (x.newerThan(m.get(x.key())) || !m.containsKey(x.key())) {            // an old and a new row of one module: the newer wins
                m.put(x.key(), x);
            }
            observe(x.stamp());
        }
        if (!renamed.isEmpty()) {
            try {
                writeRenamed(renamed, m);
            } catch (RuntimeException conflict) {
                // nodes started together on a shared database all write back at once: one transaction wins and the rest lose on the primary
                // key. The winner wrote what this node would have; what was read above is already the renamed view (G-BC S4)
                org.slf4j.LoggerFactory.getLogger(SwitchLedger.class).info("switches: the write-back of renamed module rows was done by another node ({})", conflict.toString());
            }
        }
        return m;
    }

    /**
     * The one-time write-back of module rows that still named a hyphen id: the row moves to the current id (the old row goes, the winner of the
     * two is kept) and the log's names follow. No schema change, no migration step: it runs when the ledger reads such a row, once.
     */
    private void writeRenamed(List<SwitchEntity> renamed, Map<String, Entry> now) {
        tx.executeWithoutResult(s -> {
            for (SwitchEntity old : renamed) {
                String newName = com.ash.drishtiplatform.framework.common.support.ModuleIdMap.name(old.scope, old.name);
                rows.deleteById(old.id);
                Entry win = now.get(Entry.key(old.scope, newName, old.grantee));
                if (win != null) {
                    SwitchEntity e = rows.findById(win.key()).orElseGet(SwitchEntity::new);
                    e.id = win.key();
                    e.scope = win.scope();
                    e.name = win.name();
                    e.grantee = win.grantee();
                    e.enabled = win.on();
                    e.reason = win.reason();
                    e.actor = win.actor();
                    e.stamp = win.stamp();
                    e.node = win.node();
                    e.updatedAt = win.at();
                    rows.save(e);
                }
                log.renameScopeName(old.scope, old.name, newName);
            }
        });
    }

    private void install(Map<String, Entry> m) {
        snapshot = Map.copyOf(m);
        hash = hashOf(m.values());
        version.incrementAndGet();
    }

    /** Moves whenever the snapshot is replaced: callers that cache what follows from the switches compare it. */
    public long version() {
        return version.get();
    }

    /** Every entry, sorted by key: what a peer pulls. */
    public List<Entry> entries() {
        return snapshot.values().stream().sorted(Comparator.comparing(Entry::key)).toList();
    }

    /** A short hash of every entry's key, state, stamp and node: equal on two nodes exactly when they hold the same switches. */
    public String hash() {
        OverrideStore c = companion;
        return c == null ? hash : hash + c.hash();
    }

    /** The override store that travels with this ledger: its hash is part of {@link #hash()}, and a peer's pull brings its documents too. */
    public void companion(OverrideStore store) {
        this.companion = store;
    }

    /** The override store that travels with this ledger, or null. */
    public OverrideStore companion() {
        return companion;
    }

    /** The newest stamp held, or 0. */
    public long newest() {
        return snapshot.values().stream().mapToLong(Entry::stamp).max().orElse(0);
    }

    public Optional<Entry> find(String scope, String name) {
        return find(scope, name, EVERYONE);
    }

    /** The entry of one grantee ({@link #EVERYONE} or a node key). */
    public Optional<Entry> find(String scope, String name, String grantee) {
        return Optional.ofNullable(snapshot.get(Entry.key(scope, name, grantee)));
    }

    /** True unless an administrator switched it off for everyone. */
    public boolean on(String scope, String name) {
        Entry e = snapshot.get(Entry.key(scope, name, EVERYONE));
        return e == null || e.on();
    }

    /** Makes the changes on this node, one stamp each, with the reason; the entries written. */
    public List<Entry> set(Collection<Change> changes, String reason, String actor) {
        List<Entry> made = new ArrayList<>();
        writes.lock();
        try {
            Instant now = clock.instant();
            for (Change c : changes) {
                made.add(new Entry(c.scope(), c.name(), c.grantee(), c.on(), reason, actor, next(), node.get(), now));
            }
            write(made, now);
            Map<String, Entry> m = new TreeMap<>(snapshot);
            made.forEach(e -> m.put(e.key(), e));
            install(m);
        } finally {
            writes.unlock();
        }
        tell(made);
        return made;
    }

    /**
     * Applies the entries newer than the ones held (a peer's, or ones imported): written to the database first, then the snapshot; the
     * entries that were applied. The clock moves past every stamp seen, so a change made here afterwards is newer.
     */
    public List<Entry> merge(Collection<Entry> theirs) {
        List<Entry> applied = new ArrayList<>();
        writes.lock();
        try {
            Map<String, Entry> m = new TreeMap<>(snapshot);
            for (Entry e : theirs) {
                observe(e.stamp());
                if (e.scope() == null || e.name() == null || !SCOPES.contains(e.scope())) {
                    continue;
                }
                if (e.newerThan(m.get(e.key()))) {
                    m.put(e.key(), e);
                    applied.add(e);
                }
            }
            if (applied.isEmpty()) {
                return applied;
            }
            write(applied, clock.instant());
            install(m);
        } finally {
            writes.unlock();
        }
        tell(applied);
        return applied;
    }

    private void write(List<Entry> entries, Instant appliedAt) {
        tx.executeWithoutResult(s -> {
            for (Entry x : entries) {
                SwitchEntity e = rows.findById(x.key()).orElseGet(SwitchEntity::new);
                e.id = x.key();
                e.scope = x.scope();
                e.name = x.name();
                e.grantee = x.grantee();
                e.enabled = x.on();
                e.reason = x.reason();
                e.actor = x.actor();
                e.stamp = x.stamp();
                e.node = x.node();
                e.updatedAt = x.at() == null ? appliedAt : x.at();
                rows.save(e);
                if (!log.existsByScopeAndNameAndGranteeAndStampAndNode(x.scope(), x.name(), x.grantee(), x.stamp(), x.node())) {
                    SwitchLogEntity l = new SwitchLogEntity();
                    l.scope = x.scope();
                    l.name = x.name();
                    l.grantee = x.grantee();
                    l.enabled = x.on();
                    l.reason = x.reason();
                    l.actor = x.actor();
                    l.stamp = x.stamp();
                    l.node = x.node();
                    l.at = e.updatedAt;
                    l.appliedAt = appliedAt;
                    log.save(l);
                }
            }
        });
    }

    /** The changes, newest first: every one, or one switch's ({@code scope} and {@code name} both given). */
    public List<Entry> history(String scope, String name, int limit) {
        PageRequest page = PageRequest.of(0, Math.max(1, Math.min(limit, 1000)));
        List<SwitchLogEntity> got = tx.execute(s -> scope != null && name != null ? log.findByScopeAndNameOrderByIdDesc(scope, name, page)
                : log.findAllByOrderByIdDesc(page));
        return got.stream().map(l -> new Entry(l.scope, l.name, l.grantee, l.enabled, l.reason, l.actor, l.stamp, l.node, l.at)).toList();
    }

    /** The next stamp: the wall clock in the high bits, a counter in the low 16, never below a stamp already seen. */
    long next() {
        long wall = clock.millis() << 16;
        return hlc.updateAndGet(last -> Math.max(last + 1, wall));
    }

    private void observe(long stamp) {
        hlc.accumulateAndGet(stamp, Math::max);
    }

    private void tell(List<Entry> moved) {
        if (moved.isEmpty()) {
            return;
        }
        for (Consumer<List<Entry>> l : listeners) {
            try {
                l.accept(moved);
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(SwitchLedger.class).warn("switches: a listener failed: {}", e.toString());
            }
        }
    }

    /** The wall-clock time of a stamp. */
    public static Instant timeOf(long stamp) {
        return Instant.ofEpochMilli(stamp >>> 16);
    }

    static String hashOf(Collection<Entry> entries) {
        if (entries.isEmpty()) {
            return "";
        }
        MessageDigest md = Hashes.digest("SHA-256");
        entries.stream().sorted(Comparator.comparing(Entry::key)).forEach(e -> md.update(
                (e.key() + "|" + e.on() + "|" + e.stamp() + "|" + e.node() + "\n").getBytes(StandardCharsets.UTF_8)));
        return HexFormat.of().formatHex(md.digest(), 0, 8);
    }
}
