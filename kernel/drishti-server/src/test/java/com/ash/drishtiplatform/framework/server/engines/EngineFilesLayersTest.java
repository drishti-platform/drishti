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
package com.ash.drishtiplatform.framework.server.engines;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The engine files through the one resolution (i9e phase 0, Q2 R3): the module's default, then the site's, key over key. The switch is the
 * last layer that states it; an edit of either layer changes the checksum; no layer: nothing.
 */
@Tag("kernel")
class EngineFilesLayersTest {

    @TempDir
    Path tmp;

    private Path write(String name, String text) throws IOException {
        Path p = tmp.resolve(name);
        Files.createDirectories(p.getParent());
        Files.writeString(p, text);
        return p;
    }

    private static EngineCatalogue.Entry entry() {
        return new EngineCatalogue.Entry("var", "VaR", "", "var.yaml", "drishti.engines.var.enabled", "", List.of(), true, true, true, java.util.Map.of());
    }

    @Test
    void theSiteSwitchWinsOverTheModulesDefaultAndAnEditOfEitherLayerIsSeen() throws IOException {
        Path dflt = write("module/engines/var.yaml", "drishti:\n  engines:\n    var:\n      enabled: true\n");
        Path site = write("site/engines/var.yaml", "drishti:\n  engines:\n    var:\n      enabled: false\n");
        EngineFiles files = new EngineFiles(tmp.resolve("site/engines"), k -> null, name -> List.of(dflt, site));
        assertThat(files.enabledInFile(entry())).isFalse();
        String before = files.checksum(entry());
        Files.writeString(dflt, "drishti:\n  engines:\n    var:\n      enabled: true\n      x: 1\n");
        assertThat(files.checksum(entry())).isNotEqualTo(before);
        Files.writeString(site, "drishti: {}\n");                                           // the site says nothing: the module's default is the answer
        assertThat(files.enabledInFile(entry())).isTrue();
    }

    @Test
    void withNoLayerThereIsNoFileAndNoSwitch() {
        EngineFiles files = new EngineFiles(tmp.resolve("site/engines"), k -> null, name -> List.of());
        assertThat(files.checksum(entry())).isEmpty();
        assertThat(files.enabledInFile(entry())).isNull();
        assertThat(new EngineFiles(tmp.resolve("site/engines"), k -> null).enabledInFile(entry())).isNull();
    }
}
