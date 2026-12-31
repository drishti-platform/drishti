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

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * What an engine's {@code on: schedule} cron trigger does on the two daylight-saving days of New York, recorded as it is today. The
 * engine host asks {@link EngineHostConfiguration#nextCron} for the next fire after now, fires, and asks again from the fire time; these
 * cases walk that loop over a day either side of each change. The nightly VaR pre-warm ({@code 0 30 2 * * *}, America/New_York) is the
 * shipped trigger they pin.
 */
@Tag("kernel")
class EngineCronDaylightTest {

    private static final String ZONE = "America/New_York";

    /** The fire instants of {@code cron} in {@code zone} from {@code from} (exclusive) up to {@code until} (exclusive), as the loop sees them. */
    private static List<Instant> fires(String cron, String zone, Instant from, Instant until) {
        List<Instant> out = new ArrayList<>();
        Instant at = from;
        while (true) {
            Instant next = EngineHostConfiguration.nextCron(cron, zone, at);
            if (next == null || !next.isBefore(until)) {
                return out;
            }
            out.add(next);
            at = next;
        }
    }

    @Test
    void thePrewarmAtHalfPastTwoDoesNotFireOnTheSpringForwardDay() {
        // 2027-03-14: 02:00 EST jumps to 03:00 EDT, so 02:30 does not exist; today's cron skips that day (no fire at 03:30 EDT).
        List<Instant> fires = fires("0 30 2 * * *", ZONE, Instant.parse("2027-03-13T05:00:00Z"), Instant.parse("2027-03-16T04:00:00Z"));
        assertThat(fires).containsExactly(
                Instant.parse("2027-03-13T07:30:00Z"),            // 03-13 02:30 EST
                Instant.parse("2027-03-15T06:30:00Z"));           // 03-15 02:30 EDT; nothing on 03-14
    }

    @Test
    void thePrewarmAtHalfPastTwoFiresOnceOnTheFallBackDay() {
        // 2027-11-07: 02:00 EDT goes back to 01:00 EST; 02:30 occurs once (EST).
        List<Instant> fires = fires("0 30 2 * * *", ZONE, Instant.parse("2027-11-06T04:00:00Z"), Instant.parse("2027-11-09T05:00:00Z"));
        assertThat(fires).containsExactly(
                Instant.parse("2027-11-06T06:30:00Z"),            // 11-06 02:30 EDT
                Instant.parse("2027-11-07T07:30:00Z"),            // 11-07 02:30 EST
                Instant.parse("2027-11-08T07:30:00Z"));           // 11-08 02:30 EST
    }

    @Test
    void aTimeInTheRepeatedHourFiresTwiceOnTheFallBackDay() {
        // 01:30 occurs twice on 2027-11-07 (EDT, then EST); today's cron fires at both.
        List<Instant> fires = fires("0 30 1 * * *", ZONE, Instant.parse("2027-11-07T04:00:00Z"), Instant.parse("2027-11-08T05:00:00Z"));
        assertThat(fires).containsExactly(
                Instant.parse("2027-11-07T05:30:00Z"),            // 01:30 EDT
                Instant.parse("2027-11-07T06:30:00Z"));           // 01:30 EST
    }

    @Test
    void aTimeBeforeTheGapFiresAsUsualOnTheSpringForwardDay() {
        List<Instant> fires = fires("0 30 1 * * *", ZONE, Instant.parse("2027-03-14T05:00:00Z"), Instant.parse("2027-03-15T04:00:00Z"));
        assertThat(fires).containsExactly(Instant.parse("2027-03-14T06:30:00Z"));   // 01:30 EST
    }
}
