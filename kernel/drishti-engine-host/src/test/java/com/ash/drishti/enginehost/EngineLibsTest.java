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
package com.ash.drishti.enginehost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
    void aJarNameInTwoFoldersRefusesBothAndNamesBothFiles(@TempDir Path root) throws IOException {
        Path a = Files.createDirectories(root.resolve("fw/engines"));
        Path b = Files.createDirectories(root.resolve("app/engines"));
        Files.writeString(a.resolve("engines-python-0.1.0.jar"), "x");
        Files.writeString(b.resolve("engines-python-0.1.0.jar"), "y");
        Files.writeString(b.resolve("engines-other-0.1.0.jar"), "z");

        assertThatThrownBy(() -> EngineLibs.refuseTwiceNamed(List.of(a, b))).isInstanceOf(IOException.class)
                .hasMessageContaining(a.resolve("engines-python-0.1.0.jar").toString()).hasMessageContaining(b.resolve("engines-python-0.1.0.jar").toString())
                .hasMessageContaining("both are refused");
    }

    @Test
    void differentNamesInTwoFoldersAndAMissingFolderAreFine(@TempDir Path root) throws IOException {
        Path a = Files.createDirectories(root.resolve("fw/engines"));
        Path b = Files.createDirectories(root.resolve("app/engines"));
        Files.writeString(a.resolve("one-1.jar"), "x");
        Files.writeString(b.resolve("two-1.jar"), "y");

        EngineLibs.refuseTwiceNamed(List.of(a, b, root.resolve("not/there")));
    }
}
