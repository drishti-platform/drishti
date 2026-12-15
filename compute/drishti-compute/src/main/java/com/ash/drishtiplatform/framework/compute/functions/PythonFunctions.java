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
import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.api.engine.TableSchema;
import com.ash.drishtiplatform.api.engine.ColumnSchema;
import com.ash.drishtiplatform.framework.common.support.PackFunctions;
import com.ash.drishtiplatform.framework.compute.ComputeException;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.ComputeResult;
import com.ash.drishtiplatform.framework.compute.ComputeService;
import com.ash.drishtiplatform.framework.compute.PoolSettings;
import com.ash.drishtiplatform.framework.compute.RequestClass;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import com.ash.drishtiplatform.framework.compute.worker.ReadOnly;
import com.ash.drishtiplatform.math.arrow.MappedArrowFile;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The Python source of the function catalogue: the functions packs declare ({@link PackFunctions}) run in pools derived from the compute pools
 * ({@code fn-<pack>-<pool>}, the same {@link ComputeService} and workers, no second machine), each worker loading the pack's manifest
 * ({@code --functions}). Compute off: every function is listed off, in words. Nothing per person is held here.
 */
public final class PythonFunctions implements FunctionSource {

    private static final Logger LOG = LoggerFactory.getLogger(PythonFunctions.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    /** The engine every function pool serves. */
    /** The call parameter that carries the function's declared {@code memory} (bytes) to the worker, which takes it as the limit of that call (the engine API's {@code memory-bytes}). */
    static final String MEMORY_PARAM = "memory-bytes";

    public static final String ENGINE = "drishti_engine_python.function:FunctionEngine";

    private record Entry(String pack, PackFunctions.Function fn, String ref, String poolName, String off) {
    }

    private final ComputeService compute;
    private final Path work;
    private volatile FunctionCatalogue catalogue;
    private final Map<String, Entry> entries = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> poolsOfPack = new ConcurrentHashMap<>();
    private final Map<String, Registration> registrations = new ConcurrentHashMap<>();
    private final RunRules rules = new RunRules();
    /** Serialises register, recheck and unregister; a reentrant lock, not {@code synchronized}: the registration blocks on files and the package check (Java 21 pins a virtual thread inside {@code synchronized}). */
    private final ReentrantLock registry = new ReentrantLock();

    /** What a pack was registered with, kept so the package check can be run again ({@link #recheck}). */
    private record Registration(Path packDir, Path pythonDir, PackFunctions fns) {
    }

    public PythonFunctions(ComputeService compute, Path work) {
        this.compute = compute;
        this.work = work;
    }

    /** The catalogue a function's {@code ctx.call} goes through (set once, after both exist). */
    public void catalogue(FunctionCatalogue c) {
        this.catalogue = c;
    }

    @Override
    public String kind() {
        return "python";
    }

    /** Registers (or replaces) the functions of a pack: the manifest file, the package check, the derived pools. */
    public void register(String pack, Path packDir, Path pythonDir, PackFunctions fns) {
        registry.lock();
        try {
            registerLocked(pack, packDir, pythonDir, fns);
        } finally {
            registry.unlock();
        }
    }

    private void registerLocked(String pack, Path packDir, Path pythonDir, PackFunctions fns) {
        unregister(pack);
        if (fns.functions().isEmpty()) {
            return;
        }
        registrations.put(pack, new Registration(packDir, pythonDir, fns));
        boolean on = compute.enabled();
        Map<String, String> packageWords = new LinkedHashMap<>();
        Path manifest = null;
        if (on && !fns.usable().isEmpty()) {
            try {
                Path dir = Files.createDirectories(work.resolve("functions"));
                manifest = dir.resolve(pack + ".json");
                Files.writeString(manifest, fns.toJson(pack, pythonDir), StandardCharsets.UTF_8);
                compute.packagesCheck(manifest, List.of(pythonDir.toString())).ifPresent(line -> {
                    try {
                        Map<String, Object> m = JSON.readValue(line, new TypeReference<Map<String, Object>>() {});
                        if (m.get("functions") instanceof Map<?, ?> f) {
                            f.forEach((k, v) -> {
                                if (v != null) {
                                    packageWords.put(String.valueOf(k), String.valueOf(v));
                                }
                            });
                        }
                    } catch (IOException e) {
                        LOG.warn("functions: the package check of pack {} answered something that is not a document", pack);
                    }
                });
            } catch (IOException e) {
                LOG.warn("functions: pack {}: the manifest could not be written: {}", pack, e.getMessage());
                manifest = null;
            }
        }
        Set<String> pools = new LinkedHashSet<>();
        for (PackFunctions.Function f : fns.functions()) {
            String ref = f.ref(pack);
            String off = null;
            String poolName = derivedName(pack, f.pool());
            if (f.problem() != null) {
                off = f.problem();
            } else if (!on) {
                off = "compute is off (compute.enabled)";
            } else if (manifest == null) {
                off = "the pack's functions could not be prepared (see the server's log)";
            } else if (packageWords.containsKey(ref)) {
                off = packageWords.get(ref);
            } else {
                var base = compute.poolSettings(f.pool());
                if (base.isEmpty() || "network".equals(f.pool())) {
                    off = "there is no compute pool '" + f.pool() + "' (pools: " + compute.allPools().stream().map(PoolSettings::name).toList() + ")";
                } else if (pools.add(poolName)) {
                    try {
                        compute.addModulePool(base.get().withFunctions(poolName, List.of(ENGINE), List.of(pythonDir.toString()), manifest));
                    } catch (RuntimeException e) {
                        pools.remove(poolName);
                        off = "its pool could not be made: " + e.getMessage();
                    }
                }
            }
            entries.put(ref, new Entry(pack, f, ref, poolName, off));
        }
        poolsOfPack.put(pack, pools);
    }

    /** Runs the package check again for a pack and registers its functions anew; false when the pack has none registered. */
    public boolean recheck(String pack) {
        registry.lock();
        try {
            Registration r = registrations.get(pack);
            if (r == null) {
                return false;
            }
            register(pack, r.packDir(), r.pythonDir(), r.fns());
            return true;
        } finally {
            registry.unlock();
        }
    }

    @Override
    public boolean clear(String ref) {
        return rules.clear(ref);
    }

    @Override
    public String pool(String ref) {
        Entry e = entries.get(ref);
        return e == null ? null : e.poolName();
    }

    /** Withdraws a pack's functions and their pools. */
    public void unregister(String pack) {
        registry.lock();
        try {
            registrations.remove(pack);
            entries.values().removeIf(e -> e.pack().equals(pack));
            Set<String> pools = poolsOfPack.remove(pack);
            if (pools != null) {
                pools.forEach(compute::removeModulePool);
            }
        } finally {
            registry.unlock();
        }
    }

    static String derivedName(String pack, String pool) {
        String name = ("fn-" + pack + "-" + pool).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9_-]", "-");
        return name.length() <= 63 ? name : name.substring(0, 56) + "-" + Integer.toHexString(name.hashCode() & 0xfffff);
    }

    @Override
    public List<FunctionInfo> list() {
        List<FunctionInfo> out = new ArrayList<>();
        for (Entry e : entries.values()) {
            PackFunctions.Function f = e.fn();
            Map<String, TableSchema> inputs = new LinkedHashMap<>();
            f.inputs().forEach((n, in) -> inputs.put(n, schema(n, in.columns())));
            Map<String, String> params = new LinkedHashMap<>();
            f.params().forEach((n, p) -> params.put(n, p.type()));
            String off = e.off() != null ? e.off() : rules.off(e.ref()).orElse(null);        // a manifest or package reason comes first
            out.add(new FunctionInfo(e.ref(), e.pack(), f.title(), f.title(), inputs, params, schema("result", f.output()), "table", f.mergeable(), f.pure(),
                    off == null ? FunctionInfo.State.AVAILABLE : FunctionInfo.State.OFF, off));
        }
        out.sort(java.util.Comparator.comparing(FunctionInfo::ref));
        return out;
    }

    /** Whether the function is declared {@code people: true} (a person may call it); false for an unknown reference. */
    public boolean people(String ref) {
        Entry e = entries.get(ref);
        return e != null && e.fn().people();
    }

    private static TableSchema schema(String name, Map<String, String> columns) {
        List<ColumnSchema> cs = new ArrayList<>();
        columns.forEach((c, t) -> cs.add(ColumnSchema.of(c, switch (t) {
            case "int64" -> "integer";
            case "bool" -> "boolean";
            case "utf8", "dict_utf8" -> "string";
            case "date32" -> "date";
            case "timestamp_us_utc" -> "timestamp";
            default -> t.startsWith("decimal128") ? "decimal" : t.startsWith("list_float64") ? "list" : "number";
        }, true)));
        return new TableSchema(name, cs, List.of(), List.of());
    }

    @Override
    public FunctionResult call(FunctionCall c) throws EngineException {
        Entry e = entries.get(c.ref());
        if (e == null) {
            throw new EngineException("ENG-3006", Kind.REFUSED, c.ref() + " is not in the function catalogue");
        }
        PackFunctions.Function f = e.fn();
        if (e.off() == null && rules.off(e.ref()).isPresent()) {
            throw new EngineException("ENG-3006", Kind.REFUSED, e.ref() + " is off: " + rules.off(e.ref()).get());
        }
        Map<String, Object> args = typed(f, c.params());
        for (String name : f.inputs().keySet()) {
            if (!c.inputs().containsKey(name) && !c.mapped().containsKey(name)) {
                throw new EngineException("ENG-3007", Kind.REFUSED, c.ref() + " needs the input " + name + " (inputs: " + String.join(", ", f.inputs().keySet()) + ")");
            }
        }
        for (String name : c.inputs().keySet()) {
            PackFunctions.Input in = f.inputs().get(name);
            if (in == null) {
                throw new EngineException("ENG-3007", Kind.REFUSED, c.ref() + " has no input " + name + " (inputs: " + String.join(", ", f.inputs().keySet()) + ")");
            }
            check(c.ref(), name, in, c.inputs().get(name));
        }
        for (Map.Entry<String, MappedInput> m : c.mapped().entrySet()) {
            PackFunctions.Input in = f.inputs().get(m.getKey());
            if (in == null) {
                throw new EngineException("ENG-3007", Kind.REFUSED, c.ref() + " has no input " + m.getKey() + " (inputs: " + String.join(", ", f.inputs().keySet()) + ")");
            }
            if (c.inputs().containsKey(m.getKey())) {
                throw new EngineException("ENG-3007", Kind.REFUSED, "the input " + m.getKey() + " is given twice, copied and mapped");
            }
            checkMapped(c.ref(), m.getKey(), in, m.getValue(), c.masked());
        }
        Duration budget = f.timeout();
        if (c.deadline() != null) {
            Duration left = Duration.between(Instant.now(), c.deadline());
            if (left.compareTo(budget) < 0) {
                budget = left.isNegative() ? Duration.ofMillis(1) : left;
            }
        }
        ComputeRequest.Builder b = ComputeRequest.on(e.poolName(), "function", c.viewer().user())
                .viewer(c.viewer()).engine(ENGINE).param("function", c.ref()).param("args", args).cls(RequestClass.INTERACTIVE).timeout(budget);
        if (f.memoryBytes() > 0) {
            b.param(MEMORY_PARAM, f.memoryBytes());      // the function's own memory: the worker kills the call above it, never above the pool's limit
        }
        c.inputs().forEach(b::input);
        c.mapped().forEach((n, m) -> {
            b.mapped(n, m);
            if (c.rowRule()) {
                b.rowSubset(n);
            }
        });
        FunctionCatalogue cat = catalogue;
        if (cat != null) {
            b.hostCalls(scratch -> new HostCalls(cat, c.viewer(), scratch));
        }
        for (int attempt = 0;; attempt++) {
            String id = ComputeRequest.newId();
            Path kept = compute.resultsRoot().resolve(id);
            b.id(id).keepResults(kept);
            try {
                ComputeResult r = compute.run(b.build());
                rules.answered(e.ref());
                return mapped(c.ref(), kept, r);
            } catch (ComputeException x) {
                rules.failed(e.ref(), x.code(), String.valueOf(x.getMessage()), Instant.now());
                if (attempt == 0 && rules.retry(f.pure(), x.code(), false) && rules.off(e.ref()).isEmpty()) {
                    LOG.warn("functions: {} ended {} ({}); it is pure, so it runs once more", e.ref(), x.code().label(), x.getMessage());
                    if (c.retried() != null) {
                        c.retried().accept(1);
                    }
                    continue;
                }
                throw map(x);
            }
        }
    }

    /** The answer as the worker wrote it (one Arrow IPC file the host keeps and maps); the folder goes with {@code close()}. */
    private static FunctionResult mapped(String ref, Path kept, ComputeResult r) throws EngineException {
        Path file = r.kept().get("result.arrow");
        if (file == null) {
            deleteQuietly(kept);
            throw new EngineException("ENG-9000", Kind.FAILED, ref + " answered no table");
        }
        try {
            return new MappedFunctionResult(kept, file, MappedArrowFile.open(file));
        } catch (RuntimeException x) {
            deleteQuietly(kept);
            throw new EngineException("ENG-9000", Kind.FAILED, ref + ": its result file cannot be read in place (" + x.getMessage() + ")");
        }
    }

    private static void deleteQuietly(Path dir) {
        try {
            ReadOnly.delete(dir);
        } catch (IOException e) {
            LOG.warn("functions: the result folder {} could not be removed now ({})", dir, e.getMessage());
        }
    }

    /**
     * A mapped input against its declaration: the pack must declare it {@code mapped: true}, the caller's view must not mask anything (a masked
     * view is handed over as a copy), and the file's columns must be the declared ones (read from the file's footer, nothing else is read).
     */
    private static void checkMapped(String ref, String name, PackFunctions.Input in, MappedInput m, boolean masked) throws EngineException {
        if (!in.mapped()) {
            throw new EngineException("ENG-3007", Kind.REFUSED, ref + ": the input " + name + " is not declared mapped: true, so it is handed over as a copy");
        }
        if (masked) {
            throw new EngineException("ENG-3007", Kind.REFUSED, "a masked view is handed over as a copy (the input " + name + " of " + ref + ")");
        }
        if (m.kind() == MappedInput.Kind.MATRIX_FLOAT64) {
            String want = "list_float64[" + m.width() + "]";
            if (in.columns().size() != 1 || !want.equals(in.columns().get("VALUES"))) {
                throw new EngineException("PYT-4003", Kind.REFUSED, "the matrix input " + name + " is one column VALUES of " + want + "; the function declares " + in.columns());
            }
            return;
        }
        List<MappedArrowFile.Field> have;
        try (MappedArrowFile f = MappedArrowFile.open(m.file())) {
            have = f.fields();
        } catch (RuntimeException x) {
            throw new EngineException("PYT-4003", Kind.REFUSED, "the mapped input " + name + " cannot be read in place: " + x.getMessage());
        }
        for (Map.Entry<String, String> col : in.columns().entrySet()) {
            MappedArrowFile.Field got = have.stream().filter(x -> x.name().equals(col.getKey())).findFirst().orElse(null);
            if (got == null) {
                throw new EngineException("PYT-4003", Kind.REFUSED, "the input " + name + " has no column " + col.getKey() + " (it has "
                        + have.stream().map(MappedArrowFile.Field::name).collect(java.util.stream.Collectors.joining(", ")) + ")");
            }
            if (!got.type().equals(col.getValue().replaceAll("\\s+", ""))) {
                throw new EngineException("PYT-4003", Kind.REFUSED, "the column " + col.getKey() + " of the input " + name + " is " + got.type() + ", the function declares " + col.getValue());
            }
        }
    }

    private static void check(String ref, String name, PackFunctions.Input in, ArrowTable t) throws EngineException {
        if (t.rows() > in.maxRows()) {
            throw new EngineException("ENG-7008", Kind.LIMIT, ref + ": the input " + name + " has " + t.rows() + " rows; the function takes at most " + in.maxRows());
        }
        for (Map.Entry<String, String> col : in.columns().entrySet()) {
            ArrowTable.Column have = t.columns().stream().filter(x -> x.name().equals(col.getKey())).findFirst().orElse(null);
            if (have == null) {
                throw new EngineException("PYT-4003", Kind.REFUSED, "the input " + name + " has no column " + col.getKey() + " (it has " + String.join(", ", t.names()) + ")");
            }
            String word = switch (have.type()) {
                case FLOAT64 -> "float64";
                case INT64 -> "int64";
                case BOOL -> "bool";
                case UTF8 -> "utf8";
                case FLOAT64_VECTOR -> "list_float64[" + have.width() + "]";
                case DATE32 -> "date32";
                case TIMESTAMP_US -> "timestamp_us_utc";
                case DECIMAL128 -> "decimal128(" + have.width() + "," + have.scale() + ")";
            };
            String declared = col.getValue().replaceAll("\\s+", "");
            if (!word.equals(declared) && !("utf8".equals(word) && "dict_utf8".equals(declared))) {   // a copied dictionary column arrives decoded
                throw new EngineException("PYT-4003", Kind.REFUSED, "the column " + col.getKey() + " of the input " + name + " is " + word + ", the function declares " + col.getValue());
            }
        }
    }

    private static Map<String, Object> typed(PackFunctions.Function f, Map<String, Object> given) throws EngineException {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String k : given.keySet()) {
            if (!f.params().containsKey(k)) {
                throw new EngineException("ENG-3007", Kind.REFUSED, "the function has no parameter " + k + " (parameters: " + String.join(", ", f.params().keySet()) + ")");
            }
        }
        for (Map.Entry<String, PackFunctions.Param> e : f.params().entrySet()) {
            Object v = given.containsKey(e.getKey()) ? given.get(e.getKey()) : e.getValue().dflt();
            PackFunctions.Param p = e.getValue();
            if (v == null) {
                throw new EngineException("ENG-3007", Kind.REFUSED, "the parameter " + e.getKey() + " has no value and no default");
            }
            Object typed = switch (p.type()) {
                case "float64" -> v instanceof Number n ? (Object) n.doubleValue() : null;
                case "int64" -> v instanceof Integer || v instanceof Long ? (Object) ((Number) v).longValue() : null;
                case "bool" -> v instanceof Boolean ? v : null;
                default -> v instanceof String ? v : null;
            };
            if (typed == null) {
                throw new EngineException("ENG-3007", Kind.REFUSED, "the parameter " + e.getKey() + " is a " + p.type() + ", not '" + v + "'");
            }
            if (typed instanceof Number n && (p.min() != null && n.doubleValue() < p.min() || p.max() != null && n.doubleValue() > p.max())) {
                throw new EngineException("ENG-3007", Kind.REFUSED, "the parameter " + e.getKey() + " is " + typed + ", outside " + (p.min() == null ? "" : p.min()) + " to " + (p.max() == null ? "" : p.max()));
            }
            out.put(e.getKey(), typed);
        }
        return out;
    }

    private static EngineException map(ComputeException x) {
        String words = x.getMessage();
        if (words != null && words.startsWith("PYT-4003:")) {
            return new EngineException("PYT-4003", Kind.REFUSED, words.substring("PYT-4003:".length()).strip());
        }
        return switch (x.code()) {
            case ENGINE, REFUSED, INVALID -> new EngineException("PYT-4002", Kind.REFUSED, words);
            case LIMIT -> new EngineException("PYT-2072", Kind.LIMIT, words);
            case BUSY -> new EngineException("ENG-7001", Kind.UNAVAILABLE, words);
            case TIMEOUT -> new EngineException("ENG-5011", Kind.TIMED_OUT, words);
            case CANCELLED -> new EngineException("ENG-5010", Kind.CANCELLED, words);
            case OFF, UNAVAILABLE, CRASHED -> new EngineException("ENG-7001", Kind.UNAVAILABLE, words);
            default -> new EngineException("ENG-9000", Kind.FAILED, words);
        };
    }
}
