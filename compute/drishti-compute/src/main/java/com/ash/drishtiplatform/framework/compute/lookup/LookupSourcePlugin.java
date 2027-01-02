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
package com.ash.drishtiplatform.framework.compute.lookup;

import com.ash.drishtiplatform.api.AsOf;
import com.ash.drishtiplatform.api.DataNode;
import com.ash.drishtiplatform.api.EntityDocument;
import com.ash.drishtiplatform.api.EntityRef;
import com.ash.drishtiplatform.api.PluginManifest;
import com.ash.drishtiplatform.api.PluginNotConfigured;
import com.ash.drishtiplatform.api.Provenance;
import com.ash.drishtiplatform.api.SourceCapabilities;
import com.ash.drishtiplatform.api.SourceContext;
import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.api.compute.Viewer;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.framework.common.support.NotHeldNote;
import com.ash.drishtiplatform.framework.compute.functions.WebGet;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The {@code lookup} connector plugin (docs/guides/WORLD_DATA_GUIDE.md, "Live lookup"; kernel, generic: it knows nothing of news). In the read
 * chain of its kinds it answers from what earlier lookups fetched, never from the web: memory first, then its own cache table in a lake
 * (read through the server's routing, the cache kinds {@code cache-kind.<kind>}), fresh for {@code fresh.<kind>}, older served marked
 * {@code STALE} with its age (never past {@code stale-max.<kind>}), else empty so the next store (a snapshot) answers. A read never throws.
 *
 * <p>The web is reached only by an explicit {@link #lookup} of ONE id by a person holding {@link LookupHost#PERMISSION}: its pack function
 * ({@code function}) runs as the pack's own code in a compute pool and fetches through the host's {@code host/web-get@1}, which holds this
 * connector's allow-list ({@code hosts.<source>}) and limits ({@code rate.<source>.*}). One fetch per id at a time (others asking that id
 * wait on it), the whole lookup within {@code budget}; the answer goes into memory and, written behind, into the cache table. Never search,
 * lists, BI, badges, engines, exports, peers or an assistant's tool call: only that action fetches.
 *
 * <p>Three switches keep it off: offline mode (the plugin is in {@code drishti.offline.plugins}), the connector's {@code enabled}, and
 * {@code internal-ok} (the terms acknowledgement: without it the connector does not start, and says why).
 */
public final class LookupSourcePlugin implements SourcePlugin, NotHeldNote {

    public static final String NAME = "lookup";
    private static final Logger LOG = LoggerFactory.getLogger(LookupSourcePlugin.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {};

    /** What the connector does for one kind. */
    record KindConf(String kind, String source, String cacheKind, String cacheDomain, String cacheTable, Duration fresh, Duration staleMax) {
    }

    /** What a lookup answered: ok (with the document), unknown, refused, failed or off, and the words for a person. */
    public record Outcome(String status, Map<String, Object> doc, String words, boolean fetched) {
        public boolean ok() {
            return "ok".equals(status);
        }
    }

    private final LookupHub hub;
    private final Clock clock;
    private volatile String name = NAME;
    private volatile String function;
    private volatile String pack;
    private volatile String cacheLake;
    private volatile Map<String, KindConf> kinds = Map.of();
    private volatile Duration budget = Duration.ofSeconds(8);
    private volatile int perUserMinute = 10;
    private volatile int maxInflight = 4;
    private volatile java.util.concurrent.Semaphore running = new java.util.concurrent.Semaphore(4);
    private volatile Duration flushEvery = Duration.ofSeconds(30);
    private volatile int flushRows = 50;
    private volatile String sourceSettings = "{}";
    private volatile List<WebGet.Source> sources = List.of();
    private volatile Map<String, String> sourceAddresses = Map.of();
    private volatile LookupCache cache;
    private volatile SourceContext context;
    private volatile ScheduledFuture<?> flusher;
    private volatile boolean closed;
    private final Map<String, CompletableFuture<Outcome>> inFlight = new ConcurrentHashMap<>();
    private final Map<String, ArrayDeque<Instant>> perUser = new ConcurrentHashMap<>();
    private final ExecutorService fetches = Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("lookup-", 0).factory());
    private final java.util.concurrent.atomic.AtomicLong lookups = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong fetched = new java.util.concurrent.atomic.AtomicLong();

    public LookupSourcePlugin() {
        this(LookupHub.get(), Clock.systemUTC());
    }

    LookupSourcePlugin(LookupHub hub, Clock clock) {
        this.hub = hub;
        this.clock = clock;
    }

    public String name() {
        return name;
    }

    /** Whether this connector looks {@code kind} up. */
    public boolean looksUp(String kind) {
        return kinds.containsKey(kind);
    }

    @Override
    public PluginManifest manifest() {
        return new PluginManifest(NAME, "1.0", kinds.keySet(), SourceCapabilities.FETCH_ONLY);
    }

    @Override
    public void start(SourceContext ctx) {
        name = ctx.setting("source-name", NAME);
        if (!truthy(ctx.settings().get("internal-ok"))) {                // required: no default here
            throw new PluginNotConfigured("connector " + name + " does not start: live lookup sends the names people type to outside services whose "
                    + "terms forbid redistribution, so a site turns it on only with the terms acknowledgement (internal-ok: "
                    + "DRISHTI_NEWS_LOOKUP_INTERNAL_OK=true) beside enabled (DRISHTI_NEWS_LOOKUP_ENABLED=true)");
        }
        String fn = java.util.Objects.requireNonNullElse(ctx.settings().get("function"), "").strip();
        int slash = fn.indexOf('/');
        if (slash <= 0) {
            throw new PluginNotConfigured("connector " + name + ": function names the pack function that looks one id up (<pack>/<name>@<version>), not '" + fn + "'");
        }
        function = fn;
        pack = fn.substring(0, slash);
        cacheLake = java.util.Objects.requireNonNullElse(ctx.settings().get("cache-lake"), "").strip();
        if (cacheLake.isEmpty()) {
            throw new PluginNotConfigured("connector " + name + ": cache-lake names the lake its cache tables are in");
        }
        Map<String, KindConf> ks = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : new TreeMap<>(ctx.settings()).entrySet()) {
            if (!e.getKey().startsWith("cache-kind.") || e.getValue() == null || e.getValue().isBlank()) {
                continue;
            }
            String kind = e.getKey().substring("cache-kind.".length());
            String table = ctx.setting("cache-table." + kind, "");
            int dot = table.indexOf('.');
            if (dot <= 0) {
                throw new PluginNotConfigured("connector " + name + ": cache-table." + kind + " names the cache table as <domain>.<kind> of " + cacheLake);
            }
            String source = ctx.setting("source." + kind, kind);
            ks.put(kind, new KindConf(kind, source, e.getValue().strip(), table.substring(0, dot), table.substring(dot + 1),
                    duration(ctx.setting("fresh." + kind, "10m")), duration(ctx.setting("stale-max." + kind, ctx.setting("keep", "7d")))));
        }
        if (ks.isEmpty()) {
            throw new PluginNotConfigured("connector " + name + " looks nothing up: name each kind's cache kind (cache-kind.<kind>) and table (cache-table.<kind>)");
        }
        kinds = Map.copyOf(ks);
        budget = duration(ctx.setting("budget", "8s"));
        int max = Integer.parseInt(ctx.setting("max-inflight", "4"));
        if (max < 1) {
            throw new PluginNotConfigured("connector " + name + ": max-inflight is the number of fetches this node runs at once, at least 1, not " + max);
        }
        maxInflight = max;
        running = new java.util.concurrent.Semaphore(max);
        perUserMinute = Integer.parseInt(ctx.setting("rate.per-user-minute", "10"));
        flushEvery = duration(ctx.setting("write.every", "30s"));
        flushRows = Integer.parseInt(ctx.setting("write.rows", "50"));
        cache = new LookupCache(Integer.parseInt(ctx.setting("memory-size", "500")), duration(ctx.setting("not-found", "10m")), clock);
        Set<String> sourceNames = new LinkedHashSet<>();
        ks.values().forEach(k -> sourceNames.add(k.source()));
        Map<String, Map<String, String>> pySettings = new TreeMap<>();
        Map<String, String> addresses = new LinkedHashMap<>();
        List<WebGet.Source> srcs = new ArrayList<>();
        for (String s : sourceNames) {
            Map<String, String> own = new TreeMap<>();
            ctx.settings().forEach((k, v) -> {
                if (k.startsWith(s + ".") && v != null) {
                    own.put(k.substring(s.length() + 1), v);
                }
            });
            pySettings.put(s, own);
            String base = own.getOrDefault("base-url", "");
            addresses.put(s, base);
            Set<String> hosts = new LinkedHashSet<>();
            String listed = ctx.setting("hosts." + s, "");
            if (!listed.isBlank()) {
                for (String h : listed.split(",")) {
                    if (!h.isBlank()) {
                        hosts.add(h.strip());
                    }
                }
            } else if (hostOf(base) != null) {
                hosts.add(hostOf(base));
            }
            srcs.add(new WebGet.Source(s, hosts, Integer.parseInt(ctx.setting("rate." + s + ".per-minute", "20")),
                    Integer.parseInt(ctx.setting("rate." + s + ".per-day", "1000")), Long.parseLong(ctx.setting("max-bytes." + s, "1048576"))));
        }
        try {
            sourceSettings = JSON.writeValueAsString(pySettings);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
        sources = List.copyOf(srcs);
        sourceAddresses = Map.copyOf(addresses);
        context = ctx;
        closed = false;
        web();
        hub.register(this);
        long every = Math.max(1, flushEvery.toMillis());
        flusher = ctx.scheduler().scheduleWithFixedDelay(this::flushQuietly, every, every, TimeUnit.MILLISECONDS);
        LOG.info("connector {}: live lookup of {} through {} (sources {}; allow-list {})", name, kinds.keySet(), function, sourceNames,
                sources.stream().flatMap(x -> x.hosts().stream()).toList());
    }

    // ------------------------------------------------------------------------------------------------ reads: never the web, never a throw

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref) {
        return fetch(ref, AsOf.LATEST);
    }

    @Override
    public Optional<EntityDocument> fetch(EntityRef ref, AsOf asOf) {
        KindConf k = kinds.get(ref.kind());
        LookupCache c = cache;
        if (k == null || c == null || asOf != null && (asOf.businessDate() != null && !asOf.businessDate().equals(today()) || asOf.knownAt() != null)) {
            return Optional.empty();                                    // a past date or "as known at": the stores that keep history answer
        }
        try {
            Optional<LookupCache.Held> h = c.get(k.kind(), ref.id());
            if (h.isPresent()) {
                c.hits.incrementAndGet();
            } else {
                h = fromLake(k, ref.id());
                if (h.isPresent()) {
                    c.lakeHits.incrementAndGet();
                    c.put(k.kind(), ref.id(), h.get());
                } else {
                    c.misses.incrementAndGet();
                }
            }
            return h.flatMap(x -> served(k, ref, x));
        } catch (RuntimeException e) {
            LOG.debug("connector {}: read of {} answered empty ({})", name, ref, e.toString());
            return Optional.empty();
        }
    }

    /** The held document as served: fresh as it is, older marked STALE with its age, past stale-max not at all. */
    private Optional<EntityDocument> served(KindConf k, EntityRef ref, LookupCache.Held h) {
        Duration age = Duration.between(h.fetchedAt(), clock.instant());
        if (age.compareTo(k.staleMax()) > 0) {
            return Optional.empty();
        }
        Map<String, Object> doc = h.doc();
        if (age.compareTo(k.fresh()) > 0) {
            doc = new LinkedHashMap<>(doc);
            doc.put("STALE", true);
            doc.put("STALE_AGE", words(age));
        }
        return Optional.of(new EntityDocument(ref, DataNode.of(doc), new Provenance(name, h.fetchedAt().toEpochMilli(), h.fetchedAt(), false, null)));
    }

    /** The cache row of the id, read through the server's routing (the cache kind); empty when there is none or it cannot be read. */
    private Optional<LookupCache.Held> fromLake(KindConf k, String id) {
        SourceContext ctx = context;
        if (ctx == null) {
            return Optional.empty();
        }
        try {
            EntityRef cached = new EntityRef(k.cacheKind(), id);
            EntityDocument d = ctx.reader().read(List.of(cached), AsOf.LATEST).get(cached);
            if (d == null || d.deleted() || !(d.data().unwrap() instanceof Map<?, ?> m)) {
                return Optional.empty();
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> doc = new LinkedHashMap<>((Map<String, Object>) m);
            Instant at = fetchedAt(doc);
            return at == null ? Optional.empty() : Optional.of(new LookupCache.Held(doc, at));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    static Instant fetchedAt(Map<String, Object> doc) {
        if (doc.get("PROVENANCE") instanceof Map<?, ?> p && p.get("FETCHED_AT") != null) {
            try {
                return Instant.parse(String.valueOf(p.get("FETCHED_AT")));
            } catch (RuntimeException e) {
                return null;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ the explicit lookup of one id

    /**
     * Looks one id up for {@code person}: refused without {@link LookupHost#PERMISSION} or over the person's limit; a fresh held answer is
     * given without a fetch; else ONE fetch per id (others asking wait on it) within the budget. Never throws.
     */
    public Outcome lookup(EntityRef ref, Viewer person) {
        Optional<String> bad = badId(ref.id());                 // before the count, the audit and the cache key (the grammar is Python's)
        if (bad.isPresent()) {
            return new Outcome("refused", null, bad.get(), false);
        }
        KindConf k = kinds.get(ref.kind());
        LookupHost host = hub.host();
        if (k == null) {
            return new Outcome("refused", null, "kind " + ref.kind() + " is not looked up by " + name, false);
        }
        if (host.offline()) {
            return new Outcome("off", null, "this site runs offline (DRISHTI_OFFLINE): nothing is fetched", false);
        }
        if (person == null || !host.mayLookup(person)) {
            return new Outcome("refused", null, "live lookup needs the permission " + LookupHost.PERMISSION, false);
        }
        if (!underLimit(person.user())) {
            return new Outcome("refused", null, "at most " + perUserMinute + " lookups a minute for one person: try again in a minute", false);
        }
        Optional<String> off = host.functionOff(function);
        if (off.isPresent()) {
            return new Outcome("failed", null, "live lookup cannot run: " + off.get(), false);
        }
        LookupCache c = cache;
        Optional<LookupCache.Held> held = c.get(k.kind(), ref.id());
        if (held.isPresent() && Duration.between(held.get().fetchedAt(), clock.instant()).compareTo(k.fresh()) <= 0) {
            return new Outcome("ok", held.get().doc(), "", false);
        }
        Optional<String> unknown = c.unknownWords(k.kind(), ref.id());
        if (unknown.isPresent()) {
            return new Outcome("unknown", null, unknown.get(), false);
        }
        lookups.incrementAndGet();
        String key = LookupCache.key(k.kind(), ref.id());
        CompletableFuture<Outcome> mine = new CompletableFuture<>();
        CompletableFuture<Outcome> f = inFlight.putIfAbsent(key, mine);
        if (f == null) {                                  // this asker starts the one fetch; the others wait on it (never a map update inside another)
            f = mine;
            java.util.concurrent.Semaphore gate = running;
            if (!gate.tryAcquire()) {                     // bounded: a slow service never piles fetches up on this node
                inFlight.remove(key, mine);
                Outcome busy = new Outcome("refused", null, maxInflight + " lookups are running on this node (max-inflight): try again in a moment", false);
                mine.complete(busy);
                host.audit(person.user(), "data.lookup", ref.kind() + " " + ref.id(), "status=refused; source=" + k.source() + "; why=" + busy.words());
                return busy;
            }
            try {
                fetches.execute(() -> {
                    Outcome r;
                    try {
                        r = run(k, ref.id());
                    } catch (RuntimeException e) {
                        r = new Outcome("failed", null, String.valueOf(e.getMessage()), false);
                    } finally {
                        gate.release();
                    }
                    mine.complete(r);
                    inFlight.remove(key, mine);
                });
            } catch (java.util.concurrent.RejectedExecutionException e) {
                gate.release();
                inFlight.remove(key, mine);
                mine.complete(new Outcome("failed", null, "the lookup could not start: this connector is stopping", false));
            }
        }
        Outcome o;
        try {
            o = f.get(budget.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            o = new Outcome("failed", null, "the " + k.source() + " service did not answer within " + budget.toSeconds() + " s", false);
            c.failed(k.kind(), ref.id(), o.words());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            o = new Outcome("failed", null, "the lookup was cancelled", false);
        } catch (java.util.concurrent.ExecutionException e) {
            o = new Outcome("failed", null, String.valueOf(e.getCause()), false);
        }
        host.audit(person.user(), "data.lookup", ref.kind() + " " + ref.id(), "status=" + o.status() + "; source=" + k.source()
                + (o.fetched() ? "; fetched" : "") + (o.ok() || o.words().isBlank() ? "" : "; why=" + o.words()));
        return o;
    }

    /** The fetch itself (one per id at a time): the pack function, then memory and the write-behind queue. */
    private Outcome run(KindConf k, String id) {
        LookupHost host = hub.host();
        LookupCache c = cache;
        try {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("kind", k.kind());
            params.put("id", id);
            params.put("settings", sourceSettings);
            web();                                     // before every fetch: the server's host may be installed after this connector started
            Map<String, String> row = host.call(function, pack, params, budget);
            fetched.incrementAndGet();
            String status = row.getOrDefault("STATUS", "failed");
            String why = row.getOrDefault("WHY", "");
            switch (status) {
                case "ok" -> {
                    Map<String, Object> doc = JSON.readValue(row.getOrDefault("DOC", "{}"), MAP);
                    Instant at = clock.instant();
                    Map<String, Object> prov = doc.get("PROVENANCE") instanceof Map<?, ?> p ? new LinkedHashMap<>(cast(p)) : new LinkedHashMap<>();
                    prov.put("SOURCE", k.source());
                    prov.put("FETCHED_AT", at.toString());
                    prov.put("VIA", "lookup");
                    prov.put("INTERNAL_ONLY", true);      // never leaves by an export, an API copy or a GenUI read without the acknowledgement
                    doc.put("PROVENANCE", prov);
                    c.put(k.kind(), id, new LookupCache.Held(doc, at));
                    if (c.queue(new LookupCache.Pending(k.kind(), id, JSON.writeValueAsString(doc), at)) >= flushRows) {
                        fetches.execute(this::flushQuietly);
                    }
                    return new Outcome("ok", doc, "", true);
                }
                case "unknown" -> {
                    c.unknown(k.kind(), id, why);
                    return new Outcome("unknown", null, why, true);
                }
                default -> {
                    c.failed(k.kind(), id, why);
                    return new Outcome(status.equals("refused") ? "refused" : "failed", null, why, true);
                }
            }
        } catch (Exception e) {
            String why = String.valueOf(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            c.failed(k.kind(), id, why);
            return new Outcome("failed", null, why, false);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> m) {
        return (Map<String, Object>) m;
    }

    private boolean underLimit(String user) {
        Instant now = clock.instant();
        perUser.entrySet().removeIf(e -> {                              // counters of people idle for an hour go: bounded, numbers only
            synchronized (e.getValue()) {
                return e.getValue().isEmpty() || e.getValue().peekLast().isBefore(now.minus(Duration.ofHours(1)));
            }
        });
        ArrayDeque<Instant> q = perUser.computeIfAbsent(user, u -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst().isBefore(now.minusSeconds(60))) {
                q.pollFirst();
            }
            if (q.size() >= perUserMinute) {
                return false;
            }
            q.addLast(now);
            return true;
        }
    }

    // ------------------------------------------------------------------------------------------------ the write behind

    /** Writes what waits into the cache tables: one commit per kind; rows a write could not take wait for the next. */
    public int flush() throws java.io.IOException {
        LookupCache c = cache;
        if (c == null) {
            return 0;
        }
        List<LookupCache.Pending> rows = c.drain();
        if (rows.isEmpty()) {
            return 0;
        }
        Map<String, List<LookupCache.Pending>> byKind = new LinkedHashMap<>();
        rows.forEach(r -> byKind.computeIfAbsent(r.kind(), x -> new ArrayList<>()).add(r));
        int written = 0;
        java.io.IOException first = null;
        for (Map.Entry<String, List<LookupCache.Pending>> e : byKind.entrySet()) {
            KindConf k = kinds.get(e.getKey());
            List<LookupHost.Row> out = e.getValue().stream()
                    .map(p -> new LookupHost.Row(p.id(), p.json(), Map.of("FETCHED_AT", p.fetchedAt().toString()))).toList();
            try {
                hub.host().write(cacheLake, k.cacheDomain(), k.cacheTable(), today(), out, List.of("FETCHED_AT"));     // FETCHED_AT keeps when
                written += out.size();
            } catch (java.io.IOException | RuntimeException x) {
                c.requeue(e.getValue());
                if (first == null) {
                    first = x instanceof java.io.IOException io ? io : new java.io.IOException(x.getMessage(), x);
                }
            }
        }
        if (first != null) {
            throw first;
        }
        return written;
    }

    private void flushQuietly() {
        try {
            flush();
        } catch (java.io.IOException | RuntimeException e) {
            LOG.warn("connector {}: the looked-up rows could not be written into {} now ({}); they wait for the next write", name, cacheLake, e.getMessage());
        }
    }

    // ------------------------------------------------------------------------------------------------ why not held, health, the doctor

    /**
     * What a person is offered for one id (the console's Look up live and LOOKUP): whether a lookup may run for them now, the words of
     * why not, and the notice of where the typed name goes (the source's hosts and its terms). Asks nothing outside; never throws.
     */
    public Offer offer(EntityRef ref, Viewer person) {
        KindConf k = kinds.get(ref.kind());
        if (k == null || cache == null) {
            return new Offer(false, "Live lookup does not look up kind " + ref.kind() + ".", "", "");
        }
        Optional<String> bad = badId(ref.id());
        if (bad.isPresent()) {
            return new Offer(false, "Live lookup cannot take it: " + bad.get() + ".", "", k.source());
        }
        LookupHost host = hub.host();
        String notice = notice(k, ref.id());
        if (host.offline()) {
            return new Offer(false, "This site runs offline (DRISHTI_OFFLINE): nothing is fetched.", notice, k.source());
        }
        if (person == null || !host.mayLookup(person)) {
            return new Offer(false, "Live lookup needs the permission " + LookupHost.PERMISSION + ".", notice, k.source());
        }
        Optional<String> off = host.functionOff(function);
        if (off.isPresent()) {
            return new Offer(false, "Live lookup cannot run: " + off.get() + ".", notice, k.source());
        }
        WebGet web = host.web();
        Optional<String> paused = web == null ? Optional.empty() : web.paused(pack, k.source());
        if (paused.isPresent()) {
            return new Offer(false, "The " + k.source() + " service is paused: " + paused.get() + ".", notice, k.source());
        }
        return new Offer(true, "", notice, k.source());
    }

    /** The longest id a lookup takes. */
    static final int MAX_ID = 96;

    /** A cheap bound on an id before anything is made of it: at most {@value #MAX_ID} characters, no control character; the words of why not. */
    static Optional<String> badId(String id) {
        if (id == null || id.isBlank()) {
            return Optional.of("an id is needed to look up");
        }
        if (id.length() > MAX_ID) {
            return Optional.of("an id is at most " + MAX_ID + " characters long");
        }
        if (id.chars().anyMatch(ch -> Character.isISOControl(ch) || ch == 0x2028 || ch == 0x2029)) {
            return Optional.of("an id has no control characters");
        }
        return Optional.empty();
    }

    /** The offer of {@link #offer}: {@code why} is empty when offered; {@code notice} always says where the name would go. */
    public record Offer(boolean offered, String why, String notice, String source) {}

    /** "Looking QUOTE-TSLA up sends TSLA to query1.finance.yahoo.com (the quotes source). <the source's notice.<source> words>" */
    String notice(KindConf k, String id) {
        String prefix = k.kind().toUpperCase(Locale.ROOT) + "-";
        String typed = (id.regionMatches(true, 0, prefix, 0, prefix.length()) ? id.substring(prefix.length()) : id).replace('_', ' ');
        List<String> hosts = sources.stream().filter(x -> x.name().equals(k.source())).flatMap(x -> x.hosts().stream()).toList();
        String terms = context == null ? "" : context.setting("notice." + k.source(), "").strip();
        return "Looking " + id + " up sends \"" + typed + "\" to " + (hosts.isEmpty() ? "an outside service" : String.join(" or ", hosts))
                + " (the " + k.source() + " source)." + (terms.isEmpty() ? "" : " " + terms);
    }

    @Override
    public Optional<String> whyNotHeld(String kind, String id) {
        KindConf k = kinds.get(kind);
        LookupCache c = cache;
        if (k == null || c == null) {
            return Optional.empty();
        }
        Optional<String> unknown = c.unknownWords(kind, id);
        if (unknown.isPresent()) {
            return Optional.of("Live lookup: " + unknown.get() + ".");
        }
        Optional<String> failed = c.failure(kind, id);
        WebGet web = hub.host().web();
        Optional<String> paused = web == null ? Optional.empty() : web.paused(pack, k.source());
        if (paused.isPresent()) {
            return Optional.of("Live lookup did not answer (the " + k.source() + " service: " + paused.get() + ").");
        }
        if (failed.isPresent()) {
            return Optional.of("Live lookup did not answer (" + failed.get() + ").");
        }
        Optional<Viewer> v = hub.host().viewer();
        if (v.isPresent() && !hub.host().mayLookup(v.get())) {
            return Optional.of("Live lookup needs the permission " + LookupHost.PERMISSION + ".");
        }
        return Optional.of("It can be looked up live: Look up live on this page (or LOOKUP " + id + "), or POST /api/v1/lookup/" + kind + "/" + id + ".");
    }

    @Override
    public Health health() {
        Instant now = clock.instant();
        if (cache == null || closed) {
            return Health.down(now, closed ? "stopped" : "not started");
        }
        LookupHost host = hub.host();
        List<String> down = new ArrayList<>();
        host.functionOff(function).ifPresent(w -> down.add("the pack function " + function + " is off: " + w));
        WebGet web = web();
        if (web == null) {
            down.add("this server has no web broker (host/web-get@1)");
        }
        if (!down.isEmpty()) {
            return Health.down(now, down.toArray(String[]::new));
        }
        List<String> degraded = new ArrayList<>();
        for (WebGet.Source s : sources) {
            web.paused(pack, s.name()).ifPresent(p -> degraded.add("the " + s.name() + " service is paused: " + p));
        }
        if (cache.backlog() > 0 && cache.backlog() >= flushRows * 4) {
            degraded.add(cache.backlog() + " looked-up rows wait to be written into " + cacheLake);
        }
        return degraded.isEmpty() ? Health.up(now) : Health.degraded(now, degraded);
    }

    @Override
    public Map<String, Object> cacheStats() {
        LookupCache c = cache;
        Map<String, Object> out = new LinkedHashMap<>();
        if (c == null) {
            return out;
        }
        out.put("documents", c.size());
        out.put("memoryHits", c.hits.get());
        out.put("lakeHits", c.lakeHits.get());
        out.put("misses", c.misses.get());
        out.put("lookups", lookups.get());
        out.put("running", maxInflight - running.availablePermits());
        out.put("maxInflight", maxInflight);
        out.put("fetches", fetched.get());
        out.put("writeBacklog", c.backlog());
        WebGet web = hub.host().web();
        if (web != null) {
            out.put("sources", web.describe(pack));
        }
        return out;
    }

    /**
     * The doctor's checks, WITHOUT fetching anything: the acknowledgement (the connector runs, so it was given), the allow-list against the
     * sources' addresses, the pack function and compute, the cache tables writable, offline mode. Each {name, level (ok/warn/fail), detail}.
     */
    public List<Map<String, String>> checks() {
        LookupHost host = hub.host();
        List<Map<String, String>> out = new ArrayList<>();
        out.add(check("lookup acknowledgement", "ok", name + ": the terms acknowledgement is given (internal-ok)"));
        for (WebGet.Source s : sources) {
            String host0 = hostOf(sourceAddresses.getOrDefault(s.name(), ""));
            boolean same = host0 != null && s.hosts().equals(Set.of(host0.toLowerCase(Locale.ROOT)));
            out.add(check("lookup allow-list " + s.name(), same ? "ok" : "warn", s.name() + ": allow-list " + new java.util.TreeSet<>(s.hosts())
                    + (same ? " is the source's host" : ", the source's address is on " + host0)));
        }
        Optional<String> off = host.functionOff(function);
        out.add(check("lookup function", off.isEmpty() ? "ok" : "fail", off.map(w -> function + " is off: " + w).orElse(function + " is available")));
        WebGet web = web();
        out.add(check("lookup broker", web != null ? "ok" : "fail", web != null ? "host/web-get@1 holds the allow-list" : "no web broker"));
        for (KindConf k : kinds.values()) {
            Optional<String> p = host.tableProblem(cacheLake, k.cacheDomain(), k.cacheTable());
            out.add(check("lookup cache " + k.kind(), p.isEmpty() ? "ok" : "fail", p.orElse(cacheLake + " " + k.cacheDomain() + "." + k.cacheTable() + " can be written")));
        }
        out.add(check("lookup offline", host.offline() ? "fail" : "ok", host.offline() ? "offline mode is on yet the connector runs" : "offline mode is off"));
        return out;
    }

    private static Map<String, String> check(String n, String level, String detail) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("name", n);
        m.put("level", level);
        m.put("detail", detail);
        return m;
    }

    @Override
    public void purgeCaches() {
        LookupCache c = cache;
        if (c != null) {
            c.clear();
        }
    }

    @Override
    public void close() {
        ScheduledFuture<?> f = flusher;
        if (f != null) {
            f.cancel(false);
        }
        flushQuietly();
        synchronized (this) {                                       // no health or doctor check registers the pack again after this
            closed = true;
            WebGet web = hub.host().web();
            if (web != null && pack != null) {
                web.withdraw(pack);
            }
        }
        hub.unregister(this);
        fetches.shutdownNow();
    }

    // ------------------------------------------------------------------------------------------------ small helpers

    private LocalDate today() {
        return hub.host().businessToday();
    }

    /** The server's web broker with this connector's sources named to it (naming them again changes nothing); null when there is none. */
    private synchronized WebGet web() {
        WebGet web = hub.host().web();
        if (web != null && pack != null && !closed) {
            web.register(pack, sources);
        }
        return web;
    }

    static String hostOf(String url) {
        try {
            return url == null || url.isBlank() ? null : URI.create(url.strip()).getHost();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    static boolean truthy(String v) {
        return v != null && Set.of("true", "on", "yes", "1").contains(v.strip().toLowerCase(Locale.ROOT));
    }

    /** 30s, 10m, 2h, 7d, 500ms, or a number of seconds. */
    static Duration duration(String text) {
        String t = text.strip().toLowerCase(Locale.ROOT);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)\\s*(ms|s|m|h|d)?").matcher(t);
        if (!m.matches()) {
            throw new PluginNotConfigured("not a duration (30s, 10m, 2h, 7d): " + text);
        }
        long n = Long.parseLong(m.group(1));
        return switch (m.group(2) == null ? "s" : m.group(2)) {
            case "ms" -> Duration.ofMillis(n);
            case "m" -> Duration.ofMinutes(n);
            case "h" -> Duration.ofHours(n);
            case "d" -> Duration.ofDays(n);
            default -> Duration.ofSeconds(n);
        };
    }

    static String words(Duration d) {
        long min = Math.max(0, d.toMinutes());
        if (min < 60) {
            return min + " min";
        }
        if (min < 60 * 48) {
            return (min / 60) + " h " + (min % 60) + " min";
        }
        return (min / (60 * 24)) + " days";
    }
}
