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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.engine.Engine;
import com.ash.drishtiplatform.api.engine.EngineException;
import com.ash.drishtiplatform.api.engine.FunctionInfo;
import com.ash.drishtiplatform.api.engine.FunctionResult;
import com.ash.drishtiplatform.api.engine.Session;
import com.ash.drishtiplatform.api.engine.Snapshot;
import com.ash.drishtiplatform.api.engine.host.DeclaredFunctions;
import com.ash.drishtiplatform.api.engine.host.EngineInstance;
import com.ash.drishtiplatform.api.engine.host.EngineJar;
import com.ash.drishtiplatform.api.engine.host.Provided;
import com.ash.drishtiplatform.api.engine.processor.FunctionIndexProcessor;
import com.ash.drishtiplatform.framework.compute.ComputeRequest;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCall;
import com.ash.drishtiplatform.framework.compute.functions.FunctionCatalogue;
import com.ash.drishtiplatform.framework.compute.functions.FunctionGate;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The engine source of the catalogue over a real engine JAR built in the test: a scalar function is called, a view function is refused in words. */
@Tag("kernel")
class EngineFunctionsSourceTest {

    private static final String ENGINE = """
            package org.example.fn;

            import com.ash.drishtiplatform.api.engine.*;

            public final class CalcEngine implements Engine {
                public Descriptor descriptor() { return Descriptors.of(CalcEngine.class, "calc"); }
                public void init(EngineContext c) { }
                public void start() { }
                public void suspend() { }
                public void resume() { }
                public CalcSession session(Snapshot s, Inputs i, Control c) { return new CalcSession(); }
                public Health health() { return Health.up(java.time.Instant.EPOCH); }
                public EngineStats stats() { return EngineStats.empty(java.time.Instant.EPOCH); }
                public void shutdown() { }
            }
            """;

    private static final String SESSION = """
            package org.example.fn;

            import com.ash.drishtiplatform.api.engine.*;

            public final class CalcSession implements Session {
                public Snapshot snapshot() { return null; }
                public long memoryBytes() { return 0; }
                public Answer ask(Request r, Control c) throws EngineException { throw new EngineException("ENG-3003", EngineException.Kind.REFUSED, "no outputs"); }
                public void close() { }

                @EngineFunction(name = "add", version = "1.0", description = "a plus b")
                public double add(double a, double b) { return a + b; }

                @EngineFunction(name = "row-sum", version = "1.0", description = "The sum of the rows")
                public double rowSum(DoubleVectors v, RowSet set) { return 0; }
            }
            """;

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

    private static Path jar(Path dir) throws Exception {
        Path src = Files.createDirectories(dir.resolve("src/org/example/fn"));
        Path classes = Files.createDirectories(dir.resolve("classes"));
        Files.writeString(src.resolve("CalcEngine.java"), ENGINE);
        Files.writeString(src.resolve("CalcSession.java"), SESSION);
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        String cp = Path.of(Engine.class.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        try (StandardJavaFileManager fm = javac.getStandardFileManager(null, null, StandardCharsets.UTF_8)) {
            var task = javac.getTask(null, fm, null, List.of("-proc:full", "-classpath", cp, "-d", classes.toString()), null,
                    fm.getJavaFileObjects(src.resolve("CalcEngine.java"), src.resolve("CalcSession.java")));
            task.setProcessors(List.of(new FunctionIndexProcessor()));
            assertThat(task.call()).as("the fixture compiles").isTrue();
        }
        Path out = dir.resolve("calc-1.0.0.jar");
        try (JarOutputStream o = new JarOutputStream(Files.newOutputStream(out)); Stream<Path> s = Files.walk(classes)) {
            for (Path p : s.filter(Files::isRegularFile).sorted().toList()) {
                entry(o, classes.relativize(p).toString().replace('\\', '/'), Files.readAllBytes(p));
            }
            entry(o, "META-INF/drishti-engine/calc.engine.yaml", DESCRIPTOR.getBytes(StandardCharsets.UTF_8));
            entry(o, "META-INF/services/com.ash.drishtiplatform.api.engine.Engine", "org.example.fn.CalcEngine\n".getBytes(StandardCharsets.UTF_8));
        }
        return out;
    }

    private static void entry(JarOutputStream o, String name, byte[] bytes) throws Exception {
        o.putNextEntry(new JarEntry(name));
        o.write(bytes);
        o.closeEntry();
    }

    private static final ComputeRequest.Viewer ADMIN = new ComputeRequest.Viewer("admin", List.of("admin"), "");

    @Test
    void aScalarFunctionIsCalledAndAViewFunctionIsRefusedInWords(@TempDir Path dir) throws Exception {
        try (EngineJar j = EngineJar.open(jar(dir), EngineFunctionsSourceTest.class.getClassLoader(), Provided.of("1.1", null, null))) {
            assertThat(j.problems()).isEmpty();
            Engine e = j.create(j.engines().get(0));
            EngineInstance inst = new EngineInstance("calc", e, j.classLoader());
            inst.boot(null);
            Session session = e.session(Snapshot.of(Map.of()), null, null);
            DeclaredFunctions declared = DeclaredFunctions.bind(j, j.engines().get(0));
            boolean[] running = {true};
            EngineFunctionsSource source = new EngineFunctionsSource(() -> List.of(new EngineFunctionsSource.Hosted() {
                @Override
                public String id() {
                    return "calc";
                }

                @Override
                public boolean running() {
                    return running[0];
                }

                @Override
                public DeclaredFunctions declared() {
                    return declared;
                }

                @Override
                public Object call(String name, String version, List<Object> args, java.time.Instant deadline) throws EngineException {
                    return declared.call(inst, session, name, version, args);
                }
            }));
            FunctionCatalogue catalogue = new FunctionCatalogue(new FunctionGate() {
                @Override
                public boolean may(ComputeRequest.Viewer v, FunctionInfo f) {
                    return v.user().equals("admin");
                }

                @Override
                public void audit(ComputeRequest.Viewer v, String ref, String outcome, long millis) {
                }
            });
            catalogue.add(source);

            assertThat(catalogue.list()).extracting(FunctionInfo::ref).containsExactly("calc/add@1.0", "calc/row-sum@1.0");
            assertThat(catalogue.list()).allSatisfy(f -> assertThat(f.state()).isEqualTo(FunctionInfo.State.AVAILABLE));
            try (FunctionResult r = catalogue.call(new FunctionCall("calc/add@1.0", Map.of(), Map.of("p1", 1.5, "p2", 2), ADMIN, null))) {
                assertThat(((Number) r.value()).doubleValue()).isEqualTo(3.5);
            }
            assertThatThrownBy(() -> catalogue.call(new FunctionCall("calc/row-sum@1.0", Map.of(), Map.of(), ADMIN, null))).isInstanceOf(EngineException.class)
                    .hasMessageContaining("takes a DoubleVectors").extracting(x -> ((EngineException) x).code()).isEqualTo("ENG-3007");
            assertThatThrownBy(() -> catalogue.call(new FunctionCall("calc/add@1.0", Map.of(), Map.of("p1", "x", "p2", 2), ADMIN, null))).isInstanceOf(EngineException.class)
                    .extracting(x -> ((EngineException) x).code()).isEqualTo("ENG-3007");
            running[0] = false;
            assertThat(catalogue.list()).allSatisfy(f -> {
                assertThat(f.state()).isEqualTo(FunctionInfo.State.OFF);
                assertThat(f.reason()).contains("engine calc is not running");
            });
            assertThatThrownBy(() -> catalogue.call(new FunctionCall("calc/add@1.0", Map.of(), Map.of("p1", 1, "p2", 2), ADMIN, null))).extracting(x -> ((EngineException) x).code())
                    .isEqualTo("ENG-3006");
        }
    }

    @Test
    void scalarAndViewParametersAreRead() {
        EngineFunctionsSource.Sig s = EngineFunctionsSource.signature("(DD)D");
        assertThat(s.params()).isEqualTo(List.of("double", "double"));
        assertThat(s.result()).isEqualTo("double");
        EngineFunctionsSource.Sig v = EngineFunctionsSource.signature("(Lcom/ash/drishtiplatform/api/engine/RowSet;ILjava/lang/String;Z)Lcom/ash/drishtiplatform/api/engine/Table;");
        assertThat(v.params()).isEqualTo(List.of("RowSet", "int", "String", "boolean"));
        assertThat(v.result()).isEqualTo("Table");
        assertThat(EngineFunctionsSource.signature("()J").params()).isEmpty();
    }
}
