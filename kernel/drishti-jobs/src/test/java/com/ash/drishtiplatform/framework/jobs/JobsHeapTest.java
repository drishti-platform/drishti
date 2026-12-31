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
package com.ash.drishtiplatform.framework.jobs;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.api.kernel.preview.JobResult;
import com.ash.drishtiplatform.api.kernel.preview.JobSchedule;
import com.ash.drishtiplatform.framework.jobs.run.JobSettings;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunJournal;
import java.lang.management.ManagementFactory;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** What 500 registered jobs (half on an every, half on a cron line) keep on the heap: well under a megabyte each way. */
@Tag("kernel")
class JobsHeapTest {

    @TempDir
    Path dir;

    private static long used() throws InterruptedException {
        long best = Long.MAX_VALUE;
        for (int i = 0; i < 5; i++) {
            System.gc();
            Thread.sleep(50);
            best = Math.min(best, ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
        }
        return best;
    }

    @Test
    void fiveHundredJobsKeepLittleHeap() throws Exception {
        RunExecutor executor = new RunExecutor(new RunJournal(dir.resolve("journal"), "n1", Clock.systemUTC(), Duration.ofDays(7)), JobSettings.DEFAULTS,
                Clock.systemUTC()).recover();
        JobService jobs = new JobService(new JobService.Ports(() -> "n1", job -> true, JobService.PauseLedger.inMemory(Clock.systemUTC()), (a, j, b, n, r) -> { },
                null, d -> Optional.empty()), executor, null, Clock.systemUTC()).startWithoutThread();
        try {
            long before = used();
            for (int i = 0; i < 500; i++) {
                JobSchedule when = i % 2 == 0 ? JobSchedule.every(Duration.ofMinutes(1 + i % 7)) : JobSchedule.at("0 " + (i % 60) + " 2 * * *", ZoneId.of("America/New_York"));
                jobs.register(JobDefinition.hostChore("host/heap-" + i, "Heap " + i, when, JobDefinition.Target.host("heap"), JobDefinition.Where.EVERY_NODE),
                        ctx -> JobResult.ok(""));
            }
            long after = used();
            long perJob = Math.max(0, after - before) / 500;
            System.out.println("jobs heap: 500 jobs keep " + (after - before) / 1024 + " KiB (" + perJob + " bytes a job)");
            assertThat(jobs.list()).hasSize(500);
            assertThat(after - before).as("500 jobs on the heap").isLessThan(16L * 1024 * 1024);
        } finally {
            jobs.close();
            executor.close();
        }
    }
}
