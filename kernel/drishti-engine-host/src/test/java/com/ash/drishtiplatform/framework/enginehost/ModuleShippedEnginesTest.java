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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.engine.host.EngineJar;
import com.ash.drishtiplatform.api.engine.host.EngineLib;
import com.ash.drishtiplatform.api.engine.host.Problem;
import com.ash.drishtiplatform.api.engine.host.PythonEngines;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The engines a module ships (engine JARs in its {@code engines/} folder, Python engines its manifest names) are installed with the module through
 * the host's one scan: hosted when the module comes, shut down when it goes, blocked when two modules ship one id.
 */
@Tag("kernel")
class ModuleShippedEnginesTest {

    private static final String FILE = """
            drishti:
              engines:
                group-totals:
                  enabled: true
                  inputs:
                    items: { kinds: [ item ] }
                  access:
                    visibility: row-rules
            """;

    @Test
    void aJarInAModulesEnginesFolderIsHostedWithTheModuleAndGoesWithIt(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, null, Map.of("group-totals", FILE), null);
        Path folder = Files.createDirectories(root.resolve("modules/m1/engines"));
        Files.copy(Fixtures.sampleJar(), folder.resolve("engine-sample-1.0.0.jar"));
        AtomicReference<List<ShippedEngines>> on = new AtomicReference<>(List.of());
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.moduleEngines(on::get, null);
            host.start();
            assertThat(host.require("group-totals").state()).as("no JAR installed yet").isEqualTo("not installed");

            on.set(List.of(jars("m1", folder)));                                        // the module is added or switched on
            assertThat(host.filesChanged(Duration.ofSeconds(10))).anyMatch(w -> w.contains("hosted"));
            awaitRunning(host);
            assertThat(host.jars()).extracting(j -> j.toString()).anyMatch(j -> j.contains("engine-sample-1.0.0.jar"));

            on.set(List.of());                                              // the module is removed or switched off
            assertThat(host.filesChanged(Duration.ofSeconds(10))).anyMatch(w -> w.contains("removed"));
            assertThat(host.require("group-totals").state()).as("its JAR left with it").isEqualTo("not installed");
            assertThat(host.jars()).isEmpty();
        }
    }

    @Test
    void aModuleJarFolderPresentAtTheStartIsHostedAtOnce(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, null, Map.of("group-totals", FILE), null);
        Path folder = Files.createDirectories(root.resolve("modules/m1/engines"));
        Files.copy(Fixtures.sampleJar(), folder.resolve("engine-sample-1.0.0.jar"));
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.moduleEngines(() -> List.of(jars("m1", folder)), null);
            host.start();
            assertThat(host.require("group-totals").state()).as(host.require("group-totals").words()).isEqualTo("running");
        }
    }

    private static ShippedEngines jars(String module, Path folder) {
        return new ShippedEngines(module, folder, true, null);
    }

    /** A module folder whose manifest names the Python engine group-totals. */
    private static ShippedEngines python(Path home, List<Problem> problems) throws Exception {
        Files.createDirectories(home.resolve("engines/descriptors"));
        Files.createDirectories(home.resolve("python/totals"));
        try (java.util.jar.JarFile j = new java.util.jar.JarFile(Fixtures.sampleJar().toFile())) {
            Files.write(home.resolve("engines/descriptors/group-totals.engine.yaml"),
                    j.getInputStream(j.getEntry("META-INF/drishti-engine/group-totals.engine.yaml")).readAllBytes());
        }
        Files.writeString(home.resolve("python/totals/__init__.py"), "");
        Files.writeString(home.resolve("python/totals/engine.py"), "class Totals:\n    pass\n");
        return new ShippedEngines(home.getFileName().toString(), home.resolve("engines"), false, new PythonEngines.Source(home.getFileName().toString(), home,
                List.of(new PythonEngines.Row("group-totals", "totals.engine:Totals")), List.of("python"), List.of(), Map.of(), null, problems));
    }

    /** Stands for the worker adapter: it reads the checked code, as the adapter does at a start, and answers with the sample engine. */
    private static PythonEngines.Maker maker(List<String> made) {
        return (d, entry, code) -> {
            try {
                made.add(entry + " " + new String(code.bytes().get("totals/engine.py"), java.nio.charset.StandardCharsets.UTF_8).lines().findFirst().orElse(""));
                EngineJar j = EngineJar.open(Fixtures.sampleJar(), EngineHost.class.getClassLoader(), com.ash.drishtiplatform.api.engine.host.Provided.of("1.1", "1.0", "1.0"));
                return j.create(j.engines().stream().filter(r -> r.id().equals(d.id())).findFirst().orElseThrow());
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        };
    }

    /** The sample JAR with the engine wmean only. */
    private static Path wmeanJar(Path to) throws Exception {
        try (java.util.jar.JarFile in = new java.util.jar.JarFile(Fixtures.sampleJar().toFile());
                java.util.jar.JarOutputStream out = new java.util.jar.JarOutputStream(Files.newOutputStream(to))) {
            for (java.util.jar.JarEntry e : java.util.Collections.list(in.entries())) {
                if (e.getName().equals("META-INF/drishti-engine/group-totals.engine.yaml")) {
                    continue;
                }
                byte[] b = in.getInputStream(e).readAllBytes();
                if (e.getName().startsWith("META-INF/services/")) {
                    b = new String(b, java.nio.charset.StandardCharsets.UTF_8).lines().filter(l -> !l.contains("GroupTotals"))
                            .collect(java.util.stream.Collectors.joining("\n")).getBytes(java.nio.charset.StandardCharsets.UTF_8);
                }
                out.putNextEntry(new java.util.jar.JarEntry(e.getName()));
                out.write(b);
                out.closeEntry();
            }
        }
        return to;
    }

    @Test
    void aModuleWithAJarAndAPythonModuleAreOnTogetherAndEachGoesAlone(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, null, Map.of("group-totals", FILE), null);
        ShippedEngines old = jars("old", Files.createDirectories(root.resolve("modules/old/engines")));
        wmeanJar(old.engines().resolve("wmean.jar"));
        ShippedEngines python = python(root.resolve("modules/totals_py"), List.of());
        AtomicReference<List<ShippedEngines>> on = new AtomicReference<>(List.of(old, python));
        List<String> made = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.moduleEngines(on::get, maker(made));
            host.start();
            awaitRunning(host);
            assertThat(made).containsExactly("totals.engine:Totals class Totals:");
            assertThat(host.engine("wmean").orElseThrow().descriptor()).as("the JAR's engine beside it").isNotNull();
            assertThat(host.jars()).extracting(EngineLib.JarLine::kind).containsExactlyInAnyOrder("jar", "python");
            assertThat(host.jars()).allMatch(j -> j.sha384().length() == 96);

            on.set(List.of(python));
            host.filesChanged(Duration.ofSeconds(10));
            assertThat(host.engine("wmean")).isEmpty();
            assertThat(host.require("group-totals").state()).as("not touched by the other module").isEqualTo("running");
            assertThat(made).hasSize(1);

            Files.writeString(python.engines().resolveSibling("python/totals/engine.py"), "class Totals:  # changed\n    pass\n");
            host.filesChanged(Duration.ofSeconds(10));                       // the same folder, other content: read and started again
            awaitRunning(host);
            assertThat(made).containsExactly("totals.engine:Totals class Totals:", "totals.engine:Totals class Totals:  # changed");

            on.set(List.of());
            host.filesChanged(Duration.ofSeconds(10));
            assertThat(host.require("group-totals").state()).isEqualTo("not installed");
        }
    }

    @Test
    void anIdTwoModulesShipIsBlockedNamingBothAndFreeAgainWhenOneGoes(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, null, Map.of("group-totals", FILE), null);
        ShippedEngines jar = jars("first", Files.createDirectories(root.resolve("modules/first/engines")));
        Files.copy(Fixtures.sampleJar(), jar.engines().resolve("engine-sample-1.0.0.jar"));
        ShippedEngines python = python(root.resolve("modules/second_py"), List.of());
        AtomicReference<List<ShippedEngines>> on = new AtomicReference<>(List.of(jar));
        List<String> made = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.moduleEngines(on::get, maker(made));
            host.start();
            awaitRunning(host);
            on.set(List.of(jar, python));
            host.filesChanged(Duration.ofSeconds(10));
            HostedEngine h = host.require("group-totals");
            assertThat(h.state()).isEqualTo("blocked");
            assertThat(h.code()).isEqualTo("ENG-1006");
            assertThat(h.words()).contains("first and second_py");
            assertThat(made).isEmpty();
            on.set(List.of(python));
            host.filesChanged(Duration.ofSeconds(10));
            awaitRunning(host);
            assertThat(made).hasSize(1);
        }
    }

    @Test
    void whatThisNodeLacksBlocksAPythonEngineInWords(@TempDir Path root) throws Exception {
        EngineHostSettings s = Fixtures.home(root, null, Map.of("group-totals", FILE), null);
        ShippedEngines python = python(root.resolve("modules/totals_py"), List.of(new Problem("ENG-1007", "totals_py 1.0.0: this node's Python lacks numpy (needs >=2.0)")));
        List<String> made = new java.util.concurrent.CopyOnWriteArrayList<>();
        try (EngineHost host = Fixtures.host(s, Fixtures.items())) {
            host.moduleEngines(() -> List.of(python), maker(made));
            host.start();
            assertThat(host.require("group-totals").state()).isEqualTo("blocked");
            assertThat(host.require("group-totals").words()).contains("lacks numpy");
            assertThat(made).isEmpty();
        }
    }

    private static void awaitRunning(EngineHost host) throws Exception {
        long end = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (host.engine("group-totals").map(HostedEngine::state).filter("running"::equals).isEmpty() && System.nanoTime() < end) {
            Thread.sleep(20);
        }
        assertThat(host.require("group-totals").state()).isEqualTo("running");
    }
}
