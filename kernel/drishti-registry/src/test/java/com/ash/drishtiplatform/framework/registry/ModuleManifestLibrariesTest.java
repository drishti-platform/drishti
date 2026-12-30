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

package com.ash.drishtiplatform.framework.registry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A13: a module manifest names the fragment libraries it brings ({@code libraries:}); the registry answers which modules name one. */
@Tag("kernel")
class ModuleManifestLibrariesTest {

    @TempDir
    Path dir;

    @Test
    void namesLoseTheirMajorAndKeepTheirOrder() {
        assertThat(ModuleManifest.of(Map.of("id", "m", "libraries", List.of("finance@1", "liquidity")), true, "test").libraries())
                .containsExactly("finance", "liquidity");
    }

    @Test
    void aBadNameIsRefusedWithTheWords() {
        assertThatThrownBy(() -> ModuleManifest.of(Map.of("id", "m", "libraries", List.of("Market Risk")), true, "src.yaml"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("src.yaml: `libraries` entry 'Market Risk' is not a library name (name or name@major)");
    }

    @Test
    void absentIsEmptyAndTheCoreNamesNone() {
        assertThat(ModuleManifest.of(Map.of("id", "m"), true, "test").libraries()).isEmpty();
        assertThat(ModuleManifest.CORE_MODULE.libraries()).isEmpty();
    }

    @Test
    void modulesOfLibraryListsEveryModuleThatNamesIt() throws IOException {
        Path jar = dir.resolve("jar");
        Path modules = dir.resolve("config/modules");
        Path access = dir.resolve("config/access");
        write(jar.resolve(YamlAccessStore.MANIFEST), "module:\n  id: one\n  libraries: [shared@1, only-one]\n");
        write(modules.resolve("two.yaml"), "id: two\ncode: false\nlibraries: [shared]\n");
        write(access.resolve("placeholder.txt"), "x\n");
        ClassLoader cl = new URLClassLoader(new URL[] {jar.toUri().toURL()}, null);
        EmbeddedAccessRegistry r = new EmbeddedAccessRegistry(new YamlAccessStore(modules, access, cl), id -> null,
                Clock.fixed(Instant.parse("2026-11-07T12:00:00Z"), ZoneOffset.UTC));
        assertThat(r.modulesOfLibrary("shared")).containsExactly("one", "two");
        assertThat(r.modulesOfLibrary("only-one")).containsExactly("one");
        assertThat(r.modulesOfLibrary("nope")).isEmpty();
    }

    private static void write(Path p, String text) throws IOException {
        Files.createDirectories(p.getParent());
        Files.writeString(p, text, StandardCharsets.UTF_8);
    }

    @Test
    void theActionsAreReadAndARefusedOneSaysWhere() {
        Map<String, Object> a = Map.of("id", "widget.explain", "title", "Explain", "kind", "widget", "form", "widget#explain", "input", List.of("why"),
                "confirm", "Record it");
        assertThat(ModuleManifest.of(Map.of("id", "m", "actions", List.of(a)), true, "test").actions()).extracting(x -> x.id()).containsExactly("widget.explain");
        assertThat(ModuleManifest.of(Map.of("id", "m"), true, "test").actions()).isEmpty();
        assertThat(ModuleManifest.CORE_MODULE.actions()).isEmpty();
        assertThatThrownBy(() -> ModuleManifest.of(Map.of("id", "m", "actions", List.of(Map.of("id", "x"))), true, "src.yaml"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("src.yaml: actions[0]");
    }

    @Test
    void thePromotedApplicationsAreNamed() {
        assertThat(ModuleManifest.of(Map.of("id", "m", "apps", List.of("limit-review", " breach-desk ", "limit-review")), true, "test").apps())
                .containsExactly("limit-review", "breach-desk");
        assertThat(ModuleManifest.of(Map.of("id", "m"), true, "test").apps()).isEmpty();
        assertThat(ModuleManifest.CORE_MODULE.apps()).isEmpty();
    }
}
