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
package com.ash.drishtiplatform.framework.server.enginehost;

import com.ash.drishtiplatform.api.engine.host.Problem;
import com.ash.drishtiplatform.api.engine.host.PythonEngines;
import com.ash.drishtiplatform.engines.worker.SuppliedWorkerEngine;
import com.ash.drishtiplatform.framework.module.runtime.DmodManifest;
import com.ash.drishtiplatform.framework.module.runtime.PythonPart;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * A module's Python engines ({@code engines.python} of its manifest) as the engine host reads them, and the one adapter that runs any of them in a
 * supervised worker: the server and the kit ({@code module kit}) both use this, so what the kit certifies is what a server hosts.
 */
public final class PythonModuleEngines {

    /** The one adapter: the module's class in a worker, its code from the bytes the host has checked. */
    public static final PythonEngines.Maker MAKER = (d, entry, code) -> new SuppliedWorkerEngine(d, PythonModuleEngines.class.getClassLoader(), "python:" + entry,
            code::bytes);

    private PythonModuleEngines() {
    }

    /**
     * The engines a manifest names.
     *
     * @param m        the manifest
     * @param home     the module's folder
     * @param hashes   the package's hash list (path to SHA-256), or null for a source folder
     * @param problems what already blocks them here
     */
    public static PythonEngines.Source source(DmodManifest m, Path home, Map<String, String> hashes, List<Problem> problems) {
        PythonPart part = m.python().orElseThrow();
        Map<String, Object> sections = new TreeMap<>();
        sections.put("engines", m.section("engines"));
        sections.put("python", m.section("python"));
        return new PythonEngines.Source(m.id(), home, m.pythonEngines().stream().map(e -> new PythonEngines.Row(e.id(), e.entry())).toList(), part.path(),
                part.wheelFiles(home).stream().map(w -> home.relativize(w).toString().replace('\\', '/')).toList(), sections, hashes, problems);
    }
}
