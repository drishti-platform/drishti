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
package com.ash.drishtiplatform.framework.enginehost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Arrow's version is a host fact (engine 0.1.3 design section 4): the pin of this build, the library on the class path and the engine BOM name one version. */
@Tag("kernel")
class ArrowVersionGuardTest {

    @Test
    void aDifferentArrowOnTheClassPathIsRefusedInWords() {
        assertThatThrownBy(() -> TableFileWiring.guardArrowVersion("18.0.0", "19.0.0")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Arrow 18.0.0").hasMessageContaining("19.0.0").hasMessageContaining("table files are off");
        TableFileWiring.guardArrowVersion("19.0.0", "19.0.0");
        TableFileWiring.guardArrowVersion(null, "19.0.0");
    }

    @Test
    void theBuildPinTheLoadedLibraryAndTheEngineBomNameOneVersion() throws Exception {
        String pinned = EngineHostSettings.arrowPinned();
        assertThat(pinned).as("drishti-engine-host.properties carries the root pom's arrow.version").isNotNull();
        assertThat(org.apache.arrow.vector.VectorSchemaRoot.class.getPackage().getImplementationVersion()).isEqualTo(pinned);
        Path bom = Path.of(System.getProperty("engine.bom.pom", ""));
        assertThat(bom).as("the engine BOM of the pinned engine release is in the local repository").exists();
        Matcher m = Pattern.compile("<arrow.version>([^<]+)</arrow.version>").matcher(Files.readString(bom));
        assertThat(m.find()).isTrue();
        assertThat(m.group(1)).as("drishti-api-bom's arrow.version").isEqualTo(pinned);
    }
}
