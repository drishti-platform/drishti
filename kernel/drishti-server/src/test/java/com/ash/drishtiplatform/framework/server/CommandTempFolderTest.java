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
package com.ash.drishtiplatform.framework.server;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.framework.common.TempFiles;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A command (sutra, module, resolve, tables) removes its own process temp folder {@code drishti-<pid>} when it ends, returning or throwing. */
@Tag("kernel")
class CommandTempFolderTest {

    @Test
    void theProcessFolderIsRemovedWhenTheCommandReturns() {
        Path folder = TempFiles.root();
        assertThat(folder).isDirectory();
        assertThat(DrishtiApplication.runCommand(() -> 3)).isEqualTo(3);
        assertThat(Files.exists(folder)).isFalse();
    }

    @Test
    void theProcessFolderIsRemovedWhenTheCommandThrows() {
        Path folder = TempFiles.root();
        assertThat(folder).isDirectory();
        assertThatThrownBy(() -> DrishtiApplication.runCommand(() -> { throw new IllegalStateException("boom"); }))
                .isInstanceOf(IllegalStateException.class);
        assertThat(Files.exists(folder)).isFalse();
    }
}
