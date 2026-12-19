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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A13: {@code libraries:} is a known field of a module manifest: a list of library names, each {@code name} or {@code name@major}. */
@Tag("kernel")
class DmodManifestLibrariesTest {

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

    private static DmodManifest read(String extra) {
        return DmodManifest.read(new ByteArrayInputStream((BASE + extra).getBytes(StandardCharsets.UTF_8)), "sample");
    }

    @Test
    void librariesIsAKnownFieldKeptAsRead() {
        assertThat(DmodManifest.FIELDS).contains("libraries");
        assertThat(read("libraries: [finance@1, liquidity]\n").section("libraries")).isEqualTo(java.util.List.of("finance@1", "liquidity"));
    }

    @Test
    void aNonListIsRefusedWithTheWords() {
        assertThatThrownBy(() -> read("libraries: finance\n")).isInstanceOf(ModuleRefusedException.class).hasMessageContaining("`libraries` is a list")
                .extracting(e -> ((ModuleRefusedException) e).check()).isEqualTo("V1");
    }

    @Test
    void aBadNameIsRefusedWithTheWords() {
        assertThatThrownBy(() -> read("libraries: [\"Market Risk\"]\n")).isInstanceOf(ModuleRefusedException.class)
                .hasMessageContaining("'Market Risk' is not a library name");
    }
}
