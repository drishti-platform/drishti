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
package com.ash.drishti.kernel.api;

import com.ash.lake.tck.TestRoots;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The published surface of the kernel API (docs/architecture/KERNEL_AND_MODULES.md section 2.2): the types and the public methods, against
 * {@code src/test/resources/kernel-api-surface.txt}. A change here is an API change: regenerate with {@code -Dsurface.write=true} and say so.
 * From 1.0 on, kernel-api-surface-1.0.txt (a copy of this pin, never edited) is the freeze: see everyRecordedSurfaceIsStillInTheLiveOne.
 */
@Tag("kernel")
class ApiSurfaceTest {

    /** The classes an SPI's signatures carry that are values rather than contracts (records would do; today's shape is kept). */
    private static final Set<String> VALUE_CLASSES = Set.of("pivot.AggFunction", "pivot.AggregationPlan", "pivot.Batch", "pivot.CellKey", "pivot.CellSet",
            "pivot.Dim", "pivot.Partials", "pivot.PivotView", "pivot.Windows", "explain.Explanation", "official.OfficialResults", "shard.ShardGather",
            "home.HomeFigures");   // HomeFigures: the Homes' one set of figure-writing functions, shared by the server and the modules

    private static final String ROOT = "com.ash.drishti.kernel.api";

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
    void onlyContractsAndNamedValues() throws Exception {
        for (Class<?> c : types()) {
            if (c.getEnclosingClass() != null || c.getSimpleName().equals("package-info")) {
                continue;
            }
            boolean contract = c.isInterface() || c.isRecord() || c.isEnum() || c.isAnnotation();
            assertThat(contract || VALUE_CLASSES.contains(shortName(c))).as("%s: an implementation class in the kernel API", c.getName()).isTrue();
        }
    }

    @Test
    void surfaceIsTheBaseline() throws Exception {
        List<String> now = new ArrayList<>();
        for (Class<?> c : types()) {
            now.add(shortName(c));
            for (Method m : c.getDeclaredMethods()) {
                if (Modifier.isPublic(m.getModifiers()) && !m.isSynthetic()) {
                    now.add("  " + shortName(c) + " " + m.toGenericString());
                }
            }
        }
        java.util.Collections.sort(now);
        Path file = Path.of(TestRoots.module(), "src", "test", "resources", "kernel-api-surface.txt");
        if (Boolean.getBoolean("surface.write")) {
            Files.createDirectories(file.getParent());
            Files.write(file, now, StandardCharsets.UTF_8);
        }
        assertThat(now).isEqualTo(Files.readAllLines(file, StandardCharsets.UTF_8));
    }

    private static List<String> live() throws Exception {
        List<String> now = new ArrayList<>();
        for (Class<?> c : types()) {
            now.add(shortName(c));
            for (Method m : c.getDeclaredMethods()) {
                if (Modifier.isPublic(m.getModifiers()) && !m.isSynthetic()) {
                    now.add("  " + shortName(c) + " " + m.toGenericString());
                }
            }
        }
        java.util.Collections.sort(now);
        return now;
    }

    private static String version() throws IOException {
        Properties p = new Properties();
        try (var in = ApiSurfaceTest.class.getResourceAsStream("/META-INF/drishti/kernel-api.properties")) {
            p.load(in);
        }
        return p.getProperty("kernelApi");
    }

    /** The recorded surfaces {@code kernel-api-surface-1.<n>.txt}, by minor. Each is copied once from the live pin and never edited. */
    private static java.util.TreeMap<Integer, Path> recorded() throws IOException {
        java.util.TreeMap<Integer, Path> out = new java.util.TreeMap<>();
        Path dir = Path.of(TestRoots.module(), "src", "test", "resources");
        try (Stream<Path> s = Files.list(dir)) {
            for (Path f : s.toList()) {
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("kernel-api-surface-1\\.(\\d+)\\.txt").matcher(f.getFileName().toString());
                if (m.matches()) {
                    out.put(Integer.parseInt(m.group(1)), f);
                }
            }
        }
        return out;
    }

    /** The freeze (docs: i9f W01 spec 2.4): inside 1.x only additions, so every recorded line is still in the live surface. No outside tool. */
    @Test
    void everyRecordedSurfaceIsStillInTheLiveOne() throws Exception {
        Set<String> now = new java.util.HashSet<>(live());
        assertThat(recorded()).as("kernel-api-surface-1.0.txt is the 1.0 record").containsKey(0);
        for (var e : recorded().entrySet()) {
            List<String> gone = Files.readAllLines(e.getValue(), StandardCharsets.UTF_8).stream().filter(l -> !now.contains(l)).toList();
            assertThat(gone).as("kernel API 1.%d: a type or method was removed or changed; inside 1.x only additions (removal is a 2.0)", e.getKey()).isEmpty();
        }
    }

    /** From the 1.x version on: the newest recorded file is the live surface, so an addition cannot ship without its minor being raised and recorded. */
    @Test
    void anAdditionRaisesTheMinorAndIsRecorded() throws Exception {
        String v = version();
        if (!v.startsWith("1.")) {
            return;   // 0.x until the 1.0 bump (W09 adds the two ports, raises kernelApi to 1.0 and rewrites the 1.0 record once before release)
        }
        int minor = Integer.parseInt(v.substring(2));
        var rec = recorded();
        assertThat(rec.lastKey()).as("kernelApi=%s: the highest recorded surface must be 1.%d", v, minor).isEqualTo(minor);
        assertThat(live()).isEqualTo(Files.readAllLines(rec.lastEntry().getValue(), StandardCharsets.UTF_8));
    }

    @Test
    void versionIsZeroOrOneDotSomething() throws Exception {
        assertThat(version()).matches("[01]\\.\\d+");
    }
}
