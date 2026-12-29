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

import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import com.ash.drishtiplatform.framework.compute.sched.FairQueue;
import com.ash.drishtiplatform.framework.compute.sched.Latencies;
import com.ash.drishtiplatform.framework.compute.worker.Scratch;
import com.ash.drishtiplatform.api.engine.Control;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.api.engine.Worker;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One pool on this node (docs/guides/rupaka/README.md section 7): its fair queue and the dispatch to its worker set. The processes are the node's
 * one supervisor's ({@link Worker}: it starts them on demand up to {@code workers.max}, keeps {@code workers.min}, stops idle ones after
 * {@code idle-stop}, replaces one after {@code recycle-after} requests and a dead one by the next call, enforces the wall-time budget and
 * the cancel, and counts them against the node's one cap on Python workers); this class starts no process. Concurrency is the number of
 * workers: each runs one request at a time, on its own virtual thread on the server side. What the supervisor does not do stays here: round
 * robin among people, the bounded queue of each class (back-pressure) and the request's scratch folder with its inputs and results.
 */
final class Pool implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(Pool.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    /** The codes the worker answers with ({@code drishti_engine_python.worker}); this class is the one place they become the pool's own. */
    static final String E_REFUSED = "PYT-4002";
    static final String E_LIMIT = "PYT-2072";
    static final String E_CRASHED = "ENG-7001";
    static final String E_FAILED = "ENG-9000";
    static final String E_CANCELLED = "ENG-5010";
    /** What the worker says when its child died (the supervisor's own ENG-7001, a worker process that ended, says something else). */
    private static final String CHILD_CRASHED = "the computation crashed";
    /** The pack functions' engine ({@code PythonFunctions.ENGINE}; a test keeps the two equal). */
    static final String FUNCTION_ENGINE = "drishti_engine_python.function:FunctionEngine";
    /** The frame engine ({@code ComputeFrameWorker.ENGINE}; a test keeps the two equal): Drishti's own translator of the frame contract, never people's code. */
    static final String FRAME_ENGINE = "drishti_engine_python.frame:PolarsFrameEngine";
    /** The engines that are given shared maps; a request's engine is matched by exact string, nothing else (no prefix, no case folding). */
    static final java.util.Set<String> MAPPED_ENGINES = java.util.Set.of(FUNCTION_ENGINE, FRAME_ENGINE);
    /** The exit code a warm worker's memory watchdog uses ({@code guard.EXIT_MEMORY}). */
    static final int EXIT_MEMORY = 86;
    /** The exit code of a worker that stopped before its first request (no pyarrow, no strict sandbox, an engine that does not load); its own words go to the log. */
    static final int EXIT_START = 3;

    /** One request in this pool. */
    final class Job implements FairQueue.Item, ComputeHandle {
        final ComputeRequest req;
        final CompletableFuture<ComputeResult> future = new CompletableFuture<>();
        final ProgressSink progress;
        final long enqueued = System.nanoTime();
        final long deadline;
        volatile boolean cancelled;
        volatile String state = "queued";
        volatile String worker;
        int slot;

        Job(ComputeRequest req, ProgressSink progress, long deadline) {
            this.req = req;
            this.progress = progress;
            this.deadline = deadline;
        }

        @Override
        public RequestClass cls() {
            return req.cls();
        }

        @Override
        public String user() {
            return req.viewer().user();
        }

        @Override
        public String id() {
            return req.id();
        }

        @Override
        public CompletableFuture<ComputeResult> result() {
            return future;
        }

        @Override
        public String state() {
            return state;
        }

        @Override
        public void cancel() {
            cancelled = true;
            boolean removed;
            lock.lock();
            try {
                removed = queue.remove(this);
            } finally {
                lock.unlock();
            }
            if (removed) {
                fail(this, new ComputeException(ComputeException.Code.CANCELLED, "the computation was cancelled before it started", req.id(), null));
            }
        }
    }

    private final PoolSettings settings;
    private final ComputeSettings compute;
    private final String node;
    private final java.util.function.Supplier<Worker> workerSet;
    private Worker workers;                                 // the supervisor's set of this pool: made at the first request (guarded by lock)
    private final java.util.function.Consumer<Finished> finished;
    private final ReentrantLock lock = new ReentrantLock();
    private final FairQueue<Job> queue;
    private final List<Job> running = new ArrayList<>();
    private final java.util.BitSet slots = new java.util.BitSet();   // the worker slot each running request holds: its stable name in logs and Admin
    private int active;                                     // requests holding a slot (running or waiting for their worker)
    private volatile boolean closed;
    private final Latencies queueMs = new Latencies(4096);
    private final Latencies runMs = new Latencies(4096);
    private final AtomicLong startFailures = new AtomicLong();
    private final AtomicLong crashed = new AtomicLong();
    private final Map<ComputeException.Code, AtomicLong> failures = new EnumMap<>(ComputeException.Code.class);
    private final AtomicLong served = new AtomicLong();

    /** What a finished request reports to the service (its recent list and audit). */
    record Finished(ComputeRequest req, String outcome, long queuedMs, long runMs, String worker) {}

    /**
     * @param workerSet makes the pool's worker set at the first request (the supervisor's, with the pool's limits, mode and isolation): it checks the
     *     pool's environment then, and refuses in words ({@link ComputeException}) when the node cannot run it
     */
    Pool(PoolSettings settings, ComputeSettings compute, String node, java.util.function.Supplier<Worker> workerSet,
            java.util.function.Consumer<Finished> finished) {
        this.settings = settings;
        this.compute = compute;
        this.node = node;
        this.workerSet = workerSet;
        this.finished = finished;
        this.queue = new FairQueue<>(compute.queueInteractive(), compute.queueEvent(), compute.queueBatch(), compute.maxInflightPerUser(),
                settings.batchSlots());
        for (ComputeException.Code c : ComputeException.Code.values()) {
            failures.put(c, new AtomicLong());
        }
    }

    PoolSettings settings() {
        return settings;
    }

    /** Queues the request (or refuses it at once when its class's queue is full: back-pressure). */
    ComputeHandle submit(ComputeRequest req, ProgressSink progress) {
        java.time.Duration budget = req.timeout() != null ? req.timeout() : compute.timeout(settings, req.cls());
        Job job = new Job(req, progress == null ? ProgressSink.NONE : progress, System.nanoTime() + budget.toNanos());
        lock.lock();
        try {
            if (closed) {
                throw new ComputeException(ComputeException.Code.OFF, "compute pool " + settings.name() + " is stopping");
            }
            if (!queue.offer(job)) {
                failures.get(ComputeException.Code.BUSY).incrementAndGet();
                throw new ComputeException(ComputeException.Code.BUSY, "compute pool " + settings.name() + " is busy (" + queue.size(req.cls())
                        + " " + req.cls().label() + " requests waiting): try again in a moment", req.id(), null);
            }
        } finally {
            lock.unlock();
        }
        pump();
        return job;
    }

    /** Starts as many waiting requests as there are free worker slots. */
    void pump() {
        List<Runnable> launches = new ArrayList<>();
        lock.lock();
        try {
            while (!closed && active < settings.workersMax()) {
                Job job = queue.next();
                if (job == null) {
                    break;
                }
                active++;
                job.slot = slots.nextClearBit(0);
                slots.set(job.slot);
                job.state = "running";
                running.add(job);
                launches.add(() -> execute(job));
            }
        } finally {
            lock.unlock();
        }
        for (Runnable r : launches) {
            Thread.ofVirtual().name("compute-" + settings.name()).start(r);
        }
    }

    private void execute(Job job) {
        long queued = (System.nanoTime() - job.enqueued) / 1_000_000;
        queueMs.add(queued);
        long t0 = System.nanoTime();
        String outcome = "done";
        try {
            if (job.cancelled) {
                throw new ComputeException(ComputeException.Code.CANCELLED, "the computation was cancelled before it started", job.id(), null);
            }
            if (System.nanoTime() >= job.deadline) {
                throw new ComputeException(ComputeException.Code.TIMEOUT, "the computation waited longer than its time budget for a worker", job.id(), null);
            }
            job.worker = node + "/" + settings.name() + "#" + (job.slot + 1);
            ComputeResult r;
            try (Scratch scratch = Scratch.create(compute.scratch(), job.id())) {
                Map<String, String> files = scratch.writeInputs(job.req.inputs());
                files.putAll(scratch.writeFiles(job.req.files()));
                Map<String, Object> leases = leases(job, scratch);
                Map<String, Object> answer = ask(job, scratch.dir(), files, leases);
                r = result(job, answer, scratch, queued, (System.nanoTime() - t0) / 1_000_000);
            }                                                               // the scratch folder is gone before anyone hears the answer
            served.incrementAndGet();
            runMs.add(r.runMs());
            job.state = "done";
            job.future.complete(r);
        } catch (ComputeException e) {
            outcome = e.code().label();
            if (e.code() == ComputeException.Code.CRASHED) {
                crashed.incrementAndGet();
            }
            fail(job, e.forRequest(job.id()));
        } catch (RuntimeException e) {
            outcome = ComputeException.Code.FAILED.label();
            LOG.warn("compute {}: request {} failed in the supervisor", settings.name(), job.id(), e);
            fail(job, new ComputeException(ComputeException.Code.FAILED, "the computation failed (request " + job.id() + ")", job.id(), e));
        } finally {
            release(job);
            finished.accept(new Finished(job.req, outcome, queued, (System.nanoTime() - t0) / 1_000_000, job.worker));
        }
    }

    /** The pool's worker set, made once. */
    private Worker workers() {
        lock.lock();
        try {
            if (closed) {
                throw new ComputeException(ComputeException.Code.OFF, "compute pool " + settings.name() + " stopped");
            }
            if (workers == null) {
                workers = workerSet.get();
            }
            return workers;
        } finally {
            lock.unlock();
        }
    }

    private Worker workersIfMade() {
        lock.lock();
        try {
            return workers;
        } finally {
            lock.unlock();
        }
    }

    /** One call on the pool's worker set: the request as JSON, the answer as JSON; the supervisor's refusals say in words what went wrong. */
    private Map<String, Object> ask(Job job, Path scratch, Map<String, String> files, Map<String, Object> leases) {
        byte[] body;
        try {
            body = JSON.writeValueAsBytes(message(job, scratch, files, leases));
        } catch (java.io.IOException e) {
            throw new ComputeException(ComputeException.Code.INVALID, "the request could not be written", job.id(), e);
        }
        Control control = new Control() {
            @Override
            public boolean cancelled() {
                return job.cancelled;
            }

            @Override
            public void check() throws EngineException {
                // the supervisor ends a call past its deadline or cancelled
            }

            @Override
            public Instant deadline() {
                return Instant.now().plusNanos(Math.max(0, job.deadline - System.nanoTime()));
            }

            @Override
            public void progress(double fraction, String words) {
                // the worker's progress arrives through the call's progress callback
            }

            @Override
            public void interim(com.ash.drishtiplatform.api.engine.Answer answer) {
                // no interim answers
            }
        };
        try {
            byte[] out = workers().call(job.id(), "run", body, job.cls() == RequestClass.BATCH ? com.ash.drishtiplatform.api.engine.RequestClass.BATCH
                    : job.cls() == RequestClass.EVENT ? com.ash.drishtiplatform.api.engine.RequestClass.EVENT : com.ash.drishtiplatform.api.engine.RequestClass.INTERACTIVE, control,
                    (words, b) -> relay(job, words), job.req.hostCalls() == null ? null : job.req.hostCalls().apply(scratch));
            return JSON.readValue(new String(out, StandardCharsets.UTF_8), new TypeReference<Map<String, Object>>() {});
        } catch (EngineException e) {
            throw refused(job, e);
        } catch (java.io.IOException e) {
            throw new ComputeException(ComputeException.Code.INVALID, "the computation returned an invalid result", job.id(), e);
        }
    }

    private void relay(Job job, String words) {
        try {
            job.progress.progress(job.id(), JSON.readValue(words, new TypeReference<Map<String, Object>>() {}));
        } catch (java.io.IOException | RuntimeException e) {
            LOG.debug("compute {}: a progress report that is not a document was ignored", settings.name());
        }
    }

    /** What the supervisor's or the worker's refusal means to the person who asked (the words of every code are the ones the pool always used). */
    private ComputeException refused(Job job, EngineException e) {
        String code = e.code() == null ? "" : e.code();
        String id = job.id();
        if (code.equals(E_CRASHED) && e.getMessage() != null && e.getMessage().startsWith(CHILD_CRASHED)) {
            return new ComputeException(ComputeException.Code.CRASHED, e.getMessage(), id, null);   // the worker's child died
        }
        switch (code) {
            case E_REFUSED:
                return new ComputeException(ComputeException.Code.ENGINE, e.getMessage(), id, null);
            case E_LIMIT:
                return new ComputeException(ComputeException.Code.LIMIT, e.getMessage(), id, null);
            case E_FAILED:
                return new ComputeException(ComputeException.Code.FAILED, "the computation failed (request " + id + "; the details are in the server's log)", id, null);
            case E_CANCELLED:
                return new ComputeException(ComputeException.Code.CANCELLED, "the computation was cancelled", id, null);
            case "ENG-5011", "ENG-5001":
                return new ComputeException(ComputeException.Code.TIMEOUT, "the computation passed its time budget and was stopped", id, null);
            default:
                break;
        }
        if (e.kind() == EngineException.Kind.TIMED_OUT) {
            return new ComputeException(ComputeException.Code.TIMEOUT, "the computation passed its time budget and was stopped", id, null);
        }
        if (e.kind() == EngineException.Kind.CANCELLED) {
            return new ComputeException(ComputeException.Code.CANCELLED, "the computation was cancelled", id, null);
        }
        if (code.equals("ENG-7001")) {                                     // the worker's process ended during the call, or could not start
            Worker.Status st = workers().status();
            if (st.lastExit() != null && st.lastExit() == EXIT_MEMORY) {
                return new ComputeException(ComputeException.Code.LIMIT, "the computation passed its memory limit and the worker was stopped", id, null);
            }
            if (st.lastExit() == null) {
                startFailures.incrementAndGet();
                return new ComputeException(ComputeException.Code.REFUSED, "the worker of pool " + settings.name() + " could not start: " + e.getMessage()
                        + "; set drishti.python (or DRISHTI_PYTHON) to a Python 3.10+ interpreter", id, null);
            }
            if (st.lastExit() == EXIT_START) {
                startFailures.incrementAndGet();
                return new ComputeException(ComputeException.Code.REFUSED, "the worker of pool " + settings.name() + " could not start (exit code " + EXIT_START
                        + "): the interpreter needs pyarrow for the worker package, or the sandbox or an engine could not be set up; the worker's own words are in the server's log", id, null);
            }
            return new ComputeException(ComputeException.Code.CRASHED, "the worker crashed (exit code " + st.lastExit() + ")", id, null);
        }
        if (code.startsWith("ENG-7")) {                                    // another wire, a sandbox or a seam the host does not offer
            return new ComputeException(ComputeException.Code.REFUSED, "compute pool " + settings.name() + ": " + e.getMessage(), id, null);
        }
        LOG.warn("compute {}: request {} ended with {}: {}", settings.name(), id, code, e.getMessage());
        return new ComputeException(ComputeException.Code.FAILED, "the computation failed (request " + id + "; the details are in the server's log)", id, e);
    }

    private void fail(Job job, ComputeException e) {
        failures.get(e.code()).incrementAndGet();
        job.state = e.code() == ComputeException.Code.CANCELLED ? "cancelled" : "failed";
        job.future.completeExceptionally(e);
    }

    private void release(Job job) {
        lock.lock();
        try {
            active--;
            running.remove(job);
            slots.clear(job.slot);
            queue.finished(job);
        } finally {
            lock.unlock();
        }
        pump();
    }

    /**
     * The request's mapped inputs as the worker's leases (engine API 0.1.7): the file's real path and its identity (device, inode, size,
     * modification time in nanoseconds) as the host sees it now, so the worker, which opens the file itself, can tell it is the same one. A
     * pack function's or the frame engine only ({@link #MAPPED_ENGINES}); a file that is missing, not a regular file, or too small for its matrix is refused in words, never mapped.
     */
    private Map<String, Object> leases(Job job, Scratch scratch) {
        ComputeRequest r = job.req;
        if (r.mapped().isEmpty()) {
            return Map.of();
        }
        if (r.engine() == null || !MAPPED_ENGINES.contains(r.engine())) {
            throw new ComputeException(ComputeException.Code.REFUSED, "compute pool " + settings.name() + ": shared maps are given to pack functions and the frame engine only", job.id(), null);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, MappedInput> e : r.mapped().entrySet()) {
            String name = e.getKey();
            MappedInput in = e.getValue();
            Path real;
            long dev = 0;
            long ino = 0;
            long size;
            java.nio.file.attribute.FileTime mtime;
            try {
                real = in.file().toRealPath();
                if (!Files.isRegularFile(real)) {
                    throw new ComputeException(ComputeException.Code.REFUSED, "the mapped input " + name + " is not a regular file", job.id(), null);
                }
                try {
                    Map<String, Object> a = Files.readAttributes(real, "unix:dev,ino,size,lastModifiedTime");
                    dev = ((Number) a.get("dev")).longValue();
                    ino = ((Number) a.get("ino")).longValue();
                    size = ((Number) a.get("size")).longValue();
                    mtime = (java.nio.file.attribute.FileTime) a.get("lastModifiedTime");
                } catch (UnsupportedOperationException | IllegalArgumentException x) {      // Windows: size and time only (the worker checks those)
                    java.nio.file.attribute.BasicFileAttributes a = Files.readAttributes(real, java.nio.file.attribute.BasicFileAttributes.class);
                    size = a.size();
                    mtime = a.lastModifiedTime();
                }
            } catch (java.io.IOException x) {
                throw new ComputeException(ComputeException.Code.REFUSED, "the mapped input " + name + " cannot be read (" + x.getClass().getSimpleName()
                        + ": " + x.getMessage() + ")", job.id(), x);
            }
            if (in.kind() == MappedInput.Kind.MATRIX_FLOAT32) {
                throw new ComputeException(ComputeException.Code.REFUSED, "the mapped input " + name + " is a FLOAT32 matrix, which a function is not handed",
                        job.id(), null);
            }
            if (in.kind() == MappedInput.Kind.MATRIX_FLOAT64) {
                long bytes;
                try {
                    bytes = Math.addExact(in.offset(), Math.multiplyExact(Math.multiplyExact((long) in.rows(), (long) in.width()), 8L));
                } catch (ArithmeticException x) {
                    throw new ComputeException(ComputeException.Code.REFUSED, "the matrix of the mapped input " + name + " is too large", job.id(), null);
                }
                if (bytes > size) {
                    throw new ComputeException(ComputeException.Code.REFUSED, "the matrix of the mapped input " + name + " (" + in.rows() + " rows of "
                            + in.width() + " numbers from byte " + in.offset() + ") does not fit its file of " + size + " bytes", job.id(), null);
                }
            }
            if (in.index() != null && in.from() != -1) {
                throw new ComputeException(ComputeException.Code.REFUSED, "the mapped input " + name + " takes a row range or a row index, not both", job.id(), null);
            }
            String indexFile = null;
            if (in.index() != null) {
                indexFile = "in/" + name + ".idx";
                java.nio.IntBuffer ix = in.index().duplicate();
                java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocate(ix.remaining() * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN);
                bb.asIntBuffer().put(ix);
                try {
                    Files.write(scratch.dir().resolve(indexFile), bb.array());
                } catch (java.io.IOException x) {
                    throw new ComputeException(ComputeException.Code.FAILED, "the row index of the mapped input " + name + " could not be written", job.id(), x);
                }
            }
            java.time.Instant t = mtime.toInstant();
            Map<String, Object> l = new LinkedHashMap<>();
            l.put("kind", in.kind().name());
            l.put("path", real.toString());
            l.put("offset", in.offset());
            l.put("rows", in.rows());
            l.put("width", in.width());
            l.put("from", in.from());
            l.put("to", in.to());
            l.put("index", indexFile);
            l.put("whole", !r.rowSubsets().contains(name));
            l.put("dev", dev);
            l.put("ino", ino);
            l.put("size", size);
            l.put("mtime_ns", t.getEpochSecond() * 1_000_000_000L + t.getNano());
            out.put(name, l);
        }
        return out;
    }

    private Map<String, Object> message(Job job, Path scratch, Map<String, String> files, Map<String, Object> leases) {
        ComputeRequest r = job.req;
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", "run");
        m.put("id", r.id());
        m.put("engine", r.engine());
        m.put("kind", r.kind());
        m.put("params", r.params());
        m.put("user", r.viewer().user());
        m.put("roles", r.viewer().roles());
        m.put("viewSignature", r.viewer().viewSignature());
        m.put("cls", r.cls().label());
        m.put("seed", r.seed());
        m.put("scratch", scratch.toAbsolutePath().toString());
        m.put("inputs", files);
        m.put("cpuSeconds", settings.cpuSeconds());
        if (!leases.isEmpty()) {
            m.put("mapped", leases);
        }
        if (r.chunk() != null) {
            m.put("chunk", Map.of("parent", r.chunk().parent(), "index", r.chunk().index(), "of", r.chunk().of()));
        }
        return m;
    }

    @SuppressWarnings("unchecked")
    private ComputeResult result(Job job, Map<String, Object> msg, Scratch scratch, long queued, long run) {
        Object rows = msg.get("rows");
        Object tables = msg.get("tables");
        Object meta = msg.get("meta");
        Object files = msg.get("files");
        if (rows != null && !(rows instanceof List<?>) || tables != null && !(tables instanceof Map<?, ?>) || meta != null && !(meta instanceof Map<?, ?>)
                || files != null && !(files instanceof Map<?, ?>)) {
            throw new ComputeException(ComputeException.Code.INVALID, "the computation returned an invalid result", job.id(), null);
        }
        List<Map<String, Object>> rs = new ArrayList<>();
        if (rows != null) {
            for (Object o : (List<Object>) rows) {
                rs.add(o instanceof Map<?, ?> mm ? (Map<String, Object>) mm : Map.of("value", o));
            }
        }
        Map<String, String> names = new LinkedHashMap<>();
        if (tables != null) {
            ((Map<String, Object>) tables).forEach((k, v) -> names.put(k, String.valueOf(v)));
        }
        Map<String, String> fileNames = new LinkedHashMap<>();
        if (files != null) {
            ((Map<String, Object>) files).forEach((k, v) -> fileNames.put(k, String.valueOf(v)));
        }
        if (job.req.keepResults() != null) {                                // the host maps the answer in place: its files are moved, not read
            Map<String, java.nio.file.Path> kept = scratch.keep(fileNames, job.req.keepResults(), compute.maxResultBytes());
            return new ComputeResult(job.id(), rs, Map.of(), meta == null ? Map.of() : (Map<String, Object>) meta, job.worker, node, queued, run, Map.of(), kept);
        }
        Map<String, ArrowTable> read = scratch.readResults(names, compute.maxResultBytes());
        return new ComputeResult(job.id(), rs, read, meta == null ? Map.of() : (Map<String, Object>) meta, job.worker, node, queued, run,
                scratch.readFiles(fileNames, compute.maxResultBytes()));
    }

    /** Housekeeping, every second: expired waiting requests time out. (Workers between min and max, idle stops and recycling are the supervisor's.) */
    void tick() {
        List<Job> expired = new ArrayList<>();
        long now = System.nanoTime();
        lock.lock();
        try {
            if (closed) {
                return;
            }
            for (Job j : queue.waiting()) {
                if (now >= j.deadline && queue.remove(j)) {
                    expired.add(j);
                }
            }
        } finally {
            lock.unlock();
        }
        expired.forEach(j -> fail(j, new ComputeException(ComputeException.Code.TIMEOUT, "the computation waited longer than its time budget for a worker",
                j.id(), null)));
    }

    /** The pool's state for Admin → Compute and for other nodes deciding where to send work. */
    Map<String, Object> stats() {
        Map<String, Object> m = new LinkedHashMap<>();
        List<Map<String, Object>> list = new ArrayList<>();
        int waiting;
        Map<String, Object> queues = new LinkedHashMap<>();
        Worker w = workersIfMade();
        Worker.Status st = w == null ? new Worker.Status(Worker.Status.STOPPED, "", 0, 0, 0, 0, null, 0) : w.status();
        lock.lock();
        try {
            m.put("name", settings.name());
            m.put("node", node);
            m.put("mode", settings.mode().resolved().name().toLowerCase(java.util.Locale.ROOT));
            m.put("environment", settings.environment());
            m.put("engines", settings.engines());
            m.put("workersMin", settings.workersMin());
            m.put("workersMax", settings.workersMax());
            m.put("busy", active);
            m.put("idle", Math.max(0, st.processes() - st.busy()));
            m.put("starting", Worker.Status.RESTARTING.equals(st.state()) ? 1 : 0);
            for (RequestClass c : RequestClass.values()) {
                queues.put(c.label(), queue.size(c));
            }
            waiting = queue.size();
            for (Job j : running) {
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("id", j.worker == null ? "(starting)" : j.worker);
                r.put("state", "busy");
                r.put("request", j.id());
                r.put("user", j.user());
                r.put("class", j.cls().label());
                r.put("kind", j.req.kind());
                r.put("forMs", (System.nanoTime() - j.enqueued) / 1_000_000);
                list.add(r);
            }
        } finally {
            lock.unlock();
        }
        m.put("queued", waiting);
        m.put("queues", queues);
        m.put("batchSlots", settings.batchSlots());
        m.put("served", served.get());
        m.put("processes", st.processes());
        m.put("state", st.state());
        if (st.words() != null && !st.words().isBlank()) {
            m.put("words", st.words());
        }
        m.put("startFailures", startFailures.get());
        m.put("recycled", settings.recycleAfter() > 0 ? served.get() / settings.recycleAfter() : 0L);
        m.put("crashed", crashed.get());
        m.put("exits", st.exits());
        m.put("lastExit", st.lastExit());
        Map<String, Long> f = new LinkedHashMap<>();
        failures.forEach((k, v) -> {
            if (v.get() > 0) {
                f.put(k.label(), v.get());
            }
        });
        m.put("failures", f);
        m.put("queueMs", queueMs.summary());
        m.put("runMs", runMs.summary());
        m.put("workers", list);
        return m;
    }

    /** Free capacity for a fan-out decision: max workers, busy and waiting. */
    int[] load() {
        lock.lock();
        try {
            return new int[] {settings.workersMax(), active, queue.size()};
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void close() {
        List<Job> waiting;
        List<Job> busy;
        lock.lock();
        try {
            closed = true;
            waiting = queue.waiting();
            waiting.forEach(queue::remove);
            busy = new ArrayList<>(running);
        } finally {
            lock.unlock();
        }
        waiting.forEach(j -> fail(j, new ComputeException(ComputeException.Code.OFF, "compute pool " + settings.name() + " stopped", j.id(), null)));
        busy.forEach(j -> j.cancelled = true);
        Worker w = workersIfMade();
        if (w != null) {
            w.close();
        }
    }
}
