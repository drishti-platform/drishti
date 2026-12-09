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
package com.ash.drishtiplatform.framework.packs;

import com.ash.drishtiplatform.framework.common.lifecycle.DependencyGraph;
import com.ash.drishtiplatform.framework.common.lifecycle.LifecycleMachine;
import com.ash.drishtiplatform.api.lifecycle.LifecycleState;
import com.ash.drishtiplatform.api.kernel.data.BindingState;
import com.ash.drishtiplatform.framework.packs.bindings.BindingResolver;
import com.ash.drishtiplatform.api.engine.Health;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A pack's health (docs/architecture/LIFECYCLE.md section 7), computed by the host: a pack is YAML and has no check of its own. Its
 * lifecycle state; the problem of its files (the last good version runs); one named reason per fact the kernel already holds, none of which
 * does I/O: a data need no binding resolves ({@code binding <kind>: ...}), a bound table that is absent ({@code table <kind>: ...}), an
 * engine it uses whose prepared date is not ready ({@code engine <id>: preparing ...}); then the packs, connectors and engines it needs,
 * rolled up by the dependency graph (a part DOWN or SUSPENDED makes it DEGRADED, named; a part whose only reason is "live updates paused" is
 * skipped). Contract conformance at run time and freshness per business date need reads, so they are not here.
 */
public final class PackHealth {

    /** What the host knows of a pack's run-time needs: field reads, every one. */
    public interface Facts {

        /** No facts (a test, a node with no bindings): only the state, the files and the graph count. */
        Facts NONE = new Facts() {
        };

        /** The pack's data needs that no binding resolves, kind to the words why. */
        default Map<String, String> unresolved(Pack pack) {
            return Map.of();
        }

        /** The pack's kinds whose bound table is absent (bound, and nothing behind the binding), kind to the words why. */
        default Map<String, String> tablesAbsent(Pack pack) {
            return Map.of();
        }

        /** An engine's prepared date that is not ready yet, in words ({@code 2026-11-27 (prepared through 2026-11-26)}); empty when ready. */
        default Optional<String> preparing(String engine) {
            return Optional.empty();
        }
    }

    private PackHealth() {
    }

    /**
     * The facts as the binding resolution holds them (its last result, never a fresh resolve): a required kind of the pack (one it
     * declares, or one a module of the pack needs) that is unbound with no binding is not resolved; unbound with a binding (bound to a
     * table or connector that holds nothing or is not running) is a table absent; one that breaks its contract is not resolved.
     */
    public static Facts of(Supplier<BindingResolver.Result> bindings, Function<String, Set<String>> modulesOf, Function<String, Optional<String>> preparing) {
        return new Facts() {
            @Override
            public Map<String, String> unresolved(Pack pack) {
                return pick(pack, false);
            }

            @Override
            public Map<String, String> tablesAbsent(Pack pack) {
                return pick(pack, true);
            }

            @Override
            public Optional<String> preparing(String engine) {
                return preparing.apply(engine);
            }

            private Map<String, String> pick(Pack pack, boolean bound) {
                BindingResolver.Result r = bindings.get();
                Map<String, String> out = new LinkedHashMap<>();
                if (r == null) {
                    return out;
                }
                Set<String> modules = modulesOf.apply(pack.name());
                for (BindingResolver.Resolution res : r.kinds().values()) {
                    boolean mine = pack.kinds().contains(res.kind()) || res.neededBy().stream().anyMatch(modules::contains);
                    if (!mine || !res.required() || res.state().usable()) {
                        continue;
                    }
                    boolean absent = res.state() == BindingState.UNBOUND && res.binding() != null;
                    if (absent == bound) {
                        out.put(res.kind(), res.reason() == null ? res.state().name().toLowerCase(java.util.Locale.ROOT) : res.reason());
                    }
                }
                return out;
            }
        };
    }

    /**
     * {@code name}'s health: {@code pack} (null when it is not loaded), its machine (null when it has none), its file problem (or null), the
     * graph and the health of each node it may depend on.
     */
    static Health of(String name, Pack pack, LifecycleMachine m, String problem, Map<String, Boolean> engines, Facts facts, DependencyGraph g,
            Function<String, Health> healthOf) {
        Instant now = Instant.now();
        Health own = m == null ? LifecycleMachine.stateHealth(LifecycleState.NEW, null, now) : m.stateHealth();
        if (own.state() == Health.State.UP) {
            List<String> why = new ArrayList<>();
            if (problem != null) {
                why.add("its files have a problem (the last good version runs): " + problem);
            }
            if (pack != null) {
                facts.unresolved(pack).forEach((kind, w) -> why.add("binding " + kind + ": not resolved (" + w + ")"));
                facts.tablesAbsent(pack).forEach((kind, w) -> why.add("table " + kind + ": absent (" + w + ")"));
            }
            engines.keySet().forEach(e -> facts.preparing(e).ifPresent(w -> why.add("engine " + e + ": preparing " + w)));
            if (!why.isEmpty()) {
                own = Health.degraded(now, why);
            }
        }
        return g.rollUp("pack:" + name, own, healthOf);
    }
}
