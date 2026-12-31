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
package com.ash.drishtiplatform.framework.server.memlake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.framework.jobs.schedule.Schedules;
import com.ash.drishtiplatform.lake.memory.MemoryLakeSettings;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** A memory table's refill as a job of the node's scheduler: by its every from fire to fire, or by its cron line in the JVM's zone; none without. */
@Tag("kernel")
class MemoryLakeJobsTest {

    static MemoryLakeSettings.TableSpec table(String name, String every, String cron) {
        return new MemoryLakeSettings.TableSpec(name, "prices", null, null, null, null, null, null, null, every, cron, null, null, null, null, null, null, null);
    }

    @Test
    void anEveryIsFromFireToFireTheFirstOnePeriodAfterTheStart() {
        JobDefinition d = MemoryLakeJobs.definition(table("FX_RATES", "15m", null), ZoneId.of("UTC"));
        assertThat(d.id()).startsWith("host/memory-lake-fx_rates-").as("a name changed by lower case keeps a hash of the original");
        assertThat(d.id()).isEqualTo(MemoryLakeJobs.jobId("FX_RATES"));
        assertThat(d.when().every()).isEqualTo(Duration.ofMinutes(15));
        assertThat(d.when().first()).isEqualTo(Duration.ofMinutes(15));
        assertThat(d.when().fixedRate()).isTrue();
        assertThat(d.where()).as("each node fills the tables of the stores it owns").isEqualTo(JobDefinition.Where.EVERY_NODE);
        assertThat(d.concurrency().self()).as("a refill fired while one runs waits for it").isEqualTo(JobDefinition.Overlap.QUEUE);
    }

    @Test
    void aCronLineRunsInTheGivenZoneAndATableWithNeitherHasNoJob() {
        JobDefinition d = MemoryLakeJobs.definition(table("news", null, "0 0/15 * * * *"), ZoneId.of("America/New_York"));
        assertThat(d.when().text()).isEqualTo("0 0/15 * * * *");
        assertThat(d.when().zone()).isEqualTo(ZoneId.of("America/New_York"));
        assertThat(Schedules.of(d.when()).next(Instant.parse("2027-02-01T12:07:00Z"), d.when().zone(), null)).contains(Instant.parse("2027-02-01T12:15:00Z"));
        assertThat(MemoryLakeJobs.definition(table("static", null, null), ZoneId.of("UTC"))).isNull();
        assertThat(MemoryLakeJobs.definition(table("static", " ", " "), ZoneId.of("UTC"))).isNull();
    }

    @Test
    void theEveryReadsAsTheLakeReadsIt() {
        assertThat(MemoryLakeJobs.every("30s")).isEqualTo(Duration.ofSeconds(30));
        assertThat(MemoryLakeJobs.every("15m")).isEqualTo(Duration.ofMinutes(15));
        assertThat(MemoryLakeJobs.every("15")).isEqualTo(Duration.ofMinutes(15));
        assertThat(MemoryLakeJobs.every("2h")).isEqualTo(Duration.ofHours(2));
        assertThat(MemoryLakeJobs.every("1d")).isEqualTo(Duration.ofDays(1));
        assertThat(MemoryLakeJobs.every("PT90S")).isEqualTo(Duration.ofSeconds(90));
        assertThat(MemoryLakeJobs.every("")).isNull();
        assertThatThrownBy(() -> MemoryLakeJobs.every("5w")).hasMessageContaining("is not a duration");
    }
}
