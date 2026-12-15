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

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineException.Kind;
import com.ash.drishtiplatform.api.engine.FrameResult;
import com.ash.drishtiplatform.api.engine.Frames;
import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.api.engine.Request;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.Visibility;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.worker.ReadOnly;
import com.ash.drishtiplatform.math.core.MathException;
import com.ash.drishtiplatform.math.frame.Frame;
import com.ash.drishtiplatform.math.frame.Plan;
import com.ash.drishtiplatform.math.frame.polars.FrameArrow;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The host's frames as an engine sees them (engine API 0.1.11, specification 19.9): {@link #forEngine} answers the {@link Frames} of one engine,
 * over the {@link FrameService}. The plan comes in as JSON text and is read by the host; tables and Arrow files are the data; the answer is
 * one Arrow file the host keeps and maps ({@link FrameResult#table()} reads it in place, {@link FrameResult#mapped()} hands it on). The caller's
 * view of a source FILE is decided here before any lease ({@link CallerView}); a table is the engine's own copy. Holds no per-person state: each run
 * carries its own caller, and one audit line {@code frame-run} (the person, the sources by name, the rows out, the engine, the milliseconds,
 * never a value) is written per run.
 */
public final class EngineFrames {

    private static final Logger LOG = LoggerFactory.getLogger(EngineFrames.class);
    private static final String CODE = "ENG-3009";

    /** Where an audit line goes: the audit log's {@code record(user, action, subject, detail)}. */
    @FunctionalInterface
    public interface Audit {
        void record(String user, String action, String subject, String detail);
    }

    private final FrameService frames;
    private final ComputeService compute;
    private final Audit audit;

    /**
     * @param frames  the frame service (the engine choice)
     * @param compute the compute service (its results folder keeps the answers)
     * @param audit   where the {@code frame-run} lines go (null: nowhere)
     */
    public EngineFrames(FrameService frames, ComputeService compute, Audit audit) {
        this.frames = frames;
        this.compute = compute;
        this.audit = audit;
    }

    /** The frames as the engine {@code engineId} sees them: {@code forRequest} finds the person through {@code inFlight}. */
    public Frames forEngine(String engineId, Function<String, Optional<ComputeRequest.Viewer>> inFlight) {
        return new Frames() {
            @Override
            public Run plan(String planJson) throws EngineException {
                try {
                    return new Runner(Plan.fromJson(planJson), engineId, inFlight);
                } catch (MathException e) {
                    throw refused(e.getMessage());
                }
            }
        };
    }

    private static EngineException refused(String words) {
        return new EngineException(CODE, Kind.REFUSED, words);
    }

    private final class Runner implements Frames.Run {
        private final Plan plan;
        private final String engine;
        private final Function<String, Optional<ComputeRequest.Viewer>> inFlight;
        private final Map<String, Frame> tables = new LinkedHashMap<>();
        private final Map<String, MappedInput> files = new LinkedHashMap<>();
        private ComputeRequest.Viewer viewer;
        private Visibility visibility;
        private Instant deadline;
        private EngineException failed;
        private boolean used;

        Runner(Plan plan, String engine, Function<String, Optional<ComputeRequest.Viewer>> inFlight) {
            this.plan = plan;
            this.engine = engine;
            this.inFlight = inFlight;
        }

        @Override
        public Frames.Run source(String name, Table table) throws EngineException {
            try {
                tables.put(name, FrameTables.frame(table));
            } catch (MathException e) {
                throw refused("the source '" + name + "': " + e.getMessage());
            }
            return this;
        }

        @Override
        public Frames.Run source(String name, MappedInput input) throws EngineException {
            if (input.kind() != MappedInput.Kind.ARROW_FILE) {
                throw refused("a frame source is an Arrow file or a table (the source '" + name + "' is a matrix)");
            }
            files.put(name, input);
            return this;
        }

        @Override
        public Frames.Run deadline(Instant at) {
            this.deadline = at;
            return this;
        }

        @Override
        public Frames.Run forRequest(Request request) {
            Optional<ComputeRequest.Viewer> v = inFlight.apply(request.id());
            if (v.isEmpty()) {
                viewer = null;
                failed = new EngineException("ENG-3008", Kind.REFUSED, "the request " + request.id() + " is not in flight on " + engine);
            } else {
                viewer = v.get();
                visibility = request.visibility();
                failed = null;
            }
            return this;
        }

        @Override
        public FrameResult run() throws EngineException {
            if (used) {
                throw refused("a frame run is used once");
            }
            used = true;
            if (failed != null) {
                throw failed;
            }
            if (viewer == null) {
                throw new EngineException("ENG-3008", Kind.REFUSED, "the call names no person: call forRequest(request) first");
            }
            if (deadline != null && !deadline.isAfter(Instant.now())) {
                throw new EngineException("ENG-5011", Kind.TIMED_OUT, "the deadline of the frame run had passed before it started");
            }
            long start = System.nanoTime();
            Map<String, Frame> sources = new LinkedHashMap<>(tables);
            CallerView view = new CallerView(visibility);
            String chosen;
            try {
                chosen = admit(sources, view);
                plan.check(sources);                                        // a missing source, an unknown column, a wrong type: before any data moves
            } catch (MathException e) {
                throw refused(e.getMessage());
            }
            FrameService.Ran ran;
            try {
                ran = frames.run(plan, sources, viewer, view.views());
            } catch (MathException e) {
                audit(sources, 0, chosen, start, "failed");
                throw new EngineException("ENG-9000", Kind.FAILED, e.getMessage());
            }
            return result(ran, sources, start);
        }

        /** The caller's view of each mapped source, then the sources as the chosen engine reads them; answers the engine's name. */
        private String admit(Map<String, Frame> sources, CallerView view) {
            String chosen = frames.engineFor(plan);
            for (Map.Entry<String, MappedInput> e : files.entrySet()) {
                MappedInput in = e.getValue();
                Frame f = FrameArrow.open(in.file());
                int[] rows = view.admit(e.getKey(), in, f.names());
                if (view.masked(in.file())) {
                    throw new MathException("the source '" + e.getKey() + "' has columns the caller may not read; a masked view is handed over as a copy of its visible columns, not as a file");
                }
                sources.put(e.getKey(), rows != null && "java".equals(chosen) ? f.take(rows) : f);       // polars reads the file as the index; the Java engine reads the subset
            }
            return chosen;
        }

        private FrameResult result(FrameService.Ran ran, Map<String, Frame> sources, long start) throws EngineException {
            Path file = ran.file();
            Runnable release = ran.release();
            try {
                if (file == null) {                                          // the Java engine's answer is written once so that it can be mapped and handed on
                    Path dir = compute.resultsRoot().resolve(ComputeRequest.newId());
                    Files.createDirectories(dir);
                    file = dir.resolve("result.arrow");
                    FrameTables.writeOneBatch(FrameTables.arrow(ran.frame()), file);
                    Path folder = dir;
                    release = () -> deleteTree(folder);
                }
                Result r = new Result(new FileTable(file), ran.frame(), file, ran.engine(), release);
                audit(sources, ran.frame().rows(), ran.engine(), start, "ok");
                return r;
            } catch (IOException | RuntimeException e) {
                if (release != null) {
                    release.run();
                }
                throw new EngineException("ENG-9000", Kind.FAILED, "the frame result could not be kept: " + e.getMessage());
            }
        }

        private void audit(Map<String, Frame> sources, int rows, String chosen, long start, String outcome) {
            if (audit != null) {
                long ms = (System.nanoTime() - start) / 1_000_000;
                audit.record(viewer.user(), "frame-run", String.join(",", new ArrayList<>(sources.keySet())),
                        outcome + " engine=" + chosen + " rows=" + rows + " " + ms + " ms");
            }
        }
    }

    private static void deleteTree(Path dir) {
        try {
            ReadOnly.delete(dir);
        } catch (IOException e) {
            LOG.warn("frames: the result folder {} could not be removed now ({}); the next start removes it", dir, e.getMessage());
        }
    }

    /** One answer: the mapped file, the frame that owns it (kept reachable so its cleaner cannot remove the folder early), the call that removes the folder. */
    private static final class Result implements FrameResult {
        private final FileTable table;
        private final Frame owner;
        private final Path file;
        private final String engine;
        private final Runnable release;
        private final AtomicBoolean closed = new AtomicBoolean();

        Result(FileTable table, Frame owner, Path file, String engine, Runnable release) {
            this.table = table;
            this.owner = owner;
            this.file = file;
            this.engine = engine;
            this.release = release;
        }

        @Override
        public Table table() {
            return table;
        }

        @Override
        public Optional<MappedInput> mapped() {
            return closed.get() ? Optional.empty() : Optional.of(MappedInput.arrowFile(file));
        }

        @Override
        public String engine() {
            return engine;
        }

        @Override
        public void close() {
            if (closed.compareAndSet(false, true)) {
                table.close();
                if (release != null) {
                    release.run();
                }
                java.lang.ref.Reference.reachabilityFence(owner);
            }
        }
    }

    /** For tests: the number of files below the service's input folder. */
    static List<Path> inputFiles(FrameService s) throws IOException {
        Optional<Path> in = s.inputsRoot();
        if (in.isEmpty() || !Files.isDirectory(in.get())) {
            return List.of();
        }
        try (var st = Files.walk(in.get())) {
            return st.filter(Files::isRegularFile).toList();
        }
    }
}
