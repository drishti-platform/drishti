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
package com.ash.drishtiplatform.framework.compute.frames;

import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.ComputeSettings;
import com.ash.drishtiplatform.math.core.MathException;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.FrameEngine;
import com.ash.drishtiplatform.math.frame.JavaFrameEngine;
import com.ash.drishtiplatform.math.frame.LazyFrame;
import com.ash.drishtiplatform.math.frame.Plan;
import com.ash.drishtiplatform.math.frame.polars.FrameWorker;
import com.ash.drishtiplatform.math.frame.polars.PolarsFrameEngine;
import com.ash.drishtiplatform.math.spi.MathHealth;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Which engine runs a frame plan: the Java engine of drishti-math, or Polars in the {@code frames} pool. {@code compute.frames.engine} is
 * {@code java}, {@code polars} (a plan Polars cannot run is an error in words) or {@code auto} (Polars when it is up and can run the whole
 * plan, else Java). Holds no per-user state: the caller's view of a source file is the {@link SourceView} function the service was made with.
 */
public final class FrameService {

    /** The one engine of the {@code frames} pool, matched by exact string by the pool's mapped-input check. */
    public static final String ENGINE = "drishti_engine_python.frame:PolarsFrameEngine";
    private static final Logger LOG = LoggerFactory.getLogger(FrameService.class);

    private final ComputeService compute;
    private final ComputeSettings.FramesSettings settings;
    private final ComputeFrameWorker worker;
    private volatile PolarsFrameEngine polars;
    private volatile List<String> noInt128 = List.of();
    private volatile Path inputs;
    private volatile Map<String, Object> capabilities = Map.of();
    /** Serialises {@link #start()}; a lock, not {@code synchronized}, because the probe blocks (Java 21 pins a virtual thread inside {@code synchronized}). */
    private final ReentrantLock startLock = new ReentrantLock();
    private volatile List<String> reasons = List.of("the frame engine has not been started");

    /**
     * @param compute the compute service
     * @param views   the caller's view of a source file ({@link SourceView#OPEN} for files the caller owns)
     */
    public FrameService(ComputeService compute, Function<Path, SourceView> views) {
        this.compute = compute;
        this.settings = compute.settings().frames();
        this.worker = new ComputeFrameWorker(compute, settings.pool(), views);
    }

    /** A service whose every source is open (the sources are the caller's own frames). */
    public FrameService(ComputeService compute) {
        this(compute, p -> SourceView.OPEN);
    }

    /** Checks Polars once when compute is on and the setting is not {@code java}: one probe request, whose words are the verdict. */
    public void start() {
        startLock.lock();
        try {
            startImpl();
        } finally {
            startLock.unlock();
        }
    }

    private void startImpl() {
        if ("java".equals(settings.engine())) {
            reasons = List.of("compute.frames.engine is java");
            return;
        }
        if (!compute.enabled()) {
            reasons = List.of("compute is off (compute.enabled)");
            return;
        }
        try {
            Path inputs = Files.createDirectories(compute.settings().root().resolve("frames").resolve("in"));
            Map<String, Object> caps = worker.probe();
            if (caps.get("polars") == null) {
                throw new MathException("the frame engine needs polars>=2.0,<3 in the worker's Python");
            }
            this.inputs = inputs;
            this.noInt128 = Boolean.TRUE.equals(caps.get("int128")) ? List.of() : strings(caps.get("unsupported"));
            PolarsFrameEngine e = engine(worker);
            capabilities = caps;
            polars = e;
            worker.health(MathHealth.up());
            reasons = List.of();
        } catch (IOException | RuntimeException e) {
            polars = null;
            reasons = List.of(String.valueOf(e.getMessage()));
            worker.health(MathHealth.down(String.valueOf(e.getMessage())));
            LOG.warn("frames: Polars is not available ({}); frame plans run on the Java engine", e.getMessage());
        }
    }

    /** Runs the lazy frame on the engine the setting and the plan choose. */
    public Frame collect(LazyFrame lf) {
        return lf.collect(choose(lf.plan()));
    }

    /**
     * Runs the lazy frame as the caller: the request to the {@code frames} pool carries the caller's viewer, so the per-user scheduling limits
     * count the person, not the system user. The engine choice is the same as {@link #collect(LazyFrame)}; the Java engine runs in this thread.
     */
    public Frame collect(LazyFrame lf, ComputeRequest.Viewer viewer) {
        FrameEngine e = choose(lf.plan());
        if (viewer != null && e instanceof PolarsFrameEngine) {
            e = engine(worker.forViewer(viewer));
        }
        return lf.collect(e);
    }

    /**
     * What one run answered: the frame, the engine that ran it, and, when Polars ran it, the answer's file and the call that releases its
     * folder (null for the Java engine, whose answer is a heap frame).
     */
    public record Ran(Frame frame, String engine, Path file, Runnable release) {
    }

    /**
     * Runs a plan read from JSON over sources, for one caller: the caller's viewer goes to the {@code frames} pool and {@code views} answers what the
     * caller may see of each source FILE (decided before any lease; a heap source is written by the engine itself and is the caller's own copy). Nothing
     * of the call is kept in the service. The engine choice is the same as {@link #collect(LazyFrame)}.
     */
    public Ran run(Plan plan, Map<String, Frame> sources, ComputeRequest.Viewer viewer, Function<Path, SourceView> views) {
        FrameEngine e = choose(plan);
        if (!(e instanceof PolarsFrameEngine)) {
            return new Ran(e.execute(plan.optimise(), sources), e.name(), null, null);
        }
        Recording rec = new Recording(worker.forCaller(viewer == null ? ComputeFrameWorker.SYSTEM : viewer, views == null ? p -> SourceView.OPEN : views));
        PolarsFrameEngine p = engine(rec);
        Frame f = p.execute(plan.optimise(), sources);
        FrameWorker.Answer a = rec.answer;
        return new Ran(f, "polars", a == null ? null : a.file(), a == null ? null : a.release());
    }

    /** The files this service writes for its own copies of heap sources (their view is open: they hold what the caller already read). */
    public Optional<Path> inputsRoot() {
        return Optional.ofNullable(inputs);
    }

    /** A worker that remembers the answer of its one run, so the caller can find the file of a result frame. */
    private static final class Recording implements FrameWorker {
        private final ComputeFrameWorker inner;
        volatile Answer answer;

        Recording(ComputeFrameWorker inner) {
            this.inner = inner;
        }

        @Override
        public Answer run(String planJson, Map<String, Path> sources, boolean streaming, java.time.Duration timeout) {
            answer = inner.run(planJson, sources, streaming, timeout);
            return answer;
        }

        @Override
        public MathHealth health() {
            return inner.health();
        }
    }

    private PolarsFrameEngine engine(FrameWorker w) {
        PolarsFrameEngine e = new PolarsFrameEngine(w, inputs, settings.timeout(), settings.streamingAbove());
        e.unsupportedOperations(noInt128);
        return e;
    }

    /** The name of the engine that would run the plan: {@code java} or {@code polars} (an error in words for {@code polars} when it cannot). */
    public String engineFor(Plan plan) {
        return choose(plan).name();
    }

    /** The name of the engine that would run the lazy frame: {@code java} or {@code polars}. */
    public String engineFor(LazyFrame lf) {
        return choose(lf.plan()).name();
    }

    public FrameEngine java() {
        return JavaFrameEngine.INSTANCE;
    }

    public Optional<FrameEngine> polars() {
        return Optional.ofNullable(polars);
    }

    /** The setting {@code compute.frames.engine}. */
    public String setting() {
        return settings.engine();
    }

    /** The worker's capabilities from the start probe (empty when Polars is not available). */
    public Map<String, Object> capabilities() {
        return capabilities;
    }

    /** Why Polars does not serve (empty when it does). */
    public List<String> reasons() {
        return reasons;
    }

    private FrameEngine choose(Plan plan) {
        String want = settings.engine();
        if ("java".equals(want)) {
            return JavaFrameEngine.INSTANCE;
        }
        PolarsFrameEngine p = polars;
        if ("polars".equals(want)) {
            if (p == null) {
                throw new MathException("compute.frames.engine is polars, but " + String.join("; ", reasons));
            }
            List<String> no = p.unsupported(plan);
            if (!no.isEmpty()) {
                throw new MathException("compute.frames.engine is polars, but " + String.join("; ", no));
            }
            return p;
        }
        return p != null && p.health().state() == MathHealth.State.UP && p.unsupported(plan).isEmpty() ? p : JavaFrameEngine.INSTANCE;
    }

    private static List<String> strings(Object o) {
        List<String> out = new ArrayList<>();
        if (o instanceof List<?> l) {
            l.forEach(x -> out.add(String.valueOf(x)));
        }
        return out;
    }
}
