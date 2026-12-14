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

import java.time.Duration;
import java.util.List;
import java.util.Locale;

/**
 * One pool of worker processes (docs/guides/rupaka/README.md section 7.1): its engines, its environment and how many workers it may
 * run on <em>this node</em>. There is no upper bound in the code on {@code workersMax}: the node's CPU and memory are the limit, and a site
 * scales further by adding Drishti*net nodes that serve the same pool (each with its own count, {@code compute.nodes.<node>.pools}).
 *
 * @param name the pool's name ({@code [a-z][a-z0-9_-]*})
 * @param type {@code python} (Java workers arrive with C6)
 * @param engines the engine entry points the pool's workers load ({@code module:Class}); a request names one, or gets the first
 * @param environment {@code system} (the site's interpreter and the SDK, no third-party packages) or the lock file whose approved,
 *        built environment the workers run in (shown in Admin)
 * @param workersMin workers kept warm
 * @param workersMax workers at most, on this node
 * @param memory per-worker memory limit in bytes (0: none)
 * @param cpuSeconds CPU seconds per request (0: none)
 * @param recycleAfter requests before a worker is replaced (bounds slow leaks)
 * @param batchShare the share of the pool's workers batch requests may hold at once
 * @param idleStop idle workers beyond {@code workersMin} stop after this long
 * @param mode {@code fork} (a fresh child per request, Linux), {@code warm} (reset between requests, the Windows way) or {@code auto}
 * @param pythonPath extra folders on the workers' module path (an administrator's setting; tests use it for their engines)
 * @param timeout the default wall-time budget of an interactive or event request
 * @param timeoutBatch the default budget of a batch request
 * @param startTimeout how long a new worker may take to say it is ready
 * @param locked the locked environment ({@code environment: {python, lock, index}}), or null for {@code system}
 * @param isolation {@code standard} (the audit-hook sandbox: no network, no processes, writes in the scratch folder) or {@code strict}
 *        (also a network namespace with no interface for the worker and a Landlock rule per request, held by the kernel: Linux and fork mode
 *        only; a worker that cannot have it does not start). Code people write runs only in a strict pool.
 * @param threads the cap of threads of native libraries (OMP, OpenBLAS, MKL, NumExpr, Polars) in each worker (0: no cap); a module's pool
 *        takes {@code python.pool.threads}, default 1
 * @param hostSite true when the workers also see the node Python's own site-packages, after the module's own folders (a module that
 *        declares {@code python.host-requires})
 * @param functionsFile the manifest of a pack's functions the workers load ({@code --functions}); null for every pool but a pack's derived
 *        function pool ({@code fn-<pack>-<pool>}); a pool read from YAML has none
 */
public record PoolSettings(String name, String type, List<String> engines, String environment, int workersMin, int workersMax, long memory,
        int cpuSeconds, int recycleAfter, double batchShare, Duration idleStop, Mode mode, List<String> pythonPath, Duration timeout,
        Duration timeoutBatch, Duration startTimeout, com.ash.drishtiplatform.framework.compute.env.Requires.Python locked, String isolation, int threads,
        boolean hostSite, java.nio.file.Path functionsFile) {

    /** How a worker isolates one request from the next. */
    public enum Mode {
        AUTO, FORK, WARM;

        /** {@code auto} is fork where the platform has it (Linux, macOS), warm on Windows. */
        public Mode resolved() {
            if (this != AUTO) {
                return this;
            }
            return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows") ? WARM : FORK;
        }
    }

    public PoolSettings {
        if (name == null || !name.matches("[a-z][a-z0-9_-]{0,62}"   /* a module pool is named "m-" + the module id (letters, digits, _): the hyphen here is the prefix, not part of an id */)) {
            throw new IllegalArgumentException("a pool name is lower case letters, digits, hyphens and underscores, not '" + name + "'");
        }
        type = type == null ? "python" : type;
        if (!"python".equals(type)) {
            throw new IllegalArgumentException("compute.pools." + name + ".type is '" + type + "': python (java workers arrive with step C6)");
        }
        engines = List.copyOf(engines == null ? List.of() : engines);
        if (engines.isEmpty()) {
            throw new IllegalArgumentException("compute.pools." + name + ".engines names at least one engine (module:Class)");
        }
        for (String e : engines) {
            if (!e.matches("[A-Za-z_][A-Za-z0-9_.]*:[A-Za-z_][A-Za-z0-9_]*")) {
                throw new IllegalArgumentException("compute.pools." + name + ".engines: '" + e + "' is not module:Class");
            }
        }
        environment = locked != null ? locked.lock() : "system";
        if (workersMax < 1 || workersMin < 0 || workersMin > workersMax) {
            throw new IllegalArgumentException("compute.pools." + name + ".workers: min " + workersMin + ", max " + workersMax
                    + " (0 <= min <= max, max >= 1)");
        }
        pythonPath = List.copyOf(pythonPath == null ? List.of() : pythonPath);
        mode = mode == null ? Mode.AUTO : mode;
        recycleAfter = recycleAfter <= 0 ? (mode.resolved() == Mode.WARM ? 50 : 200) : recycleAfter;
        isolation = isolation == null || isolation.isBlank() ? "standard" : isolation;
        if (threads < 0 || threads > 1024) {
            throw new IllegalArgumentException("compute.pools." + name + ".threads is a whole number from 0 (no cap) to 1024, not " + threads);
        }
        if (!"standard".equals(isolation) && !"strict".equals(isolation)) {
            throw new IllegalArgumentException("compute.pools." + name + ".isolation is standard or strict, not '" + isolation + "'");
        }
    }

    /** True when the pool's workers run in the strict sandbox (a network namespace and Landlock). */
    public boolean strict() {
        return "strict".equals(isolation);
    }

    /** The same pool with another worker range (a node's own count). */
    public PoolSettings withWorkers(int min, int max) {
        return new PoolSettings(name, type, engines, environment, min, max, memory, cpuSeconds, recycleAfter, batchShare, idleStop, mode,
                pythonPath, timeout, timeoutBatch, startTimeout, locked, isolation, threads, hostSite, functionsFile);
    }

    /**
     * The pool a pack's functions run in: this pool's sizes, mode, isolation and limits under the name {@code name}, with the function engines,
     * the pack's python folder after the pool's own path, and the manifest the workers load.
     */
    public PoolSettings withFunctions(String name, List<String> engines, List<String> extraPath, java.nio.file.Path manifest) {
        List<String> path = new java.util.ArrayList<>(pythonPath);
        path.addAll(extraPath);
        return new PoolSettings(name, type, engines, environment, workersMin, workersMax, memory, cpuSeconds, recycleAfter, batchShare, idleStop, mode,
                path, timeout, timeoutBatch, startTimeout, locked, isolation, threads, hostSite, manifest);
    }

    /** The most batch requests that may run at once: the batch share of the workers, at least one. */
    public int batchSlots() {
        return Math.max(1, (int) Math.floor(workersMax * batchShare));
    }

    /** True when the pool runs in the site's interpreter rather than a locked environment. */
    public boolean systemEnvironment() {
        return locked == null;
    }

    /**
     * The pool a module's Python compute runs in: the module's own settings ({@code python.pool}, the keys of a pool in compute.yaml) with
     * its engines and its worker path (its package folders and the folder its vendored wheels were unpacked to). The environment is always
     * the site's interpreter: a module installs nothing from a network.
     */
    public static PoolSettings forModule(String name, java.util.Map<String, Object> settings, List<String> engines, List<String> pythonPath) {
        return forModule(name, settings, engines, pythonPath, 1, false);
    }

    /** As above, with the cap of native-library threads ({@code python.pool.threads}) and whether the workers also see the node Python's site-packages. */
    public static PoolSettings forModule(String name, java.util.Map<String, Object> settings, List<String> engines, List<String> pythonPath,
            int threads, boolean hostSite) {
        java.util.Map<String, Object> m = new java.util.LinkedHashMap<>(settings == null ? java.util.Map.of() : settings);
        m.remove("environment");
        m.put("threads", threads);
        m.put("host-site", hostSite);
        m.put("engines", engines);
        m.put("python-path", pythonPath);
        ConfigValues c = new ConfigValues(m, "module " + name + " python.pool", java.util.function.UnaryOperator.identity());
        return parse(name, c, new ConfigValues(java.util.Map.of(), "", null));
    }

    static PoolSettings parse(String name, ConfigValues c, ConfigValues node) {
        ConfigValues w = c.section("workers");
        ConfigValues nw = node.section("workers");
        int min = nw.integer("min", w.integer("min", 0, 0, 1_000_000), 0, 1_000_000);
        int max = nw.integer("max", w.integer("max", 2, 1, 1_000_000), 1, 1_000_000);
        if (min > max) {
            min = max;
        }
        String mode = c.text("mode", "auto").toUpperCase(Locale.ROOT);
        Mode m;
        try {
            m = Mode.valueOf(mode);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(c.where() + ".mode is auto, fork or warm, not '" + mode.toLowerCase(Locale.ROOT) + "'");
        }
        com.ash.drishtiplatform.framework.compute.env.Requires.Python locked = null;
        Object env = c.raw("environment");
        if (env instanceof java.util.Map<?, ?>) {
            ConfigValues e = c.section("environment");
            if (e.raw("python") instanceof Number n) {
                throw new IllegalArgumentException(e.where() + ".python is " + n + " as a number: write it in quotes, such as \"3.10\"");
            }
            locked = com.ash.drishtiplatform.framework.compute.env.Requires.parse(java.util.Map.of("python", java.util.Map.of("version", e.text("python", ""),
                    "lock", e.text("lock", ""), "index", e.text("index", "shipped"))), c.where()).python();
        } else if (env != null && !"system".equals(c.text("environment", "system"))) {
            throw new IllegalArgumentException(c.where() + ".environment is system or a mapping {python, lock, index}");
        }
        return new PoolSettings(name, c.text("type", "python"), c.list("engines"), "", min, max,
                c.bytes("memory", 0), c.integer("cpu-seconds", 0, 0, 86_400 * 7), c.integer("recycle-after", 0, 0, 1_000_000),
                c.decimal("batch-share", 0.25, 0.0, 1.0), c.duration("idle-stop", Duration.ofMinutes(5)), m, c.list("python-path"),
                c.duration("timeout", Duration.ofSeconds(30)), c.duration("timeout-batch", Duration.ofMinutes(10)),
                c.duration("start-timeout", Duration.ofSeconds(60)), locked, c.text("isolation", "standard"), c.integer("threads", 0, 0, 1024),
                c.flag("host-site", false), null);
    }
}
