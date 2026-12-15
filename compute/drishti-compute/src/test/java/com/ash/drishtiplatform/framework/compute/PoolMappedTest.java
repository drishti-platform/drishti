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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishtiplatform.api.engine.MappedInput;
import com.ash.drishtiplatform.framework.compute.functions.PythonFunctions;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Shared maps are for pack functions only: any other engine is refused in words, before a worker is asked. */
@Tag("kernel")
class PoolMappedTest {

    @TempDir
    Path dir;

    @Test
    void theFunctionEngineNameIsTheOneThePoolChecks() {
        assertThat(Pool.FUNCTION_ENGINE).isEqualTo(PythonFunctions.ENGINE);
    }

    @Test
    void thePoolMatchesTheMappedEnginesByExactStringAndTheFrameEngineIsOne() {
        assertThat(Pool.FRAME_ENGINE).isEqualTo(com.ash.drishtiplatform.framework.compute.frames.FrameService.ENGINE);
        assertThat(Pool.MAPPED_ENGINES).containsExactlyInAnyOrder(PythonFunctions.ENGINE, "drishti_engine_python.frame:PolarsFrameEngine");
        for (String near : new String[] {Pool.FRAME_ENGINE + " ", Pool.FRAME_ENGINE.toUpperCase(), "drishti_engine_python.frame:PolarsFrameEngine2", "drishti_engine_python.frame"}) {
            assertThat(Pool.MAPPED_ENGINES).doesNotContain(near);
        }
    }

    @Test
    void aMapGivenToAnotherEngineIsRefusedInWords() throws Exception {
        assumeTrue(TestCompute.python() != null, "no Python 3.10+ with pyarrow (DRISHTI_PYTHON)");
        Path file = Files.write(dir.resolve("m.bin"), new byte[64]);
        ComputeSettings s = TestCompute.settings(dir.resolve("data"), TestCompute.onePool("p", 1, 1, "fork", null));
        try (ComputeService svc = TestCompute.service(s, dir.resolve("config"))) {
            ComputeRequest req = ComputeRequest.on("p", "stats", "me").engine(TestCompute.VECTORS).mapped("m", MappedInput.matrix(file, 0, 4, 2)).build();
            assertThatThrownBy(() -> svc.run(req)).isInstanceOf(ComputeException.class)
                    .hasMessageContaining("compute pool p: shared maps are given to pack functions and the frame engine only");
            assertThat(TestCompute.scratchLeft(s)).isEmpty();
        }
    }

    @Test
    void aMappedNameIsNotACopiedInputsName() {
        assertThatThrownBy(() -> ComputeRequest.on("p", "k", "me").input("m", com.ash.drishtiplatform.framework.compute.arrow.ArrowTable.builder().doubles("A", 1.0).build())
                .mapped("m", MappedInput.arrowFile(Path.of("/x/y.arrow"))).build()).isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not a copied input's");
    }
}
