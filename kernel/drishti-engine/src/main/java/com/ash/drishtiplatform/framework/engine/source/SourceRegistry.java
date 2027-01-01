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

import com.ash.drishtiplatform.api.SourcePlugin;
import com.ash.drishtiplatform.framework.common.JsonCodec;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Owns the lifecycle of the enabled source plugins and of the named connector instances
 * ({@code drishti.sources.connectors}), each a fresh instance of its plugin. Plugins start in parallel on virtual threads; a
 * plugin that fails to start is logged and left out rather than failing the application.
 */
public final class SourceRegistry implements AutoCloseable, com.ash.drishtiplatform.framework.common.LiveSettings {

    private static final Logger LOG = LoggerFactory.getLogger(SourceRegistry.class);
    /** The platform threads the connectors start on, side by side (a start is mostly I/O and class loading). */
    static final int START_THREADS = 16;

    /** Who a transition the server makes by itself is recorded as (a start, a file change, a retry). */
    public static final String SYSTEM = "system";
    /** Each named connector's lifecycle (docs/architecture/LIFECYCLE.md section 4): a new machine per instance, from init to shutdown. */
    private final Map<String, com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine> machines = new java.util.concurrent.ConcurrentHashMap<>();
    /** The real plugins of suspended connectors (a {@link SuspendedSource} stands in the routing for each), by name. */
    private final Map<String, SourcePlugin> held = new java.util.concurrent.ConcurrentHashMap<>();
    /** Told of every connector transition: the audit, the event bus, the cluster digest. */
    private final List<com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine.Listener> lifecycleListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    /** Copy-on-write: readers take the current snapshot and never lock; changes swap in a new one under {@link #swap}. */
    private volatile Map<String, SourcePlugin> plugins = Map.of();
    /** The one guard of the connectors' own checks (bounded, one call in flight each): nothing here calls a plugin's health() directly. */
    private volatile com.ash.drishtiplatform.framework.common.lifecycle.HealthCalls checks = new com.ash.drishtiplatform.framework.common.lifecycle.HealthCalls();
    private final Map<String, String> failures = new java.util.concurrent.ConcurrentHashMap<>();
    private final List<SourcePlugin> discovered;
    private final JsonCodec codec;
    private final SourcesProperties props;
    /** Offline mode: connectors of internet plugins never start ({@code DRISHTI_OFFLINE}). */
    private final OfflineMode offline;
    private final Map<String, java.util.concurrent.locks.ReentrantLock> locks = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, ConnectorStatus> statuses = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, SourcesProperties.ConnectorSettings> applied = new java.util.concurrent.ConcurrentHashMap<>();
    /** Connector names in the order first seen (configuration order is the read order, and a restart keeps its place). */
    private final java.util.List<String> order = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * Where a named connector stands.
     *
     * @param state {@code RUNNING}, {@code DISABLED}, {@code IDLE} (installed, not configured), {@code FAILED} or {@code OFFLINE} (an
     *     internet plugin's connector while offline mode is on: {@link OfflineMode})
     * @param problem why it is not running, or null
     * @param since when this state began
     */
    public record ConnectorStatus(String state, String problem, java.time.Instant since) {}
    /** By connector name and by the name its documents carry (source-name): the source and its stale-after. */
    private final Map<String, SourcePlugin> bySource = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, java.time.Duration> staleAfter = new java.util.concurrent.ConcurrentHashMap<>();
    /** Connectors whose setting {@code union} is true: each holds one slice of its kinds (one source system), read together. */
    private final java.util.Set<String> unions = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * How fresh a source's data is.
     *
     * @param lastUpdate when it last received new data, or null when it cannot tell
     * @param staleAfter its {@code stale-after} setting, or null for none
     * @param stale true when it has received nothing for longer than {@code staleAfter}
     */
    public record Freshness(String source, java.time.Instant lastUpdate, java.time.Duration staleAfter, boolean stale) {}

    /**
     * A read of other kinds asked before the router is attached (the server is still starting): not a failure of the connector that asked, so a
     * derived source that meets it does not say it is DOWN (which would make the registry restart it as a lost connection).
     */
    public static final class ServerStarting extends IllegalStateException {
        private static final long serialVersionUID = 1L;

        ServerStarting() {
            super("the server is still starting: other kinds cannot be read yet");
        }

        /** True when {@code t} or one of its causes is this. */
        public static boolean in(Throwable t) {
            for (Throwable x = t; x != null; x = x.getCause() == x ? null : x.getCause()) {
                if (x instanceof ServerStarting) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Reads through the router, which is built after the registry: bound by {@link #attach}. */
    private final RouterReader reader = new RouterReader();
    /** The node's hot memory for the plugins ({@link com.ash.drishtiplatform.api.SourceContext#hot()}): set once it is up, read when a plugin asks. */
    private volatile com.ash.drishtiplatform.api.hot.HotAccess hot;
    private final java.util.function.Supplier<com.ash.drishtiplatform.api.hot.HotAccess> hotSource = () -> hot;

    /** Hands the plugins the node's hot memory (called once by the server when the hot service is built). */
    public void useHot(com.ash.drishtiplatform.api.hot.HotAccess access) {
        this.hot = access;
    }

    static final class RouterReader implements com.ash.drishtiplatform.api.EntityReader {
        private static final java.time.Duration BUDGET = java.time.Duration.ofSeconds(20);
        private volatile SourceRouter router;
        private volatile java.util.function.Supplier<java.time.LocalDate> today = () -> null;

        @Override
        public java.time.LocalDate businessToday() {
            return today.get();
        }

        private SourceRouter router() {
            SourceRouter r = router;
            if (r == null) {
                throw new ServerStarting();
            }
            return r;
        }

        @Override
        public List<com.ash.drishtiplatform.api.EntityRef> list(String kind, com.ash.drishtiplatform.api.AsOf asOf, int limit) {
            return router().search(kind, "", limit, BUDGET, asOf).stream().map(com.ash.drishtiplatform.api.EntityHit::ref).toList();
        }

        @Override
        public Map<com.ash.drishtiplatform.api.EntityRef, com.ash.drishtiplatform.api.EntityDocument> read(Collection<com.ash.drishtiplatform.api.EntityRef> refs,
                com.ash.drishtiplatform.api.AsOf asOf) {
            return router().fetchAll(refs, BUDGET, asOf);
        }

        @Override
        public Optional<com.ash.drishtiplatform.api.ColumnSet> columns(String kind, Collection<String> paths, com.ash.drishtiplatform.api.AsOf asOf) {
            return router().columns(kind, paths, asOf, BUDGET);
        }

        @Override
        public boolean documents(String kind, com.ash.drishtiplatform.api.AsOf asOf, java.util.function.Consumer<com.ash.drishtiplatform.api.EntityDocument> sink) {
            return router().documents(kind, asOf, sink);
        }

        @Override
        public Optional<String> dataVersion(String kind, com.ash.drishtiplatform.api.AsOf asOf) {
            return router().dataVersion(kind, asOf);
        }
    }

    /** The business date live reads resolve to (BusinessDates, which honours the pinned date), for the connectors' today(). */
    public void businessToday(java.util.function.Supplier<java.time.LocalDate> today) {
        reader.today = today;
    }

    /** Called by the router once it exists, so connectors may read other kinds through it. */
    void attach(SourceRouter router) {
        reader.router = router;
    }
    private final ScheduledExecutorService scheduler;
    private final SourceClocks clocks;
    private final Map<String, ScheduledExecutorService> clocked = new java.util.concurrent.ConcurrentHashMap<>();
    /** Connectors that failed to start or lost their connection: tried again on the {@code drishti.retry.connectors} schedule. */
    private final com.ash.drishtiplatform.tools.concurrent.RetryBoard retry;
    /** Plugins that run as themselves (not through a connector file) and failed to start: the instance and the settings to start it with. */
    private final Map<String, Map<String, String>> plainSettings = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, SourcePlugin> plainInstances = new java.util.concurrent.ConcurrentHashMap<>();
    /** Plugins that run as themselves, with the settings they were started with (so a pack that changes them can restart just those). */
    private final Map<String, Map<String, String>> plainApplied = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<String, SourcePlugin> plainAll = new java.util.concurrent.ConcurrentHashMap<>();
    /** Connectors whose failure is a lost connection (health says DOWN) rather than a start that failed. */
    private final java.util.Set<String> lost = java.util.concurrent.ConcurrentHashMap.newKeySet();
    /** Set first by {@link #close()}: the retry timer starts no new pass after it. */
    private volatile boolean closing;
    private final java.util.concurrent.atomic.AtomicLong sweeps = new java.util.concurrent.atomic.AtomicLong();
    /** The trading systems the installed source modules feed, and which are switched off (one per server). */
    private final SourceSystems systems = new SourceSystems();
    /** Where a connector's relative {@code map:} file is looked for after its module's folder (the connectors' folder first). */
    private volatile List<java.nio.file.Path> shapeBases;

    /**
     * Where a relative {@code map:} is looked for after the connector's own module folder (a template's {@code module-dir}): the site's
     * connectors folder ({@code drishti.sources.connectors-dir}, the folder of the site's connector files), as an absolute path. Nothing
     * relative to the working folder: a map that is in neither is a refusal naming the paths tried (DRS-5034), never a connector that
     * quietly reads zero trades.
     */
    private List<java.nio.file.Path> shapeBases() {
        List<java.nio.file.Path> set = shapeBases;
        if (set != null) {
            return set;
        }
        List<java.nio.file.Path> out = new ArrayList<>();
        if (props != null && props.connectorsDir() != null && !props.connectorsDir().isBlank()) {
            out.add(java.nio.file.Path.of(props.connectorsDir()).toAbsolutePath().normalize());
        }
        return out;
    }

    /** The trading systems of the installed source modules and their switches. */
    public SourceSystems systems() {
        return systems;
    }

    /** Where a relative {@code map:} file is looked for (after the connector's module folder): the site's connectors folder first. */
    public void shapeBases(List<java.nio.file.Path> bases) {
        this.shapeBases = List.copyOf(bases);
    }

    /** How the running connector shapes what it reads ({@code where}, {@code set}, {@code map}); empty for none or an unknown name. */
    public Optional<SourceShape> shape(String connector) {
        SourcePlugin p = connector == null ? null : plugins.get(connector);
        return p instanceof ConnectorInstance ci && !ci.shape().none() ? Optional.of(ci.shape()) : Optional.empty();
    }

    /** The connectors running now whose shape names a trading system, by system ({@code set.SOURCE_SYSTEM} or the value its where fixes). */
    public Map<String, List<String>> connectorsBySystem() {
        Map<String, List<String>> out = new java.util.TreeMap<>();
        plugins.forEach((n, p) -> {
            if (p instanceof ConnectorInstance ci) {
                ci.shape().system().ifPresent(s -> out.computeIfAbsent(s, k -> new ArrayList<>()).add(n));
            }
        });
        out.values().forEach(l -> l.sort(null));
        return out;
    }

    /**
     * The record as the connector's store holds it, before its {@code map} and {@code set} (Raw JSON shows the source's native record); empty
     * when the connector is not running, would not serve it, or is not a connector.
     */
    public Optional<com.ash.drishtiplatform.api.EntityDocument> fetchNative(String connector, com.ash.drishtiplatform.api.EntityRef ref, com.ash.drishtiplatform.api.AsOf asOf)
            throws Exception {
        SourcePlugin p = connector == null ? null : plugins.containsKey(connector) ? plugins.get(connector) : bySource.get(connector);
        return p instanceof ConnectorInstance ci ? ci.fetchNative(ref, asOf) : Optional.empty();
    }

    public SourceRegistry(List<SourcePlugin> discovered, SourcesProperties props, JsonCodec codec) {
        this(discovered, props, codec, com.ash.drishtiplatform.tools.concurrent.RetryPolicy.defaults());
    }

    public SourceRegistry(List<SourcePlugin> discovered, SourcesProperties props, JsonCodec codec, com.ash.drishtiplatform.tools.concurrent.RetryPolicy policy) {
        this(discovered, props, codec, policy, OfflineMode.OFF);
    }

    /** As above; while {@code offline} is on, no connector (or plugin running as itself) of an internet plugin starts. */
    public SourceRegistry(List<SourcePlugin> discovered, SourcesProperties props, JsonCodec codec, com.ash.drishtiplatform.tools.concurrent.RetryPolicy policy,
            OfflineMode offline) {
        this(discovered, props, codec, policy, offline, null);
    }

    /** As above; {@code clocks} times each connector's scheduled tasks (the server's scheduler); null: the registry's own pool for all. */
    public SourceRegistry(List<SourcePlugin> discovered, SourcesProperties props, JsonCodec codec, com.ash.drishtiplatform.tools.concurrent.RetryPolicy policy,
            OfflineMode offline, SourceClocks clocks) {
        this.clocks = clocks;
        this.offline = offline == null ? OfflineMode.OFF : offline;
        this.retry = new com.ash.drishtiplatform.tools.concurrent.RetryBoard("connector", policy);
        this.discovered = List.copyOf(discovered);
        this.codec = codec;
        this.props = props;
        // Shared by every plugin for refreshes, rescans, ticks and nightly cache clearing, several of which block on
        // I/O (a feed download, an Aerospike scan, a Delta reindex): sixteen workers, so one slow task never delays the others.
        // Platform threads: a first rescan loads classes and a virtual thread loading a class pins its carrier, so on a
        // machine with few cores a handful of them stopped every other virtual thread (and the server at start).
        this.scheduler = Executors.newScheduledThreadPool(16, Thread.ofPlatform().name("drishti-source-sched-", 0).daemon(true).factory());
        Map<String, SourcePlugin> started = new LinkedHashMap<>();
        // a plugin used through named connectors runs as itself only if it is configured under plugins explicitly
        java.util.Set<String> viaConnectors = new java.util.HashSet<>();
        props.connectors().values().forEach(c -> viaConnectors.add(c.plugin()));
        List<SourcePlugin> enabled = new ArrayList<>(discovered.stream()
                .filter(p -> !viaConnectors.contains(p.manifest().name()) || props.plugins().containsKey(p.manifest().name()))
                .filter(p -> props.settingsFor(p.manifest().name()).enabled())
                .filter(p -> !this.offline.blocks(p.manifest().name()))
                .toList());
        Map<SourcePlugin, Map<String, String>> settings = new java.util.IdentityHashMap<>();
        enabled.forEach(p -> {
            Map<String, String> own = props.settingsFor(p.manifest().name()).settings();
            if (own == null) {
                LOG.warn("connector {} has no settings (drishti.sources.plugins.{}.settings is absent): it starts with none", p.manifest().name(), p.manifest().name());
            }
            settings.put(p, own == null ? Map.of() : own);
        });
        props.connectors().forEach((name, c) -> {
            applied.put(name, c);
            order.add(name);
            if (!c.enabled()) {
                statuses.put(name, new ConnectorStatus("DISABLED", null, java.time.Instant.now()));
                return;
            }
            if (this.offline.blocks(c.plugin())) {
                statuses.put(name, new ConnectorStatus(OfflineMode.STATE, this.offline.reason(c.plugin()), java.time.Instant.now()));
                LOG.info("connector {} not started: {}", name, this.offline.reason(c.plugin()));
                return;
            }
            try {
                SourcePlugin instance = instantiate(name, c);
                enabled.add(instance);
                settings.put(instance, ownSettings(name, c));
            } catch (IllegalStateException e) {
                failures.put(name, e.getMessage());
                if (waitsForModules(e)) {
                    statuses.put(name, new ConnectorStatus(WAITING, e.getMessage(), java.time.Instant.now()));
                    LOG.info("connector {} waits for the modules to load: {}", name, e.getMessage());
                    return;
                }
                statuses.put(name, new ConnectorStatus("FAILED", e.getMessage(), java.time.Instant.now()));
                retry.failed(name, String.valueOf(e.getMessage()), true);
            }
        });
        for (SourcePlugin p : enabled) {
            if (!applied.containsKey(p.manifest().name())) {
                plainApplied.put(p.manifest().name(), settings.get(p));
                plainAll.put(p.manifest().name(), p);
            }
        }
        // The connectors start side by side on a bounded pool of PLATFORM threads, never virtual ones: a start loads classes
        // from the server jar and initialises holders, and a virtual thread doing either pins its carrier. With as many
        // connectors as carriers (parallelism = the core count), the pinned threads waited on locks held by unmounted
        // virtual threads that could never run again: the server stopped at start on a few-core machine.
        try (var exec = Executors.newFixedThreadPool(Math.max(1, Math.min(enabled.size(), START_THREADS)),
                Thread.ofPlatform().name("drishti-source-start-", 0).daemon(true).factory())) {
            List<Future<?>> starts = new ArrayList<>();
            for (SourcePlugin p : enabled) {
                var ctx = new EngineSourceContext(settings.get(p), codec, clockFor(p.manifest().name()), reader, hotSource);
                starts.add(exec.submit(() -> {
                    p.start(ctx);
                    return null;
                }));
            }
            for (int i = 0; i < enabled.size(); i++) {
                SourcePlugin p = enabled.get(i);
                try {
                    starts.get(i).get();
                    started.put(p.manifest().name(), p);
                    register(p, settings.get(p));
                    LOG.info("source plugin started: {}", p.manifest().name());
                } catch (Exception e) {
                    Throwable cause = e.getCause() == null ? e : e.getCause();
                    if (notConfigured(cause)) {
                        failures.remove(p.manifest().name());
                        LOG.info("source plugin {} is installed but not configured ({}); it stays idle", p.manifest().name(), cause.getMessage());
                        if (applied.containsKey(p.manifest().name())) {
                            statuses.put(p.manifest().name(), new ConnectorStatus("IDLE", String.valueOf(cause.getMessage()), java.time.Instant.now()));
                        }
                        continue;
                    }
                    failures.put(p.manifest().name(), String.valueOf(cause.getMessage()));
                    boolean waits = waitsForModules(cause);
                    if (applied.containsKey(p.manifest().name())) {
                        statuses.put(p.manifest().name(), new ConnectorStatus(waits ? WAITING : "FAILED", String.valueOf(cause.getMessage()),
                                java.time.Instant.now()));
                    } else {
                        plainSettings.put(p.manifest().name(), settings.get(p));
                        plainInstances.put(p.manifest().name(), p);
                    }
                    if (waits) {
                        LOG.info("source plugin {} waits for the modules to load: {}", p.manifest().name(), cause.getMessage());
                        continue;
                    }
                    LOG.error("source plugin {} failed to start", p.manifest().name(), cause);
                    retry.failed(p.manifest().name(), String.valueOf(cause.getMessage()), com.ash.drishtiplatform.tools.concurrent.RetryPolicy.looksPermanent(cause));
                }
            }
        }
        started.keySet().forEach(n -> {
            if (applied.containsKey(n)) {
                statuses.put(n, new ConnectorStatus("RUNNING", null, java.time.Instant.now()));
                adopt(n);
            }
        });
        this.plugins = Collections.unmodifiableMap(started);
        scheduler.scheduleWithFixedDelay(this::sweep, 1, 1, java.util.concurrent.TimeUnit.SECONDS);
    }

    /** One pass of the retry timer (every second): retries what is due, and every few seconds looks for connections that were lost. */
    private void sweep() {
        if (closing) {
            return;                                                   // close() has begun: a retry started now would write to a store being closed
        }
        try {
            if (retry.policy().enabled()) {
                for (String name : retry.due()) {
                    if (closing) {
                        return;                                       // close() began during this pass: the rest of the pass is not started
                    }
                    retryOne(name, false);
                }
                if (sweeps.incrementAndGet() % Math.max(1, retry.policy().initial().toSeconds()) == 0) {
                    watchHealth();
                }
            }
        } catch (RuntimeException e) {
            LOG.warn("connector retry pass failed; it runs again in a second", e);
        }
    }

    /**
     * One try of a failing connector. A lost one (running, its health DOWN) is looked at: back, it is cleared; still DOWN, it is started
     * afresh every third look on the schedule, and at once when the try is asked for ({@code now}: Admin "Retry now", a kind written by
     * this server). A lake connector opened before its table existed stays DOWN until it is started again, so a write's try that only
     * looked left it DOWN until the third look (minutes later on the back-off) and its readers saw nothing of the commit meanwhile.
     */
    private void retryOne(String name, boolean now) {
        if (lost.contains(name)) {
            SourcePlugin p = plugins.get(name);
            com.ash.drishtiplatform.api.engine.Health h = p == null ? com.ash.drishtiplatform.api.engine.Health.down(java.time.Instant.now(), "not routed") : checks.bounded(name, p::health);
            if (h.state() != com.ash.drishtiplatform.api.engine.Health.State.DOWN) {
                lost.remove(name);
                retry.succeeded(name);
                return;
            }
            int attempt = retry.status(name).map(com.ash.drishtiplatform.tools.concurrent.RetryTracker.Status::attempt).orElse(1);
            retry.failed(name, "connection lost: " + com.ash.drishtiplatform.api.lifecycle.HealthView.line(h), false);
            if ((now || attempt % 3 == 0) && applied.containsKey(name) && !closing) {   // still down after a few looks, or a try asked now: start it afresh (it stays listed until it answers)
                applyLocked(name, applied.get(name));
            }
            return;
        }
        if (closing) {
            return;                                                   // a stop-then-start now would restart a connector the shutdown just closed
        }
        if (applied.containsKey(name)) {
            applyLocked(name, applied.get(name));
        } else if (plainInstances.containsKey(name)) {
            startPlain(name);
        } else {
            retry.forget(name);
        }
    }

    private void startPlain(String name) {
        SourcePlugin p = plainInstances.get(name);
        Map<String, String> own = plainSettings.get(name);
        var lock = locks.computeIfAbsent(name, k -> new java.util.concurrent.locks.ReentrantLock());
        lock.lock();
        try {
            closeQuietly(p);
            p.start(new EngineSourceContext(own, codec, clockFor(name), reader, hotSource));
            register(p, own);
            swap(name, p);
            failures.remove(name);
            plainInstances.remove(name);
            plainSettings.remove(name);
            LOG.info("source plugin started: {}", name);
            retry.succeeded(name);
        } catch (com.ash.drishtiplatform.api.PluginNotConfigured e) {
            retry.forget(name);
        } catch (Exception e) {
            if (notConfigured(e)) {
                failures.remove(name);
                retry.forget(name);
                return;
            }
            failures.put(name, String.valueOf(e.getMessage()));
            retry.failed(name, String.valueOf(e.getMessage()), com.ash.drishtiplatform.tools.concurrent.RetryPolicy.looksPermanent(e));
        } finally {
            lock.unlock();
        }
    }

    /** A running connector whose plugin says DOWN has lost its connection: it is listed as failing and looked at on the schedule. */
    private void watchHealth() {
        for (var e : plugins.entrySet()) {
            String name = e.getKey();
            if (!applied.containsKey(name) || retry.failing(name)) {
                continue;
            }
            com.ash.drishtiplatform.api.engine.Health h = checks.bounded(name, e.getValue()::health);
            if (h.state() == com.ash.drishtiplatform.api.engine.Health.State.DOWN) {
                lost.add(name);
                retry.failed(name, "connection lost: " + com.ash.drishtiplatform.api.lifecycle.HealthView.line(h), false);
            }
        }
    }

    /**
     * Packs changed their settings for a plugin that runs as itself (the sample-data folders of the demo plugin, for one): the
     * plugins whose settings differ now are restarted, one at a time, each taken out of routing while it restarts; the others are
     * not touched. A plugin that fails to start is listed and retried like any connector.
     */
    @Override
    public Runnable prepare(org.springframework.core.env.Environment candidate) {
        Map<String, SourcesProperties.PluginSettings> fresh = org.springframework.boot.context.properties.bind.Binder.get(candidate)
                .bind("drishti.sources.plugins", org.springframework.boot.context.properties.bind.Bindable.mapOf(String.class, SourcesProperties.PluginSettings.class))
                .orElse(Map.of());
        Map<String, Map<String, String>> next = new LinkedHashMap<>();
        plainApplied.keySet().forEach(n -> next.put(n, fresh.getOrDefault(n, new SourcesProperties.PluginSettings(true, Map.of())).settings()));
        return () -> next.forEach((name, own) -> {
            if (!own.equals(plainApplied.get(name))) {
                restartPlain(name, own);
            }
        });
    }

    private void restartPlain(String name, Map<String, String> own) {
        SourcePlugin p = plainAll.get(name);
        var lock = locks.computeIfAbsent(name, k -> new java.util.concurrent.locks.ReentrantLock());
        lock.lock();
        try {
            if (plugins.get(name) != null) {
                swap(name, null);
                unregister(name, p);
                closeQuietly(p);
            }
            plainApplied.put(name, own);
            plainSettings.put(name, own);
            plainInstances.put(name, p);
        } finally {
            lock.unlock();
        }
        retry.forget(name);
        startPlain(name);
    }

    /** Retry state of a connector that is failing, or empty. */
    public Optional<com.ash.drishtiplatform.tools.concurrent.RetryTracker.Status> retryStatus(String name) {
        return retry.status(name);
    }

    /** Admin "Retry now": the connector (or, with null, every failing one) is tried at once, on the calling thread. Returns how many. */
    public int retryNow(String name) {
        List<String> names = name == null ? new ArrayList<>(retry.statuses().keySet()) : retry.failing(name) ? List.of(name) : List.of();
        for (String n : names) {
            retry.retryNow(n);
            retryOne(n, true);
        }
        return names.size();
    }

    /**
     * Data the connectors of {@code kind} read was just written by this server (an official capture's first commit makes the results
     * tables): each of them that is failing is tried at once, on the calling thread, instead of at its next back-off (up to
     * {@code drishti.retry.max}, five minutes, once it counts as permanent). Returns how many were tried.
     */
    public int retryFailingFor(String kind) {
        List<String> names = new ArrayList<>();
        applied.forEach((name, c) -> {
            if (retry.failing(name) && serves(name, c, kind)) {
                names.add(name);
            }
        });
        names.forEach(this::retryNow);
        return names.size();
    }

    /** Whether a connector serves the kind: its own list says so, else (a connector file names none) what the running plugin holds. */
    private boolean serves(String name, SourcesProperties.ConnectorSettings c, String kind) {
        if (c.kinds() != null && !c.kinds().isEmpty()) {
            return c.kinds().contains(kind);
        }
        SourcePlugin p = plugins.get(name);
        return p != null && p.manifest().serves(kind);
    }

    /**
     * Data of {@code kind} was just written by this server outside a load (an official capture's publish commits its results table
     * itself): every connector that serves the kind learns it now, the way the data-load signal tells them ({@code LoadService}): a
     * failing one is tried at once ({@link #retryFailingFor}), a working one drops its cached latest table layout
     * ({@link SourcePlugin#refreshVersions}), so its data version, its dates and its rows are the new commit's from the next read on,
     * not after its {@code refresh-seconds}. A working one that still holds no table of the kind after that ({@link SourcePlugin#holdsNone}:
     * it was opened before the kind's folder existed, a start-up race) is started again at once through the retry board, as a failing one
     * is, so it opens the table that is there now. Call it before telling the engines ({@code Engines.inputsChanged}). Returns how many
     * connectors were told.
     */
    public int written(String kind) {
        int n = retryFailingFor(kind);
        List<String> stale = new ArrayList<>();
        for (Map.Entry<String, SourcesProperties.ConnectorSettings> e : applied.entrySet()) {
            if (retry.failing(e.getKey()) || !serves(e.getKey(), e.getValue(), kind)) {
                continue;
            }
            SourcePlugin p = plugins.get(e.getKey());
            if (p != null) {
                try {
                    p.refreshVersions();
                    // a switched-off system holds nothing of the kind by design: a restart cannot change that
                    boolean off = p instanceof ConnectorInstance ci && ci.switchedOff();
                    if (!off && p.holdsNone(kind) && !restartedEmpty(e.getKey() + "|" + kind)) {
                        stale.add(e.getKey());
                    }
                    n++;
                } catch (RuntimeException x) {
                    // a connector that cannot look now reads the new commit at its own refresh, as for a load made elsewhere
                }
            }
        }
        for (String name : stale) {
            LOG.info("connector {} holds no {} table although one was just written (opened before it existed): starting it again", name, kind);
            retry.failed(name, "holds no " + kind + " table although one was just written", false);
            retryNow(name);
            SourcePlugin again = plugins.get(name);
            String mark = name + "|" + kind;
            if (again != null && again.holdsNone(kind)) {
                // restarted and still nothing of the kind (it reads elsewhere): not tried again on every write, only after the pause
                unproductiveRestarts.put(mark, System.nanoTime());
            } else {
                unproductiveRestarts.remove(mark);
            }
        }
        for (java.util.function.Consumer<String> l : writtenListeners) {
            try {
                l.accept(kind);
            } catch (RuntimeException e) {
                LOG.warn("a listener of written data failed for {}: {}", kind, e.getMessage());
            }
        }
        return n;
    }

    private final List<java.util.function.Consumer<String>> writtenListeners = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** Calls {@code listener} with the kind after {@link #written}, once every connector of the kind has been told (the hot memory checks the kind's dates). */
    public void onWritten(java.util.function.Consumer<String> listener) {
        writtenListeners.add(listener);
    }

    /** How long a restart that found no table of the kind is not repeated by the writes that follow. */
    static final long UNPRODUCTIVE_PAUSE_NANOS = java.util.concurrent.TimeUnit.MINUTES.toNanos(5);

    private final Map<String, Long> unproductiveRestarts = new java.util.concurrent.ConcurrentHashMap<>();

    private boolean restartedEmpty(String mark) {
        Long at = unproductiveRestarts.get(mark);
        return at != null && System.nanoTime() - at < UNPRODUCTIVE_PAUSE_NANOS;
    }

    /** Hears every failure and recovery, for the audit log. */
    public void retryListener(com.ash.drishtiplatform.tools.concurrent.RetryBoard.Listener l) {
        retry.listener(l);
    }

    public com.ash.drishtiplatform.tools.concurrent.RetryPolicy retryPolicy() {
        return retry.policy();
    }

    /** A fresh instance of the connector's plugin, named and limited to its kinds. */
    private SourcePlugin instantiate(String name, SourcesProperties.ConnectorSettings c) {
        SourcePlugin proto = java.util.stream.Stream.concat(discovered.stream(), types.stream())
                .filter(p -> p.manifest().name().equals(c.plugin())).findFirst()
                .or(() -> java.util.stream.Stream.concat(discovered.stream(), types.stream())
                        .filter(p -> p.manifest().name().equals(PluginAliases.target(c.plugin()))).findFirst()).orElse(null);
        if (proto == null) {
            throw new NoPlugin("no plugin named '" + c.plugin() + "'");
        }
        try {
            // where, set and map (DATA_LAKE_GUIDE.md, "Several source systems"): one shape for every plugin; a shape that cannot be used
            // refuses the connector here (DRS-5034), shown on Admin -> Connectors
            SourceShape shape = SourceShape.of(name, c.settings(), shapeBases());
            return new ConnectorInstance(name, new java.util.HashSet<>(c.kinds()), ComputedKindSource.fresh(proto), shape, systems);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("cannot create " + c.plugin() + ": " + e.getMessage());
        }
    }

    /**
     * The settings a connector's plugin is given: its own with its {@code [connector.<name>]} keys over them and the section of the broker
     * or database it names under them ({@code broker:}, {@code db:}; docs/admin/CONFIGURATION.md, "Named lakes, databases and brokers"),
     * relative files and folders under the install folder, secrets resolved, and for a Delta or Iceberg connector that names
     * {@code lake:} what its lake file says of its kinds (root, storage, table folders, promoted columns, vectors:
     * docs/guides/DATA_LAKE_GUIDE.md). Every connector passes here, whichever file or template it came from, so the lake file is read in one
     * place. A lake that is not known, or a connector that names a lake and repeats one of its keys, fails the connector with the reason.
     */
    static Map<String, String> ownSettings(String name, SourcesProperties.ConnectorSettings c) {
        Map<String, String> own;
        try {
            // [connector.<name>] keys, the named broker's or database's section, relative files under the install folder (NamedResources)
            own = new LinkedHashMap<>(com.ash.drishtiplatform.framework.common.ConnectorSecrets.resolve(
                    com.ash.drishtiplatform.framework.common.NamedResources.connector(name, c.plugin(), c.settings())));
            java.util.function.Supplier<com.ash.drishtiplatform.lake.config.Lakes> lakes =
                    () -> com.ash.drishtiplatform.lake.config.Lakes.current(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime());
            String store = c.plugin();                      // the store whose settings the lake file expands into: an alias's, or the one lake names
            if (PluginAliases.isAlias(c.plugin())) {
                LOG.info("connector {}: plugin {} is an alias of lake (format {})", name, c.plugin(), PluginAliases.format(c.plugin()).orElseThrow());
            } else if (c.plugin().equals(PluginAliases.LAKE)) {
                store = lakeFormat(name, own, lakes);
            }
            own = new LinkedHashMap<>(com.ash.drishtiplatform.lake.config.ConnectorLake.expand(name, store, c.kinds(), own, lakes, LOG::warn));
            if (!store.equals(c.plugin()) || PluginAliases.isAlias(c.plugin())) {
                own.putIfAbsent("format", store);
            }
        } catch (IllegalArgumentException | java.io.UncheckedIOException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
        own.remove("where");                    // the connector's shape: applied where the connector meets the router, never by the plugin
        own.remove("map");
        own.keySet().removeIf(k -> k.startsWith("set."));
        String given = own.get("source-name");
        if (given == null || given.isBlank()) {
            own.put("source-name", name);       // documents say which connector they came from (a blank setting, as a form sends, counts as none)
        }
        return own;
    }

    /**
     * The store of a {@code plugin: lake} connector: its {@code format} setting, else the format its lake file gives (the one format all the
     * connector's tables share); a lake of mixed formats is refused in words.
     */
    private static String lakeFormat(String name, Map<String, String> own, java.util.function.Supplier<com.ash.drishtiplatform.lake.config.Lakes> lakes) {
        String given = own.get("format");
        if (given != null && !given.isBlank()) {
            return given.strip();
        }
        String lake = own.get("lake");
        if (lake == null || lake.isBlank()) {
            throw new IllegalArgumentException("connector " + name + " (plugin lake) names no lake: give it lake: <name>, or format: delta|iceberg|postgres|aerospike");
        }
        var l = lakes.get().get(lake.strip());
        java.util.Set<String> formats = new java.util.TreeSet<>();
        l.tables().values().forEach(t -> formats.add(t.format()));
        if (formats.size() > 1) {
            throw new IllegalArgumentException("connector " + name + " names lake " + lake + ", whose tables are of several formats " + formats
                    + ": give the connector format: <one of them> and lake-tables: for its tables");
        }
        return formats.isEmpty() ? l.format() : formats.iterator().next();
    }

    /** Makes a started plugin findable by name and by the source name its documents carry, with its freshness limit. */
    private void register(SourcePlugin p, Map<String, String> own) {
        String sourceName = own.getOrDefault("source-name", p.manifest().name());
        bySource.put(p.manifest().name(), p);
        bySource.put(sourceName, p);
        if (Boolean.parseBoolean(own.getOrDefault("union", "false").trim())) {
            unions.add(p.manifest().name());
        } else {
            unions.remove(p.manifest().name());
        }
        String after = own.get("stale-after");
        if (after != null && !after.isBlank()) {
            try {
                java.time.Duration d = org.springframework.boot.convert.DurationStyle.detectAndParse(after.trim());
                staleAfter.put(p.manifest().name(), d);
                staleAfter.put(sourceName, d);
            } catch (IllegalArgumentException bad) {
                LOG.warn("{}: stale-after '{}' is not a duration (15m, 2h, 1d); ignored", p.manifest().name(), after);
            }
        }
    }

    private void unregister(String name, SourcePlugin p) {
        bySource.values().removeIf(x -> x == p || SuspendedSource.unwrap(x) == p);
        unions.remove(name);
        staleAfter.keySet().removeIf(k -> !bySource.containsKey(k));
    }

    private synchronized void swap(String name, SourcePlugin next) {
        if (next != null && !order.contains(name)) {
            order.add(name);
        }
        Map<String, SourcePlugin> m = new LinkedHashMap<>(plugins);
        if (next == null) {
            m.remove(name);
        } else {
            m.put(name, next);
        }
        Map<String, SourcePlugin> sorted = new LinkedHashMap<>();
        m.forEach((k, v) -> {
            if (!order.contains(k)) {
                sorted.put(k, v);                    // plugins that run as themselves come first
            }
        });
        order.forEach(k -> {
            if (m.containsKey(k)) {
                sorted.put(k, m.get(k));
            }
        });
        plugins = Collections.unmodifiableMap(sorted);
    }

    /**
     * Brings a named connector to the given settings while the server runs: stops the instance that is running (it is
     * taken out of routing at once, kept open for {@code connectors-drain} so reads in flight finish, then closed),
     * and starts a new one unless the settings say disabled. One change per connector at a time; others are not held up.
     *
     * @return the state it ends in
     */
    public ConnectorStatus apply(String name, SourcesProperties.ConnectorSettings c) {
        retry.forget(name);                                   // new settings: the count starts again
        lost.remove(name);
        return applyLocked(name, c);
    }

    private ConnectorStatus applyLocked(String name, SourcesProperties.ConnectorSettings c) {
        return applyLocked(name, c, SYSTEM);
    }

    /**
     * The connector's whole start (docs/architecture/LIFECYCLE.md section 4): the running instance shut down, then {@code init} (a fresh
     * instance of its plugin, its own settings with secrets resolved: no I/O) and {@code start} (the plugin started, registered, routed),
     * each a transition of the connector's {@link com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine}, audited through its listeners.
     */
    private ConnectorStatus applyLocked(String name, SourcesProperties.ConnectorSettings c, String actor) {
        var lock = locks.computeIfAbsent(name, k -> new java.util.concurrent.locks.ReentrantLock());
        lock.lock();
        try {
            stopLocked(name, actor);
            applied.put(name, c);
            if (!c.enabled()) {
                failures.remove(name);
                retry.forget(name);
                return status(name, "DISABLED", null);
            }
            if (offline.blocks(c.plugin())) {
                failures.remove(name);
                retry.forget(name);
                return status(name, OfflineMode.STATE, offline.reason(c.plugin()));
            }
            ConnectorStatus refused = initLocked(name, c, actor);
            return refused != null ? refused : startLocked(name, actor);
        } finally {
            lock.unlock();
        }
    }

    /** What {@code init} made, waiting for {@code start}: the instance and its own settings. */
    private record Prepared(SourcePlugin instance, Map<String, String> own) {}

    private final Map<String, Prepared> prepared = new java.util.concurrent.ConcurrentHashMap<>();

    /** {@code init}: a new machine, a fresh instance and its settings; null when it is INITIALISED, else the status it failed with. */
    private ConnectorStatus initLocked(String name, SourcesProperties.ConnectorSettings c, String actor) {
        com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = newMachine(name);
        try {
            m.transition(com.ash.drishtiplatform.api.lifecycle.Transition.INIT, actor, () -> {
                SourcePlugin instance = instantiate(name, c);
                prepared.put(name, new Prepared(instance, ownSettings(name, c)));
            });
            return null;
        } catch (IllegalStateException e) {
            prepared.remove(name);
            failures.put(name, e.getMessage());
            if (waitsForModules(e)) {
                LOG.info("connector {} waits for the modules to load: {}", name, e.getMessage());
                return status(name, WAITING, e.getMessage());
            }
            retry.failed(name, String.valueOf(e.getMessage()), true);
            return status(name, "FAILED", e.getMessage());
        }
    }

    /** {@code start}: the prepared instance started, registered and routed; the status it ends in. */
    private ConnectorStatus startLocked(String name, String actor) {
        com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = machines.get(name);
        Prepared p = prepared.remove(name);
        if (m == null || p == null) {
            throw new com.ash.drishtiplatform.api.lifecycle.LifecycleRefused(com.ash.drishtiplatform.api.lifecycle.Lifecycle.Type.CONNECTOR, name,
                    m == null ? com.ash.drishtiplatform.api.lifecycle.LifecycleState.NEW : m.state(), com.ash.drishtiplatform.api.lifecycle.Transition.START);
        }
        SourcePlugin instance = p.instance();
        Map<String, String> own = p.own();
        try {
            m.transition(com.ash.drishtiplatform.api.lifecycle.Transition.START, actor, () -> {
                instance.start(new EngineSourceContext(own, codec, clockFor(name), reader, hotSource));
                register(instance, own);
                swap(name, instance);
            });
        } catch (RuntimeException x) {
            Exception e = com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine.cause(x);
            closeQuietly(instance);
            if (e instanceof com.ash.drishtiplatform.api.lifecycle.LifecycleRefused r) {
                throw r;
            }
            if (notConfigured(e)) {
                failures.remove(name);
                retry.forget(name);
                return status(name, "IDLE", e.getMessage());
            }
            failures.put(name, String.valueOf(e.getMessage()));
            if (waitsForModules(e)) {
                LOG.info("connector {} waits for the modules to load: {}", name, e.getMessage());
                return status(name, WAITING, String.valueOf(e.getMessage()));
            }
            if (!retry.failing(name) && e instanceof IllegalArgumentException) {
                // a setting it refuses (QA4-05: a relocate it cannot read): the refusal names it, so one line, no stack trace
                LOG.error("connector {} failed to start: {}", name, e.getMessage());
            } else if (!retry.failing(name)) {
                LOG.error("connector {} failed to start", name, e);
            }
            retry.failed(name, String.valueOf(e.getMessage()), com.ash.drishtiplatform.tools.concurrent.RetryPolicy.looksPermanent(e));
            return status(name, "FAILED", String.valueOf(e.getMessage()));
        }
        failures.remove(name);
        LOG.info("connector {} started ({})", name, applied.get(name) == null ? "" : applied.get(name).plugin());
        if (!lost.contains(name)) {
            retry.succeeded(name);                          // a lost connection is cleared when the plugin says it is up, not by the restart
        }
        return status(name, "RUNNING", null);
    }

    private final java.util.Set<String> attached = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final List<SourcePlugin> types = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * A loaded module's connector type (a plugin its jar declares, docs/architecture/KERNEL_AND_MODULES.md section 12.3): the connectors
     * whose files name it start now; the returned action takes the type out and brings those connectors to its absence (stopped, failed:
     * no plugin of that name) while their files stay.
     */
    public Runnable attachType(SourcePlugin prototype) {
        String type = prototype.manifest().name();
        if (PluginAliases.isAlias(type) || types.stream().anyMatch(p -> p.manifest().name().equals(type)) || discovered.stream().anyMatch(p -> p.manifest().name().equals(type))) {
            throw new IllegalStateException("a connector type named " + type + " is already installed");
        }
        types.add(prototype);
        reapply(type);
        return () -> {
            if (types.remove(prototype)) {
                reapply(type);
            }
        };
    }

    private void reapply(String type) {
        for (Map.Entry<String, SourcesProperties.ConnectorSettings> e : List.copyOf(applied.entrySet())) {
            if (type.equals(e.getValue().plugin())) {
                apply(e.getKey(), e.getValue());
            }
        }
    }

    /**
     * A loaded module's connector extension, one way for every module: a plugin type the site's connector files name is installed as a
     * type ({@link #attachType}: those connectors start with it); any other is routed as a source of its own with {@code settings}
     * ({@link #attach(SourcePlugin, Map)}). A plugin that cannot run on its own ({@link com.ash.drishtiplatform.api.PluginNotConfigured}: it is
     * configured only by a connector, as a pack's optional live streams) is installed as a type too, whatever the order in
     * which the packs' connectors and the modules arrive: the module never fails for it, and a connector that names it later starts with it.
     */
    public Runnable attachExtension(SourcePlugin plugin, Map<String, String> settings) {
        String type = plugin.manifest().name();
        boolean named = applied.values().stream().anyMatch(c -> type.equals(c.plugin()));
        if (named) {
            return attachType(plugin);
        }
        try {
            return attach(plugin, settings);
        } catch (com.ash.drishtiplatform.api.PluginNotConfigured e) {
            LOG.info("module connector type {} needs a connector to configure it ({}): installed as a type, idle until one names it", type,
                    e.getMessage());
            return attachType(plugin);
        }
    }

    /**
     * The start state of a connector whose class is a module's that has not loaded yet: it starts when the modules have loaded (or fails as
     * any connector does). A state of the start, like {@code IDLE} or {@code FAILED}, never a health word: its health is DOWN in words.
     */
    public static final String WAITING = "WAITING";

    /** False until the server's modules have loaded ({@link #modulesLoaded}): a class not found until then is a module's still to come. */
    private volatile boolean modulesLoaded;

    /**
     * The server's modules have loaded (at start, after the module node's first load; once): the connectors that waited for a module's class
     * start now, and one whose class is still missing fails as any connector does (its words, the retry schedule).
     */
    public void modulesLoaded() {
        if (modulesLoaded) {
            return;
        }
        modulesLoaded = true;
        retryFailed();
    }

    /** A connector names a plugin type no jar and no loaded module brings (yet: a module's type, before the modules load). */
    static final class NoPlugin extends IllegalStateException {
        NoPlugin(String message) {
            super(message);
        }
    }

    /**
     * One rule for "installed but nothing to run with": a {@link com.ash.drishtiplatform.api.PluginNotConfigured}, or an optional class
     * ({@link com.ash.drishtiplatform.framework.common.support.OptionalAbsent}) still missing once the modules have loaded. Before that the class may yet come
     * ({@link #waitsForModules}), so the connector waits.
     */
    private boolean notConfigured(Throwable e) {
        return e instanceof com.ash.drishtiplatform.api.PluginNotConfigured || (modulesLoaded && e instanceof com.ash.drishtiplatform.framework.common.support.OptionalAbsent);
    }

    /** True when {@code e} says a class is not found while the modules are still to load (a module's engine or type named early). */
    private boolean waitsForModules(Throwable e) {
        if (modulesLoaded) {
            return false;
        }
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof ClassNotFoundException || t instanceof NoClassDefFoundError || t instanceof NoPlugin) {
                return true;
            }
        }
        return false;
    }

    /** Tries every failed connector again now (a module came: the class or type a connector named may be there now). */
    public void retryFailed() {
        for (String name : List.copyOf(failures.keySet())) {
            SourcesProperties.ConnectorSettings c = applied.get(name);
            if (c != null) {
                apply(name, c);
            }
        }
    }

    /** True when the source is a loaded module's, routed by {@link #attach}. */
    public boolean attached(String name) {
        return attached.contains(name);
    }

    /**
     * Routes a loaded module's source (a computed kind's provider) under its own name while the module is loaded
     * (docs/architecture/KERNEL_AND_MODULES.md section 12.3); the returned action takes it out of routing and stops it. A name already
     * routed is refused.
     */
    public Runnable attach(SourcePlugin plugin) {
        return attach(plugin, Map.of());
    }

    /** As {@link #attach(SourcePlugin)}, the source started with {@code settings} (a module's connector extension: its folders). */
    public Runnable attach(SourcePlugin plugin, Map<String, String> settings) {
        String name = plugin.manifest().name();
        synchronized (this) {
            if (plugins.containsKey(name)) {
                throw new IllegalStateException("a source named " + name + " is already routed");
            }
            try {
                plugin.start(new EngineSourceContext(SourcesProperties.ordered(settings), codec, clockFor(name), reader, hotSource));
            } catch (RuntimeException e) {
                throw e;
            } catch (Exception e) {
                throw new IllegalStateException("the module source " + name + " did not start: " + e.getMessage(), e);
            }
            swap(name, plugin);
            attached.add(name);
        }
        return () -> {
            synchronized (this) {
                if (plugins.get(name) != plugin) {
                    return;
                }
                attached.remove(name);
                swap(name, null);
            }
            closeQuietly(plugin);
        };
    }

    /** Stops a named connector and forgets its settings (its file was deleted). */
    public void remove(String name) {
        remove(name, SYSTEM);
    }

    /** As {@link #remove(String)}, recorded as {@code actor}'s shutdown. */
    public void remove(String name, String actor) {
        var lock = locks.computeIfAbsent(name, k -> new java.util.concurrent.locks.ReentrantLock());
        lock.lock();
        try {
            stopLocked(name, actor);
            applied.remove(name);
            statuses.remove(name);
            failures.remove(name);
            retry.forget(name);
            lost.remove(name);
        } finally {
            lock.unlock();
        }
    }

    private ConnectorStatus status(String name, String state, String problem) {
        ConnectorStatus st = new ConnectorStatus(state, problem, java.time.Instant.now());
        statuses.put(name, st);
        return st;
    }

    private void stopLocked(String name) {
        stopLocked(name, SYSTEM);
    }

    /**
     * {@code shutdown}: the instance out of routing at once, kept open for {@code connectors-drain} so reads in flight finish, then closed;
     * a suspended connector's held plugin the same. Harmless when nothing runs.
     */
    private void stopLocked(String name, String actor) {
        com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = machines.remove(name);
        Prepared p = prepared.remove(name);
        if (p != null) {
            closeQuietly(p.instance());                         // initialized, never started
        }
        SourcePlugin real = held.remove(name);
        SourcePlugin old = real != null ? real : plugins.get(name);
        com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine.Step close = () -> {
            if (old != null) {
                swap(name, null);
                unregister(name, old);
            }
        };
        com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine.Step step = () -> {
            if (old == null) {
                return;
            }
            long drain = props.connectorsDrain().toMillis();
            if (drain > 0 && !closing) {                              // at shutdown no new read arrives: nothing to drain for
                try {
                    Thread.sleep(drain);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            closeQuietly(old);
            LOG.info("connector {} stopped", name);
        };
        if (m == null) {
            try {
                close.run();
                step.run();
            } catch (Exception e) {
                LOG.warn("stopping {} failed", name, e);
            }
        } else {
            m.transition(com.ash.drishtiplatform.api.lifecycle.Transition.SHUTDOWN, actor, close, step);
        }
    }

    private static void closeQuietly(SourcePlugin p) {
        try {
            p.close();
        } catch (Exception e) {
            LOG.warn("closing {} failed", p.manifest().name(), e);
        }
    }

    /** The settings a named connector was last started (or switched off) with, if it is known. */
    public Optional<SourcesProperties.ConnectorSettings> applied(String name) {
        return Optional.ofNullable(applied.get(name));
    }

    /**
     * The kinds a named connector serves: its own list (a reactive connector's computed kinds; a file's {@code kinds:} is not read), and
     * those the resolution reads from it by name (a binding, a route, a pack template). Empty for a connector not known.
     */
    public java.util.Set<String> kindsOf(String name) {
        SourcesProperties.ConnectorSettings c = applied.get(name);
        java.util.Set<String> kinds = new java.util.LinkedHashSet<>();
        if (c != null && c.kinds() != null) {
            kinds.addAll(c.kinds());
        }
        SourceRouter router = reader.router;
        if (router != null) {
            kinds.addAll(router.kindsFor(name));
        }
        return kinds;
    }

    /**
     * The running connectors that serve the kinds of the named connector in its place: non-empty only when that connector is of an
     * internet plugin ({@link OfflineMode#reachesInternet}) and is off (switched off in its file, or offline mode), so its kinds are read
     * from these, such as the news-and-markets pack's {@code news-store} built from the captured snapshot. Sorted by name.
     */
    public List<String> standIns(String name) {
        SourcesProperties.ConnectorSettings c = applied.get(name);
        ConnectorStatus st = statuses.get(name);
        if (c == null || st == null || plugins.containsKey(name) || !("DISABLED".equals(st.state()) || OfflineMode.STATE.equals(st.state()))
                || !offline.reachesInternet(c.plugin()) || c.kinds() == null) {
            return List.of();
        }
        SourceRouter router = reader.router;
        if (router != null) {
            // its kinds (its own list, else those the resolution reads from it: a route, a pack template, a binding), each read from the
            // named connectors the resolution picks in its place (a plugin running as itself, such as demo, is not counted)
            java.util.Set<String> kinds = kindsOf(name);
            java.util.Set<String> out = new java.util.TreeSet<>();
            kinds.forEach(k -> router.picked(k).stream().map(p -> p.manifest().name())
                    .filter(other -> !other.equals(name) && applied.containsKey(other) && plugins.containsKey(other)).forEach(out::add));
            return List.copyOf(out);
        }
        // named connectors that run and list one of its kinds in their files (a plugin running as itself, such as demo, is not counted)
        return plugins.keySet().stream().filter(other -> !other.equals(name) && applied.containsKey(other)).filter(other -> {
            List<String> theirs = applied.get(other).kinds();
            SourcePlugin p = plugins.get(other);
            return c.kinds().stream().anyMatch(k -> theirs == null || theirs.isEmpty() ? p != null && p.manifest().serves(k) : theirs.contains(k));
        }).sorted().toList();
    }

    /**
     * The lakes the switched-on Delta and Iceberg connectors read: each one's {@code lake:}, and for a connector that still names its
     * {@code root} itself, the lake of that root (docs/guides/DATA_LAKE_GUIDE.md). The data inbox warns of a load into a lake not in it.
     */
    /**
     * The lake a Delta or Iceberg connector names ({@code lake:} in its settings, switched on or off), or null: another plugin, a
     * connector naming its {@code root} itself, or one not known. Cheap (no lake file read): the router asks it on every read.
     */
    public String lakeOf(String connector) {
        return lakeName(connector);
    }

    /**
     * Where a Delta or Iceberg connector reads {@code kind}: the table's location as its plugin is given it ({@code <root>/<domain>/<folder>},
     * the lake file's entry or the connector's own path), absolute for a local lake; empty for another plugin or a catalog lake.
     */
    public Optional<String> tableOf(String connector, String kind) {
        SourcesProperties.ConnectorSettings c = connector == null ? null : applied.get(connector);
        if (c == null || !com.ash.drishtiplatform.lake.config.ConnectorLake.PLUGINS.contains(c.plugin())) {
            return Optional.empty();
        }
        Map<String, String> own;
        try {
            own = ownSettings(connector, c);
        } catch (RuntimeException e) {                 // a secret not set, a lake not known: the connector's own status says why
            return Optional.empty();
        }
        String root = own.get("root");
        if (root == null || root.isBlank()) {
            return Optional.empty();
        }
        String domain = own.getOrDefault("domain", "");
        String folder = own.getOrDefault("table." + kind, kind);
        return Optional.of(com.ash.drishtiplatform.framework.common.resolution.TableCatalogue.locate(root, domain, folder));
    }

    private String lakeName(String connector) {
        SourcesProperties.ConnectorSettings c = connector == null ? null : applied.get(connector);
        if (c == null || !com.ash.drishtiplatform.lake.config.ConnectorLake.PLUGINS.contains(c.plugin()) || c.settings() == null) {
            return null;
        }
        String lake = c.settings().get(com.ash.drishtiplatform.lake.config.ConnectorLake.LAKE);
        return lake == null || lake.isBlank() ? null : lake.strip();
    }

    public java.util.Set<String> lakesRead() {
        java.util.Set<String> out = new java.util.TreeSet<>();
        java.util.Map<String, String> byRoot = lakesByRoot();
        applied.forEach((name, c) -> {
            if (isLakeConnector(c) && !Boolean.FALSE.equals(c.enabled())) {
                String lake = lakeOfConnector(c, byRoot);
                if (lake != null) {
                    out.add(lake);
                }
            }
        });
        return out;
    }

    /**
     * The enabled Delta or Iceberg connectors that serve {@code kind}, one entry each, in connector-name order: the lake it reads (its
     * {@code lake:}, or the lake whose root is its {@code root:}), or null when that is not known. The data inbox loads into the lake of a
     * kind that has exactly one such connector and a known lake (DATA_LAKE_GUIDE.md section 4).
     */
    public java.util.List<String> lakesServing(String kind) {
        java.util.List<String> out = new java.util.ArrayList<>();
        if (kind == null) {
            return out;
        }
        java.util.Map<String, String> byRoot = lakesByRoot();
        java.util.Set<String> unmanaged = unmanagedLakes();
        new java.util.TreeMap<>(applied).forEach((name, c) -> {
            if (!isLakeConnector(c) || Boolean.FALSE.equals(c.enabled())) {
                return;
            }
            SourcePlugin p = plugins.get(name);
            boolean serves = !c.kinds().isEmpty() ? c.kinds().contains(kind) : p != null && p.manifest().kinds().contains(kind);
            if (serves) {
                String lake = lakeOfConnector(c, byRoot);
                out.add(lake != null && unmanaged.contains(lake) ? null : lake);        // an unmanaged lake is read, never loaded into: not known as a target
            }
        });
        return out;
    }

    private static boolean isLakeConnector(SourcesProperties.ConnectorSettings c) {
        return c != null && com.ash.drishtiplatform.lake.config.ConnectorLake.PLUGINS.contains(c.plugin()) && c.settings() != null;
    }

    private static String lakeOfConnector(SourcesProperties.ConnectorSettings c, java.util.Map<String, String> byRoot) {
        String lake = c.settings().get(com.ash.drishtiplatform.lake.config.ConnectorLake.LAKE);
        if (lake != null && !lake.isBlank()) {
            return lake.strip();
        }
        return c.settings().get("root") != null ? byRoot.get(normal(c.settings().get("root"))) : null;
    }

    private static java.util.Set<String> unmanagedLakes() {
        java.util.Set<String> out = new java.util.HashSet<>();
        try {
            com.ash.drishtiplatform.lake.config.Lakes.current(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime()).all().values().stream()
                    .filter(l -> !l.managed()).forEach(l -> out.add(l.name()));
        } catch (IllegalArgumentException | java.io.UncheckedIOException e) {
            LOG.debug("the lakes cannot be read for the unmanaged check: {}", e.getMessage());
        }
        return out;
    }

    private static java.util.Map<String, String> lakesByRoot() {
        java.util.Map<String, String> byRoot = new java.util.HashMap<>();
        try {
            com.ash.drishtiplatform.lake.config.Lakes.current(com.ash.drishtiplatform.framework.lakehost.DrishtiLake.runtime()).all().values().forEach(l -> byRoot.putIfAbsent(normal(l.root()), l.name()));
        } catch (IllegalArgumentException | java.io.UncheckedIOException e) {
            LOG.debug("the lakes cannot be read for the connectors' lakes: {}", e.getMessage());
        }
        return byRoot;
    }

    private static String normal(String root) {
        if (root == null || root.contains("://")) {
            return root == null ? "" : root.replaceAll("/+$", "");
        }
        try {
            return java.nio.file.Path.of(root).toAbsolutePath().normalize().toString();
        } catch (RuntimeException e) {
            return root;
        }
    }

    /** Offline mode as the server started with it. */
    public OfflineMode offline() {
        return offline;
    }

    public Map<String, ConnectorStatus> connectorStatuses() {
        return Map.copyOf(statuses);
    }

    /**
     * Since when the data of a kind (or of a source by its name) has been behind: the oldest last update among the sources that serve it and
     * are past their {@code stale-after}, by the same rule as {@link #freshness}; empty when none is stale (or none says).
     */
    public java.util.Optional<java.time.Instant> staleSince(String kindOrSource) {
        if (kindOrSource == null) {
            return java.util.Optional.empty();
        }
        java.time.Instant oldest = null;
        for (SourcePlugin p : plugins.values()) {
            String name = p.manifest().name();
            if (!name.equals(kindOrSource) && !p.manifest().kinds().contains(kindOrSource)) {
                continue;
            }
            Freshness f = freshness(name);
            if (f.stale() && f.lastUpdate() != null && (oldest == null || f.lastUpdate().isBefore(oldest))) {
                oldest = f.lastUpdate();
            }
        }
        return java.util.Optional.ofNullable(oldest);
    }

    /** Freshness of the source a document names ({@code provenance.source}), as of now. */
    public Freshness freshness(String source) {
        SourcePlugin p = source == null ? null : bySource.get(source);
        java.time.Instant last = null;
        if (p != null) {
            try {
                last = p.lastUpdate();
            } catch (RuntimeException e) {
                last = null;
            }
        }
        java.time.Duration after = source == null ? null : staleAfter.get(source);
        boolean stale = after != null && last != null && java.time.Duration.between(last, java.time.Instant.now()).compareTo(after) > 0;
        return new Freshness(source, last, after, stale);
    }

    /** The connector a document's {@code provenance.source} names: a connector's own name or the system-of-record name it serves. */
    /**
     * Whether the connector is one of a union: its setting {@code union: true} says it holds one slice of its kinds (one source
     * system of several, ids unique across them), so a read, a search, a type-ahead and a BI table ask every union connector of
     * the kind together rather than the first that holds the date.
     */
    public boolean union(String connector) {
        return connector != null && unions.contains(connector);
    }

    public Optional<SourcePlugin> connector(String source) {
        return source == null ? Optional.empty() : Optional.ofNullable(bySource.get(source));
    }

    /**
     * As {@link #connector(String)}, waiting up to {@code wait} while the named connector is being started or restarted (a retry, a changed
     * file): it is out of routing for its drain and its start, and a read in that window gets the started connector instead of a "not
     * running" error. A connector that is simply not there is answered at once.
     */
    public Optional<SourcePlugin> connector(String source, java.time.Duration wait) {
        Optional<SourcePlugin> now = connector(source);
        var lock = source == null ? null : locks.get(source);
        if (now.isPresent() || lock == null || !lock.isLocked() || lock.isHeldByCurrentThread()) {
            return now;
        }
        try {
            if (lock.tryLock(wait.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)) {
                lock.unlock();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return connector(source);
    }

    /**
     * The connectors of {@code kind} (by their file's kinds, or {@code routed}, the one the kind is routed to) that are out of routing
     * because they are being started or restarted right now (a changed file, a retry): a read of the kind waits for them (QA2-202).
     */
    public List<String> restartingFor(String kind, String routed) {
        List<String> out = new ArrayList<>();
        locks.forEach((name, lock) -> {
            if (lock.isLocked() && !lock.isHeldByCurrentThread() && plugins.get(name) == null) {
                SourcesProperties.ConnectorSettings c = applied.get(name);
                // a connector whose file names no kinds (a samples connector: it serves what its folders hold) may hold any kind
                if (name.equals(routed) || (c != null && (c.kinds().isEmpty() || c.kinds().contains(kind)))) {
                    out.add(name);
                }
            }
        });
        return out;
    }

    /**
     * The connectors still starting, by name (sorted): those that wait for a module's class ({@link #WAITING}) and those being started or
     * restarted right now (out of routing for their drain and start). A read of their kinds now could find no source, so readiness waits
     * for them (bounded) and Health lists them as {@code connectorsStarting}. A failed or lost connector is not starting, also while the
     * retry board starts it again: it is the board's, and a source that stays away must not take the node out of service on every retry.
     */
    public List<String> connectorsStarting() {
        java.util.TreeSet<String> out = new java.util.TreeSet<>();
        statuses.forEach((name, s) -> {
            if (WAITING.equals(s.state())) {
                out.add(name);
            }
        });
        locks.forEach((name, lock) -> {
            if (lock.isLocked() && plugins.get(name) == null && !retry.failing(name) && (applied.containsKey(name) || plainInstances.containsKey(name))) {
                out.add(name);
            }
        });
        return List.copyOf(out);
    }

    /** Waits, at most {@code wait} in all, until none of the named connectors is being started or restarted. */
    public void awaitStarted(List<String> names, java.time.Duration wait) {
        long deadline = System.nanoTime() + wait.toNanos();
        for (String n : names) {
            var lock = locks.get(n);
            long left = deadline - System.nanoTime();
            if (lock == null || lock.isHeldByCurrentThread() || left <= 0) {
                continue;
            }
            try {
                if (lock.tryLock(left, java.util.concurrent.TimeUnit.NANOSECONDS)) {
                    lock.unlock();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    public Optional<SourcePlugin> plugin(String name) {
        return Optional.ofNullable(plugins.get(name));
    }

    public Collection<SourcePlugin> plugins() {
        return plugins.values();
    }

    public Map<String, String> failures() {
        return Map.copyOf(failures);
    }

    // -- the lifecycle of named connectors (docs/architecture/LIFECYCLE.md section 4) ---------------------------------------------------

    private com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine newMachine(String name) {
        com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = new com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine(
                com.ash.drishtiplatform.api.lifecycle.Lifecycle.Type.CONNECTOR, name, java.time.Clock.systemUTC(), props.connectorsDrain());
        lifecycleListeners.forEach(m::listen);
        machines.put(name, m);
        return m;
    }

    /**
     * A connector the server's start brought up side by side (not through {@code apply}): its machine, taken through the table's own
     * transitions to RUNNING, so Admin and the lifecycle routes (state, suspend, resume, shutdown) treat it as any connector.
     */
    private void adopt(String name) {
        com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = newMachine(name);
        m.transition(com.ash.drishtiplatform.api.lifecycle.Transition.INIT, SYSTEM, null);
        m.transition(com.ash.drishtiplatform.api.lifecycle.Transition.START, SYSTEM, null);
    }

    /** Hears every connector transition (the server audits them and announces them to the cluster). */
    public void onLifecycle(com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine.Listener l) {
        lifecycleListeners.add(l);
        machines.values().forEach(m -> m.listen(l));
    }

    /** The connector's lifecycle state: NEW when it has none here (never started, disabled, offline). */
    public com.ash.drishtiplatform.api.lifecycle.LifecycleState lifecycleState(String name) {
        com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = machines.get(name);
        return m == null ? com.ash.drishtiplatform.api.lifecycle.LifecycleState.NEW : m.state();
    }

    /** The connector's machine, if it has one here (Admin's row: state, since, by). */
    public Optional<com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine> machine(String name) {
        return Optional.ofNullable(machines.get(name));
    }

    /** The named connector as the kernel's one {@link com.ash.drishtiplatform.api.lifecycle.Lifecycle} contract. */
    public com.ash.drishtiplatform.api.lifecycle.Lifecycle lifecycle(String name) {
        return new ConnectorLifecycle(this, name);
    }

    /** {@code init} from Admin: the connector's settings read and validated, secrets resolved, a fresh instance made; nothing started. */
    public com.ash.drishtiplatform.api.lifecycle.LifecycleState init(String name, String actor) {
        SourcesProperties.ConnectorSettings c = known(name);
        var lock = locks.computeIfAbsent(name, k -> new java.util.concurrent.locks.ReentrantLock());
        lock.lock();
        try {
            com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = machines.get(name);
            if (m != null && m.state() != com.ash.drishtiplatform.api.lifecycle.LifecycleState.SHUTDOWN
                    && m.state() != com.ash.drishtiplatform.api.lifecycle.LifecycleState.FAILED) {
                m.transition(com.ash.drishtiplatform.api.lifecycle.Transition.INIT, actor, null);          // refused: it has been initialized
            }
            stopLocked(name, actor);
            ConnectorStatus st = initLocked(name, c, actor);
            if (st != null) {
                throw new IllegalStateException("connector " + name + " cannot be initialized: " + st.problem());
            }
            return lifecycleState(name);
        } finally {
            lock.unlock();
        }
    }

    /** {@code start} from Admin: an initialized connector started; one that is shut down (or never ran) initialized and started. */
    public ConnectorStatus start(String name, String actor) {
        SourcesProperties.ConnectorSettings c = known(name);
        var lock = locks.computeIfAbsent(name, k -> new java.util.concurrent.locks.ReentrantLock());
        lock.lock();
        try {
            com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = machines.get(name);
            if (m != null && m.state() == com.ash.drishtiplatform.api.lifecycle.LifecycleState.INITIALISED) {
                return startLocked(name, actor);
            }
            if (m != null && (m.state() == com.ash.drishtiplatform.api.lifecycle.LifecycleState.RUNNING
                    || m.state() == com.ash.drishtiplatform.api.lifecycle.LifecycleState.SUSPENDED)) {
                m.transition(com.ash.drishtiplatform.api.lifecycle.Transition.START, actor, null);         // refused, naming the state
            }
            retry.forget(name);
            lost.remove(name);
            return applyLocked(name, c, actor);
        } finally {
            lock.unlock();
        }
    }

    /**
     * {@code suspend}: a stand-in takes the connector's place at once (new reads answer {@code 503 DRS-1037}), reads in flight finish, then the
     * plugin stops pulling ({@link SourcePlugin#suspend}); its instance, offsets, caches and pools are kept, idle.
     */
    public ConnectorStatus suspend(String name, String actor) {
        var lock = locks.computeIfAbsent(name, k -> new java.util.concurrent.locks.ReentrantLock());
        lock.lock();
        try {
            com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = runningMachine(name, com.ash.drishtiplatform.api.lifecycle.Transition.SUSPEND);
            SourcePlugin real = plugins.get(name);
            SourcePlugin standIn = SuspendedSource.of(real, m);
            m.transition(com.ash.drishtiplatform.api.lifecycle.Transition.SUSPEND, actor, () -> {
                held.put(name, real);
                swap(name, standIn);
                bySource.replaceAll((k, v) -> v == real ? standIn : v);
            }, () -> {
                try {
                    real.suspend();
                } catch (RuntimeException e) {
                    putBack(name, real);                       // it could not stop pulling: it serves on as it was
                    throw e;
                }
            });
            return status(name, "SUSPENDED", "suspended by " + (actor == null || actor.isBlank() ? SYSTEM : actor));
        } finally {
            lock.unlock();
        }
    }

    /** {@code resume}: the plugin carries on pulling from its kept offsets and takes its place back; nothing is reloaded. */
    public ConnectorStatus resume(String name, String actor) {
        var lock = locks.computeIfAbsent(name, k -> new java.util.concurrent.locks.ReentrantLock());
        lock.lock();
        try {
            com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = machines.get(name);
            if (m == null) {
                throw new com.ash.drishtiplatform.api.lifecycle.LifecycleRefused(com.ash.drishtiplatform.api.lifecycle.Lifecycle.Type.CONNECTOR, name,
                        com.ash.drishtiplatform.api.lifecycle.LifecycleState.NEW, com.ash.drishtiplatform.api.lifecycle.Transition.RESUME);
            }
            m.transition(com.ash.drishtiplatform.api.lifecycle.Transition.RESUME, actor, () -> {
                SourcePlugin real = held.get(name);
                real.resume();
                putBack(name, real);
            });
            return status(name, "RUNNING", null);
        } finally {
            lock.unlock();
        }
    }

    /** {@code shutdown}: as a removal, but the connector's settings are kept, so a later start brings it back as it was configured. */
    public void shutdown(String name, String actor) {
        var lock = locks.computeIfAbsent(name, k -> new java.util.concurrent.locks.ReentrantLock());
        lock.lock();
        try {
            stopLocked(name, actor);
            failures.remove(name);
            retry.forget(name);
            lost.remove(name);
            status(name, "SHUTDOWN", "shut down by " + (actor == null || actor.isBlank() ? SYSTEM : actor));
        } finally {
            lock.unlock();
        }
    }

    private void putBack(String name, SourcePlugin real) {
        held.remove(name);
        swap(name, real);
        bySource.replaceAll((k, v) -> SuspendedSource.unwrap(v) == real ? real : v);
    }

    private com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine runningMachine(String name, com.ash.drishtiplatform.api.lifecycle.Transition t) {
        com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = machines.get(name);
        if (m == null) {
            ConnectorStatus st = statuses.get(name);
            throw new com.ash.drishtiplatform.api.lifecycle.LifecycleRefused(com.ash.drishtiplatform.api.lifecycle.Lifecycle.Type.CONNECTOR, name,
                    com.ash.drishtiplatform.api.lifecycle.LifecycleState.NEW, t, "it is not running here" + (st == null ? "" : " (" + st.state().toLowerCase(java.util.Locale.ROOT) + ")"));
        }
        if (m.state() != com.ash.drishtiplatform.api.lifecycle.LifecycleState.RUNNING) {
            m.transition(t, SYSTEM, null);                         // refused by the table, naming the state
        }
        if (plugins.get(name) == null || SuspendedSource.is(plugins.get(name))) {
            m.refuse(t, SYSTEM, "it is being restarted; try again in a moment");
        }
        return m;
    }

    private SourcesProperties.ConnectorSettings known(String name) {
        SourcesProperties.ConnectorSettings c = applied.get(name);
        if (c == null) {
            throw new IllegalArgumentException("no connector named " + name + " is configured here");
        }
        return c;
    }

    /** The guard with another bound: a test's, so that an answer is never late on a loaded machine (the late path has its own test). */
    SourceRegistry healthCalls(com.ash.drishtiplatform.framework.common.lifecycle.HealthCalls calls) {
        this.checks = calls;
        return this;
    }

    /**
     * The connector's health (docs/architecture/LIFECYCLE.md section 7), from what the registry already knows: its state, then the plugin's
     * own check through the one guard ({@link com.ash.drishtiplatform.framework.common.lifecycle.HealthCalls}: bounded, one call in flight, a throw or a late
     * answer DEGRADED in words). A stream connector waiting for its broker is DEGRADED for that one reason ("live updates paused"), which
     * every roll-up skips. A connector waiting for a module's class ({@link #WAITING}, a start state, not a health word) is DOWN in words
     * until the modules have loaded.
     */
    public com.ash.drishtiplatform.api.engine.Health health(String name) {
        java.time.Instant now = java.time.Instant.now();
        com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = machines.get(name);
        SourcePlugin p = plugins.get(name);
        if (m != null && m.state() == com.ash.drishtiplatform.api.lifecycle.LifecycleState.SUSPENDED) {
            return com.ash.drishtiplatform.api.engine.Health.suspended(now, "suspended by " + m.by() + " at " + m.since());
        }
        if (m == null ? p == null : m.state() != com.ash.drishtiplatform.api.lifecycle.LifecycleState.RUNNING) {
            ConnectorStatus st = statuses.get(name);
            String why = st == null ? "not started here" : st.state().toLowerCase(java.util.Locale.ROOT) + (st.problem() == null ? "" : ": " + st.problem());
            return com.ash.drishtiplatform.api.engine.Health.down(now, why);
        }
        if (p == null) {
            return com.ash.drishtiplatform.api.engine.Health.down(now, "not routed");
        }
        return checks.bounded(name, p::health);
    }

    /**
     * The connector's activity (docs/architecture/LIFECYCLE.md section 7): the router's own read counters ({@link SourceStats}: reads, errors,
     * latency, the one place reads are counted) with the refusals of its machine, the plugin's cache counters and its backlog. A snapshot.
     */
    public com.ash.drishtiplatform.api.lifecycle.ComponentStats stats(String name) {
        com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine m = machines.get(name);
        com.ash.drishtiplatform.api.lifecycle.ComponentStats own = m == null ? com.ash.drishtiplatform.api.lifecycle.ComponentStats.empty(java.time.Instant.now()) : m.stats();
        SourceRouter router = reader.router;
        SourceStats.Snapshot r = router == null ? SourceStats.Snapshot.NONE : router.stats().of(name);
        SourcePlugin p = held.getOrDefault(name, plugins.get(name));
        long hits = 0;
        long misses = 0;
        long backlog = -1;
        if (p != null) {
            try {
                Map<String, Object> c = p.cacheStats();
                hits = c.get("hits") instanceof Number n ? n.longValue() : 0;
                misses = c.get("misses") instanceof Number n ? n.longValue() : 0;
                backlog = p.backlog();
            } catch (RuntimeException e) {
                // counters are best effort; the health says what is wrong
            }
        }
        com.ash.drishtiplatform.api.lifecycle.ComponentStats.Counts total = new com.ash.drishtiplatform.api.lifecycle.ComponentStats.Counts(r.reads(), r.errors(),
                own.total().refusals(), r.found() + own.total().rowsRead(), own.total().rowsWritten(), own.total().bytes(), hits, misses);
        java.time.Instant last = r.lastAt();
        if (own.lastActivity() != null && (last == null || own.lastActivity().isAfter(last))) {
            last = own.lastActivity();
        }
        try {
            java.time.Instant pulled = p == null ? null : p.lastUpdate();
            if (pulled != null && (last == null || pulled.isAfter(last))) {
                last = pulled;
            }
        } catch (RuntimeException e) {
            // as above
        }
        return new com.ash.drishtiplatform.api.lifecycle.ComponentStats(own.since(), total, own.window().plus(r.window()), own.windowLength(),
                r.latency(), Math.max(0, backlog), own.inFlight(), last);
    }

    /** The scheduler a connector's context hands out: one per connector name from the server's clocks, else the registry's own pool. */
    private ScheduledExecutorService clockFor(String name) {
        return clocks == null ? scheduler : clocked.computeIfAbsent(name, n -> clocks.forSource(n, scheduler));
    }

    @Override
    public void close() {
        closing = true;
        clocked.values().forEach(ScheduledExecutorService::shutdown);    // the connectors' jobs go; a run in flight finishes
        scheduler.shutdown();                                         // a retry in flight finishes (its audit write is not interrupted); no new one starts
        try {
            scheduler.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        held.values().forEach(p -> {
            try {
                p.close();
            } catch (Exception e) {
                LOG.warn("closing {} failed", p.manifest().name(), e);
            }
        });
        plugins.values().forEach(p -> {
            try {
                p.close();
            } catch (Exception e) {
                LOG.warn("closing {} failed", p.manifest().name(), e);
            }
        });
        scheduler.shutdownNow();
    }
}
