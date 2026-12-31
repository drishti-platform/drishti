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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@code acceptance:} is a known field of a module manifest: {@code {proofs: [{kind, query | data | computed, expect}]}}, the proofs
 * {@code drishti.py doctor --acceptance} runs. A module that declares them installs and loads; a wrong shape is refused with the words.
 */
@Tag("kernel")
class DmodManifestAcceptanceTest {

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

    private static final String PROOFS = """
            acceptance:
              proofs:
                - {kind: sample_trade, query: "search SAMPLE", expect: {rows: 1}}
                - {kind: sample_total, computed: "summed from sample_trade on demand"}
            """;

    @TempDir
    Path tmp;

    private static DmodManifest read(String extra) {
        return DmodManifest.read(new ByteArrayInputStream((BASE + extra).getBytes(StandardCharsets.UTF_8)), "sample");
    }

    @Test
    void acceptanceIsAKnownFieldKeptAsRead() {
        assertThat(DmodManifest.FIELDS).contains("acceptance");
        Object a = read(PROOFS).section("acceptance");
        assertThat(a).isInstanceOf(Map.class);
        assertThat((List<?>) ((Map<?, ?>) a).get("proofs")).hasSize(2);
    }

    @Test
    void aWrongShapeIsRefusedWithTheWords() {
        assertThatThrownBy(() -> read("acceptance: [x]\n")).isInstanceOf(ModuleRefusedException.class).hasMessageContaining("`acceptance` is a map");
        assertThatThrownBy(() -> read("acceptance: {proofs: x}\n")).hasMessageContaining("`acceptance.proofs` is a list");
        assertThatThrownBy(() -> read("acceptance: {proofs: [{query: q}]}\n")).hasMessageContaining("naming its `kind`");
        assertThatThrownBy(() -> read("acceptance: {checks: []}\n")).hasMessageContaining("holds only `proofs`");
    }

    @Test
    void aModuleDeclaringProofsInstallsAndLoads() throws Exception {
        Path modules = tmp.resolve("modules");
        Path dir = new TestModule("hello").manifestLines(PROOFS).install(tmp, modules);
        assertThat(Files.readString(dir.resolve("module.yaml"))).contains("acceptance:");
        ModuleRuntime rt = new ModuleRuntime(KernelFacts.ofKernel(), null, ModuleRuntime.class.getClassLoader(), new ModuleHost() {
        });
        try {
            List<ModuleHealth> rows = rt.start(new ArrayList<>(List.of(dir)), id -> true);
            assertThat(rows).extracting(ModuleHealth::state).containsExactly(ModuleHealth.State.LOADED);
            assertThat(rt.loaded("hello").orElseThrow().manifest().section("acceptance")).isInstanceOf(Map.class);
        } finally {
            rt.close();
        }
    }
}
