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

import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.framework.compute.arrow.ArrowTable;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * One unit of work for one worker (docs/architecture/DATA_ARCHITECTURE.md › Reactive connectors, section 6.1): its correlation id (the answer goes to it and
 * nothing else), the pool and engine, the kind and parameters (never code), the inputs as Arrow tables already read and masked as the
 * viewer, the viewer (for audit, quotas and fairness; never credentials), its class and budget, and the seed any randomness must use.
 *
 * @param id the correlation id, {@code req-...}; also the name of the request's scratch folder
 * @param pool the pool that runs it
 * @param engine the engine entry point ({@code module:Class}); null for the pool's first
 * @param kind what to compute, as the engine names it
 * @param params the parameters (JSON values)
 * @param inputs named tables, written to the scratch folder as Arrow files
 * @param viewer who asked
 * @param cls interactive, event or batch
 * @param timeout the wall-time budget; null for the pool's default
 * @param seed the seed of any random numbers (determinism)
 * @param chunk which chunk of a fanned-out request this is ({@code null} for a whole request)
 * @param files named files handed over as they are ({@code in/<name>}): an Arrow stream of types the SDK's codec does not read, a Parquet
 *        file; the worker reads them with its own libraries
 * @param hostCalls what the worker may ask of the host during the call (a pack function's {@code ctx.call}); null: nothing
 * @param mapped host-owned files the worker maps read-only instead of receiving a copy (engine API 0.1.7); only a pack function's engine takes
 *        them ({@link Pool} refuses them for any other engine, in words); the files stay the host's and are never moved or written
 * @param rowSubsets the mapped inputs whose row range or index is the viewer's row-rule subset: the worker's {@code Ctx.mapped} refuses them (the
 *        rest of the table is not handed to this caller)
 * @param keepResults when set, the worker's {@code out/} folder is moved here (not read into tables) so that the host can map the result in
 *        place; the caller deletes the folder when it has done with the answer ({@code ComputeResult.kept})
 */
public record ComputeRequest(String id, String pool, String engine, String kind, Map<String, Object> params, Map<String, ArrowTable> inputs,
        Viewer viewer, RequestClass cls, Duration timeout, long seed, Chunk chunk, Map<String, byte[]> files,
        java.util.function.Function<Path, com.ash.drishtiplatform.api.engine.Worker.HostCalls> hostCalls,
        Map<String, MappedInput> mapped, Path keepResults, java.util.Set<String> rowSubsets) {

    /** Who asked: the user, their roles and their view signature (which masks applied); never a credential. */
    public record Viewer(String user, List<String> roles, String viewSignature) {
        public Viewer {
            Objects.requireNonNull(user, "user");
            roles = roles == null ? List.of() : List.copyOf(roles);
            viewSignature = viewSignature == null ? "" : viewSignature;
        }

        public static Viewer of(String user) {
            return new Viewer(user, List.of(), "");
        }
    }

    /** The place of a chunk in its fan-out: the parent request id, its index and how many chunks there are. */
    public record Chunk(String parent, int index, int of) {}

    private static final SecureRandom RANDOM = new SecureRandom();

    public ComputeRequest {
        id = id == null || id.isBlank() ? newId() : id;
        if (!id.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")) {
            throw new IllegalArgumentException("a request id is letters, digits, dots, hyphens and underscores, not '" + id + "'");
        }
        Objects.requireNonNull(pool, "pool");
        kind = kind == null ? "" : kind;
        params = params == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(params));
        inputs = inputs == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(inputs));
        for (String n : inputs.keySet()) {
            if (!n.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}")) {
                throw new IllegalArgumentException("an input name is letters, digits, dots, hyphens and underscores, not '" + n + "'");
            }
        }
        rowSubsets = rowSubsets == null ? java.util.Set.of() : java.util.Set.copyOf(rowSubsets);
        mapped = mapped == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(mapped));
        for (String n : mapped.keySet()) {
            if (!n.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}") || inputs.containsKey(n)) {
                throw new IllegalArgumentException("a mapped input name is letters, digits, dots, hyphens and underscores, and not a copied input's, not '" + n + "'");
            }
        }
        files = files == null ? Map.of() : java.util.Collections.unmodifiableMap(new LinkedHashMap<>(files));
        for (String n : files.keySet()) {
            if (!n.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}") || inputs.containsKey(n)) {
                throw new IllegalArgumentException("a file name is letters, digits, dots, hyphens and underscores, and not an input's, not '" + n + "'");
            }
        }
        Objects.requireNonNull(viewer, "viewer");
        cls = cls == null ? RequestClass.INTERACTIVE : cls;
    }

    /** As before M7: a request with no host calls. */
    public ComputeRequest(String id, String pool, String engine, String kind, Map<String, Object> params, Map<String, ArrowTable> inputs, Viewer viewer,
            RequestClass cls, Duration timeout, long seed, Chunk chunk, Map<String, byte[]> files) {
        this(id, pool, engine, kind, params, inputs, viewer, cls, timeout, seed, chunk, files, null, null, null, null);
    }

    /** As before M8: a request with no mapped inputs and no kept results. */
    public ComputeRequest(String id, String pool, String engine, String kind, Map<String, Object> params, Map<String, ArrowTable> inputs, Viewer viewer,
            RequestClass cls, Duration timeout, long seed, Chunk chunk, Map<String, byte[]> files,
            java.util.function.Function<Path, com.ash.drishtiplatform.api.engine.Worker.HostCalls> hostCalls) {
        this(id, pool, engine, kind, params, inputs, viewer, cls, timeout, seed, chunk, files, hostCalls, null, null, null);
    }

    /** A new correlation id: time-ordered, unique, safe as a folder name. */
    public static String newId() {
        byte[] r = new byte[6];
        RANDOM.nextBytes(r);
        return "req-" + Long.toString(System.currentTimeMillis(), 36) + "-" + HexFormat.of().formatHex(r);
    }

    /** A request of {@code user} for {@code kind} on {@code pool}; the rest by the builder's methods. */
    public static Builder on(String pool, String kind, String user) {
        return new Builder(pool, kind, Viewer.of(user));
    }

    /** The same request with other inputs, as chunk {@code index} of {@code of}, under a new id. */
    public ComputeRequest chunk(Map<String, ArrowTable> in, int index, int of) {
        return new ComputeRequest(id + "-c" + index, pool, engine, kind, params, in, viewer, cls, timeout, seed, new Chunk(id, index, of), files, hostCalls, Map.of(), null, null);
    }

    /** The same request under another id (a retry or a forward). */
    public ComputeRequest withId(String newId) {
        return new ComputeRequest(newId, pool, engine, kind, params, inputs, viewer, cls, timeout, seed, chunk, files, hostCalls, mapped, keepResults, rowSubsets);
    }

    /** Builds a request. */
    public static final class Builder {
        private final String pool;
        private final String kind;
        private Viewer viewer;
        private String id;
        private String engine;
        private final Map<String, Object> params = new LinkedHashMap<>();
        private final Map<String, ArrowTable> inputs = new LinkedHashMap<>();
        private final Map<String, byte[]> files = new LinkedHashMap<>();
        private RequestClass cls = RequestClass.INTERACTIVE;
        private Duration timeout;
        private long seed;
        private java.util.function.Function<Path, com.ash.drishtiplatform.api.engine.Worker.HostCalls> hostCalls;
        private final Map<String, MappedInput> mapped = new LinkedHashMap<>();
        private Path keepResults;
        private final java.util.Set<String> rowSubsets = new java.util.LinkedHashSet<>();

        private Builder(String pool, String kind, Viewer viewer) {
            this.pool = pool;
            this.kind = kind;
            this.viewer = viewer;
        }

        public Builder id(String v) {
            id = v;
            return this;
        }

        public Builder engine(String v) {
            engine = v;
            return this;
        }

        public Builder viewer(Viewer v) {
            viewer = v;
            return this;
        }

        public Builder param(String k, Object v) {
            params.put(k, v);
            return this;
        }

        public Builder params(Map<String, Object> m) {
            params.putAll(m);
            return this;
        }

        public Builder input(String name, ArrowTable t) {
            inputs.put(name, t);
            return this;
        }

        /** A file handed over as it is ({@code in/<name>}). */
        public Builder file(String name, byte[] bytes) {
            files.put(name, bytes);
            return this;
        }

        public Builder cls(RequestClass c) {
            cls = c;
            return this;
        }

        public Builder timeout(Duration d) {
            timeout = d;
            return this;
        }

        public Builder seed(long s) {
            seed = s;
            return this;
        }

        /** What the worker may ask of the host during the call, given the call's scratch folder (a pack function's {@code ctx.call}). */
        public Builder hostCalls(java.util.function.Function<Path, com.ash.drishtiplatform.api.engine.Worker.HostCalls> h) {
            hostCalls = h;
            return this;
        }

        /** A host-owned file the worker maps read-only as input {@code name} (a pack function's engine only). */
        public Builder mapped(String name, MappedInput input) {
            mapped.put(name, input);
            return this;
        }

        /** Marks mapped input {@code name} as the viewer's row subset (its range or index is the viewer's row rule). */
        public Builder rowSubset(String name) {
            rowSubsets.add(name);
            return this;
        }

        /** Keeps the worker's {@code out/} folder at {@code dir} (the host maps the result in place and deletes the folder when it is done). */
        public Builder keepResults(Path dir) {
            keepResults = dir;
            return this;
        }

        public ComputeRequest build() {
            return new ComputeRequest(id, pool, engine, kind, params, inputs, viewer, cls, timeout, seed, null, files, hostCalls, mapped, keepResults, rowSubsets);
        }
    }
}
