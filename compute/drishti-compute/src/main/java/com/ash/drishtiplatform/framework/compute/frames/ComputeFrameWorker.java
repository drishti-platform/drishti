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

import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.framework.compute.ComputeException;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.ComputeResult;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.RequestClass;
import com.ash.drishtiplatform.math.core.MathException;
import com.ash.drishtiplatform.math.frame.polars.FrameWorker;
import com.ash.drishtiplatform.math.spi.MathHealth;
import java.io.IOException;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The host side of the Polars frame engine: runs a plan in the {@code frames} pool. Each source file is mapped read-only by the worker
 * (never copied through the pipe), and the answer is one Arrow IPC file kept under the compute root's {@code results/}. The engine is
 * Drishti's own translator of the plan, never people's code, and it runs as the system viewer; so the caller's view is decided here, before
 * any lease is made: a source with a masked column is refused (it goes as a copy of the visible columns), and a row-rule subset goes as a
 * {@code whole: false} index the worker reads with {@code inputs.table}, never as the whole file.
 */
final class ComputeFrameWorker implements FrameWorker {

    /** The one engine of the {@code frames} pool; the pool's mapped-engine set holds this exact string (a test keeps the two equal). */
    static final String ENGINE = FrameService.ENGINE;
    private static final String CODE = "PYT-4002: ";
    /** The viewer of a run nobody asked for: the system user {@code frames}. */
    static final ComputeRequest.Viewer SYSTEM = new ComputeRequest.Viewer("frames", java.util.List.of(), "");

    private final ComputeService compute;
    private final String pool;
    private final Function<Path, SourceView> views;
    private final ComputeRequest.Viewer viewer;
    private final java.util.concurrent.atomic.AtomicReference<MathHealth> health;

    /**
     * @param compute the compute service
     * @param pool    the pool that lists {@link #ENGINE} (and nothing else)
     * @param views   the caller's view of each source file; {@link SourceView#OPEN} for a file that is the caller's own
     */
    ComputeFrameWorker(ComputeService compute, String pool, Function<Path, SourceView> views) {
        this(compute, pool, views, SYSTEM, new java.util.concurrent.atomic.AtomicReference<>(MathHealth.down("the frame engine has not been checked yet")));
    }

    private ComputeFrameWorker(ComputeService compute, String pool, Function<Path, SourceView> views, ComputeRequest.Viewer viewer,
            java.util.concurrent.atomic.AtomicReference<MathHealth> health) {
        this.compute = compute;
        this.pool = pool;
        this.views = views;
        this.viewer = viewer;
        this.health = health;
    }

    /** The same worker (and the same health) whose requests carry the caller's viewer, so scheduling limits count the person, not the system user. */
    ComputeFrameWorker forViewer(ComputeRequest.Viewer v) {
        return new ComputeFrameWorker(compute, pool, views, v, health);
    }

    /** The same worker (and the same health) for one caller and the caller's view of the source files (a view is per call, never kept by the service). */
    ComputeFrameWorker forCaller(ComputeRequest.Viewer v, Function<Path, SourceView> callerViews) {
        return new ComputeFrameWorker(compute, pool, callerViews, v, health);
    }

    void health(MathHealth h) {
        this.health.set(h);
    }

    @Override
    public MathHealth health() {
        return health.get();
    }

    /** The request one run sends (a test reads the viewer from it). */
    ComputeRequest.Builder requestFor(String planJson, boolean streaming, Duration timeout) {
        return request().param("plan", planJson).param("streaming", streaming).timeout(timeout);
    }

    @Override
    public Answer run(String planJson, Map<String, Path> sources, boolean streaming, Duration timeout) {
        ComputeRequest.Builder b = requestFor(planJson, streaming, timeout);
        for (Map.Entry<String, Path> e : sources.entrySet()) {          // the caller's view, before any lease
            SourceView v = views.apply(e.getValue());
            if (v.masked()) {
                throw new MathException("the source '" + e.getKey() + "' has columns the caller may not read; a masked view is handed over as a copy of its visible columns, not as a map");
            }
            int[] rows = v.rows();
            if (rows == null) {
                b.mapped(e.getKey(), MappedInput.arrowFile(e.getValue()));
            } else {
                b.mapped(e.getKey(), MappedInput.arrowFile(e.getValue()).select(IntBuffer.wrap(rows)));
                b.rowSubset(e.getKey());
            }
        }
        String id = ComputeRequest.newId();
        Path keep = compute.resultsRoot().resolve(id);
        try {
            ComputeResult r = compute.run(b.id(id).keepResults(keep).build());
            Path file = r.kept().get("result.arrow");
            if (file == null) {
                deleteTree(keep);
                throw new MathException("the frame engine answered no result file");
            }
            return new Answer(file, () -> deleteTree(keep));
        } catch (ComputeException e) {
            deleteTree(keep);
            throw new MathException(words(e));
        }
    }

    /** One probe request: the engine's capabilities (Polars version, Int128, what it cannot run), or the failure's words. */
    Map<String, Object> probe() {
        ComputeRequest.Builder b = request().param("probe", true).timeout(Duration.ofMinutes(2));
        try {
            return compute.run(b.build()).meta();
        } catch (ComputeException e) {
            throw new MathException(words(e));
        }
    }

    private ComputeRequest.Builder request() {
        return ComputeRequest.on(pool, "frame", "frames").engine(ENGINE).viewer(viewer).cls(RequestClass.BATCH);
    }

    private static String words(ComputeException e) {
        String m = String.valueOf(e.getMessage());
        int at = m.indexOf(CODE);
        return at >= 0 ? m.substring(at + CODE.length()) : e.code() + ": " + m;
    }

    private static void deleteTree(Path dir) {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> s = Files.walk(dir)) {
            s.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        } catch (IOException e) {
            // the folder is under the compute root's results/, which the host sweeps at start
        }
    }
}
