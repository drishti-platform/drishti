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
package com.ash.drishtiplatform.framework.messaging;

import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.framework.common.support.HitIndex;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.Subscription;
import com.ash.drishtiplatform.framework.diskcache.DiskCache;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import java.io.ByteArrayInputStream;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * The shared half of a message-queue connector (ActiveMQ, RabbitMQ). A queue delivers each message once and keeps no
 * history, so the connector keeps the latest document of every entity itself: on local disk (a persistent RocksDB
 * store that survives restarts, one per connector, never cleared unless configured) with the most recent ones in a
 * size-bounded memory cache. Every change is pushed to live subscribers. Subclasses only connect, receive and
 * acknowledge; they hand each message to {@link #accept}.
 *
 * <p>Messages: with a kind configured for the destination ({@code kind.<destination>} or {@code kind}), the body is
 * the document and the id is the {@code id} header or the document's id field ({@code id-field.<destination>},
 * default {@code id}). Otherwise the body is an envelope {@code {"kind", "id", "doc"}}. An empty body, a
 * {@code "doc": null} envelope, or a {@code deleted} header removes the entity. Thread-safe.
 */
public abstract class MessageStateSource implements SourcePlugin {

    /**
     * One received message, broker-neutral.
     *
     * @param destination the queue or topic it came from
     * @param id the id header, if the producer set one
     * @param body the body text (null or blank for a delete)
     * @param deleted the producer marked it a delete
     */
    public record Inbound(String destination, String id, String body, boolean deleted) {}

    private static final ObjectMapper JSON = new ObjectMapper();
    protected SourceContext context;
    protected String sourceName;
    private final Set<String> kinds = ConcurrentHashMap.newKeySet();
    private final Map<String, String> kindOf = new ConcurrentHashMap<>();
    private final Map<String, String> idFieldOf = new ConcurrentHashMap<>();
    private String defaultKind;
    private String defaultIdField = "id";
    private DiskCache store;
    private Cache<EntityRef, EntityDocument> memory;
    private final Map<EntityRef, Integer> weights = new ConcurrentHashMap<>();
    private final com.ash.drishtiplatform.framework.common.support.KindListeners listeners = new com.ash.drishtiplatform.framework.common.support.KindListeners();
    private final Set<EntityRef> known = ConcurrentHashMap.newKeySet();
    private final HitIndex index = new HitIndex();
    private final AtomicLong generation = new AtomicLong();
    private final AtomicLong received = new AtomicLong();
    private final AtomicLong rejected = new AtomicLong();
    /** The connection's own verdict, set by the subclass as it connects, waits for its broker or loses it. */
    protected final AtomicReference<com.ash.drishtiplatform.api.engine.Health> health = new AtomicReference<>(com.ash.drishtiplatform.api.engine.Health.down(java.time.Instant.now(), "not started"));

    /** The plugin's own name ({@code activemq}, {@code rabbitmq}): the default source name and the state folder. */
    protected abstract String plugin();

    /** Connect, subscribe, and keep reconnecting until {@link #close} (typically on a virtual thread). */
    protected abstract void connect() throws Exception;

    @Override
    public PluginManifest manifest() {
        Set<String> k = new HashSet<>(kinds);
        k.addAll(kindOf.values());
        if (defaultKind != null) {
            k.add(defaultKind);
        }
        return new PluginManifest(sourceName == null ? plugin() : sourceName, "1.0", k, new SourceCapabilities(true, false, true, false));
    }

    @Override
    public final void start(SourceContext ctx) throws Exception {
        this.context = ctx;
        this.sourceName = ctx.setting("source-name", plugin());
        this.defaultKind = ctx.setting("kind", null);
        this.defaultIdField = ctx.setting("id-field", "id");
        ctx.settings().forEach((k, v) -> {
            if (k.startsWith("kind.")) {
                kindOf.put(k.substring(5), v);
            } else if (k.startsWith("id-field.")) {
                idFieldOf.put(k.substring(9), v);
            }
        });
        long cacheMb = Long.parseLong(ctx.setting("cache-mb", "128"));
        this.memory = Caffeine.newBuilder().maximumWeight(cacheMb * 1024 * 1024)
                .weigher((EntityRef r, EntityDocument d) -> weights.getOrDefault(r, 1024))
                .removalListener((EntityRef r, EntityDocument d, com.github.benmanes.caffeine.cache.RemovalCause c) -> {
                    if (r != null && c.wasEvicted()) {
                        weights.remove(r);                             // 2.9.7: an evicted entity's weight goes with it
                    }
                }).build();
        String dir = ctx.setting("state.dir", Path.of(ctx.setting("state.root", com.ash.drishtiplatform.framework.common.support.DataDir.under("state")), sourceName).toString());
        String reset = ctx.setting("state.reset-at", "never");
        this.store = new DiskCache(Path.of(dir), (long) (Double.parseDouble(ctx.setting("state.max-gb", "10")) * 1024 * 1024 * 1024),
                "never".equals(reset) ? null : LocalTime.parse(reset), ZoneId.of(ctx.setting("state.zone", "America/New_York")),
                ctx.scheduler(), Clock.systemUTC(), true,
                com.ash.drishtiplatform.framework.diskcache.DiskCache.Durability.parse(ctx.setting("state.durability", "sync")));
        String whenFull = ctx.setting("state.when-full", "evict-oldest").trim().toLowerCase(java.util.Locale.ROOT);
        if (!whenFull.equals("evict-oldest") && !whenFull.equals("warn")) {
            throw new IllegalArgumentException("state.when-full is evict-oldest or warn, not " + whenFull);   // a typo must not evict
        }
        this.evictWhenFull = whenFull.equals("evict-oldest");
        if (ctx.scheduler() != null) {
            long every = Long.parseLong(ctx.setting("state.check-seconds", "60"));
            ctx.scheduler().scheduleWithFixedDelay(this::keepWithinBudget, every, every, java.util.concurrent.TimeUnit.SECONDS);
        }
        store.forEach((key, value) -> {                   // what earlier runs received: the queue will not send it again
            String[] kv = key.split("/", 2);
            if (kv.length == 2) {
                EntityRef ref = EntityRef.of(kv[0], kv[1]);
                known.add(ref);
                kinds.add(ref.kind());
                updated.put(ref, Long.MIN_VALUE / 2 + updated.size());   // older than anything this run writes
            }
        });
        rebuildIndex();
        connect();
    }

    /** When the last message arrived: when this source last received new data. */
    private volatile java.time.Instant lastUpdate;

    @Override
    public java.time.Instant lastUpdate() {
        return lastUpdate;
    }

    /**
     * Applies one message. Returns true when the message is done with (kept, deleted, or rejected as unreadable: a
     * message that can never be read must not come back forever) and may be acknowledged; false when the state store
     * could not keep it, so the caller must not acknowledge it and the broker delivers it again.
     */
    protected final boolean accept(Inbound m) {
        received.incrementAndGet();
        lastUpdate = java.time.Instant.now();
        try {
            String kind = kindOf.getOrDefault(m.destination(), defaultKind);
            String id;
            JsonNode doc;
            boolean blank = m.body() == null || m.body().isBlank();
            if (kind != null) {
                doc = blank ? null : JSON.readTree(m.body());
                id = m.id() != null && !m.id().isBlank() ? m.id() : doc == null ? null : doc.path(idFieldOf.getOrDefault(m.destination(), defaultIdField)).asText(null);
            } else {
                JsonNode env = blank ? null : JSON.readTree(m.body());
                if (env == null) {
                    rejected.incrementAndGet();
                    return true;
                }
                kind = env.path("kind").asText(null);
                id = env.path("id").asText(m.id());
                doc = env.get("doc");
            }
            if (kind == null || id == null || id.isBlank()) {
                rejected.incrementAndGet();
                return true;
            }
            EntityRef ref = EntityRef.of(kind, id);
            if (m.deleted() || doc == null || doc.isNull()) {
                store.remove(key(ref));
                updated.remove(ref);
                memory.invalidate(ref);
                weights.remove(ref);
                if (known.remove(ref)) {
                    index.remove(ref);                   // a cheap removal on the consumer thread, not a rebuild
                }
                push(ref, EntityDocument.deleted(ref, new Provenance(sourceName, generation.incrementAndGet(), lastUpdate, true)));
                return true;
            }
            byte[] bytes = JSON.writeValueAsBytes(doc);
            store.store(key(ref), bytes);                 // kept on disk (with the chosen durability) before it is acknowledged
            updated.put(ref, System.nanoTime());
            kinds.add(kind);
            EntityDocument d = document(ref, bytes);
            weights.put(ref, bytes.length * 2 + 64);
            memory.put(ref, d);
            if (known.add(ref)) {
                index.add(new EntityHit(ref, ref.id(), ref.kind() + " · " + sourceName));
            }
            push(ref, d);
            storeProblem = null;
            return true;
        } catch (java.io.IOException e) {
            if (e instanceof com.fasterxml.jackson.core.JsonProcessingException) {
                rejected.incrementAndGet();               // not JSON: skipped, counted
                return true;
            }
            storeProblem = e.getMessage();                // not kept: not acknowledged, delivered again
            return false;
        } catch (Exception e) {
            rejected.incrementAndGet();                   // not a document: skipped, counted
            return true;
        }
    }

    /** Hands a new document, or a deletion, to the open views of {@code ref}. */
    private void push(EntityRef ref, EntityDocument d) {
        listeners.tell(ref, d);
    }

    @Override
    public Subscription subscribeKind(String kind, Consumer<EntityDocument> listener) {
        return listeners.kind(kind, listener);
    }

    private EntityDocument document(EntityRef ref, byte[] bytes) throws java.io.IOException {
        DataNode data = context.parseJson(new ByteArrayInputStream(bytes));
        return new EntityDocument(ref, data, new Provenance(sourceName, generation.incrementAndGet(), Instant.now(), true));
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref) throws Exception {
        EntityDocument hit = memory.getIfPresent(ref);
        if (hit != null) {
            return Optional.of(hit);
        }
        byte[] bytes = store.get(key(ref));
        if (bytes == null) {
            return Optional.empty();
        }
        EntityDocument d = document(ref, bytes);
        weights.put(ref, bytes.length * 2 + 64);
        memory.put(ref, d);
        return Optional.of(d);
    }

    @Override
    public Subscription subscribe(EntityRef ref, Consumer<EntityDocument> listener) {
        return listeners.entity(ref, listener);
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit) {
        return index.search(kind, text, limit);
    }

    private void rebuildIndex() {
        index.replaceAll(known.stream().map(r -> new EntityHit(r, r.id(), r.kind() + " · " + sourceName)).toList());
    }

    @Override
    public Map<String, Object> cacheStats() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("entities", known.size());
        out.put("memoryEntries", memory.estimatedSize());
        out.put("stateMb", Math.round(store.sizeOnDisk() / 1048576.0 * 10) / 10.0);
        out.put("durability", store.durability().name().toLowerCase(java.util.Locale.ROOT));
        out.put("budgetMb", store.budget() / 1_048_576);
        out.put("evicted", evicted.get());
        out.put("received", received.get());
        out.put("rejected", rejected.get());
        return out;
    }

    /** Drops the memory cache only: the state on disk is the source of truth (a queue cannot send it again). */
    @Override
    public void purgeCaches() {
        memory.invalidateAll();
    }

    /** When each entity was last written (this run; entities from earlier runs count as written at start). */
    private final Map<EntityRef, Long> updated = new java.util.concurrent.ConcurrentHashMap<>();
    private boolean evictWhenFull;
    private final java.util.concurrent.atomic.AtomicLong evicted = new java.util.concurrent.atomic.AtomicLong();
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(MessageStateSource.class);

    /**
     * Keeps the state store within {@code state.max-gb}: with {@code state.when-full: evict-oldest} (the default) the
     * entities written longest ago are removed until the store is under 90% of its budget, then the store is compacted
     * so the disk gives the space back; each eviction is logged and counted ({@code evicted}). With {@code warn} nothing
     * is removed and health says the store is over its budget.
     */
    void keepWithinBudget() {
        if (store == null || !store.overBudget() || !evictWhenFull) {
            return;
        }
        long size = store.sizeOnDisk();
        int entities = updated.size();
        if (size <= 0 || entities == 0) {
            return;
        }
        int remove = (int) Math.ceil(entities * (1 - 0.9 * store.budget() / (double) size));
        List<EntityRef> oldest = updated.entrySet().stream().sorted(Map.Entry.comparingByValue()).limit(Math.max(1, remove))
                .map(Map.Entry::getKey).toList();
        for (EntityRef ref : oldest) {
            try {
                store.remove(key(ref));
            } catch (java.io.IOException e) {
                storeProblem = e.getMessage();
                return;
            }
            updated.remove(ref);
            memory.invalidate(ref);
            weights.remove(ref);
            known.remove(ref);
        }
        rebuildIndex();
        store.compact();
        evicted.addAndGet(oldest.size());
        LOG.warn("{}: state store over its budget ({} MB of {} MB): evicted the {} entities written longest ago (now {} MB)", sourceName,
                size / 1_048_576, store.budget() / 1_048_576, oldest.size(), store.sizeOnDisk() / 1_048_576);
    }

    /**
     * The TLS material the connector built from its {@code tls.*} settings, set by the subclass when it connects over TLS: health
     * then also says when a configured certificate is about to expire.
     */
    protected volatile com.ash.drishtiplatform.tools.net.TlsMaterial tls;

    /** Why the state store last failed to keep a message, until one is kept again. */
    private volatile String storeProblem;

    @Override
    public com.ash.drishtiplatform.api.engine.Health health() {
        java.time.Instant now = java.time.Instant.now();
        String problem = storeProblem;
        if (problem != null) {
            return com.ash.drishtiplatform.api.engine.Health.down(now, "state store: " + problem + " (messages are not acknowledged and come again)");
        }
        com.ash.drishtiplatform.api.engine.Health h = health.get();
        if (h.state() != com.ash.drishtiplatform.api.engine.Health.State.UP) {
            return h;
        }
        List<String> notes = new java.util.ArrayList<>(h.reasons());
        notes.addAll(com.ash.drishtiplatform.framework.common.lifecycle.ConnectionNotes.of(tls, null, null, now));
        if (store != null && store.overBudget()) {
            double gib = 1024.0 * 1024 * 1024;                // the unit of state.max-gb
            notes.add("state store over its budget: " + Math.round(store.sizeOnDisk() / gib * 10) / 10.0 + " of "
                    + Math.round(store.budget() / gib * 10) / 10.0 + " GB; " + (evictWhenFull ? "the oldest entities are being evicted" : "nothing is dropped: raise state.max-gb or add disk"));
        }
        return notes.equals(h.reasons()) ? h : new com.ash.drishtiplatform.api.engine.Health(com.ash.drishtiplatform.api.engine.Health.State.UP, notes, h.checkedAt());
    }

    /** Live updates paused while the broker is away (the connection's verdict says so, {@link com.ash.drishtiplatform.framework.common.support.BrokerWaiting}). */
    @Override
    public java.util.Optional<String> livePaused() {
        return com.ash.drishtiplatform.framework.common.support.BrokerWaiting.paused(health.get());
    }

    /** Closes the state store; subclasses close their connection first, then call this. */
    @Override
    public void close() {
        if (store != null) {
            store.close();
        }
    }

    private static String key(EntityRef ref) {
        return ref.kind() + "/" + ref.id();
    }

    /** Waits before a reconnect; false when interrupted (closing). */
    protected static boolean pause(long millis) {
        try {
            Thread.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
