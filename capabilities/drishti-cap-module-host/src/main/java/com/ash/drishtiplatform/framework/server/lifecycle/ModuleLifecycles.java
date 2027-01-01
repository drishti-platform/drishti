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
package com.ash.drishtiplatform.framework.server.lifecycle;

import com.ash.drishtiplatform.api.lifecycle.ComponentStats;
import com.ash.drishtiplatform.framework.common.lifecycle.DependencyGraph;
import com.ash.drishtiplatform.api.lifecycle.Lifecycle;
import com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine;
import com.ash.drishtiplatform.api.lifecycle.LifecycleState;
import com.ash.drishtiplatform.api.lifecycle.Transition;
import com.ash.drishtiplatform.framework.engine.source.SourceRegistry;
import com.ash.drishtiplatform.framework.module.runtime.ModuleHealth;
import com.ash.drishtiplatform.framework.module.runtime.ModuleRuntime;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.framework.packs.PackLifecycles;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Every module's lifecycle on this node (docs/architecture/LIFECYCLE.md section 2): a module's transition is its parts' transitions in the
 * dependency graph's order. Start: its connectors, then its packs (dependencies first); suspend and shutdown: its packs, then its connectors
 * (dependants first); resume: the start's order. A shutdown also unloads the module's code (the runtime's hot unload: routes off, context
 * closed, loader dropped and checked for leaks); a start after it loads the module again from the candidate verified at boot.
 */
public final class ModuleLifecycles {

    private final Supplier<ModuleRuntime> runtime;
    private final PackLifecycles packs;
    private final SourceRegistry sources;
    private final Map<String, LifecycleMachine> machines = new ConcurrentHashMap<>();
    private final List<LifecycleMachine.Listener> listeners = new CopyOnWriteArrayList<>();
    /** Each loaded module's entries ({@code DrishtiModule}), whose own checks are asked through {@link #checks}. */
    private final Function<String, List<com.ash.drishtiplatform.api.kernel.module.DrishtiModule>> entries;
    /** What the module call guard says of a module (null: nothing of it is failed): a surface out makes it DEGRADED, every surface DOWN. */
    private volatile java.util.function.BiFunction<String, Instant, Health> guard = (i, t) -> null;

    /** What the hot memory says of a module's targets (null: it has none or they are well), joined into its health (i12 H12). */
    private volatile java.util.function.BiFunction<String, Instant, Health> hot = (i, t) -> null;

    public ModuleLifecycles hot(java.util.function.BiFunction<String, Instant, Health> h) {
        this.hot = h == null ? (i, t) -> null : h;
        return this;
    }

    /** The module call guard's verdict of a module, joined into its health. */
    public ModuleLifecycles guard(java.util.function.BiFunction<String, Instant, Health> g) {
        this.guard = g == null ? (i, t) -> null : g;
        return this;
    }

    /** The one guard of the modules' own checks: nothing here calls a module's health() directly. */
    private final com.ash.drishtiplatform.framework.common.lifecycle.HealthCalls checks = new com.ash.drishtiplatform.framework.common.lifecycle.HealthCalls();

    public ModuleLifecycles(Supplier<ModuleRuntime> runtime, PackLifecycles packs, SourceRegistry sources) {
        this(runtime, packs, sources, id -> List.of());
    }

    /** As above, with each loaded module's entries (the module host's), so the module's own check counts. */
    public ModuleLifecycles(Supplier<ModuleRuntime> runtime, PackLifecycles packs, SourceRegistry sources,
            Function<String, List<com.ash.drishtiplatform.api.kernel.module.DrishtiModule>> entries) {
        this.runtime = runtime;
        this.packs = packs;
        this.sources = sources;
        this.entries = entries;
    }

    public void onTransition(LifecycleMachine.Listener l) {
        listeners.add(l);
        machines.values().forEach(m -> m.listen(l));
    }

    /** Each module loaded at boot (or by Admin → Modules) gets a RUNNING machine; a module unloaded outside the lifecycle is shut down. */
    public void sync(String actor) {
        ModuleRuntime r = runtime.get();
        if (r == null) {
            return;
        }
        java.util.Set<String> loaded = r.loadedIds();
        for (String id : loaded) {
            LifecycleMachine m = machines.get(id);
            if (m == null || m.state() == LifecycleState.SHUTDOWN || m.state() == LifecycleState.FAILED || m.state() == LifecycleState.NEW) {
                LifecycleMachine fresh = newMachine(id);
                fresh.transition(Transition.INIT, actor, null);
                fresh.transition(Transition.START, actor, null);
            }
        }
        machines.forEach((id, m) -> {
            if (!loaded.contains(id) && (m.state() == LifecycleState.RUNNING || m.state() == LifecycleState.SUSPENDED)) {
                m.transition(Transition.SHUTDOWN, actor, null);
            }
        });
    }

    private LifecycleMachine newMachine(String id) {
        LifecycleMachine m = new LifecycleMachine(Lifecycle.Type.MODULE, id);
        listeners.forEach(m::listen);
        machines.put(id, m);
        return m;
    }

    public LifecycleState state(String id) {
        LifecycleMachine m = machines.get(id);
        return m == null ? LifecycleState.NEW : m.state();
    }

    public List<Map<String, Object>> describe() {
        List<Map<String, Object>> out = new ArrayList<>();
        machines.values().forEach(m -> out.add(m.describe()));
        return out;
    }

    /** The module's parts in the graph: its packs and connectors (CONTAINS edges). */
    List<String> parts(DependencyGraph g, String id) {
        return g.dependencies("module:" + id).stream().filter(d -> d.edge() == DependencyGraph.Edge.CONTAINS).map(DependencyGraph.Dependency::to).toList();
    }

    private LifecycleMachine machine(String id, Transition t) {
        LifecycleMachine m = machines.get(id);
        if (m == null) {
            throw new com.ash.drishtiplatform.api.lifecycle.LifecycleRefused(Lifecycle.Type.MODULE, id, LifecycleState.NEW, t,
                    "it is not loaded on this node");
        }
        return m;
    }

    public synchronized void init(String id, String actor) {
        LifecycleMachine m = machines.get(id);
        if (m == null || m.state() == LifecycleState.SHUTDOWN || m.state() == LifecycleState.FAILED) {
            m = newMachine(id);
        }
        m.transition(Transition.INIT, actor, () -> {
            ModuleRuntime r = runtime.get();
            if (r == null || r.candidate(id).isEmpty()) {
                throw new IllegalStateException("module " + id + " was not verified on this node: install its .dmod in the modules folder and restart");
            }
        });
    }

    /** {@code start}: refused in one sentence on a cycle or a missing dependency of its parts; else the code, then the parts in order. */
    public synchronized void start(String id, String actor) {
        LifecycleMachine m = machines.get(id);
        if (m == null || m.state() == LifecycleState.SHUTDOWN || m.state() == LifecycleState.FAILED || m.state() == LifecycleState.NEW) {
            init(id, actor);
            m = machines.get(id);
        }
        DependencyGraph g = packs.graph();
        String problem = g.startProblem(List.of("module:" + id));
        if (problem != null) {
            m.refuse(Transition.START, actor, problem);
        }
        m.transition(Transition.START, actor, () -> {
            ModuleRuntime r = runtime.get();
            if (r.loaded(id).isEmpty()) {
                if (r.load(r.candidate(id).orElseThrow(), List.of("started by " + actor)) == null) {
                    throw new IllegalStateException("module " + id + " was refused: " + r.health(id).map(Object::toString).orElse("see Admin -> Modules"));
                }
            }
            DependencyGraph now = packs.graph();                     // its packs are known now
            for (String n : now.startOrder(parts(now, id))) {
                startPart(n, actor);
            }
        });
    }

    public synchronized void suspend(String id, String actor) {
        LifecycleMachine m = machine(id, Transition.SUSPEND);
        DependencyGraph g = packs.graph();
        m.transition(Transition.SUSPEND, actor, null, () -> {
            for (String n : g.stopOrder(parts(g, id))) {
                if (n.startsWith("pack:") && packs.state(n.substring(5)) == LifecycleState.RUNNING) {
                    packs.suspend(n.substring(5), actor);
                } else if (n.startsWith("connector:") && sources.lifecycleState(n.substring(10)) == LifecycleState.RUNNING) {
                    sources.suspend(n.substring(10), actor);
                }
            }
        });
    }

    public synchronized void resume(String id, String actor) {
        LifecycleMachine m = machine(id, Transition.RESUME);
        DependencyGraph g = packs.graph();
        m.transition(Transition.RESUME, actor, () -> {
            for (String n : g.startOrder(parts(g, id))) {
                if (n.startsWith("connector:") && sources.lifecycleState(n.substring(10)) == LifecycleState.SUSPENDED) {
                    sources.resume(n.substring(10), actor);
                } else if (n.startsWith("pack:") && packs.state(n.substring(5)) == LifecycleState.SUSPENDED) {
                    packs.resume(n.substring(5), actor);
                }
            }
        });
    }

    /** {@code shutdown}: its packs, then its connectors, then its code; harmless twice. */
    public synchronized void shutdown(String id, String actor) {
        LifecycleMachine m = machines.get(id);
        if (m == null) {
            return;
        }
        DependencyGraph g = packs.graph();
        m.transition(Transition.SHUTDOWN, actor, null, () -> {
            for (String n : g.stopOrder(parts(g, id))) {
                if (n.startsWith("pack:")) {
                    packs.shutdown(n.substring(5), actor, true);
                } else if (n.startsWith("connector:")) {
                    sources.shutdown(n.substring(10), actor);
                }
            }
            ModuleRuntime r = runtime.get();
            if (r != null && r.loaded(id).isPresent()) {
                r.unload(id, true);
            }
        });
    }

    private void startPart(String n, String actor) {
        if (n.startsWith("connector:")) {
            String c = n.substring(10);
            if (sources.lifecycleState(c) != LifecycleState.RUNNING && sources.applied(c).isPresent()) {
                sources.start(c, actor);
            }
        } else if (n.startsWith("pack:")) {
            String p = n.substring(5);
            if (packs.state(p) != LifecycleState.RUNNING && packs.state(p) != LifecycleState.SUSPENDED) {
                packs.start(p, actor);
            }
        }
    }

    /**
     * The module's health: its state (a module with no machine here says its load state in words: off, refused, not placed, failed), its
     * own check (each entry's {@code health()}, through the guard: a throw or a late answer is DEGRADED), then each part that is not UP
     * named (a part DOWN or SUSPENDED makes the module DEGRADED; a part whose only reason is "live updates paused" is skipped, and so is a
     * connector its settings switch off, as shipped or by an administrator).
     */
    public Health health(String id) {
        Instant now = Instant.now();
        LifecycleMachine m = machines.get(id);
        ModuleRuntime r = runtime.get();
        if (m == null) {
            return r == null ? LifecycleMachine.stateHealth(LifecycleState.NEW, null, now)
                    : r.health(id).map(h -> of(h, now)).orElse(LifecycleMachine.stateHealth(LifecycleState.NEW, null, now));
        }
        Health h = m.stateHealth();
        if (h.state() != Health.State.UP) {
            return h;
        }
        Health gh = guard.apply(id, now);
        if (gh != null) {
            h = h.with(gh, null);
        }
        Health hh = hot.apply(id, now);
        if (hh != null) {
            h = h.with(hh, "hot memory");
        }
        List<com.ash.drishtiplatform.api.kernel.module.DrishtiModule> own = entries.apply(id);
        for (int i = 0; i < own.size(); i++) {
            h = h.with(checks.bounded("module:" + id + (i == 0 ? "" : "#" + i), own.get(i)::health), null);
        }
        DependencyGraph g = packs.graph();
        Function<String, Health> connector = partHealth(sources);
        for (String n : parts(g, id)) {
            Health part = n.startsWith("pack:") ? packs.health(n.substring(5)) : connector.apply(n.substring(10));
            if (part == null) {
                continue;                                             // off by its settings (off as shipped, or switched off): a choice, not a fault
            }
            if (part.state() != Health.State.UP && !part.livePausedOnly()) {
                h = h.with(Health.degraded(part.checkedAt(), part.reasons().isEmpty()
                        ? List.of(part.state().name().toLowerCase(java.util.Locale.ROOT)) : part.reasons()), n);
            }
        }
        return h;
    }

    /**
     * A connector's health as a part of a module or a pack sees it: null (nothing to say, read as UP) for a connector its settings switch off
     * ({@code enabled: false}, as shipped or by an administrator), which is a choice and not a fault; else its health. Admin -> Health still
     * lists the connector itself as off.
     */
    static Function<String, Health> partHealth(SourceRegistry sources) {
        return name -> {
            SourceRegistry.ConnectorStatus st = sources.connectorStatuses().get(name);
            return st != null && "DISABLED".equals(st.state()) ? null : sources.health(name);
        };
    }

    /** The one place a module's load state ({@link ModuleHealth}) becomes a health verdict: loaded is UP, every other state DOWN in words. */
    static Health of(ModuleHealth mh, Instant at) {
        String why = mh.reason() == null ? "" : ": " + mh.reason();
        return switch (mh.state()) {
            case LOADED -> Health.up(at);
            case OFF -> Health.down(at, "off" + why);
            case REFUSED -> Health.down(at, "refused" + (mh.check() == null ? "" : " (" + mh.check() + ")") + why);
            case LEAVING -> Health.down(at, "leaving" + why);
            case NOT_PLACED -> Health.down(at, "not placed on this node" + why);
            case FAILED -> Health.down(at, "failed" + why);
        };
    }

    /** The module's activity: the sum of its parts' counters (its own gate counts its refusals). */
    public ComponentStats stats(String id) {
        LifecycleMachine m = machines.get(id);
        ComponentStats own = m == null ? ComponentStats.empty(Instant.now()) : m.stats();
        ComponentStats.Counts total = own.total();
        ComponentStats.Counts window = own.window();
        long inFlight = own.inFlight();
        long queue = own.queueDepth();
        Instant last = own.lastActivity();
        ComponentStats.Latency latency = own.latency();
        DependencyGraph g = packs.graph();
        for (String n : parts(g, id)) {
            ComponentStats s = n.startsWith("pack:") ? packs.stats(n.substring(5)) : sources.stats(n.substring(10));
            total = total.plus(s.total());
            window = window.plus(s.window());
            inFlight += s.inFlight();
            queue += s.queueDepth();
            if (s.lastActivity() != null && (last == null || s.lastActivity().isAfter(last))) {
                last = s.lastActivity();
            }
            if (s.latency().samples() > latency.samples()) {
                latency = s.latency();                              // the busiest part's percentiles: a sum of percentiles means nothing
            }
        }
        return new ComponentStats(own.since(), total, window, own.windowLength(), latency, queue, inFlight, last);
    }

    /** The module as the kernel's one {@link Lifecycle} contract. */
    public Lifecycle lifecycle(String id) {
        ModuleLifecycles self = this;
        return new Lifecycle() {
            public Type type() {
                return Type.MODULE;
            }

            public String name() {
                return id;
            }

            public LifecycleState state() {
                return self.state(id);
            }

            public void init(String actor) {
                self.init(id, actor);
            }

            public void start(String actor) {
                self.start(id, actor);
            }

            public void suspend(String actor) {
                self.suspend(id, actor);
            }

            public void resume(String actor) {
                self.resume(id, actor);
            }

            public void shutdown(String actor) {
                self.shutdown(id, actor);
            }

            public Health health() {
                return self.health(id);
            }

            public ComponentStats stats() {
                return self.stats(id);
            }
        };
    }
}
