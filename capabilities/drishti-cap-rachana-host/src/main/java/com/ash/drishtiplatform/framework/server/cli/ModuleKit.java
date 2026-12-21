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
package com.ash.drishtiplatform.framework.server.cli;

import com.ash.drishtiplatform.api.engine.host.EngineJar;
import com.ash.drishtiplatform.api.engine.tck.Kit;
import com.ash.drishtiplatform.api.engine.tck.KitRun;
import com.ash.drishtiplatform.framework.module.runtime.Dmod;
import com.ash.drishtiplatform.framework.module.runtime.DmodManifest;
import com.ash.drishtiplatform.framework.module.runtime.ModuleFolder;
import com.ash.drishtiplatform.framework.server.enginehost.PythonModuleEngines;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * {@code module kit}: the engine kit on a module's Python engines, through the adapter a server hosts them with. Each engine that passes gets its own
 * certificate, which names the digest of the module's Python code: shipped as {@code engines/<id>.certificate.json} it lets a site share one instance.
 */
final class ModuleKit {

    private ModuleKit() {
    }

    /**
     * Runs the kit; answers 0 when every engine passed, else 1.
     *
     * @param path  a module folder or its {@code .dmod}
     * @param work  an empty folder for the unpacked package
     * @param cases the kit cases, or null: {@code tests/kit} of the module folder
     * @param to    where the results go, or null: {@code target/kit} of the module folder, or {@code kit} beside the package
     * @param id    one engine, or null for all
     */
    static int run(Path path, Path work, Path cases, Path to, String id, PrintStream out, PrintStream err) throws IOException {
        boolean folder = Files.isDirectory(path);
        Path home = path;
        if (!folder) {
            home = work.resolve("module");
            Dmod.unpack(path, home);
        }
        DmodManifest m = ModuleFolder.manifest(home);
        if (m.pythonEngines().isEmpty()) {
            throw new IllegalArgumentException(m.label() + " names no Python engine (engines.python in module.yaml); an engine JAR runs the kit in its own build");
        }
        if (id != null && m.pythonEngines().stream().noneMatch(e -> e.id().equals(id))) {
            throw new IllegalArgumentException(m.label() + " has no Python engine " + id);
        }
        Path from = cases != null ? cases : home.resolve("tests").resolve("kit");
        if (!Files.isDirectory(from)) {
            throw new IllegalArgumentException("no kit cases in " + from + (folder ? "" : ": a package holds none, name their folder with --cases"));
        }
        Path results = to != null ? to : folder ? path.resolve("target").resolve("kit") : path.resolveSibling("kit");
        Map<String, String> hashes = Files.exists(home.resolve(Dmod.HASHES)) ? Dmod.readHashes(home, m.label()) : null;
        List<KitRun.Report> reports;
        try (EngineJar source = EngineJar.python(PythonModuleEngines.source(m, home, hashes, List.of()), PythonModuleEngines.MAKER,
                ModuleKit.class.getClassLoader(), Kit.provided())) {
            out.println(m.label() + ": digest of its Python engines " + source.sha384());
            reports = KitRun.source(source, new KitRun.Settings(from, results, null, id));
        }
        boolean passed = true;
        for (KitRun.Report r : reports) {
            passed &= r.passed();
            if (r.passed()) {
                out.println("passed " + r.engine() + " " + r.version() + " (" + r.cases() + " cases): "
                        + results.resolve(r.engine()).resolve(r.engine() + ".certificate.json"));
            } else {
                r.failures().forEach(f -> err.println("failed " + r.engine() + ": " + f));
            }
        }
        return passed ? 0 : 1;
    }
}
