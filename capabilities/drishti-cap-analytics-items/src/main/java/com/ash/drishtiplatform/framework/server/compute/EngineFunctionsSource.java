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
package com.ash.drishtiplatform.framework.server.compute;

import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.EngineException.Kind;
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.api.engine.host.DeclaredFunction;
import com.ash.drishtiplatform.api.engine.host.DeclaredFunctions;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCall;
import com.ash.drishtiplatform.framework.compute.functions.FunctionSource;
import com.ash.drishtiplatform.framework.enginehost.DeclaredCalls;
import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The engine source of the function catalogue: every hosted engine's declared functions (specification 19.7), listed under
 * {@code <engine-id>/<name>@<version>} with their state (off when the engine is not running). A function whose parameters are all scalars
 * ({@code int}, {@code long}, {@code double}, {@code boolean}, {@code String}) is called through the engine's shared session of the default
 * snapshot, its arguments the parameters {@code p1..pn}; a function with a view parameter ({@code RowSet}, {@code DoubleVectors},
 * {@code FloatVectors}, {@code Columns}) is listed and its call is refused {@code ENG-3007} until the host binds the session's views (M5).
 */
public final class EngineFunctionsSource implements FunctionSource {

    private static final Logger LOG = LoggerFactory.getLogger(EngineFunctionsSource.class);
    private static final List<String> VIEWS = List.of("RowSet", "DoubleVectors", "FloatVectors", "Columns");

    /** What the source needs of the hosted engines: kept apart from the host so a test can offer an engine of its own. */
    public interface Engines {
        List<Hosted> engines();
    }

    /** One hosted engine: its id, whether it runs, its bound declared functions and how a call reaches its shared session. */
    public interface Hosted {
        String id();

        boolean running();

        DeclaredFunctions declared();

        Object call(String name, String version, List<Object> args, java.time.Instant deadline) throws EngineException;
    }

    private final Engines hosts;

    public EngineFunctionsSource(Engines hosts) {
        this.hosts = hosts;
    }

    /** The source over the engine host: every engine whose JAR is installed, called through {@link DeclaredCalls}. */
    public static EngineFunctionsSource of(EngineHost host) {
        Map<String, Bound> bound = new ConcurrentHashMap<>();
        return new EngineFunctionsSource(() -> host.engines().stream().filter(h -> h.entry() != null && h.entry().jar() != null).map(h -> {
            Object jar = h.entry().jar();
            Bound b = bound.get(h.id());
            if (b == null || b.jar() != jar) {
                b = new Bound(jar, DeclaredFunctions.bind(h.entry().jar(), h.entry().engine()));
                bound.put(h.id(), b);
            }
            DeclaredFunctions d = b.declared();
            return (Hosted) new Hosted() {
                @Override
                public String id() {
                    return h.id();
                }

                @Override
                public boolean running() {
                    return "running".equalsIgnoreCase(h.state());
                }

                @Override
                public DeclaredFunctions declared() {
                    return d;
                }

                @Override
                public Object call(String name, String version, List<Object> args, java.time.Instant deadline) throws EngineException {
                    return DeclaredCalls.call(h, d, name, version, Map.of(), args, deadline);
                }
            };
        }).toList());
    }

    private record Bound(Object jar, DeclaredFunctions declared) {
    }

    @Override
    public String kind() {
        return "engine";
    }

    record Sig(List<String> params, String result) {
    }

    /** The parameter and result words of a JVM method descriptor such as {@code (Lcom/x/RowSet;D)D}. */
    static Sig signature(String descriptor) {
        List<String> ps = new ArrayList<>();
        int close = descriptor.indexOf(')');
        String in = descriptor.substring(1, close);
        for (int i = 0; i < in.length();) {
            int start = i;
            while (in.charAt(i) == '[') {
                i++;
            }
            if (in.charAt(i) == 'L') {
                i = in.indexOf(';', i) + 1;
            } else {
                i++;
            }
            ps.add(word(in.substring(start, i)));
        }
        return new Sig(ps, word(descriptor.substring(close + 1)));
    }

    private static String word(String d) {
        return switch (d) {
            case "I" -> "int";
            case "J" -> "long";
            case "D" -> "double";
            case "Z" -> "boolean";
            case "[D" -> "double[]";
            default -> d.startsWith("L") ? d.substring(d.lastIndexOf('/') + 1, d.length() - 1).replace('$', '.') : d;
        };
    }

    private static String paramType(String word) {
        return switch (word) {
            case "int", "long" -> "int64";
            case "double" -> "float64";
            case "boolean" -> "bool";
            default -> "utf8";
        };
    }

    @Override
    public List<FunctionInfo> list() {
        List<FunctionInfo> out = new ArrayList<>();
        for (Hosted h : hosts.engines()) {
            for (DeclaredFunction f : h.declared().list()) {
                Sig sig = signature(f.descriptor());
                Map<String, String> params = new LinkedHashMap<>();
                for (int i = 0; i < sig.params().size(); i++) {
                    params.put("p" + (i + 1), VIEWS.contains(sig.params().get(i)) ? sig.params().get(i) : paramType(sig.params().get(i)));
                }
                boolean running = h.running();
                String reason = f.state() == DeclaredFunction.State.OFF ? f.reason() : running ? null : "engine " + h.id() + " is not running";
                try {
                    out.add(new FunctionInfo(h.id() + "/" + f.name() + "@" + f.version(), h.id(), f.name(), f.description(), Map.of(), params, null,
                            "Table".equals(sig.result()) ? "table" : sig.result(), f.mergeable(), true,
                            reason == null ? FunctionInfo.State.AVAILABLE : FunctionInfo.State.OFF, reason));
                } catch (IllegalArgumentException e) {
                    LOG.warn("functions: engine {}: the declared function {} {} cannot be named in the catalogue ({})", h.id(), f.name(), f.version(), e.getMessage());
                }
            }
        }
        return out;
    }

    @Override
    public FunctionResult call(FunctionCall c) throws EngineException {
        int slash = c.ref().indexOf('/');
        int at = c.ref().lastIndexOf('@');
        String engine = c.ref().substring(0, slash);
        String name = c.ref().substring(slash + 1, at);
        String version = c.ref().substring(at + 1);
        Hosted h = hosts.engines().stream().filter(x -> x.id().equals(engine)).findFirst()
                .orElseThrow(() -> new EngineException("ENG-3006", Kind.REFUSED, c.ref() + " is not in the function catalogue"));
        DeclaredFunction f = h.declared().list().stream().filter(x -> x.name().equals(name) && x.version().equals(version)).findFirst()
                .orElseThrow(() -> new EngineException("ENG-3006", Kind.REFUSED, c.ref() + " is not in the function catalogue"));
        Sig sig = signature(f.descriptor());
        for (String p : sig.params()) {
            if (VIEWS.contains(p)) {
                throw new EngineException("ENG-3007", Kind.REFUSED, c.ref() + " takes a " + p + ": the host binds view parameters from the engine's session; that binding "
                        + "is specified with the first real function (M5)");
            }
        }
        List<Object> args = new ArrayList<>();
        for (int i = 0; i < sig.params().size(); i++) {
            Object v = c.params().get("p" + (i + 1));
            if (v == null) {
                throw new EngineException("ENG-3007", Kind.REFUSED, c.ref() + " needs the parameter p" + (i + 1) + " (" + sig.params().get(i) + ")");
            }
            args.add(scalar(c.ref(), i + 1, sig.params().get(i), v));
        }
        Object r = h.call(name, version, args, c.deadline());
        if (r instanceof com.ash.drishtiplatform.api.engine.Table t) {
            return FunctionResult.ofTables(Map.of("result", t));
        }
        if (r == null) {
            throw new EngineException("ENG-9000", Kind.FAILED, c.ref() + " answered nothing");
        }
        return FunctionResult.ofValue(r);
    }

    private static Object scalar(String ref, int n, String type, Object v) throws EngineException {
        String bad = ref + " parameter p" + n + " is a " + type + ", not '" + v + "'";
        switch (type) {
            case "int":
                if (v instanceof Number x && x.doubleValue() == Math.rint(x.doubleValue()) && Math.abs(x.doubleValue()) <= Integer.MAX_VALUE) {
                    return x.intValue();
                }
                break;
            case "long":
                if (v instanceof Number x && x.doubleValue() == Math.rint(x.doubleValue())) {
                    return x.longValue();
                }
                break;
            case "double":
                if (v instanceof Number x) {
                    return x.doubleValue();
                }
                break;
            case "boolean":
                if (v instanceof Boolean) {
                    return v;
                }
                break;
            case "String":
                if (v instanceof String) {
                    return v;
                }
                break;
            default:
                break;
        }
        throw new EngineException("ENG-3007", Kind.REFUSED, bad);
    }
}
