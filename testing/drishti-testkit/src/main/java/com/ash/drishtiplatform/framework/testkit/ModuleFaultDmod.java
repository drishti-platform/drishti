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
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The test-only fault modules as two {@code .dmod} packages a server loads (i9b FAULTS harness F10; MICROKERNEL.md section 3): {@code fault}
 * (a route that answers ok, a bad input, a linkage error or an out-of-memory error as the {@code mode} says; a function and a health figure
 * that fault when told) and {@code faultok} (the neighbour whose route never faults). The sources are resources of this module, compiled
 * here against the class path of the test that asks and packed in the test's own folder: never a build output, and nothing in
 * {@code packaging/dist} or {@code modules/} can pick them up ({@code NoFaultEngineShippedTest} guards that).
 */
public final class ModuleFaultDmod {

    /** The module ids. */
    public static final String FAULTY = "fault";
    public static final String NEIGHBOUR = "faultok";

    private ModuleFaultDmod() {
    }

    /** Builds {@code fault-1.0.0.dmod} and {@code faultok-1.0.0.dmod} in {@code folder} (made when absent); answers their paths. */
    public static List<Path> build(Path folder) {
        try {
            Files.createDirectories(folder);
            Path work = Files.createTempDirectory(folder, "fault-modules-build");
            try {
                return List.of(one(FAULTY, work.resolve(FAULTY), folder), one(NEIGHBOUR, work.resolve(NEIGHBOUR), folder));
            } finally {
                try (var s = Files.walk(work)) {
                    s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
                }
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Path one(String id, Path work, Path folder) throws IOException {
        boolean faulty = FAULTY.equals(id);
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("test/" + id + "/Controller.java", resource("Controller", id));
        sources.put("test/" + id + "/Config.java", resource(faulty ? "ConfigFault" : "ConfigOk", id));
        if (faulty) {
            sources.put("test/" + id + "/ArmController.java", resource("ArmController", id));
            sources.put("test/" + id + "/Armed.java", resource("Armed", id));
        }
        Path jar = ModuleFixtures.jarOf(sources, null, work.resolve("build"), work.resolve("jars/" + id + ".jar"));
        Path src = work.resolve("src");
        ModuleFixtures.write(src.resolve("module.yaml"), """
                format: 1
                id: @ID@
                version: 1.0.0
                title: @ID@ (fault test)
                about: A test-only module whose route can fault; never shipped
                domain: testing
                publisher: {name: Drishti tests, id: drishti-tests}
                licence: {feature: @ID@}
                kernel: ">=0.3 <1.0"
                rachana: ">=1.0"
                contracts: ">=1.0"
                plugin-api: ">=2.0"
                elements: ">=2.4 <3"
                api: {prefix: @ID@}
                resources: {memory-mb: 64}
                java: {jars: [@ID@.jar], spring: [test.@ID@.Config]}
                """.replace("@ID@", id));
        Path dmod = ModuleFixtures.pack(src, List.of(jar), work.resolve("dist"));
        return Files.move(dmod, folder.resolve(dmod.getFileName().toString()), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private static String resource(String name, String id) throws IOException {
        try (InputStream in = ModuleFaultDmod.class.getResourceAsStream("module-fault/" + name + ".java.txt")) {
            if (in == null) {
                throw new IOException("the fault module source " + name + " is not in drishti-testkit");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("@ID@", id);
        }
    }
}
