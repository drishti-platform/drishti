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
package com.ash.drishtiplatform.framework.server.modules;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.net.digest.Digest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** What a node's digest says of its host libraries (KERNEL_AND_MODULES.md section 4.6.2): the versions found, and the {@code PY} refusal in words. */
@Tag("kernel")
class HostLibrariesDigestTest {

    @SuppressWarnings("unchecked")
    private static Map<String, Object> row(Digest.ModuleEntry e) {
        return (Map<String, Object>) ModuleClusterView.hostLibraries(new ModuleClusterView.NodeModules("a", true, true, "f", List.of(e))).get("m");
    }

    @Test
    void aNodeShowsReadyWithTheVersionsItFound() {
        Map<String, Object> row = row(new Digest.ModuleEntry("m", "1.0", "h", "first-party", "loaded", List.of("compute"), List.of(),
                Map.of("numpy", "2.1.0", "scipy", "1.14.1")));
        assertThat(row.get("ready")).isEqualTo(true);
        assertThat(row.get("versions")).isEqualTo(Map.of("numpy", "2.1.0", "scipy", "1.14.1"));
    }

    @Test
    void aNodeThatLacksALibraryShowsTheRefusalAndTheEmptyVersion() {
        String words = "m 1.0: this node's Python (/usr/bin/python3.12) lacks scipy >=1.13. Run: /usr/bin/python3.12 -m pip install \"scipy>=1.13\"";
        Map<String, Object> row = row(new Digest.ModuleEntry("m", "1.0", null, null, "refused", List.of(),
                List.of(new Digest.Problem("python", "problem", words)), Map.of("scipy", "")));
        assertThat(row.get("ready")).isEqualTo(false);
        assertThat(row.get("refusal")).isEqualTo(words);
        assertThat(row.get("versions")).isEqualTo(Map.of("scipy", ""));
    }

    @Test
    void aModuleWithoutHostLibrariesIsNotListed() {
        Digest.ModuleEntry plain = new Digest.ModuleEntry("m", "1.0", "h", "first-party", "loaded", List.of(), List.of());
        assertThat(ModuleClusterView.hostLibraries(new ModuleClusterView.NodeModules("a", true, true, "f", List.of(plain)))).isEmpty();
    }
}
