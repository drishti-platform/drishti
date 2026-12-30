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

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A module's {@code reads:} is refused V1 with its words, never ignored: only the kernel publishes reads in this release (KG-P fix 9). */
@Tag("kernel")
class DmodManifestReadsTest {

    private static final String BASE = """
            format: 1
            id: sample
            version: 1.0.0
            title: T
            about: A
            domain: d
            publisher: {name: P, id: p}
            licence: {feature: f}
            kernel: ">=1.0 <2.0"
            rachana: ">=1.0"
            contracts: ">=1.0"
            plugin-api: ">=2.0"
            elements: ">=2.4 <4"
            """;

    @Test
    void readsOfAModuleAreRefusedWithTheWords() {
        String yaml = BASE + "reads:\n  - {name: limits, title: L, key: id, requires: [x], provider: p, columns: {id: {type: text}}}\n";
        assertThatThrownBy(() -> DmodManifest.read(new ByteArrayInputStream(yaml.getBytes(StandardCharsets.UTF_8)), "sample"))
                .isInstanceOf(ModuleRefusedException.class).hasMessageContaining(DmodManifest.READS_LATER);
    }
}
