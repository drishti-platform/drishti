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
 */
package com.ash.drishtiplatform.framework.common.sources;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.error.DrishtiException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The path guard: nothing a user types leaves the root (traversal, links, absolute paths, schemes, look-alikes, sibling prefixes). */
@Tag("kernel")
class PathGuardTest {

    @TempDir Path base;
    Path root;
    Path outside;

    @BeforeEach
    void folders() throws Exception {
        root = Files.createDirectories(base.resolve("lake"));
        outside = Files.createDirectories(base.resolve("lake-evil"));
        Files.writeString(outside.resolve("secret.txt"), "x");
        Files.createDirectories(root.resolve("trading"));
        Files.writeString(root.resolve("trading/a.csv"), "a");
    }

    @Test
    void aPathUnderTheRootResolvesAndOneNotYetThereToo() throws Exception {
        assertThat(PathGuard.resolve("r", root, "trading/a.csv")).isEqualTo(root.toRealPath().resolve("trading/a.csv"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"..", "../lake-evil/secret.txt", "trading/../../lake-evil", "trading/..", "a/../../x", "..\\x", "trading\\..\\..",
        "/etc/passwd", "~", "~/x", "C:/Windows", "c:\\x", "file:///etc/passwd", "s3://bucket/key", "https://x/y", "%2e%2e/x", "trading/%2E%2E/%2e", "trading%2f..",
        "...", "trading/.. ", "trading/..  ", "\uFF0E\uFF0E/lake-evil", "trading/\uFF0E\uFF0E/\uFF0E\uFF0E", "a\0b", "a\nb"})
    void everyTrickIsRefusedInWords(String attack) {
        assertThatThrownBy(() -> PathGuard.resolve("r", root, attack)).isInstanceOf(DrishtiException.class).hasMessageContaining("source root 'r'");
    }

    @Test
    void aSymbolicLinkOutIsRefusedOnAnExistingAndAnOnTheWayPath() throws Exception {
        Files.createSymbolicLink(root.resolve("out"), outside);
        assertThatThrownBy(() -> PathGuard.resolve("r", root, "out/secret.txt")).hasMessageContaining("leads out");
        assertThatThrownBy(() -> PathGuard.resolve("r", root, "out/new/file.csv")).hasMessageContaining("leads out");   // a path not made yet, below the link
        Files.createSymbolicLink(root.resolve("up"), root.resolve(".."));
        assertThatThrownBy(() -> PathGuard.resolve("r", root, "up/lake-evil")).hasMessageContaining("leads out");
    }

    @Test
    void aLinkInsideTheRootIsFine() throws Exception {
        Files.createSymbolicLink(root.resolve("alias"), root.resolve("trading"));
        assertThat(PathGuard.resolve("r", root, "alias/a.csv")).isEqualTo(root.toRealPath().resolve("trading/a.csv"));
    }

    @Test
    void aSiblingWhoseNameStartsWithTheRootsIsNotUnderIt() throws Exception {
        Files.createSymbolicLink(root.resolve("sib"), base.resolve("lake-evil"));
        assertThatThrownBy(() -> PathGuard.resolve("r", root, "sib")).hasMessageContaining("leads out");
    }

    @Test
    void caseIsNotAWayAroundAndTheRootItselfIsFine() throws Exception {
        // on a case-sensitive file system 'TRADING' is simply another (missing) name under the root; on a case-insensitive one it is the same folder: both stay under the root
        assertThat(PathGuard.resolve("r", root, "TRADING/A.CSV").startsWith(root.toRealPath())).isTrue();
        assertThat(PathGuard.resolve("r", root, "")).isEqualTo(root.toRealPath());
        assertThat(PathGuard.resolve("r", root, null)).isEqualTo(root.toRealPath());
        assertThat(PathGuard.resolve("r", root, "./trading//a.csv")).isEqualTo(root.toRealPath().resolve("trading/a.csv"));
    }

    @Test
    void aMissingRootIsRefusedInWords() {
        assertThatThrownBy(() -> PathGuard.resolve("r", base.resolve("nope"), "x")).hasMessageContaining("not reachable");
    }
}
