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

import com.ash.drishtiplatform.framework.identity.db.IdentityRepositories;
import com.ash.drishtiplatform.framework.identity.db.OverrideEntity;
import com.ash.drishtiplatform.framework.identity.db.OverrideLogEntity;
import com.ash.drishtiplatform.tools.codec.Hashes;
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
 * The documents an administrator edits in Admin, kept in the Drishti database ({@code drishti_override}, every earlier text in
 * {@code drishti_override_log}): the override of a connector (scope {@value #CONNECTOR}), what differs from its template and its site
 * file, and of a setting (scope {@value #SETTING}), what differs from the files' value. The server never writes the operator's files; an edit is a row here, merged in memory over the layers below it.
 *
 * <p>The machinery is the switch ledger's ({@link SwitchLedger}): a hybrid-logical-clock stamp and the node of each change, the newer by
 * (stamp, node) wins, a hash that gossips, a merge that writes the database before the snapshot every read uses moves, then tells the
 * listeners. Its own table, because a switch is a boolean and a document would put YAML in every gossip round.
 */
public final class OverrideStore {

    /** A connector's override: the document is what differs from the connector's template and site file. */
    public static final String CONNECTOR = "connector";
    /**
     * A setting's override ({@code scope setting}): the name is {@code <area>/<key>} (area {@code server}, {@code engines} or {@code console}),
     * the document the one-line value, {@code removed} a reset (the file's value is in force again).
     */
    public static final String SETTING = "setting";
    /**
     * A module set document ({@code scope module}): the name is the module id, the document the JSON of one add, stage or leave of the
     * cluster's module set ({@code ModuleSetDocument} in the module runtime), {@code removed} the module taken out of the set.
     */
    public static final String MODULE = com.ash.drishtiplatform.api.kernel.ledger.StampedDocument.MODULE_SCOPE;
    private static final java.util.Set<String> SCOPES = java.util.Set.of(CONNECTOR, SETTING, MODULE);
    /** How many earlier texts of a document are kept. */
    public static final int DEFAULT_KEEP = 50;

    /**
     * One document's newest state.
     *
     * @param scope {@link #CONNECTOR}, {@link #SETTING} or {@link #MODULE}
     * @param name the connector's name
     * @param document the text; empty when {@code removed}, except that a deleted connector's says {@code hidden: true}
     * @param removed true when the override is withdrawn (a reset), or the connector is deleted (the document then says it)
     * @param version one more than the version it replaced (a count of edits on the node that made it)
     * @param stamp the hybrid-logical-clock stamp of the change
     * @param node the node it was made on
     * @param actor who changed it
     * @param reason why
     * @param at when, on that node's clock
     */
    public record Doc(String scope, String name, String document, boolean removed, long version, long stamp, String node, String actor, String reason,
            Instant at) implements com.ash.drishtiplatform.api.kernel.ledger.StampedDocument {

        public Doc {
            name = com.ash.drishtiplatform.framework.common.support.ModuleIdMap.name(scope, name);                       // a module row of before i9f names a hyphen id: the current id
            document = document == null ? "" : document;
            node = node == null ? "" : node;
            actor = actor == null ? "" : actor;
            reason = reason == null ? "" : reason;
        }

        public String key() {
            return scope + ":" + name;                                  // name is already the current id (the constructor)
        }

        /** True when the document is a deletion marker: the connector is hidden. */
        public boolean hidden() {
            return removed && document.contains("hidden: true");
        }

        /** The text an override layer reads: empty when the override is withdrawn. */
        public String text() {
            return removed ? "" : document;
        }
    }

    /** One earlier text, newest first in {@link #history}. */
    public record Revision(String id, String document, boolean removed, long version, String actor, String reason, Instant at) {}

    /** Where the rows live: the database ({@link #jpa}), or memory for a test. */
    public interface Backing {
        List<Doc> load();

        /** Writes the newest state and, once, the log row of this change; keeps the newest {@code keep} log rows of the document. */
        void write(Doc doc, Instant appliedAt, int keep);

        List<Revision> history(String scope, String name, int limit);
    }

    private final Backing backing;
    private final Clock clock;
    private final int keep;
    private final ReentrantLock writes = new ReentrantLock();
    private final AtomicLong hlc = new AtomicLong();
    private final AtomicLong version = new AtomicLong();
    private final List<Consumer<List<Doc>>> listeners = new CopyOnWriteArrayList<>();
    private volatile Supplier<String> node;
    private volatile Map<String, Doc> snapshot = Map.of();
    private volatile String hash = "";

    public OverrideStore(Backing backing, String node, Clock clock, int keep) {
        this.backing = backing;
        this.clock = clock == null ? Clock.systemUTC() : clock;
        this.keep = keep <= 0 ? DEFAULT_KEEP : keep;
        String n = node == null ? "" : node;
        this.node = () -> n;
        reload();
    }

    /** A store on the identity database. */
    public static OverrideStore jpa(IdentityRepositories.Overrides rows, IdentityRepositories.OverrideLog log, TransactionTemplate tx, String node,
            Clock clock, int keep) {
        return new OverrideStore(new JpaBacking(rows, log, tx), node, clock, keep);
    }

    /** A store in memory (tests, and a tool with no database). */
    public static OverrideStore inMemory(String node) {
        return new OverrideStore(new MemoryBacking(), node, Clock.systemUTC(), DEFAULT_KEEP);
    }

    /** The id this node stamps its changes with (the Drishti*net node id once the server knows it). */
    public void node(Supplier<String> id) {
        Supplier<String> fallback = node;
        this.node = () -> {
            String s = id == null ? null : id.get();
            return s == null || s.isBlank() ? fallback.get() : s;
        };
    }

    /** Told, after the database and the snapshot moved, of the documents that changed (made here or learned). */
    public void onChange(Consumer<List<Doc>> l) {
        listeners.add(l);
    }

    /** Re-reads the database (another server sharing it may have written): what is newer is told to the listeners. */
    public void refresh() {
        List<Doc> moved;
        writes.lock();
        try {
            Map<String, Doc> before = snapshot;
            Map<String, Doc> now = read();
            moved = now.values().stream().filter(e -> {
                Doc b = before.get(e.key());
                return b == null || b.stamp() != e.stamp() || !b.node().equals(e.node());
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

    private Map<String, Doc> read() {
        Map<String, Doc> m = new TreeMap<>();
        for (Doc d : backing.load()) {
            m.put(d.key(), d);
            hlc.accumulateAndGet(d.stamp(), Math::max);
        }
        return m;
    }

    private void install(Map<String, Doc> m) {
        snapshot = Map.copyOf(m);
        hash = hashOf(m.values());
        version.incrementAndGet();
    }

    /** Moves whenever the snapshot is replaced. */
    public long version() {
        return version.get();
    }

    /** A short hash of every document's key, stamp and node: equal on two nodes exactly when they hold the same documents. */
    public String hash() {
        return hash;
    }

    /** Every document, sorted by key: what a peer pulls. */
    public List<Doc> entries() {
        return snapshot.values().stream().sorted(Comparator.comparing(Doc::key)).toList();
    }

    public Optional<Doc> find(String scope, String name) {
        return Optional.ofNullable(snapshot.get(scope + ":" + com.ash.drishtiplatform.framework.common.support.ModuleIdMap.name(scope, name)));
    }

    /** The documents of a scope that are in force (not withdrawn), by name. */
    public Map<String, Doc> active(String scope) {
        Map<String, Doc> out = new TreeMap<>();
        snapshot.values().stream().filter(d -> d.scope().equals(scope) && !d.removed()).forEach(d -> out.put(d.name(), d));
        return out;
    }

    /** The documents of a scope that say the thing is deleted and hidden, by name. */
    public Map<String, Doc> hidden(String scope) {
        Map<String, Doc> out = new TreeMap<>();
        snapshot.values().stream().filter(d -> d.scope().equals(scope) && d.hidden()).forEach(d -> out.put(d.name(), d));
        return out;
    }

    /** Saves a document on this node (one stamp, version + 1); the document written. Applied here before it is told. */
    public Doc set(String scope, String name, String document, boolean removed, String reason, String actor) {
        Doc made;
        writes.lock();
        try {
            Instant now = clock.instant();
            Doc prev = snapshot.get(scope + ":" + com.ash.drishtiplatform.framework.common.support.ModuleIdMap.name(scope, name));
            made = new Doc(scope, name, document, removed, prev == null ? 1 : prev.version() + 1, next(), node.get(), actor, reason, now);
            backing.write(made, now, keep);
            Map<String, Doc> m = new TreeMap<>(snapshot);
            m.put(made.key(), made);
            install(m);
        } finally {
            writes.unlock();
        }
        tell(List.of(made));
        return made;
    }

    /** Applies the documents newer than the ones held (a peer's): written to the database first, then the snapshot; the ones applied. */
    public List<Doc> merge(Collection<Doc> theirs) {
        List<Doc> applied = new ArrayList<>();
        writes.lock();
        try {
            Map<String, Doc> m = new TreeMap<>(snapshot);
            for (Doc d : theirs) {
                hlc.accumulateAndGet(d.stamp(), Math::max);
                if (d.scope() == null || d.name() == null || !SCOPES.contains(d.scope())) {
                    continue;
                }
                if (d.newerThan(m.get(d.key()))) {
                    m.put(d.key(), d);
                    applied.add(d);
                }
            }
            if (applied.isEmpty()) {
                return applied;
            }
            Instant now = clock.instant();
            applied.forEach(d -> backing.write(d, now, keep));
            install(m);
        } finally {
            writes.unlock();
        }
        tell(applied);
        return applied;
    }

    /** The earlier texts of a document, newest first (the newest {@code keep}). */
    public List<Revision> history(String scope, String name) {
        return backing.history(scope, name, keep);
    }

    private long next() {
        long wall = clock.millis() << 16;
        return hlc.updateAndGet(last -> Math.max(last + 1, wall));
    }

    private void tell(List<Doc> moved) {
        if (moved.isEmpty()) {
            return;
        }
        for (Consumer<List<Doc>> l : listeners) {
            try {
                l.accept(moved);
            } catch (RuntimeException e) {
                org.slf4j.LoggerFactory.getLogger(OverrideStore.class).warn("overrides: a listener failed: {}", e.toString());
            }
        }
    }

    static String hashOf(Collection<Doc> docs) {
        if (docs.isEmpty()) {
            return "";
        }
        MessageDigest md = Hashes.digest("SHA-256");
        docs.stream().sorted(Comparator.comparing(Doc::key)).forEach(d -> md.update(
                (d.key() + "|" + d.removed() + "|" + d.stamp() + "|" + d.node() + "\n").getBytes(StandardCharsets.UTF_8)));
        return HexFormat.of().formatHex(md.digest(), 0, 8);
    }

    private static final class JpaBacking implements Backing {
        private final IdentityRepositories.Overrides rows;
        private final IdentityRepositories.OverrideLog log;
        private final TransactionTemplate tx;

        JpaBacking(IdentityRepositories.Overrides rows, IdentityRepositories.OverrideLog log, TransactionTemplate tx) {
            this.rows = rows;
            this.log = log;
            this.tx = tx;
        }

        @Override
        public List<Doc> load() {
            List<OverrideEntity> all = tx.execute(s -> rows.findAll());
            List<OverrideEntity> renamed = all.stream().filter(e -> !com.ash.drishtiplatform.framework.common.support.ModuleIdMap.name(e.scope, e.name).equals(e.name)).toList();
            if (!renamed.isEmpty()) {
                try {
                    writeRenamed(renamed);
                } catch (RuntimeException conflict) {
                    // nodes started together on a shared database write back at once: one transaction wins; read again (G-BC S4)
                    org.slf4j.LoggerFactory.getLogger(OverrideStore.class).info("overrides: the write-back of renamed module rows was done by another node ({})", conflict.toString());
                }
                all = tx.execute(s -> rows.findAll());
            }
            return all.stream().map(e -> new Doc(e.scope, e.name, e.document, e.removed != 0, e.version, e.stamp, e.node,
                    e.actor, e.reason, e.updatedAt)).toList();
        }

        /**
         * The one-time write-back of module rows that still named a hyphen id (a database of an earlier release): the row moves to the current
         * id, its document's {@code "id"} with it, and the revision log's names follow; when both an old and a new row exist the newer stamp wins.
         */
        private void writeRenamed(List<OverrideEntity> renamed) {
            tx.executeWithoutResult(s -> {
                for (OverrideEntity old : renamed) {
                    String to = com.ash.drishtiplatform.framework.common.support.ModuleIdMap.name(old.scope, old.name);
                    OverrideEntity there = rows.findById(new OverrideEntity.Key(old.scope, to)).orElse(null);
                    rows.deleteById(new OverrideEntity.Key(old.scope, old.name));
                    if (there == null || old.stamp > there.stamp) {
                        OverrideEntity e = there == null ? new OverrideEntity() : there;
                        e.scope = old.scope;
                        e.name = to;
                        e.document = old.document == null ? "" : old.document.replace("\"id\":\"" + old.name + "\"", "\"id\":\"" + to + "\"");
                        e.removed = old.removed;
                        e.version = old.version;
                        e.stamp = old.stamp;
                        e.node = old.node;
                        e.actor = old.actor;
                        e.reason = old.reason;
                        e.updatedAt = old.updatedAt;
                        rows.save(e);
                    }
                    log.renameScopeName(old.scope, old.name, to);
                }
            });
        }

        @Override
        public void write(Doc d, Instant appliedAt, int keep) {
            tx.executeWithoutResult(s -> {
                OverrideEntity e = rows.findById(new OverrideEntity.Key(d.scope(), d.name())).orElseGet(OverrideEntity::new);
                e.scope = d.scope();
                e.name = d.name();
                e.document = d.document();
                e.removed = d.removed() ? 1 : 0;
                e.version = d.version();
                e.stamp = d.stamp();
                e.node = d.node();
                e.actor = d.actor();
                e.reason = d.reason();
                e.updatedAt = d.at() == null ? appliedAt : d.at();
                rows.save(e);
                if (!log.existsByScopeAndNameAndStampAndNode(d.scope(), d.name(), d.stamp(), d.node())) {
                    OverrideLogEntity l = new OverrideLogEntity();
                    l.scope = d.scope();
                    l.name = d.name();
                    l.document = d.document();
                    l.removed = d.removed() ? 1 : 0;
                    l.version = d.version();
                    l.stamp = d.stamp();
                    l.node = d.node();
                    l.actor = d.actor();
                    l.reason = d.reason();
                    l.at = e.updatedAt;
                    log.save(l);
                }
                List<OverrideLogEntity> all = log.findByScopeAndNameOrderByIdDesc(d.scope(), d.name());
                if (all.size() > keep) {
                    log.deleteAll(all.subList(keep, all.size()));
                }
            });
        }

        @Override
        public List<Revision> history(String scope, String name, int limit) {
            return tx.execute(s -> log.findByScopeAndNameOrderByIdDesc(scope, name, PageRequest.of(0, Math.max(1, limit)))).stream()
                    .map(l -> new Revision(String.valueOf(l.id), l.document, l.removed != 0, l.version, l.actor, l.reason, l.at)).toList();
        }
    }

    private static final class MemoryBacking implements Backing {
        private final Map<String, Doc> rows = new java.util.concurrent.ConcurrentHashMap<>();
        private final List<Doc> log = new CopyOnWriteArrayList<>();
        private final AtomicLong ids = new AtomicLong();
        private final Map<Doc, Long> idOf = new java.util.concurrent.ConcurrentHashMap<>();

        @Override
        public List<Doc> load() {
            return List.copyOf(rows.values());
        }

        @Override
        public synchronized void write(Doc d, Instant appliedAt, int keep) {
            rows.put(d.key(), d);
            if (log.stream().noneMatch(x -> x.key().equals(d.key()) && x.stamp() == d.stamp() && x.node().equals(d.node()))) {
                log.add(d);
                idOf.put(d, ids.incrementAndGet());
            }
        }

        @Override
        public synchronized List<Revision> history(String scope, String name, int limit) {
            List<Revision> out = new ArrayList<>();
            for (int i = log.size() - 1; i >= 0 && out.size() < limit; i--) {
                Doc d = log.get(i);
                if (d.scope().equals(scope) && d.name().equals(name)) {
                    out.add(new Revision(String.valueOf(idOf.get(d)), d.document(), d.removed(), d.version(), d.actor(), d.reason(), d.at()));
                }
            }
            return out;
        }
    }
}
