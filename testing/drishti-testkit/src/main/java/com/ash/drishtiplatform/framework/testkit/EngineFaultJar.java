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
package com.ash.drishtiplatform.framework.testkit;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * The test-only fault engines as a JAR a host loads (i9b FAULTS harness; review section 7 item 1). Two engines in one JAR:
 * {@code engine-fault} (hangs in {@code init} or {@code start} when told, and answers its {@code fault} parameter: ok, oom, deep, error)
 * and {@code engine-fault-ok} (the neighbour that never faults). The sources are resources of this module, compiled here against the class
 * path of the test that asks (engine-api is on it), so the JAR is built at test time, in the test's own folder: it is never a build output,
 * and nothing in {@code packaging/dist} can pick it up ({@code NoFaultEngineShippedTest} guards that).
 */
public final class EngineFaultJar {

    /** The engine ids of the JAR. */
    public static final String FAULTY = "engine-fault";
    public static final String NEIGHBOUR = "engine-fault-ok";

    private EngineFaultJar() {
    }

    /** The engine file ({@code config/engines/<id>.yaml}) of an engine of the JAR, with its start bound in seconds. */
    public static String engineFile(String id, int startTimeoutSeconds) {
        return engineFile(id, startTimeoutSeconds, new String[0]);
    }

    /** The same with more lines under {@code limits:} (each such as {@code request-seconds: 1}). */
    public static String engineFile(String id, int startTimeoutSeconds, String... limits) {
        StringBuilder b = new StringBuilder("drishti:\n  engines:\n    " + id + ":\n      enabled: true\n      access:\n        visibility: row-rules\n      limits:\n        start-timeout: "
                + startTimeoutSeconds + "\n");
        for (String l : limits) {
            b.append("        ").append(l).append('\n');
        }
        return b.toString();
    }

    /** Builds {@code engine-fault-1.0.0.jar} in {@code folder} (made when absent) and answers its path. */
    public static Path build(Path folder) throws IOException {
        Files.createDirectories(folder);
        Path work = Files.createTempDirectory(folder, "faults-build");
        try {
            Path src = Files.createDirectories(work.resolve("src/com/ash/drishtiplatform/framework/faults"));
            Path out = Files.createDirectories(work.resolve("classes"));
            List<String> classes = List.of("FaultBase", "EngineFault", "EngineFaultOk");
            for (String c : classes) {
                Files.writeString(src.resolve(c + ".java"), resource(c + ".java.txt"), StandardCharsets.UTF_8);
            }
            compile(src, classes, out);
            String api = apiVersion();
            Path jar = folder.resolve("engine-fault-1.0.0.jar");
            Manifest manifest = new Manifest();
            manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
            manifest.getMainAttributes().putValue("Engine-Api", api);
            try (OutputStream o = Files.newOutputStream(jar); JarOutputStream j = new JarOutputStream(o, manifest)) {
                for (String c : classes) {
                    entry(j, "com/ash/drishtiplatform/framework/faults/" + c + ".class", Files.readAllBytes(out.resolve("com/ash/drishtiplatform/framework/faults/" + c + ".class")));
                }
                // the inner session class
                try (var s = Files.list(out.resolve("com/ash/drishtiplatform/framework/faults"))) {
                    for (Path p : s.filter(x -> x.getFileName().toString().contains("$")).toList()) {
                        entry(j, "com/ash/drishtiplatform/framework/faults/" + p.getFileName(), Files.readAllBytes(p));
                    }
                }
                String descriptor = resource("descriptor.yaml.txt");
                for (String id : List.of(FAULTY, NEIGHBOUR)) {
                    entry(j, "META-INF/drishti-engine/" + id + ".engine.yaml", descriptor.replace("@ID@", id).replace("@API@", api).getBytes(StandardCharsets.UTF_8));
                }
                entry(j, "META-INF/services/com.ash.drishtiplatform.api.engine.Engine",
                        "com.ash.drishtiplatform.framework.faults.EngineFault\ncom.ash.drishtiplatform.framework.faults.EngineFaultOk\n".getBytes(StandardCharsets.UTF_8));
            }
            return jar;
        } finally {
            try (var s = Files.walk(work)) {
                s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    private static void entry(JarOutputStream j, String name, byte[] bytes) throws IOException {
        j.putNextEntry(new JarEntry(name));
        j.write(bytes);
        j.closeEntry();
    }

    private static String resource(String name) throws IOException {
        try (InputStream in = EngineFaultJar.class.getResourceAsStream("engine-fault/" + name)) {
            if (in == null) {
                throw new IOException("the fault engine source " + name + " is not in drishti-testkit");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** The engine API the running class path provides ({@code EngineApi.VERSION}): the descriptors say the lowest they need, which is this. */
    private static String apiVersion() throws IOException {
        try {
            return (String) Class.forName("com.ash.drishtiplatform.api.engine.EngineApi").getField("VERSION").get(null);
        } catch (ReflectiveOperationException e) {
            throw new IOException("engine-api is not on the class path of this test", e);
        }
    }

    private static void compile(Path src, List<String> classes, Path out) throws IOException {
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        if (javac == null) {
            throw new IOException("no Java compiler: the tests run on a JDK");
        }
        StringBuilder cp = new StringBuilder(System.getProperty("java.class.path", ""));
        try {
            Path api = Path.of(Class.forName("com.ash.drishtiplatform.api.engine.EngineBase").getProtectionDomain().getCodeSource().getLocation().toURI());
            cp.append(java.io.File.pathSeparator).append(api);
        } catch (ReflectiveOperationException | java.net.URISyntaxException e) {
            throw new IOException("engine-api is not on the class path of this test", e);
        }
        List<String> args = new java.util.ArrayList<>(List.of("-proc:none", "-nowarn", "-classpath", cp.toString(), "-d", out.toString()));
        classes.forEach(c -> args.add(src.resolve(c + ".java").toString()));
        java.io.ByteArrayOutputStream err = new java.io.ByteArrayOutputStream();
        int rc = javac.run(null, null, err, args.toArray(String[]::new));
        if (rc != 0) {
            throw new IOException("the fault engines did not compile:\n" + err.toString(StandardCharsets.UTF_8));
        }
    }
}
