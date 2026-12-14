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
package com.ash.drishtiplatform.framework.server.analytics.host.pivot.functions;

import com.ash.drishtiplatform.api.error.DrishtiException;
import com.ash.drishtiplatform.api.error.ErrorCode;
import com.ash.drishtiplatform.engines.analytics.python.PythonFunctionClient;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowIpc;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import com.ash.drishtiplatform.api.analytics.Batch;
import com.ash.drishtiplatform.api.engine.Answer;
import com.ash.drishtiplatform.api.engine.Control;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.RequestClass;
import com.ash.drishtiplatform.api.engine.Worker;
import com.ash.drishtiplatform.api.engine.WorkerSpec;
import com.ash.drishtiplatform.api.engine.Workers;
import com.ash.drishtiplatform.api.engine.host.process.Supervisor;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The {@code pivot-fn} pool (ARCHITECTURE.md section 26.5): the sandboxed Python workers of custom pivot functions, started and watched by the
 * node's one worker supervisor ({@code Supervisor.workersFor}), never by this class. One worker set a function version (its rows never meet
 * another function's code), at most {@code workers} processes each and none while idle; a call carries the function's code (a worker loads it
 * once and keeps it) and its batch as Arrow IPC bytes, never a file, so memory-only data is never written; a state comes back as bytes. A
 * call over its time limit stops its worker (the supervisor ends the process; a new one starts on demand) and is refused in words; a worker
 * that dies is replaced. With no interpreter the supervisor can run, every call says why ({@code drishti.python}).
 */
public final class SupervisedPythonClient implements PythonFunctionClient, AutoCloseable {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String MODULE = "drishti_engine_python.pivot_fn";

    private final Workers workers;
    private final String sdk;
    private final int max;
    private final long timeoutMs;
    private final long memoryBytes;
    private final String interpreterWords;
    private final Map<String, Worker> sets = new HashMap<>();
    private final AtomicLong ids = new AtomicLong();
    private boolean closed;

    /** A response: its header and body. */
    private record Frame(Map<String, Object> header, byte[] body) {}

    /**
     * @param supervisor the node's one supervisor
     * @param sdk the compute SDK folder on the module path ({@code Sdk.install}), laid under {@code work}: the supervisor takes a code path relative to its work folder
     * @param work this pool's folder under the supervisor's workers (absolute, inside the data folder)
     * @param workerCount the most worker processes of one function version
     * @param timeoutSeconds the longest one call may take
     * @param memoryMb memory a worker may use
     */
    public SupervisedPythonClient(Supervisor supervisor, Path sdk, Path work, int workerCount, int timeoutSeconds, int memoryMb) {
        this(supervisor.workersFor("pivot-fn", work), sdk, work, workerCount, timeoutSeconds, memoryMb);
    }

    /** The same over a worker seam of the caller's making (the node's, behind the one cap on Python workers). */
    public SupervisedPythonClient(Workers seam, Path sdk, Path work, int workerCount, int timeoutSeconds, int memoryMb) {
        this.workers = seam;
        this.sdk = work.relativize(sdk).toString().replace('\\','/');
        this.max = Math.max(1, workerCount);
        this.timeoutMs = Math.max(1, timeoutSeconds) * 1000L;
        this.memoryBytes = (long) Math.max(1, memoryMb) << 20;
        this.interpreterWords = "set " + com.ash.drishtiplatform.framework.common.support.PythonSetting.PROPERTY + " (or " + com.ash.drishtiplatform.framework.common.support.PythonSetting.ENV + ") to a Python " + com.ash.drishtiplatform.framework.common.support.PythonSetting.FLOOR + " or later";
    }

    /** The worker set of one function version, started on first use. */
    private synchronized Worker set(String sha) {
        if (closed) {
            throw new DrishtiException(ErrorCode.PIVOT_FUNCTION_OFF, "the Python function workers are stopped (the server is shutting down)");
        }
        Worker w = sets.get(sha);
        if (w != null) {
            return w;
        }
        try {
            WorkerSpec spec = new WorkerSpec("fn-" + sha.substring(0, Math.min(12, sha.length())).toLowerCase(java.util.Locale.ROOT),
                    WorkerSpec.Kind.PYTHON, MODULE, List.of(), List.of(sdk), 0, max, "warm", "standard", memoryBytes, 0, 0,
                    Duration.ofSeconds(60), Duration.ofSeconds(20), 1.0 / max);
            w = workers.start(spec);
        } catch (EngineException e) {
            throw new DrishtiException(ErrorCode.PIVOT_FUNCTION_OFF, "the Python function worker cannot start: " + e.getMessage()
                    + (e.getMessage().contains(com.ash.drishtiplatform.framework.common.support.PythonSetting.PROPERTY) ? "" : "; " + interpreterWords));
        }
        sets.put(sha, w);
        return w;
    }

    private Frame call(Spec f, String op, byte[] body) {
        Map<String, Object> h = new LinkedHashMap<>();
        h.put("op", op);
        h.put("fn", f.sha256());
        h.put("code", f.code());                                         // a worker loads it once and keeps it
        h.put("entry", f.entry());
        h.put("params", f.params());
        h.put("inputs", f.inputs());
        Worker w = set(f.sha256());
        Instant deadline = Instant.now().plusMillis(timeoutMs);
        try {
            byte[] answer = w.call("pf-" + ids.incrementAndGet(), op, frame(h, body), RequestClass.INTERACTIVE, new Deadline(deadline));
            Frame r = unframe(answer);
            check(f, r);
            return r;
        } catch (EngineException e) {
            throw refused(f, e);
        } catch (IOException e) {
            throw new DrishtiException(ErrorCode.PIVOT_FUNCTION_LIMIT, f.ref() + ": the Python function worker answered garbage: " + e.getMessage());
        }
    }

    private DrishtiException refused(Spec f, EngineException e) {
        String code = e.code() == null ? "" : e.code();
        String words = e.getMessage() == null ? code : e.getMessage();
        if (code.equals("ENG-5001") || words.contains("deadline") || words.contains("time limit")) {
            return new DrishtiException(ErrorCode.PIVOT_FUNCTION_LIMIT, f.ref() + ": a Python function call passed its time limit of " + timeoutMs / 1000
                    + " s (drishti.pivot.functions.python.timeout-seconds); its worker was stopped");
        }
        if (code.equals("ENG-7004") || code.equals("ENG-7002")) {
            return new DrishtiException(ErrorCode.PIVOT_FUNCTION_OFF, "the Python function workers are off: " + words + "; " + interpreterWords);
        }
        return new DrishtiException(ErrorCode.PIVOT_FUNCTION_LIMIT, f.ref() + ": the Python function worker stopped (its memory limit, or a crash; "
                + code + "): " + words);
    }

    private static void check(Spec f, Frame r) {
        if (!Boolean.TRUE.equals(r.header().get("ok"))) {
            String code = String.valueOf(r.header().get("code"));
            String msg = f.ref() + ": " + r.header().get("message");
            throw new DrishtiException("limit".equals(code) || "sandbox".equals(code) ? ErrorCode.PIVOT_FUNCTION_LIMIT
                    : ErrorCode.PIVOT_FUNCTION_INVALID, msg);
        }
    }

    /** A call's limits: the one deadline; nothing cancels it from here. */
    private record Deadline(Instant deadline) implements Control {
        @Override
        public boolean cancelled() {
            return false;
        }

        @Override
        public void check() {
            // the supervisor ends a worker past the deadline
        }

        @Override
        public void progress(double fraction, String words) {
            // a function reports nothing
        }

        @Override
        public void interim(Answer answer) {
            // no interim answers
        }
    }

    /** A header and a body, each length-prefixed (4 bytes big-endian): the worker's {@code write_frame}. */
    private static byte[] frame(Map<String, Object> header, byte[] body) {
        try {
            byte[] h = JSON.writeValueAsBytes(header);
            return ByteBuffer.allocate(8 + h.length + body.length).putInt(h.length).put(h).putInt(body.length).put(body).array();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private static Frame unframe(byte[] b) throws IOException {
        ByteBuffer in = ByteBuffer.wrap(b);
        try {
            byte[] h = new byte[in.getInt()];
            in.get(h);
            byte[] body = new byte[in.getInt()];
            in.get(body);
            return new Frame(JSON.readValue(new String(h, StandardCharsets.UTF_8), Map.class), body);
        } catch (java.nio.BufferUnderflowException | IllegalArgumentException e) {
            throw new IOException("a truncated frame", e);
        }
    }

    private static byte[] pair(byte[] a, byte[] b) {
        return java.nio.ByteBuffer.allocate(4 + a.length + b.length).putInt(a.length).put(a).put(b).array();
    }

    /** A batch as Arrow IPC stream bytes, its columns named by the function's inputs (NaN and null as Arrow nulls). */
    static byte[] arrow(List<String> names, Batch b) {
        List<ArrowTable.Column> cols = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            Object c = b.columns()[i];
            if (c instanceof double[] d) {
                double[] x = java.util.Arrays.copyOf(d, b.rows());
                BitSet nulls = new BitSet();
                for (int r = 0; r < x.length; r++) {
                    if (Double.isNaN(x[r])) {
                        nulls.set(r);
                        x[r] = 0;
                    }
                }
                cols.add(new ArrowTable.Column(names.get(i), ArrowTable.Type.FLOAT64, 1, x, nulls));
            } else {
                String[] s = java.util.Arrays.copyOf((String[]) c, b.rows());
                BitSet nulls = new BitSet();
                for (int r = 0; r < s.length; r++) {
                    if (s[r] == null) {
                        nulls.set(r);
                    }
                }
                cols.add(new ArrowTable.Column(names.get(i), ArrowTable.Type.UTF8, 1, s, nulls));
            }
        }
        return ArrowIpc.toBytes(new ArrowTable(cols));
    }

    @Override
    public byte[] start(Spec f) {
        return call(f, "start", new byte[0]).body();
    }

    @Override
    public byte[] add(Spec f, byte[] state, Batch batch) {
        return call(f, "add", pair(state, arrow(f.inputs(), batch))).body();
    }

    @Override
    public byte[] merge(Spec f, byte[] a, byte[] b) {
        return call(f, "merge", pair(a, b)).body();
    }

    @Override
    public Double finish(Spec f, byte[] state) {
        Object v = call(f, "finish", state).header().get("value");
        return v instanceof Number n ? n.doubleValue() : null;
    }

    /** Worker processes running now, over every function version. */
    public synchronized int workers() {
        int n = 0;
        for (Worker w : sets.values()) {
            n += w.status().processes();
        }
        return n;
    }

    @Override
    public void close() {
        List<Worker> all;
        synchronized (this) {
            closed = true;
            all = new ArrayList<>(sets.values());
            sets.clear();
        }
        all.forEach(Worker::close);
    }
}
