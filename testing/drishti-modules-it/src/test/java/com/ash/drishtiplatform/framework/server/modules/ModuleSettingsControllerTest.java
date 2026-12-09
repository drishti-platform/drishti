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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.ash.drishtiplatform.framework.common.resolution.ModuleHomes;
import com.ash.drishtiplatform.api.kernel.security.Principal;
import com.ash.drishtiplatform.framework.server.security.Entitlements;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

/**
 * Admin -> Modules -> a module -> Settings: what the manifest describes, each value and where it comes from. No stock module of the framework
 * declares settings (the banking module that did is the banking application's now), so a fixture module in a temporary folder declares
 * them: the kernel's reading of a manifest's {@code settings:} is what this proves, whichever module carries them.
 */
@Tag("kernel")
class ModuleSettingsControllerTest {

    private static final Principal ADMIN = new Principal("alice", List.of("admin"));

    @Test
    @SuppressWarnings("unchecked")
    void listsTheSettingsWithTheirSource(@TempDir Path dir) throws Exception {
        Path module = Files.createDirectories(dir.resolve("settings-fixture"));
        Files.writeString(module.resolve(ModuleHomes.MANIFEST), """
                id: settings-fixture
                version: 1.0.0
                settings:
                  items:
                  - { key: calc.window, type: int, group: Calc, meaning: "The newest N rows" }
                  - { key: calc.confidence, type: number, retired: drishti.calc.confidence, group: Calc, meaning: "The confidence" }
                """);
        MockEnvironment env = new MockEnvironment().withProperty(ModuleHomes.PROPERTY,
                        ModuleHomes.of(List.of(ModuleHomes.development(module))).toProperty())
                .withProperty("drishti.module.settings-fixture.calc.window", "500");
        ModuleSettingsController c = new ModuleSettingsController(env, mock(Entitlements.class));
        Map<String, Object> r = c.settings("settings-fixture", ADMIN);
        List<Map<String, Object>> rows = (List<Map<String, Object>>) r.get("settings");
        assertThat(rows).anySatisfy(m -> assertThat(m).containsEntry("key", "drishti.module.settings-fixture.calc.window").containsEntry("source", "module")
                .containsEntry("value", "500"));
        assertThat(rows).anySatisfy(m -> assertThat(m).containsEntry("key", "drishti.module.settings-fixture.calc.confidence").containsEntry("source", "default")
                .containsEntry("retired", "drishti.calc.confidence"));
        assertThat(r).doesNotContainKey("deprecated");
        assertThatThrownBy(() -> c.settings("no-such-module", ADMIN)).hasMessageContaining("declares no settings");
    }
}
