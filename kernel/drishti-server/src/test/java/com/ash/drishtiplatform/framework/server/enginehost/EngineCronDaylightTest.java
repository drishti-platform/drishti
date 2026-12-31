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
package com.ash.drishtiplatform.framework.server.enginehost;

import static org.assertj.core.api.Assertions.assertThat;

import com.ash.drishtiplatform.api.kernel.preview.JobDefinition;
import com.ash.drishtiplatform.framework.enginehost.EngineHost;
import com.ash.drishtiplatform.framework.jobs.schedule.Schedule;
import com.ash.drishtiplatform.framework.jobs.schedule.Schedules;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * An engine's {@code on: schedule} cron trigger on the two daylight-saving days of New York, now a Drishti Jobs job. Before Jobs the engine
 * host asked Spring's cron for the next fire after each fire; what that gave is kept here as written down from it ({@code BEFORE}), and the
 * job gives the same list on every other day. The one change is the daylight-saving fix: a fixed time in the gap of the spring-forward day
 * fires once, shifted by the gap (before: no fire that day), and a fixed time in the repeated hour of the fall-back day fires once, at its
 * first occurrence (before: twice). The nightly VaR pre-warm ({@code 0 30 2 * * *}, America/New_York) is the shipped trigger they pin.
 */
@Tag("kernel")
class EngineCronDaylightTest {

    private static final ZoneId NY = ZoneId.of("America/New_York");

    /** The fire instants of the trigger's job from {@code from} (exclusive) up to {@code until} (exclusive), each asked from the one before. */
    private static List<Instant> fires(String cron, ZoneId zone, Instant from, Instant until) {
        JobDefinition def = EngineScheduleJobs.definition(new EngineHost.ScheduledTrigger("var", 1, List.of("prewarm"), null, cron, zone));
        assertThat(def.id()).isEqualTo("engines/var-schedule-1");
        assertThat(def.where()).as("each node's engine answers its own asks").isEqualTo(JobDefinition.Where.EVERY_NODE);
        assertThat(def.when().zone()).isEqualTo(zone);
        Schedule sch = Schedules.of(def.when());
        List<Instant> out = new ArrayList<>();
        Instant at = from;
        while (true) {
            Instant next = sch.next(at, zone, null).orElse(null);
            if (next == null || !next.isBefore(until)) {
                return out;
            }
            out.add(next);
            at = next;
        }
    }

    private static List<Instant> list(String... instants) {
        return java.util.Arrays.stream(instants).map(Instant::parse).toList();
    }

    @Test
    void thePrewarmAtHalfPastTwoFiresOnceShiftedByTheGapOnTheSpringForwardDay() {
        // 2027-03-14: 02:00 EST jumps to 03:00 EDT, so 02:30 does not exist.
        List<Instant> before = list("2027-03-13T07:30:00Z", "2027-03-15T06:30:00Z");                       // nothing on 03-14
        List<Instant> fires = fires("0 30 2 * * *", NY, Instant.parse("2027-03-13T05:00:00Z"), Instant.parse("2027-03-16T04:00:00Z"));
        assertThat(fires).containsExactly(
                Instant.parse("2027-03-13T07:30:00Z"),            // 03-13 02:30 EST
                Instant.parse("2027-03-14T07:30:00Z"),            // 03-14 03:30 EDT: the daylight-saving fix
                Instant.parse("2027-03-15T06:30:00Z"));           // 03-15 02:30 EDT
        assertThat(fires).containsAll(before);
    }

    @Test
    void thePrewarmAtHalfPastTwoFiresOnceOnTheFallBackDay() {
        // 2027-11-07: 02:00 EDT goes back to 01:00 EST; 02:30 occurs once (EST). As before.
        List<Instant> before = list("2027-11-06T06:30:00Z", "2027-11-07T07:30:00Z", "2027-11-08T07:30:00Z");
        assertThat(fires("0 30 2 * * *", NY, Instant.parse("2027-11-06T04:00:00Z"), Instant.parse("2027-11-09T05:00:00Z"))).isEqualTo(before);
    }

    @Test
    void aTimeInTheRepeatedHourFiresOnceAtItsFirstOccurrenceOnTheFallBackDay() {
        // 01:30 occurs twice on 2027-11-07 (EDT, then EST); before, the cron fired at both.
        List<Instant> before = list("2027-11-07T05:30:00Z", "2027-11-07T06:30:00Z");
        List<Instant> fires = fires("0 30 1 * * *", NY, Instant.parse("2027-11-07T04:00:00Z"), Instant.parse("2027-11-08T05:00:00Z"));
        assertThat(fires).containsExactly(Instant.parse("2027-11-07T05:30:00Z"));   // 01:30 EDT only: the daylight-saving fix
        assertThat(before).startsWith(fires.get(0));
    }

    @Test
    void aTimeBeforeTheGapFiresAsUsualOnTheSpringForwardDay() {
        assertThat(fires("0 30 1 * * *", NY, Instant.parse("2027-03-14T05:00:00Z"), Instant.parse("2027-03-15T04:00:00Z")))
                .isEqualTo(list("2027-03-14T06:30:00Z"));                                        // 01:30 EST, as before
    }

    @Test
    void aTriggerWithNoZoneIsReadInUtcAndAnEveryRunsFromFireToFire() {
        EngineHost.ScheduledTrigger utc = new EngineHost.ScheduledTrigger("var", 2, List.of("a", "b"), null, "0 0 6 * * *", ZoneId.of("UTC"));
        assertThat(Schedules.of(EngineScheduleJobs.definition(utc).when()).next(Instant.parse("2027-03-14T05:00:00Z"), ZoneId.of("UTC"), null))
                .contains(Instant.parse("2027-03-14T06:00:00Z"));
        JobDefinition every = EngineScheduleJobs.definition(new EngineHost.ScheduledTrigger("group-totals", 1, List.of("hourly"), java.time.Duration.ofHours(1), null,
                ZoneId.of("UTC")));
        assertThat(every.when().every()).isEqualTo(java.time.Duration.ofHours(1));
        assertThat(every.when().fixedRate()).as("from fire to fire, as the host's timer did").isTrue();
        assertThat(every.target().kind()).isEqualTo("engine");
        assertThat(every.target().ask()).isEqualTo("hourly");
    }
}
