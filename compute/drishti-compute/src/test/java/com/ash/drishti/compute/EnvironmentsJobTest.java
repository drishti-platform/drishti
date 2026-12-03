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
package com.ash.drishti.compute;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ash.drishti.compute.approval.ApprovalStore;
import com.ash.drishti.compute.approval.Approvals;
import com.ash.drishti.compute.cluster.PeerTransport;
import com.ash.drishti.compute.env.Environments;
import com.ash.drishti.compute.env.LockFile;
import com.ash.drishti.compute.env.Requires;
import com.ash.engine.host.process.Supervisor;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Lane H0: the interpreter checks of an environment (its version, its libraries) are kernel jobs of the node's supervisor, the one way
 * Drishti starts a process: their outcome is the words of the check, and an interpreter the supervisor refuses is said in words.
 */
class EnvironmentsJobTest {

    @TempDir
    Path dir;

    private static final LockFile LOCK = LockFile.parse("demo-pkg==1.0.0 --hash=sha256:" + "0".repeat(64) + "\n", "test");

    private ComputeSettings settings(String python) {
        return TestCompute.settings(dir, "compute:\n  enabled: true\n  python: \"" + python + "\"\n");
    }

    @Test
    void theInterpretersVersionIsAskedThroughAJobAndAMismatchIsSaidInWords() throws Exception {
        String python = TestCompute.python();
        assumeTrue(python != null, "no Python 3.10+ interpreter");
        try (Supervisor jobs = new Supervisor(dir.resolve("jobs"), Supervisor.Os.current(), python)) {
            Environments e = new Environments(settings(python), jobs);
            assertThatThrownBy(() -> e.build(new Requires.Python("2.7", "risk.lock", "shipped"), LOCK, "admin"))
                    .isInstanceOf(ComputeException.class).hasMessageContaining("the lock wants Python 2.7, compute.python is 3.");
            assertThat(jobs.running("env-build-" + Environments.id("2.7", LOCK))).as("the job ended").isFalse();
        }
    }

    @Test
    void anInterpreterTheSupervisorCannotRunIsRefusedInWordsAndNothingStarts() throws Exception {
        String missing = dir.resolve("no-such-python").toString();
        try (Supervisor jobs = new Supervisor(dir.resolve("jobs"), Supervisor.Os.current(), missing)) {
            Environments e = new Environments(settings(missing), jobs);
            assertThatThrownBy(() -> e.build(new Requires.Python("3.12", "risk.lock", "shipped"), LOCK, "admin"))
                    .isInstanceOf(ComputeException.class).hasMessageContaining("cannot be run (compute.python)")
                    .hasMessageContaining("cannot start");
        }
    }

    @Test
    void aServiceMakesAndClosesItsOwnSupervisorWhenGivenNone() throws Exception {
        String python = TestCompute.python();
        assumeTrue(python != null, "no Python 3.10+ interpreter");
        ComputeSettings s = settings(python);
        try (ComputeService c = new ComputeService(s, "test", dir, new Approvals(new ApprovalStore.Memory(), null, java.time.Clock.systemUTC(), 0),
                PeerTransport.NONE)) {
            assertThatThrownBy(() -> c.environments().build(new Requires.Python("2.7", "risk.lock", "shipped"), LOCK, "admin"))
                    .isInstanceOf(ComputeException.class).hasMessageContaining("the lock wants Python 2.7");
        }
    }
}
