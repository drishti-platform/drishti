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
package com.ash.drishtiplatform.framework.enginehost;

import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineException.Kind;
import com.ash.drishtiplatform.api.engine.RequestClass;
import com.ash.drishtiplatform.api.engine.Snapshot;
import com.ash.drishtiplatform.api.engine.host.EngineFile;
import com.ash.drishtiplatform.api.engine.host.HostControl;
import com.ash.drishtiplatform.api.engine.host.Sessions;
import com.ash.drishtiplatform.framework.enginehost.HostedEngine.Ask;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * A hosted engine's named asks and their preparations (engine specification 9.3): the asks of the engine file run in order, as their
 * identity, consecutive prepare asks of one snapshot as one preparation, the pre-warm of the newest dates and the preparation of the date
 * before the newest. Part of {@link HostedEngine}: it reads and writes that engine's state, and {@link HostedEngine#runAsks} is its door.
 */
final class NamedAsks {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(HostedEngine.class);   // the engine's own log, as before the split

    private final HostedEngine engine;

    NamedAsks(HostedEngine engine) {
        this.engine = engine;
    }

    /** {@link HostedEngine#runAsks}: the plain asks in order, then those of the date before the newest, then the pre-warm of the newest dates. */
    List<Answer> runAsks(List<String> names, RequestClass c) throws EngineException {
        List<Answer> out = new ArrayList<>(runInOrder(names.stream().filter(n -> !before(n) && !recent(n)).toList(), c));
        out.addAll(prepareBefore(names.stream().filter(this::before).toList(), c));
        out.addAll(prepareRecent(names.stream().filter(this::recent).toList(), c));
        return out;
    }

    /** True when the named ask's snapshot date is {@code recent-<n>} (a pre-warm of the n newest dates). */
    private boolean recent(String name) {
        EngineFile.NamedAsk a = engine.file.asks().get(name);
        return a != null && String.valueOf(a.snapshot().get("date")).startsWith("recent-");
    }

    /** The asks of the n newest dates, newest first, each date one preparation (a nightly pre-warm: the kept images built or mapped, the answers cached). */
    private List<Answer> prepareRecent(List<String> names, RequestClass c) throws EngineException {
        int most = 0;
        for (String name : names) {
            most = Math.max(most, EngineBuilds.recentCount(engine.id, String.valueOf(engine.file.asks().get(name).snapshot().get("date"))));
        }
        int n = most;
        List<LocalDate> dates = engine.latestDate().map(d -> EngineBuilds.recentDates(engine.data, EngineBuilds.dateKinds(engine.file, engine.binding, engine.data), d, n)).orElse(List.of());
        if (dates.isEmpty() && n > 0) {
            LOG.info("engine {}: no business date held: {} not prepared", engine.id, names);
        }
        List<Answer> out = new ArrayList<>();
        for (LocalDate date : dates) {
            out.addAll(runInOrder(names, c, date));
        }
        return out;
    }

    /** True when the named ask is of the business date before the newest ({@code snapshot: { date: previous }}). */
    boolean before(String name) {
        EngineFile.NamedAsk a = engine.file.asks().get(name);
        return a != null && HostedEngine.PREVIOUS.equals(String.valueOf(a.snapshot().get("date")));
    }

    /**
     * The asks of the date before the newest, after the newest's (i9a): prepared into the date's kept image and kept open as a mapped
     * snapshot beside the newest ({@code snapshot.hot} 2), so a "Why it moved" of the newest never opens it on a person's click. No date
     * before the newest: nothing, said once in the log. The newest's sessions are used last, so a third date asked later evicts the date
     * before, never the newest. Readiness never waits for this preparation ({@link HostedEngine#preparingWords}).
     */
    List<Answer> prepareBefore(List<String> names, RequestClass c) throws EngineException {
        if (names.isEmpty()) {
            return List.of();
        }
        Optional<LocalDate> newest = engine.latestDate();
        if (engine.previousDate().isEmpty()) {
            LOG.info("engine {}: no business date before the newest ({}): {} not prepared", engine.id, newest.map(LocalDate::toString).orElse("none"), names);
            return List.of();
        }
        Named first = named(names.get(0), c);
        engine.warming.add(first.snapshot());
        try {
            long t0 = System.nanoTime();
            List<Answer> out = runInOrder(names, c);
            LOG.info("engine {}: {}, the date before the newest, prepared in {} ms and kept open beside it", engine.id, first.snapshot().text(),
                    (System.nanoTime() - t0) / 1_000_000);
            return out;
        } finally {
            engine.warming.remove(first.snapshot());
            newest.ifPresent(d -> touch(d.toString()));
        }
    }

    /** Uses each open, ready session of the date once more (no ask): the most recently used, so the pool's {@code hot} bound evicts others first. */
    private void touch(String date) {
        Sessions s = engine.sessions;
        if (s == null) {
            return;
        }
        for (Sessions.Key k : s.keys()) {
            if (date.equals(k.snapshot().dimensions().get("date")) && !s.isStale(k)) {
                try (Sessions.Lease ignored = s.lease(k, HostControl.open(), Duration.ZERO)) {
                    // used: nothing to do
                } catch (EngineException | RuntimeException e) {
                    // opening or closing: it is used soon enough by whoever asks
                }
            }
        }
    }

    /** {@link HostedEngine#runAsks}' order: consecutive prepare asks of one snapshot are one preparation. */
    List<Answer> runInOrder(List<String> names, RequestClass c) throws EngineException {
        return runInOrder(names, c, null);
    }

    private List<Answer> runInOrder(List<String> names, RequestClass c, LocalDate on) throws EngineException {
        List<Answer> out = new ArrayList<>();
        int i = 0;
        while (i < names.size()) {
            Named first = named(names.get(i), c, on);
            if (!first.ask().prepare()) {
                out.add(engine.ask(first.request(), first.as()));
                i++;
                continue;
            }
            List<Named> group = new ArrayList<>(List.of(first));       // the prepare asks of the same snapshot that follow it
            while (i + group.size() < names.size()) {
                Named next = named(names.get(i + group.size()), c, on);
                if (!next.ask().prepare() || !next.snapshot().equals(first.snapshot())) {
                    break;
                }
                group.add(next);
            }
            out.addAll(prepare(first.snapshot(), group));
            i += group.size();
        }
        return out;
    }

    /** A named ask resolved: the file's ask, the request it makes, its snapshot, its identity. */
    private record Named(EngineFile.NamedAsk ask, Ask request, Snapshot snapshot, ViewerAccess as) {}

    private Named named(String name, RequestClass c) throws EngineException {
        return named(name, c, null);
    }

    /** {@code on}: the date a {@code recent-<n>} ask runs for (null: the ask's own word). */
    private Named named(String name, RequestClass c, LocalDate on) throws EngineException {
        EngineFile.NamedAsk a = engine.file.asks().get(name);
        if (a == null) {
            throw new EngineException("ENG-3003", Kind.REFUSED, engine.id + " has no named ask " + name + "; its asks are " + engine.file.asks().keySet());
        }
        Map<String, String> snap = new TreeMap<>();
        a.snapshot().forEach((k, v) -> snap.put(k, String.valueOf(v)));
        if (on != null) {
            snap.put("date", on.toString());
        } else if ("latest".equals(snap.get("date"))) {
            snap.put("date", engine.latestDate().map(LocalDate::toString).orElse(null));
            if (snap.get("date") == null) {
                throw new EngineException("ENG-2001", Kind.UNAVAILABLE, engine.id + ": no input of its data-version trigger holds a date yet");
            }
        } else if (HostedEngine.PREVIOUS.equals(snap.get("date"))) {
            snap.put("date", engine.previousDate().map(LocalDate::toString).orElse(null));
            if (snap.get("date") == null) {
                throw new EngineException("ENG-2001", Kind.UNAVAILABLE, engine.id + ": its inputs hold no business date before the newest yet");
            }
        }
        // a prepare ask opens the session and fills the answer cache, published nowhere (9.3 rule 4); any other publishes its tables
        Ask ask = new Ask(a.outputs(), a.params(), snap, c, !a.prepare());
        return new Named(a, ask, engine.snapshot(engine.descriptor(), snap), ViewerAccess.system(a.as() == null ? "system" : a.as()));
    }

    /** One preparation of {@code snapshot}: its prepare asks in order, under one "preparing" mark (one preparation of a snapshot at a time). */
    private List<Answer> prepare(Snapshot snapshot, List<Named> group) throws EngineException {
        List<Answer> out = new ArrayList<>();
        HostedEngine.Preparing p = new HostedEngine.Preparing(Instant.now(), new java.util.concurrent.atomic.AtomicReference<>(),
                new java.util.concurrent.CompletableFuture<>());
        HostedEngine.Preparing was = engine.preparing.putIfAbsent(snapshot, p);
        if (was != null) {
            awaitPrepared(snapshot, engine.openWait(RequestClass.EVENT));     // another preparation of it runs: these after it (from its cache)
            for (Named n : group) {
                out.add(engine.ask(n.request(), n.as()));
            }
            return out;
        }
        HostedEngine.PREPARER.set(p);
        try {
            EngineException failed = null;
            for (Named n : group) {                                     // each ask tried: one that fails leaves the others' answers cached
                try {
                    out.add(engine.ask(n.request(), n.as()));
                } catch (EngineException e) {
                    LOG.warn("engine {}: preparing {}: {} failed: {}", engine.id, snapshot.text(), n.request().outputs(), e.getMessage());
                    failed = failed == null ? e : failed;
                }
            }
            if (failed != null) {
                throw failed;
            }
            // per viewer: each other viewer with a session open (a restricted viewer reading before a load) gets this snapshot prepared
            // too, so no viewer who was reading builds its book in an ask after the load
            for (ViewerAccess v : otherViewers(snapshot, group.get(0).as())) {
                for (Named n : group) {
                    try {
                        engine.ask(n.request(), v);
                    } catch (EngineException e) {
                        LOG.warn("engine {}: preparing {} for {}: {} failed: {}", engine.id, snapshot.text(), v.actor(), n.request().outputs(), e.getMessage());
                    }
                }
            }
            return out;
        } finally {
            HostedEngine.PREPARER.remove();
            Sessions s = engine.sessions;
            if (s != null) {
                s.prepared(snapshot);                                   // a held new version swapped in, its answers cached
            }
            engine.preparing.remove(snapshot, p);
            p.done().complete(null);
        }
    }

    /**
     * The viewers (per-viewer isolation) with a session open now, of any snapshot, other than {@code as}'s: those a preparation of
     * {@code snapshot} covers too (a viewer reading the date before a load, or the date before when a new one arrives).
     */
    private List<ViewerAccess> otherViewers(Snapshot snapshot, ViewerAccess as) {
        Sessions s = engine.sessions;
        if (s == null || "shared".equals(engine.isolation)) {
            return List.of();
        }
        String mine = engine.signature(as);
        return s.keys().stream().filter(k -> k.signature() != null && !k.signature().equals(mine))
                .map(k -> engine.viewers.get(k.signature())).filter(java.util.Objects::nonNull).distinct().toList();
    }

    /**
     * Waits for a preparation of {@code snapshot} running now: at most {@code wait} (an interactive ask: the open wait, or its own deadline
     * after a moved input), then {@code ENG-5025} with the stage the engine names; {@code null}: until it ends. Nothing to wait for: returns
     * at once.
     */
    void awaitPrepared(Snapshot snapshot, Duration wait) throws EngineException {
        HostedEngine.Preparing p = engine.preparing.get(snapshot);
        if (p == null) {
            return;
        }
        try {
            if (wait == null) {
                p.done().get();
            } else {
                p.done().get(Math.max(0, wait.toMillis()), java.util.concurrent.TimeUnit.MILLISECONDS);
            }
        } catch (java.util.concurrent.TimeoutException e) {
            HostControl ctl = p.control().get();
            String stage = ctl == null || ctl.words() == null ? "opening the date" : ctl.words();
            throw new EngineException("ENG-5025", Kind.UNAVAILABLE, "preparing " + snapshot.text() + " since " + p.since() + ": " + stage
                    + "; ask again in a few seconds", Map.of("snapshot", snapshot.text(), "since", p.since().toString(), "stage", stage,
                    "retry-after-seconds", "2"), null);
        } catch (java.util.concurrent.ExecutionException e) {
            // the preparation failed (audited by its ask): this ask opens the date itself
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EngineException("ENG-5010", Kind.CANCELLED, "interrupted while " + snapshot.text() + " was prepared");
        }
    }
}
