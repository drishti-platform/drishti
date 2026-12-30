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

/** {@code actions:} is a known field of a module manifest, read by the kernel API's one reader; what it refuses is refused V1 at verify and boot. */
@Tag("kernel")
class DmodManifestActionsTest {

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

    private static final String ONE = """
            actions:
              - id: widget.explain
                title: Explain a widget
                kind: widget
                form: widget#explain
                input: [explanation]
                confirm: Record this explanation
                approval: one
            """;

    private static DmodManifest read(String extra) {
        return DmodManifest.read(new ByteArrayInputStream((BASE + extra).getBytes(StandardCharsets.UTF_8)), "sample");
    }

    @Test
    void actionsIsAKnownFieldReadAsContracts() {
        assertThat(DmodManifest.FIELDS).contains("actions");
        var a = read(ONE).actions();
        assertThat(a).hasSize(1);
        assertThat(a.get(0).id()).isEqualTo("widget.explain");
        assertThat(a.get(0).approval()).isEqualTo(1);
        assertThat(read("").actions()).isEmpty();
    }

    @Test
    void whatTheSchemaRefusesIsRefusedV1() {
        assertThatThrownBy(() -> read(ONE.replace("approval: one", "approval: always"))).isInstanceOf(ModuleRefusedException.class)
                .hasMessageContaining("`approval` is none, one or two").extracting(e -> ((ModuleRefusedException) e).check()).isEqualTo("V1");
        assertThatThrownBy(() -> read(ONE.replace("    confirm: Record this explanation\n", ""))).isInstanceOf(ModuleRefusedException.class)
                .hasMessageContaining("`confirm` is required");
        assertThatThrownBy(() -> read(ONE.replace("    approval: one\n", "    url: /api/v1/x\n"))).isInstanceOf(ModuleRefusedException.class)
                .hasMessageContaining("unknown key 'url'");
    }
}
