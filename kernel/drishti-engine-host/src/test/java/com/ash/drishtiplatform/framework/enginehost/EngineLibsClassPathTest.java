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
import com.ash.drishtiplatform.api.engine.host.Licence;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Guard (i10 W5 step 11): an engine id may come from the class path or from {@code lib/engines}, never both. The class path is a source of
 * the same host (one copy of the engine's classes, the host's own loader); the same id in an engine folder would be a second copy, so the
 * engine is blocked ({@code ENG-1006}) with both sources named, and every other engine runs.
 */
@Tag("kernel")
class EngineLibsClassPathTest {

    private static final String DESCRIPTOR = """
            engine: 1
            id: calc
            version: 1.0.0
            title: A calculator
            about: Adds two numbers.
            publisher: { id: org.example, name: Example }
            product: example-lab
            api: "0.1"
            inputs: {}
            outputs:
              sum:
                title: Sum
                about: a plus b
                shape: row
                columns:
                  - { name: SUM, type: number, nullable: false, label: Sum }
            """;

    /** A class-path root with one registered engine class (named after nothing but its id) and its descriptor. */
    private static URLClassLoader root(Path dir) throws Exception {
        Path src = Files.writeString(dir.resolve("Calc.java"), "public class Calc { static final String ID = \"calc\"; }");
        Path classes = Files.createDirectories(dir.resolve("classes"));
        assertThat(javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", classes.toString(), src.toString())).isZero();
        Files.createDirectories(classes.resolve("META-INF/services"));
        Files.writeString(classes.resolve(EngineJar.SERVICES), "Calc\n");
        Files.createDirectories(classes.resolve("META-INF/drishti-engine"));
        Files.writeString(classes.resolve("META-INF/drishti-engine/calc.engine.yaml"), DESCRIPTOR, StandardCharsets.UTF_8);
        return new URLClassLoader(new URL[] {classes.toUri().toURL()}, ClassLoader.getPlatformClassLoader());
    }

    private static void jar(Path dir, Path file) throws Exception {
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(file))) {
            out.putNextEntry(new JarEntry("Calc.class"));
            out.write(Files.readAllBytes(dir.resolve("classes/Calc.class")));
            out.putNextEntry(new JarEntry(EngineJar.SERVICES));
            out.write("Calc\n".getBytes(StandardCharsets.UTF_8));
            out.putNextEntry(new JarEntry("META-INF/drishti-engine/calc.engine.yaml"));
            out.write(DESCRIPTOR.getBytes(StandardCharsets.UTF_8));
        }
    }

    @Test
    void anEngineOnlyOnTheClassPathIsOfferedByTheHost(@TempDir Path dir) throws Exception {
        try (URLClassLoader host = root(dir); EngineLibs libs = EngineLibs.scan(List.of(dir.resolve("lib")), host, EngineHostSettings.builtProvided(),
                Map.of("calc", true), Licence.ALL, true)) {
            assertThat(libs.entries()).filteredOn(e -> e.id().equals("calc")).singleElement().satisfies(e -> {
                assertThat(e.state()).isEqualTo(EngineLib.State.RUNNING);
                assertThat(e.jar().isClassPath()).isTrue();
            });
        }
    }

    @Test
    void theSameIdOnTheClassPathAndInAFolderBlocksThatEngineOnly(@TempDir Path dir) throws Exception {
        try (URLClassLoader host = root(dir)) {
            Path lib = Files.createDirectories(dir.resolve("lib"));
            jar(dir, lib.resolve("calc-1.0.0.jar"));
            try (EngineLibs libs = EngineLibs.scan(List.of(lib), host, EngineHostSettings.builtProvided(), Map.of("calc", true), Licence.ALL, true)) {
                EngineLib.Entry e = libs.entries().stream().filter(x -> x.id().equals("calc")).findFirst().orElseThrow();
                assertThat(e.state()).isEqualTo(EngineLib.State.BLOCKED);
                assertThat(e.code()).isEqualTo("ENG-1006");
                assertThat(e.words()).contains("class path").contains("calc-1.0.0.jar");
            }
            try (EngineLibs folderOnly = EngineLibs.scan(List.of(lib), host, EngineHostSettings.builtProvided(), Map.of("calc", true), Licence.ALL)) {
                assertThat(folderOnly.entries()).filteredOn(e -> e.id().equals("calc")).singleElement()
                        .satisfies(e -> assertThat(e.state()).isEqualTo(EngineLib.State.RUNNING));
            }
        }
    }
}
