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

import com.ash.drishtiplatform.framework.common.support.WorkerCap;
import com.ash.drishtiplatform.framework.compute.approval.ApprovalStore;
import com.ash.drishtiplatform.framework.compute.approval.Approvals;
import com.ash.drishtiplatform.framework.compute.cluster.PeerTransport;
import java.nio.file.Path;
import java.time.Clock;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The pools start their processes through the node's one cap on Python workers: a pool gets what is left of it, and says so in words when nothing is. */
@Tag("kernel")
class PoolsUnderTheCapTest {

    @TempDir
    Path dir;

    @Test
    void aSecondPoolWithNothingLeftIsRefusedInWordsAndTheFirstRunsOn() {
        assumeTrue(TestCompute.python() != null, "no Python 3.10+ interpreter to run workers");
        assumeTrue(!TestCompute.WINDOWS, "fork mode: Linux and macOS");
        String yaml = "compute:\n  enabled: true\n  pools:\n"
                + pool("one", 2) + pool("two", 2);
        ComputeSettings s = TestCompute.settings(dir, yaml);
        var sup = TestCompute.jobs(s);
        WorkerCap cap = new WorkerCap(2);
        Approvals a = new Approvals(new ApprovalStore.Memory(), null, Clock.systemUTC(), 0);
        try (ComputeService c = new ComputeService(s, "test", dir, a, PeerTransport.NONE, sup).workers(cap.wrap(sup.workersFor("compute", s.root()))).start()) {
            ComputeResult r = c.run(ComputeRequest.on("one", "rows", "asha").engine(TestCompute.FAULTS).param("n", 2).build());
            assertThat(r.rows()).hasSize(2);
            assertThat(cap.reserved()).isEqualTo(2);
            assertThatThrownBy(() -> c.run(ComputeRequest.on("two", "rows", "asha").engine(TestCompute.FAULTS).build()))
                    .isInstanceOf(ComputeException.class).hasMessageContaining("cap of 2").hasMessageContaining("drishti.python-workers-max");
            assertThat(c.run(ComputeRequest.on("one", "rows", "asha").engine(TestCompute.FAULTS).param("n", 1).build()).rows()).hasSize(1);
        } finally {
            sup.close();
        }
        assertThat(cap.reserved()).as("closing the service gives the cap back").isZero();
    }

    private static String pool(String name, int max) {
        return "    " + name + ":\n      engines: [" + TestCompute.VECTORS + ", " + TestCompute.FAULTS + "]\n      workers: { min: 0, max: " + max + " }\n      mode: fork\n"
                + "      python-path: [\"" + TestCompute.testEngines().replace("\\", "/") + "\"]\n";
    }
}
