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
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Each code the engines worker answers (PYT-4002, PYT-2072, ENG-9000, ENG-7001) reaches the asker as the pool's own code and words (Pool.refused is the one translation). */
@Tag("kernel")
class PoolCodesTest {

    @TempDir
    Path dir;

    private ComputeException refused(ComputeService c, String kind, java.util.function.UnaryOperator<ComputeRequest.Builder> more) {
        try {
            c.run(more.apply(ComputeRequest.on("p", kind, "asha").engine(TestCompute.FAULTS)).build());
        } catch (ComputeException e) {
            return e;
        }
        throw new AssertionError("expected " + kind + " to be refused");
    }

    @Test
    void everyWorkerCodeKeepsItsPoolCodeAndWords() throws Exception {
        assumeTrue(TestCompute.python() != null, "no Python 3.10+ interpreter with pyarrow to run workers");
        assumeTrue(!TestCompute.WINDOWS, "fork mode: Linux and macOS");
        ComputeSettings settings = TestCompute.settings(dir, TestCompute.onePool("p", 0, 2, "fork", "      timeout: 20s\n"));
        try (ComputeService c = TestCompute.service(settings, dir)) {
            ComputeException refuse = refused(c, "refuse", b -> b);
            assertThat(refuse.code()).isEqualTo(ComputeException.Code.ENGINE);
            assertThat(refuse.getMessage()).isEqualTo("the scope is empty");
            ComputeException boom = refused(c, "boom", b -> b.id("req-boom"));
            assertThat(boom.code()).isEqualTo(ComputeException.Code.FAILED);
            assertThat(boom.getMessage()).isEqualTo("the computation failed (request req-boom; the details are in the server's log)");
            ComputeException crash = refused(c, "crash", b -> b);
            assertThat(crash.code()).isEqualTo(ComputeException.Code.CRASHED);
            assertThat(crash.getMessage()).isEqualTo("the computation crashed (exit code 9)");
            ComputeException limit = refused(c, "socket", b -> b);
            assertThat(limit.code()).isEqualTo(ComputeException.Code.LIMIT);
            assertThat(limit.getMessage()).isEqualTo("the compute sandbox refused network access (socket.getaddrinfo)");
        }
    }
}
