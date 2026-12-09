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
package com.ash.drishtiplatform.framework.server.modules.host;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.rachana.DrishtiRachana;
import java.io.ByteArrayInputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A module's host kinds (META-INF/drishti/host-kinds.yaml) join the drishti profile while it is loaded and leave with it; Core checks each. */
@Tag("kernel")
class ModuleHostKindsTest {

    private static final String KINDS = """
            kinds:
              - kind: bi.report
                label: Report
                options: { report: { type: text, required: true }, page: { type: text } }
                events: [ visual-click ]
                alt: A BI report
            """;

    @Test
    void aModulesHostKindsJoinWhileItIsLoadedAndLeaveWithIt(@TempDir Path dir) throws Exception {
        Path f = dir.resolve(ModuleHostKinds.RESOURCE);
        Files.createDirectories(f.getParent());
        Files.writeString(f, KINDS);
        try (URLClassLoader loader = new URLClassLoader(new URL[] {dir.toUri().toURL()}, null)) {
            Runnable leave = ModuleHostKinds.register("bi", loader);
            try {
                assertThat(DrishtiRachana.hostKinds()).anyMatch(k -> k.kind().equals("bi.report") && k.events().contains("visual-click"));
            } finally {
                leave.run();
            }
            assertThat(DrishtiRachana.hostKinds()).noneMatch(k -> k.kind().equals("bi.report"));
        }
        try (URLClassLoader none = new URLClassLoader(new URL[] {dir.resolve("empty").toUri().toURL()}, null)) {
            assertThat(ModuleHostKinds.register("bi", none)).isNull();
        }
    }

    @Test
    void aKindNotNamedAfterItsModuleOrRefusedByCoreDoesNotJoin() {
        assertThatThrownBy(() -> DrishtiRachana.addHostKinds("banking", ModuleHostKinds.read(stream(KINDS))))
                .hasMessageContaining("a module's kinds are named banking.<name>");
        assertThatThrownBy(() -> DrishtiRachana.addHostKinds("bi", ModuleHostKinds.read(stream("kinds: [ { kind: report } ]"))))
                .hasMessageContaining("<module>.<name>");
        assertThatThrownBy(() -> ModuleHostKinds.read(stream("kinds: nope"))).hasMessageContaining("kinds:");
        assertThat(ModuleHostKinds.read(stream(""))).isEmpty();
    }

    private static ByteArrayInputStream stream(String s) {
        return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
    }
}
