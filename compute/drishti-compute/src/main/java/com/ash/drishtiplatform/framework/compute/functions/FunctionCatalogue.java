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
package com.ash.drishtiplatform.framework.compute.functions;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineException.Kind;
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.api.engine.Functions;
import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.api.engine.Request;
import com.ash.drishtiplatform.api.engine.Table;
import com.ash.drishtiplatform.api.engine.Visibility;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * The host's function catalogue (engine API 0.1.6, specification 19.8): every function of every source under one reference, who may call it
 * (the {@link FunctionGate}) and one audit line per call. Holds sources and the gate only: nothing per person (session isolation), so any
 * number of callers use it at once. Plain Java.
 */
public final class FunctionCatalogue implements Functions {

    private final List<FunctionSource> sources = new CopyOnWriteArrayList<>();
    private final FunctionGate gate;
    private final FunctionStats stats = new FunctionStats();

    public FunctionCatalogue(FunctionGate gate) {
        this.gate = gate;
    }

    /** Adds a source; a function whose reference an earlier source holds is listed off by {@link #list()}. */
    public void add(FunctionSource s) {
        sources.add(s);
    }

    /** Every function in every state, sorted by reference; the later of two with one reference is off, in words. */
    @Override
    public List<FunctionInfo> list() {
        List<FunctionInfo> out = new ArrayList<>();
        Map<String, String> owner = new LinkedHashMap<>();
        for (FunctionSource s : sources) {
            for (FunctionInfo f : s.list()) {
                if (owner.containsKey(f.ref())) {
                    out.add(off(f, "the name " + f.ref() + " is taken by " + owner.get(f.ref())));
                } else {
                    owner.put(f.ref(), s.kind());
                    out.add(f);
                }
            }
        }
        return out.stream().sorted(Comparator.comparing(FunctionInfo::ref)).toList();
    }

    private static FunctionInfo off(FunctionInfo f, String why) {
        return new FunctionInfo(f.ref(), f.owner(), f.title(), f.description(), f.inputs(), f.params(), f.output(), f.result(), f.mergeable(), f.pure(),
                FunctionInfo.State.OFF, why);
    }

    /** The functions the person may call. */
    public List<FunctionInfo> listFor(ComputeRequest.Viewer v) {
        return list().stream().filter(f -> gate.may(v, f)).toList();
    }

    /** The source kind ({@code python} or {@code engine}) that serves {@code ref}, empty when none: for the host's own rules, never a caller's. */
    public Optional<String> kindOf(String ref) {
        return resolve(ref).map(r -> r.source.kind());
    }

    private record Resolved(FunctionSource source, FunctionInfo info) {
    }

    private Optional<Resolved> resolve(String ref) {
        for (FunctionSource s : sources) {
            for (FunctionInfo f : s.list()) {
                if (f.ref().equals(ref)) {
                    return Optional.of(new Resolved(s, f));
                }
            }
        }
        return Optional.empty();
    }

    /** The info of a function: the first source's, whatever its state. */
    public Optional<FunctionInfo> info(String ref) {
        return resolve(ref).map(Resolved::info);
    }

    /** A call with no person named: {@link Call#call()} is refused until {@link Call#forRequest} names one (the engine API form). */
    @Override
    public Call function(String ref) throws EngineException {
        return new Builder(ref, null, r -> Optional.empty(), "the host");
    }

    /** A call as {@code viewer} (the framework's callers, which already hold the person). */
    public Call callAs(String ref, ComputeRequest.Viewer viewer) throws EngineException {
        return new Builder(ref, viewer, r -> Optional.empty(), "the host");
    }

    /** The catalogue as one engine sees it: {@code forRequest} finds the person through {@code inFlight}, a request not in flight is {@code ENG-3008}. */
    public Functions forEngine(String engineId, Function<String, Optional<ComputeRequest.Viewer>> inFlight) {
        return new Functions() {
            @Override
            public List<FunctionInfo> list() {
                return FunctionCatalogue.this.list();
            }

            @Override
            public Call function(String ref) throws EngineException {
                return new Builder(ref, null, r -> inFlight.apply(r.id()), engineId);
            }
        };
    }

    /** The framework's own path: the same checks, gate and audit as the engine API's {@code Call}. */
    public FunctionResult call(FunctionCall c) throws EngineException {
        Resolved r = resolve(c.ref()).orElseThrow(() -> new EngineException("ENG-3006", Kind.REFUSED, c.ref() + " is not in the function catalogue"));
        if (r.info.state() == FunctionInfo.State.OFF) {
            throw new EngineException("ENG-3006", Kind.REFUSED, c.ref() + " is off: " + r.info.reason());
        }
        if (c.viewer() == null || !gate.may(c.viewer(), r.info)) {
            String who = c.viewer() == null ? "nobody" : c.viewer().user();
            if (c.viewer() != null) {
                gate.audit(c.viewer(), c.ref(), "refused ENG-3008", 0);
                stats.record(c.ref(), "refused ENG-3008", 0, Instant.now());
            }
            throw new EngineException("ENG-3008", Kind.REFUSED, who + " may not call " + c.ref());
        }
        if (!c.mapped().isEmpty() && !"python".equals(r.source.kind())) {
            throw new EngineException("ENG-3007", Kind.REFUSED, c.ref() + " takes no mapped inputs (only a pack function reads a host file in place)");
        }
        long start = System.nanoTime();
        int[] retried = new int[1];
        FunctionCall run = new FunctionCall(c.ref(), c.inputs(), c.params(), c.viewer(), c.deadline(), n -> {
            retried[0] += n;
            if (c.retried() != null) {
                c.retried().accept(n);
            }
        }, c.mapped(), c.masked(), c.rowRule());
        String again = "";
        try {
            FunctionResult out = r.source.call(run);
            again = retried[0] > 0 ? " retried" : "";
            done(c, "ok" + again, start);
            return out;
        } catch (EngineException e) {
            again = retried[0] > 0 ? " retried" : "";
            boolean refused = e.kind() == Kind.REFUSED || e.kind() == Kind.NOT_PERMITTED;
            done(c, (refused ? "refused " : "failed ") + e.code() + again, start);
            throw e;
        } catch (RuntimeException e) {
            again = retried[0] > 0 ? " retried" : "";
            done(c, "failed ENG-9000" + again, start);
            throw e;
        }
    }

    /** One audit line and the counters, the same words. */
    private void done(FunctionCall c, String outcome, long startNanos) {
        long ms = (System.nanoTime() - startNanos) / 1_000_000;
        gate.audit(c.viewer(), c.ref(), outcome, ms);
        stats.record(c.ref(), outcome, ms, Instant.now());
    }

    /** What the catalogue counts per function, for every source. */
    public FunctionStats stats() {
        return stats;
    }

    /** Switches a function a source switched off on again; true when one did. */
    public boolean clear(String ref) {
        boolean any = false;
        for (FunctionSource s : sources) {
            any |= s.clear(ref);
        }
        return any;
    }

    /** The pool the function runs in, as its source names it (Admin only). */
    public Optional<String> poolOf(String ref) {
        return resolve(ref).map(r -> r.source.pool(ref));
    }

    private final class Builder implements Call {
        private final String ref;
        private ComputeRequest.Viewer viewer;
        private final Function<Request, Optional<ComputeRequest.Viewer>> resolver;
        private final String engine;
        private final Map<String, Table> inputs = new LinkedHashMap<>();
        private final Map<String, Object> params = new LinkedHashMap<>();
        private final Map<String, MappedInput> mapped = new LinkedHashMap<>();
        private Visibility visibility;
        private Instant deadline;

        Builder(String ref, ComputeRequest.Viewer viewer, Function<Request, Optional<ComputeRequest.Viewer>> resolver, String engine) throws EngineException {
            if (resolve(ref).isEmpty()) {
                throw new EngineException("ENG-3006", Kind.REFUSED, ref + " is not in the function catalogue");
            }
            this.ref = ref;
            this.viewer = viewer;
            this.resolver = resolver;
            this.engine = engine;
        }

        @Override
        public Call input(String name, Table table) {
            inputs.put(name, table);
            return this;
        }

        @Override
        public Call mapped(String name, MappedInput input) throws EngineException {
            if (inputs.containsKey(name)) {
                throw new EngineException("ENG-3007", Kind.REFUSED, "the input " + name + " is given twice, copied and mapped");
            }
            mapped.put(name, input);
            return this;
        }

        @Override
        public Call param(String name, Object value) {
            if (!(value instanceof String || value instanceof Number || value instanceof Boolean)) {
                throw new IllegalArgumentException("the parameter " + name + " is a text, a number or a flag (JSON values only)");
            }
            params.put(name, value);
            return this;
        }

        @Override
        public Call deadline(Instant at) {
            deadline = at;
            return this;
        }

        @Override
        public Call forRequest(Request request) {
            try {
                viewer = resolver.apply(request).orElseThrow(() -> new IllegalStateException("not in flight"));
                visibility = request.visibility();
            } catch (IllegalStateException e) {
                viewer = null;
                failed = new EngineException("ENG-3008", Kind.REFUSED, "the request " + request.id() + " is not in flight on " + engine);
            }
            return this;
        }

        private EngineException failed;

        @Override
        public FunctionResult call() throws EngineException {
            if (failed != null) {
                throw failed;
            }
            if (viewer == null) {
                throw new EngineException("ENG-3008", Kind.REFUSED, "the call names no person: call forRequest(request) first");
            }
            Map<String, ArrowTable> in = new LinkedHashMap<>();
            for (Map.Entry<String, Table> e : inputs.entrySet()) {
                try {
                    in.put(e.getKey(), EngineTables.toArrow(e.getValue()));
                } catch (IllegalArgumentException x) {
                    throw new EngineException("ENG-3007", Kind.REFUSED, "the input " + e.getKey() + ": " + x.getMessage());
                }
            }
            boolean masked = visibility != null && !visibility.masked().isEmpty();
            boolean rowRule = visibility != null && !visibility.rows().isEmpty();
            return FunctionCatalogue.this.call(new FunctionCall(ref, in, params, viewer, deadline, null, mapped, masked, rowRule));
        }
    }

    /** For tests and the admin list: the sources in order. */
    List<FunctionSource> sources() {
        return new ArrayList<>(sources);
    }
}
