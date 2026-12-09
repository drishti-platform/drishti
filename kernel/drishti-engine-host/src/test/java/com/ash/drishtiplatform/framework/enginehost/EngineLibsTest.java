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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.engine.host.EngineLib;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The engine folders as a list (i9f MM03): {@code drishti.engine-lib.path} holds one folder or a comma-joined list, each anchored on its
 * own; a JAR file name found in two folders is refused naming both files.
 */
@Tag("kernel")
class EngineLibsTest {

    private static EngineHostSettings settings(Path root, Map<String, String> site) {
        return EngineHostSettings.of(site::get, root, root.resolve("config"), root.resolve("data"));
    }

    @Test
    void oneFolderIsTheDefaultAndStaysOne(@TempDir Path root) {
        EngineHostSettings s = settings(root, Map.of());
        assertThat(s.libPaths()).containsExactly(root.resolve("lib/engines"));
        assertThat(s.libPathsText()).isEqualTo(root.resolve("lib/engines").toString());
    }

    @Test
    void aListIsKeptInOrderAndEachEntryIsAnchored(@TempDir Path root) {
        Path a = root.resolve("fw/engines");
        EngineHostSettings s = settings(root, Map.of("drishti.engine-lib.path", a + " , app/engines,"));
        assertThat(s.libPaths()).containsExactly(a, root.resolve("app/engines"));
        assertThat(s.libPathsText()).isEqualTo(a + ", " + root.resolve("app/engines"));
    }

    @Test
    void aListThatNamesNoFolderIsRefused(@TempDir Path root) {
        assertThatThrownBy(() -> settings(root, Map.of("drishti.engine-lib.path", " , ")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("drishti.engine-lib.path").hasMessageContaining("no folder");
    }

    @Test
    void aJarNameInTwoFoldersNamesBothFilesAndTheEnginesAreBlocked(@TempDir Path root) throws IOException {
        Path a = Files.createDirectories(root.resolve("fw/engines"));
        Path b = Files.createDirectories(root.resolve("app/engines"));
        Files.writeString(a.resolve("engines-python-0.1.0.jar"), "x");
        Files.writeString(b.resolve("engines-python-0.1.0.jar"), "y");
        Files.writeString(b.resolve("engines-other-0.1.0.jar"), "z");

        Map<String, String> twice = EngineLibs.twiceNamed(List.of(a, b));

        assertThat(twice).containsOnlyKeys("engines-python-0.1.0.jar");
        assertThat(twice.get("engines-python-0.1.0.jar")).contains(a.resolve("engines-python-0.1.0.jar").toString())
                .contains(b.resolve("engines-python-0.1.0.jar").toString()).contains("blocked");
    }

    @Test
    void differentNamesInTwoFoldersAndAMissingFolderAreFine(@TempDir Path root) throws IOException {
        Path a = Files.createDirectories(root.resolve("fw/engines"));
        Path b = Files.createDirectories(root.resolve("app/engines"));
        Files.writeString(a.resolve("one-1.jar"), "x");
        Files.writeString(b.resolve("two-1.jar"), "y");

        assertThat(EngineLibs.twiceNamed(List.of(a, b, root.resolve("not/there")))).isEmpty();
    }

    @Test
    void anEngineInTwoFoldersIsBlockedWithBothFilesNamedAndTheOthersStillRun(@TempDir Path root) throws IOException {
        Path a = Files.createDirectories(root.resolve("fw/engines"));
        Path b = Files.createDirectories(root.resolve("app/engines"));
        Files.copy(Fixtures.sampleJar(), a.resolve("engine-sample-1.0.0.jar"));
        dropEngine(Fixtures.sampleJar(), b.resolve("second-1.0.0.jar"), "wmean");       // registers group-totals only: the same id as the first

        try (EngineLibs libs = EngineLibs.scan(List.of(a, b), Fixtures.class.getClassLoader(), EngineHostSettings.builtProvided(), Map.of(), FileLicence.read(root.resolve("licence.yaml")))) {
            Map<String, EngineLib.Entry> by = new java.util.TreeMap<>();
            libs.entries().forEach(e -> by.put(e.id(), e));
            assertThat(by.get("group-totals").state()).isEqualTo(EngineLib.State.BLOCKED);
            assertThat(by.get("group-totals").words()).contains(a.resolve("engine-sample-1.0.0.jar").toString())
                    .contains(b.resolve("second-1.0.0.jar").toString());
            assertThat(by.get("wmean").state()).as(by.get("wmean").words()).isNotEqualTo(EngineLib.State.BLOCKED);
        }
    }

    private static void dropEngine(Path from, Path to, String id) throws IOException {
        try (java.util.jar.JarFile in = new java.util.jar.JarFile(from.toFile());
                java.util.jar.JarOutputStream out = new java.util.jar.JarOutputStream(Files.newOutputStream(to))) {
            for (java.util.jar.JarEntry e : java.util.Collections.list(in.entries())) {
                if (e.getName().contains("/" + id + ".engine.yaml")) {
                    continue;
                }
                out.putNextEntry(new java.util.jar.JarEntry(e.getName()));
                try (java.io.InputStream s = in.getInputStream(e)) {
                    out.write(s.readAllBytes());
                }
                out.closeEntry();
            }
        }
    }
}
