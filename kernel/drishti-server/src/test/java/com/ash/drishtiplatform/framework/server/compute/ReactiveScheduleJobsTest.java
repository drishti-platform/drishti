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
package com.ash.drishtiplatform.framework.server.compute;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.framework.jobs.JobService;
import com.ash.drishtiplatform.framework.jobs.run.JobSettings;
import com.ash.drishtiplatform.framework.jobs.run.RunExecutor;
import com.ash.drishtiplatform.framework.jobs.run.RunJournal;
import com.ash.drishtiplatform.framework.jobs.schedule.Schedule;
import com.ash.drishtiplatform.framework.jobs.schedule.Schedules;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A reactive connector's schedule trigger as a Drishti Jobs job: it fires where the connector's own sweep fired (Spring's cron chained from
 * each fire, or the interval chained from the first), except for the daylight-saving fix for fixed times; each fire ticks the connector with
 * the fire's instant; closing the handle removes the job; a line the scheduler cannot read never fires.
 */
@Tag("kernel")
class ReactiveScheduleJobsTest {

    @TempDir Path dir;

    private static List<String> fires(JobDefinition def, ZoneId zone, String from, int days) {
        Schedule s = Schedules.of(def.when());
        List<String> out = new ArrayList<>();
        Instant t = Instant.parse(from);
        Instant end = t.plus(Duration.ofDays(days));
        while (true) {
            t = s.next(t, zone, null).orElse(null);
            if (t == null || !t.isBefore(end)) {
                return out;
            }
            out.add(t.toString());
        }
    }

    @Test
    void theJobFiresWhereTheConnectorsSweepFiredAndOnceOnEachClockChange() {
        ZoneId ny = ZoneId.of("America/New_York");
        JobDefinition close = ReactiveHostImpl.definition("Desk P&L", 1, "0 15 17 * * MON-FRI", ny, null);
        assertThat(close.id()).startsWith("reactive/desk-p-l").endsWith("-schedule-1");
        assertThat(close.where()).isEqualTo(JobDefinition.Where.EVERY_NODE);
        // as the sweep's cron gave it, written down from it: weekdays 17:15 New York over the week of the spring change
        assertThat(fires(close, ny, "2027-03-12T00:00:00Z", 5)).containsExactly("2027-03-12T22:15:00Z", "2027-03-15T21:15:00Z", "2027-03-16T21:15:00Z");
        // the gap and the repeated hour: once each (before: no fire, and two fires)
        JobDefinition gap = ReactiveHostImpl.definition("desk", 2, "0 30 2 * * *", ny, null);
        assertThat(fires(gap, ny, "2027-03-14T05:00:00Z", 1)).containsExactly("2027-03-14T07:30:00Z");
        JobDefinition twice = ReactiveHostImpl.definition("desk", 3, "0 30 1 * * *", ny, null);
        assertThat(fires(twice, ny, "2027-11-07T04:00:00Z", 1)).containsExactly("2027-11-07T05:30:00Z");
        // every: from fire to fire, the first one period after registration (the sweep: after + every, chained)
        JobDefinition every = ReactiveHostImpl.definition("desk", 4, null, ZoneId.of("UTC"), Duration.ofMinutes(10));
        assertThat(every.when().every()).isEqualTo(Duration.ofMinutes(10));
        assertThat(every.when().first()).isNull();
        assertThat(every.when().fixedRate()).isTrue();
    }

    static final class HandClock extends Clock {
        final AtomicReference<Instant> now;

        HandClock(Instant start) {
            now = new AtomicReference<>(start);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now.get();
        }
    }

    @Test
    void eachFireTicksTheConnectorWithItsInstantAndClosingRemovesTheJob() throws Exception {
        HandClock clock = new HandClock(Instant.parse("2027-02-01T12:00:00Z"));
        RunExecutor executor = new RunExecutor(new RunJournal(dir.resolve("jobs/journal"), "n1", clock, Duration.ofDays(7)), JobSettings.DEFAULTS, clock).recover();
        JobService jobs = new JobService(new JobService.Ports(() -> "n1", job -> false, JobService.PauseLedger.inMemory(clock), (a, j, b, n, r) -> { }, null,
                d -> Optional.empty()), executor, JobService.Budgets.DEFAULTS, clock).startWithoutThread();
        try {
            ReactiveHostImpl host = new ReactiveHostImpl(null, null, null, null, null, false, () -> jobs);
            List<Instant> ticks = new CopyOnWriteArrayList<>();
            AutoCloseable h = host.schedule("desk", 1, null, ZoneId.of("UTC"), Duration.ofMinutes(10), ticks::add);
            clock.now.set(Instant.parse("2027-02-01T12:10:00Z"));
            jobs.tick();
            assertThat(jobs.awaitIdle(null, Duration.ofSeconds(10))).isTrue();
            clock.now.set(Instant.parse("2027-02-01T12:20:00Z"));
            jobs.tick();
            assertThat(jobs.awaitIdle(null, Duration.ofSeconds(10))).isTrue();
            assertThat(ticks).containsExactly(Instant.parse("2027-02-01T12:10:00Z"), Instant.parse("2027-02-01T12:20:00Z"));
            h.close();
            assertThat(jobs.list()).isEmpty();

            AutoCloseable bad = host.schedule("desk", 2, "not a cron", ZoneId.of("UTC"), null, ticks::add);
            assertThat(jobs.list()).as("a line the scheduler cannot read never fires").isEmpty();
            bad.close();
            assertThat(new ReactiveHostImpl(null, null, null, null, null, false).schedule("desk", 1, "0 0 6 * * *", ZoneId.of("UTC"), null, ticks::add))
                    .as("no scheduler: nothing registered").isNotNull();
        } finally {
            jobs.close();
            executor.close();
        }
    }
}
