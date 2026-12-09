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
package com.ash.drishtiplatform.framework.plugin.demo;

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
import com.ash.drishtiplatform.framework.common.PackSamples;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Serves sample entities from pack sample directories ({@code dirs}: comma-separated, each holding
 * {@code catalog.jsonl} (or the older {@code catalog.json}) and {@code <kind>.jsonl}, one document a line, or {@code <kind>/<id>.json}: {@link PackSamples}). The enabled
 * packs supply the directories. Each fixture's
 * {@code _meta} block becomes the provenance, so views show the source systems of the samples
 * ({@code aero-risk}, {@code port-ops}, ...).
 *
 * <p>Documents marked live tick while someone subscribes: every {@code tick-ms} (default 400) one
 * random-walk step moves prices, rates and MTM, and the generation increases. Setting {@code ticking: false}
 * freezes them (used by golden tests).
 */
public final class DemoSourcePlugin implements SourcePlugin {

    static final String NAME = "demo";

    private final Map<EntityRef, EntityDocument> documents = new ConcurrentHashMap<>();
    private final HitIndex index = new HitIndex();
    private final Map<EntityRef, List<Consumer<EntityDocument>>> listeners = new ConcurrentHashMap<>();
    private final DemoTicker ticker = new DemoTicker(42);
    private final Map<EntityRef, DataNode> walks = new ConcurrentHashMap<>();
    private ScheduledFuture<?> tickTask;
    private volatile SourceContext context;
    /** A kind's documents not yet read: kind -> the samples folders and ids that hold them; emptied by {@link #load}. */
    private final Map<String, List<Pending>> pending = new ConcurrentHashMap<>();

    private record Pending(java.nio.file.Path root, Map<String, DataNode> entries) { }

    /** Reads and parses a kind's documents the first time anything asks for that kind (start-up holds none of them). */
    private void load(String kind) {
        if (!pending.containsKey(kind)) {
            return;
        }
        synchronized (pending) {
            List<Pending> todo = pending.get(kind);
            if (todo == null) {
                return;
            }
            try {
                for (Pending p : todo) {
                    // samples/<kind>.jsonl (one document a line) or samples/<kind>/<id>.json; an id may not lead outside the pack's samples
                    Map<String, String> texts = PackSamples.documents(p.root(), kind, p.entries().keySet(), 0);
                    for (String id : p.entries().keySet()) {
                        String text = texts.get(id);
                        if (text == null) {
                            continue;
                        }
                        EntityRef ref = EntityRef.of(kind, id);
                        DataNode raw = context.parseJson(new java.io.ByteArrayInputStream(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                        documents.put(ref, toDocument(ref, raw));
                        walks.put(ref, raw.get("_meta").get("walk"));
                        DataNode c = p.entries().get(id);
                        index.add(new EntityHit(ref, c.get("title").asText(), c.get("subtitle").asText()));
                    }
                }
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            pending.remove(kind);
        }
    }

    /** True once the documents of {@code kind} have been read (a test asks: start-up reads none). */
    boolean loaded(String kind) {
        return !pending.containsKey(kind);
    }

    @Override
    public PluginManifest manifest() {
        return new PluginManifest(NAME, "1.0", Set.of(), new SourceCapabilities(true, true, true));
    }

    @Override
    public void start(SourceContext context) throws IOException {
        for (String dir : context.setting("dirs", "").split(",")) {
            if (dir.isBlank()) {
                continue;
            }
            java.nio.file.Path root = java.nio.file.Path.of(dir.trim()).toAbsolutePath().normalize();
            // the catalogue: catalog.jsonl, one entry a line
            if (!java.nio.file.Files.isRegularFile(root.resolve(PackSamples.CATALOG))) {
                throw new java.nio.file.NoSuchFileException(root.resolve(PackSamples.CATALOG).toString(), null, "a samples folder needs its catalogue");
            }
            Map<String, Map<String, DataNode>> byKind = new LinkedHashMap<>();       // kind -> id -> catalogue entry
            for (com.fasterxml.jackson.databind.JsonNode j : PackSamples.catalogEntries(root)) {
                DataNode e = context.parseJson(new java.io.ByteArrayInputStream(j.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
                byKind.computeIfAbsent(e.get("kind").asText(), k -> new LinkedHashMap<>()).put(e.get("id").asText(), e);
            }
            for (Map.Entry<String, Map<String, DataNode>> k : byKind.entrySet()) {
                // nothing is parsed or indexed here: a kind's documents and its search entries (only the ids that have a document) come with load
                pending.computeIfAbsent(k.getKey(), x -> new CopyOnWriteArrayList<>()).add(new Pending(root, k.getValue()));
            }
        }
        this.context = context;
        if (Boolean.parseBoolean(context.setting("ticking", "true"))) {
            long ms = Long.parseLong(context.setting("tick-ms", "400"));
            tickTask = context.scheduler().scheduleAtFixedRate(this::tick, ms, ms, TimeUnit.MILLISECONDS);
        }
    }

    /** One step for every subscribed live document; runs on the single scheduler thread. */
    /** The last tick: the demo's samples change only by ticking. */
    private volatile java.time.Instant lastUpdate = java.time.Instant.now();

    @Override
    public java.time.Instant lastUpdate() {
        return lastUpdate;
    }

    void tick() {
        lastUpdate = java.time.Instant.now();
        listeners.forEach((ref, subs) -> {
            if (subs.isEmpty()) {
                return;
            }
            EntityDocument d = documents.get(ref);
            if (d == null || !d.provenance().live()) {
                return;
            }
            EntityDocument next;
            try {
                next = new EntityDocument(ref, ticker.tick(ref.kind(), d.data(), walks.get(ref)), new Provenance(
                        d.provenance().source(), d.provenance().generation() + 1, Instant.now(), true));
            } catch (RuntimeException e) {
                return;                                        // one sample that cannot tick must not stop the ticker for every other
            }
            documents.put(ref, next);
            for (Consumer<EntityDocument> l : subs) {
                try {
                    l.accept(next);
                } catch (RuntimeException ignored) {
                    // a failing listener must not stop the ticker
                }
            }
        });
    }

    @Override
    public Subscription subscribe(EntityRef ref, Consumer<EntityDocument> listener) {
        load(ref.kind());
        EntityDocument d = documents.get(ref);
        if (d == null || !d.provenance().live()) {
            return Subscription.NONE;
        }
        listeners.compute(ref, (r, subs) -> {
            List<Consumer<EntityDocument>> l = subs == null ? new CopyOnWriteArrayList<>() : subs;
            l.add(listener);
            return l;
        });
        // the entry goes with its last listener, so the ticker stops walking entities nobody watches
        return () -> listeners.computeIfPresent(ref, (r, subs) -> {
            subs.remove(listener);
            return subs.isEmpty() ? null : subs;
        });
    }

    @Override
    public void close() {
        if (tickTask != null) {
            tickTask.cancel(false);
        }
    }

    static EntityDocument toDocument(EntityRef ref, DataNode raw) {
        DataNode meta = raw.get("_meta");
        Map<String, DataNode> fields = new LinkedHashMap<>(((DataNode.Obj) raw).fields());
        fields.remove("_meta");
        Provenance p = new Provenance(meta.get("source").asText(), (long) meta.get("generation").asDouble(),
                Instant.now(), meta.get("live").asBoolean());
        return new EntityDocument(ref, new DataNode.Obj(fields), p);
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref) {
        load(ref.kind());
        EntityDocument d = documents.get(ref);
        return d == null ? Optional.empty()
                : Optional.of(new EntityDocument(ref, d.data(), new Provenance(d.provenance().source(),
                        d.provenance().generation(), Instant.now(), d.provenance().live())));
    }

    @Override
    public List<EntityRef> reverse(EntityRef target, String kind) {
        load(kind);
        List<EntityRef> out = new ArrayList<>();
        documents.forEach((ref, doc) -> {
            if (ref.kind().equals(kind) && !ref.equals(target) && references(doc.data(), target.id())) {
                out.add(ref);
            }
        });
        out.sort((a, b) -> a.id().compareTo(b.id()));
        return out;
    }

    /** True when {@code id} is a value anywhere in the document (a trade's {@code counterparty.id} as well as its {@code nettingSet}). */
    private static boolean references(DataNode node, String id) {
        if (node instanceof DataNode.Val val) {
            return id.equals(val.asText());
        }
        if (node instanceof DataNode.Obj o) {
            for (DataNode v : o.fields().values()) {
                if (references(v, id)) {
                    return true;
                }
            }
        }
        if (node instanceof DataNode.Arr arr) {
            for (DataNode e : arr.elements()) {
                if (references(e, id)) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public List<EntityHit> search(String kind, String text, int limit) {
        if (kind == null) {
            List.copyOf(pending.keySet()).forEach(this::load);
        } else {
            load(kind);
        }
        return index.search(kind, text, limit);
    }

    int size() {
        List.copyOf(pending.keySet()).forEach(this::load);
        return documents.size();
    }
}
