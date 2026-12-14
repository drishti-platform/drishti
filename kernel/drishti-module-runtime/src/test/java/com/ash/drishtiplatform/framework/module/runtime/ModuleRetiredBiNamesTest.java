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
package com.ash.drishtiplatform.framework.module.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A1 S5: the old {@code bi:} manifest key and the old {@code bi/} module folder are refused at start, in words naming the new name. */
@Tag("kernel")
class ModuleRetiredBiNamesTest {

    private static final String BASE = """
            format: 1
            id: sample
            version: 1.0.0
            title: T
            about: A
            domain: d
            publisher: {name: P, id: p}
            licence: {feature: f}
            kernel: ">=0.1 <1.0"
            rachana: ">=1.0"
            contracts: ">=1.0"
            plugin-api: ">=2.0"
            elements: ">=2.4 <4"
            """;

    @TempDir
    Path tmp;

    private static DmodManifest read(String extra) {
        return DmodManifest.read(new ByteArrayInputStream((BASE + extra).getBytes(StandardCharsets.UTF_8)), "sample");
    }

    @Test
    void theRupakaKeyIsKnownAndTheBiKeyIsRefusedByName() {
        assertThat(read("rupaka:\n  folders: [rupaka]\n").sections()).containsKey("rupaka");
        assertThatThrownBy(() -> read("bi:\n  folders: [bi]\n")).isInstanceOf(ModuleRefusedException.class)
                .hasMessageContainingAll("sample: module.yaml", "`bi`", "retired", "`rupaka`");
    }

    @Test
    void aModuleWithTheOldBiFolderIsRefusedAndNamedInWords() throws Exception {
        Path m = tmp.resolve("modules/sample");
        Files.createDirectories(m.resolve("bi/reports"));
        Files.writeString(m.resolve("module.yaml"), BASE);
        ModuleDiscovery.Found found = ModuleDiscovery.discover(List.of(tmp.resolve("modules")));
        assertThat(found.candidates()).isEmpty();
        assertThat(found.refused()).containsKey("sample");
        assertThat(found.refused().get("sample")).hasMessageContainingAll("sample/bi", "rupaka/", "tables/");
        Files.move(m.resolve("bi"), m.resolve("rupaka"));
        assertThat(ModuleDiscovery.discover(List.of(tmp.resolve("modules"))).candidates()).hasSize(1);
    }
}
