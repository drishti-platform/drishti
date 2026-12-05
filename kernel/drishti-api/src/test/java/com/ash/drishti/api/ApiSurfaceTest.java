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
package com.ash.drishti.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.lake.tck.TestRoots;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The public surface of {@code drishti-api}, which a module's class loader sees (docs/architecture/MICROKERNEL.md, section "The drishti-api
 * surface"): every public type with its public constructors, methods and fields, against {@code src/test/resources/drishti-api-surface.txt}.
 * The surface is pinned as it is: a change here is a change a third-party module can feel, so regenerate the baseline with
 * {@code -Dsurface.write=true}, review the diff and say so in the change. Which packages are promised is stated in MICROKERNEL.md; narrowing
 * the surface to those is later work, and it can only remove lines.
 */
@Tag("kernel")
class ApiSurfaceTest {

    private static final String ROOT = "com.ash.drishti.api";

    private static List<Class<?>> types() throws IOException, URISyntaxException, ClassNotFoundException {
        Path root = Path.of(ApiSurfaceTest.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getParent().resolve("classes");
        List<Class<?>> out = new ArrayList<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                String name = root.relativize(f).toString().replace('/', '.').replace('\\', '.').replaceAll("\\.class$", "");
                Class<?> c = Class.forName(name, false, ApiSurfaceTest.class.getClassLoader());
                if (Modifier.isPublic(c.getModifiers()) && !c.isAnonymousClass()) {
                    out.add(c);
                }
            }
        }
        return out;
    }

    private static String shortName(Class<?> c) {
        return c.getName().substring(ROOT.length() + 1);
    }

    @Test
    void surfaceIsTheBaseline() throws Exception {
        List<String> now = new ArrayList<>();
        for (Class<?> c : types()) {
            now.add(shortName(c));
            for (Constructor<?> k : c.getDeclaredConstructors()) {
                if (Modifier.isPublic(k.getModifiers()) && !k.isSynthetic()) {
                    now.add("  " + shortName(c) + " " + k.toGenericString());
                }
            }
            for (Method m : c.getDeclaredMethods()) {
                if (Modifier.isPublic(m.getModifiers()) && !m.isSynthetic()) {
                    now.add("  " + shortName(c) + " " + m.toGenericString());
                }
            }
            for (Field f : c.getDeclaredFields()) {
                if (Modifier.isPublic(f.getModifiers()) && !f.isSynthetic()) {
                    now.add("  " + shortName(c) + " " + f.toGenericString());
                }
            }
        }
        java.util.Collections.sort(now);
        Path file = Path.of(TestRoots.module(), "src", "test", "resources", "drishti-api-surface.txt");
        if (Boolean.getBoolean("surface.write")) {
            Files.createDirectories(file.getParent());
            Files.write(file, now, StandardCharsets.UTF_8);
        }
        assertThat(now).isEqualTo(Files.readAllLines(file, StandardCharsets.UTF_8));
    }
}
