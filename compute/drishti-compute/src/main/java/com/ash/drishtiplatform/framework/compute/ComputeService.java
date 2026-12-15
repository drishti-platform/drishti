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
package com.ash.drishtiplatform.framework.compute;

import com.ash.drishtiplatform.framework.compute.approval.ApprovalItem;
import com.ash.drishtiplatform.framework.compute.approval.ApprovalRequest;
import com.ash.drishtiplatform.framework.compute.approval.Approvals;
import com.ash.drishtiplatform.framework.compute.cluster.FanOut;
import com.ash.drishtiplatform.framework.compute.cluster.PeerTransport;
import com.ash.drishtiplatform.framework.compute.env.Environments;
import com.ash.drishtiplatform.framework.compute.env.LockFile;
import com.ash.drishtiplatform.framework.compute.env.Requires;
import com.ash.drishtiplatform.framework.compute.worker.Scratch;
import com.ash.drishtiplatform.framework.compute.worker.Sdk;
import com.ash.drishtiplatform.api.engine.Worker;
import com.ash.drishtiplatform.api.engine.WorkerSpec;
import com.ash.drishtiplatform.api.engine.Workers;
import com.ash.drishtiplatform.api.engine.EngineException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The compute supervisor (docs/guides/rupaka/README.md): this node's pools of out-of-process Python workers, the fan-out of one
 * request over many workers and nodes, the locked environments pools run in and the approval that gates them. Generic: nothing here knows
 * about VaR or pricing; a reactive connector (DATA_ARCHITECTURE.md › Reactive connectors, section 16) hands it requests with inputs already read and masked as
 * the viewer.
 *
 * <p>There is no limit on workers in the code: each pool's {@code workers.max} on this node is configuration, every node of a cluster has
 * its own count ({@code compute.nodes.<node>.pools.<pool>.workers}), and {@link #fanOut} spreads one request's chunks over all of them.
 */
public final class ComputeService implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(ComputeService.class);

    private final ReentrantLock lifecycle = new ReentrantLock();     // start and close
    private final ComputeSettings settings;
    private final String node;
    private final Path configDir;
    private final Environments environments;
    private final com.ash.drishtiplatform.api.engine.host.process.Supervisor supervisor;
    private volatile Workers workers;                 // the node's worker seam for the pools: the supervisor's, under the one cap
    private final Approvals approvals;
    private final PeerTransport peers;
    private final Map<String, Pool> pools = new ConcurrentHashMap<>();
    /** The pools modules brought (their Python compute), by name: added when a module loads, withdrawn when it unloads. */
    private final Map<String, PoolSettings> modulePools = new ConcurrentHashMap<>();
    private final ArrayDeque<Map<String, Object>> recent = new ArrayDeque<>();
    private final Map<String, ComputeHandle> live = new ConcurrentHashMap<>();
    private volatile Path sdk;
    private volatile Thread ticker;
    private volatile boolean started;

    /**
     * @param settings the compute settings
     * @param node this node's name (its Drishti*net id, or {@code local})
     * @param configDir the folder pool lock files are relative to ({@code config/compute})
     * @param approvals the approval of requirements
     * @param peers the other nodes serving pools ({@link PeerTransport#NONE} off a cluster)
     * @param supervisor the node's one worker supervisor, over the interpreter of {@code drishti.python}: it runs the environments' checks as jobs
     */
    public ComputeService(ComputeSettings settings, String node, Path configDir, Approvals approvals, PeerTransport peers,
            com.ash.drishtiplatform.api.engine.host.process.Supervisor supervisor) {
        this.settings = settings;
        this.node = node == null || node.isBlank() ? "local" : node;
        this.configDir = configDir;
        this.environments = new Environments(settings, supervisor);
        this.supervisor = supervisor;
        this.workers = supervisor.workersFor("compute", settings.root());
        this.approvals = approvals;
        this.peers = peers == null ? PeerTransport.NONE : peers;
        if (approvals != null) {
            approvals.onDecision(this::decided);
        }
    }

    public ComputeSettings settings() {
        return settings;
    }

    /** The worker seam the pools start their processes through: the node's one supervisor behind the node's one cap (before {@link #start}). */
    public ComputeService workers(Workers w) {
        this.workers = w;
        return this;
    }

    public Environments environments() {
        return environments;
    }

    public Approvals approvals() {
        return approvals;
    }

    /** The folder pool lock files are relative to ({@code config/compute}). */
    public Path configDir() {
        return configDir;
    }

    public String node() {
        return node;
    }

    public boolean enabled() {
        return settings.enabled();
    }

    /** Where a request that asked to keep its results has them ({@code <compute root>/results/<request id>/}); swept at start. */
    public Path resultsRoot() {
        return settings.root().resolve("results");
    }

    /**
     * Starts the supervisor: removes scratch folders a crash left, extracts the SDK, makes the pools, files approval requests for pools
     * whose environment is not approved, and starts each pool's minimum of workers. Off ({@code compute.enabled: false}): nothing starts.
     */
    public ComputeService start() {
        lifecycle.lock();                              // not synchronized: starting does file IO (virtual threads)
        try {
            if (started || !settings.enabled()) {
                return this;
            }
            try {
                Files.createDirectories(settings.root());
                Files.createDirectories(settings.work().resolve("tmp"));
            } catch (IOException e) {
                throw new UncheckedIOException("could not create " + settings.root(), e);
            }
            int swept = Scratch.sweep(settings.scratch());
            if (swept > 0) {
                LOG.info("compute: removed {} scratch folder(s) left by an earlier run", swept);
            }
            int kept = Scratch.sweep(resultsRoot());
            if (kept > 0) {
                LOG.info("compute: removed {} kept result folder(s) left by an earlier run", kept);
            }
            int stale = Scratch.sweep(settings.root().resolve("frames").resolve("in"));      // the frame engine's input files a crash left
            if (stale > 0) {
                LOG.info("compute: removed {} frame input folder(s) left by an earlier run", stale);
            }
            try {
                Files.createDirectories(settings.root().resolve("frames").resolve("in"));
            } catch (IOException e) {
                throw new UncheckedIOException("could not create " + settings.root().resolve("frames").resolve("in"), e);
            }
            sdk = Sdk.install(settings.sdk());
            for (PoolSettings p : allPools()) {
                pools.put(p.name(), new Pool(p, settings, node, () -> workerSet(p), this::finished));
                if (!p.systemEnvironment() && approvals != null) {
                    try {
                        approvals.request("pool:" + p.name(), poolItems(p), "compute.yaml");
                    } catch (RuntimeException e) {
                        LOG.warn("compute: pool {}: {}", p.name(), e.getMessage());
                    }
                }
            }
            started = true;
            ticker = Thread.ofPlatform().daemon().name("compute-supervisor").start(this::tickLoop);
            LOG.info("compute: on, node {}, {} pool(s): {} (settings {}, data {})", node, pools.size(), describePools(), settings.origin(), settings.root());
            return this;
        } finally {
            lifecycle.unlock();
        }
    }

    private String describePools() {
        List<String> out = new ArrayList<>();
        allPools().forEach(p -> out.add(p.name() + " " + p.workersMin() + ".." + p.workersMax() + " " + p.mode().resolved().name().toLowerCase(Locale.ROOT)));
        return String.join(", ", out);
    }

    private void tickLoop() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                Thread.sleep(1000);
                for (Pool p : pools.values()) {
                    if (ready(p.settings()).isEmpty()) {
                        p.tick();
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException e) {
                LOG.warn("compute: the supervisor's tick failed once: {}", e.getMessage());
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ environments

    /**
     * Runs the package check of a pack's functions as a supervisor job ({@code drishti_engine_python.packages}, reading the manifest at
     * {@code manifestJson}): its one JSON line {@code {python, ok, functions: {ref: null | words}}}. Empty when compute has not started or the job
     * could not run (the workers check the entries again when they start). Nothing is installed.
     */
    public Optional<String> packagesCheck(Path manifestJson, List<String> pythonPath) {
        Path code = sdk;
        if (code == null) {
            return Optional.empty();
        }
        try {
            Path work = Files.createDirectories(settings.work().resolve("tmp"));
            String name = "packages-" + Integer.toHexString(manifestJson.toAbsolutePath().toString().hashCode());
            Path out = work.resolve(name + ".log");
            Files.deleteIfExists(out);
            List<Path> path = new ArrayList<>(List.of(code));
            pythonPath.forEach(x -> path.add(Path.of(x)));
            com.ash.drishtiplatform.api.engine.host.process.JobResult r = supervisor.job(new com.ash.drishtiplatform.api.engine.host.process.JobSpec(name,
                    WorkerSpec.Kind.PYTHON, "drishti_engine_python.packages", List.of("--manifest", manifestJson.toAbsolutePath().toString()), work, path, out,
                    java.time.Duration.ofSeconds(60), name));
            if (!r.ok() || !Files.exists(out)) {
                LOG.warn("compute: the package check of {} did not run: {}", manifestJson.getFileName(), r.tail());
                return Optional.empty();
            }
            return Files.readAllLines(out, java.nio.charset.StandardCharsets.UTF_8).stream().filter(l -> l.startsWith("{")).reduce((a, b) -> b);
        } catch (IOException | EngineException e) {
            LOG.warn("compute: the package check of {} did not run: {}", manifestJson.getFileName(), e.getMessage());
            return Optional.empty();
        }
    }

    /** The approval items of a pool's locked environment. */
    public List<ApprovalItem> poolItems(PoolSettings p) {
        return new Requires(p.locked(), List.of(), List.of()).items(configDir);
    }

    /** The package the worker started before {@code drishti_engine_python}: an engine entry in it switches its pool off, in words. */
    private static final String RETIRED_PACKAGE = "drishti_compute.";

    /** Why the pool's engines cannot be loaded (an entry of the retired package, with its replacement), or empty. */
    private static Optional<String> retired(PoolSettings p) {
        return p.engines().stream().filter(e -> e.startsWith(RETIRED_PACKAGE)).findFirst()
                .map(e -> "engine " + e + " is retired; use drishti_engine_python." + e.substring(RETIRED_PACKAGE.length()));
    }

    /** Why the pool cannot run now (retired engine, not approved, not built), or empty when it can. */
    public Optional<String> ready(PoolSettings p) {
        Optional<String> gone = retired(p);
        if (gone.isPresent()) {
            return gone;
        }
        if (p.systemEnvironment()) {
            return Optional.empty();
        }
        try {
            if (approvals == null) {
                return Optional.of("no approval store: a locked environment cannot be approved");
            }
            Approvals.Status s = approvals.status("pool:" + p.name(), poolItems(p));
            if (!s.approved()) {
                return Optional.of(s.words());
            }
            String id = Environments.id(p.locked().version(), lock(p));
            if (!environments.built(id)) {
                return Optional.of("its environment " + id + " is approved but not built"
                        + environments.lastFailure(id).map(f -> " (the last build failed: " + f + ")").orElse(": Admin → Compute → Build"));
            }
            return Optional.empty();
        } catch (RuntimeException e) {
            return Optional.of(e.getMessage());
        }
    }

    private LockFile lock(PoolSettings p) {
        return new Requires(p.locked(), List.of(), List.of()).lock(configDir);
    }

    /** Builds a pool's approved environment (an administrator's action, or automatic after approval with {@code build: on-approval}). */
    public Environments.Built build(String pool, String by) {
        PoolSettings p = settings.pool(pool);
        if (p.systemEnvironment()) {
            throw new ComputeException(ComputeException.Code.REFUSED, "pool " + pool + " runs in the site's interpreter: there is nothing to build");
        }
        Approvals.Status s = approvals == null ? null : approvals.status("pool:" + pool, poolItems(p));
        if (s == null || !s.approved()) {
            throw new ComputeException(ComputeException.Code.REFUSED, "pool " + pool + ": " + (s == null ? "no approval store" : s.words())
                    + "; nothing is built before it is approved");
        }
        return environments.build(p.locked(), lock(p), by);
    }

    private void decided(ApprovalRequest r) {
        if (!ApprovalRequest.APPROVED.equals(r.state()) || !"on-approval".equals(settings.build()) || !r.subject().startsWith("pool:")) {
            return;
        }
        String pool = r.subject().substring(5);
        if (poolSettings(pool).isPresent()) {
            Thread.ofVirtual().name("compute-build-" + pool).start(() -> {
                try {
                    build(pool, "on-approval");
                } catch (RuntimeException e) {
                    LOG.warn("compute: building pool {}'s environment after its approval failed: {}", pool, e.getMessage());
                }
            });
        }
    }

    /**
     * The pool's worker set on the node's supervisor: checked at the first request (the environment approved, built and verified, its libraries
     * there), then the supervisor starts, watches and ends the processes. The worker's environment is the supervisor's (nothing inherited but the
     * system path; no tokens, no credentials; temp files under its own folder); the SDK is on its code path, a locked environment's libraries and
     * the pool's extra folders reach it as arguments.
     */
    private Worker workerSet(PoolSettings p) {
        List<String> args = new ArrayList<>(List.of("--engines", String.join(",", p.engines())));
        Optional<String> gone = retired(p);
        if (gone.isPresent()) {
            throw new ComputeException(ComputeException.Code.REFUSED, "compute pool " + p.name() + ": " + gone.get());
        }
        if (!p.systemEnvironment()) {
            Optional<String> why = ready(p);
            if (why.isPresent()) {
                throw new ComputeException(ComputeException.Code.REFUSED, "compute pool " + p.name() + ": " + why.get());
            }
            environments.verifiedSite(Environments.id(p.locked().version(), lock(p)));   // its record unchanged since the check
            environments.verifyLibraries(p.locked(), lock(p));                         // the interpreter has the lock's libraries (never installed)
        }
        p.pythonPath().forEach(x -> {
            args.add("--path");
            args.add(Path.of(x).toAbsolutePath().toString());
        });
        if (p.threads() > 0) {
            args.add("--threads");
            args.add(String.valueOf(p.threads()));
        }
        if (p.hostSite()) {
            args.add("--host-site");
        }
        if (p.functionsFile() != null) {
            args.add("--functions");
            args.add(p.functionsFile().toAbsolutePath().toString());
        }
        PoolSettings.Mode mode = p.mode().resolved();
        String name = "pool-" + p.name();
        if (name.length() > 40) {
            name = name.substring(0, 33) + "-" + Integer.toHexString(p.name().hashCode() & 0xfffff);
        }
        String sdkRel = settings.root().toAbsolutePath().normalize().relativize(sdk.toAbsolutePath().normalize()).toString().replace('\\', '/');
        WorkerSpec spec = new WorkerSpec(name, WorkerSpec.Kind.PYTHON, "drishti_engine_python.worker", args, List.of(sdkRel), p.workersMin(), p.workersMax(),
                mode == PoolSettings.Mode.FORK ? "fork" : "warm", p.isolation(), p.memory(), p.cpuSeconds(), p.recycleAfter(), p.idleStop(),
                p.startTimeout(), Math.max(0.01, Math.min(1.0, p.batchShare())));
        try {
            return workers.start(spec);
        } catch (EngineException e) {
            throw new ComputeException(ComputeException.Code.REFUSED, "compute pool " + p.name() + " cannot start: " + e.getMessage()
                    + (e.code().equals("ENG-7001") ? "; set drishti.python (or DRISHTI_PYTHON) to a Python 3.10+ interpreter" : ""));
        } catch (IllegalArgumentException e) {
            throw new ComputeException(ComputeException.Code.REFUSED, "compute pool " + p.name() + ": " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------------------------------------------------ requests

    /** Submits a request to this node's pool. Refused at once (a failed handle) when compute is off, the pool unknown or not ready. */
    public ComputeHandle submit(ComputeRequest req, ProgressSink progress) {
        try {
            Pool p = pool(req.pool());
            ComputeHandle h = p.submit(req, progress);
            live.put(h.id(), h);
            h.result().whenComplete((r, e) -> live.remove(h.id()));
            return h;
        } catch (ComputeException e) {
            remember(req, e.code().label(), 0, 0, null);
            return ComputeHandle.failed(req.id(), e);
        }
    }

    /** Submits and waits (the pool's budget plus a margin). */
    public ComputeResult run(ComputeRequest req) {
        java.time.Duration budget = req.timeout() != null ? req.timeout() : settings.timeout(poolSettings0(req.pool()), req.cls());
        return submit(req, ProgressSink.NONE).await(budget.plusSeconds(10));
    }

    /**
     * Splits the request's input {@code split} into chunks of {@code chunkRows} rows (0: {@code compute.fan-out.chunk-rows}) and runs them on
     * every worker of the pool on this node and, with {@code compute.fan-out.peers}, on the other nodes that serve it; gathers in order.
     */
    public ComputeHandle fanOut(ComputeRequest req, String split, int chunkRows, ProgressSink progress) {
        try {
            Pool p = pool(req.pool());
            FanOut f = FanOut.start(req, split, chunkRows > 0 ? chunkRows : settings.chunkRows(), this::submit, p.settings().workersMax(), peers,
                    settings.fanOutPeers(), progress);
            live.put(f.id(), f);
            f.result().whenComplete((r, e) -> live.remove(f.id()));
            return f;
        } catch (ComputeException e) {
            return ComputeHandle.failed(req.id(), e);
        }
    }

    /** Cancels a running or waiting request of this node by id; false when it is not known here. */
    public boolean cancel(String requestId) {
        ComputeHandle h = live.get(requestId);
        if (h == null) {
            return false;
        }
        h.cancel();
        return true;
    }

    /** The state of a request still known here (waiting or running), or empty. */
    public Optional<ComputeHandle> handle(String requestId) {
        return Optional.ofNullable(live.get(requestId));
    }

    private Pool pool(String name) {
        if (!settings.enabled()) {
            throw new ComputeException(ComputeException.Code.OFF, "compute is off on this server (compute.enabled)");
        }
        if (!started) {
            throw new ComputeException(ComputeException.Code.OFF, "compute is not started on this server");
        }
        Pool p = pools.get(name);
        if (p == null) {
            throw new ComputeException(ComputeException.Code.REFUSED, "there is no compute pool '" + name + "' (pools: " + pools.keySet() + ")");
        }
        Optional<String> why = ready(p.settings());
        if (why.isPresent()) {
            throw new ComputeException(ComputeException.Code.REFUSED, "compute pool " + name + ": " + why.get());
        }
        return p;
    }

    private PoolSettings poolSettings0(String name) {
        return poolSettings(name).orElseThrow(() -> new ComputeException(ComputeException.Code.REFUSED,
                "there is no compute pool '" + name + "' (pools: " + allPools().stream().map(PoolSettings::name).toList() + ")"));
    }

    /** A pool's settings, whether the site's ({@code compute.yaml}) or a module's. */
    public Optional<PoolSettings> poolSettings(String name) {
        PoolSettings p = settings.pools().get(name);
        return Optional.ofNullable(p != null ? p : modulePools.get(name));
    }

    /** Every pool: the site's, then the modules'. */
    public List<PoolSettings> allPools() {
        List<PoolSettings> out = new ArrayList<>(settings.pools().values());
        out.addAll(modulePools.values());
        return out;
    }

    /** The figures of the pools whose name starts with {@code prefix} that have been made (no peers asked: for the health figure). */
    public List<Map<String, Object>> poolStats(String prefix) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (PoolSettings p : allPools()) {
            Pool pool = pools.get(p.name());
            if (p.name().startsWith(prefix) && pool != null) {
                out.add(pool.stats());
            }
        }
        out.sort(java.util.Comparator.comparing(m -> String.valueOf(m.get("name"))));
        return out;
    }

    /**
     * Adds the pool of a module's Python compute (one implementation: the same {@link Pool} and workers as a site's). On a started service
     * it is live at once; before the start, it is made with the others. A name already in use is refused.
     */
    public void addModulePool(PoolSettings p) {
        lifecycle.lock();
        try {
            if (settings.pools().containsKey(p.name()) || modulePools.putIfAbsent(p.name(), p) != null) {
                throw new ComputeException(ComputeException.Code.REFUSED, "there is already a compute pool '" + p.name() + "'");
            }
            if (started) {
                pools.put(p.name(), new Pool(p, settings, node, () -> workerSet(p), this::finished));
            }
        } finally {
            lifecycle.unlock();
        }
    }

    /** Withdraws a module's pool: waiting requests fail, running ones are cancelled, its workers stop. Idempotent. */
    public void removeModulePool(String name) {
        lifecycle.lock();
        try {
            modulePools.remove(name);
            Pool p = pools.remove(name);
            if (p != null) {
                p.close();
            }
        } finally {
            lifecycle.unlock();
        }
    }

    /** True when a pool of that name is live here (a started service holds it). */
    public boolean hasPool(String name) {
        return pools.containsKey(name);
    }

    /** This node's load for a pool, as other nodes see it when they fan out. */
    public PeerTransport.PeerLoad load(String pool) {
        Pool p = pools.get(pool);
        if (p == null || ready(p.settings()).isPresent()) {
            return new PeerTransport.PeerLoad(node, 0, 0, 0);
        }
        int[] l = p.load();
        return new PeerTransport.PeerLoad(node, l[0], l[1], l[2]);
    }

    private void finished(Pool.Finished f) {
        remember(f.req(), f.outcome(), f.queuedMs(), f.runMs(), f.worker());
    }

    private void remember(ComputeRequest req, String outcome, long queuedMs, long runMs, String worker) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", req.id());
        m.put("at", Instant.now().toString());
        m.put("user", req.viewer().user());
        m.put("pool", req.pool());
        m.put("kind", req.kind());
        m.put("class", req.cls().label());
        m.put("outcome", outcome);
        m.put("queuedMs", queuedMs);
        m.put("runMs", runMs);
        m.put("worker", worker);
        synchronized (recent) {
            recent.addFirst(m);
            while (recent.size() > 200) {
                recent.removeLast();
            }
        }
    }

    // ------------------------------------------------------------------------------------------------------------ Admin

    /** Admin → Compute's data: the switch, pools and workers, queues, environments and approval requests. */
    public Map<String, Object> overview() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", settings.enabled());
        m.put("node", node);
        m.put("origin", settings.origin());
        m.put("python", settings.interpreter());
        m.put("root", settings.root().toString());
        m.put("build", settings.build());
        m.put("sdk", sdk == null ? null : sdk.toString());
        m.put("scheduling", Map.of("maxInflightPerUser", settings.maxInflightPerUser(), "queue",
                Map.of("interactive", settings.queueInteractive(), "event", settings.queueEvent(), "batch", settings.queueBatch())));
        m.put("fanOut", Map.of("chunkRows", settings.chunkRows(), "peers", settings.fanOutPeers()));
        List<Map<String, Object>> ps = new ArrayList<>();
        for (PoolSettings p : allPools()) {
            Pool pool = pools.get(p.name());
            Map<String, Object> s = pool == null ? new LinkedHashMap<>(Map.of("name", p.name(), "workersMin", p.workersMin(), "workersMax",
                    p.workersMax(), "environment", p.environment(), "engines", p.engines())) : new LinkedHashMap<>(pool.stats());
            s.put("ready", ready(p).orElse("ready"));
            List<Map<String, Object>> others = new ArrayList<>();
            if (settings.enabled()) {
                try {
                    peers.peers(p.name()).forEach(l -> others.add(Map.of("node", l.node(), "workers", l.workers(), "busy", l.busy(), "queued", l.queued())));
                } catch (RuntimeException e) {
                    LOG.debug("compute: peers of {} unknown: {}", p.name(), e.getMessage());
                }
            }
            s.put("peers", others);
            ps.add(s);
        }
        m.put("pools", ps);
        synchronized (recent) {
            m.put("recent", new ArrayList<>(recent));
        }
        m.put("environments", environments.list());
        if (approvals != null) {
            m.put("approvals", approvals.recent(100));
            m.put("approvedItems", approvals.approvedCount());
        }
        return m;
    }

    @Override
    public void close() {
        lifecycle.lock();
        try {
            Thread t = ticker;
            if (t != null) {
                t.interrupt();
            }
            pools.values().forEach(Pool::close);
            started = false;
        } finally {
            lifecycle.unlock();
        }
    }
}
