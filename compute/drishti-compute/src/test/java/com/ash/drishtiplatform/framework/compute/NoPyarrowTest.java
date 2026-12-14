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
package com.ash.drishtiplatform.framework.compute;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** On an interpreter without pyarrow the server starts and the pool says why in words (the worker's pyarrow sentence), and closes cleanly. */
@Tag("kernel")
class NoPyarrowTest {

    private static final String BARE = "/usr/bin/python3";

    @TempDir
    Path dir;

    private static boolean hasPyarrow() {
        try {
            return new ProcessBuilder(BARE, "-c", "import pyarrow").redirectErrorStream(true).start().waitFor() == 0;
        } catch (Exception e) {
            return true;
        }
    }

    @Test
    void thePoolRefusesInWordsNamingPyarrow() {
        assumeTrue(new File(BARE).canExecute(), BARE + " is absent: no bare interpreter");
        assumeTrue(!hasPyarrow(), BARE + " has pyarrow: no interpreter without it to prove the refusal with");
        ComputeSettings settings = TestCompute.settings(dir, TestCompute.onePool("p", 0, 1, "fork", "      timeout: 20s\n      start-timeout: 20s\n")).withPython(BARE);
        try (ComputeService c = TestCompute.service(settings, dir)) {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> c.run(ComputeRequest.on("p", "sum", "asha").engine(TestCompute.VECTORS).build()))
                    .isInstanceOf(ComputeException.class)
                    .hasMessageContaining("pyarrow");
        }
    }
}
