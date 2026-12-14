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
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.framework.common.support.PackFunctions;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCall;
import com.ash.drishtiplatform.framework.compute.functions.FunctionSource;
import com.ash.drishtiplatform.framework.compute.functions.PythonFunctions;
import com.ash.drishtiplatform.framework.packs.Pack;
import com.ash.drishtiplatform.framework.packs.PackRegistry;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the Python functions of the enabled packs registered: the packs' functions are read again whenever the registry's set of packs moves
 * ({@link PackRegistry#version()}, the same signal {@code PackAccess} follows), checked on every look at the catalogue (a version compare), and
 * a pack that left has its functions and pools withdrawn. It is the catalogue's Python source: everything is {@link PythonFunctions}'.
 */
final class PackFunctionsWiring implements FunctionSource {

    private static final Logger LOG = LoggerFactory.getLogger(PackFunctionsWiring.class);

    private final PackRegistry registry;
    private final PythonFunctions python;
    private long seen = -1;
    private final Set<String> registered = new HashSet<>();

    PackFunctionsWiring(PackRegistry registry, PythonFunctions python) {
        this.registry = registry;
        this.python = python;
    }

    /** Registers what the registry holds now when it moved since the last look. */
    synchronized void sync() {
        long v = registry.version();
        if (v == seen) {
            return;
        }
        seen = v;
        Set<String> now = new HashSet<>();
        for (Pack p : registry.packs()) {
            Object py = p.manifest().get("python");
            Path dir = p.resolve(py instanceof java.util.Map<?, ?> m && m.get("dir") != null ? String.valueOf(m.get("dir")) : "python");
            try {
                PackFunctions fns = PackFunctions.of(p.name(), p.dir(), p.manifest());
                if (fns.functions().isEmpty() && fns.problems().isEmpty()) {
                    continue;
                }
                fns.problems().forEach(w -> LOG.warn("functions: {}", w));
                python.register(p.name(), p.dir(), dir, fns);
                now.add(p.name());
            } catch (RuntimeException e) {
                LOG.warn("functions: pack {}: {}", p.name(), e.getMessage());
            }
        }
        for (String gone : List.copyOf(registered)) {
            if (!now.contains(gone)) {
                python.unregister(gone);
            }
        }
        registered.clear();
        registered.addAll(now);
        summary();
    }

    /** One line per rebuild: how many functions there are and how many are on; one warning per function that is off, with its reason. */
    private void summary() {
        List<FunctionInfo> all = python.list();
        long off = all.stream().filter(f -> f.state() == FunctionInfo.State.OFF).count();
        if (all.isEmpty()) {
            return;
        }
        LOG.info("functions: {} packs, {} functions, {} on, {} off", registered.size(), all.size(), all.size() - off, off);
        all.stream().filter(f -> f.state() == FunctionInfo.State.OFF).forEach(f -> LOG.warn("functions: {} is off: {}", f.ref(), f.reason()));
    }

    @Override
    public String kind() {
        return python.kind();
    }

    @Override
    public List<FunctionInfo> list() {
        sync();
        return python.list();
    }

    @Override
    public FunctionResult call(FunctionCall c) throws EngineException {
        sync();
        return python.call(c);
    }

    @Override
    public boolean clear(String ref) {
        return python.clear(ref);
    }

    @Override
    public String pool(String ref) {
        return python.pool(ref);
    }

    /** Whether the function is declared for people ({@code people: true}). */
    boolean people(String ref) {
        return python.people(ref);
    }
}
