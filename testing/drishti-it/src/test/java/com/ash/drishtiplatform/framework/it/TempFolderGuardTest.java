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
 *
 */
package com.ash.drishtiplatform.framework.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The temp folder is the configured one (MICROKERNEL.md, section "Guards of operator files and temp folders"): {@code java.io.tmpdir} is read only by
 * {@code TempFiles} and {@code JvmTempDir} (and the test kit's child launcher, which hands the parent's value on), and no source names
 * the system folder {@code /tmp}. The baseline is empty: there is no file to add a line to.
 */
@Tag("kernel")
class TempFolderGuardTest {

    @Test
    void javaTmpdirIsReadOnlyByTheTempFolderClasses() {
        Map<String, Pattern> kinds = Map.of("getProperty(java.io.tmpdir)", Pattern.compile("getProperty\\s*\\(\\s*\"java\\.io\\.tmpdir\""));
        Set<String> found = GuardSources.hits(GuardSources.main(r -> true), kinds,
                r -> Set.of("TempFiles.java", "JvmTempDir.java", "ChildJvm.java").contains(GuardSources.name(r)));
        assertThat(found).as("java.io.tmpdir is read through TempFiles (the configured temp base), never directly").isEmpty();
    }

    @Test
    void noSourceNamesTheSystemTempFolder() {
        Map<String, Pattern> kinds = Map.of("\"/tmp\"", Pattern.compile("\"/tmp\\b"));
        Set<String> found = GuardSources.hits(GuardSources.main(r -> true), kinds, r -> false);
        assertThat(found).as("the temp folder comes from configuration (TempFiles), never the literal /tmp").isEmpty();
    }
}
