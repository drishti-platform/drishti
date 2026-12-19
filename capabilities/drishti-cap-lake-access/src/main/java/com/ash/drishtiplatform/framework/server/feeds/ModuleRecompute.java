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
package com.ash.drishtiplatform.framework.server.feeds;

import com.ash.drishtiplatform.framework.compute.reactive.ReactiveConnector;
import com.ash.drishtiplatform.framework.compute.reactive.ReactiveHub;
import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.RequestClass;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The recompute behind a module's scheduled refresh ({@code feeds.refresh}): for each kind the refresh names, the engines of that module that
 * produce it, and only those. An engine is the module's own when a row of its {@code functions.yaml} names it ({@link ModuleFeedRefresh.Engine}):
 * a reactive connector whose engine entry is the row's entry is recomputed ({@link ReactiveConnector#refresh}: the results held for the business date
 * are marked stale, the watched ones recomputed now); a hosted engine of the row's name runs the named asks that answer the kind. A kind no
 * engine of the module produces on this node fails in words, and so does any engine that fails: the ledger row says {@code failed} with them,
 * never {@code ok} for a recompute that did not happen. No event is published, so no other module's results are touched.
 */
public final class ModuleRecompute implements ModuleFeedRefresh.Recompute {

    private final Supplier<List<ReactiveConnector>> connectors;
    private final Supplier<EngineHost> hosted;

    /**
     * @param connectors the reactive connectors running here
     * @param hosted     the engine host of this server, or null
     */
    public ModuleRecompute(Supplier<List<ReactiveConnector>> connectors, Supplier<EngineHost> hosted) {
        this.connectors = connectors;
        this.hosted = hosted;
    }

    /** The reactive connectors of the process hub. */
    public static ModuleRecompute of(Supplier<EngineHost> hosted) {
        return new ModuleRecompute(() -> ReactiveHub.get().connectors(), hosted);
    }

    @Override
    public String run(ModuleFeedRefresh.Spec spec, LocalDate date, String trigger) {
        List<String> done = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        for (String kind : spec.kinds()) {
            try {
                done.add(kind + ": " + recompute(spec, kind, date));
            } catch (RuntimeException e) {
                failed.add(kind + ": " + (e.getMessage() == null ? e.toString() : e.getMessage()));
            }
        }
        if (!failed.isEmpty()) {
            throw new IllegalStateException(String.join("; ", failed));
        }
        return String.join("; ", done);
    }

    private String recompute(ModuleFeedRefresh.Spec spec, String kind, LocalDate date) {
        List<ModuleFeedRefresh.Engine> rows = spec.engines().stream().filter(e -> kind.equals(e.kind())).toList();
        if (rows.isEmpty()) {
            throw new IllegalStateException("no engine of " + spec.module() + " produces it (functions.yaml engines)");
        }
        List<String> parts = new ArrayList<>();
        for (ModuleFeedRefresh.Engine row : rows) {
            boolean found = false;
            for (ReactiveConnector c : connectors.get()) {
                if (c.spec().engine() != null && row.entry().equals(c.spec().engine().entry()) && c.spec().kind(kind) != null) {
                    found = true;
                    ReactiveConnector.Refreshed r = c.refresh(kind, date);
                    parts.add(c.name() + " " + r.recomputed() + " recomputed, " + r.stale() + " marked stale");
                }
            }
            EngineHost host = hosted.get();
            HostedEngine h = host == null ? null : host.engine(row.name()).orElse(null);
            if (h == null && host != null) {                  // an engine the module ships is named by its id, not by the row's: the one whose ask stores this kind
                h = host.engines().stream().filter(x -> x.file() != null && x.descriptor() != null
                        && x.file().asks().values().stream().anyMatch(a -> a.outputs().contains(kind))).findFirst().orElse(null);
            }
            if (h != null) {
                found = true;
                parts.add(h.id() + " " + ask(h, kind));
            }
            if (!found) {
                throw new IllegalStateException(row.name() + " is not running here (no connector with its entry " + row.entry() + ", no hosted engine of that name)");
            }
        }
        return String.join(", ", parts);
    }

    /** The named asks of a hosted engine that answer the kind, run now. */
    private static String ask(HostedEngine h, String kind) {
        Set<String> names = new LinkedHashSet<>();
        h.file().asks().forEach((name, a) -> {
            if (a.outputs().contains(kind)) {
                names.add(name);
            }
        });
        if (names.isEmpty()) {
            throw new IllegalStateException(h.id() + " has no named ask that answers " + kind);
        }
        try {
            h.runAsks(List.copyOf(names), RequestClass.BATCH);
        } catch (EngineException e) {
            throw new IllegalStateException(h.id() + ": " + e.getMessage(), e);
        }
        return "asks " + names + " ran";
    }
}
