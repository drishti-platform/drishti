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
package com.ash.drishtiplatform.framework.common.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The framework's replace is the site-folder check plus tools-files' replace (whose retry is tested there). */
@Tag("kernel")
class FileReplaceTest {

    @TempDir
    Path dir;

    @Test
    void aReplaceLandsAndLeavesNoTemporaryFile() throws Exception {
        Path file = Files.writeString(dir.resolve("state.json"), "old");
        Path tmp = Files.writeString(dir.resolve("state.json.tmp"), "new");
        FileReplace.atomically(tmp, file);
        assertThat(Files.readString(file)).isEqualTo("new");
        assertThat(tmp).doesNotExist();
    }
}
