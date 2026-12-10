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
import com.ash.drishtiplatform.api.lifecycle.Lifecycle;
import com.ash.drishtiplatform.api.lifecycle.LifecycleState;
import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.Health;
import com.ash.drishtiplatform.api.engine.host.HealthBoard;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The hosted engines on the kernel's one board (docs/architecture/LIFECYCLE.md section 7): each engine of the engine host as a
 * {@link Lifecycle} part of type {@code ENGINE}. Its health is the engine host's last poll (the host's board bounds every engine's check, one
 * call in flight, late twice DEGRADED): read from memory, never an engine call. Its transitions are the engine host's own; its counters stay
 * on the engine's endpoint ({@code /api/v1/engines/{id}/stats}).
 */
final class EngineLifecycles {

    private final Supplier<EngineHost> host;

    EngineLifecycles(Supplier<EngineHost> host) {
        this.host = host;
    }

    /** Every hosted engine on this node, by id. */
    List<String> names() {
        EngineHost h = host.get();
        return h == null ? List.of() : h.engines().stream().map(HostedEngine::id).sorted().toList();
    }

    /** True when the engine is switched off or is not configured or installed here: it has nothing to report, so a count of what is up leaves it out. */
    boolean idle(String id) {
        return engine(id).map(e -> {
            String w = e.state();
            return "off".equals(w) || "not configured".equals(w) || "not installed".equals(w);
        }).orElse(false);
    }

    LifecycleState state(String id) {
        return engine(id).map(e -> LifecycleState.valueOf(e.lifecycle().name())).orElse(LifecycleState.NEW);
    }

    /** The engine host's last verdict for {@code id}, or the one its lifecycle state implies when it has none yet (not running, not polled). */
    Health health(String id) {
        Instant now = Instant.now();
        EngineHost h = host.get();
        if (h == null) {
            return Health.down(now, "not installed");
        }
        Optional<HealthBoard.Entry> polled = h.report().engines().stream().filter(e -> e.engineId().equals(id)).findFirst();
        if (polled.isPresent()) {
            return polled.get().health();
        }
        return engine(id).map(e -> {
            Health implied = Health.of(e.lifecycle(), now);
            String words = e.words();
            return words == null || words.isBlank() || implied.state() == Health.State.UP ? implied : new Health(implied.state(), List.of(words), now);
        }).orElse(Health.down(now, "not installed"));
    }

    private Optional<HostedEngine> engine(String id) {
        EngineHost h = host.get();
        return h == null ? Optional.empty() : h.engine(id);
    }

    private void transition(String id, String action, String actor) {
        EngineHost h = host.get();
        if (h == null) {
            throw new IllegalStateException("no engine host on this node");
        }
        try {
            h.transition(id, action, actor, null);
        } catch (EngineException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    /** The engine as the kernel's one {@link Lifecycle} contract. */
    Lifecycle lifecycle(String id) {
        EngineLifecycles self = this;
        return new Lifecycle() {
            @Override
            public Type type() {
                return Type.ENGINE;
            }

            @Override
            public String name() {
                return id;
            }

            @Override
            public LifecycleState state() {
                return self.state(id);
            }

            @Override
            public void init(String actor) {
                self.transition(id, "init", actor);
            }

            @Override
            public void start(String actor) {
                self.transition(id, "start", actor);
            }

            @Override
            public void suspend(String actor) {
                self.transition(id, "suspend", actor);
            }

            @Override
            public void resume(String actor) {
                self.transition(id, "resume", actor);
            }

            @Override
            public void shutdown(String actor) {
                self.transition(id, "shutdown", actor);
            }

            @Override
            public Health health() {
                return self.health(id);
            }

            @Override
            public ComponentStats stats() {
                return ComponentStats.empty(Instant.now());
            }
        };
    }
}
