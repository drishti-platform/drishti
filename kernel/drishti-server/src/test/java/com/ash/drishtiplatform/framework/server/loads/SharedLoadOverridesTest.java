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
package com.ash.drishtiplatform.framework.server.loads;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.framework.identity.content.ContentStore;
import com.ash.drishtiplatform.framework.identity.content.FileContentStore;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Per-pack data loads overrides saved through Admin are documents every node reads (DATA_ARCHITECTURE.md › The content store: user content every node reaches, section 11). */
@Tag("kernel")
class SharedLoadOverridesTest {

    @Test
    void anOverrideSavedOnOneNodeIsInForceOnTheOtherAndResetRemovesItEverywhere(@TempDir Path dir) {
        ContentStore store = new FileContentStore(dir.resolve("fstore"));
        LoadsConfig.Overrides a = new LoadsConfig.Overrides(dir.resolve("a"), List.of("admin"), 10, store);
        LoadsConfig.Overrides b = new LoadsConfig.Overrides(dir.resolve("b"), List.of("admin"), 10, store);
        a.write("trading", Map.of("notify", Map.of("roles", List.of("ops"))));
        assertThat(b.overridden("trading")).isTrue();
        assertThat(store.get("loads/config/trading.yaml").orElseThrow().text()).contains("ops");
        assertThat(Files.exists(dir.resolve("a/config/trading.yaml"))).isFalse();
        assertThat(b.reset("trading")).isTrue();
        assertThat(a.overridden("trading")).isFalse();
    }

    @Test
    void withFilesItStaysOnTheNode(@TempDir Path dir) {
        LoadsConfig.Overrides a = new LoadsConfig.Overrides(dir.resolve("a"), List.of("admin"), 10);
        a.write("trading", Map.of("notify", Map.of("roles", List.of("ops"))));
        assertThat(dir.resolve("a/config/trading.yaml")).exists();
    }
}
