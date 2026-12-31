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
package com.ash.drishtiplatform.framework.engine.source;

import com.ash.drishtiplatform.rachana.bind.SourceFailures;
import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DateCoverage;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityHit;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.support.NotHeldNote;
import com.ash.drishtiplatform.api.Subscription;
import com.ash.drishtiplatform.api.UnreadableData;
import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Routes entity reads to plugins. The configured route for a kind is tried first, then the default route,
 * then any other plugin that serves the kind. Every read runs on a virtual thread with a deadline.
 */
public final class SourceRouter implements com.ash.drishtiplatform.framework.common.LiveSettings {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(SourceRouter.class);

    private final SourceRegistry registry;
    private final SourcesProperties props;
    /** Kind to connector, as the site and the loaded packs set it; swapped whole when packs change their routes. */
    private volatile java.util.Map<String, String> routes;
    private final ExecutorService executor;

    private final SourceStats stats = new SourceStats();

    /** Reads per connector, for the health page. */
    public SourceStats stats() {
        return stats;
    }

    /** Packs changed: the kinds they route to connectors, and their templates' default connectors of each kind, are read again. */
    @Override
    public Runnable prepare(org.springframework.core.env.Environment candidate) {
        org.springframework.boot.context.properties.bind.Binder b = org.springframework.boot.context.properties.bind.Binder.get(candidate);
        org.springframework.boot.context.properties.bind.Bindable<Map<String, String>> map =
                org.springframework.boot.context.properties.bind.Bindable.mapOf(String.class, String.class);
        java.util.Map<String, String> next = java.util.Map.copyOf(b.bind("drishti.sources.routes", map).orElse(java.util.Map.of()));
        Map<String, List<String>> nextDefaults = new LinkedHashMap<>();
        b.bind("drishti.sources.defaults", map).orElse(Map.of()).forEach((k, v) -> nextDefaults.put(k,
                java.util.Arrays.stream(v.split(",")).map(String::strip).filter(x -> !x.isEmpty()).toList()));
        return () -> {
            routes = next;
            defaults = Map.copyOf(nextDefaults);
        };
    }

    /** The distribution's default connectors of each kind (the loaded packs' connector templates, in order), read after its route. */
    private volatile Map<String, List<String>> defaults = Map.of();

    public SourceRouter(SourceRegistry registry, SourcesProperties props, ExecutorService virtualExecutor) {
        this.registry = registry;
        this.props = props;
        this.routes = props.routes();
        this.executor = virtualExecutor;
        registry.attach(this);
    }

    /**
     * The read pool, carrying the asking thread's hot reader scope onto the worker (i12 H8-4): an open hot book a connector reads for a
     * request is counted on the request, given back when it ends.
     */
    private java.util.concurrent.Executor carrying() {
        return r -> executor.execute(com.ash.drishtiplatform.api.hot.HotScope.carry(r));
    }

    /** The kinds the sources name in their manifests (a source that serves any kind names none). */
    public java.util.Set<String> declaredKinds() {
        java.util.Set<String> out = new java.util.TreeSet<>();
        registry.plugins().forEach(p -> out.addAll(p.manifest().kinds()));
        return out;
    }

    /** The site's bindings: each bound kind's connectors in read order (config/bindings.yaml), swapped whole when a binding changes. */
    private volatile Map<String, List<String>> bound = Map.of();

    /**
     * The site's bindings take effect (docs/architecture/KERNEL_AND_MODULES.md section 5.8): a bound kind is read from its connectors in their
     * order before any route of a pack. Applied at once, no restart.
     */
    public void bind(Map<String, List<String>> readOrder) {
        bound = readOrder == null ? Map.of() : Map.copyOf(readOrder);
    }

    /**
     * The trading systems switched off that feed {@code kind} (their module declares the kind, or a connector of theirs is bound to it or
     * names it): what a page computed from the kind says it excludes. Empty for a kind no switched-off system feeds (a risk measure's scenario values).
     */
    public java.util.Set<String> excluded(String kind) {
        SourceSystems s = registry.systems();
        if (s.off().isEmpty()) {
            return java.util.Set.of();
        }
        java.util.Set<String> out = new java.util.TreeSet<>(s.excluded(kind));
        for (SourcePlugin p : registry.plugins()) {
            if (p instanceof ConnectorInstance ci && ci.switchedOff() && (ci.manifest().kinds().contains(kind)
                    || bound.getOrDefault(kind, List.of()).contains(ci.manifest().name()))) {
                ci.shape().system().ifPresent(out::add);
            }
        }
        return out;
    }

    /**
     * The stream connectors of {@code kind} whose live updates are paused ({@link SourcePlugin#livePaused}: their broker is away): a page of
     * the kind serves the lake snapshot and says its live updates are paused. Each entry is the connector's name and its own words. A field
     * read of each connector, never its health check.
     */
    public List<String> livePaused(String kind) {
        List<String> out = new java.util.ArrayList<>();
        for (SourcePlugin p : registry.plugins()) {
            if (p.manifest().kinds().contains(kind) || bound.getOrDefault(kind, List.of()).contains(p.manifest().name())) {
                p.livePaused().ifPresent(words -> out.add(p.manifest().name() + ": " + words));
            }
        }
        return out;
    }

    /** The connectors' registry this router reads through (the source systems' switches, the connectors' shapes, Raw JSON's native read). */
    public SourceRegistry registry() {
        return registry;
    }

    /** Each bound kind's read order as applied. */
    public Map<String, List<String>> bound() {
        return bound;
    }

    /** One running source of a kind, for the bindings' resolution: its connector, plugin and lake, demo samples or computed by a module. */
    public record Serving(String name, String plugin, String lake, boolean demo, boolean computed) {}

    /**
     * The running sources of {@code kind} in read order. A source that names the kind (its connector's kinds, a binding, a computed kind)
     * serves it even before its first load; one that would serve any kind is left out when it surely holds none of it.
     */
    public List<Serving> serving(String kind) {
        List<Serving> out = new ArrayList<>();
        for (SourcePlugin p : adjacentUnion(offered(kind))) {
            String n = p.manifest().name();
            if (!p.manifest().kinds().contains(kind) && !bound.getOrDefault(kind, List.of()).contains(n) && !n.equals(routes.get(kind))
                    && !defaults.getOrDefault(kind, List.of()).contains(n) && p.holdsNone(kind)) {
                continue;
            }
            String name = p.manifest().name();
            SourcePlugin inner = p instanceof ConnectorInstance ci ? ci.delegate() : p;
            String plugin = registry.applied(name).map(c -> c.plugin()).orElse(inner.manifest().name());
            out.add(new Serving(name, plugin, registry.lakeOf(name), samples(name) || DEMO_LAKE.equals(registry.lakeOf(name)),
                    inner instanceof ComputedKindSource));
        }
        return out;
    }

    /**
     * Plugins to try for {@code kind}, in order: the resolution of docs/architecture/KERNEL_AND_MODULES.md section 5.5, first hit wins. A kind a
     * module computes is its provider's. A kind the site binds (config/bindings.yaml) is read from its bound connectors and no other. Else
     * the distribution's default: the kind's route, the connectors whose pack template names it, the default route, and every source that
     * names the kind itself (its plugin's manifest, a connector's {@code kinds} setting) or serves any kind as a plugin of its own; only
     * when no source names the kind, a lake connector whose lake holds the kind (the convention); then the packs' samples (demo), which
     * never answer beside real data. A connector that names no kind is never asked merely because its plugin could read the kind.
     */
    List<SourcePlugin> candidates(String kind) {
        List<SourcePlugin> out = offered(kind);
        java.util.Set<String> demo = demoKinds;
        if (demo != null && !demo.contains(kind)) {
            out.removeIf(p -> samples(p.manifest().name()));     // the packs' samples answer only where the bindings say DEMO (section 18.6)
        }
        return adjacentUnion(out);
    }

    /** The sources that offer {@code kind} (the samples included, which {@link #candidates} reads only for a DEMO kind). */
    private List<SourcePlugin> offered(String kind) {
        List<SourcePlugin> out = picked(kind);
        // a connector of a trading system switched off leaves every read order without a word (its source module's switch)
        out.removeIf(p -> p instanceof ConnectorInstance ci && ci.switchedOff());
        if (out.stream().anyMatch(p -> samples(p.manifest().name())) && ownLake(kind, out) != null) {
            out.removeIf(p -> samples(p.manifest().name()));
        }
        return out;
    }

    /**
     * The kinds the data bindings resolve to DEMO (the site binds them with {@code demo: true}, or nothing else offers them while the demo
     * is on): the only kinds the packs' samples answer. Null until a binding service tells the router (a router without bindings, a test).
     */
    private volatile java.util.Set<String> demoKinds;

    /** The binding resolution's DEMO kinds, swapped whole after every resolution (KERNEL_AND_MODULES.md section 18.6). */
    public void demoKinds(java.util.Set<String> kinds) {
        demoKinds = kinds == null ? null : java.util.Set.copyOf(kinds);
    }

    /** The sources a read of {@code kind} asks, in read order (the resolution, {@link #candidates}). */
    public List<SourcePlugin> readers(String kind) {
        return List.copyOf(candidates(kind));
    }

    /** The kinds the resolution reads from {@code connector} by name: those bound to it, routed to it, or named by its pack template. */
    java.util.Set<String> kindsFor(String connector) {
        java.util.Set<String> out = new java.util.TreeSet<>();
        bound.forEach((k, c) -> {
            if (c.contains(connector)) {
                out.add(k);
            }
        });
        routes.forEach((k, c) -> {
            if (connector.equals(c) && !bound.containsKey(k)) {
                out.add(k);
            }
        });
        defaults.forEach((k, c) -> {
            if (c.contains(connector) && !bound.containsKey(k)) {
                out.add(k);
            }
        });
        return out;
    }

    /** The sources the resolution picks for {@code kind} ({@link #candidates}), the samples not yet set aside. */
    List<SourcePlugin> picked(String kind) {
        // a kind a loaded .dmod module computes is always its provider's, never a connector's (KERNEL_AND_MODULES.md section 5.7)
        List<SourcePlugin> computed = registry.plugins().stream()
                .filter(p -> registry.attached(p.manifest().name()) && p.manifest().kinds().contains(kind))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        if (!computed.isEmpty()) {
            return computed;
        }
        Map<String, SourcePlugin> ordered = new LinkedHashMap<>();
        List<String> site = bound.getOrDefault(kind, List.of());
        if (!site.isEmpty()) {
            for (String name : site) {
                registry.plugin(name).filter(p -> p.manifest().serves(kind)).ifPresent(p -> ordered.put(name, p));
            }
            return new ArrayList<>(ordered.values());
        }
        List<String> named = new ArrayList<>();
        named.add(routes.get(kind));
        named.addAll(defaults.getOrDefault(kind, List.of()));
        named.add(props.defaultRoute());
        for (String name : named) {
            if (name != null && !name.isBlank()) {
                registry.plugin(name).filter(p -> p.manifest().serves(kind)).ifPresent(p -> ordered.putIfAbsent(name, p));
            }
        }
        for (SourcePlugin p : registry.plugins()) {
            if (p.manifest().serves(kind) && !namesNoKind(p)) {
                ordered.putIfAbsent(p.manifest().name(), p);
            }
        }
        // no guess: a lake connector that names no kind is never asked because its lake happens to hold a table of the kind's name
        // (KERNEL_AND_MODULES.md section 18.6); the kind is declared by a template, a route or a binding, else it is UNBOUND
        return new ArrayList<>(ordered.values());
    }

    /** A named connector that names no kind (its file names none): it serves a kind only when the resolution picks it. */
    private boolean namesNoKind(SourcePlugin p) {
        String n = p.manifest().name();
        return p.manifest().kinds().isEmpty() && !samples(n) && registry.applied(n).map(c -> c.kinds() == null || c.kinds().isEmpty()).orElse(false);
    }

    /** A Delta or Iceberg connector: its lake's tables are its kinds by convention. */
    private boolean lakeConnector(String name) {
        return registry.applied(name).map(c -> com.ash.drishtiplatform.lake.config.ConnectorLake.PLUGINS.contains(c.plugin())).orElse(false);
    }

    /** The demo lake's name: the lake the packs' demo data is built into (docs/guides/DATA_LAKE_GUIDE.md section 6). */
    public static final String DEMO_LAKE = "demo";

    /** True for the packs' sample documents (the {@code demo} plugin): demo data, whatever lake the connectors read. */
    boolean samples(String connector) {
        if ("demo".equals(connector)) {
            return true;
        }
        return registry.applied(connector).map(c -> "demo".equals(c.plugin())).orElse(false);
    }

    /**
     * Demo and real data never mix (docs/guides/DATA_LAKE_GUIDE.md section 6): the lake other than the demo lake that {@code kind}'s routed
     * connector, or a connector serving it, reads; null when every one reads the demo lake (or names no lake). When there is one, the
     * packs' samples do not answer for the kind: no demo document is shown beside, or in place of, your data.
     */
    String ownLake(String kind, List<SourcePlugin> serving) {
        String routed = registry.lakeOf(routes.get(kind));
        if (routed != null && !DEMO_LAKE.equals(routed)) {
            return routed;
        }
        for (SourcePlugin p : serving) {
            String lake = registry.lakeOf(p.manifest().name());
            if (lake != null && !DEMO_LAKE.equals(lake)) {
                return lake;
            }
        }
        return null;
    }

    /** As {@link #ownLake(String, List)} over the connectors that serve {@code kind}. */
    public String ownLake(String kind) {
        return kind == null ? null : ownLake(kind, picked(kind));
    }

    /** The union connectors of a kind moved up to sit right after the first of them, so the union is read as one store. */
    private List<SourcePlugin> adjacentUnion(List<SourcePlugin> in) {
        int first = -1;
        for (int i = 0; i < in.size(); i++) {
            if (registry.union(in.get(i).manifest().name())) {
                first = i;
                break;
            }
        }
        if (first < 0) {
            return in;
        }
        List<SourcePlugin> out = new ArrayList<>(in.subList(0, first));
        in.stream().filter(p -> registry.union(p.manifest().name())).forEach(out::add);
        in.subList(first, in.size()).stream().filter(p -> !registry.union(p.manifest().name())).forEach(out::add);
        return out;
    }

    /**
     * One entity over business dates (DATA_ARCHITECTURE.md › History queries: an entity over time, section 9.3): the kind's dated connectors in read order, each asked for the dates
     * no earlier one holds or covers, then the Drishti*net peers for the rest. A {@code knownAt} put to a dated store without time travel
     * fails with {@code DRS-1007}.
     */
    public SourceHistory.Routed history(com.ash.drishtiplatform.api.HistoryRequest request) {
        List<SourcePlugin> candidates = candidates(request.ref().kind());
        readOrder(candidates, AsOf.of(request.to()));
        return new SourceHistory(this).read(request, candidates, fallback);
    }

    /**
     * True when some source of the kind keeps daily history here (a dated connector), or the cluster may hold it on a peer; false when
     * every connector of the kind holds current data only.
     */
    public boolean keepsHistory(EntityRef ref, java.time.LocalDate date) {
        if (candidates(ref.kind()).stream().anyMatch(p -> p.manifest().capabilities().dated())) {
            return true;
        }
        Fallback fb = fallback;
        return fb != null && !fb.peers(ref, AsOf.of(date)).isEmpty();
    }

    /** The names of the kind's connectors that hold current data only (for the message when the kind keeps no history). */
    public List<String> undatedSources(String kind) {
        return candidates(kind).stream().filter(p -> !p.manifest().capabilities().dated()).map(p -> p.manifest().name()).toList();
    }

    boolean isUnion(String connector) {
        return registry.union(connector);
    }

    /** The union connectors among a kind's candidates, in order (empty when the kind has no union). */
    public List<SourcePlugin> unionOf(String kind) {
        return candidates(kind).stream().filter(p -> registry.union(p.manifest().name())).toList();
    }

    public CompletableFuture<EntityDocument> fetch(EntityRef ref) {
        return fetch(ref, props.fetchTimeout(), AsOf.LATEST);
    }

    /** The longest a single read of a document may take ({@code drishti.sources.fetch-timeout}): what a page's own record is read within. */
    public Duration fetchTimeout() {
        return props.fetchTimeout();
    }

    public CompletableFuture<EntityDocument> fetch(EntityRef ref, AsOf asOf) {
        return fetch(ref, props.fetchTimeout(), asOf);
    }

    public CompletableFuture<EntityDocument> fetch(EntityRef ref, Duration timeout) {
        return fetch(ref, timeout, AsOf.LATEST);
    }

    /** Why nothing serves {@code kind}: a connector the kind is routed to that does not exist, is off, or failed; else no source at all. */
    DrishtiException noSource(String kind) {
        String routed = routes.get(kind);
        if (routed != null && registry.plugin(routed).isEmpty()) {
            if (registry.restartingFor(kind, routed).contains(routed)) {
                return new DrishtiException(ErrorCode.CONNECTOR_RESTARTING, "connector " + routed + " is restarting (kind '" + kind
                        + "' is routed to it) and was not back within " + RESTART_WAIT.toSeconds() + " s: try again in a moment");
            }
            var status = registry.connectorStatuses().get(routed);
            if (status == null) {
                return new DrishtiException(ErrorCode.CONNECTOR_NOT_CONFIGURED, "connector " + routed + " is not configured: kind '" + kind
                        + "' is routed to it, but no connector file " + routed + ".yaml exists (create it in Admin -> Connectors)");
            }
            return new DrishtiException(ErrorCode.NO_SOURCE_FOR_KIND, "connector " + routed + " is " + status.state().toLowerCase(java.util.Locale.ROOT)
                    + (status.problem() == null ? "" : ": " + status.problem()) + " (kind '" + kind + "' is routed to it)");
        }
        return new DrishtiException(ErrorCode.NO_SOURCE_FOR_KIND, "no source serves kind '" + kind + "'");
    }

    /**
     * Reads {@code ref} as of {@code asOf}. Dated sources get the date and stamp the business date their document
     * is for; undated ones answer with what they hold and their documents carry no date, so the view can say so.
     */
    public CompletableFuture<EntityDocument> fetch(EntityRef ref, Duration timeout, AsOf asOf) {
        return fetch(ref, timeout, asOf, timeout);
    }

    /**
     * As {@link #fetch(EntityRef, Duration, AsOf)}, and a read that has gone on to the peers (Drishti*net: no local source holds the
     * entity, or a grouped page is gathered) may take {@code peerTimeout} from its start instead: a call between servers takes longer
     * than a read of this node's own data, which keeps {@code timeout}.
     */
    CompletableFuture<EntityDocument> fetch(EntityRef ref, Duration timeout, AsOf asOf, Duration peerTimeout) {
        List<String> restarting = registry.restartingFor(ref.kind(), routes.get(ref.kind()));
        DocumentLayer l = layer;
        if (!restarting.isEmpty()) {
            // a connector of the kind is being restarted (its file changed, a retry) and is out of routing for its drain and its start: the
            // read waits for it, as a query does (ServerSourceGateway), instead of answering "no source" or "not found" meanwhile (QA2-202)
            return CompletableFuture.runAsync(() -> registry.awaitStarted(restarting, RESTART_WAIT), executor)
                    .thenCompose(x -> fetchNow(ref, timeout, asOf, peerTimeout)).thenApply(d -> l.apply(d, asOf));
        }
        CompletableFuture<EntityDocument> read = fetchNow(ref, timeout, asOf, peerTimeout);
        return l == DocumentLayer.NONE ? read : read.thenApply(d -> l.apply(d, asOf));
    }

    private volatile DocumentLayer layer = DocumentLayer.NONE;

    /**
     * The values write-back lays over the kind on the date, for a route that reads columns, vectors, files or the whole kind's documents
     * ({@link Overrides}); the {@code paths} asked only (null: every path). {@link Overrides#NONE} while nothing is laid over the kind.
     * When the layer cannot be read the read is refused ({@link CorrectionsUnreadable}): such a route never computes on the source's
     * uncorrected values. Only a single record's read ({@link #fetch}) falls back to the source's values, and its note says so.
     */
    public Overrides overrides(String kind, java.util.Collection<String> paths, AsOf asOf) {
        DocumentLayer l = layer;
        if (l == DocumentLayer.NONE) {
            return Overrides.NONE;
        }
        try {
            Overrides o = l.overrides(kind, paths, asOf == null ? AsOf.LATEST : asOf);
            return o == null ? Overrides.NONE : o;
        } catch (CorrectionsUnreadable e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("write-back: the corrections of {} could not be read ({}); the read is refused", kind, e.getMessage());
            throw new CorrectionsUnreadable(kind, e);
        }
    }

    /** The kind's write-back revision ({@link DocumentLayer#revision}): empty while nothing was ever written to it. */
    public String editRevision(String kind) {
        DocumentLayer l = layer;
        if (l == DocumentLayer.NONE) {
            return "";
        }
        try {
            String r = l.revision(kind);
            return r == null ? "" : r;
        } catch (RuntimeException e) {
            log.warn("write-back: the revision of {} could not be read: {}", kind, e.getMessage());
            return "?";
        }
    }

    /** Installs what is laid over every document read and every tick (write-back's overlays); {@link DocumentLayer#NONE} removes it. */
    public void layer(DocumentLayer l) {
        layer = l == null ? DocumentLayer.NONE : l;
    }

    public DocumentLayer layer() {
        return layer;
    }

    /** How long a read waits for a connector of its kind that is being (re)started: its drain and its start. */
    static final Duration RESTART_WAIT = Duration.ofSeconds(30);

    private CompletableFuture<EntityDocument> fetchNow(EntityRef ref, Duration timeout, AsOf asOf, Duration peerTimeout) {
        List<SourcePlugin> candidates = candidates(ref.kind());
        Fallback fb = fallback;
        if (candidates.isEmpty() && fb == null) {
            return CompletableFuture.failedFuture(noSource(ref.kind()));
        }
        readOrder(candidates, asOf);
        AtomicReference<String> asking = new AtomicReference<>();
        java.util.concurrent.atomic.AtomicBoolean peers = new java.util.concurrent.atomic.AtomicBoolean();
        // the read knows when its caller stops waiting (its budget, or the local budget once it completed it): a connector's queue for a
        // slot of its own (ReadSlots) then drops it instead of reading for nobody (QA3A-01)
        long deadline = System.nanoTime() + (fb == null || peerTimeout.compareTo(timeout) <= 0 ? timeout : peerTimeout).toNanos();
        AtomicReference<CompletableFuture<EntityDocument>> self = new AtomicReference<>();
        java.util.function.BooleanSupplier gone = () -> {
            CompletableFuture<EntityDocument> f = self.get();
            return f != null && f.isDone();
        };
        CompletableFuture<EntityDocument> read = CompletableFuture.supplyAsync(() -> com.ash.drishtiplatform.framework.common.support.ReadDeadline.within(deadline, gone,
                () -> fb == null ? readFirst(ref, candidates, asOf, asking) : readWithPeers(ref, candidates, asOf, asking, fb, peers)), carrying());
        self.set(read);
        if (fb == null || peerTimeout.compareTo(timeout) <= 0) {
            read.orTimeout(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } else {
            // the local budget for this node's own sources; the read that went on to the peers by then waits up to the peer budget
            CompletableFuture.delayedExecutor(timeout.toMillis(), TimeUnit.MILLISECONDS).execute(() -> {
                if (!peers.get()) {
                    read.completeExceptionally(new TimeoutException());
                }
            });
            read.orTimeout(peerTimeout.toMillis(), TimeUnit.MILLISECONDS);
        }
        return read.exceptionallyCompose(e -> CompletableFuture.failedFuture(translate(ref, e, asking.get(), peers.get() ? peerTimeout : timeout)));
    }

    /**
     * Sources outside this server that a read falls back to when no local source holds the entity: Drishti*net's peers
     * (CLUSTER_GUIDE.md › Drishti*net: many servers, one Drishti, section 7, data forwarding). Not set while the cluster is off, so a single server reads exactly as before.
     */
    public interface Fallback {
        /**
         * The peers to ask for {@code ref}, best first: none when the cluster is off, when the request was itself forwarded (one hop),
         * or when no peer the caller may reach holds the kind. A peer that reads the same table as a local source is never listed.
         */
        List<SourcePlugin> peers(EntityRef ref, AsOf asOf);

        /**
         * Why the entity cannot be read although a peer holds the kind (that peer is down or suspect), or this node cannot tell yet (it is
         * still joining the cluster), or empty.
         */
        default Optional<DrishtiException> unreachable(EntityRef ref) {
            return Optional.empty();
        }

        /**
         * Why this node cannot yet tell which peers hold a kind: it is still joining the cluster and has not had its peers' digests (SOAK3-01).
         * A read nothing here holds is then not "not found". Empty once it has them, and always for a single server.
         */
        default Optional<String> joining(String kind) {
            return Optional.empty();
        }

        /**
         * A grouped page (a derived kind) gathered from every node that holds members of the kind it groups, replacing {@code local} (this
         * node's page, or null when no member is here); empty when there is nothing to gather (not a derived kind, no other node holds
         * members, a forwarded request). CLUSTER_GUIDE.md › Drishti*net: many servers, one Drishti, section 8.
         */
        default Optional<EntityDocument> gather(EntityRef ref, AsOf asOf, EntityDocument local) {
            return Optional.empty();
        }

        /**
         * How long {@link #fetchAll} waits for {@code ref} once its read has gone on to the peers, when {@code local} is its budget on a
         * single server (a view's linked entities, {@code drishti.graph.link-budget}): longer, since a call between servers takes more than
         * a read of this node's own data, so a linked entity a peer holds shows as itself and not as pending. The local sources keep
         * {@code local}. Asked once per kind of a {@link #fetchAll}.
         */
        default Duration budget(EntityRef ref, AsOf asOf, Duration local) {
            return local;
        }

        /**
         * The version of the data the peers a read of {@code ref} would ask hold for its kind (each node's sources' data versions, as their
         * digests carry them), so an answer read through them can be cached under it: a load on a peer changes it. Empty when one of those
         * peers cannot say (its answer is then never cached); an empty string when no peer would be asked.
         */
        default Optional<String> version(EntityRef ref, AsOf asOf) {
            return Optional.of("");
        }

        /** The nodes that hold the kind but cannot be reached now, each with its state ({@code qa1-b (suspect)}); none by default. */
        default List<String> downHolders(String kind) {
            return List.of();
        }

        /**
         * The nodes that hold the kind, cannot be reached now and may hold the business date: by the date range of their sources of the
         * kind as their digest last said before they went down (SOAK-01). A node whose sources hold only other dates is not named for this
         * one. {@link #downHolders(String)} by default.
         */
        default List<String> downHolders(String kind, java.time.LocalDate date) {
            return downHolders(kind);
        }

        /**
         * Whether the peer {@code peer} (one of {@link #peers}) may hold the kind on {@code date}, by the date range of its sources of the
         * kind as its digest says; true when it cannot be told. A peer that failed or cannot be reached counts only for those dates.
         */
        default boolean mayHold(SourcePlugin peer, String kind, java.time.LocalDate date) {
            return true;
        }

        /**
         * The entities of the kind the peers hold, listed there for the caller (the peers a search of the kind asks: not a replica of what
         * this node reads), at most {@code limit} from each, within {@code budget}; a peer that cannot answer is added to {@code failures}.
         * None while the cluster is off or for a forwarded request (QA4-02: a map panel on a node that reads its kind only from a peer).
         */
        default List<EntityHit> list(String kind, int limit, Duration budget, AsOf asOf, SourceFailures failures) {
            return List.of();
        }
    }

    /** {@link Fallback#version} of the peers a read of {@code ref} would ask: an empty string while the cluster is off. */
    public Optional<String> peerVersion(EntityRef ref, AsOf asOf) {
        Fallback fb = fallback;
        return fb == null ? Optional.of("") : fb.version(ref, asOf);
    }

    /** A derived source that serves a kind here, by its connector name: Drishti*net gathers its groups across nodes. */
    public record Derived(String source, com.ash.drishtiplatform.framework.engine.source.derived.DerivedSourcePlugin plugin) {}

    /** The derived source (plugin {@code derived}) that serves {@code kind} here, if one does. */
    public Optional<Derived> derivedOf(String kind) {
        for (SourcePlugin p : candidates(kind)) {
            SourcePlugin d = p instanceof ConnectorInstance c ? c.delegate() : p;
            if (d instanceof com.ash.drishtiplatform.framework.engine.source.derived.DerivedSourcePlugin x && x.groupedFrom(kind).isPresent()) {
                return Optional.of(new Derived(p.manifest().name(), x));
            }
        }
        return Optional.empty();
    }

    private volatile Fallback fallback;

    private volatile java.util.function.Supplier<String> partition = () -> "";

    /**
     * Who the current read is for, as far as the peers' answers differ (Drishti*net: the caller's security signature; "" outside a cluster).
     * A peer masks and routes for the user it acts for, so a cache of what reads through this router return is shared only within one
     * partition (SOAK2-01).
     */
    public void partition(java.util.function.Supplier<String> p) {
        this.partition = p == null ? () -> "" : p;
    }

    public String partition() {
        return partition.get();
    }

    /** Sets (or, with null, removes) the sources a read falls back to after the local ones. */
    public void fallback(Fallback f) {
        this.fallback = f;
    }

    /**
     * The local sources first, as {@link #readFirst}; when none holds the entity (not found, or no source of the kind here), the peers
     * the fallback names, in its order. A peer that does not hold it passes to the next; one that fails is counted, and the read gives up
     * after two failures (a read is tried once more on the next peer, never more). A local source that failed is never replaced by a
     * peer's data: its failure is the answer, as with two local sources.
     */
    private EntityDocument readWithPeers(EntityRef ref, List<SourcePlugin> candidates, AsOf asOf, AtomicReference<String> asking, Fallback fb,
            java.util.concurrent.atomic.AtomicBoolean toPeers) {
        DrishtiException first;
        if (candidates.isEmpty()) {
            first = noSource(ref.kind());
        } else {
            try {
                EntityDocument d = readFirst(ref, candidates, asOf, asking);
                toPeers.set(true);                                                // what is left is the peers' (a grouped page)
                return fb.gather(ref, asOf, d).orElse(d);
            } catch (SourceFailure e) {
                throw e;
            } catch (DrishtiException e) {
                ErrorCode c = e.errorCode();
                if (c != ErrorCode.ENTITY_NOT_FOUND && c != ErrorCode.NO_SOURCE_FOR_KIND && c != ErrorCode.CONNECTOR_NOT_CONFIGURED) {
                    throw e;
                }
                first = e;
            }
        }
        toPeers.set(true);                                                        // none here holds it: the peers are asked
        if (!candidates.isEmpty()) {
            Optional<EntityDocument> gathered = fb.gather(ref, asOf, null);          // a group with no member here, members elsewhere
            if (gathered.isPresent()) {
                return gathered.get();
            }
        }
        List<SourcePlugin> peers = fb.peers(ref, asOf);
        if (peers.isEmpty()) {
            Optional<DrishtiException> why = fb.unreachable(ref);
            throw why.isPresent() ? why.get() : first;
        }
        int failed = 0;
        SourceFailure failure = null;
        for (SourcePlugin p : peers) {
            String name = p.manifest().name();
            asking.set(name);
            long t0 = System.nanoTime();
            try {
                Optional<EntityDocument> d = p.fetch(ref, asOf);
                if (d.isPresent()) {
                    stats.found(name, System.nanoTime() - t0);
                    return d.get();
                }
                stats.notHeld(name, System.nanoTime() - t0);
            } catch (Exception e) {
                stats.failed(name, System.nanoTime() - t0, e);
                failure = new SourceFailure(ErrorCode.NET_PEER_FAILED, name, SourceFailure.reason(e, props.fetchTimeout()),
                        "the node " + name.replaceFirst("^net:", "") + " that holds " + ref.kind() + " failed reading " + ref
                                + (e.getMessage() == null ? "" : ": " + e.getMessage()), e);
                if (++failed >= 2) {
                    break;
                }
            }
        }
        // a peer that failed may hold it: "not found" would be wrong, so its failure is the answer
        if (failure != null) {
            throw failure;
        }
        // every peer asked said "not here", but a node that holds the kind is down: "not found" would be wrong too, so say which
        Optional<DrishtiException> why = fb.unreachable(ref);
        throw why.isPresent() ? why.get() : first;
    }

    /**
     * The order sources are asked in: for a picked date, dated sources first (history comes from them; undated ones only
     * answer what nothing dated holds); for live data, sources that stream first.
     */
    private void readOrder(List<SourcePlugin> candidates, AsOf asOf) {
        if (!asOf.live()) {
            candidates.sort(java.util.Comparator.comparing(p -> !p.manifest().capabilities().dated()));
        } else {
            liveFirst(candidates);
        }
    }

    /** Whether a dated source holds the kind for the date ({@link SourcePlugin#coverage}); undecided when it cannot say. */
    private static DateCoverage coverage(SourcePlugin p, String kind, AsOf asOf) {
        if (!p.manifest().capabilities().dated()) {
            return DateCoverage.UNKNOWN;
        }
        try {
            DateCoverage c = p.coverage(kind, asOf);
            return c == null ? DateCoverage.UNKNOWN : c;
        } catch (RuntimeException e) {
            return DateCoverage.UNKNOWN;                    // its read says what is wrong
        }
    }

    /**
     * True when a read "as known at" an instant cannot be put to this source: it is dated, keeps no earlier versions
     * ({@link SourcePlugin#timeTravel}) and may hold the date. It would answer with today's data (DATA-15).
     */
    private static boolean refusesKnownAt(SourcePlugin p, AsOf asOf, DateCoverage coverage) {
        return asOf.knownAt() != null && p.manifest().capabilities().dated() && !p.timeTravel() && coverage != DateCoverage.NOT_HELD;
    }

    /** Why a source cannot answer a read "as known at" an instant, as shown with the error and with a partial search. */
    static final String NO_VERSIONS = "keeps no earlier versions, so a read 'as known at' an instant cannot be answered from it "
            + "(only stores with time travel, such as Delta Lake or Iceberg, can)";

    /**
     * The first candidate that holds {@code ref} answers. One that does not hold it (an empty answer) passes to the next,
     * unless it holds the date ({@link DateCoverage#HELD}): a store that holds a date is authoritative for it, so an
     * entity it does not list then is not held and the read stops with {@code DRS-1001} naming it (DATA-12). One that
     * fails (throws) stops the read with {@code DRS-1003} naming it: another store's data is never shown in place of the
     * data a failing store holds. The error says why only when the source says so with an {@link UnreadableData} (an
     * unsupported codec, and what to do); other causes go to the log and Admin → Health. A read "as known at" an instant
     * stops with {@code DRS-1007} at a dated store without time travel that may hold the date (DATA-15).
     */
    private EntityDocument readFirst(EntityRef ref, List<SourcePlugin> candidates, AsOf asOf, AtomicReference<String> asking) {
        String heldBy = null;                                  // a union connector that holds the date and does not list ref
        for (SourcePlugin p : candidates) {
            if (heldBy != null && !registry.union(p.manifest().name())) {
                break;                                         // the union holds the date: stores behind it are not asked (DATA-12)
            }
            Optional<EntityDocument> d;
            boolean dated = p.manifest().capabilities().dated();
            String name = p.manifest().name();
            asking.set(name);
            DateCoverage coverage = coverage(p, ref.kind(), asOf);
            if (refusesKnownAt(p, asOf, coverage)) {
                throw new SourceFailure(ErrorCode.NO_TIME_TRAVEL, name, NO_VERSIONS,
                        name + " " + NO_VERSIONS + "; " + ref + " was asked for as known at " + asOf.knownAt(), null);
            }
            long t0 = System.nanoTime();
            try {
                d = dated ? p.fetch(ref, asOf) : p.fetch(ref);
            } catch (Exception e) {
                if (e instanceof com.ash.drishtiplatform.api.lifecycle.ComponentSuspended suspended) {
                    throw suspended;                               // a suspended connector says so in words (503 DRS-1037), never "failed"
                }
                stats.failed(name, System.nanoTime() - t0, e);
                String detail = UnreadableData.in(e).map(u -> ": " + u.getMessage()).orElse("");
                throw new SourceFailure(ErrorCode.SOURCE_FAILED, name, SourceFailure.reason(e, props.fetchTimeout()),
                        name + " failed reading " + ref + detail, e);
            }
            if (d.isPresent()) {
                stats.found(name, System.nanoTime() - t0);
                return named(d.get(), name);
            }
            stats.notHeld(name, System.nanoTime() - t0);
            if (coverage == DateCoverage.HELD && registry.union(name)) {
                heldBy = heldBy == null ? name : heldBy + ", " + name;   // another source system of the union may hold it
                continue;
            }
            if (coverage == DateCoverage.HELD) {
                throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, name + " holds " + ref.kind()
                        + (asOf.businessDate() == null ? "" : " for " + asOf.businessDate()) + " and does not list " + ref + notes(ref));
            }
        }
        if (heldBy != null) {
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, heldBy + " hold " + ref.kind()
                    + (asOf.businessDate() == null ? "" : " for " + asOf.businessDate()) + " and none lists " + ref);
        }
        String routed = routes.get(ref.kind());
        if (routed != null && registry.plugin(routed).isEmpty()) {
            List<String> standIns = registry.standIns(routed);
            if (!standIns.isEmpty()) {
                throw servedInstead(ref, routed, candidates);   // an internet connector that is off: its stand-ins were asked and do not hold it
            }
            if (candidates.isEmpty()) {
                throw noSource(ref.kind());             // the connector the pack routes this kind to is not there: say that, not just "nothing holds it"
            }
            // other connectors serve the kind and were asked (QA2-10): not found, naming them and the routed connector that is off
            var status = registry.connectorStatuses().get(routed);
            String off = status == null ? "is not configured" : "is " + status.state().toLowerCase(java.util.Locale.ROOT);
            throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no source holds " + ref + " (asked "
                    + String.join(", ", candidates.stream().map(p -> p.manifest().name()).toList()) + "; " + routed + ", which kind '"
                    + ref.kind() + "' is routed to, " + off + ")" + notes(ref));
        }
        // what was asked, where and for which date: an input kind's data comes from its source system, so the answer says what was not found
        throw new DrishtiException(ErrorCode.ENTITY_NOT_FOUND, "no source holds " + ref + (candidates.isEmpty() ? ""
                : " (asked " + String.join(", ", candidates.stream().map(p -> p.manifest().name()).toList())
                        + (asOf.businessDate() == null ? "" : " for " + asOf.businessDate()) + ")") + notes(ref));
    }

    /**
     * The "why not held" lines of the kind's connectors (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"), each after a space, appended to
     * DRS-1001: a running connector whose plugin implements {@link NotHeldNote} says its own (no right to look up, the service failed, an
     * unknown symbol); a connector of the kind that is not running says its file's {@code note.offline} (offline mode) or {@code note.off}
     * (any other state), with {@code {id}} and {@code {name}} (the id after its prefix) filled in. Empty when none has anything to say.
     */
    String notes(EntityRef ref) {
        StringBuilder out = new StringBuilder();
        for (SourcePlugin p : registry.plugins()) {
            SourcePlugin d = p instanceof ConnectorInstance ci ? ci.delegate() : p;
            if (d instanceof NotHeldNote n && p.manifest().serves(ref.kind())) {
                try {
                    n.whyNotHeld(ref.kind(), ref.id()).filter(x -> !x.isBlank()).ifPresent(x -> out.append(' ').append(x.strip()));
                } catch (RuntimeException e) {
                    // a note is a courtesy: one that fails adds nothing, and the read still says what it says
                }
            }
        }
        String name = ref.id().indexOf('-') > 0 ? ref.id().substring(ref.id().indexOf('-') + 1) : ref.id();
        registry.connectorStatuses().forEach((connector, st) -> {
            if (registry.plugin(connector).isPresent()) {
                return;
            }
            registry.applied(connector).ifPresent(c -> {
                if (c.kinds() == null || !c.kinds().contains(ref.kind()) || c.settings() == null) {
                    return;
                }
                String words = c.settings().get(OfflineMode.STATE.equals(st.state()) ? "note.offline" : "note.off");
                if (words != null && !words.isBlank()) {
                    out.append(' ').append(words.strip().replace("{id}", ref.id()).replace("{name}", name));
                }
            });
        });
        return out.toString();
    }

    /**
     * Not found, when the kind's routed connector reaches the internet and is off (disabled, or offline mode) and the other connectors
     * that serve the kind (such as a store built from a captured snapshot) were asked instead: that is where the data comes from, so the
     * answer is "they do not hold it", naming them, and when none of them has a table for the kind yet, saying so.
     */
    private DrishtiException servedInstead(EntityRef ref, String routed, List<SourcePlugin> asked) {
        String names = String.join(", ", asked.stream().map(p -> p.manifest().name()).toList());
        boolean noTable = asked.stream().allMatch(p -> {
            try {
                return p.manifest().capabilities().dated() && p.tableIdentity(ref.kind()).isEmpty();
            } catch (RuntimeException e) {
                return false;
            }
        });
        var status = registry.connectorStatuses().get(routed);
        String off = status != null && OfflineMode.STATE.equals(status.state()) ? "off (offline mode)" : "off";
        return new StandInNotHeld("no source holds " + ref + ": connector " + routed + " reaches the internet and is "
                + off + ", so kind '" + ref.kind() + "' is served by " + names + (noTable
                        ? ", which has no table for it yet (build it, for a pack's demo data with drishti.py lake demo)"
                        : ", which does not hold it") + notes(ref));
    }

    /**
     * Not found by the stand-ins of an internet connector that is off: the entity may well exist (a snapshot holds a few), so a link to it
     * is not "missing" (fetchAll leaves it out of the missing set), while a view of it still answers DRS-1001 naming the stand-ins.
     */
    static final class StandInNotHeld extends DrishtiException {
        StandInNotHeld(String message) {
            super(ErrorCode.ENTITY_NOT_FOUND, message);
        }
    }

    /** A document whose connector gave it no source name carries the connector's name, so a view never says "Source: , gen 0". */
    static EntityDocument named(EntityDocument doc, String connector) {
        var pv = doc.provenance();
        if (pv == null || (pv.source() != null && !pv.source().isBlank())) {
            return doc;
        }
        return new EntityDocument(doc.ref(), doc.data(), new com.ash.drishtiplatform.api.Provenance(connector, pv.generation(), pv.fetchedAt(), pv.live(), pv.businessDate()), doc.deleted());
    }

    private static Throwable translate(EntityRef ref, Throwable e, String source, Duration timeout) {
        Throwable t = e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
        if (t instanceof TimeoutException) {
            return new SourceFailure(ErrorCode.SOURCE_TIMEOUT, source, SourceFailure.reason(t, timeout), "timed out reading " + ref, t);
        }
        return t;
    }

    /** Reads several entities concurrently; entries that fail are absent from the result. */
    public Map<EntityRef, EntityDocument> fetchAll(Collection<EntityRef> refs, Duration budget) {
        return fetchAll(refs, budget, AsOf.LATEST);
    }

    public Map<EntityRef, EntityDocument> fetchAll(Collection<EntityRef> refs, Duration budget, AsOf asOf) {
        return fetchAll(refs, budget, asOf, new SourceFailures());
    }

    /**
     * Reads several entities concurrently; entries that are not held or fail are absent from the result, and the sources
     * that failed or timed out are added to {@code failures} with why.
     */
    public Map<EntityRef, EntityDocument> fetchAll(Collection<EntityRef> refs, Duration budget, AsOf asOf, SourceFailures failures) {
        return fetchAll(refs, budget, asOf, failures, new java.util.HashSet<>());
    }

    /**
     * As above, and the refs that no source holds (as opposed to a source that failed or timed out) are added to
     * {@code missing}, so a caller can say "not found" rather than "waiting for".
     */
    public Map<EntityRef, EntityDocument> fetchAll(Collection<EntityRef> refs, Duration budget, AsOf asOf, SourceFailures failures,
            java.util.Set<EntityRef> missing) {
        Map<EntityRef, CompletableFuture<EntityDocument>> futures = new LinkedHashMap<>();
        Fallback fb = fallback;
        Map<String, Duration> byKind = new java.util.HashMap<>();          // the peers' budget, asked once per kind
        refs.forEach(r -> futures.put(r, fetch(r, budget, asOf,
                fb == null ? budget : byKind.computeIfAbsent(r.kind(), k -> peerBudget(fb, r, asOf, budget)))));
        Map<EntityRef, EntityDocument> out = new LinkedHashMap<>();
        futures.forEach((r, f) -> {
            try {
                out.put(r, f.join());
            } catch (CompletionException | DrishtiException e) {
                // a missing link must not fail the caller; a failing source is reported to it
                Throwable t = e instanceof CompletionException && e.getCause() != null ? e.getCause() : e;
                if (t instanceof SourceFailure sf) {
                    failures.add(sf.source(), sf.reason());
                } else if (t instanceof DrishtiException de && de.errorCode() == ErrorCode.ENTITY_NOT_FOUND && !(t instanceof StandInNotHeld)) {
                    missing.add(r);
                }
            }
        });
        return out;
    }

    /**
     * How long one read of {@link #fetchAll} may take once it has gone on to the peers: the fallback's budget, never shorter than the local
     * one. The local sources keep the local budget: an entity held here, or a slow local source, is not waited for any longer.
     */
    private Duration peerBudget(Fallback fb, EntityRef ref, AsOf asOf, Duration budget) {
        try {
            Duration d = fb.budget(ref, asOf, budget);
            return d == null || d.compareTo(budget) < 0 ? budget : d;
        } catch (RuntimeException e) {
            return budget;
        }
    }

    /** What a search across sources found, and the sources that could not answer (source name to why). */
    public record Listing(List<EntityHit> hits, Map<String, String> failed) {}

    /** Searches every search-capable plugin in parallel; slow plugins are dropped after {@code budget}. */
    public List<EntityHit> search(String kind, String text, int limit, Duration budget) {
        return search(kind, text, limit, budget, AsOf.LATEST);
    }

    public List<EntityHit> search(String kind, String text, int limit, Duration budget, AsOf asOf) {
        return list(kind, text, limit, budget, asOf, new SourceFailures()).hits();
    }

    /**
     * As {@link #search}, for a type-ahead: the sources ready within {@code budget} answer, and when none of them has a hit yet (sources
     * still warming after a start, a cold cache) the search waits for the FIRST source that does, for at most {@code grace} more, so a list is
     * never empty only because the budget was shorter than the first read. A source that is slower than that is left out, as in {@link #search}.
     */
    public List<EntityHit> search(String kind, String text, int limit, Duration budget, Duration grace, AsOf asOf) {
        return list(kind, text, limit, budget, grace, asOf, new SourceFailures()).hits();
    }

    /**
     * Searches as {@link #search} does and says which sources could not answer: one that failed, one still searching
     * after {@code budget}, and one whose listing of the kind is incomplete ({@link SourcePlugin#listingProblem}) are
     * added to {@code failures} with why, so a caller that lists a kind (a structured search) reports its answer as
     * partial, and why, instead of exact and empty.
     */
    public Listing list(String kind, String text, int limit, Duration budget, AsOf asOf, SourceFailures failures) {
        return list(kind, text, limit, budget, Duration.ZERO, asOf, failures);
    }

    /** As {@link #list(String, String, int, Duration, AsOf, SourceFailures)}; with a {@code grace}, an answer with no hit waits for the first hit (see {@link #search(String, String, int, Duration, Duration, AsOf)}). */
    public Listing list(String kind, String text, int limit, Duration budget, Duration grace, AsOf asOf, SourceFailures failures) {
        List<CompletableFuture<List<EntityHit>>> parts = new ArrayList<>();
        List<String> names = new ArrayList<>();
        java.util.Set<String> asked = kind == null ? null : listed(kind, asOf, failures);
        String routed = kind == null ? null : routes.get(kind);
        if (routed != null && registry.plugin(routed).isEmpty() && registry.connectorStatuses().get(routed) != null
                && "FAILED".equals(registry.connectorStatuses().get(routed).state())) {
            failures.add(routed, noSource(kind).getMessage());  // a connector that could not start: the search says why, not "nothing"
        }
        for (SourcePlugin p : registry.plugins()) {
            if (p.manifest().capabilities().search() && (kind == null || p.manifest().serves(kind))) {
                boolean dated = p.manifest().capabilities().dated();
                String name = p.manifest().name();
                if (asked != null && !asked.contains(name)) {
                    continue;
                }
                boolean demo = samples(name);
                if (demo && ownLake(kind) != null) {
                    continue;                                   // demo and real never mix: the kind reads your lake
                }
                names.add(name);
                parts.add(CompletableFuture.supplyAsync(() -> {
                    List<EntityHit> found = dated ? p.search(kind, text, limit, asOf) : p.search(kind, text, limit);
                    List<EntityHit> hits = !demo || kind != null ? found
                            : found.stream().filter(h -> h.ref() == null || ownLake(h.ref().kind()) == null).toList();
                    if (kind != null) {
                        p.listingProblem(kind).ifPresent(why -> failures.add(name, why));
                    }
                    return hits;
                }, carrying()).exceptionally(e -> {
                    failures.add(name, SourceFailure.reason(e, budget));
                    return List.of();
                }));
            }
        }
        return new Listing(interleave(within(parts, names, budget, grace, failures), limit), failures.asMap());
    }

    /**
     * What the searches gave by {@code budget}; a search not finished then is left out and named in {@code failures}. When none of those
     * had a hit and one is still running, the first to finish with a hit is waited for, up to {@code grace} more (a warming source is slow
     * once, not empty): the answer is then that source's hits and those of the others that finished by then.
     */
    private static List<List<EntityHit>> within(List<CompletableFuture<List<EntityHit>>> parts, List<String> names, Duration budget, Duration grace,
            SourceFailures failures) {
        long start = System.nanoTime();
        long budgetEnd = start + budget.toNanos();
        waitUntil(parts, budgetEnd, false);
        boolean hit = parts.stream().anyMatch(f -> f.isDone() && !f.join().isEmpty());
        long end = budgetEnd;
        if (!hit && grace != null && !grace.isZero() && parts.stream().anyMatch(f -> !f.isDone())) {
            end = budgetEnd + grace.toNanos();
            waitUntil(parts, end, true);
        }
        List<List<EntityHit>> out = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            CompletableFuture<List<EntityHit>> f = parts.get(i);
            if (f.isDone()) {
                out.add(f.join());
            } else {
                failures.add(names.get(i), "did not answer within " + Duration.ofNanos(end - start).toMillis() + " ms");
                out.add(List.of());
            }
        }
        return out;
    }

    /** Blocks until every search is done, or (firstHit) one is done with a hit, or {@code deadline} (System.nanoTime) passes. */
    private static void waitUntil(List<CompletableFuture<List<EntityHit>>> parts, long deadline, boolean firstHit) {
        CompletableFuture<Object> gate = new CompletableFuture<>();
        if (firstHit) {
            parts.forEach(f -> f.thenAccept(hits -> {
                if (!hits.isEmpty()) {
                    gate.complete(null);
                }
            }));
        }
        CompletableFuture.allOf(parts.toArray(CompletableFuture[]::new)).whenComplete((v, e) -> gate.complete(null));
        long left = deadline - System.nanoTime();
        if (left > 0) {
            try {
                gate.get(left, TimeUnit.NANOSECONDS);
            } catch (java.util.concurrent.TimeoutException late) {
                // the time is up: what finished is taken
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (java.util.concurrent.ExecutionException e) {
                // the gate is only ever completed normally
            }
        }
    }

    /**
     * As {@link #list}, and in a cluster the entities the peers hold too (listed there for the caller), merged as one list of at most
     * {@code limit}, this node's first: what a listing that reads documents through {@link #fetchAll} needs (a map panel's countries).
     * A structured search does not use it: its controller scatters the whole search (CLUSTER_GUIDE.md › Drishti*net: many servers, one Drishti, section 8).
     */
    public Listing listAcross(String kind, int limit, Duration budget, AsOf asOf, SourceFailures failures) {
        Listing local = list(kind, "", limit, budget, asOf, failures);
        Fallback fb = fallback;
        if (fb == null) {
            return local;
        }
        List<EntityHit> theirs = fb.list(kind, limit, budget, asOf, failures);
        if (theirs.isEmpty()) {
            return local;
        }
        return new Listing(interleave(List.of(local.hits(), theirs), limit), failures.asMap());
    }

    /**
     * The hits of several sources as one list of at most {@code limit}: taken in turn, one from each source, so a union's source
     * systems all show in a short list (a type-ahead) instead of the first filling it; an entity two sources list counts once.
     */
    static List<EntityHit> interleave(List<List<EntityHit>> parts, int limit) {
        Map<EntityRef, EntityHit> merged = new LinkedHashMap<>();
        int longest = parts.stream().mapToInt(List::size).max().orElse(0);
        for (int i = 0; i < longest && merged.size() < limit; i++) {
            for (List<EntityHit> part : parts) {
                if (i < part.size()) {
                    merged.putIfAbsent(part.get(i).ref(), part.get(i));
                }
            }
        }
        return merged.values().stream().limit(limit).toList();
    }

    /**
     * The sources whose listing of the kind counts for {@code asOf}, as a read would ask them: in read order, up to and
     * including the first that holds the date (what it does not list then is not held, so the stores behind it are not
     * listed: a search agrees with the views, DATA-12). For a read "as known at" an instant, a dated source without time
     * travel that may hold the date is left out and added to {@code failures} (DATA-15).
     */
    private java.util.Set<String> listed(String kind, AsOf asOf, SourceFailures failures) {
        List<SourcePlugin> ordered = candidates(kind);
        // a source system whose table is not there (a site without that system, a lake not loaded) holds none and leaves the listing, as it
        // leaves the whole-kind read: it is no failure of the search. Kept only when every source would be left out (the search says why)
        List<SourcePlugin> holding = ordered.stream().filter(p -> !registry.union(p.manifest().name()) || !holdsNone(p, kind))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        if (!holding.isEmpty()) {
            ordered = holding;
        }
        readOrder(ordered, asOf);
        java.util.Set<String> out = new java.util.HashSet<>();
        boolean unionHeld = false;
        for (SourcePlugin p : ordered) {
            DateCoverage coverage = coverage(p, kind, asOf);
            boolean union = registry.union(p.manifest().name());
            if (unionHeld && !union) {
                break;                                     // the union holds the date: what is behind it is not listed
            }
            if (refusesKnownAt(p, asOf, coverage)) {
                failures.add(p.manifest().name(), NO_VERSIONS);
            } else {
                out.add(p.manifest().name());
            }
            if (coverage == DateCoverage.HELD) {
                if (!union) {
                    break;
                }
                unionHeld = true;                          // every source system of the union is listed
            }
        }
        return out;
    }

    /**
     * Every change of any entity of {@code kind} from the kind's live sources (its {@code live:} binding: Kafka, RabbitMQ, ActiveMQ), each
     * named after its connector: a live result set's deltas (docs/guides/USER_GUIDE.md). {@link Subscription#NONE} when nothing pushes
     * the kind (the result set then stays a snapshot).
     */
    public Subscription subscribeKind(String kind, java.util.function.Consumer<EntityDocument> listener) {
        List<Subscription> subs = new ArrayList<>();
        for (SourcePlugin p : candidates(kind)) {
            if (!p.manifest().capabilities().live()) {
                continue;
            }
            String name = p.manifest().name();
            Subscription s = p.subscribeKind(kind, d -> listener.accept(named(d, name)));
            if (s != null && s != Subscription.NONE) {
                subs.add(s);
            }
        }
        if (subs.isEmpty()) {
            return Subscription.NONE;
        }
        return () -> subs.forEach(Subscription::close);
    }

    /**
     * Subscribes to live updates from the first live plugin that holds {@code ref}. Returns
     * {@link Subscription#NONE} when no source can push it (the view then stays static).
     */
    public Subscription subscribe(EntityRef ref, java.util.function.Consumer<EntityDocument> listener) {
        DocumentLayer l = layer;
        if (l == DocumentLayer.NONE) {
            return subscribeSource(ref, listener);
        }
        // every tick carries what is laid over it; an applied change to the record reads it again and ticks it, also for a record
        // that no source streams (write-back's viewers, ADMIN_GUIDE.md › The design and its reasons, section 18.5)
        Subscription source = subscribeSource(ref, d -> listener.accept(l.apply(d, AsOf.LATEST)));
        Subscription edits = l.watch(ref, () -> fetch(ref).thenAccept(listener));
        if (source == Subscription.NONE && edits == Subscription.NONE) {
            return Subscription.NONE;
        }
        return () -> {
            source.close();
            edits.close();
        };
    }

    private Subscription subscribeSource(EntityRef ref, java.util.function.Consumer<EntityDocument> listener) {
        List<SourcePlugin> live = new ArrayList<>(candidates(ref.kind()).stream().filter(p -> p.manifest().capabilities().live()).toList());
        liveFirst(live);
        // ticks come from the source the view read: the first live source that holds the entity (a real stream before the
        // demo samples, as in fetch); one that holds nothing yet is used only when none does
        for (SourcePlugin p : live) {
            if (holds(p, ref)) {
                Subscription s = p.subscribe(ref, listener);
                if (s != Subscription.NONE) {
                    return s;
                }
            }
        }
        for (SourcePlugin p : live) {                 // a stream that keeps no state but ticks what a store serves
            if (pushes(p, ref)) {
                Subscription s = p.subscribe(ref, listener);
                if (s != Subscription.NONE) {
                    return s;
                }
            }
        }
        Fallback fb = fallback;
        if (fb != null) {                              // Drishti*net: held by no local source, so the peer that holds it streams it
            for (SourcePlugin p : fb.peers(ref, AsOf.LATEST)) {
                if (p.manifest().capabilities().live()) {
                    Subscription s = p.subscribe(ref, listener);
                    if (s != Subscription.NONE) {
                        return s;
                    }
                }
            }
        }
        for (SourcePlugin p : live) {
            Subscription s = p.subscribe(ref, listener);
            if (s != Subscription.NONE) {
                return s;
            }
        }
        return Subscription.NONE;
    }

    /**
     * The sources a whole-kind read takes the kind from: every union connector of the kind (each source system's own
     * entities), else the one a read would ask first.
     */
    private List<SourcePlugin> wholeKindSources(String kind, AsOf asOf) {
        List<SourcePlugin> candidates = candidates(kind);
        if (candidates.isEmpty()) {
            return List.of();
        }
        readOrder(candidates, asOf);
        // a source system whose table is not there (a site without that system) holds none and leaves the whole-kind read, as it leaves the columns
        List<SourcePlugin> union = candidates.stream().filter(p -> registry.union(p.manifest().name()) && !holdsNone(p, kind)).toList();
        return union.isEmpty() ? List.of(candidates.get(0)) : union;
    }

    /**
     * Refuses in words (DRS-1007) a whole-kind read "as known at" an instant when a source it would read keeps no earlier versions; nothing
     * when every such source answers it (Delta, Iceberg) or the read has no {@code knownAt}.
     */
    public void requireTimeTravel(String kind, AsOf asOf) {
        if (asOf.knownAt() == null) {
            return;
        }
        for (SourcePlugin p : wholeKindSources(kind, asOf)) {
            if (refusesKnownAt(p, asOf, coverage(p, kind, asOf))) {
                String name = p.manifest().name();
                throw new SourceFailure(ErrorCode.NO_TIME_TRAVEL, name, NO_VERSIONS,
                        name + " " + NO_VERSIONS + "; " + kind + " was asked for as known at " + asOf.knownAt(), null);
            }
        }
    }

    /**
     * Every document of the kind on the date, each source read in one pass ({@link SourcePlugin#documents}), one source
     * after the other on the caller's thread (a background job: it takes none of the read slots of single reads). False,
     * having given nothing, when the first source cannot read so; a later one that cannot is an {@link IllegalStateException}
     * (some documents were given: the caller starts again entity by entity).
     */
    public boolean documents(String kind, AsOf asOf, java.util.function.Consumer<EntityDocument> reader) {
        List<SourcePlugin> sources = wholeKindSources(kind, asOf);
        if (sources.isEmpty()) {
            return false;
        }
        // write-back's corrections, as on every read route: only the records that have one are laid over (one read of the kind's rows)
        DocumentLayer l = layer;
        Overrides laid = overrides(kind, null, asOf);
        java.util.function.Consumer<EntityDocument> sink = laid.isEmpty() ? reader
                : d -> reader.accept(d != null && laid.has(d.ref().id()) ? l.apply(d, asOf) : d);
        boolean given = false;
        for (SourcePlugin p : sources) {
            if (refusesKnownAt(p, asOf, coverage(p, kind, asOf))) {
                if (given) {
                    throw new IllegalStateException(p.manifest().name() + " " + NO_VERSIONS);
                }
                return false;
            }
            String name = p.manifest().name();
            boolean read;
            RuntimeException[] callers = {null};               // what the caller's own sink threw: passed on as it is, never the source failing
            try {
                read = p.documents(kind, asOf, d -> {
                    try {
                        sink.accept(named(d, name));
                    } catch (RuntimeException e) {
                        callers[0] = e;
                        throw e;
                    }
                });
            } catch (Exception e) {
                if (callers[0] != null) {
                    throw callers[0];
                }
                if (e instanceof DrishtiException refusal && !(e instanceof SourceFailure)) {
                    // the source refused in words (a computed kind with no inputs yet, busy protection's 503 with Retry-After): passed on as
                    // it is, never "failed reading every" with its reason lost (drill of 2026-11-15: bare POS and PORT on a server with no risk-measure data)
                    throw refusal;
                }
                throw new SourceFailure(ErrorCode.SOURCE_FAILED, name, SourceFailure.reason(e, props.fetchTimeout()),
                        name + " failed reading every " + kind + detailOf(e), e);
            }
            if (!read) {
                if (given) {
                    throw new IllegalStateException(name + " cannot read every " + kind + " in one pass");
                }
                return false;
            }
            given = true;
        }
        return true;
    }

    private static String detailOf(Exception e) {
        return UnreadableData.in(e).map(u -> ": " + u.getMessage()).orElse("");
    }

    /**
     * The version of the data the kind reads on the date, across the sources a whole-kind read takes it from (a load makes a
     * new one); empty when one of them cannot say.
     */
    /**
     * The kind's data files on a date when one source holds the whole kind and can hand them over (the pivot engine's direct lake route,
     * docs/architecture/ARCHITECTURE.md section 26.4); empty otherwise. Reads no data file. The files hold the source's values: the
     * consumer lays {@link #overrides} over them by key after the scan (the pivot does so in its SQL).
     */
    public Optional<com.ash.drishtiplatform.api.LakeFiles> lakeFiles(String kind, AsOf asOf) {
        List<SourcePlugin> sources = wholeKindSources(kind, asOf);
        if (sources.size() != 1) {
            return Optional.empty();
        }
        try {
            return sources.get(0).lakeFiles(kind, asOf);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    /** The rows a date of the kind holds, from its one source's metadata (no data read); empty when it cannot say. */
    public Optional<com.ash.drishtiplatform.api.RowEstimate> rowEstimate(String kind, java.time.LocalDate date) {
        List<SourcePlugin> sources = wholeKindSources(kind, date == null ? AsOf.LATEST : AsOf.of(date));
        if (sources.size() != 1) {
            return Optional.empty();
        }
        try {
            return sources.get(0).rowEstimate(kind, date);
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    public Optional<String> dataVersion(String kind, AsOf asOf) {
        List<SourcePlugin> sources = wholeKindSources(kind, asOf);
        if (sources.isEmpty()) {
            return Optional.empty();
        }
        StringBuilder out = new StringBuilder();
        for (SourcePlugin p : sources) {
            Optional<String> v;
            try {
                // a source that holds nothing of the kind (a table not created yet) has nothing to version: "none" until data arrives
                v = p.holdsNone(kind) ? Optional.of("none")
                        : asOf.live() || asOf.businessDate() == null ? p.dataVersion(kind) : p.dataVersion(kind, asOf.businessDate());
            } catch (RuntimeException e) {
                return Optional.empty();
            }
            if (v.isEmpty()) {
                return Optional.empty();
            }
            out.append(out.isEmpty() ? "" : "|").append(p.manifest().name()).append('=').append(v.get());
        }
        String edits = editRevision(kind);
        if ("?".equals(edits)) {
            return Optional.empty();                          // the corrections cannot be read: no version, so nothing cached is trusted
        }
        if (!edits.isEmpty()) {
            out.append("|edits=").append(edits);             // an applied or withdrawn correction is a new version of the data read
        }
        return Optional.of(out.toString());
    }

    /**
     * The kind's entities with these paths as columns, from the source a read of the kind would ask first, when it keeps
     * them as columns; empty otherwise (the caller then reads documents). Within {@code budget}.
     */
    public Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, java.util.Collection<String> paths, AsOf asOf, Duration budget) {
        return columns(kind, paths, asOf, budget, new SourceFailures());
    }

    /**
     * {@link #columns(String, java.util.Collection, AsOf, Duration)}, adding a source that failed to {@code failures} (one
     * that is only slow is not: documents are read instead, which may still answer exactly).
     */
    public Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, java.util.Collection<String> paths, AsOf asOf, Duration budget,
            SourceFailures failures) {
        Optional<com.ash.drishtiplatform.api.ColumnSet> got = columnsRead(kind, paths, asOf, budget, failures);
        if (got.isEmpty()) {
            return got;
        }
        Overrides laid = overrides(kind, paths, asOf);       // write-back's corrections, patched cell by cell (the set stays columnar)
        return laid.isEmpty() ? got : Optional.of(laid.patch(got.get()));
    }

    private Optional<com.ash.drishtiplatform.api.ColumnSet> columnsRead(String kind, java.util.Collection<String> paths, AsOf asOf, Duration budget,
            SourceFailures failures) {
        List<SourcePlugin> candidates = candidates(kind);
        if (candidates.isEmpty()) {
            return Optional.empty();
        }
        readOrder(candidates, asOf);
        // sources that keep the paths as columns, in read order (a store of record such as a Delta table or an Aerospike
        // set); sources that only hold documents (samples, a stream of today's changes) are not asked. A source that does
        // not hold the date (recent history in Aerospike, years in Delta) answers empty and the next one is asked; one that
        // holds it is authoritative (DATA-12): without the paths as columns, documents are read rather than the columns of
        // a store behind it. A read "as known at" an instant is not put to a dated source without time travel (DATA-15).
        long deadline = System.nanoTime() + budget.toNanos();
        for (SourcePlugin p : candidates) {
            DateCoverage coverage = coverage(p, kind, asOf);
            if (refusesKnownAt(p, asOf, coverage)) {
                failures.add(p.manifest().name(), NO_VERSIONS);
                return Optional.empty();
            }
            if (!p.columnar(kind).containsAll(paths)) {
                if (coverage == DateCoverage.HELD) {
                    return Optional.empty();
                }
                continue;
            }
            long left = deadline - System.nanoTime();
            if (left <= 0) {
                return Optional.empty();
            }
            if (registry.union(p.manifest().name())) {
                return unionColumns(kind, paths, asOf, candidates, left, failures);
            }
            try {
                Optional<com.ash.drishtiplatform.api.ColumnSet> got = CompletableFuture.supplyAsync(() -> {
                    try {
                        return p.columns(kind, paths, asOf);
                    } catch (Exception e) {
                        throw new CompletionException(e);
                    }
                }, carrying()).orTimeout(left, TimeUnit.NANOSECONDS).join();
                if (got.isPresent()) {
                    if (got.get().incomplete() != null) {
                        failures.add(p.manifest().name(), got.get().incomplete());   // some entities are missing: partial, and why
                    }
                    return got;
                }
            } catch (CompletionException e) {
                if (!(e.getCause() instanceof TimeoutException)) {
                    failures.add(p.manifest().name(), SourceFailure.reason(e, budget));
                }
                return Optional.empty();                       // too slow or failed: documents are read instead
            }
        }
        return Optional.empty();
    }

    /**
     * The columns of every union connector of the kind, read concurrently and put one after the other (each source system's rows,
     * ids unique across them). A member that holds nothing of the kind (no table for it yet, such as a source system not loaded) adds
     * no rows and is left out: documents would find none there either, and reading thousands of them one by one from the other members
     * instead took a minute (a risk measure date's load, its maturity check). Empty, so documents are read instead, when a member that holds
     * some does not keep the paths as columns, fails or is too slow; a failure is added to {@code failures}.
     */
    private Optional<com.ash.drishtiplatform.api.ColumnSet> unionColumns(String kind, java.util.Collection<String> paths, AsOf asOf, List<SourcePlugin> candidates,
            long leftNanos, SourceFailures failures) {
        List<SourcePlugin> union = candidates.stream().filter(p -> registry.union(p.manifest().name()) && !holdsNone(p, kind)).toList();
        if (union.isEmpty() || union.stream().anyMatch(p -> !p.columnar(kind).containsAll(paths))) {
            return Optional.empty();
        }
        List<CompletableFuture<Optional<com.ash.drishtiplatform.api.ColumnSet>>> parts = union.stream().map(p -> CompletableFuture.supplyAsync(() -> {
            try {
                return p.columns(kind, paths, asOf);
            } catch (Exception e) {
                throw new CompletionException(e);
            }
        }, carrying()).orTimeout(leftNanos, TimeUnit.NANOSECONDS)).toList();
        List<com.ash.drishtiplatform.api.ColumnSet> sets = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            try {
                parts.get(i).join().ifPresent(sets::add);
            } catch (CompletionException e) {
                if (!(e.getCause() instanceof TimeoutException)) {
                    failures.add(union.get(i).manifest().name(), SourceFailure.reason(e, Duration.ofNanos(leftNanos)));
                }
                return Optional.empty();
            }
        }
        sets.stream().filter(c -> c.incomplete() != null).forEach(c -> failures.add(kind, c.incomplete()));
        return sets.isEmpty() ? Optional.empty() : Optional.of(com.ash.drishtiplatform.api.ColumnSet.concat(sets));
    }

    /** True when {@code p} says it holds nothing of the kind; a source that cannot tell may hold some. */
    private static boolean holdsNone(SourcePlugin p, String kind) {
        try {
            return p.holdsNone(kind);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The newest business date any source of the kind holds (empty when none can say). */
    /**
     * The first and last business dates on which {@code ref} has data between {@code from} and {@code to}, from the local dated sources
     * that can list an entity's days cheaply ({@link SourcePlugin#days}); empty when none of them can say or none holds a day (QA1-11).
     */
    public Optional<java.time.LocalDate[]> daysHeld(EntityRef ref, java.time.LocalDate from, java.time.LocalDate to) {
        java.time.LocalDate first = null;
        java.time.LocalDate last = null;
        for (SourcePlugin p : candidates(ref.kind())) {
            if (!p.manifest().capabilities().dated()) {
                continue;
            }
            try {
                Optional<java.util.NavigableSet<java.time.LocalDate>> d = p.days(ref, from, to);
                if (d.isPresent() && !d.get().isEmpty()) {
                    first = first == null || d.get().first().isBefore(first) ? d.get().first() : first;
                    last = last == null || d.get().last().isAfter(last) ? d.get().last() : last;
                }
            } catch (RuntimeException e) {
                // a source that cannot say does not stop the others
            }
        }
        return first == null ? Optional.empty() : Optional.of(new java.time.LocalDate[] {first, last});
    }

    /** The newest business date any source holds for any kind it names (what the default business date follows), or empty when none can say. */
    public Optional<java.time.LocalDate> latestHeld() {
        java.time.LocalDate out = null;
        for (String kind : declaredKinds()) {
            java.time.LocalDate d = latestDate(kind).orElse(null);
            if (d != null && (out == null || d.isAfter(out))) {
                out = d;
            }
        }
        return Optional.ofNullable(out);
    }

    public Optional<java.time.LocalDate> latestDate(String kind) {
        Optional<java.time.LocalDate> out = Optional.empty();
        for (SourcePlugin p : candidates(kind)) {
            try {
                Optional<java.time.LocalDate> d = p.latestDate(kind);
                if (d.isPresent() && (out.isEmpty() || d.get().isAfter(out.get()))) {
                    out = d;
                }
            } catch (RuntimeException e) {
                // a source that cannot say does not stop the others
            }
        }
        return out;
    }

    /** Every business date the kind's sources hold (their union), or empty when none can say without reading data. */
    public Optional<java.util.NavigableSet<java.time.LocalDate>> heldDates(String kind) {
        java.util.TreeSet<java.time.LocalDate> out = null;
        for (SourcePlugin p : candidates(kind)) {
            try {
                Optional<java.util.NavigableSet<java.time.LocalDate>> d = p.heldDates(kind);
                if (d.isPresent()) {
                    if (out == null) {
                        out = new java.util.TreeSet<>();
                    }
                    out.addAll(d.get());
                }
            } catch (RuntimeException e) {
                // a source that cannot say does not stop the others
            }
        }
        return Optional.ofNullable(out);
    }

    /** A date found out once ({@link #holds}): whether the kind holds it, at the data version it was found at. */
    private record Found(String version, boolean holds) {}

    private final java.util.concurrent.ConcurrentHashMap<String, Found> found = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Whether the kind's sources hold {@code date}: from the dates they keep ({@link #heldDates}) when they can say; when they cannot, found
     * out ONCE (the date's row count from metadata, else one entity listed) and kept for the data version it was found at, so a date
     * nobody holds is never asked of an engine again until the data moves. Unknown is never "held": a caller asks only what is there.
     * Firm-level (the data, never a person's view of it).
     */
    public boolean holds(String kind, java.time.LocalDate date) {
        if (kind == null || date == null) {
            return false;
        }
        Optional<java.util.NavigableSet<java.time.LocalDate>> held = heldDates(kind);
        if (held.isPresent()) {
            return held.get().contains(date);
        }
        String version = dataVersion(kind, AsOf.of(date)).orElse(null);
        String key = kind + "@" + date;
        Found f = found.get(key);
        if (f != null && f.version().equals(version)) {
            return f.holds();
        }
        boolean holds;
        Optional<com.ash.drishtiplatform.api.RowEstimate> rows = rowEstimate(kind, date);
        if (rows.isPresent()) {
            holds = rows.get().rows() > 0;
        } else {
            holds = !list(kind, null, 1, fetchTimeout(), AsOf.of(date), new SourceFailures()).hits().isEmpty();
        }
        if (version != null) {                                      // an unversioned source is found out again (two contents could share it)
            if (found.size() > 4096) {
                found.clear();
            }
            found.put(key, new Found(version, holds));
        }
        return holds;
    }

    /**
     * A source of a kind that answers a date from an earlier one: its own newest business date on or before the date asked is older
     * ({@code answered}; null when it holds none on or before it). A date with no data is never answered silently from an older one: the
     * pages and APIs say each of these, per source (each trading system's connector), with the date that actually answered.
     *
     * @param connector the source's name (trade-endur, risk-store ...)
     * @param asked     the business date asked (a read of the latest: the newest any source of the kind holds)
     * @param answered  the date this source's rows are of, or null when it holds nothing on or before {@code asked}
     */
    public record Carried(String connector, java.time.LocalDate asked, java.time.LocalDate answered) {

        /** In words: {@code trade-endur: no load for 2026-07-13, showing 2026-07-10}. */
        public String text() {
            return connector + ": no load for " + asked + (answered == null ? ", no earlier date either" : ", showing " + answered);
        }
    }

    /**
     * The sources of {@code kind} that answer {@code date} (null: the latest) from an earlier date, in read order; empty when every source
     * holds the date (or none can say cheaply, {@link SourcePlugin#heldDates}). Reads no data.
     */
    public List<Carried> carried(String kind, java.time.LocalDate date) {
        Map<String, java.util.NavigableSet<java.time.LocalDate>> held = new LinkedHashMap<>();
        List<SourcePlugin> sources = candidates(kind);
        // the sources that answer together: a union's connectors (one per trading system); else the first that holds dates, as a read asks
        boolean union = sources.stream().anyMatch(p -> registry.union(p.manifest().name()));
        for (SourcePlugin p : sources) {
            if (union ? !registry.union(p.manifest().name()) : !held.isEmpty()) {
                continue;
            }
            try {
                p.heldDates(kind).filter(s -> !s.isEmpty()).ifPresent(s -> held.put(p.manifest().name(), s));
            } catch (RuntimeException e) {
                // a source that cannot say is not named
            }
        }
        java.time.LocalDate asked = date;
        if (asked == null) {
            asked = held.values().stream().map(java.util.NavigableSet::last).max(java.util.Comparator.naturalOrder()).orElse(null);
        }
        List<Carried> out = new ArrayList<>();
        if (asked == null) {
            return out;
        }
        for (Map.Entry<String, java.util.NavigableSet<java.time.LocalDate>> e : held.entrySet()) {
            java.time.LocalDate d = e.getValue().floor(asked);
            if (d == null || d.isBefore(asked)) {
                out.add(new Carried(e.getKey(), asked, d));
            }
        }
        return out;
    }

    /**
     * A date's vector column of the kind (a P&amp;L vector per trade, VAR_GUIDE.md section 29.3) with some text columns, streamed to
     * {@code sink} by the first source in routing order that keeps the column as a vector; false when none does.
     */
    public boolean vectors(String kind, String column, List<String> texts, AsOf asOf, com.ash.drishtiplatform.api.VectorSink sink) throws Exception {
        return vectors(kind, column, texts, asOf, null, sink);
    }

    /**
     * The same, for the rows whose key is in {@code range} (a shard of a risk measure, DATA_ARCHITECTURE.md section 13; null: the whole date): the source may skip the
     * files its statistics show hold none; the caller checks every row it is given.
     */
    public boolean vectors(String kind, String column, List<String> texts, AsOf asOf, com.ash.drishtiplatform.api.KeyRange range,
            com.ash.drishtiplatform.api.VectorSink given) throws Exception {
        // write-back's corrections of the text columns (a corrected book or desk), patched row by row; engines compute on corrected values
        Overrides laid = overrides(kind, texts, asOf);
        com.ash.drishtiplatform.api.VectorSink sink = laid.isEmpty() ? given
                : (id, values, length, t) -> given.row(id, values, length, laid.patchTexts(id, texts, t));
        for (SourcePlugin p : candidates(kind)) {
            if (p.vectorColumns(kind).contains(column)
                    && (range == null ? p.vectors(kind, column, texts, asOf, sink) : p.vectors(kind, column, texts, asOf, range, sink))) {
                return true;
            }
        }
        return false;
    }

    /**
     * One date of the kind as the engine API's views ({@link com.ash.drishtiplatform.api.BulkRead}: columns and vector columns, mapped on a hot
     * date) from the first source in routing order that answers; the reader closes it. Empty when none does. The views hold the source's
     * values: the reader lays {@link #overrides} over them by key.
     */
    public Optional<com.ash.drishtiplatform.api.BulkRead> bulk(com.ash.drishtiplatform.api.BulkRequest request) throws Exception {
        for (SourcePlugin p : candidates(request.kind())) {
            Optional<com.ash.drishtiplatform.api.BulkRead> b = p.bulk(request);
            if (b.isPresent()) {
                return b;
            }
        }
        return Optional.empty();
    }

    /**
     * The hot file of the request's date; the reader closes it. The sources are asked in the order of {@link #columns}, and by its
     * rule the source that holds the date is authoritative: when it has no file to give (its connector shapes what it reads, or is
     * switched off), the answer is empty rather than the file of a store behind it. A union kind is several stores, not one file.
     */
    public Optional<com.ash.drishtiplatform.api.HotFile> hotFile(com.ash.drishtiplatform.api.BulkRequest request) throws Exception {
        return fromTheHolder(request.kind(), request.asOf(), p -> p.hotFile(request));
    }

    /** True when {@link #hotFile} of the date has a file already built to give; asking builds and warms nothing. */
    public boolean hotReady(String kind, AsOf asOf) throws Exception {
        return fromTheHolder(kind, asOf, p -> p.hotReady(kind, asOf) ? Optional.of(true) : Optional.empty()).isPresent();
    }

    private interface Ask<T> {
        Optional<T> of(SourcePlugin source) throws Exception;
    }

    private <T> Optional<T> fromTheHolder(String kind, AsOf at, Ask<T> ask) throws Exception {
        AsOf asOf = at == null ? AsOf.LATEST : at;
        List<SourcePlugin> candidates = candidates(kind);
        readOrder(candidates, asOf);
        for (SourcePlugin p : candidates) {
            DateCoverage coverage = coverage(p, kind, asOf);
            if (refusesKnownAt(p, asOf, coverage) || registry.union(p.manifest().name())) {
                return Optional.empty();
            }
            Optional<T> got = ask.of(p);
            if (got.isPresent() || coverage == DateCoverage.HELD) {
                return got;
            }
        }
        return Optional.empty();
    }

    /**
     * Column batches of the kind over a date range from the first source in routing order that answers as columns (ARCHITECTURE.md §28 6.1).
     * The batches hold the source's values: the reader lays {@link #overrides} over each row by its id, and pushes no filter on a corrected field.
     */
    public Optional<com.ash.drishtiplatform.api.ArrowScan> scan(com.ash.drishtiplatform.api.ScanRequest request) throws Exception {
        for (SourcePlugin p : candidates(request.kind())) {
            Optional<com.ash.drishtiplatform.api.ArrowScan> s = p.scan(request);
            if (s.isPresent()) {
                return s;
            }
        }
        return Optional.empty();
    }

    /** The paths a source of the kind keeps as columns (the first that keeps any). */
    public java.util.Set<String> columnar(String kind) {
        return candidates(kind).stream().map(p -> p.columnar(kind)).filter(s -> !s.isEmpty()).findFirst().orElse(java.util.Set.of());
    }

    /** How fresh the named source's data is (see {@link SourceRegistry#freshness}). */
    public SourceRegistry.Freshness freshness(String source) {
        return registry.freshness(source);
    }

    /**
     * How fresh a document of this kind is: the source it names when that is a connector, else the connector the kind
     * is routed to first (documents may carry their system of record's name rather than the connector's).
     */
    public SourceRegistry.Freshness freshness(String kind, String source) {
        SourceRegistry.Freshness named = registry.freshness(source);
        if (named.lastUpdate() != null || named.staleAfter() != null) {
            return named;
        }
        List<SourcePlugin> routed = candidates(kind);
        liveFirst(routed);
        return routed.isEmpty() ? named : registry.freshness(routed.get(0).manifest().name());
    }

    /** The connector behind a document of this kind from this source: the one the source names, else the kind's first route. */
    public Optional<SourcePlugin> connectorOf(String kind, String source) {
        Optional<SourcePlugin> named = registry.connector(source);
        if (named.isPresent()) {
            return named;
        }
        List<SourcePlugin> routed = candidates(kind);
        liveFirst(routed);
        return routed.stream().findFirst();
    }

    /**
     * What some source that serves {@code kind} says of its field (a derived kind's formula), for callers that know no
     * provenance (pack lint): the first source in routing order that has a note.
     */
    public Optional<SourcePlugin.FieldNote> describeField(String kind, String field) {
        for (SourcePlugin p : candidates(kind)) {
            Optional<SourcePlugin.FieldNote> n = p.describeField(kind, field);
            if (n.isPresent()) {
                return n;
            }
        }
        return Optional.empty();
    }

    /** Live: sources that stream first, so the view ticks; among them a real stream (Kafka) before the default route. */
    private void liveFirst(List<SourcePlugin> candidates) {
        String fallback = props.defaultRoute();
        candidates.sort(java.util.Comparator.<SourcePlugin, Boolean>comparing(p -> !p.manifest().capabilities().live())
                .thenComparing(p -> p.manifest().capabilities().live() && p.manifest().name().equals(fallback)));
    }

    /**
     * True when some live source pushes updates for {@code ref} although another answers its reads (a Kafka connector
     * in ticks mode behind a lake): the view is live even though the document that answered is not.
     */
    public boolean pushes(EntityRef ref) {
        return candidates(ref.kind()).stream().anyMatch(p -> p.manifest().capabilities().live() && pushes(p, ref));
    }

    private static boolean pushes(SourcePlugin p, EntityRef ref) {
        try {
            return p.pushes(ref);
        } catch (RuntimeException e) {
            return false;
        }
    }

    private static boolean holds(SourcePlugin p, EntityRef ref) {
        try {
            return p.fetch(ref).isPresent();          // live sources answer from memory or their own store
        } catch (Exception e) {
            return false;
        }
    }

    public List<EntityRef> reverse(EntityRef target, String kind) {
        return reverse(target, kind, AsOf.LATEST);
    }

    public List<EntityRef> reverse(EntityRef target, String kind, AsOf asOf) {
        java.util.LinkedHashSet<EntityRef> out = new java.util.LinkedHashSet<>();     // tens of thousands of referrers: a set, not a list
        for (SourcePlugin p : registry.plugins()) {
            if (p.manifest().capabilities().reverseLookup()) {
                out.addAll(p.manifest().capabilities().dated() ? p.reverse(target, kind, asOf) : p.reverse(target, kind));
            }
        }
        return List.copyOf(out);
    }
}
