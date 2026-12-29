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
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * {@code apps:} (drishti-api spec/module/apps.schema.json): a list of distinct application names, refused V1 otherwise; the verifier refuses a
 * named application whose folder lacks its document, lock or review record, and a folder under {@code apps/} the manifest does not name.
 */
@Tag("kernel")
class DmodManifestAppsTest {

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

    private static DmodManifest read(String extra) {
        return DmodManifest.read(new ByteArrayInputStream((BASE + extra).getBytes(StandardCharsets.UTF_8)), "sample");
    }

    @Test
    void appsIsAKnownFieldOfNames() {
        assertThat(DmodManifest.FIELDS).contains("apps");
        assertThat(read("apps: [limit-review, breach-desk]\n").apps()).containsExactly("limit-review", "breach-desk");
        assertThat(read("").apps()).isEmpty();
    }

    @Test
    void whatTheSchemaRefusesIsRefusedV1() {
        assertThatThrownBy(() -> read("apps: limit-review\n")).isInstanceOf(ModuleRefusedException.class).hasMessageContaining("is a list of application names")
                .extracting(e -> ((ModuleRefusedException) e).check()).isEqualTo("V1");
        assertThatThrownBy(() -> read("apps: [Limit_Review]\n")).isInstanceOf(ModuleRefusedException.class).hasMessageContaining("is not an application name");
        assertThatThrownBy(() -> read("apps: [a-b, a-b]\n")).isInstanceOf(ModuleRefusedException.class).hasMessageContaining("names 'a-b' twice");
    }

    @Test
    void theVerifierWantsEachNamedFolderWholeAndNoUnnamedOne() {
        List<String> whole = List.of("module.yaml", "apps/limit-review/limit-review.app.yaml", "apps/limit-review/app.lock", "apps/limit-review/review.json",
                "apps/limit-review/pages/list.sutra.yaml");
        ModuleVerifier.appFolders("sample 1.0.0", List.of("limit-review"), whole);
        assertThatThrownBy(() -> ModuleVerifier.appFolders("sample 1.0.0", List.of("limit-review"), whole.subList(0, 3)))
                .isInstanceOf(ModuleRefusedException.class).hasMessageContaining("apps/limit-review/review.json is not in the package");
        assertThatThrownBy(() -> ModuleVerifier.appFolders("sample 1.0.0", List.of(), whole)).isInstanceOf(ModuleRefusedException.class)
                .hasMessageContaining("module.yaml does not name it (`apps: [limit-review]`)");
        assertThatThrownBy(() -> ModuleVerifier.appFolders("sample 1.0.0", List.of(), List.of("apps/stray.txt"))).isInstanceOf(ModuleRefusedException.class)
                .hasMessageContaining("apps/stray.txt is in the package");
    }
}
